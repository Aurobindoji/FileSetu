package app.filesetu.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.filesetu.TransferService
import app.filesetu.core.AppContainer
import app.filesetu.core.Formatters
import app.filesetu.core.LocalLang
import app.filesetu.core.copyText
import app.filesetu.core.openFile
import app.filesetu.core.openFolderOf
import app.filesetu.core.openLink
import app.filesetu.core.shareFile
import app.filesetu.core.toast
import app.filesetu.core.tr
import app.filesetu.core.trFor
import app.filesetu.theme.Buttons
import app.filesetu.theme.FsBadge
import app.filesetu.theme.FsButton
import app.filesetu.theme.FsCard
import app.filesetu.theme.FsField
import app.filesetu.theme.FsLink
import app.filesetu.theme.FsOutlined
import app.filesetu.theme.FsProgress
import app.filesetu.theme.Hint
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.SectionHeader
import app.filesetu.theme.Title
import app.filesetu.theme.Tone
import app.filesetu.transfer.EndpointKind
import app.filesetu.transfer.InFile
import app.filesetu.transfer.Names
import app.filesetu.transfer.NetEndpoint
import app.filesetu.transfer.OutFile
import app.filesetu.transfer.PendingUpload
import app.filesetu.transfer.PhonePaths
import app.filesetu.transfer.TextNote
import app.filesetu.transfer.TransferUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "May the PC send these files?" One question for everything the PC sends together. */
@Composable
fun UploadQuestions(questions: List<PendingUpload>) {
    val fs = LocalFsColors.current
    for (q in questions) FsCard(tone = fs.warning, borderWidth = 2.dp) {
        val n = q.files.size
        Title(if (n == 1) tr("📥 PC एक फ़ाइल भेजना चाहता है", "📥 A PC wants to send a file") else tr("📥 PC $n फ़ाइलें भेजना चाहता है", "📥 A PC wants to send $n files"), fs.warning.fg)
        for (f in q.files.take(4)) {
            Text("${f.name} · ${Formatters.bytes(f.size)}", color = fs.text, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyMedium)
        }
        if (n > 4) Hint(tr("और ${n - 4} फ़ाइलें", "and ${n - 4} more"))
        Hint(listOf(tr("कुल ${Formatters.bytes(q.totalSize)}", "Total ${Formatters.bytes(q.totalSize)}"), q.from).filter { it.isNotEmpty() }.joinToString(" · "))
        Buttons {
            FsOutlined(tr("✕ अस्वीकार", "✕ Refuse"), { AppContainer.transfer.answer(q.id, false) }, Modifier.weight(1f), color = fs.danger.fg)
            FsButton(tr("✓ स्वीकार करें", "✓ Accept"), { AppContainer.transfer.answer(q.id, true) }, Modifier.weight(1f), color = fs.success.fg)
        }
    }
}

