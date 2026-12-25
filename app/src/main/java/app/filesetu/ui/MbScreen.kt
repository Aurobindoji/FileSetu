package app.filesetu.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.filesetu.core.AppContainer
import app.filesetu.core.Formatters
import app.filesetu.core.LocalLang
import app.filesetu.core.rememberScreenLock
import app.filesetu.core.shareText
import app.filesetu.core.tr
import app.filesetu.mb.MbAction
import app.filesetu.mb.MbBook
import app.filesetu.mb.MbCrypto
import app.filesetu.mb.MbExporter
import app.filesetu.mb.MbRecord
import app.filesetu.mb.MbState
import app.filesetu.mb.Pictures
import app.filesetu.theme.Buttons
import app.filesetu.theme.FsAsk
import app.filesetu.theme.FsBadge
import app.filesetu.theme.FsButton
import app.filesetu.theme.FsCard
import app.filesetu.theme.FsDialog
import app.filesetu.theme.FsLink
import app.filesetu.theme.FsOutlined
import app.filesetu.theme.Hint
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.Title
import app.filesetu.theme.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ------------------------------------------------------------ shared pieces

data class Suggestion(val value: String, val detail: String = "", val badge: String = "", val person: Boolean = false)

/** A text field that offers what was typed before. Everything typed stays possible. */
@Composable
fun SuggestField(
    value: String, onChange: (String) -> Unit, label: String, all: List<Suggestion>, modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text, onPick: (Suggestion) -> Unit = { onChange(it.value) },
) {
    val fs = LocalFsColors.current
    val focus = LocalFocusManager.current
    var open by remember { mutableStateOf(false) }
    // Keeps the cursor and the keyboard's half-typed word, as long as the text is the same.
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    val shown = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    val words = value.trim().lowercase()
    val hits = remember(all, words) {
        all.filter { it.value.lowercase() != words && (words in it.value.lowercase() || words in it.detail.lowercase()) }.take(6)
    }
    Column(modifier) {
        OutlinedTextField(
            shown, { field = it; if (it.text != value) onChange(it.text); open = true },
            Modifier.fillMaxWidth().onFocusChanged { open = it.isFocused }, singleLine = true,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            keyboardOptions = KeyboardOptions(keyboardType = keyboard), shape = RoundedCornerShape(14.dp),
            trailingIcon = if (value.isEmpty()) null else ({ FsLink("✕", fs.muted) { onChange("") } }),
        )
        if (open) for (s in hits) Row(
            Modifier.fillMaxWidth().clickable { open = false; focus.clearFocus(); onPick(s) }.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Title(s.value)
                if (s.detail.isNotEmpty()) Hint(s.detail)
            }
            if (s.badge.isNotEmpty()) FsBadge(s.badge, fs.accent)
        }
    }
}

@Composable
fun bookSuggestions(s: MbState): List<Suggestion> {
    val out = tr("बाहर", "Out")
    return remember(s, out) { s.allBooks.map { Suggestion(it.mbNumber, it.workName, if (s.isOut(it.mbNumber)) "$out: ${s.latestFor(it.mbNumber)?.personName}" else "MB") } }
}

fun personSuggestions(s: MbState): List<Suggestion> = s.personNames.map { n ->
    val p = s.findPerson(n)
    Suggestion(n, listOfNotNull(p?.designation, p?.phone).filter { it.isNotBlank() }.joinToString(" · "), "👤", person = true)
}

/** Who has the book, in a word and a colour. */
@Composable
private fun statusOf(r: MbRecord, s: MbState): Pair<String, Tone> {
    val fs = LocalFsColors.current
    return when {
        r.action == MbAction.RETURN -> tr("वापस मिली", "Returned") to fs.success
        s.isGivenNow(r) -> tr("अभी बाहर", "Out now") to fs.orange
        else -> tr("दी गई थी", "Was given") to Tone(fs.muted, Color.Transparent, fs.cardBorder)
    }
}

/** A signature or photo, read outside the main thread. */
@Composable
fun Picture(file: File?, about: String, paper: Boolean = false) {
    val fs = LocalFsColors.current
    val image by produceState<ImageBitmap?>(null, file?.path, file?.lastModified()) {
        value = withContext(Dispatchers.IO) { file?.let { Pictures.read(it, 900) }?.asImageBitmap() }
    }
    val b = image
    if (b != null) Image(
        b, about, Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(12.dp)).background(if (paper) Color.White else Color.Transparent),
        contentScale = ContentScale.Fit,
    ) else if (file == null) Hint("$about: " + tr("यह चित्र इस फ़ोन में नहीं है", "this picture is not on this phone"), fs.warning.fg)
}

