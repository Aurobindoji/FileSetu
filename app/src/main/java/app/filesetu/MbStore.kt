package app.filesetu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * A single Measurement Book (माप-पुस्तिका / MB) handover transaction.
 * action: "ISSUE" (Given by Me / मैंने दी) or "RETURN" (Returned to Me / मुझे वापस मिली).
 */
data class MbRecord(
    val id: String,
    val mbNumber: String,
    val workName: String,
    val action: String,
    val personName: String,
    val designation: String,
    val phone: String,
    val remarks: String,
    val timestamp: Long,
    val signatureFile: String?,
    val photoFile: String?,
    val pinVerified: Boolean,
    val receiptCode: String = "",
) {
    val isGivenOut: Boolean get() = action == MbStore.ACTION_ISSUE

    fun actionLabel(en: Boolean): String = if (isGivenOut) {
        if (en) "Given by Me" else "मैंने दी"
    } else {
        if (en) "Returned to Me" else "मुझे वापस मिली"
    }

    fun shortBadge(en: Boolean): String = if (isGivenOut) {
        if (en) "GIVEN BY ME" else "मैंने दी"
    } else {
        if (en) "RETURNED TO ME" else "वापस मिली"
    }

    fun verificationSummary(en: Boolean): String {
        val parts = mutableListOf<String>()
        if (pinVerified) parts += if (en) "PIN Verified" else "PIN सत्यापित"
        if (!signatureFile.isNullOrBlank()) parts += if (en) "Signature" else "हस्ताक्षर"
        if (!photoFile.isNullOrBlank()) parts += if (en) "Photo" else "फ़ोटो"
        return if (parts.isEmpty()) (if (en) "Manual" else "सामान्य") else parts.joinToString(" + ")
    }
}