@Composable
fun TransferScreen(
    state: TransferUiState,
    endpoints: List<NetEndpoint>,
    showBatteryHint: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPick: () -> Unit,
    onBattery: () -> Unit,
) {
    val fs = LocalFsColors.current
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("server") { if (state.running) ServerCard(state, endpoints, onStop) else StartCard(state, onStart) }
        if (showBatteryHint) item("battery") {
            FsCard(tone = fs.warning) {
                Text(tr("बड़ी फ़ाइल के समय फ़ोन ट्रांसफ़र रोक सकता है। बैटरी optimization बंद करें।", "The phone may pause big transfers. Turn off battery optimization."), color = fs.text)
                Row {
                    FsLink(tr("सेटिंग खोलें", "Open setting"), modifier = Modifier.weight(1f), onClick = onBattery)
                    FsLink(tr("आज छिपाएँ", "Hide today"), fs.muted) { AppContainer.settings.update { copy(batteryHiddenDay = Formatters.todayKey()) } }
                    FsLink(tr("हमेशा", "Always"), fs.muted) { AppContainer.settings.update { copy(batteryHiddenForever = true) } }
                }
            }
        }
        state.incoming?.let { f ->
            item("incoming") {
                FsCard(tone = fs.info) {
                    Title(tr("⬇ PC से आ रही है", "⬇ Arriving from the PC"), fs.info.fg)
                    Text(f.name + if (f.files > 1) " (+${f.files - 1})" else "", color = fs.text, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    FsProgress(if (f.total > 0) f.received.toFloat() / f.total else null)
                    Hint("${Formatters.bytes(f.received)} / ${Formatters.bytes(f.total)}")
                }
            }
        }

        item("out") {
            val gone = tr("साफ़ करें", "Clear").takeIf { state.outbox.isNotEmpty() }
            SectionHeader(tr("PC को भेजने के लिए (${state.outbox.size})", "For the PC (${state.outbox.size})"), gone) { AppContainer.transfer.clearOutbox() }
            FsOutlined(tr("+ फ़ाइलें चुनें", "+ Choose files"), onPick, Modifier.fillMaxWidth())
        }
        if (state.stagingCount > 0) item("staging") {
            FsCard {
                Hint(tr("शेयर की गई ${state.stagingCount} फ़ाइल तैयार हो रही है...", "Preparing ${state.stagingCount} shared file(s)..."), fs.accent.fg)
                FsProgress(null, fs.accent)
            }
        }
        items(state.outbox, key = { "o" + it.id }) { OutRow(it) }

        item("text") { TextCard(state.notes, onStart) }
        items(state.notes, key = { "n" + it.id }) { NoteRow(it, state) }

        item("in") {
            val clear = tr("सूची साफ़ करें", "Clear list").takeIf { state.received.isNotEmpty() }
            SectionHeader(tr("PC से आई फ़ाइलें (${state.received.size})", "From the PC (${state.received.size})"), clear) { AppContainer.transfer.clearReceived() }
            Hint(tr("Download/FileSetu में सेव होती हैं। सूची साफ़ करने से फ़ाइलें नहीं मिटतीं।", "Saved in Download/FileSetu. Clearing the list does not delete the files."))
        }
        items(state.received, key = { "i${it.time}${it.uri}" }) { InRow(it) }
    }
}

@Composable
private fun StartCard(state: TransferUiState, onStart: () -> Unit) {
    val fs = LocalFsColors.current
    FsCard(padding = 16.dp) {
        Text(
            tr("बिना internet, फ़ोन और PC के बीच फ़ाइलें भेजें। PC पर सिर्फ़ browser चाहिए।", "Send files between phone and PC without internet. The PC only needs a browser."),
            color = fs.muted,
        )
        if (state.error.isNotEmpty()) Text("⚠ ${state.error}", color = fs.danger.fg)
        FsButton(if (state.starting) tr("शुरू हो रहा है...", "Starting...") else tr("शुरू करें", "Start"), onStart, Modifier.fillMaxWidth(), enabled = !state.starting)
    }
}