@Composable
fun Blinking(text: String, tone: Tone) {
    val pulse by rememberInfiniteTransition(label = "warn").animateFloat(0.35f, 1f, infiniteRepeatable(tween(480), RepeatMode.Reverse), label = "warn")
    FsCard(tone = tone.copy(border = tone.fg.copy(alpha = pulse)), borderWidth = 2.dp) {
        Text(text, color = tone.fg, fontWeight = FontWeight.Bold)
    }
}

// ----------------------------------------------------------------- the screen

@Composable
fun MbScreen(s: MbState) {
    val fs = LocalFsColors.current
    var filter by rememberSaveable { mutableStateOf(0) } // 0 all, 1 given out, 2 with me
    var search by rememberSaveable { mutableStateOf("") }
    var person by rememberSaveable { mutableStateOf("") }
    // Open dialogs, by what they show, so that turning the phone does not close them.
    var entry by rememberSaveable { mutableStateOf<String?>(null) } // "ISSUE|number"
    var book by rememberSaveable { mutableStateOf<String?>(null) }
    var record by rememberSaveable { mutableStateOf<String?>(null) }
    var receipt by rememberSaveable { mutableStateOf<String?>(null) }
    fun handover(action: MbAction, number: String = "") { entry = "${action.wire}|$number" }

    val books = remember(s, filter, search) {
        val w = search.trim().lowercase()
        s.allBooks.filter { b ->
            val last = s.latestFor(b.mbNumber)
            (filter == 0 || s.isOut(b.mbNumber) == (filter == 1)) &&
                (w.isEmpty() || listOf(b.mbNumber, b.workName, last?.personName.orEmpty()).any { w in it.lowercase() })
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("new") {
            FsButton(tr("+ नया लेन-देन (MB दें / वापस लें)", "+ New handover (give / take back)"), { handover(MbAction.ISSUE) }, Modifier.fillMaxWidth(), enabled = s.loaded)
        }
        item("counts") {
            Buttons {
                for ((i, label, n, tone) in listOf(
                    Count(0, tr("मेरी MB", "My MBs"), s.stats.totalBooks, fs.info),
                    Count(1, tr("बाहर", "Given out"), s.stats.givenOutCount, fs.orange),
                    Count(2, tr("मेरे पास", "With me"), s.stats.withMeCount, fs.success),
                )) FsCard(
                    Modifier.weight(1f), if (person.isEmpty() && filter == i) tone else null, if (person.isEmpty() && filter == i) 2.dp else 1.dp, 10.dp,
                    { filter = i; person = ""; search = "" },
                ) {
                    Title("$n", tone.fg, style = MaterialTheme.typography.titleLarge)
                    Hint(label)
                }
            }
        }
        item("search") {
            SuggestField(
                search, { search = it; person = "" }, tr("MB संख्या या व्यक्ति खोजें", "Search MB number or person"),
                bookSuggestions(s) + remember(s) { personSuggestions(s) },
            ) { if (it.person) { person = it.value; search = it.value } else { search = ""; book = it.value } }
        }

        if (person.isNotEmpty()) {
            val all = s.recordsOf(person)
            val (now, past) = all.partition(s::isGivenNow)
            item("person") {
                FsCard(tone = fs.accent) {
                    val p = s.findPerson(person)
                    Title("👤 $person", style = MaterialTheme.typography.titleMedium)
                    Hint(listOf(p?.designation ?: all.firstOrNull()?.designation, p?.phone ?: all.firstOrNull()?.phone).filter { !it.isNullOrBlank() }.joinToString(" · "))
                    Hint(tr("अभी इनके पास ${now.size} MB · कुल लेन-देन ${all.size}", "Has ${now.size} MB(s) now · ${all.size} handovers in all"), fs.accent.fg)
                    FsLink(tr("सभी MB पर वापस", "Back to all MBs")) { person = ""; search = "" }
                }
            }
            if (now.isEmpty()) item("clear") { FsCard(tone = fs.success) { Hint(tr("✓ इनके पास कोई MB बाकी नहीं है।", "✓ Nothing is left with this person."), fs.success.fg) } }
            items(now, key = { it.id }) { r -> RecordCard(r, s, { record = r.id }) { handover(MbAction.RETURN, r.mbNumber) } }
            if (past.isNotEmpty()) item("past") { Title(tr("पुराना इतिहास (${past.size})", "Earlier (${past.size})")) }
            items(past, key = { it.id }) { r -> RecordCard(r, s, { record = r.id }) }
        } else {
            if (books.isEmpty()) item("none") {
                Hint(when {
                    !s.loaded -> tr("खुल रहा है...", "Loading...")
                    search.isNotEmpty() -> tr("कुछ नहीं मिला।", "Nothing found.")
                    filter == 1 -> tr("कोई MB बाहर नहीं है।", "No MB is out.")
                    else -> tr("अभी कोई MB नहीं है। ⚙ सेटिंग्स → MB में अपनी MB जोड़ें।", "No MBs yet. Add yours in ⚙ Settings → MB.")
                }, modifier = Modifier.padding(16.dp))
            }
            items(books, key = { MbCrypto.norm(it.mbNumber) }) { b ->
                BookCard(b, s, { book = b.mbNumber }) { out -> handover(if (out) MbAction.RETURN else MbAction.ISSUE, b.mbNumber) }
            }
        }
    }

    entry?.let { e ->
        EntryDialog(s, MbAction.fromWire(e.substringBefore('|')), e.substringAfter('|'), { entry = null }) { entry = null; receipt = it.id }
    }
    receipt?.let { id -> s.records.firstOrNull { it.id == id } }?.let { ReceiptDialog(it) { receipt = null } }
    book?.let { n ->
        BookDialog(n, s, { book = null }, { book = null; record = it }) { book = null; handover(it, n) }
    }
    record?.let { id -> s.records.firstOrNull { it.id == id } }?.let { r ->
        RecordDialog(r, s, { record = null }, { record = null; book = r.mbNumber }) { record = null; handover(MbAction.RETURN, r.mbNumber) }
    }
}

private data class Count(val index: Int, val label: String, val n: Int, val tone: Tone)

@Composable
private fun BookCard(b: MbBook, s: MbState, onOpen: () -> Unit, onHandover: (out: Boolean) -> Unit) {
    val fs = LocalFsColors.current
    val last = s.latestFor(b.mbNumber)
    val out = s.isOut(b.mbNumber)
    FsCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Title("MB ${b.mbNumber}", style = MaterialTheme.typography.titleMedium)
                    if (out) FsBadge(tr("बाहर", "Out"), fs.orange) else FsBadge(tr("मेरे पास", "With me"), fs.success)
                }
                if (b.workName.isNotBlank()) Hint(b.workName)
                if (last != null) {
                    val at = Formatters.shortDateTime(last.timestamp)
                    Hint(if (out) tr("👤 ${last.personName} के पास · $at", "👤 With ${last.personName} · $at") else tr("👤 ${last.personName} से वापस · $at", "👤 Back from ${last.personName} · $at"))
                }
            }
            FsLink(if (out) tr("वापस लें", "Take back") else tr("दें", "Give"), if (out) fs.success.fg else fs.orange.fg) { onHandover(out) }
        }
    }
}

