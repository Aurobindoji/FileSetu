package app.filesetu.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.filesetu.core.AppContainer
import app.filesetu.core.Formatters
import app.filesetu.core.LocalLang
import app.filesetu.core.rememberScreenLock
import app.filesetu.core.shareExport
import app.filesetu.core.toast
import app.filesetu.core.tr
import app.filesetu.core.trFor
import app.filesetu.mb.ImportResult
import app.filesetu.mb.MbAction
import app.filesetu.mb.MbBook
import app.filesetu.mb.MbEntryInput
import app.filesetu.mb.MbExporter
import app.filesetu.mb.MbRecord
import app.filesetu.mb.MbState
import app.filesetu.mb.PersonProfile
import app.filesetu.mb.Pictures
import app.filesetu.mb.Strokes
import app.filesetu.theme.Buttons
import app.filesetu.theme.FsAsk
import app.filesetu.theme.FsButton
import app.filesetu.theme.FsCard
import app.filesetu.theme.FsCheck
import app.filesetu.theme.FsDialog
import app.filesetu.theme.FsField
import app.filesetu.theme.FsLink
import app.filesetu.theme.FsOutlined
import app.filesetu.theme.FsPill
import app.filesetu.theme.FsPinField
import app.filesetu.theme.FsProgress
import app.filesetu.theme.Hint
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.Title
import app.filesetu.transfer.AndroidFiles
import app.filesetu.transfer.PinGuard
import kotlinx.coroutines.launch
import java.io.File

/** White paper with a line to sign on. [strokes] is the text form of what was drawn. */
@Composable
private fun SignaturePad(strokes: String, onChange: (String) -> Unit) {
    val current by rememberUpdatedState(strokes)
    val drawn = remember(strokes) { Strokes.decode(strokes) }
    var live by remember { mutableStateOf<Strokes?>(null) }
    Canvas(
        Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp)).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume() // or the form would scroll under the pen
                fun part(o: Offset) = (o.x / size.width).coerceIn(0f, 1f) to (o.y / size.height).coerceIn(0f, 1f)
                var s = part(down.position).let { (x, y) -> Strokes.decode(current).begin(x, y) }
                live = s
                while (true) {
                    val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (e.positionChanged()) {
                        s = part(e.position).let { (x, y) -> s.extend(x, y) }
                        live = s
                    }
                    e.consume()
                    if (!e.pressed) break
                }
                onChange(s.encode())
                live = null
            }
        },
    ) {
        drawRect(Color.White)
        val y = size.height * 0.76f
        drawLine(Color(0x55788291), Offset(size.width * 0.06f, y), Offset(size.width * 0.94f, y), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
        val ink = Strokes.ink(size.height / 24)
        (live ?: drawn).paths(size.width, size.height).forEach { drawContext.canvas.nativeCanvas.drawPath(it, ink) }
    }
}

