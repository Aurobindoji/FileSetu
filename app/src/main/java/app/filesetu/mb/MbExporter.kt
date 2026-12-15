package app.filesetu.mb

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import app.filesetu.core.AppLang
import app.filesetu.core.Formatters
import app.filesetu.core.trFor
import app.filesetu.transfer.FileStorage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object MbExporter {
    fun buildWhatsAppReceipt(record: MbRecord, lang: AppLang): String {
        val actionLabel = if (record.action == MbAction.ISSUE) {
            trFor(lang, "माप-पुस्तिका दी गई (Given)", "MB Given")
        } else {
            trFor(lang, "माप-पुस्तिका वापस प्राप्त (Returned)", "MB Returned")
        }
        val personLabel = if (record.action == MbAction.ISSUE) {
            trFor(lang, "प्राप्तकर्ता", "Given To")
        } else {
            trFor(lang, "वापस करने वाले", "Returned By")
        }
        val proof = buildList {
            if (record.pinVerified) add(trFor(lang, "PIN सत्यापित", "PIN Verified"))
            if (record.signatureFile != null) add(trFor(lang, "हस्ताक्षर", "Signed"))
            if (record.photoFile != null) add(trFor(lang, "फ़ोटो", "Photo"))
        }.joinToString(" + ").ifBlank { trFor(lang, "मैनुअल", "Manual") }

        return buildString {
            appendLine("📒 *FileSetu — ${trFor(lang, "माप-पुस्तिका (MB) रसीद", "Measurement Book Receipt")}*")
            appendLine("━━━━━━━━━━━━━━")
            appendLine("• *${trFor(lang, "स्थिति", "Status")}:* $actionLabel")
            appendLine("• *${trFor(lang, "MB संख्या", "MB No.")}:* ${record.mbNumber}")
            if (record.workName.isNotBlank()) {
                appendLine("• *${trFor(lang, "कार्य", "Work")}:* ${record.workName}")
            }
            val personLine = record.personName +
                if (record.designation.isNotBlank()) " (${record.designation})" else ""
            appendLine("• *$personLabel:* $personLine")
            if (record.phone.isNotBlank()) {
                appendLine("• *${trFor(lang, "फ़ोन", "Phone")}:* ${record.phone}")
            }
            appendLine("• *${trFor(lang, "दिनांक व समय", "Date & Time")}:* ${Formatters.formatFullDateTime(record.timestamp)}")
            appendLine("• *${trFor(lang, "सत्यापन", "Verification")}:* ✓ $proof")
            if (record.remarks.isNotBlank()) {
                appendLine("• *${trFor(lang, "टिप्पणी", "Remarks")}:* ${record.remarks}")
            }
            appendLine("• *${trFor(lang, "रसीद कोड", "Receipt Code")}:* `${record.receiptCode}`")
        }.trimEnd()
    }

    fun buildCsvBytes(state: MbState, lang: AppLang, mbFilter: String = ""): ByteArray {
        val list = filteredRecords(state, mbFilter)
        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM so Excel displays Hindi properly
        val header = if (lang == AppLang.EN) {
            "MB Number,Work Name,Status,Person,Designation,Phone,Date & Time,Verification,Remarks,Receipt Code"
        } else {
            "MB संख्या,कार्य का नाम,स्थिति,व्यक्ति,पदनाम,फ़ोन,दिनांक व समय,सत्यापन,टिप्पणी,रसीद कोड"
        }
        sb.appendLine(header)
        for (r in list) {
            val st = if (r.action == MbAction.ISSUE) {
                trFor(lang, "मैंने दी", "Given by Me")
            } else {
                trFor(lang, "वापस मिली", "Returned to Me")
            }
            val ver = buildList {
                if (r.pinVerified) add(trFor(lang, "PIN सत्यापित", "PIN Verified"))
                if (r.signatureFile != null) add(trFor(lang, "हस्ताक्षर", "Signed"))
                if (r.photoFile != null) add(trFor(lang, "फ़ोटो", "Photo"))
            }.joinToString(" + ").ifBlank { trFor(lang, "मैनुअल", "Manual") }
            val cols = listOf(
                r.mbNumber, r.workName, st, r.personName, r.designation,
                r.phone, Formatters.formatCsvDateTime(r.timestamp), ver, r.remarks, r.receiptCode,
            )
            sb.appendLine(cols.joinToString(",") { Formatters.escapeCsv(it) })
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun buildPrintableHtml(
        state: MbState,
        lang: AppLang,
        mbFilter: String = "",
        embedImages: Boolean = false,
        mbDir: File? = null,
    ): String {
        val list = filteredRecords(state, mbFilter)
        val title = if (mbFilter.isNotBlank()) {
            trFor(lang, "माप-पुस्तिका (MB $mbFilter) इतिहास रिपोर्ट", "Measurement Book (MB $mbFilter) History Report")
        } else {
            trFor(lang, "माप-पुस्तिका (MB) लेन-देन रजिस्टर", "Measurement Book (MB) Handover Register")
        }
        val genAt = Formatters.formatFullDateTime(System.currentTimeMillis())

        fun imgSrc(fileName: String, mime: String): String {
            if (embedImages && mbDir != null) {
                val f = File(mbDir, fileName)
                if (f.exists()) {
                    val b64 = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
                    return "data:$mime;base64,$b64"
                }
            }
            return "/api/mb/file/${java.net.URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")}"
        }

        val rowsHtml = if (list.isEmpty()) {
            "<tr><td colspan='8' style='text-align:center;color:#666;padding:24px'>${
                trFor(lang, "कोई प्रविष्टि नहीं है।", "No handover entries.")
            }</td></tr>"
        } else {
            list.mapIndexed { idx, r ->
                val isIss = r.action == MbAction.ISSUE
                val st = if (isIss) trFor(lang, "मैंने दी", "Given") else trFor(lang, "वापस मिली", "Returned")
                val badgeCls = if (isIss) "iss" else "ret"
                val proof = buildString {
                    r.signatureFile?.let {
                        append("<img class='sig' src='${imgSrc(it, "image/png")}' alt='sig'>")
                    }
                    r.photoFile?.let {
                        append("<img class='ph' src='${imgSrc(it, "image/jpeg")}' alt='photo'>")
                    }
                    if (isEmpty()) append("—")
                }
                val ver = buildList {
                    if (r.pinVerified) add(trFor(lang, "PIN ✓", "PIN ✓"))
                    if (r.signatureFile != null) add(trFor(lang, "हस्ताक्षर", "Sig"))
                    if (r.photoFile != null) add(trFor(lang, "फ़ोटो", "Photo"))
                }.joinToString(" · ").ifBlank { "—" }

                """<tr>
                    <td>${idx + 1}</td>
                    <td><b>${Formatters.escapeHtml(r.mbNumber)}</b><div class='sub'>${Formatters.escapeHtml(r.workName)}</div><div class='code'>${Formatters.escapeHtml(r.receiptCode)}</div></td>
                    <td><span class='b $badgeCls'>$st</span></td>
                    <td><b>${Formatters.escapeHtml(r.personName)}</b><div class='sub'>${Formatters.escapeHtml(r.designation)}</div><div class='sub'>${Formatters.escapeHtml(r.phone)}</div></td>
                    <td style='white-space:nowrap'>${Formatters.escapeHtml(Formatters.formatFullDateTime(r.timestamp))}</td>
                    <td>${Formatters.escapeHtml(ver)}</td>
                    <td>$proof</td>
                    <td>${Formatters.escapeHtml(r.remarks.ifBlank { "—" })}</td>
                </tr>"""
            }.joinToString("\n")
        }

        return """<!doctype html>
<html lang="${lang.key}"><head><meta charset="utf-8">
<title>${Formatters.escapeHtml(title)}</title>
<style>
  @page { size: A4 landscape; margin: 12mm; }
  body { font-family: system-ui, -apple-system, 'Segoe UI', sans-serif; color: #111; margin: 16px; font-size: 12px; }
  .top { display: flex; justify-content: space-between; align-items: flex-end; border-bottom: 2px solid #222; padding-bottom: 8px; margin-bottom: 12px; }
  h1 { margin: 0; font-size: 18px; }
  .meta { color: #555; font-size: 11px; margin-top: 3px; }
  .pbtn { padding: 7px 14px; background: #1a56db; color: #fff; border: 0; border-radius: 6px; cursor: pointer; font-weight: 600; }
  table { width: 100%; border-collapse: collapse; }
  th, td { border: 1px solid #cbd5e1; padding: 6px 8px; vertical-align: middle; text-align: left; }
  th { background: #f1f5f9; font-weight: 700; font-size: 11px; }
  .sub { color: #555; font-size: 10.5px; }
  .code { color: #1e40af; font-family: monospace; font-size: 10px; }
  .b { display: inline-block; padding: 2px 7px; border-radius: 999px; font-size: 10.5px; font-weight: 700; }
  .iss { background: #ffedd5; color: #9a3412; }
  .ret { background: #dcfce7; color: #166534; }
  img.sig { max-height: 44px; max-width: 110px; border: 1px solid #ddd; background: #fff; padding: 2px; border-radius: 3px; margin-right: 4px; }
  img.ph { max-height: 48px; max-width: 64px; border-radius: 3px; object-fit: cover; }
  @media print { .pbtn { display: none; } body { margin: 0; } }
</style></head><body>
<div class="top">
  <div>
    <h1>${Formatters.escapeHtml(title)}</h1>
    <div class="meta">FileSetu · ${Formatters.escapeHtml(genAt)} · ${trFor(lang, "कुल MB", "Total MBs")}: ${state.stats.totalBooks} · ${trFor(lang, "बाहर", "Given Out")}: ${state.stats.givenOutCount} · ${trFor(lang, "मेरे पास", "With Me")}: ${state.stats.withMeCount}</div>
  </div>
  <button class="pbtn" onclick="window.print()">🖨 ${trFor(lang, "प्रिंट / PDF सेव करें", "Print / Save PDF")}</button>
</div>
<table><thead><tr>
  <th>#</th>
  <th>${trFor(lang, "MB संख्या व कार्य", "MB No. & Work")}</th>
  <th>${trFor(lang, "स्थिति", "Status")}</th>
  <th>${trFor(lang, "व्यक्ति", "Person")}</th>
  <th>${trFor(lang, "दिनांक व समय", "Date & Time")}</th>
  <th>${trFor(lang, "सत्यापन", "Verified")}</th>
  <th>${trFor(lang, "हस्ताक्षर / फ़ोटो", "Signature / Photo")}</th>
  <th>${trFor(lang, "टिप्पणी", "Remarks")}</th>
</tr></thead><tbody>$rowsHtml</tbody></table>
</body></html>"""
    }

    /** [includePins] = false for the copy sent to a PC: the 4-digit PIN hashes never leave the phone. */
    fun buildBackupJson(state: MbState, includePins: Boolean = true): String {
        val booksArr = JSONArray()
        for (b in state.books) {
            booksArr.put(
                JSONObject()
                    .put("mbNumber", b.mbNumber)
                    .put("workName", b.workName)
                    .put("officeIssueDate", b.officeIssueDate)
                    .put("totalPages", b.totalPages)
                    .put("createdAt", b.createdAt)
            )
        }
        val personsArr = JSONArray()
        for (p in state.persons) {
            personsArr.put(
                JSONObject()
                    .put("name", p.name)
                    .put("designation", p.designation)
                    .put("phone", p.phone)
                    .put("pinHash", if (includePins) p.pinHash else "")
                    .put("pinSalt", if (includePins) p.pinSalt else "")
                    .put("createdAt", p.createdAt)
            )
        }
        val recArr = JSONArray()
        for (r in state.records) {
            recArr.put(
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
        return JSONObject()
            .put("format", "filesetu_mb_backup_v1")
            .put("exportedAt", System.currentTimeMillis())
            .put("books", booksArr)
            .put("persons", personsArr)
            .put("records", recArr)
            .toString(2)
    }

    fun writeShareableExport(ctx: Context, fileName: String, bytes: ByteArray): Uri {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, FileStorage.safeName(fileName))
        file.writeBytes(bytes)
        return FileProvider.getUriForFile(ctx, FileStorage.FILE_PROVIDER_AUTHORITY, file)
    }

    private fun filteredRecords(state: MbState, mbFilter: String): List<MbRecord> {
        if (mbFilter.isBlank()) return state.records
        val key = MbCrypto.norm(mbFilter)
        return state.records.filter { MbCrypto.norm(it.mbNumber) == key }
    }
}