@Composable
private fun RecordCard(r: MbRecord, s: MbState, onOpen: () -> Unit, onTakeBack: (() -> Unit)? = null) {
    val fs = LocalFsColors.current
    FsCard(onClick = onOpen) {
        val (word, tone) = statusOf(r, s)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Title("MB ${r.mbNumber}", style = MaterialTheme.typography.titleMedium)
            FsBadge(word, tone)
        }
        Hint("${r.personName} · ${Formatters.shortDateTime(r.timestamp)}", fs.text)
        if (r.workName.isNotBlank()) Hint(r.workName)
        val proof = MbExporter.proof(r, LocalLang.current)
        Hint(if (proof.isEmpty()) r.receiptCode else "✓ $proof", if (proof.isEmpty()) fs.muted else fs.success.fg)
        if (onTakeBack != null) FsLink(tr("↩ वापस लें", "↩ Take back"), fs.success.fg, onClick = onTakeBack)
    }
}

// ------------------------------------------------------------------- dialogs

@Composable
private fun ReceiptDialog(r: MbRecord, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val text = MbExporter.receipt(r, LocalLang.current)
    FsAsk(
        tr("✅ सेव हो गया", "✅ Saved"), text, tr("📤 रसीद शेयर करें", "📤 Share receipt"),
        { ctx.shareText(text, "MB ${r.mbNumber}"); onClose() }, onClose, tr("ठीक है", "OK"), color = LocalFsColors.current.success.fg,
    )
}