/** A new handover: who, which book, and the proof (PIN, signature, photo). */
@Composable
fun EntryDialog(s: MbState, startAction: MbAction, startNumber: String, onClose: () -> Unit, onSaved: (MbRecord) -> Unit) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val lang = LocalLang.current
    val scope = rememberCoroutineScope()
    val lock = rememberScreenLock()
    val mb = AppContainer.mb
    fun t(hi: String, en: String) = trFor(lang, hi, en)

    // Everything here survives the camera app, even when Android ends FileSetu meanwhile.
    var give by rememberSaveable { mutableStateOf(startAction == MbAction.ISSUE) }
    var number by rememberSaveable { mutableStateOf(startNumber) }
    var work by rememberSaveable { mutableStateOf("") }
    var person by rememberSaveable { mutableStateOf("") }
    var post by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var remarks by rememberSaveable { mutableStateOf("") }
    var pin by rememberSaveable { mutableStateOf("") }
    var pinAgain by rememberSaveable { mutableStateOf("") }
    var noPin by rememberSaveable { mutableStateOf(false) }
    var strokes by rememberSaveable { mutableStateOf("") }
    var noSignature by rememberSaveable { mutableStateOf(false) }
    var photo by rememberSaveable { mutableStateOf("") }
    var pendingPhoto by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var confirmTwice by remember { mutableStateOf(false) }

    val action = if (give) MbAction.ISSUE else MbAction.RETURN
    val profile = s.findPerson(person)
    val twice = if (number.isBlank() || person.isBlank()) null else s.duplicateOf(number, action, person)

    fun fillPerson(name: String) {
        person = name
        val p = s.findPerson(name)
        val last = s.recordsOf(name).firstOrNull()
        post = p?.designation?.ifBlank { null } ?: last?.designation.orEmpty()
        phone = p?.phone?.ifBlank { null } ?: last?.phone.orEmpty()
    }
    fun fillBook(n: String) {
        number = n
        work = s.findBook(n)?.workName?.ifBlank { null } ?: s.latestFor(n)?.workName.orEmpty()
        // The one who has the book is the one who brings it back.
        if (!give && s.isOut(n)) fillPerson(s.latestFor(n)!!.personName)
    }
    LaunchedEffect(Unit) { if (startNumber.isNotEmpty() && work.isEmpty() && person.isEmpty()) fillBook(startNumber) }
    LaunchedEffect(twice?.last?.id) { if (twice != null) AppContainer.sound.warn() }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = File(pendingPhoto)
        if (ok && f.length() > 0) {
            if (photo.isNotEmpty()) File(photo).delete()
            photo = pendingPhoto
        } else f.delete()
        pendingPhoto = ""
    }
    fun close() {
        if (saving) return
        if (photo.isNotEmpty()) File(photo).delete()
        onClose()
    }

    /** What is wrong or missing, or null. Checks the PIN last, because a wrong one counts. */
    fun check(): String? {
        if (number.isBlank()) return t("MB संख्या लिखें।", "Enter the MB number.")
        if (person.isBlank()) return t("व्यक्ति का नाम लिखें।", "Enter the person's name.")
        if (!noSignature && strokes.isEmpty()) return t("हस्ताक्षर करवाएँ, या “बिना हस्ताक्षर” चुनें।", "Get a signature, or choose “Without signature”.")
        if (noPin) return null
        if (pin.length != 4) return t("4 अंकों का PIN डालें, या “बिना PIN” चुनें।", "Enter the 4-digit PIN, or choose “Without PIN”.")
        if (profile?.hasPin != true) return if (pin == pinAgain) null else t("दोनों PIN एक जैसे नहीं हैं।", "The two PINs are not the same.")
        return when (mb.checkPin(profile, pin)) {
            PinGuard.Verdict.OK -> null
            PinGuard.Verdict.WRONG -> { pin = ""; AppContainer.sound.warn(0); t("❌ ${profile.name} का PIN गलत है।", "❌ Wrong PIN for ${profile.name}.") }
            PinGuard.Verdict.WAIT -> mb.pinWaitSeconds(profile).let { t("कई बार गलत PIN। $it सेकंड रुकें।", "Too many wrong PINs. Wait $it seconds.") }
        }
    }

    fun save(sure: Boolean = false) {
        if (saving) return
        problem = check().orEmpty()
        if (problem.isNotEmpty()) return
        if (twice != null && !sure) { confirmTwice = true; return }
        saving = true
        scope.launch {
            runCatching {
                mb.addRecord(MbEntryInput(
                    number, work, action, person, post, phone, remarks,
                    pinVerified = !noPin,
                    newPin = pin.takeIf { !noPin && profile?.hasPin != true },
                    signaturePng = if (noSignature) null else Pictures.png(Strokes.decode(strokes).bitmap(900, 360)),
                    photo = photo.takeIf { it.isNotEmpty() }?.let(::File),
                ))
            }.onSuccess(onSaved).onFailure {
                saving = false
                problem = t("सेव नहीं हो सका: ${it.message}", "Could not be saved: ${it.message}")
            }
        }
    }

    FsDialog(tr("MB लेन-देन", "MB handover"), ::close, footer = {
        if (problem.isNotEmpty()) FsCard(tone = fs.danger, padding = 10.dp) { Hint(problem, fs.danger.fg) }
        val label = if (give) tr("✓ सेव करें: MB दी", "✓ Save: given") else tr("✓ सेव करें: MB वापस मिली", "✓ Save: taken back")
        FsButton(if (saving) tr("सेव हो रहा है...", "Saving...") else label, { save() }, Modifier.fillMaxWidth(), !saving, if (give) fs.orange.fg else fs.success.fg)
    }) {
        Buttons {
            FsPill(tr("मैंने दी", "Given by me"), give, { give = true }, Modifier.weight(1f), fs.orange)
            FsPill(tr("वापस मिली", "Taken back"), !give, { give = false; if (person.isBlank()) fillBook(number) }, Modifier.weight(1f), fs.success)
        }
        SuggestField(number, { number = it; problem = "" }, tr("MB संख्या *", "MB number *"), bookSuggestions(s)) { fillBook(it.value) }
        SuggestField(work, { work = it }, tr("कार्य का नाम", "Name of work"), remember(s) { s.workNames.map { Suggestion(it) } })
        SuggestField(
            person, { person = it; problem = "" }, if (give) tr("किसे दी *", "Given to *") else tr("किसने लौटाई *", "Returned by *"),
            remember(s) { personSuggestions(s) },
        ) { fillPerson(it.value) }
        twice?.let { d ->
            val at = Formatters.fullDateTime(d.last.timestamp)
            Blinking(
                if (give) tr("⚠ MB ${d.last.mbNumber} पहले से ${d.last.personName} के पास है ($at) और वापस नहीं आई है।", "⚠ MB ${d.last.mbNumber} is already with ${d.last.personName} ($at) and has not come back.")
                else tr("⚠ MB ${d.last.mbNumber} पहले ही ${d.last.personName} से वापस मिल चुकी है ($at)।", "⚠ MB ${d.last.mbNumber} already came back from ${d.last.personName} ($at)."),
                if (d.samePerson) fs.danger else fs.warning,
            )
        }
        SuggestField(post, { post = it }, tr("पदनाम", "Designation"), remember(s) { s.designations.map { Suggestion(it) } })
        SuggestField(phone, { phone = it }, tr("फ़ोन", "Phone"), remember(s) { s.phones.map { Suggestion(it) } }, keyboard = KeyboardType.Phone)
        SuggestField(remarks, { remarks = it }, tr("टिप्पणी", "Remarks"), remember(s) { s.remarks.map { Suggestion(it) } })

        FsCard(tone = fs.accent) {
            val known = profile?.hasPin == true
            Title(if (known) tr("🔑 ${profile?.name} का PIN", "🔑 PIN of ${profile?.name}") else tr("🔑 नया PIN", "🔑 New PIN"), fs.accent.fg)
            if (!noPin) {
                if (!known) Hint(tr("व्यक्ति अपना गुप्त 4 अंकों का PIN खुद चुने। आगे हर लेन-देन में यही लगेगा।", "The person chooses a secret 4-digit PIN. It is needed for every later handover."))
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    FsPinField(pin, { pin = it; problem = "" }, tr("4 अंकों का PIN", "4-digit PIN"), Modifier.weight(1f))
                    if (!known) FsPinField(pinAgain, { pinAgain = it; problem = "" }, tr("दोबारा", "Again"), Modifier.weight(1f))
                }
                if (known) {
                    val reset = tr("PIN भूल गए: नया बनाएँ", "PIN forgotten: make a new one")
                    FsLink(reset, fs.warning.fg) { lock(reset) { scope.launch { mb.resetPin(person); pin = ""; problem = "" } } }
                }
            }
            FsCheck(tr("बिना PIN सेव करें", "Without PIN"), noPin) { noPin = it; problem = "" }
        }
        FsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title(tr("✍ हस्ताक्षर", "✍ Signature"), modifier = Modifier.weight(1f))
                if (strokes.isNotEmpty() && !noSignature) FsLink(tr("मिटाएँ", "Clear"), fs.warning.fg) { strokes = "" }
            }
            if (!noSignature) SignaturePad(strokes) { strokes = it; problem = "" }
            FsCheck(tr("बिना हस्ताक्षर सेव करें", "Without signature"), noSignature) { noSignature = it; problem = "" }
        }
        FsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Title(tr("📷 फ़ोटो (वैकल्पिक)", "📷 Photo (optional)"), modifier = Modifier.weight(1f))
                if (photo.isNotEmpty()) FsLink(tr("हटाएँ", "Remove"), fs.danger.fg) { File(photo).delete(); photo = "" }
                FsLink(if (photo.isEmpty()) tr("फ़ोटो लें", "Take photo") else tr("फिर लें", "Again")) {
                    val f = mb.newCameraFile()
                    pendingPhoto = f.path
                    runCatching { camera.launch(AndroidFiles.share(ctx, f)) }.onFailure { problem = t("कैमरा नहीं खुला।", "The camera did not open.") }
                }
            }
            if (photo.isNotEmpty()) Picture(File(photo), tr("फ़ोटो", "Photo"))
        }
    }
    if (confirmTwice) FsAsk(
        tr("⚠ फिर भी सेव करें?", "⚠ Save anyway?"), tr("रजिस्टर के हिसाब से यह लेन-देन पहले ही हो चुका है।", "According to the register, this handover already happened."),
        tr("सेव करें", "Save"), { confirmTwice = false; save(sure = true) }, { confirmTwice = false }, color = fs.warning.fg,
    )
}

