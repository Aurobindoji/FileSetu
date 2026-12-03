package app.filesetu.mb

import android.graphics.Bitmap
import java.io.File

enum class MbAction(val wire: String) {
    ISSUE("ISSUE"),
    RETURN("RETURN");

    companion object {
        fun fromWire(v: String?): MbAction =
            if (v.equals("RETURN", ignoreCase = true)) RETURN else ISSUE
    }
}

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
)

data class MbBook(
    val mbNumber: String,
    val workName: String,
    val officeIssueDate: String,
    val totalPages: String,
    val createdAt: Long,
)

data class PersonProfile(
    val name: String,
    val designation: String,
    val phone: String,
    val pinHash: String,
    val pinSalt: String,
    val createdAt: Long,
) {
    val hasPin: Boolean get() = pinHash.isNotBlank()
}

data class MbStats(
    val totalBooks: Int = 0,
    val givenOutCount: Int = 0,
    val withMeCount: Int = 0,
    val currentlyGivenRecordIds: Set<String> = emptySet(),
    val latestByMb: Map<String, MbRecord> = emptyMap(),
)

data class MbState(
    val loaded: Boolean = false,
    val records: List<MbRecord> = emptyList(),
    val books: List<MbBook> = emptyList(),
    val persons: List<PersonProfile> = emptyList(),
    val stats: MbStats = MbStats(),
) {
    fun latestRecordForMb(mbNumber: String): MbRecord? =
        stats.latestByMb[MbCrypto.norm(mbNumber)]

    fun findBook(mbNumber: String): MbBook? {
        val key = MbCrypto.norm(mbNumber)
        return books.firstOrNull { MbCrypto.norm(it.mbNumber) == key }
    }

    fun findPerson(name: String): PersonProfile? {
        val key = MbCrypto.norm(name)
        return persons.firstOrNull { MbCrypto.norm(it.name) == key }
    }

    fun timelineForMb(mbNumber: String): List<MbRecord> {
        val key = MbCrypto.norm(mbNumber)
        return records.filter { MbCrypto.norm(it.mbNumber) == key }
            .sortedByDescending { it.timestamp }
    }

    fun allMbNumbers(): List<String> = unifiedBooks().map { it.mbNumber }

    /**
     * Unified list of all MBs (from registered office books + any MB present in handover records),
     * guaranteeing exact count parity with [MbStats.totalBooks], [MbStats.givenOutCount], and [MbStats.withMeCount].
     */
    fun unifiedBooks(): List<MbBook> {
        val map = LinkedHashMap<String, MbBook>()
        for (b in books) {
            map[MbCrypto.norm(b.mbNumber)] = b
        }
        for (r in records) {
            val k = MbCrypto.norm(r.mbNumber)
            if (!map.containsKey(k)) {
                map[k] = MbBook(
                    mbNumber = r.mbNumber,
                    workName = r.workName,
                    officeIssueDate = "",
                    totalPages = "",
                    createdAt = r.timestamp,
                )
            }
        }
        return map.values.toList()
    }

    fun allPersonNames(): List<String> {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<String>()
        for (p in persons) {
            if (seen.add(MbCrypto.norm(p.name))) out += p.name
        }
        for (r in records) {
            if (seen.add(MbCrypto.norm(r.personName))) out += r.personName
        }
        return out
    }

    fun allWorkNames(): List<String> {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<String>()
        for (b in books) {
            val w = b.workName.trim()
            if (w.isNotEmpty() && seen.add(MbCrypto.norm(w))) out += w
        }
        for (r in records) {
            val w = r.workName.trim()
            if (w.isNotEmpty() && seen.add(MbCrypto.norm(w))) out += w
        }
        return out
    }

    fun allDesignations(): List<String> {
        val defaults = listOf("JE", "AE", "EE", "Clerk", "Contractor", "लिपिक", "ठेकेदार")
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<String>()
        for (p in persons) {
            val d = p.designation.trim()
            if (d.isNotEmpty() && seen.add(MbCrypto.norm(d))) out += d
        }
        for (r in records) {
            val d = r.designation.trim()
            if (d.isNotEmpty() && seen.add(MbCrypto.norm(d))) out += d
        }
        for (d in defaults) {
            if (seen.add(MbCrypto.norm(d))) out += d
        }
        return out
    }

    fun allPhones(): List<String> {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<String>()
        for (p in persons) {
            val ph = p.phone.trim()
            if (ph.isNotEmpty() && seen.add(ph)) out += ph
        }
        for (r in records) {
            val ph = r.phone.trim()
            if (ph.isNotEmpty() && seen.add(ph)) out += ph
        }
        return out
    }

    fun allRemarks(): List<String> {
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<String>()
        for (r in records) {
            val rm = r.remarks.trim()
            if (rm.isNotEmpty() && seen.add(MbCrypto.norm(rm))) out += rm
        }
        return out
    }
}

data class DuplicateWarning(
    val key: String,
    val messageHi: String,
    val messageEn: String,
    val isSamePerson: Boolean,
)

data class MbEntryInput(
    val mbNumber: String,
    val workName: String,
    val action: MbAction,
    val personName: String,
    val designation: String,
    val phone: String,
    val remarks: String,
    val pinVerified: Boolean,
    val newPinToSet: String? = null,
    val signatureBitmap: Bitmap? = null,
    val tempPhotoFile: File? = null,
)

data class ImportResult(
    val addedBooks: Int,
    val addedPersons: Int,
    val addedRecords: Int,
)
