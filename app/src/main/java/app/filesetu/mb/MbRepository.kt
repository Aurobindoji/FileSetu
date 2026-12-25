package app.filesetu.mb

import app.filesetu.core.Formatters
import app.filesetu.core.SafeFile
import app.filesetu.transfer.PinGuard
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
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * The measurement-book register in [dir]: `records.json`, `books.json`, `persons.json` and the
 * signature and photo files, in the format of every earlier version.
 */
class MbRepository(
    private val dir: File,
    private val cameraDir: File,
    scope: CoroutineScope,
    clock: () -> Long,
    /** Shrinks a camera picture into the register; false when it cannot be read. */
    private val shrinkPhoto: (from: File, to: File) -> Boolean,
) {
    private val lock = Mutex()
    private val recordsFile = SafeFile(File(dir, "records.json"))
    private val booksFile = SafeFile(File(dir, "books.json"))
    private val personsFile = SafeFile(File(dir, "persons.json"))
    private val autoDir = File(dir, "auto_backup")
    private val guard = PinGuard(clock) {}

    private val _state = MutableStateFlow(MbState())
    val state: StateFlow<MbState> = _state.asStateFlow()

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val changes: SharedFlow<Unit> = _changes.asSharedFlow()

    init {
        scope.launch(Dispatchers.IO) { change { it } }
        scope.launch(Dispatchers.IO) { cleanCamera() }
    }

    // ---- reading and saving

    private fun loadAll(): MbState = MbState(
        loaded = true,
        records = recordsFile.load { MbJson.records(JSONArray(it)) }.orEmpty(),
        books = booksFile.load { MbJson.books(JSONArray(it)) }.orEmpty(),
        persons = personsFile.load { MbJson.persons(JSONArray(it)) }.orEmpty(),
    )

    /**
     * The only way to change the register. The files are read before the first change, whoever comes
     * first: a new entry must never be saved over a register that was not loaded yet. What cannot
     * be saved is not shown either.
     */
    private suspend fun change(f: (MbState) -> MbState?): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            var cur = _state.value
            if (!cur.loaded) {
                cur = loadAll()
                _state.value = cur
                runCatching { autoBackup(cur) }
            }
            val next = f(cur) ?: return@withLock false
            // Persons and books first: an entry without its person is worse than a person without an entry.
            if (next.persons !== cur.persons) personsFile.save(MbJson.ofPersons(next.persons).toString())
            if (next.books !== cur.books) booksFile.save(MbJson.ofBooks(next.books).toString())
            if (next.records != cur.records) recordsFile.save(MbJson.ofRecords(next.records).toString())
            _state.value = next
            _changes.tryEmit(Unit)
            true
        }
    }

    private fun MbState.with(
        records: List<MbRecord> = this.records,
        books: List<MbBook> = this.books,
        persons: List<PersonProfile> = this.persons,
    ) = MbState(true, records, books, persons)

    /** Replaces the first match, or adds a new item in front. */
    private fun <T> List<T>.upsert(match: (T) -> Boolean, make: (old: T?) -> T): List<T> {
        val i = indexOfFirst(match)
        return if (i < 0) listOf(make(null)) + this else toMutableList().also { it[i] = make(this[i]) }
    }

    private fun sameKey(a: String, b: String) = MbCrypto.norm(a) == MbCrypto.norm(b)

    // ---- pictures

    fun mediaFile(name: String): File? = File(dir, name).takeIf { MbJson.isPictureName(name) && it.isFile }

    fun newCameraFile(): File {
        cameraDir.mkdirs()
        return File(cameraDir, "cam_${System.currentTimeMillis()}.jpg")
    }

    private fun cleanCamera() {
        val hourAgo = System.currentTimeMillis() - 3_600_000
        cameraDir.listFiles()?.filter { it.lastModified() < hourAgo }?.forEach { it.delete() }
        dir.listFiles()?.filter { it.name.startsWith("tmp_photo_") }?.forEach { it.delete() }
    }

    // ---- handovers

    suspend fun addRecord(e: MbEntryInput): MbRecord {
        val id = UUID.randomUUID().toString().replace("-", "").take(10)
        val now = System.currentTimeMillis()
        val r = withContext(Dispatchers.IO) {
            dir.mkdirs()
            val sig = e.signaturePng?.let { png -> "sig_$id.png".also { File(dir, it).writeBytes(png) } }
            val photo = e.photo?.takeIf { it.length() > 0 }?.let { from ->
                // A photo that was taken but cannot be kept must not vanish silently.
                "photo_$id.jpg".also { check(shrinkPhoto(from, File(dir, it))) { "photo" } }
            }
            val mb = e.mbNumber.trim()
            val person = e.personName.trim()
            MbRecord(
                id, mb, e.workName.trim(), e.action, person, e.designation.trim(), e.phone.trim(), e.remarks.trim(),
                now, sig, photo, e.pinVerified, MbCrypto.receiptCode(id, mb, person, now),
            )
        }
        try {
            change { s ->
                s.with(
                    records = listOf(r) + s.records,
                    books = s.books.upsert({ sameKey(it.mbNumber, r.mbNumber) }) { old ->
                        old?.copy(workName = old.workName.ifBlank { r.workName }) ?: MbBook(r.mbNumber, r.workName, createdAt = now)
                    },
                    persons = s.persons.upsert({ sameKey(it.name, r.personName) }) { old ->
                        (old ?: PersonProfile(r.personName, createdAt = now)).let {
                            it.copy(designation = r.designation.ifBlank { it.designation }, phone = r.phone.ifBlank { it.phone })
                        }.withPin(e.newPin)
                    },
                )
            }
        } catch (t: Throwable) {
            deletePictures(r)
            throw t
        }
        e.photo?.delete()
        return r
    }

    /** Changes an entry and marks it as changed, because PIN, signature and photo belong to the old text. */
    suspend fun updateRecord(new: MbRecord): Boolean {
        if (new.mbNumber.isBlank() || new.personName.isBlank()) return false
        return change { s ->
            val old = s.records.firstOrNull { it.id == new.id } ?: return@change null
            if (new == old) return@change s
            val marked = new.copy(mbNumber = new.mbNumber.trim(), personName = new.personName.trim(), editedAt = System.currentTimeMillis())
            s.with(records = s.records.map { if (it.id == new.id) marked else it })
        }
    }

    suspend fun deleteRecord(id: String) {
        var gone: MbRecord? = null
        change { s ->
            gone = s.records.firstOrNull { it.id == id }
            s.with(records = s.records.filterNot { it.id == id })
        }
        gone?.let(::deletePictures) // only after the entry is really gone
    }

    private fun deletePictures(r: MbRecord) =
        listOfNotNull(r.signatureFile, r.photoFile).forEach { File(dir, it).delete() }

    // ---- books

    /** Adds or changes a book. False when [new] would take the number of another book. */
    suspend fun saveBook(oldNumber: String?, new: MbBook): Boolean {
        val b = new.copy(mbNumber = new.mbNumber.trim(), workName = new.workName.trim())
        if (b.mbNumber.isEmpty()) return false
        return change { s ->
            val renamed = oldNumber != null && !sameKey(oldNumber, b.mbNumber)
            if (renamed && (s.findBook(b.mbNumber) != null || s.latestFor(b.mbNumber) != null)) return@change null
            val key = oldNumber ?: b.mbNumber
            s.with(
                books = s.books.upsert({ sameKey(it.mbNumber, key) }) { old ->
                    b.copy(createdAt = old?.createdAt ?: System.currentTimeMillis())
                },
                records = if (oldNumber == null || oldNumber == b.mbNumber) s.records else s.records.map {
                    if (sameKey(it.mbNumber, oldNumber)) it.copy(mbNumber = b.mbNumber) else it
                },
            )
        }
    }

    /** "101, 102" or one "number - work" per line. Returns how many were new. */
    suspend fun addBooks(text: String, officeIssueDate: String): Int {
        val wanted = parseBooks(text)
        var added = 0
        change { s ->
            val have = s.books.mapTo(HashSet()) { MbCrypto.norm(it.mbNumber) }
            val now = System.currentTimeMillis()
            val new = wanted.filter { have.add(MbCrypto.norm(it.first)) }
                .map { (n, w) -> MbBook(n, w, officeIssueDate.trim(), createdAt = now) }
            added = new.size
            if (new.isEmpty()) null else s.with(books = new + s.books)
        }
        return added
    }

    suspend fun deleteBook(number: String, withHistory: Boolean) {
        var gone = emptyList<MbRecord>()
        change { s ->
            if (withHistory) gone = s.timeline(number)
            s.with(
                books = s.books.filterNot { sameKey(it.mbNumber, number) },
                records = if (withHistory) s.records - gone.toSet() else s.records,
            )
        }
        gone.forEach(::deletePictures)
    }

    // ---- persons and their PINs

    private fun PersonProfile.withPin(pin: String?): PersonProfile {
        if (pin?.length != 4) return this
        // The salt stays when a person is renamed, so that the PIN stays valid.
        val salt = pinSalt.ifBlank { name }
        return copy(pinHash = MbCrypto.hashPin(salt, pin), pinSalt = salt)
    }

    /** Adds or changes a person. False when the new name belongs to somebody else. */
    suspend fun savePerson(
        oldName: String?, name: String, designation: String, phone: String, newPin: String? = null, clearPin: Boolean = false,
    ): Boolean {
        val clean = name.trim().ifEmpty { return false }
        return change { s ->
            if (oldName == null || !sameKey(oldName, clean)) {
                if (s.findPerson(clean) != null) return@change null
            }
            val key = oldName ?: clean
            s.with(
                persons = s.persons.upsert({ sameKey(it.name, key) }) { old ->
                    val base = old ?: PersonProfile(clean, createdAt = System.currentTimeMillis())
                    val salted = if (base.hasPin) base.copy(pinSalt = base.pinSalt.ifBlank { base.name }) else base.copy(pinSalt = "")
                    val p = salted.copy(name = clean, designation = designation.trim(), phone = phone.trim())
                    if (clearPin) p.copy(pinHash = "", pinSalt = "") else p.withPin(newPin)
                },
                records = if (oldName == null || oldName == clean) s.records else s.records.map {
                    if (sameKey(it.personName, oldName)) it.copy(personName = clean) else it
                },
            )
        }
    }

    suspend fun resetPin(name: String) {
        change { s -> s.with(persons = s.persons.map { if (sameKey(it.name, name)) it.copy(pinHash = "", pinSalt = "") else it }) }
    }

    suspend fun deletePerson(name: String) {
        change { s -> s.with(persons = s.persons.filterNot { sameKey(it.name, name) }) }
    }

    /** Checks a person's PIN; after 5 wrong ones it has to rest, longer each time. */
    fun checkPin(p: PersonProfile, pin: String): PinGuard.Verdict =
        guard.check(MbCrypto.norm(p.name), MbCrypto.hashFor(p, pin), p.pinHash)

    fun pinWaitSeconds(p: PersonProfile): Long = guard.secondsToWait(MbCrypto.norm(p.name))

    // ---- backups

    /** One copy of the register per day, the last 7 days, for mistakes noticed later. */
    private fun autoBackup(s: MbState) {
        if (s.records.isEmpty() && s.books.isEmpty() && s.persons.isEmpty()) return
        val today = File(autoDir, "${Formatters.todayKey()}.json")
        if (today.exists()) return
        SafeFile(today).save(MbExporter.json(s, withPins = true))
        autoBackups().drop(7).forEach { File(autoDir, "$it.json").delete() }
    }

    /** Days with a copy, newest first. */
    fun autoBackups(): List<String> =
        autoDir.list().orEmpty().filter { it.endsWith(".json") }.map { it.removeSuffix(".json") }.sortedDescending()

    suspend fun restoreAuto(day: String): ImportResult = File(autoDir, "$day.json").inputStream().use { import(it) }

    /**
     * Merges a backup, with pictures (ZIP) or without (JSON). It only adds what is missing and never
     * changes what is there. Throws when the file is not a backup.
     */
    suspend fun import(input: InputStream): ImportResult = withContext(Dispatchers.IO) {
        val pictures = LinkedHashMap<String, ByteArray>()
        val json = readBackup(input, pictures)
        val root = JSONObject(json)
        require(root.has("records") || root.has("books") || root.has("persons")) { "not a backup" }
        var result = ImportResult(0, 0, 0)
        change { s ->
            fun <T> missing(have: List<T>, all: List<T>, key: (T) -> String): List<T> {
                val seen = have.mapTo(HashSet(), key)
                return all.filter { seen.add(key(it)) }
            }
            val books = missing(s.books, MbJson.books(root.optJSONArray("books"))) { MbCrypto.norm(it.mbNumber) }
            val persons = missing(s.persons, MbJson.persons(root.optJSONArray("persons"))) { MbCrypto.norm(it.name) }
            val records = missing(s.records, MbJson.records(root.optJSONArray("records"))) { it.id }
            val needed = (s.records + records).flatMap { listOfNotNull(it.signatureFile, it.photoFile) }.toSet()
            var saved = 0
            dir.mkdirs() // a new phone
            for ((name, bytes) in pictures) {
                val f = File(dir, name)
                if (name in needed && !f.exists()) {
                    f.writeBytes(bytes)
                    saved++
                }
            }
            result = ImportResult(books.size, persons.size, records.size, saved)
            s.with(records + s.records, s.books + books, s.persons + persons)
        }
        result
    }

    private fun readBackup(input: InputStream, pictures: MutableMap<String, ByteArray>): String {
        val all = input.readBytes()
        val zipped = all.size > 4 && all[0] == 'P'.code.toByte() && all[1] == 'K'.code.toByte()
        if (!zipped) return all.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        var json: String? = null
        ZipInputStream(ByteArrayInputStream(all)).use { zip ->
            while (true) {
                val name = (zip.nextEntry ?: break).name.substringAfterLast('/')
                if (name == MbExporter.BACKUP_JSON) json = zip.readBytes().toString(Charsets.UTF_8)
                if (MbJson.isPictureName(name)) pictures[name] = zip.readBytes()
            }
        }
        return requireNotNull(json) { "not a backup" }
    }

    companion object {
        internal fun parseBooks(text: String): List<Pair<String, String>> = text.lines().map { it.trim() }.flatMap { line ->
            val sep = listOf(" - ", "|", ":").firstOrNull { it in line }
            when {
                sep != null -> listOf(line.substringBefore(sep).trim() to line.substringAfter(sep).trim())
                else -> line.split(',').map { it.trim() to "" }
            }
        }.filter { it.first.isNotEmpty() }
    }
}