@Composable
fun EditRecordDialog(r: MbRecord, s: MbState, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var e by remember(r.id) { mutableStateOf(r) }
    FsDialog(tr("प्रविष्टि बदलें", "Change entry"), onClose, footer = {
        FsButton(tr("सेव करें", "Save"), { scope.launch { if (AppContainer.mb.updateRecord(e)) onClose() } }, Modifier.fillMaxWidth(), e.mbNumber.isNotBlank() && e.personName.isNotBlank())
    }) {
        Hint(tr("बदलाव का समय रसीद, Excel और PC पर दिखेगा।", "The time of the change is shown on the receipt, in Excel and on the PC."))
        Buttons {
            FsPill(tr("मैंने दी", "Given by me"), e.action == MbAction.ISSUE, { e = e.copy(action = MbAction.ISSUE) }, Modifier.weight(1f))
            FsPill(tr("वापस मिली", "Taken back"), e.action == MbAction.RETURN, { e = e.copy(action = MbAction.RETURN) }, Modifier.weight(1f))
        }
        SuggestField(e.mbNumber, { e = e.copy(mbNumber = it) }, tr("MB संख्या *", "MB number *"), bookSuggestions(s))
        FsField(e.workName, { e = e.copy(workName = it) }, tr("कार्य का नाम", "Name of work"))
        SuggestField(e.personName, { e = e.copy(personName = it) }, tr("व्यक्ति *", "Person *"), remember(s) { personSuggestions(s) })
        FsField(e.designation, { e = e.copy(designation = it) }, tr("पदनाम", "Designation"))
        FsField(e.phone, { e = e.copy(phone = it) }, tr("फ़ोन", "Phone"), keyboard = KeyboardType.Phone)
        FsField(e.remarks, { e = e.copy(remarks = it) }, tr("टिप्पणी", "Remarks"))
    }
}

