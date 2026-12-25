package app.filesetu.mb

import app.filesetu.core.AppLang
import app.filesetu.core.Formatters
import app.filesetu.core.Formatters.csvCell
import app.filesetu.core.Formatters.html
import app.filesetu.core.trFor
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The register for other programs: receipt text, Excel, printing and backups. */
object MbExporter {
    const val BACKUP_JSON = "register.json"

    private fun select(s: MbState, only: String) = if (only.isBlank()) s.records else s.timeline(only)

    /** What proves the handover, e.g. "PIN + Signature". Empty when nothing does. */
    fun proof(r: MbRecord, lang: AppLang, sep: String = " + "): String = listOfNotNull(
        trFor(lang, "PIN सत्यापित", "PIN verified").takeIf { r.pinVerified },
        trFor(lang, "हस्ताक्षर", "Signature").takeIf { r.signatureFile != null },
        trFor(lang, "फ़ोटो", "Photo").takeIf { r.photoFile != null },
    ).joinToString(sep)

    fun editedNote(r: MbRecord, lang: AppLang): String = if (r.editedAt == 0L) "" else {
        val at = Formatters.fullDateTime(r.editedAt)
        trFor(lang, "प्रविष्टि $at को बदली गई", "Entry changed on $at")
    }

    /** For WhatsApp or SMS. */
    fun receipt(r: MbRecord, lang: AppLang): String {
        val issue = r.action == MbAction.ISSUE
        val lines = listOf(
            trFor(lang, "स्थिति", "Status") to
                if (issue) trFor(lang, "माप-पुस्तिका दी गई (Given)", "MB given") else trFor(lang, "माप-पुस्तिका वापस मिली (Returned)", "MB returned"),
            trFor(lang, "MB संख्या", "MB No.") to r.mbNumber,
            trFor(lang, "कार्य", "Work") to r.workName,
            (if (issue) trFor(lang, "प्राप्तकर्ता", "Given to") else trFor(lang, "वापस करने वाले", "Returned by")) to
                r.personName + if (r.designation.isBlank()) "" else " (${r.designation})",
            trFor(lang, "फ़ोन", "Phone") to r.phone,
            trFor(lang, "दिनांक व समय", "Date & time") to Formatters.fullDateTime(r.timestamp),
            trFor(lang, "सत्यापन", "Verification") to proof(r, lang).ifEmpty { trFor(lang, "मैनुअल", "Manual") },
            trFor(lang, "टिप्पणी", "Remarks") to r.remarks,
            trFor(lang, "सूचना", "Note") to editedNote(r, lang),
            trFor(lang, "रसीद कोड", "Receipt code") to r.receiptCode,
        )
        val title = trFor(lang, "माप-पुस्तिका (MB) रसीद", "Measurement Book Receipt")
        return "📒 *FileSetu — $title*\n━━━━━━━━━━━━━━\n" +
            lines.filter { it.second.isNotBlank() }.joinToString("\n") { (k, v) -> "• *$k:* $v" }
    }

    fun csv(s: MbState, lang: AppLang, only: String = ""): ByteArray {
        val head = trFor(
            lang,
            "MB संख्या,कार्य का नाम,स्थिति,व्यक्ति,पदनाम,फ़ोन,दिनांक व समय,सत्यापन,टिप्पणी,रसीद कोड,बदलाव",
            "MB Number,Work Name,Status,Person,Designation,Phone,Date & Time,Verification,Remarks,Receipt Code,Changed",
        )
        val rows = select(s, only).map { r ->
            val status = if (r.action == MbAction.ISSUE) trFor(lang, "मैंने दी", "Given by me") else trFor(lang, "वापस मिली", "Returned to me")
            listOf(
                csvCell(r.mbNumber, exact = true), csvCell(r.workName), status, csvCell(r.personName), csvCell(r.designation),
                csvCell(r.phone, exact = true), Formatters.csvDateTime(r.timestamp),
                proof(r, lang).ifEmpty { trFor(lang, "मैनुअल", "Manual") }, csvCell(r.remarks), r.receiptCode,
                if (r.editedAt > 0) Formatters.csvDateTime(r.editedAt) else "",
            ).joinToString(",")
        }
        // The mark in front tells Excel that this is UTF-8, or Hindi turns into garbage.
        return ("\uFEFF" + (listOf(head) + rows).joinToString("\r\n") + "\r\n").toByteArray()
    }

