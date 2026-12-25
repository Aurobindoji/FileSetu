package app.filesetu.mb

import java.io.File
import java.security.MessageDigest
import java.util.Locale

enum class MbAction(val wire: String) {
    ISSUE("ISSUE"),
    RETURN("RETURN");

    companion object {
        fun fromWire(v: String?): MbAction = if (v.equals("RETURN", ignoreCase = true)) RETURN else ISSUE
    }
}

/** One handover of a measurement book: given to somebody, or taken back. */
data class MbRecord(
    val id: String,
    val mbNumber: String,
    val workName: String,
    val action: MbAction,
    val personName: String,
    val designation: String,
    val phone: String,
    val remarks: String,
    val timestamp: Long,
    val signatureFile: String?,
    val photoFile: String?,
    val pinVerified: Boolean,
    val receiptCode: String,
    /** When the entry was changed after it was signed or verified; 0 = never. */
    val editedAt: Long = 0,
)

data class MbBook(
    val mbNumber: String,
    val workName: String,
    val officeIssueDate: String = "",
    val totalPages: String = "",
    val createdAt: Long = 0,
)

data class PersonProfile(
    val name: String,
    val designation: String = "",
    val phone: String = "",
    val pinHash: String = "",
    val pinSalt: String = "",
    val createdAt: Long = 0,
) {
    val hasPin: Boolean get() = pinHash.isNotBlank()
}

data class MbStats(val totalBooks: Int, val givenOutCount: Int, val givenIds: Set<String>) {
    val withMeCount: Int get() = totalBooks - givenOutCount
}

/** The whole register at one moment. Everything derived is worked out once, on first use. */
class MbState(
    val loaded: Boolean = false,
    records: List<MbRecord> = emptyList(),
    val books: List<MbBook> = emptyList(),
    val persons: List<PersonProfile> = emptyList(),
) {
    /** Newest first. */
    val records: List<MbRecord> = records.sortedByDescending { it.timestamp }

    private val latest: Map<String, MbRecord> by lazy {
        LinkedHashMap<String, MbRecord>().also { m -> this.records.forEach { m.putIfAbsent(MbCrypto.norm(it.mbNumber), it) } }
    }
    private val booksByKey: Map<String, MbBook> by lazy {
        LinkedHashMap<String, MbBook>().also { m -> books.forEach { m.putIfAbsent(MbCrypto.norm(it.mbNumber), it) } }
    }
    private val personsByKey by lazy { persons.associateBy { MbCrypto.norm(it.name) } }

    /** The registered books, then books that only appear in handovers. */
    val allBooks: List<MbBook> by lazy {
        val extra = latest.filterKeys { it !in booksByKey }.values
        booksByKey.values + extra.map { MbBook(it.mbNumber, it.workName, createdAt = it.timestamp) }
    }

    val stats: MbStats by lazy {
        val given = latest.values.filter { it.action == MbAction.ISSUE }.mapTo(HashSet()) { it.id }
        MbStats(allBooks.size, given.size, given)
    }

    fun latestFor(mbNumber: String): MbRecord? = latest[MbCrypto.norm(mbNumber)]
    fun isOut(mbNumber: String): Boolean = latestFor(mbNumber)?.action == MbAction.ISSUE
    fun isGivenNow(r: MbRecord): Boolean = r.id in stats.givenIds
    fun findBook(mbNumber: String): MbBook? = booksByKey[MbCrypto.norm(mbNumber)]
    fun findPerson(name: String): PersonProfile? = personsByKey[MbCrypto.norm(name)]

    fun timeline(mbNumber: String): List<MbRecord> {
        val key = MbCrypto.norm(mbNumber)
        return records.filter { MbCrypto.norm(it.mbNumber) == key }
    }

    fun recordsOf(person: String): List<MbRecord> {
        val key = MbCrypto.norm(person)
        return records.filter { MbCrypto.norm(it.personName) == key }
    }

    private fun distinct(vararg lists: List<String>): List<String> =
        lists.asSequence().flatten().map { it.trim() }.filter { it.isNotEmpty() }.distinctBy(MbCrypto::norm).toList()

    val personNames: List<String> by lazy { distinct(persons.map { it.name }, this.records.map { it.personName }) }
    val workNames: List<String> by lazy { distinct(books.map { it.workName }, this.records.map { it.workName }) }
    val phones: List<String> by lazy { distinct(persons.map { it.phone }, this.records.map { it.phone }) }
    val remarks: List<String> by lazy { distinct(this.records.map { it.remarks }) }
    val designations: List<String> by lazy {
        distinct(
            persons.map { it.designation },
            this.records.map { it.designation },
            listOf("JE", "AE", "EE", "Clerk", "Contractor", "लिपिक", "ठेकेदार"),
        )
    }

    /** Set when a handover would repeat what the register already says. */
    fun duplicateOf(mbNumber: String, action: MbAction, person: String): Duplicate? {
        val last = latestFor(mbNumber)?.takeIf { it.action == action } ?: return null
        return Duplicate(last, samePerson = MbCrypto.norm(person) == MbCrypto.norm(last.personName))
    }
}

data class Duplicate(val last: MbRecord, val samePerson: Boolean)

/** A new handover, as filled in. */
data class MbEntryInput(
    val mbNumber: String,
    val workName: String,
    val action: MbAction,
    val personName: String,
    val designation: String,
    val phone: String,
    val remarks: String,
    val pinVerified: Boolean,
    val newPin: String? = null,
    val signaturePng: ByteArray? = null,
    val photo: File? = null,
)

data class ImportResult(val books: Int, val persons: Int, val records: Int, val pictures: Int = 0)

/** Must give the same results as every earlier version, or old PINs and receipts stop matching. */
object MbCrypto {
    fun norm(s: String): String = s.trim().lowercase(Locale.ROOT)

    private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())

    fun hashPin(salt: String, pin: String): String =
        sha256("filesetu_mb_pin_v1|${norm(salt)}|${pin.trim()}").joinToString("") { "%02x".format(it) }

    fun hashFor(p: PersonProfile, pin: String): String = hashPin(p.pinSalt.ifBlank { p.name }, pin)

    fun receiptCode(id: String, mbNumber: String, person: String, time: Long): String =
        "MB-" + sha256("$id|${norm(mbNumber)}|${norm(person)}|$time").take(3).joinToString("") { "%02X".format(it) }

    /** Up to four digits of any script as 0-9, or null when [raw] is something else. */
    fun pinInput(raw: String): String? {
        if (raw.length > 4) return null
        return raw.map { c -> Character.digit(c, 10).takeIf { it >= 0 } ?: return null }.joinToString("")
    }
}