// ------------------------------------------------------- lists in the settings

@Composable
fun BooksDialog(s: MbState, onClose: () -> Unit) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val lang = LocalLang.current
    val scope = rememberCoroutineScope()
    var many by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf("") }
    var edit by remember { mutableStateOf<MbBook?>(null) }
    var delete by remember { mutableStateOf<MbBook?>(null) }
    FsDialog(tr("📒 कार्यालय की MB", "📒 Office MBs"), onClose) {
        FsCard {
            Title(tr("MB जोड़ें", "Add MBs"))
            Hint(tr("कॉमा से: 101, 102, 103। या हर लाइन में एक: 101 - कार्य का नाम", "With commas: 101, 102, 103. Or one per line: 101 - name of work"))
            FsField(many, { many = it }, tr("MB संख्याएँ", "MB numbers"), lines = 3)
            FsField(date, { date = it }, tr("कार्यालय से मिलने की तिथि", "Received from the office on"))
            FsButton(tr("+ जोड़ें", "+ Add"), {
                scope.launch {
                    val n = AppContainer.mb.addBooks(many, date)
                    if (n > 0) many = ""
                    ctx.toast(if (n > 0) trFor(lang, "$n नई MB जुड़ीं", "$n MB(s) added") else trFor(lang, "ये सभी MB पहले से हैं", "All of these are there already"))
                }
            }, Modifier.fillMaxWidth(), many.isNotBlank())
        }
        for (b in s.allBooks) FsCard(padding = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Title("MB ${b.mbNumber}")
                    if (b.workName.isNotBlank()) Hint(b.workName)
                }
                FsLink(tr("बदलें", "Edit")) { edit = b }
                FsLink(tr("हटाएँ", "Delete"), fs.danger.fg) { delete = b }
            }
        }
    }
    edit?.let { b ->
        var e by remember(b) { mutableStateOf(b) }
        FsAsk(tr("MB ${b.mbNumber} बदलें", "Edit MB ${b.mbNumber}"), "", tr("सेव करें", "Save"), {
            scope.launch {
                if (AppContainer.mb.saveBook(b.mbNumber, e)) edit = null
                else ctx.toast(trFor(lang, "यह संख्या खाली है या किसी और MB की है", "This number is empty or belongs to another MB"))
            }
        }, { edit = null }) {
            FsField(e.mbNumber, { e = e.copy(mbNumber = it) }, tr("MB संख्या *", "MB number *"))
            FsField(e.workName, { e = e.copy(workName = it) }, tr("कार्य का नाम", "Name of work"))
            FsField(e.officeIssueDate, { e = e.copy(officeIssueDate = it) }, tr("कार्यालय से मिलने की तिथि", "Received from the office on"))
            FsField(e.totalPages, { e = e.copy(totalPages = it) }, tr("कुल पृष्ठ", "Pages"), keyboard = KeyboardType.Number)
        }
    }
    delete?.let { b ->
        val n = s.timeline(b.mbNumber).size
        var all by remember(b) { mutableStateOf(false) }
        FsAsk(
            tr("MB ${b.mbNumber} हटाएँ?", "Delete MB ${b.mbNumber}?"),
            if (n > 0 && !all) tr("इसकी $n प्रविष्टियाँ इतिहास में हैं, इसलिए यह MB सूची में दिखती रहेगी।", "It has $n entries in the history, so it stays visible in the list.") else "",
            tr("हटाएँ", "Delete"), { scope.launch { AppContainer.mb.deleteBook(b.mbNumber, all); delete = null } }, { delete = null }, color = fs.danger.fg,
        ) { if (n > 0) FsCheck(tr("इतिहास, हस्ताक्षर और फ़ोटो भी हमेशा के लिए मिटाएँ", "Also delete its history, signatures and photos for good"), all) { all = it } }
    }
}