    /** A page to print. [picture] gives the address of a signature or photo; [script] prints on the button. */
    fun html(s: MbState, lang: AppLang, only: String = "", script: String, picture: (String) -> String?): String {
        fun t(hi: String, en: String) = html(trFor(lang, hi, en))
        val title = if (only.isBlank()) t("माप-पुस्तिका (MB) लेन-देन रजिस्टर", "Measurement Book (MB) Handover Register")
        else t("माप-पुस्तिका (MB $only) का इतिहास", "Measurement Book (MB $only) History")
        fun img(name: String?, cls: String) = name?.let(picture)?.let { "<img class='$cls' src='${html(it)}' alt=''>" }.orEmpty()
        val rows = select(s, only).mapIndexed { i, r ->
            val issue = r.action == MbAction.ISSUE
            """<tr><td>${i + 1}</td>
<td><b>${html(r.mbNumber)}</b><div class='sub'>${html(r.workName)}</div><div class='code'>${html(r.receiptCode)}</div></td>
<td><span class='b ${if (issue) "iss" else "ret"}'>${if (issue) t("मैंने दी", "Given") else t("वापस मिली", "Returned")}</span></td>
<td><b>${html(r.personName)}</b><div class='sub'>${html(r.designation)}</div><div class='sub'>${html(r.phone)}</div></td>
<td class='when'>${html(Formatters.fullDateTime(r.timestamp))}</td>
<td>${html(proof(r, lang, " · ").ifEmpty { "—" })}<div class='sub'>${html(editedNote(r, lang))}</div></td>
<td>${(img(r.signatureFile, "sig") + img(r.photoFile, "ph")).ifEmpty { "—" }}</td>
<td>${html(r.remarks.ifBlank { "—" })}</td></tr>"""
        }.joinToString("\n").ifEmpty { "<tr><td colspan='8' class='none'>${t("कोई प्रविष्टि नहीं है।", "No entries.")}</td></tr>" }
        val st = s.stats
        return """<!doctype html>
<html lang="${lang.key}"><head><meta charset="utf-8"><title>$title</title><style>
@page { size: A4 landscape; margin: 12mm; }
body { font-family: system-ui, 'Segoe UI', sans-serif; color: #111; background: #fff; margin: 16px; font-size: 12px; }
.top { display: flex; justify-content: space-between; align-items: flex-end; border-bottom: 2px solid #222; padding-bottom: 8px; margin-bottom: 12px; }
h1 { margin: 0; font-size: 18px; } .meta { color: #555; font-size: 11px; margin-top: 3px; }
button { padding: 7px 14px; background: #1a56db; color: #fff; border: 0; border-radius: 6px; font-weight: 600; }
table { width: 100%; border-collapse: collapse; } tr { break-inside: avoid; } thead { display: table-header-group; }
th, td { border: 1px solid #cbd5e1; padding: 6px 8px; text-align: left; } th { background: #f1f5f9; font-size: 11px; }
.sub { color: #555; font-size: 10.5px; } .code { color: #1e40af; font-family: monospace; font-size: 10px; }
.when { white-space: nowrap; } .none { text-align: center; color: #666; padding: 24px; }
.b { padding: 2px 7px; border-radius: 99px; font-size: 10.5px; font-weight: 700; }
.iss { background: #ffedd5; color: #9a3412; } .ret { background: #dcfce7; color: #166534; }
.sig { max-height: 44px; max-width: 110px; border: 1px solid #ddd; margin-right: 4px; } .ph { max-height: 48px; max-width: 64px; }
@media print { button { display: none; } body { margin: 0; } }
</style></head><body>
<div class="top"><div><h1>$title</h1><div class="meta">FileSetu · ${html(Formatters.fullDateTime(System.currentTimeMillis()))} · ${t("कुल MB", "Total MBs")}: ${st.totalBooks} · ${t("बाहर", "Given out")}: ${st.givenOutCount} · ${t("मेरे पास", "With me")}: ${st.withMeCount}</div></div>
<button id="print" type="button">🖨 ${t("प्रिंट / PDF सेव करें", "Print / Save PDF")}</button></div>
<table><thead><tr><th>#</th><th>${t("MB संख्या व कार्य", "MB No. & Work")}</th><th>${t("स्थिति", "Status")}</th><th>${t("व्यक्ति", "Person")}</th><th>${t("दिनांक व समय", "Date & Time")}</th><th>${t("सत्यापन", "Verified")}</th><th>${t("हस्ताक्षर / फ़ोटो", "Signature / Photo")}</th><th>${t("टिप्पणी", "Remarks")}</th></tr></thead>
<tbody>$rows</tbody></table>
$script</body></html>"""
    }

    /** The same page as one file, with the pictures inside. */
    fun standaloneHtml(s: MbState, lang: AppLang, find: (String) -> File?): String = html(
        s, lang, script = "<script>document.getElementById('print').onclick = () => window.print();</script>",
    ) { name ->
        val type = if (name.endsWith(".png")) "png" else "jpeg"
        find(name)?.let { "data:image/$type;base64," + Base64.getEncoder().encodeToString(it.readBytes()) }
    }

    fun json(s: MbState, withPins: Boolean): String = JSONObject()
        .put("format", "filesetu_mb_backup_v1")
        .put("exportedAt", System.currentTimeMillis())
        .put("books", MbJson.ofBooks(s.books))
        .put("persons", MbJson.ofPersons(s.persons, withPins))
        .put("records", MbJson.ofRecords(s.records))
        .toString(2)

    /** The complete backup: the register and every signature and photo. */
    fun zip(s: MbState, find: (String) -> File?, out: OutputStream) = ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry(BACKUP_JSON))
        zip.write(json(s, withPins = true).toByteArray())
        zip.closeEntry()
        for (name in s.records.flatMap { listOfNotNull(it.signatureFile, it.photoFile) }.distinct()) {
            val f = find(name) ?: continue
            zip.putNextEntry(ZipEntry("pictures/$name"))
            f.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }
}
