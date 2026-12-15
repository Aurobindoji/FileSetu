package app.filesetu.mb

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import app.filesetu.core.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Thread-safe, off-main-thread Measurement Book repository with:
 * - 100% disk compatibility with filesDir/mb/{records.json, books.json, persons.json, sig_*.png, photo_*.jpg}
 * - Resilient item-by-item JSON parsing + automatic .bak safety backups
 * - Camera temp files isolated in cacheDir/mb_camera/ (never exposed over HTTP)
 * - Collision-safe book/person renames and atomic multi-entity saves
 */
class MbRepository(
    private val ctx: Context,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val mbDir: File = File(ctx.filesDir, DIR_NAME).apply { mkdirs() }
    private val cameraCacheDir: File = File(ctx.cacheDir, CAMERA_CACHE_DIR).apply { mkdirs() }

    private val recordsFile = File(mbDir, "records.json")
    private val booksFile = File(mbDir, "books.json")
    private val personsFile = File(mbDir, "persons.json")

    private val _state = MutableStateFlow(MbState())
    val state: StateFlow<MbState> = _state.asStateFlow()

    private val _changeEvents = MutableSharedFlow<String>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val changeEvents: SharedFlow<String> = _changeEvents.asSharedFlow()

    init {
        scope.launch(Dispatchers.IO) {
            cleanupCameraCache()
            loadAllInternal()
        }
    }

    fun mbDir(): File = mbDir

    fun createCameraTempFile(): File {
        cameraCacheDir.mkdirs()
        return File(cameraCacheDir, "cam_${System.currentTimeMillis()}.jpg")
    }

    fun cleanupCameraCache() {
        runCatching {
            if (cameraCacheDir.exists()) {
                val cutoff = System.currentTimeMillis() - 60 * 60_000L
                cameraCacheDir.listFiles()?.forEach { f ->
                    if (f.lastModified() < cutoff) f.delete()
                }
            }
            // Clean up any legacy tmp_photo_*.jpg left in filesDir/mb/ by older versions
            mbDir.listFiles()?.forEach { f ->
                if (f.name.startsWith("tmp_photo_")) f.delete()
            }
        }
    }

    private fun isOwnMediaName(name: String, prefix: String): Boolean =
        name.isNotBlank() && SAFE_MEDIA_RE.matches(name) && name.startsWith(prefix) && !name.contains("..")

    fun resolveMediaFile(name: String): File? {
        if (!SAFE_MEDIA_RE.matches(name)) return null
        if (!name.startsWith("sig_") && !name.startsWith("photo_")) return null
        val file = File(mbDir, name)
        return if (file.exists() && file.isFile) file else null
    }

    fun checkDuplicate(mbNumber: String, action: MbAction, personName: String): DuplicateWarning? {
        val mb = mbNumber.trim()
        if (mb.isEmpty()) return null
        val latest = _state.value.latestRecordForMb(mb) ?: return null
        val whenStr = Formatters.formatFullDateTime(latest.timestamp)
        val samePerson = personName.isNotBlank() &&
            MbCrypto.norm(personName) == MbCrypto.norm(latest.personName)

        return when (action) {
            MbAction.ISSUE -> {
                if (latest.action == MbAction.ISSUE) {
                    if (samePerson) {
                        DuplicateWarning(
                            key = "dup_iss_same|${MbCrypto.norm(mb)}|${MbCrypto.norm(personName)}|${latest.id}",
                            messageHi = "⚠ सावधान! MB $mb पूर्व में ही ${latest.personName} को $whenStr को दी जा चुकी है और अभी वापस नहीं आई है!",
                            messageEn = "⚠ Warning! MB $mb was ALREADY given to ${latest.personName} on $whenStr and has not been returned yet!",
                            isSamePerson = true,
                        )
                    } else {
                        DuplicateWarning(
                            key = "dup_iss_other|${MbCrypto.norm(mb)}|${latest.id}",
                            messageHi = "⚠ MB $mb अभी ${latest.personName} के पास है ($whenStr को दी गई थी) और अभी वापस नहीं मिली है।",
                            messageEn = "⚠ MB $mb is currently with ${latest.personName} (given on $whenStr) and has not been returned yet.",
                            isSamePerson = false,
                        )
                    }
                } else null
            }
            MbAction.RETURN -> {
                if (latest.action == MbAction.RETURN) {
                    if (samePerson) {
                        DuplicateWarning(
                            key = "dup_ret_same|${MbCrypto.norm(mb)}|${MbCrypto.norm(personName)}|${latest.id}",
                            messageHi = "⚠ सावधान! MB $mb पूर्व में ही ${latest.personName} से $whenStr को वापस ली जा चुकी है!",
                            messageEn = "⚠ Warning! MB $mb was ALREADY returned by ${latest.personName} on $whenStr!",
                            isSamePerson = true,
                        )
                    } else {
                        DuplicateWarning(
                            key = "dup_ret_other|${MbCrypto.norm(mb)}|${latest.id}",
                            messageHi = "⚠ MB $mb पहले से ही आपके पास वापस आ चुकी है (${latest.personName} से $whenStr को मिली थी)।",
                            messageEn = "⚠ MB $mb is already back with you (returned by ${latest.personName} on $whenStr).",
                            isSamePerson = false,
                        )
                    }
                } else null
            }
        }
    }

    suspend fun addRecord(input: MbEntryInput): MbRecord = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString().replace("-", "").take(10)
        val now = System.currentTimeMillis()
        val mbNum = input.mbNumber.trim()
        val work = input.workName.trim()
        val person = input.personName.trim()
        val desig = input.designation.trim()
        val phone = input.phone.trim()
        val remarks = input.remarks.trim()

        // Compress signature and photo off the main thread BEFORE acquiring lock
        val sigName = input.signatureBitmap?.let { bmp ->
            val name = "sig_$id.png"
            val target = File(mbDir, name)
            runCatching {
                FileOutputStream(target).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 95, out) }
                name
            }.getOrNull()
        }

        val photoName = input.tempPhotoFile?.takeIf { it.exists() && it.length() > 0 }?.let { raw ->
            val name = "photo_$id.jpg"
            val target = File(mbDir, name)
            val ok = compressPhotoWithExif(raw, target)
            runCatching { raw.delete() }
            if (ok) name else null
        }

        val receipt = MbCrypto.receiptCode(id, mbNum, person, now)
        val record = MbRecord(
            id = id,
            mbNumber = mbNum,
            workName = work,
            action = input.action,
            personName = person,
            designation = desig,
            phone = phone,
            remarks = remarks,
            timestamp = now,
            signatureFile = sigName,
            photoFile = photoName,
            pinVerified = input.pinVerified,
            receiptCode = receipt,
        )

        mutex.withLock {
            val cur = _state.value
            val mbKey = MbCrypto.norm(mbNum)
            val books = cur.books.toMutableList()
            val bi = books.indexOfFirst { MbCrypto.norm(it.mbNumber) == mbKey }
            if (bi < 0) {
                books.add(0, MbBook(mbNum, work, "", "", now))
            } else if (work.isNotEmpty() && books[bi].workName.isBlank()) {
                books[bi] = books[bi].copy(workName = work)
            }

            val pKey = MbCrypto.norm(person)
            val persons = cur.persons.toMutableList()
            val pi = persons.indexOfFirst { MbCrypto.norm(it.name) == pKey }
            if (pi < 0) {
                val pinHash = input.newPinToSet?.takeIf { it.length == 4 }?.let { MbCrypto.hashPin(person, it) } ?: ""
                persons.add(
                    0,
                    PersonProfile(
                        name = person,
                        designation = desig,
                        phone = phone,
                        pinHash = pinHash,
                        pinSalt = if (pinHash.isNotEmpty()) person else "",
                        createdAt = now,
                    )
                )
            } else {
                val old = persons[pi]
                val newPinHash = input.newPinToSet?.takeIf { it.length == 4 }?.let {
                    val salt = old.pinSalt.ifBlank { old.name }
                    MbCrypto.hashPin(salt, it)
                } ?: old.pinHash
                val newSalt = if (newPinHash.isNotEmpty()) old.pinSalt.ifBlank { old.name } else old.pinSalt
                persons[pi] = old.copy(
                    designation = desig.ifBlank { old.designation },
                    phone = phone.ifBlank { old.phone },
                    pinHash = newPinHash,
                    pinSalt = newSalt,
                )
            }

            val records = listOf(record) + cur.records
            saveBooksLocked(books)
            savePersonsLocked(persons)
            saveRecordsLocked(records)
            publishLocked(records, books, persons)
        }
        record
    }

    suspend fun upsertBook(
        mbNumber: String,
        workName: String,
        officeIssueDate: String,
        totalPages: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val clean = mbNumber.trim()
        if (clean.isEmpty()) return@withContext false
        mutex.withLock {
            val cur = _state.value
            val key = MbCrypto.norm(clean)
            val list = cur.books.toMutableList()
            val idx = list.indexOfFirst { MbCrypto.norm(it.mbNumber) == key }
            if (idx >= 0) {
                list[idx] = list[idx].copy(
                    mbNumber = clean,
                    workName = workName.trim(),
                    officeIssueDate = officeIssueDate.trim(),
                    totalPages = totalPages.trim(),
                )
            } else {
                list.add(
                    0,
                    MbBook(
                        mbNumber = clean,
                        workName = workName.trim(),
                        officeIssueDate = officeIssueDate.trim(),
                        totalPages = totalPages.trim(),
                        createdAt = System.currentTimeMillis(),
                    )
                )
            }
            saveBooksLocked(list)
            publishLocked(cur.records, list, cur.persons)
        }
        true
    }

    suspend fun addBulkBooks(rawText: String, officeIssueDate: String): Int = withContext(Dispatchers.IO) {
        val entries = mutableListOf<Pair<String, String>>()
        for (line in rawText.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val hasWorkSep = trimmed.contains(" - ") || trimmed.contains(':') || trimmed.contains('|')
            if (!hasWorkSep && trimmed.contains(',')) {
                for (tok in trimmed.split(',')) {
                    val m = tok.trim()
                    if (m.isNotEmpty()) entries += m to ""
                }
            } else {
                val parts = when {
                    trimmed.contains(" - ") -> trimmed.split(" - ", limit = 2)
                    trimmed.contains('|') -> trimmed.split('|', limit = 2)
                    trimmed.contains(':') -> trimmed.split(':', limit = 2)
                    else -> listOf(trimmed, "")
                }
                val m = parts[0].trim()
                val w = parts.getOrNull(1)?.trim().orEmpty()
                if (m.isNotEmpty()) entries += m to w
            }
        }
        if (entries.isEmpty()) return@withContext 0

        var added = 0
        mutex.withLock {
            val cur = _state.value
            val list = cur.books.toMutableList()
            val existing = list.mapTo(HashSet()) { MbCrypto.norm(it.mbNumber) }
            val now = System.currentTimeMillis()
            for ((mb, work) in entries) {
                if (existing.add(MbCrypto.norm(mb))) {
                    list.add(0, MbBook(mb, work, officeIssueDate.trim(), "", now))
                    added++
                }
            }
            if (added > 0) {
                saveBooksLocked(list)
                publishLocked(cur.records, list, cur.persons)
            }
        }
        added
    }

    /**
     * Renames or updates a book cleanly. Rejects collision if renaming onto a different existing MB.
     */
    suspend fun updateBook(
        oldMbNumber: String,
        newMbNumber: String,
        workName: String,
        officeIssueDate: String,
        totalPages: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanNew = newMbNumber.trim()
        if (cleanNew.isEmpty()) return@withContext false
        val oldKey = MbCrypto.norm(oldMbNumber)
        val newKey = MbCrypto.norm(cleanNew)

        mutex.withLock {
            val cur = _state.value
            val books = cur.books.toMutableList()
            val idx = books.indexOfFirst { MbCrypto.norm(it.mbNumber) == oldKey }
            if (idx < 0) return@withLock false
            if (newKey != oldKey && books.any { MbCrypto.norm(it.mbNumber) == newKey }) {
                return@withLock false // Collision with another MB
            }
            books[idx] = books[idx].copy(
                mbNumber = cleanNew,
                workName = workName.trim(),
                officeIssueDate = officeIssueDate.trim(),
                totalPages = totalPages.trim(),
            )
            val records = if (cleanNew != oldMbNumber) {
                cur.records.map { r ->
                    if (MbCrypto.norm(r.mbNumber) == oldKey) {
                        r.copy(mbNumber = cleanNew, workName = workName.trim().ifBlank { r.workName })
                    } else r
                }
            } else cur.records

            saveBooksLocked(books)
            if (records !== cur.records) saveRecordsLocked(records)
            publishLocked(records, books, cur.persons)
            true
        }
    }

    suspend fun deleteBook(mbNumber: String, alsoDeleteHistory: Boolean) = withContext(Dispatchers.IO) {
        val key = MbCrypto.norm(mbNumber)
        mutex.withLock {
            val cur = _state.value
            val books = cur.books.filterNot { MbCrypto.norm(it.mbNumber) == key }
            val records = if (alsoDeleteHistory) {
                val toDrop = cur.records.filter { MbCrypto.norm(it.mbNumber) == key }
                for (r in toDrop) deleteMediaFiles(r)
                cur.records.filterNot { MbCrypto.norm(it.mbNumber) == key }
            } else cur.records

            saveBooksLocked(books)
            if (alsoDeleteHistory) saveRecordsLocked(records)
            publishLocked(records, books, cur.persons)
        }
    }

    suspend fun upsertPerson(
        name: String,
        designation: String,
        phone: String,
        newPin: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext false
        val key = MbCrypto.norm(clean)
        mutex.withLock {
            val cur = _state.value
            val persons = cur.persons.toMutableList()
            val idx = persons.indexOfFirst { MbCrypto.norm(it.name) == key }
            if (idx < 0) {
                val pinHash = newPin?.takeIf { it.length == 4 }?.let { MbCrypto.hashPin(clean, it) } ?: ""
                persons.add(
                    0,
                    PersonProfile(
                        name = clean,
                        designation = designation.trim(),
                        phone = phone.trim(),
                        pinHash = pinHash,
                        pinSalt = if (pinHash.isNotEmpty()) clean else "",
                        createdAt = System.currentTimeMillis(),
                    )
                )
            } else {
                val old = persons[idx]
                val salt = old.pinSalt.ifBlank { old.name }
                val pinHash = newPin?.takeIf { it.length == 4 }?.let { MbCrypto.hashPin(salt, it) } ?: old.pinHash
                persons[idx] = old.copy(
                    name = clean,
                    designation = designation.trim(),
                    phone = phone.trim(),
                    pinHash = pinHash,
                    pinSalt = if (pinHash.isNotEmpty()) salt else old.pinSalt,
                )
            }
            savePersonsLocked(persons)
            publishLocked(cur.records, cur.books, persons)
        }
        true
    }

    /**
     * Renames or updates a person while preserving pinSalt (so their existing PIN keeps working)
     * and rejecting collisions with another existing person.
     */
    suspend fun updatePerson(
        oldName: String,
        newName: String,
        designation: String,
        phone: String,
        newPin: String? = null,
        clearPin: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanNew = newName.trim()
        if (cleanNew.isEmpty()) return@withContext false
        val oldKey = MbCrypto.norm(oldName)
        val newKey = MbCrypto.norm(cleanNew)

        mutex.withLock {
            val cur = _state.value
            val persons = cur.persons.toMutableList()
            val idx = persons.indexOfFirst { MbCrypto.norm(it.name) == oldKey }
            if (idx < 0) return@withLock false
            if (newKey != oldKey && persons.any { MbCrypto.norm(it.name) == newKey }) {
                return@withLock false // Collision with another person
            }
            val old = persons[idx]
            val keptSalt = old.pinSalt.ifBlank { old.name }
            val (hash, salt) = when {
                clearPin -> "" to ""
                !newPin.isNullOrBlank() && newPin.length == 4 -> MbCrypto.hashPin(keptSalt, newPin) to keptSalt
                else -> old.pinHash to if (old.pinHash.isNotBlank()) keptSalt else ""
            }
            persons[idx] = old.copy(
                name = cleanNew,
                designation = designation.trim(),
                phone = phone.trim(),
                pinHash = hash,
                pinSalt = salt,
            )
            val records = if (cleanNew != oldName) {
                cur.records.map { r ->
                    if (MbCrypto.norm(r.personName) == oldKey) {
                        r.copy(
                            personName = cleanNew,
                            designation = designation.trim().ifBlank { r.designation },
                            phone = phone.trim().ifBlank { r.phone },
                        )
                    } else r
                }
            } else cur.records

            savePersonsLocked(persons)
            if (records !== cur.records) saveRecordsLocked(records)
            publishLocked(records, cur.books, persons)
            true
        }
    }

    suspend fun resetPersonPin(personName: String) = withContext(Dispatchers.IO) {
        val key = MbCrypto.norm(personName)
        mutex.withLock {
            val cur = _state.value
            val persons = cur.persons.map {
                if (MbCrypto.norm(it.name) == key) it.copy(pinHash = "", pinSalt = "") else it
            }
            savePersonsLocked(persons)
            publishLocked(cur.records, cur.books, persons)
        }
    }

    suspend fun deletePerson(personName: String) = withContext(Dispatchers.IO) {
        val key = MbCrypto.norm(personName)
        mutex.withLock {
            val cur = _state.value
            val persons = cur.persons.filterNot { MbCrypto.norm(it.name) == key }
            savePersonsLocked(persons)
            publishLocked(cur.records, cur.books, persons)
        }
    }

    suspend fun updateRecord(
        id: String,
        mbNumber: String,
        workName: String,
        action: MbAction,
        personName: String,
        designation: String,
        phone: String,
        remarks: String,
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanMb = mbNumber.trim()
        val cleanPerson = personName.trim()
        if (cleanMb.isEmpty() || cleanPerson.isEmpty()) return@withContext false

        mutex.withLock {
            val cur = _state.value
            val records = cur.records.toMutableList()
            val idx = records.indexOfFirst { it.id == id }
            if (idx < 0) return@withLock false
            records[idx] = records[idx].copy(
                mbNumber = cleanMb,
                workName = workName.trim(),
                action = action,
                personName = cleanPerson,
                designation = designation.trim(),
                phone = phone.trim(),
                remarks = remarks.trim(),
            )
            saveRecordsLocked(records)
            publishLocked(records, cur.books, cur.persons)
            true
        }
    }

    suspend fun deleteRecord(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val cur = _state.value
            val victim = cur.records.firstOrNull { it.id == id } ?: return@withLock
            deleteMediaFiles(victim)
            val records = cur.records.filterNot { it.id == id }
            saveRecordsLocked(records)
            publishLocked(records, cur.books, cur.persons)
        }
    }

    /**
     * Merges a JSON backup safely (adds missing books, persons, and records without overwriting existing entries).
     */
    suspend fun importBackupJson(rawJson: String): ImportResult = withContext(Dispatchers.IO) {
        val root = JSONObject(rawJson)
        val inBooks = parseBooksArray(root.optJSONArray("books") ?: JSONArray())
        val inPersons = parsePersonsArray(root.optJSONArray("persons") ?: JSONArray())
        val inRecords = parseRecordsArray(root.optJSONArray("records") ?: JSONArray())

        var addedB = 0
        var addedP = 0
        var addedR = 0
        mutex.withLock {
            val cur = _state.value
            val books = cur.books.toMutableList()
            val bookKeys = books.mapTo(HashSet()) { MbCrypto.norm(it.mbNumber) }
            for (b in inBooks) {
                if (bookKeys.add(MbCrypto.norm(b.mbNumber))) {
                    books += b
                    addedB++
                }
            }
            val persons = cur.persons.toMutableList()
            val personKeys = persons.mapTo(HashSet()) { MbCrypto.norm(it.name) }
            for (p in inPersons) {
                if (personKeys.add(MbCrypto.norm(p.name))) {
                    persons += p
                    addedP++
                }
            }
            val records = cur.records.toMutableList()
            val recIds = records.mapTo(HashSet()) { it.id }
            for (r in inRecords) {
                if (recIds.add(r.id)) {
                    records += r
                    addedR++
                }
            }
            records.sortByDescending { it.timestamp }

            if (addedB > 0) saveBooksLocked(books)
            if (addedP > 0) savePersonsLocked(persons)
            if (addedR > 0) saveRecordsLocked(records)
            if (addedB + addedP + addedR > 0) {
                publishLocked(records, books, persons)
            }
        }
        ImportResult(addedB, addedP, addedR)
    }

    // ---- Internal Resilient Load & Atomic Backup Save ----

    private suspend fun loadAllInternal() = mutex.withLock {
        val records = loadArrayResilient(recordsFile) { parseRecordsArray(it) }
            .sortedByDescending { it.timestamp }
        val books = loadArrayResilient(booksFile) { parseBooksArray(it) }
        val persons = loadArrayResilient(personsFile) { parsePersonsArray(it) }
        publishLocked(records, books, persons)
    }

    private fun <T> loadArrayResilient(file: File, parser: (JSONArray) -> List<T>): List<T> {
        val primary = runCatching {
            if (file.exists() && file.length() > 0) parser(JSONArray(file.readText())) else null
        }.getOrNull()
        if (primary != null) return primary

        // Fallback to automatic .bak file if primary was interrupted mid-write
        val bak = File(file.parentFile, "${file.name}.bak")
        val recovered = runCatching {
            if (bak.exists() && bak.length() > 0) parser(JSONArray(bak.readText())) else null
        }.getOrNull()
        return recovered ?: emptyList()
    }

    private fun parseRecordsArray(arr: JSONArray): List<MbRecord> {
        val out = mutableListOf<MbRecord>()
        for (i in 0 until arr.length()) {
            runCatching {
                val o = arr.getJSONObject(i)
                val id = o.getString("id")
                val mb = o.getString("mbNumber")
                val person = o.getString("personName")
                val ts = o.getLong("timestamp")
                out += MbRecord(
                    id = id,
                    mbNumber = mb,
                    workName = o.optString("workName", ""),
                    action = MbAction.fromWire(o.optString("action", "ISSUE")),
                    personName = person,
                    designation = o.optString("designation", ""),
                    phone = o.optString("phone", ""),
                    remarks = o.optString("remarks", ""),
                    timestamp = ts,
                    // Only plain names of the app's own picture files (never paths like ../records.json)
                    signatureFile = o.optString("signatureFile", "").takeIf { isOwnMediaName(it, "sig_") },
                    photoFile = o.optString("photoFile", "").takeIf { isOwnMediaName(it, "photo_") },
                    pinVerified = o.optBoolean("pinVerified", false),
                    receiptCode = o.optString("receiptCode", "").ifBlank {
                        MbCrypto.receiptCode(id, mb, person, ts)
                    },
                )
            }
        }
        return out
    }

    private fun parseBooksArray(arr: JSONArray): List<MbBook> {
        val out = mutableListOf<MbBook>()
        val now = System.currentTimeMillis()
        for (i in 0 until arr.length()) {
            runCatching {
                val o = arr.getJSONObject(i)
                out += MbBook(
                    mbNumber = o.getString("mbNumber"),
                    workName = o.optString("workName", ""),
                    officeIssueDate = o.optString("officeIssueDate", ""),
                    totalPages = o.optString("totalPages", ""),
                    createdAt = o.optLong("createdAt", now),
                )
            }
        }
        return out
    }

    private fun parsePersonsArray(arr: JSONArray): List<PersonProfile> {
        val out = mutableListOf<PersonProfile>()
        val now = System.currentTimeMillis()
        for (i in 0 until arr.length()) {
            runCatching {
                val o = arr.getJSONObject(i)
                out += PersonProfile(
                    name = o.getString("name"),
                    designation = o.optString("designation", ""),
                    phone = o.optString("phone", ""),
                    pinHash = o.optString("pinHash", ""),
                    pinSalt = o.optString("pinSalt", ""),
                    createdAt = o.optLong("createdAt", now),
                )
            }
        }
        return out
    }

    private fun saveRecordsLocked(list: List<MbRecord>) {
        val arr = JSONArray()
        for (r in list) {
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("mbNumber", r.mbNumber)
                    .put("workName", r.workName)
                    .put("action", r.action.wire)
                    .put("personName", r.personName)
                    .put("designation", r.designation)
                    .put("phone", r.phone)
                    .put("remarks", r.remarks)
                    .put("timestamp", r.timestamp)
                    .put("signatureFile", r.signatureFile ?: "")
                    .put("photoFile", r.photoFile ?: "")
                    .put("pinVerified", r.pinVerified)
                    .put("receiptCode", r.receiptCode)
            )
        }
        writeAtomicWithBackup(recordsFile, arr.toString())
    }

    private fun saveBooksLocked(list: List<MbBook>) {
        val arr = JSONArray()
        for (b in list) {
            arr.put(
                JSONObject()
                    .put("mbNumber", b.mbNumber)
                    .put("workName", b.workName)
                    .put("officeIssueDate", b.officeIssueDate)
                    .put("totalPages", b.totalPages)
                    .put("createdAt", b.createdAt)
            )
        }
        writeAtomicWithBackup(booksFile, arr.toString())
    }

    private fun savePersonsLocked(list: List<PersonProfile>) {
        val arr = JSONArray()
        for (p in list) {
            arr.put(
                JSONObject()
                    .put("name", p.name)
                    .put("designation", p.designation)
                    .put("phone", p.phone)
                    .put("pinHash", p.pinHash)
                    .put("pinSalt", p.pinSalt)
                    .put("createdAt", p.createdAt)
            )
        }
        writeAtomicWithBackup(personsFile, arr.toString())
    }

    private fun writeAtomicWithBackup(target: File, content: String) {
        mbDir.mkdirs()
        if (target.exists() && target.length() > 2) {
            val bak = File(target.parentFile, "${target.name}.bak")
            runCatching { target.copyTo(bak, overwrite = true) }
        }
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun publishLocked(
        records: List<MbRecord>,
        books: List<MbBook>,
        persons: List<PersonProfile>,
    ) {
        val sorted = records.sortedByDescending { it.timestamp }
        val latestByMb = LinkedHashMap<String, MbRecord>()
        for (r in sorted) {
            val k = MbCrypto.norm(r.mbNumber)
            if (!latestByMb.containsKey(k)) latestByMb[k] = r
        }
        val allBookKeys = HashSet<String>()
        books.forEach { allBookKeys.add(MbCrypto.norm(it.mbNumber)) }
        latestByMb.keys.forEach { allBookKeys.add(it) }

        val givenIds = latestByMb.values
            .filter { it.action == MbAction.ISSUE }
            .mapTo(HashSet()) { it.id }

        val stats = MbStats(
            totalBooks = allBookKeys.size,
            givenOutCount = givenIds.size,
            withMeCount = (allBookKeys.size - givenIds.size).coerceAtLeast(0),
            currentlyGivenRecordIds = givenIds,
            latestByMb = latestByMb,
        )
        _state.value = MbState(
            loaded = true,
            records = sorted,
            books = books,
            persons = persons,
            stats = stats,
        )
        _changeEvents.tryEmit("mb")
    }

    private fun deleteMediaFiles(r: MbRecord) {
        r.signatureFile?.let { runCatching { File(mbDir, it).delete() } }
        r.photoFile?.let { runCatching { File(mbDir, it).delete() } }
    }

    private fun compressPhotoWithExif(src: File, dst: File): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / sample > 1280) sample *= 2

        val decoded = BitmapFactory.decodeFile(
            src.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return false

        val exif = runCatching { ExifInterface(src.absolutePath) }.getOrNull()
        val deg = when (exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val rotated = if (deg != 0f) {
            val m = Matrix().apply { postRotate(deg) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else decoded

        val finalBmp = if (maxOf(rotated.width, rotated.height) > 1024) {
            val scale = 1024f / maxOf(rotated.width, rotated.height)
            Bitmap.createScaledBitmap(
                rotated,
                (rotated.width * scale).toInt().coerceAtLeast(1),
                (rotated.height * scale).toInt().coerceAtLeast(1),
                true,
            ).also { if (it !== rotated) rotated.recycle() }
        } else rotated

        FileOutputStream(dst).use { out ->
            finalBmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }
        finalBmp.recycle()
        true
    }.getOrDefault(false)

    companion object {
        const val DIR_NAME = "mb"
        private const val CAMERA_CACHE_DIR = "mb_camera"
        private val SAFE_MEDIA_RE = Regex("^[a-zA-Z0-9_.-]+$")
    }
}