@Composable
fun PersonsDialog(s: MbState, onClose: () -> Unit) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val lang = LocalLang.current
    val scope = rememberCoroutineScope()
    var edit by remember { mutableStateOf<PersonProfile?>(null) }
    var delete by remember { mutableStateOf<PersonProfile?>(null) }
    FsDialog(tr("👤 व्यक्ति और PIN", "👤 Persons and PINs"), onClose, footer = {
        FsButton(tr("+ नया व्यक्ति", "+ New person"), { edit = PersonProfile("") }, Modifier.fillMaxWidth())
    }) {
        if (s.persons.isEmpty()) Hint(tr("अभी कोई व्यक्ति नहीं है।", "Nobody yet."))
        for (p in s.persons) FsCard(padding = 10.dp) {
            Title(p.name)
            Hint(listOf(p.designation, p.phone).filter { it.isNotBlank() }.joinToString(" · "))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Hint(if (p.hasPin) tr("✓ PIN है", "✓ Has a PIN") else tr("PIN नहीं है", "No PIN"), if (p.hasPin) fs.success.fg else fs.muted, Modifier.weight(1f))
                FsLink(tr("बदलें", "Edit")) { edit = p }
                FsLink(tr("हटाएँ", "Delete"), fs.danger.fg) { delete = p }
            }
        }
    }
    edit?.let { p ->
        val new = p.name.isEmpty()
        var e by remember(p) { mutableStateOf(p) }
        var pin by remember(p) { mutableStateOf("") }
        var clear by remember(p) { mutableStateOf(false) }
        FsAsk(if (new) tr("नया व्यक्ति", "New person") else tr("${p.name} को बदलें", "Edit ${p.name}"), "", tr("सेव करें", "Save"), {
            if (pin.length in 1..3) ctx.toast(trFor(lang, "PIN में पूरे 4 अंक हों", "The PIN needs 4 digits")) else scope.launch {
                val ok = AppContainer.mb.savePerson(p.name.ifEmpty { null }, e.name, e.designation, e.phone, pin.ifEmpty { null }, clear)
                if (ok) edit = null else ctx.toast(trFor(lang, "नाम खाली है या पहले से मौजूद है", "The name is empty or already there"))
            }
        }, { edit = null }) {
            FsField(e.name, { e = e.copy(name = it) }, tr("नाम *", "Name *"))
            FsField(e.designation, { e = e.copy(designation = it) }, tr("पदनाम", "Designation"))
            FsField(e.phone, { e = e.copy(phone = it) }, tr("फ़ोन", "Phone"), keyboard = KeyboardType.Phone)
            if (!clear) FsPinField(pin, { pin = it }, if (p.hasPin) tr("नया PIN (बदलना हो तो)", "New PIN (to change it)") else tr("4 अंकों का PIN (वैकल्पिक)", "4-digit PIN (optional)"))
            if (p.hasPin) FsCheck(tr("PIN हटाएँ", "Remove the PIN"), clear) { clear = it; pin = "" }
        }
    }
    delete?.let { p ->
        FsAsk(
            tr("${p.name} को हटाएँ?", "Delete ${p.name}?"), tr("नाम और PIN सूची से हटेंगे। पुराने लेन-देन बने रहेंगे।", "The name and PIN leave the list. Earlier handovers stay."),
            tr("हटाएँ", "Delete"), { scope.launch { AppContainer.mb.deletePerson(p.name); delete = null } }, { delete = null }, color = fs.danger.fg,
        )
    }
}