@Composable
private fun ServerCard(state: TransferUiState, endpoints: List<NetEndpoint>, onStop: () -> Unit) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val copied = tr("पता कॉपी हुआ", "Address copied")
    FsCard(tone = fs.success, padding = 16.dp) {
        if (endpoints.isEmpty()) {
            Text(tr("कोई नेटवर्क नहीं मिला। Hotspot या Wi-Fi चालू करें, या USB tethering लगाएँ।", "No network found. Turn on the hotspot or Wi-Fi, or use USB tethering."), color = fs.warning.fg)
        } else {
            Hint(tr("PC के browser में यह पता खोलें:", "Open this address in the PC's browser:"))
        }
        for (e in endpoints) {
            val url = e.url(state.port, state.https)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FsBadge(when (e.kind) {
                    EndpointKind.HOTSPOT -> tr("हॉटस्पॉट", "Hotspot")
                    EndpointKind.USB -> "USB"
                    EndpointKind.WIFI -> "Wi-Fi"
                    EndpointKind.OTHER -> "LAN"
                }, fs.accent)
                SelectionContainer(Modifier.weight(1f)) {
                    Text(url, color = fs.text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                FsLink(tr("कॉपी", "Copy")) { ctx.copyText(url); ctx.toast(copied) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("PIN ", fs.muted, style = MaterialTheme.typography.titleLarge)
            Text(state.pin, color = fs.accent.fg, fontSize = 34.sp, letterSpacing = 5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold)
        }
        if (state.https) Hint(
            tr("🔒 Encrypted। पहली बार browser में Advanced → Proceed दबाएँ। प्रमाणपत्र: ${state.fingerprint}…", "🔒 Encrypted. The first time, choose Advanced → Proceed in the browser. Certificate: ${state.fingerprint}…"),
            fs.success.fg,
        )
        if (state.pcs.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            Hint(tr("जुड़े PC: ", "Connected: ") + state.pcs.joinToString { "${it.label} (${it.ip})" }, fs.text, Modifier.weight(1f))
            FsLink(tr("सब हटाएँ", "Disconnect"), fs.danger.fg) { AppContainer.transfer.disconnectAll() }
        }
        Hint(state.statusLine.ifEmpty { tr("चालू है", "Running") }, fs.success.fg)
        Hint(tr("${TransferService.IDLE_MINUTES} मिनट काम न होने पर अपने आप बंद होगा।", "Stops by itself after ${TransferService.IDLE_MINUTES} idle minutes."))
        FsButton(tr("बंद करें", "Stop"), onStop, Modifier.fillMaxWidth(), color = fs.danger.fg)
    }
}

@Composable
private fun toneOf(ext: String): Tone {
    val fs = LocalFsColors.current
    return when (ext) {
        "pdf" -> fs.danger
        "xls", "xlsx", "csv", "ods" -> fs.success
        "doc", "docx", "txt", "rtf" -> fs.info
        "jpg", "jpeg", "png", "webp", "gif", "heic" -> fs.orange
        "mp4", "mkv", "mov", "mp3", "wav", "m4a", "zip", "rar", "7z" -> fs.warning
        else -> fs.accent
    }
}

@Composable
private fun FileName(name: String) {
    val ext = Names.extension(name).takeIf { it.length in 1..5 } ?: "file"
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FsBadge(ext.uppercase(), toneOf(ext))
        Title(name, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun OutRow(f: OutFile) {
    val fs = LocalFsColors.current
    val part = if (f.size > 0) f.sentBytes.toFloat() / f.size else null
    val done = f.downloadedCount > 0 && !f.transferring
    FsCard(padding = 12.dp) {
        FileName(f.name)
        if (f.sourcePath.isNotEmpty()) Hint("📁 ${f.sourcePath}")
        val size = if (f.size > 0) Formatters.bytes(f.size) else ""
        when {
            f.missing -> Hint(tr("⚠ यह फ़ाइल अब नहीं खुलती। इसे हटाकर दोबारा जोड़ें।", "⚠ This file cannot be opened any more. Remove it and add it again."), fs.danger.fg)
            f.transferring -> Hint(tr("PC ले रहा है: ", "The PC is taking it: ") + "${Formatters.bytes(f.sentBytes)} / $size", fs.info.fg)
            done -> Hint(tr("✓ PC पर पहुँची", "✓ On the PC") + " · ${Formatters.time(f.lastDownloadedAt)} · $size", fs.success.fg)
            else -> Hint(listOf(size, tr("PC की प्रतीक्षा में", "Waiting for the PC")).filter { it.isNotEmpty() }.joinToString(" · "))
        }
        if (f.transferring) FsProgress(part)
        Actions(f.uri, f.name, f.mime, f.sourcePath) {
            FsLink(tr("हटाएँ", "Remove"), fs.muted) { AppContainer.transfer.removeOutbox(f.id) }
        }
    }
}

@Composable
private fun InRow(f: InFile) = FsCard(padding = 12.dp) {
    FileName(f.name)
    Hint("${Formatters.bytes(f.size)} · ${Formatters.shortDateTime(f.time)}")
    Actions(f.uri, f.name, null, "${PhonePaths.ROOT}/Download/FileSetu/${f.name}")
}

/** What can be done with a file: open, share, copy to a folder, show its folder. */
@Composable
private fun Actions(uri: String, name: String, mime: String?, path: String, more: @Composable () -> Unit = {}) {
    val ctx = LocalContext.current
    val lang = LocalLang.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    val failed = tr("यह फ़ाइल नहीं खुल सकी", "This file could not be opened")
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime ?: "*/*")) { to ->
        if (to != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { copyFile(ctx.contentResolver, Uri.parse(uri), to) }
            ctx.toast(if (ok) trFor(lang, "✓ कॉपी हो गई", "✓ Copied") else trFor(lang, "कॉपी नहीं हो सकी", "Could not be copied"))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        more()
        FsLink(tr("खोलें", "Open")) { if (!ctx.openFile(uri, mime)) ctx.toast(failed) }
        Box {
            FsLink(tr("और ▾", "More ▾")) { menu = true }
            DropdownMenu(menu, { menu = false }) {
                @Composable
                fun entry(text: String, action: () -> Unit) = DropdownMenuItem({ Text(text) }, { menu = false; action() })
                entry(tr("शेयर करें", "Share")) { if (!ctx.shareFile(Uri.parse(uri), name, mime)) ctx.toast(failed) }
                entry(tr("किसी folder में कॉपी करें...", "Copy to a folder...")) { runCatching { save.launch(name) } }
                if (path.startsWith(PhonePaths.ROOT)) entry(tr("Folder दिखाएँ", "Show folder")) {
                    if (!ctx.openFolderOf(path)) ctx.toast(path, long = true)
                }
                entry(tr("नाम कॉपी करें", "Copy name")) { ctx.copyText(name) }
                if (path.isNotEmpty()) entry(tr("पूरा पाथ कॉपी करें", "Copy full path")) { ctx.copyText(path) }
            }
        }
    }
}

private fun copyFile(r: android.content.ContentResolver, from: Uri, to: Uri): Boolean = runCatching {
    r.openInputStream(from)!!.use { i -> r.openOutputStream(to)!!.use { o -> i.copyTo(o, 256 * 1024) } }
}.isSuccess

@Composable
private fun TextCard(notes: List<TextNote>, onStart: () -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionHeader(tr("टेक्स्ट / लिंक (${notes.size})", "Text / links (${notes.size})"), tr("साफ़ करें", "Clear").takeIf { notes.isNotEmpty() }) {
            AppContainer.transfer.clearNotes()
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FsField(draft, { draft = it }, tr("नंबर, लिंक या छोटा नोट", "Number, link or short note"), Modifier.weight(1f), lines = 2)
            FsButton(tr("भेजें", "Send"), {
                if (AppContainer.transfer.addNote(draft, fromPc = false)) {
                    draft = ""
                    onStart()
                }
            }, enabled = draft.isNotBlank())
        }
    }
}

private val LINK = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

@Composable
private fun NoteRow(n: TextNote, state: TransferUiState) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val copied = tr("कॉपी हुआ", "Copied")
    FsCard(padding = 12.dp) {
        Hint("${if (n.fromPc) tr("PC से", "From the PC") else tr("फ़ोन से", "From the phone")} · ${Formatters.shortDateTime(n.time)}", if (n.fromPc) fs.info.fg else fs.muted)
        SelectionContainer { Text(n.text, color = fs.text) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            FsLink(tr("हटाएँ", "Remove"), fs.muted) { AppContainer.transfer.deleteNote(n.id) }
            val file = state.outbox.firstOrNull { it.id == n.linkedOutboxId }
            if (file != null) FsLink(tr("फ़ाइल खोलें", "Open file")) { ctx.openFile(file.uri, file.mime) }
            LINK.find(n.text)?.let { link -> FsLink(tr("लिंक खोलें", "Open link")) { ctx.openLink(link.value) } }
            FsLink(tr("कॉपी", "Copy")) { ctx.copyText(n.text); ctx.toast(copied) }
        }
    }
}