/** Master record of an MB issued to the user from the office. */
data class MbBook(
    val mbNumber: String,
    val workName: String = "",
    val officeIssueDate: String = "",
    val totalPages: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/** Combined status of an MB book: master metadata + latest handover + total handover count. */
data class MbBookState(
    val book: MbBook,
    val latest: MbRecord?,
    val historyCount: Int,
) {
    val isGivenOut: Boolean get() = latest?.isGivenOut == true
}

/** Registered person who takes/returns MBs, with their private salted SHA-256 PIN hash. */
data class PersonProfile(
    val name: String,
    val designation: String = "",
    val phone: String = "",
    val pinHash: String = "",
    val pinSalt: String = "",
    val createdAt: Long = System.currentTimeMillis(),
) {
    val hasPin: Boolean get() = pinHash.isNotBlank()
}

data class PersonSuggestion(
    val name: String,
    val designation: String,
    val phone: String,
    val hasPin: Boolean,
)

/** Persistent store for office Measurement Books (master list), handover history, person PINs, signatures and photos. */
object MbStore {
    const val ACTION_ISSUE = "ISSUE"
    const val ACTION_RETURN = "RETURN"

    private const val DIR_NAME = "mb"
    private const val RECORDS_FILE = "records.json"
    private const val BOOKS_FILE = "books.json"
    private const val PERSONS_FILE = "persons.json"
    private val SAFE_FILE_RE = Regex("^[a-zA-Z0-9_.-]+$")

    val records = MutableStateFlow<List<MbRecord>>(emptyList())
    val books = MutableStateFlow<List<MbBook>>(emptyList())
    val persons = MutableStateFlow<List<PersonProfile>>(emptyList())

    private var baseDir: File? = null
    private val lock = Any()

    fun init(ctx: Context) {
        synchronized(lock) {
            if (baseDir != null) return
            val dir = File(ctx.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }
            baseDir = dir
            records.value = loadRecords(dir)
            books.value = loadBooks(dir)
            persons.value = loadPersons(dir)
        }
    }

    fun mbDir(ctx: Context): File =
        baseDir ?: File(ctx.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    /** Creates a temporary file for the system camera app to write a full photo into. */
    fun createTempPhotoFile(ctx: Context): File =
        File(mbDir(ctx), "tmp_photo_${System.currentTimeMillis()}.jpg")

    /** Returns an existing signature or photo file safely (no path traversal). */
    fun mediaFile(ctx: Context, name: String): File? {
        if (!SAFE_FILE_RE.matches(name)) return null
        val f = File(mbDir(ctx), name)
        return if (f.exists() && f.isFile) f else null
    }

    private fun norm(s: String): String = s.trim().lowercase(Locale.ROOT)

    fun hashPin(personName: String, pin: String): String {
        val input = "filesetu_mb_pin_v1|${norm(personName)}|${pin.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun makeReceiptCode(id: String, mbNumber: String, personName: String, ts: Long): String {
        val raw = "$id|${norm(mbNumber)}|${norm(personName)}|$ts"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.take(3).joinToString("") { "%02X".format(it) }
        return "MB-$hex"
    }

    // ==================== Persons & PINs ====================

    fun findPerson(name: String): PersonProfile? {
        val key = norm(name)
        if (key.isEmpty()) return null
        return persons.value.find { norm(it.name) == key }
    }

    fun hasPin(name: String): Boolean = findPerson(name)?.hasPin == true

    fun verifyPersonPin(name: String, pin: String): Boolean {
        val p = findPerson(name) ?: return false
        if (!p.hasPin) return false
        val saltKey = p.pinSalt.ifBlank { p.name }
        return p.pinHash == hashPin(saltKey, pin)
    }

    fun savePerson(
        ctx: Context,
        name: String,
        designation: String,
        phone: String,
        newPin: String? = null,
    ): PersonProfile {
        init(ctx)
        val dir = mbDir(ctx)
        val cleanName = name.trim()
        val key = norm(cleanName)
        synchronized(lock) {
            val existing = persons.value.find { norm(it.name) == key }
            val salt = existing?.pinSalt?.ifBlank { norm(existing.name) } ?: key
            val updated = PersonProfile(
                name = existing?.name ?: cleanName,
                designation = designation.trim().ifBlank { existing?.designation ?: "" },
                phone = phone.trim().ifBlank { existing?.phone ?: "" },
                pinHash = when {
                    !newPin.isNullOrBlank() -> hashPin(salt, newPin)
                    else -> existing?.pinHash ?: ""
                },
                pinSalt = salt,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            )
            persons.update { list ->
                listOf(updated) + list.filterNot { norm(it.name) == key }
            }
            savePersons(dir, persons.value)
            return updated
        }
    }

    /** Edits an existing person (supports renaming, updating designation/phone, setting/resetting PIN). */
    fun updatePerson(
        ctx: Context,
        oldName: String,
        newName: String,
        designation: String,
        phone: String,
        resetPin: Boolean = false,
        newPin: String? = null,
    ): PersonProfile? {
        val cleanNew = newName.trim()
        if (cleanNew.isEmpty()) return null
        init(ctx)
        val dir = mbDir(ctx)
        val oldKey = norm(oldName)
        val newKey = norm(cleanNew)
        synchronized(lock) {
            val existing = persons.value.find { norm(it.name) == oldKey }
            val salt = existing?.pinSalt?.ifBlank { oldKey } ?: newKey
            val finalPinHash = when {
                !newPin.isNullOrBlank() -> hashPin(salt, newPin)
                resetPin -> ""
                else -> existing?.pinHash ?: ""
            }
            val updated = PersonProfile(
                name = cleanNew,
                designation = designation.trim(),
                phone = phone.trim(),
                pinHash = finalPinHash,
                pinSalt = salt,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            )
            persons.update { list ->
                listOf(updated) + list.filterNot { norm(it.name) == oldKey || norm(it.name) == newKey }
            }
            savePersons(dir, persons.value)
            if (oldKey.isNotEmpty() && oldKey != newKey) {
                records.update { list ->
                    list.map { r ->
                        if (norm(r.personName) == oldKey) r.copy(personName = cleanNew) else r
                    }
                }
                saveRecords(dir, records.value)
            }
            return updated
        }
    }

    fun resetPersonPin(ctx: Context, name: String) {
        init(ctx)
        val dir = mbDir(ctx)
        val key = norm(name)
        synchronized(lock) {
            persons.update { list ->
                list.map { p -> if (norm(p.name) == key) p.copy(pinHash = "") else p }
            }
            savePersons(dir, persons.value)
        }
    }

    fun deletePerson(ctx: Context, name: String) {
        init(ctx)
        val dir = mbDir(ctx)
        val key = norm(name)
        synchronized(lock) {
            persons.update { list -> list.filterNot { norm(it.name) == key } }
            savePersons(dir, persons.value)
        }
    }

    // ==================== Master Office MB Books ====================

    fun addOrUpdateBook(
        ctx: Context,
        mbNumber: String,
        workName: String = "",
        officeIssueDate: String = "",
        totalPages: String = "",
    ): MbBook? {
        val cleanNum = mbNumber.trim()
        if (cleanNum.isEmpty()) return null
        init(ctx)
        val dir = mbDir(ctx)
        val key = norm(cleanNum)
        synchronized(lock) {
            val existing = books.value.find { norm(it.mbNumber) == key }
            val updated = MbBook(
                mbNumber = cleanNum,
                workName = workName.trim().ifBlank { existing?.workName ?: "" },
                officeIssueDate = officeIssueDate.trim().ifBlank { existing?.officeIssueDate ?: "" },
                totalPages = totalPages.trim().ifBlank { existing?.totalPages ?: "" },
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            )
            books.update { list ->
                listOf(updated) + list.filterNot { norm(it.mbNumber) == key }
            }
            saveBooks(dir, books.value)
            return updated
        }
    }

    /**
     * Bulk adds office-issued MBs from multiline or comma-separated text.
     * Supports: "26L, 27L, 28L" OR one per line "26L - Road Work" / "26L : Drain".
     * Returns number of MBs added/updated.
     */
    fun addBooksBulk(ctx: Context, rawText: String, defaultOfficeDate: String = ""): Int {
        init(ctx)
        val dir = mbDir(ctx)
        val tokens = mutableListOf<Pair<String, String>>()
        for (line in rawText.split('\n', '\r')) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            // If line has commas and no " - " / " : " / " | " separator, split by comma
            val hasWorkSep = trimmed.contains(" - ") || trimmed.contains(" : ") || trimmed.contains("|")
            if (!hasWorkSep && trimmed.contains(',')) {
                for (part in trimmed.split(',')) {
                    val num = part.trim()
                    if (num.isNotEmpty()) tokens += num to ""
                }
            } else {
                val sep = when {
                    trimmed.contains("|") -> "|"
                    trimmed.contains(" - ") -> " - "
                    trimmed.contains(" : ") -> " : "
                    else -> null
                }
                if (sep != null) {
                    val num = trimmed.substringBefore(sep).trim()
                    val work = trimmed.substringAfter(sep).trim()
                    if (num.isNotEmpty()) tokens += num to work
                } else {
                    tokens += trimmed to ""
                }
            }
        }
        if (tokens.isEmpty()) return 0
        var count = 0
        synchronized(lock) {
            val map = LinkedHashMap<String, MbBook>()
            books.value.forEach { map[norm(it.mbNumber)] = it }
            val now = System.currentTimeMillis()
            for ((num, work) in tokens) {
                val key = norm(num)
                val existing = map[key]
                map[key] = MbBook(
                    mbNumber = existing?.mbNumber ?: num,
                    workName = work.ifBlank { existing?.workName ?: "" },
                    officeIssueDate = defaultOfficeDate.trim().ifBlank { existing?.officeIssueDate ?: "" },
                    totalPages = existing?.totalPages ?: "",
                    createdAt = existing?.createdAt ?: now,
                )
                count++
            }
            books.value = map.values.sortedByDescending { it.createdAt }
            saveBooks(dir, books.value)
        }
        return count
    }

    /** Edits an existing MB book (supports renaming MB number across handover history too). */
    fun updateBook(
        ctx: Context,
        oldMbNumber: String,
        newMbNumber: String,
        workName: String,
        officeIssueDate: String,
        totalPages: String,
    ): MbBook? {
        val cleanNew = newMbNumber.trim()
        if (cleanNew.isEmpty()) return null
        init(ctx)
        val dir = mbDir(ctx)
        val oldKey = norm(oldMbNumber)
        val newKey = norm(cleanNew)
        synchronized(lock) {
            val existing = books.value.find { norm(it.mbNumber) == oldKey }
            val updated = MbBook(
                mbNumber = cleanNew,
                workName = workName.trim(),
                officeIssueDate = officeIssueDate.trim(),
                totalPages = totalPages.trim(),
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            )
            books.update { list ->
                listOf(updated) + list.filterNot { norm(it.mbNumber) == oldKey || norm(it.mbNumber) == newKey }
            }
            saveBooks(dir, books.value)
            if (oldKey.isNotEmpty() && oldKey != newKey) {
                records.update { list ->
                    list.map { r ->
                        if (norm(r.mbNumber) == oldKey) r.copy(mbNumber = cleanNew) else r
                    }
                }
                saveRecords(dir, records.value)
            }
            return updated
        }
    }

    fun deleteBook(ctx: Context, mbNumber: String, deleteHistory: Boolean = false) {
        init(ctx)
        val dir = mbDir(ctx)
        val key = norm(mbNumber)
        synchronized(lock) {
            books.update { list -> list.filterNot { norm(it.mbNumber) == key } }
            saveBooks(dir, books.value)
            if (deleteHistory) {
                val victims = records.value.filter { norm(it.mbNumber) == key }
                records.update { list -> list.filterNot { norm(it.mbNumber) == key } }
                saveRecords(dir, records.value)
                victims.forEach { v ->
                    v.signatureFile?.let { runCatching { File(dir, it).delete() } }
                    v.photoFile?.let { runCatching { File(dir, it).delete() } }
                }
            }
        }
    }

    /** Returns every known MB (both Master Office MBs and any MB present in past history) with live status. */
    fun allBookStates(
        bookList: List<MbBook> = books.value,
        recordList: List<MbRecord> = records.value,
    ): List<MbBookState> {
        val byKey = LinkedHashMap<String, MbBook>()
        for (b in bookList) {
            byKey[norm(b.mbNumber)] = b
        }
        val recordsByKey = LinkedHashMap<String, MutableList<MbRecord>>()
        for (r in recordList) {
            val k = norm(r.mbNumber)
            if (k.isEmpty()) continue
            recordsByKey.getOrPut(k) { mutableListOf() }.add(r)
            if (!byKey.containsKey(k)) {
                byKey[k] = MbBook(mbNumber = r.mbNumber.trim(), workName = r.workName.trim(), createdAt = r.timestamp)
            } else {
                val cur = byKey[k]!!
                if (cur.workName.isBlank() && r.workName.isNotBlank()) {
                    byKey[k] = cur.copy(workName = r.workName.trim())
                }
            }
        }
        return byKey.entries.map { (k, book) ->
            val hist = recordsByKey[k].orEmpty()
            MbBookState(book = book, latest = hist.firstOrNull(), historyCount = hist.size)
        }.sortedWith(
            compareByDescending<MbBookState> { it.isGivenOut }
                .thenByDescending { it.latest?.timestamp ?: it.book.createdAt }
                .thenBy { it.book.mbNumber.lowercase(Locale.ROOT) },
        )
    }

    /** Returns complete chronological history (newest first) for a single MB number. */
    fun historyForMb(mbNumber: String, recordList: List<MbRecord> = records.value): List<MbRecord> {
        val key = norm(mbNumber)
        if (key.isEmpty()) return emptyList()
        return recordList.filter { norm(it.mbNumber) == key }.sortedByDescending { it.timestamp }
    }

    // ==================== Handover Transactions ====================

    fun addRecord(
        ctx: Context,
        mbNumber: String,
        workName: String,
        action: String,
        personName: String,
        designation: String,
        phone: String,
        remarks: String,
        signatureBitmap: Bitmap?,
        tempPhotoFile: File?,
        pinVerified: Boolean,
        newPersonPin: String? = null,
    ): MbRecord {
        init(ctx)
        val dir = mbDir(ctx)
        val id = UUID.randomUUID().toString().take(10)
        val ts = System.currentTimeMillis()
        val sigName = if (signatureBitmap != null) {
            val fname = "sig_$id.png"
            val target = File(dir, fname)
            runCatching {
                FileOutputStream(target).use { out ->
                    signatureBitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                fname
            }.getOrNull()
        } else null

        val photoName = if (tempPhotoFile != null && tempPhotoFile.exists() && tempPhotoFile.length() > 0L) {
            val fname = "photo_$id.jpg"
            val target = File(dir, fname)
            val ok = compressPhoto(tempPhotoFile, target)
            runCatching { tempPhotoFile.delete() }
            if (ok) fname else null
        } else null

        val cleanMb = mbNumber.trim()
        val cleanWork = workName.trim()
        val cleanPerson = personName.trim()

        // Ensure MB is in master books and person profile is updated (with PIN if newly set)
        addOrUpdateBook(ctx, cleanMb, cleanWork)
        savePerson(ctx, cleanPerson, designation, phone, newPin = newPersonPin)

        val rec = MbRecord(
            id = id,
            mbNumber = cleanMb,
            workName = cleanWork,
            action = if (action == ACTION_RETURN) ACTION_RETURN else ACTION_ISSUE,
            personName = cleanPerson,
            designation = designation.trim(),
            phone = phone.trim(),
            remarks = remarks.trim(),
            timestamp = ts,
            signatureFile = sigName,
            photoFile = photoName,
            pinVerified = pinVerified,
            receiptCode = makeReceiptCode(id, cleanMb, cleanPerson, ts),
        )
        synchronized(lock) {
            records.update { listOf(rec) + it }
            saveRecords(dir, records.value)
        }
        return rec
    }

    /** Edits fields of an existing handover record (preserving original timestamp, signature, photo & receipt code). */
    fun updateRecord(
        ctx: Context,
        id: String,
        mbNumber: String,
        workName: String,
        action: String,
        personName: String,
        designation: String,
        phone: String,
        remarks: String,
    ): MbRecord? {
        init(ctx)
        val dir = mbDir(ctx)
        var updatedRec: MbRecord? = null
        synchronized(lock) {
            records.update { list ->
                list.map { r ->
                    if (r.id == id) {
                        r.copy(
                            mbNumber = mbNumber.trim(),
                            workName = workName.trim(),
                            action = if (action == ACTION_RETURN) ACTION_RETURN else ACTION_ISSUE,
                            personName = personName.trim(),
                            designation = designation.trim(),
                            phone = phone.trim(),
                            remarks = remarks.trim(),
                        ).also { updatedRec = it }
                    } else r
                }
            }
            saveRecords(dir, records.value)
        }
        updatedRec?.let {
            addOrUpdateBook(ctx, it.mbNumber, it.workName)
            savePerson(ctx, it.personName, it.designation, it.phone)
        }
        return updatedRec
    }

    fun deleteRecord(ctx: Context, id: String) {
        init(ctx)
        val dir = mbDir(ctx)
        synchronized(lock) {
            val victim = records.value.find { it.id == id }
            records.update { list -> list.filterNot { it.id == id } }
            saveRecords(dir, records.value)
            victim?.signatureFile?.let { runCatching { File(dir, it).delete() } }
            victim?.photoFile?.let { runCatching { File(dir, it).delete() } }
        }
    }

    fun latestByBook(list: List<MbRecord> = records.value): List<MbRecord> {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<MbRecord>()
        for (r in list) {
            val key = norm(r.mbNumber)
            if (key.isNotEmpty() && seen.add(key)) out += r
        }
        return out
    }

    fun currentlyGivenOut(list: List<MbRecord> = records.value): List<MbRecord> =
        latestByBook(list).filter { it.isGivenOut }

    // ==================== Autocomplete Dropdown Suggestions ====================

    fun personSuggestions(
        personList: List<PersonProfile> = persons.value,
        recordList: List<MbRecord> = records.value,
    ): List<PersonSuggestion> {
        val map = LinkedHashMap<String, PersonSuggestion>()
        for (p in personList) {
            val k = norm(p.name)
            if (k.isNotEmpty()) {
                map[k] = PersonSuggestion(p.name, p.designation, p.phone, p.hasPin)
            }
        }
        for (r in recordList) {
            val k = norm(r.personName)
            if (k.isNotEmpty() && !map.containsKey(k)) {
                map[k] = PersonSuggestion(r.personName.trim(), r.designation.trim(), r.phone.trim(), false)
            }
        }
        return map.values.toList()
    }

    fun workSuggestions(
        bookList: List<MbBook> = books.value,
        recordList: List<MbRecord> = records.value,
    ): List<String> {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<String>()
        for (r in recordList) {
            val w = r.workName.trim()
            if (w.isNotEmpty() && seen.add(norm(w))) out += w
        }
        for (b in bookList) {
            val w = b.workName.trim()
            if (w.isNotEmpty() && seen.add(norm(w))) out += w
        }
        return out
    }

    fun designationSuggestions(
        personList: List<PersonProfile> = persons.value,
        recordList: List<MbRecord> = records.value,
    ): List<String> {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<String>()
        for (r in recordList) {
            val d = r.designation.trim()
            if (d.isNotEmpty() && seen.add(norm(d))) out += d
        }
        for (p in personList) {
            val d = p.designation.trim()
            if (d.isNotEmpty() && seen.add(norm(d))) out += d
        }
        for (d in listOf("JE", "AE", "EE", "Clerk", "Contractor", "लिपिक", "ठेकेदार")) {
            if (seen.add(norm(d))) out += d
        }
        return out
    }

    fun phoneSuggestions(
        personList: List<PersonProfile> = persons.value,
        recordList: List<MbRecord> = records.value,
    ): List<String> {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<String>()
        for (r in recordList) {
            val p = r.phone.trim()
            if (p.isNotEmpty() && seen.add(p)) out += p
        }
        for (p in personList) {
            val ph = p.phone.trim()
            if (ph.isNotEmpty() && seen.add(ph)) out += ph
        }
        return out
    }

    fun remarkSuggestions(recordList: List<MbRecord> = records.value): List<String> {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<String>()
        for (r in recordList) {
            val rm = r.remarks.trim()
            if (rm.isNotEmpty() && seen.add(norm(rm))) out += rm
        }
        return out
    }

    /** Formats a clean handover proof receipt ready to share on WhatsApp/SMS with the recipient. */
    fun buildReceiptText(r: MbRecord, en: Boolean): String {
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        val code = r.receiptCode.ifBlank { makeReceiptCode(r.id, r.mbNumber, r.personName, r.timestamp) }
        return if (en) {
            buildString {
                appendLine("📒 Measurement Book (MB) Receipt")
                appendLine("Receipt ID: $code")
                appendLine("MB No.: ${r.mbNumber}")
                if (r.workName.isNotBlank()) appendLine("Work: ${r.workName}")
                appendLine("Status: ${r.actionLabel(true)}")
                appendLine("Person: ${r.personName}" + if (r.designation.isNotBlank()) " (${r.designation})" else "")
                appendLine("Date & Time: ${fmt.format(Date(r.timestamp))}")
                appendLine("Verification: ${r.verificationSummary(true)}")
                if (r.remarks.isNotBlank()) appendLine("Remarks: ${r.remarks}")
                append("— Recorded via FileSetu")
            }
        } else {
            buildString {
                appendLine("📒 माप-पुस्तिका (MB) लेन-देन रसीद")
                appendLine("रसीद क्र.: $code")
                appendLine("MB क्र.: ${r.mbNumber}")
                if (r.workName.isNotBlank()) appendLine("कार्य: ${r.workName}")
                appendLine("स्थिति: ${r.actionLabel(false)}")
                appendLine("व्यक्ति: ${r.personName}" + if (r.designation.isNotBlank()) " (${r.designation})" else "")
                appendLine("तारीख व समय: ${fmt.format(Date(r.timestamp))}")
                appendLine("सत्यापन: ${r.verificationSummary(false)}")
                if (r.remarks.isNotBlank()) appendLine("टिप्पणी: ${r.remarks}")
                append("— FileSetu द्वारा दर्ज")
            }
        }
    }

    // ==================== PC Web API & Export ====================

    fun toApiJson(): String {
        val all = records.value
        val states = allBookStates(books.value, all)
        val givenOut = states.filter { it.isGivenOut }
        val withMe = states.filter { !it.isGivenOut }
        val items = all.joinToString(",") { r ->
            """{"id":${TransferServer.js(r.id)},"mbNumber":${TransferServer.js(r.mbNumber)},"workName":${TransferServer.js(r.workName)},"action":${TransferServer.js(r.action)},"personName":${TransferServer.js(r.personName)},"designation":${TransferServer.js(r.designation)},"phone":${TransferServer.js(r.phone)},"remarks":${TransferServer.js(r.remarks)},"timestamp":${r.timestamp},"signatureFile":${r.signatureFile?.let { TransferServer.js(it) } ?: "null"},"photoFile":${r.photoFile?.let { TransferServer.js(it) } ?: "null"},"pinVerified":${r.pinVerified},"receiptCode":${TransferServer.js(r.receiptCode)}}"""
        }
        val bookItems = states.joinToString(",") { s ->
            """{"mbNumber":${TransferServer.js(s.book.mbNumber)},"workName":${TransferServer.js(s.book.workName)},"officeIssueDate":${TransferServer.js(s.book.officeIssueDate)},"totalPages":${TransferServer.js(s.book.totalPages)},"isGivenOut":${s.isGivenOut},"currentHolder":${TransferServer.js(if (s.isGivenOut) (s.latest?.personName ?: "") else "")},"lastTime":${s.latest?.timestamp ?: s.book.createdAt},"historyCount":${s.historyCount}}"""
        }
        val givenIds = givenOut.mapNotNull { it.latest?.id }.joinToString(",") { TransferServer.js(it) }
        return """{"total":${all.size},"totalBooks":${states.size},"givenCount":${givenOut.size},"withMeCount":${withMe.size},"givenIds":[$givenIds],"books":[$bookItems],"records":[$items]}"""
    }

    /** Generates a UTF-8 BOM Excel-compatible CSV of all MB transactions (optionally filtered to one MB). */
    fun buildCsv(en: Boolean, mbFilter: String? = null): ByteArray {
        val fmt = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.getDefault())
        val list = if (mbFilter.isNullOrBlank()) records.value else historyForMb(mbFilter)
        val sb = StringBuilder()
        if (en) {
            sb.appendLine("Date & Time,Receipt ID,MB Number,Work Name,Status,Person Name,Designation,Phone,Verification,Remarks")
        } else {
            sb.appendLine("तारीख व समय,रसीद क्र.,माप-पुस्तिका क्र.,कार्य का नाम,स्थिति,व्यक्ति का नाम,पदनाम,मोबाइल,सत्यापन,टिप्पणी")
        }
        for (r in list) {
            val row = listOf(
                fmt.format(Date(r.timestamp)),
                r.receiptCode,
                r.mbNumber,
                r.workName,
                r.actionLabel(en),
                r.personName,
                r.designation,
                r.phone,
                r.verificationSummary(en),
                r.remarks,
            ).joinToString(",") { csvCell(it) }
            sb.appendLine(row)
        }
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        return bom + sb.toString().toByteArray(Charsets.UTF_8)
    }

    /** Generates a clean A4-printable HTML report (Save as PDF / Print from PC browser). */
    fun buildPrintableReportHtml(en: Boolean, mbFilter: String? = null): String {
        val list = if (mbFilter.isNullOrBlank()) records.value else historyForMb(mbFilter)
        val states = allBookStates(books.value, records.value)
        val givenCount = states.count { it.isGivenOut }
        val withMeCount = states.count { !it.isGivenOut }
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        val nowStr = fmt.format(Date())
        fun esc(s: String) = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

        val title = when {
            !mbFilter.isNullOrBlank() && en -> "Measurement Book History — MB ${esc(mbFilter)}"
            !mbFilter.isNullOrBlank() -> "माप-पुस्तिका इतिहास — MB ${esc(mbFilter)}"
            en -> "Measurement Book (MB) Handover Register"
            else -> "माप-पुस्तिका (MB) लेन-देन रजिस्टर"
        }

        val rowsHtml = if (list.isEmpty()) {
            """<tr><td colspan="8" style="text-align:center;color:#666;padding:24px">${if (en) "No records yet." else "अभी कोई रिकॉर्ड दर्ज नहीं है।"}</td></tr>"""
        } else {
            list.mapIndexed { idx, r ->
                val badge = if (r.isGivenOut) {
                    """<span class="b iss">${esc(r.shortBadge(en))}</span>"""
                } else {
                    """<span class="b ret">${esc(r.shortBadge(en))}</span>"""
                }
                val sigCell = buildString {
                    if (!r.signatureFile.isNullOrBlank()) {
                        append("""<img class="sig" src="/api/mb/file/${esc(r.signatureFile)}" alt="sig">""")
                    }
                    if (!r.photoFile.isNullOrBlank()) {
                        append("""<img class="ph" src="/api/mb/file/${esc(r.photoFile)}" alt="photo">""")
                    }
                    if (isEmpty()) append("—")
                }
                val personInfo = buildString {
                    append("<b>${esc(r.personName)}</b>")
                    if (r.designation.isNotBlank()) append("<br><span class=\"sub\">${esc(r.designation)}</span>")
                    if (r.phone.isNotBlank()) append("<br><span class=\"sub\">${esc(r.phone)}</span>")
                }
                val codeHtml = if (r.receiptCode.isNotBlank()) "<br><span class=\"sub\">${esc(r.receiptCode)}</span>" else ""
                """<tr>
                    <td>${idx + 1}</td>
                    <td><b>${esc(r.mbNumber)}</b>${if (r.workName.isNotBlank()) "<br><span class=\"sub\">${esc(r.workName)}</span>" else ""}$codeHtml</td>
                    <td>$badge</td>
                    <td>$personInfo</td>
                    <td>${esc(fmt.format(Date(r.timestamp)))}</td>
                    <td>${esc(r.verificationSummary(en))}</td>
                    <td>$sigCell</td>
                    <td>${esc(r.remarks.ifBlank { "—" })}</td>
                </tr>"""
            }.joinToString("\n")
        }

        return """<!doctype html>
<html lang="${if (en) "en" else "hi"}">
<head>
<meta charset="utf-8">
<title>$title</title>
<style>
  body { font-family: "Segoe UI", "Nirmala UI", "Mangal", sans-serif; color:#1d2433; margin:20px; }
  h1 { margin:0 0 4px; font-size:20px; color:#1565c0; }
  .meta { color:#555; font-size:13px; margin-bottom:14px; display:flex; justify-content:space-between; flex-wrap:wrap; gap:8px; }
  .stats { display:flex; gap:12px; margin-bottom:14px; flex-wrap:wrap; }
  .stat { border:1px solid #d5dce6; border-radius:6px; padding:6px 12px; font-size:13px; background:#f7f9fc; }
  .toolbar { margin-bottom:14px; display:flex; gap:8px; }
  button { background:#1565c0; color:#fff; border:0; border-radius:6px; padding:8px 16px; font-size:14px; cursor:pointer; }
  table { width:100%; border-collapse:collapse; font-size:12.5px; }
  th, td { border:1px solid #cbd3df; padding:7px 8px; text-align:left; vertical-align:top; }
  th { background:#eef3fa; font-weight:600; }
  .sub { color:#5a6475; font-size:11.5px; }
  .b { display:inline-block; padding:2px 7px; border-radius:4px; font-size:11px; font-weight:600; }
  .b.iss { background:#fff3e0; color:#e65100; border:1px solid #ffcc80; }
  .b.ret { background:#e8f5e9; color:#2e7d32; border:1px solid #a5d6a7; }
  img.sig { max-width:110px; max-height:48px; border:1px solid #ddd; background:#fff; display:block; margin-bottom:4px; }
  img.ph { max-width:64px; max-height:64px; border:1px solid #ddd; border-radius:4px; object-fit:cover; }
  @media print {
    .toolbar { display:none; }
    body { margin:8px; }
    tr { page-break-inside:avoid; }
  }
</style>
</head>
<body>
<div class="toolbar">
  <button onclick="window.print()">🖨️ ${if (en) "Print / Save as PDF" else "प्रिंट / PDF सेव करें"}</button>
</div>
<h1>$title</h1>
<div class="meta">
  <span>FileSetu</span>
  <span>${if (en) "Generated" else "रिपोर्ट समय"}: $nowStr</span>
</div>
<div class="stats">
  <div class="stat">${if (en) "Given by Me (Out)" else "बाहर (मैंने दी)"}: <b>$givenCount</b></div>
  <div class="stat">${if (en) "With Me" else "मेरे पास"}: <b>$withMeCount</b></div>
  <div class="stat">${if (en) "Total MBs" else "कुल MB"}: <b>${states.size}</b></div>
  <div class="stat">${if (en) "Entries Shown" else "दर्ज लेन-देन"}: <b>${list.size}</b></div>
</div>
<table>
  <thead>
    <tr>
      <th>#</th>
      <th>${if (en) "MB No. & Work" else "माप-पुस्तिका क्र. व कार्य"}</th>
      <th>${if (en) "Status" else "स्थिति"}</th>
      <th>${if (en) "Person" else "व्यक्ति"}</th>
      <th>${if (en) "Date & Time" else "तारीख व समय"}</th>
      <th>${if (en) "Verification" else "सत्यापन"}</th>
      <th>${if (en) "Signature / Photo" else "हस्ताक्षर / फ़ोटो"}</th>
      <th>${if (en) "Remarks" else "टिप्पणी"}</th>
    </tr>
  </thead>
  <tbody>$rowsHtml</tbody>
</table>
</body>
</html>"""
    }

    private fun csvCell(v: String): String {
        val clean = v.replace("\r", " ").replace("\n", " ")
        return if (clean.contains(',') || clean.contains('"')) "\"${clean.replace("\"", "\"\"")}\"" else clean
    }

    private fun compressPhoto(src: File, dst: File): Boolean = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, opts)
        val maxDim = 1024
        var sample = 1
        while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) sample *= 2
        val raw = BitmapFactory.decodeFile(src.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return false
        val rotation = runCatching {
            when (ExifInterface(src.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)

        val scale = minOf(1f, maxDim.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1))
        val m = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0f) postRotate(rotation)
        }
        val finalBmp = if (scale < 1f || rotation != 0f) {
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also {
                if (it !== raw) raw.recycle()
            }
        } else raw
        FileOutputStream(dst).use { out ->
            finalBmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }
        finalBmp.recycle()
        true
    }.getOrDefault(false)

    // ==================== Disk I/O ====================

    private fun atomicWrite(dir: File, filename: String, content: String) {
        val tmp = File(dir, "$filename.tmp")
        val target = File(dir, filename)
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun loadRecords(dir: File): List<MbRecord> {
        val file = File(dir, RECORDS_FILE)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val id = o.getString("id")
                val mbNumber = o.getString("mbNumber")
                val personName = o.getString("personName")
                val ts = o.getLong("timestamp")
                MbRecord(
                    id = id,
                    mbNumber = mbNumber,
                    workName = o.optString("workName", ""),
                    action = o.optString("action", ACTION_ISSUE),
                    personName = personName,
                    designation = o.optString("designation", ""),
                    phone = o.optString("phone", ""),
                    remarks = o.optString("remarks", ""),
                    timestamp = ts,
                    signatureFile = o.optString("signatureFile", "").ifBlank { null },
                    photoFile = o.optString("photoFile", "").ifBlank { null },
                    pinVerified = o.optBoolean("pinVerified", false),
                    receiptCode = o.optString("receiptCode", "").ifBlank { makeReceiptCode(id, mbNumber, personName, ts) },
                )
            }.sortedByDescending { it.timestamp }
        }.getOrDefault(emptyList())
    }

    private fun saveRecords(dir: File, list: List<MbRecord>) {
        val arr = JSONArray()
        for (r in list) {
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("mbNumber", r.mbNumber)
                    .put("workName", r.workName)
                    .put("action", r.action)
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
        atomicWrite(dir, RECORDS_FILE, arr.toString())
    }

    private fun loadBooks(dir: File): List<MbBook> {
        val file = File(dir, BOOKS_FILE)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                MbBook(
                    mbNumber = o.getString("mbNumber"),
                    workName = o.optString("workName", ""),
                    officeIssueDate = o.optString("officeIssueDate", ""),
                    totalPages = o.optString("totalPages", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveBooks(dir: File, list: List<MbBook>) {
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
        atomicWrite(dir, BOOKS_FILE, arr.toString())
    }

    private fun loadPersons(dir: File): List<PersonProfile> {
        val file = File(dir, PERSONS_FILE)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PersonProfile(
                    name = o.getString("name"),
                    designation = o.optString("designation", ""),
                    phone = o.optString("phone", ""),
                    pinHash = o.optString("pinHash", ""),
                    pinSalt = o.optString("pinSalt", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun savePersons(dir: File, list: List<PersonProfile>) {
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
        atomicWrite(dir, PERSONS_FILE, arr.toString())
    }
}