@Composable
fun ExportDialog(s: MbState, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val lang = LocalLang.current
    val scope = rememberCoroutineScope()
    val lock = rememberScreenLock()
    var busy by remember { mutableStateOf(false) }
    var days by remember { mutableStateOf<List<String>?>(null) }

    fun work(job: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { job() }.onFailure { ctx.toast(trFor(lang, "नहीं हो सका। क्या यह FileSetu का बैकअप है?", "That did not work. Is it a FileSetu backup?"), long = true) }
            busy = false
        }
    }
    fun done(r: ImportResult) = ctx.toast(
        trFor(lang, "जुड़े: ${r.books} MB, ${r.persons} व्यक्ति, ${r.records} प्रविष्टियाँ, ${r.pictures} चित्र", "Added: ${r.books} MBs, ${r.persons} persons, ${r.records} entries, ${r.pictures} pictures"), long = true,
    )
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) work { done(ctx.contentResolver.openInputStream(uri)!!.use { AppContainer.mb.import(it) }) }
    }
    val find = AppContainer.mb::mediaFile
    val today = Formatters.todayKey()

    FsDialog(tr("📦 बैकअप, Excel और प्रिंट", "📦 Backup, Excel and print"), onClose) {
        if (busy) FsProgress(null)
        FsCard {
            Title(tr("पूरा बैकअप (ZIP)", "Complete backup (ZIP)"))
            Hint(tr("सभी MB, व्यक्ति, PIN, प्रविष्टियाँ, हस्ताक्षर और फ़ोटो। फ़ोन बदलने से पहले इसे Drive या PC पर रखें।", "All MBs, persons, PINs, entries, signatures and photos. Keep it on Drive or a PC before you change phones."))
            val name = tr("पूरा बैकअप बनाएँ", "Make a complete backup")
            FsButton(name, { lock(name) { work { ctx.shareExport("FileSetu_MB_$today.zip", "application/zip") { f -> f.outputStream().use { MbExporter.zip(s, find, it) } } } } }, Modifier.fillMaxWidth())
        }
        FsCard {
            Title(tr("बैकअप वापस लाएँ", "Restore"))
            Hint(tr("सिर्फ़ वही जुड़ता है जो यहाँ नहीं है; मौजूदा कुछ नहीं बदलता। पुराने JSON बैकअप भी चलते हैं।", "Only adds what is missing here and changes nothing. Old JSON backups work too."))
            FsOutlined(tr("बैकअप फ़ाइल चुनें", "Choose a backup file"), { open.launch(arrayOf("application/zip", "application/json", "*/*")) }, Modifier.fillMaxWidth())
            FsOutlined(tr("पिछले दिनों की अपने-आप बनी copy", "Automatic copies of the last days"), { days = AppContainer.mb.autoBackups() }, Modifier.fillMaxWidth())
            days?.let { list ->
                if (list.isEmpty()) Hint(tr("अभी कोई copy नहीं है।", "No copies yet."))
                for (d in list) FsLink("↩ $d") { work { done(AppContainer.mb.restoreAuto(d)) } }
            }
        }
        FsCard {
            Title(tr("Excel और प्रिंट", "Excel and print"))
            FsOutlined("📊 Excel (CSV)", { work { ctx.shareExport("FileSetu_MB_$today.csv", "text/csv") { it.writeBytes(MbExporter.csv(s, lang)) } } }, Modifier.fillMaxWidth())
            FsOutlined(tr("🖨 रिपोर्ट (हस्ताक्षर और फ़ोटो के साथ)", "🖨 Report (with signatures and photos)"), {
                work { ctx.shareExport("FileSetu_MB_$today.html", "text/html") { it.writeText(MbExporter.standaloneHtml(s, lang, find)) } }
            }, Modifier.fillMaxWidth())
        }
    }
}
