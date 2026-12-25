package app.filesetu.mb

import org.json.JSONArray
import org.json.JSONObject

/** The register as JSON: the files on the phone and the backups share this format since version 0.3. */
object MbJson {
    private val PICTURE = Regex("""(sig|photo)_[A-Za-z0-9_-]+\.(png|jpg)""")

    /** Only the app's own pictures: never a path, never another file. */
    fun isPictureName(name: String): Boolean = PICTURE.matches(name)

    /** Reads what can be read; one bad entry does not spoil the others. */
    private fun <T> items(a: JSONArray?, read: (JSONObject) -> T): List<T> =
        (0 until (a?.length() ?: 0)).mapNotNull { i -> runCatching { read(a!!.getJSONObject(i)) }.getOrNull() }

    fun records(a: JSONArray?): List<MbRecord> = items(a) { o ->
        val id = o.getString("id")
        val mb = o.getString("mbNumber")
        val person = o.getString("personName")
        val time = o.getLong("timestamp")
        MbRecord(
            id = id,
            mbNumber = mb,
            workName = o.optString("workName"),
            action = MbAction.fromWire(o.optString("action")),
            personName = person,
            designation = o.optString("designation"),
            phone = o.optString("phone"),
            remarks = o.optString("remarks"),
            timestamp = time,
            signatureFile = o.optString("signatureFile").takeIf { it.startsWith("sig_") && isPictureName(it) },
            photoFile = o.optString("photoFile").takeIf { it.startsWith("photo_") && isPictureName(it) },
            pinVerified = o.optBoolean("pinVerified"),
            receiptCode = o.optString("receiptCode").ifBlank { MbCrypto.receiptCode(id, mb, person, time) },
            editedAt = o.optLong("editedAt"),
        )
    }

    fun books(a: JSONArray?): List<MbBook> = items(a) { o ->
        MbBook(
            mbNumber = o.getString("mbNumber"),
            workName = o.optString("workName"),
            officeIssueDate = o.optString("officeIssueDate"),
            totalPages = o.optString("totalPages"),
            createdAt = o.optLong("createdAt"),
        )
    }

    fun persons(a: JSONArray?): List<PersonProfile> = items(a) { o ->
        PersonProfile(
            name = o.getString("name"),
            designation = o.optString("designation"),
            phone = o.optString("phone"),
            pinHash = o.optString("pinHash"),
            pinSalt = o.optString("pinSalt"),
            createdAt = o.optLong("createdAt"),
        )
    }

    private fun <T> array(items: List<T>, write: JSONObject.(T) -> Unit) =
        JSONArray().also { a -> items.forEach { a.put(JSONObject().apply { write(it) }) } }

    fun ofRecords(list: List<MbRecord>): JSONArray = array(list) { r ->
        put("id", r.id).put("mbNumber", r.mbNumber).put("workName", r.workName).put("action", r.action.wire)
        put("personName", r.personName).put("designation", r.designation).put("phone", r.phone)
        put("remarks", r.remarks).put("timestamp", r.timestamp)
        put("signatureFile", r.signatureFile ?: "").put("photoFile", r.photoFile ?: "")
        put("pinVerified", r.pinVerified).put("receiptCode", r.receiptCode)
        if (r.editedAt > 0) put("editedAt", r.editedAt)
    }

    fun ofBooks(list: List<MbBook>): JSONArray = array(list) { b ->
        put("mbNumber", b.mbNumber).put("workName", b.workName).put("officeIssueDate", b.officeIssueDate)
        put("totalPages", b.totalPages).put("createdAt", b.createdAt)
    }

    fun ofPersons(list: List<PersonProfile>, withPins: Boolean = true): JSONArray = array(list) { p ->
        put("name", p.name).put("designation", p.designation).put("phone", p.phone)
        put("pinHash", if (withPins) p.pinHash else "").put("pinSalt", if (withPins) p.pinSalt else "")
        put("createdAt", p.createdAt)
    }
}