@Composable
private fun BookDialog(number: String, s: MbState, onClose: () -> Unit, onRecord: (String) -> Unit, onHandover: (MbAction) -> Unit) {
    val fs = LocalFsColors.current
    val book = s.findBook(number)
    val out = s.isOut(number)
    val history = remember(s, number) { s.timeline(number) }
    FsDialog(
        "📒 MB $number", onClose,
        listOf(book?.workName, book?.officeIssueDate?.ifBlank { null }?.let { tr("कार्यालय से: $it", "From the office: $it") }, book?.totalPages?.ifBlank { null }?.let { tr("$it पृष्ठ", "$it pages") })
            .filter { !it.isNullOrBlank() }.joinToString(" · "),
        footer = {
            if (out) FsButton(tr("↩ वापस लें", "↩ Take back"), { onHandover(MbAction.RETURN) }, Modifier.fillMaxWidth(), color = fs.success.fg)
            else FsButton(tr("↗ किसी को दें", "↗ Give to somebody"), { onHandover(MbAction.ISSUE) }, Modifier.fillMaxWidth(), color = fs.orange.fg)
        },
    ) {
        FsCard(tone = if (out) fs.orange else fs.success) {
            val who = s.latestFor(number)?.personName
            Title(if (out) tr("अभी $who के पास है", "Now with $who") else tr("अभी आपके पास है", "Now with you"), if (out) fs.orange.fg else fs.success.fg)
        }
        Title(tr("इतिहास (${history.size})", "History (${history.size})"))
        if (history.isEmpty()) Hint(tr("इस MB का अभी कोई लेन-देन नहीं हुआ।", "This MB was never handed over."))
        history.forEach { r -> RecordCard(r, s, { onRecord(r.id) }) }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    if (value.isNotBlank()) Row(Modifier.fillMaxWidth()) {
        Hint(label, modifier = Modifier.width(110.dp))
        Text(value, Modifier.weight(1f), color = LocalFsColors.current.text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun RecordDialog(r: MbRecord, s: MbState, onClose: () -> Unit, onBook: () -> Unit, onTakeBack: () -> Unit) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val lang = LocalLang.current
    val scope = rememberCoroutineScope()
    val lock = rememberScreenLock()
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    FsDialog("MB ${r.mbNumber}", onClose, r.workName, footer = {
        if (s.isGivenNow(r)) FsButton(tr("↩ वापस लें", "↩ Take back"), onTakeBack, Modifier.fillMaxWidth(), color = fs.success.fg)
        Buttons {
            FsOutlined(tr("📤 रसीद", "📤 Receipt"), { ctx.shareText(MbExporter.receipt(r, lang), "MB ${r.mbNumber}") }, Modifier.weight(1f))
            FsOutlined(tr("📜 इतिहास", "📜 History"), onBook, Modifier.weight(1f))
        }
    }) {
        val (word, tone) = statusOf(r, s)
        FsBadge(word, tone)
        Detail(tr("व्यक्ति", "Person"), r.personName + if (r.designation.isBlank()) "" else " (${r.designation})")
        Detail(tr("फ़ोन", "Phone"), r.phone)
        Detail(tr("दिनांक व समय", "Date & time"), Formatters.fullDateTime(r.timestamp))
        Detail(tr("सत्यापन", "Verification"), MbExporter.proof(r, lang).ifEmpty { tr("मैनुअल", "Manual") })
        Detail(tr("टिप्पणी", "Remarks"), r.remarks)
        Detail(tr("रसीद कोड", "Receipt code"), r.receiptCode)
        if (r.editedAt > 0) FsCard(tone = fs.warning) {
            Hint("✏ " + MbExporter.editedNote(r, lang) + tr("। PIN, हस्ताक्षर और फ़ोटो बदलाव से पहले के हैं।", ". PIN, signature and photo are from before the change."), fs.warning.fg)
        }
        r.signatureFile?.let { Picture(AppContainer.mb.mediaFile(it), tr("हस्ताक्षर", "Signature"), paper = true) }
        r.photoFile?.let { Picture(AppContainer.mb.mediaFile(it), tr("फ़ोटो", "Photo")) }
        Row {
            val edit = tr("प्रविष्टि बदलें", "Change entry")
            val delete = tr("प्रविष्टि हटाएँ", "Delete entry")
            FsLink("✏ $edit") { lock(edit) { editing = true } }
            FsLink("🗑 $delete", fs.danger.fg) { lock(delete) { deleting = true } }
        }
    }
    if (editing) EditRecordDialog(r, s) { editing = false }
    if (deleting) FsAsk(
        tr("प्रविष्टि हटाएँ?", "Delete this entry?"), tr("MB ${r.mbNumber} की यह प्रविष्टि और उसके हस्ताक्षर व फ़ोटो हमेशा के लिए मिट जाएँगे।", "This entry of MB ${r.mbNumber}, its signature and photo will be gone for good."),
        tr("हटाएँ", "Delete"), { scope.launch { AppContainer.mb.deleteRecord(r.id) }; onClose() }, { deleting = false }, color = fs.danger.fg,
    )
}
