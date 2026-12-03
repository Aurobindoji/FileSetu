package app.filesetu

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MbViewMode { GIVEN_OUT, MY_MBS, ALL_HISTORY }

private data class MbDraftPreset(
    val action: String = MbStore.ACTION_ISSUE,
    val mbNumber: String = "",
    val workName: String = "",
    val personName: String = "",
    val designation: String = "",
    val phone: String = "",
)

private data class SuggestionItem(
    val title: String,
    val subtitle: String = "",
    val tag: String = "",
)

private fun shareReceipt(ctx: Context, record: MbRecord, en: Boolean) {
    val text = MbStore.buildReceiptText(record, en)
    val intent = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text)
    runCatching {
        ctx.startActivity(Intent.createChooser(intent, if (en) "Share MB Receipt" else "MB रसीद शेयर करें"))
    }
}

/**
 * Reusable text field with an inline non-focus-stealing autocomplete dropdown.
 * Typing filters past entries; tapping the ▾ icon shows all suggestions immediately.
 */
@Composable
private fun AutocompleteField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    suggestions: List<SuggestionItem>,
    onSelect: (SuggestionItem) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
) {
    val focusManager = LocalFocusManager.current
    var expanded by remember { mutableStateOf(false) }
    var tfv by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    var suppressImeUntil by remember { mutableStateOf(0L) }

    // Keep internal TextFieldValue synced with authoritative `value` (cursor at end, no stale IME composition)
    if (tfv.text != value) {
        tfv = TextFieldValue(text = value, selection = TextRange(value.length), composition = null)
    }

    val matches = remember(value, suggestions) {
        val q = value.trim().lowercase(Locale.ROOT)
        val filtered = if (q.isEmpty()) {
            suggestions
        } else {
            suggestions.filter { item ->
                item.title.lowercase(Locale.ROOT).contains(q) ||
                    item.subtitle.lowercase(Locale.ROOT).contains(q)
            }
        }
        filtered.take(6)
    }

    val showDropdown = expanded && matches.isNotEmpty()

    Column(modifier = modifier) {
        OutlinedTextField(
            value = tfv,
            onValueChange = { next ->
                val now = SystemClock.uptimeMillis()
                // Ignore stale Gboard IME composing flushes right after selecting an item from dropdown or clearing
                if (now < suppressImeUntil) {
                    return@OutlinedTextField
                }
                val textChanged = next.text != tfv.text
                tfv = next
                if (textChanged) {
                    onValueChange(next.text)
                    expanded = next.text.isNotEmpty()
                }
            },
            label = if (label.isNotEmpty()) { { Text(label) } } else null,
            placeholder = if (placeholder.isNotEmpty()) { { Text(placeholder) } } else null,
            singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (value.isNotEmpty()) {
                        Text(
                            "✕",
                            fontSize = 14.sp,
                            color = Color.Gray,
                            modifier = Modifier
                                .clickable {
                                    suppressImeUntil = SystemClock.uptimeMillis() + 300L
                                    tfv = TextFieldValue("", TextRange(0), composition = null)
                                    onValueChange("")
                                    expanded = false
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    if (suggestions.isNotEmpty()) {
                        Text(
                            if (showDropdown) "▴" else "▾",
                            fontSize = 16.sp,
                            color = Color(0xFF1565C0),
                            modifier = Modifier
                                .clickable { expanded = !expanded }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { st ->
                    if (!st.isFocused) expanded = false
                },
        )

        if (showDropdown) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, Color(0xFFCFD8DC)),
                color = Color(0xFFFAFCFF),
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            ) {
                Column {
                    matches.forEachIndexed { idx, item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    suppressImeUntil = SystemClock.uptimeMillis() + 350L
                                    expanded = false
                                    tfv = TextFieldValue(
                                        text = item.title,
                                        selection = TextRange(item.title.length),
                                        composition = null,
                                    )
                                    onSelect(item)
                                    focusManager.clearFocus()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (item.subtitle.isNotBlank()) {
                                    Text(item.subtitle, fontSize = 11.5.sp, color = Color(0xFF5F6B7A), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (item.tag.isNotBlank()) {
                                Text(
                                    item.tag,
                                    fontSize = 11.sp,
                                    color = Color(0xFF1565C0),
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                        if (idx < matches.lastIndex) HorizontalDivider(color = Color(0xFFE6ECF2))
                    }
                }
            }
        }
    }
}

@Composable
fun MbRegisterTab(
    activity: ComponentActivity,
    en: Boolean,
    modifier: Modifier = Modifier,
) {
    fun t(hi: String, enText: String) = if (en) enText else hi

    val allRecords by MbStore.records.collectAsState()
    val masterBooks by MbStore.books.collectAsState()
    val allPersons by MbStore.persons.collectAsState()

    val bookStates = remember(masterBooks, allRecords) { MbStore.allBookStates(masterBooks, allRecords) }
    val givenOutStates = remember(bookStates) { bookStates.filter { it.isGivenOut } }
    val withMeCount = remember(bookStates) { bookStates.count { !it.isGivenOut } }

    var viewMode by remember { mutableStateOf(MbViewMode.MY_MBS) }
    var query by remember { mutableStateOf("") }
    var selectedPersonFilter by remember { mutableStateOf<String?>(null) }
    var entryPreset by remember { mutableStateOf<MbDraftPreset?>(null) }
    var viewingRecord by remember { mutableStateOf<MbRecord?>(null) }
    var viewingBookHistory by remember { mutableStateOf<String?>(null) }
    var showManageBooks by remember { mutableStateOf(false) }
    var showManagePersons by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<MbRecord?>(null) }
    var savedReceiptRecord by remember { mutableStateOf<MbRecord?>(null) }

    val requirePhonePin = rememberPhonePinGuard(activity)

    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    // Search dropdown combines all MBs (opens full timeline) + all past persons
    val searchSuggestions = remember(bookStates, allPersons, allRecords, en) {
        val list = mutableListOf<SuggestionItem>()
        bookStates.forEach { st ->
            val statusSub = if (st.isGivenOut) {
                t("बाहर: ${st.latest?.personName ?: ""}", "With ${st.latest?.personName ?: ""}")
            } else {
                t("मेरे पास (${st.historyCount} रिकॉर्ड)", "With Me (${st.historyCount} records)")
            }
            val sub = listOf(st.book.workName, statusSub).filter { it.isNotBlank() }.joinToString(" · ")
            list += SuggestionItem(title = st.book.mbNumber, subtitle = sub, tag = t("MB इतिहास →", "MB History →"))
        }
        MbStore.personSuggestions(allPersons, allRecords).forEach { p ->
            val sub = listOf(p.designation, if (p.hasPin) t("🔒 PIN सेट", "🔒 PIN Set") else "").filter { it.isNotBlank() }.joinToString(" · ")
            list += SuggestionItem(title = p.name, subtitle = sub, tag = t("व्यक्ति", "Person"))
        }
        list
    }

    val q = query.trim().lowercase(Locale.ROOT)
    val activePersonHeading = remember(q, selectedPersonFilter, allPersons, allRecords, bookStates) {
        if (q.isEmpty()) return@remember null
        val explicit = selectedPersonFilter?.takeIf { it.equals(query.trim(), ignoreCase = true) }
        val isPersonQuery = explicit != null || (
            (allPersons.any { it.name.lowercase(Locale.ROOT).contains(q) } ||
                allRecords.any { it.personName.lowercase(Locale.ROOT).contains(q) }) &&
                bookStates.none { it.book.mbNumber.lowercase(Locale.ROOT).contains(q) }
            )
        if (!isPersonQuery) return@remember null
        val exactProfile = allPersons.find { it.name.equals(explicit ?: query.trim(), ignoreCase = true) }
            ?: allPersons.find { it.name.lowercase(Locale.ROOT).contains(q) }
        val sampleRec = allRecords.find { it.personName.equals(explicit ?: query.trim(), ignoreCase = true) }
            ?: allRecords.find { it.personName.lowercase(Locale.ROOT).contains(q) }
        PersonSuggestion(
            name = exactProfile?.name ?: sampleRec?.personName ?: (explicit ?: query.trim()),
            designation = exactProfile?.designation?.ifBlank { sampleRec?.designation ?: "" } ?: (sampleRec?.designation ?: ""),
            phone = exactProfile?.phone?.ifBlank { sampleRec?.phone ?: "" } ?: (sampleRec?.phone ?: ""),
            hasPin = exactProfile?.hasPin == true,
        )
    }
    val personHeaderActive = activePersonHeading != null

    val filteredBooks = remember(bookStates, givenOutStates, allRecords, viewMode, q, activePersonHeading) {
        val src = if (viewMode == MbViewMode.GIVEN_OUT) givenOutStates else bookStates
        if (q.isEmpty()) src
        else if (activePersonHeading != null) {
            val pq = activePersonHeading.name.lowercase(Locale.ROOT)
            if (viewMode == MbViewMode.GIVEN_OUT) {
                src.filter { it.isGivenOut && (it.latest?.personName ?: "").lowercase(Locale.ROOT).contains(pq) }
            } else {
                // Include every MB this person ever took or returned
                val touchedMbs = allRecords
                    .filter { it.personName.lowercase(Locale.ROOT).contains(pq) }
                    .map { it.mbNumber.trim().lowercase(Locale.ROOT) }
                    .toSet()
                src.filter { st ->
                    st.book.mbNumber.trim().lowercase(Locale.ROOT) in touchedMbs ||
                        (st.latest?.personName ?: "").lowercase(Locale.ROOT).contains(pq)
                }
            }
        } else {
            src.filter { st ->
                st.book.mbNumber.lowercase(Locale.ROOT).contains(q) ||
                    st.book.workName.lowercase(Locale.ROOT).contains(q) ||
                    (st.latest?.personName ?: "").lowercase(Locale.ROOT).contains(q) ||
                    (st.latest?.designation ?: "").lowercase(Locale.ROOT).contains(q)
            }
        }
    }

    val filteredHistory = remember(allRecords, q) {
        if (q.isEmpty()) allRecords
        else allRecords.filter { r ->
            r.mbNumber.lowercase(Locale.ROOT).contains(q) ||
                r.personName.lowercase(Locale.ROOT).contains(q) ||
                r.designation.lowercase(Locale.ROOT).contains(q) ||
                r.workName.lowercase(Locale.ROOT).contains(q) ||
                r.remarks.lowercase(Locale.ROOT).contains(q)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Summary strip
        item {
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(
                    label = t("बाहर (मैंने दी)", "Given Out"),
                    count = givenOutStates.size,
                    bg = Color(0xFFFFF3E0),
                    accent = Color(0xFFE65100),
                    selected = viewMode == MbViewMode.GIVEN_OUT,
                    onClick = { viewMode = MbViewMode.GIVEN_OUT },
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    label = t("मेरी MBs (पास)", "My MBs ($withMeCount)"),
                    count = bookStates.size,
                    bg = Color(0xFFE8F5E9),
                    accent = Color(0xFF2E7D32),
                    selected = viewMode == MbViewMode.MY_MBS,
                    onClick = { viewMode = MbViewMode.MY_MBS },
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    label = t("कुल लेन-देन", "All History"),
                    count = allRecords.size,
                    bg = Color(0xFFE3F2FD),
                    accent = Color(0xFF1565C0),
                    selected = viewMode == MbViewMode.ALL_HISTORY,
                    onClick = { viewMode = MbViewMode.ALL_HISTORY },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Primary action buttons: Given by Me | Returned to Me
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { entryPreset = MbDraftPreset(action = MbStore.ACTION_ISSUE) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE65100)),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text(t("+ मैंने दी", "+ Given by Me"), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = { entryPreset = MbDraftPreset(action = MbStore.ACTION_RETURN) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text(t("↩ वापस मिली", "↩ Returned to Me"), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showManageBooks = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        t("📚 MB सूची (Add/Edit)", "📚 Manage MBs"),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = { showManagePersons = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        t("👥 व्यक्ति (Add/Edit)", "👥 Persons"),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Autocomplete Search Bar (pick an MB to jump straight to its full history!)
        item {
            AutocompleteField(
                value = query,
                onValueChange = {
                    query = it
                    if (it.isBlank()) selectedPersonFilter = null
                },
                label = "",
                placeholder = t("MB क्र. या नाम लिखें (ड्रॉपडाउन से चुनें)…", "Type MB no. or person (pick from dropdown)…"),
                suggestions = searchSuggestions,
                onSelect = { item ->
                    val matchedBook = bookStates.find { it.book.mbNumber.equals(item.title, ignoreCase = true) }
                    if (matchedBook != null) {
                        query = ""
                        selectedPersonFilter = null
                        viewingBookHistory = matchedBook.book.mbNumber
                    } else {
                        query = item.title
                        selectedPersonFilter = item.title
                    }
                },
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = viewMode == MbViewMode.MY_MBS,
                    onClick = { viewMode = MbViewMode.MY_MBS },
                    label = { Text(t("मेरी MBs (${bookStates.size})", "My MBs (${bookStates.size})")) },
                )
                FilterChip(
                    selected = viewMode == MbViewMode.GIVEN_OUT,
                    onClick = { viewMode = MbViewMode.GIVEN_OUT },
                    label = { Text(t("बाहर (${givenOutStates.size})", "Given Out (${givenOutStates.size})")) },
                )
                FilterChip(
                    selected = viewMode == MbViewMode.ALL_HISTORY,
                    onClick = { viewMode = MbViewMode.ALL_HISTORY },
                    label = { Text(t("पूरा इतिहास", "All History")) },
                )
            }
        }

        // Single Person Heading at top when filtered by person (no repeated person name on every MB card!)
        activePersonHeading?.let { person ->
            item(key = "person_heading") {
                val pq = person.name.lowercase(Locale.ROOT)
                val pOut = givenOutStates.count { (it.latest?.personName ?: "").lowercase(Locale.ROOT).contains(pq) }
                val pHist = allRecords.count { it.personName.lowercase(Locale.ROOT).contains(pq) }
                val pMbs = allRecords.filter { it.personName.lowercase(Locale.ROOT).contains(pq) }
                    .map { it.mbNumber.trim().lowercase(Locale.ROOT) }.toSet().size

                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F1FC)),
                    border = BorderStroke(1.5.dp, Color(0xFF1565C0)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "👤 " + person.name + if (person.designation.isNotBlank()) " (${person.designation})" else "",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF0D47A1),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (person.hasPin) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        t("🔒 PIN", "🔒 PIN"),
                                        fontSize = 11.sp,
                                        color = Color(0xFF2E7D32),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Text(
                                listOf(
                                    t("बाहर: $pOut", "Given Out: $pOut"),
                                    t("MBs: $pMbs", "MBs: $pMbs"),
                                    t("लेन-देन: $pHist", "Entries: $pHist"),
                                    if (person.phone.isNotBlank()) person.phone else "",
                                ).filter { it.isNotBlank() }.joinToString(" · "),
                                fontSize = 12.sp,
                                color = Color(0xFF374151),
                            )
                            Text(
                                t("नीचे किसी भी MB पर टैप करके उसका पूरा विवरण व इतिहास देखें:", "Tap any MB below to view its full details & history:"),
                                fontSize = 11.5.sp,
                                color = Color(0xFF5F6B7A),
                            )
                        }
                        TextButton(
                            onClick = {
                                query = ""
                                selectedPersonFilter = null
                            },
                        ) { Text("✕", fontSize = 16.sp, color = Color(0xFF0D47A1)) }
                    }
                }
            }
        }

        // Content list based on selected mode
        if (viewMode == MbViewMode.MY_MBS || viewMode == MbViewMode.GIVEN_OUT) {
            if (filteredBooks.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F7FA)),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    ) {
                        Text(
                            when {
                                q.isNotBlank() -> t("खोज के अनुसार कोई MB नहीं मिली।", "No matching MBs found.")
                                viewMode == MbViewMode.GIVEN_OUT -> t(
                                    "अभी आपकी कोई भी MB किसी और के पास नहीं है।",
                                    "None of your MBs are currently given out.",
                                )
                                else -> t(
                                    "अभी कोई MB दर्ज नहीं है। ऊपर \"📚 कार्यालय से प्राप्त MBs जोड़ें\" दबाकर एक बार में अपनी सभी MBs जोड़ लें।",
                                    "No MBs added yet. Tap \"📚 Add Office-Issued MBs\" above to enter all your office MBs at once.",
                                )
                            },
                            color = Color.Gray,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
            items(filteredBooks, key = { "bk_" + it.book.mbNumber.lowercase(Locale.ROOT) }) { st ->
                MbBookCard(
                    state = st,
                    timeText = st.latest?.let { timeFmt.format(Date(it.timestamp)) } ?: "",
                    en = en,
                    hidePersonName = personHeaderActive,
                    onOpenHistory = { viewingBookHistory = st.book.mbNumber },
                    onGiveOrReturn = {
                        if (st.isGivenOut && st.latest != null) {
                            entryPreset = MbDraftPreset(
                                action = MbStore.ACTION_RETURN,
                                mbNumber = st.book.mbNumber,
                                workName = st.book.workName.ifBlank { st.latest.workName },
                                personName = st.latest.personName,
                                designation = st.latest.designation,
                                phone = st.latest.phone,
                            )
                        } else {
                            entryPreset = MbDraftPreset(
                                action = MbStore.ACTION_ISSUE,
                                mbNumber = st.book.mbNumber,
                                workName = st.book.workName,
                            )
                        }
                    },
                )
            }
        } else {
            if (filteredHistory.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F7FA)),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    ) {
                        Text(
                            t("अभी कोई लेन-देन दर्ज नहीं है।", "No handover entries yet."),
                            color = Color.Gray,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
            items(filteredHistory, key = { it.id }) { rec ->
                MbRecordCard(
                    record = rec,
                    timeText = timeFmt.format(Date(rec.timestamp)),
                    en = en,
                    hidePersonName = personHeaderActive,
                    onClick = { viewingRecord = rec },
                    onOpenMbHistory = { viewingBookHistory = rec.mbNumber },
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    // Dialog: Add / Edit / Delete Office MBs (Phone PIN protected)
    if (showManageBooks) {
        ManageOfficeMbsDialog(
            ctx = activity,
            bookStates = bookStates,
            workSuggestions = remember(masterBooks, allRecords) { MbStore.workSuggestions(masterBooks, allRecords) },
            en = en,
            requirePhonePin = requirePhonePin,
            onDismiss = { showManageBooks = false },
            onOpenHistory = { mbNum ->
                showManageBooks = false
                viewingBookHistory = mbNum
            },
        )
    }

    // Dialog: Add / Edit / Reset PIN / Delete Persons (Phone PIN protected)
    if (showManagePersons) {
        ManagePersonsDialog(
            ctx = activity,
            personList = allPersons,
            allRecords = allRecords,
            en = en,
            requirePhonePin = requirePhonePin,
            onDismiss = { showManagePersons = false },
        )
    }

    // Dialog: Full Per-MB Timeline (कब-कब लिया-दिया गया)
    viewingBookHistory?.let { mbNum ->
        val state = bookStates.find { it.book.mbNumber.equals(mbNum, ignoreCase = true) }
        val timeline = MbStore.historyForMb(mbNum, allRecords)
        MbBookHistoryDialog(
            mbNumber = state?.book?.mbNumber ?: mbNum,
            book = state?.book,
            timeline = timeline,
            timeFmt = timeFmt,
            en = en,
            onDismiss = { viewingBookHistory = null },
            onSelectRecord = { rec -> viewingRecord = rec },
            onGivenByMe = {
                viewingBookHistory = null
                entryPreset = MbDraftPreset(
                    action = MbStore.ACTION_ISSUE,
                    mbNumber = state?.book?.mbNumber ?: mbNum,
                    workName = state?.book?.workName ?: timeline.firstOrNull()?.workName ?: "",
                )
            },
            onReturnedToMe = {
                val latest = timeline.firstOrNull()
                viewingBookHistory = null
                entryPreset = MbDraftPreset(
                    action = MbStore.ACTION_RETURN,
                    mbNumber = state?.book?.mbNumber ?: mbNum,
                    workName = state?.book?.workName ?: latest?.workName ?: "",
                    personName = latest?.personName ?: "",
                    designation = latest?.designation ?: "",
                    phone = latest?.phone ?: "",
                )
            },
        )
    }

    // Dialog: New Entry (Given by Me / Returned to Me) with Recipient PIN + Signature + Optional Photo
    entryPreset?.let { preset ->
        MbEntryDialog(
            activity = activity,
            preset = preset,
            bookStates = bookStates,
            personList = allPersons,
            allRecords = allRecords,
            en = en,
            requirePhonePin = requirePhonePin,
            onDismiss = { entryPreset = null },
            onSaved = { saved ->
                entryPreset = null
                savedReceiptRecord = saved
            },
        )
    }

    // Quick Receipt Popup right after saving so the recipient can immediately receive WhatsApp/SMS proof
    savedReceiptRecord?.let { rec ->
        AlertDialog(
            onDismissRequest = { savedReceiptRecord = null },
            title = {
                Text(
                    if (rec.isGivenOut) t("✓ MB देना दर्ज हो गया", "✓ Given by Me Saved")
                    else t("✓ MB वापसी दर्ज हो गई", "✓ Returned to Me Saved"),
                    color = Color(0xFF2E7D32),
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(MbStore.buildReceiptText(rec, en), fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        t(
                            "आप नीचे बटन से यह रसीद ${rec.personName} को WhatsApp/SMS पर भेज सकते हैं ताकि उनके पास भी प्रूफ रहे।",
                            "You can share this receipt with ${rec.personName} on WhatsApp/SMS so they also have proof.",
                        ),
                        fontSize = 12.sp,
                        color = Color.Gray,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        shareReceipt(activity, rec, en)
                        savedReceiptRecord = null
                    },
                ) { Text(t("📤 रसीद भेजें", "📤 Share Receipt")) }
            },
            dismissButton = {
                TextButton(onClick = { savedReceiptRecord = null }) { Text(t("ठीक है", "Done")) }
            },
        )
    }

    // Dialog: Single Record Detail (with Signature, Photo, Share Receipt, Edit & Delete via Phone PIN)
    viewingRecord?.let { rec ->
        MbDetailDialog(
            ctx = activity,
            record = rec,
            timeText = timeFmt.format(Date(rec.timestamp)),
            en = en,
            requirePhonePin = requirePhonePin,
            onDismiss = { viewingRecord = null },
            onOpenMbHistory = {
                viewingRecord = null
                viewingBookHistory = rec.mbNumber
            },
            onReturnClick = {
                viewingRecord = null
                entryPreset = MbDraftPreset(
                    action = MbStore.ACTION_RETURN,
                    mbNumber = rec.mbNumber,
                    workName = rec.workName,
                    personName = rec.personName,
                    designation = rec.designation,
                    phone = rec.phone,
                )
            },
            onEditClick = {
                viewingRecord = null
                editingRecord = rec
            },
            onDeleted = {
                viewingRecord = null
                Toast.makeText(activity, t("रिकॉर्ड हटाया गया", "Record deleted"), Toast.LENGTH_SHORT).show()
            },
        )
    }

    // Dialog: Edit existing handover record (Phone PIN protected)
    editingRecord?.let { rec ->
        EditMbRecordDialog(
            ctx = activity,
            record = rec,
            en = en,
            requirePhonePin = requirePhonePin,
            onDismiss = { editingRecord = null },
            onUpdated = {
                editingRecord = null
                Toast.makeText(activity, t("एंट्री अपडेट हो गई ✓", "Entry updated ✓"), Toast.LENGTH_SHORT).show()
            },
        )
    }
}

@Composable
private fun StatCard(
    label: String,
    count: Int,
    bg: Color,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = bg),
        border = if (selected) BorderStroke(2.dp, accent) else null,
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(
            Modifier.padding(vertical = 10.dp, horizontal = 6.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(count.toString(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = accent)
            Text(label, fontSize = 11.5.sp, color = Color(0xFF333333), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MbBookCard(
    state: MbBookState,
    timeText: String,
    en: Boolean,
    hidePersonName: Boolean = false,
    onOpenHistory: () -> Unit,
    onGiveOrReturn: () -> Unit,
) {
    fun t(hi: String, enText: String) = if (en) enText else hi
    val out = state.isGivenOut
    val badgeBg = if (out) Color(0xFFFFF3E0) else Color(0xFFE8F5E9)
    val badgeFg = if (out) Color(0xFFE65100) else Color(0xFF2E7D32)
    val latest = state.latest

    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, if (out) Color(0xFFFFCC80) else Color(0xFFE0E5EE)),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenHistory),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "MB: ${state.book.mbNumber}",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1565C0),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (out) t("बाहर (मैंने दी)", "GIVEN OUT") else t("मेरे पास", "WITH ME"),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeFg,
                    modifier = Modifier
                        .background(badgeBg, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            if (state.book.workName.isNotBlank()) {
                Text(state.book.workName, fontSize = 13.sp, color = Color(0xFF374151), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (latest != null) {
                if (!hidePersonName) {
                    val personTitle = latest.personName + if (latest.designation.isNotBlank()) " (${latest.designation})" else ""
                    if (out) {
                        Text(
                            t("किसके पास: ", "With: ") + personTitle,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFBF360C),
                        )
                    } else {
                        Text(
                            t("आख़िरी वापसी: ", "Last returned by: ") + personTitle,
                            fontSize = 12.5.sp,
                            color = Color(0xFF455A64),
                        )
                    }
                }
                Text(
                    "$timeText · ✓ ${latest.verificationSummary(en)}",
                    fontSize = 11.5.sp,
                    color = Color(0xFF5F6B7A),
                )
            } else {
                Text(
                    listOf(
                        if (state.book.officeIssueDate.isNotBlank()) t("ऑफ़िस से मिली: ", "Office issue: ") + state.book.officeIssueDate else "",
                        t("अभी तक किसी को नहीं दी गई", "Not handed over yet"),
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    fontSize = 12.sp,
                    color = Color.Gray,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpenHistory) {
                    Text(
                        t("📜 विवरण / इतिहास (${state.historyCount})", "📜 Details / History (${state.historyCount})"),
                        fontSize = 12.5.sp,
                    )
                }
                OutlinedButton(onClick = onGiveOrReturn) {
                    Text(
                        if (out) t("↩ वापस मिली", "↩ Returned to Me") else t("+ मैंने दी", "+ Given by Me"),
                        fontSize = 12.5.sp,
                        color = if (out) Color(0xFF2E7D32) else Color(0xFFE65100),
                    )
                }
            }
        }
    }
}

@Composable
private fun MbRecordCard(
    record: MbRecord,
    timeText: String,
    en: Boolean,
    hidePersonName: Boolean = false,
    onClick: () -> Unit,
    onOpenMbHistory: () -> Unit,
) {
    val badgeBg = if (record.isGivenOut) Color(0xFFFFF3E0) else Color(0xFFE8F5E9)
    val badgeFg = if (record.isGivenOut) Color(0xFFE65100) else Color(0xFF2E7D32)
    val personLine = record.personName + if (record.designation.isNotBlank()) " (${record.designation})" else ""

    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE0E5EE)),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "MB: ${record.mbNumber}",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1565C0),
                    modifier = Modifier.weight(1f).clickable(onClick = onOpenMbHistory),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    record.shortBadge(en),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeFg,
                    modifier = Modifier
                        .background(badgeBg, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            if (record.workName.isNotBlank()) {
                Text(record.workName, fontSize = 13.sp, color = Color(0xFF374151), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!hidePersonName) {
                Text(
                    personLine,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Text(
                "$timeText · ✓ ${record.verificationSummary(en)}",
                fontSize = 11.5.sp,
                color = Color(0xFF5F6B7A),
            )
            if (record.remarks.isNotBlank()) {
                Text(record.remarks, fontSize = 12.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Dialog to register, edit or delete office-issued MBs (Phone PIN protected). */
@Composable
private fun ManageOfficeMbsDialog(
    ctx: Context,
    bookStates: List<MbBookState>,
    workSuggestions: List<String>,
    en: Boolean,
    requirePhonePin: (String, String, () -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onOpenHistory: (String) -> Unit,
) {
    fun t(hi: String, enText: String) = if (en) enText else hi

    var bulkMode by remember { mutableStateOf(true) }
    var bulkText by remember { mutableStateOf("") }
    var officeDate by remember { mutableStateOf(SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date())) }
    var editingOldMb by remember { mutableStateOf<String?>(null) }
    var singleMb by remember { mutableStateOf("") }
    var singleWork by remember { mutableStateOf("") }
    var singlePages by remember { mutableStateOf("") }
    var deleteConfirmMb by remember { mutableStateOf<String?>(null) }
    var alsoDeleteHistory by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF1565C0)).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        t("📚 कार्यालय से प्राप्त MBs (Add/Edit/Delete)", "📚 Manage Office MBs"),
                        color = Color.White,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) { Text("✕", color = Color.White, fontSize = 18.sp) }
                }

                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = bulkMode,
                            onClick = {
                                bulkMode = true
                                editingOldMb = null
                            },
                            label = { Text(t("एक साथ कई MBs जोड़ें", "Bulk Add Multiple")) },
                        )
                        FilterChip(
                            selected = !bulkMode,
                            onClick = { bulkMode = false },
                            label = { Text(if (editingOldMb != null) t("MB एडिट करें", "Edit MB") else t("एक MB जोड़ें", "Single MB")) },
                        )
                    }

                    if (bulkMode) {
                        Text(
                            t(
                                "कार्यालय से आपको मिली सभी MB नंबर एक बार में लिखें (कॉमा से या हर लाइन में एक)। चाहें तो कार्य का नाम भी ' - ' के बाद लिख सकते हैं:",
                                "Enter all MB numbers issued to you from office at once (comma-separated or one per line; optional work name after ' - '):",
                            ),
                            fontSize = 12.5.sp,
                            color = Color(0xFF455A64),
                        )
                        OutlinedTextField(
                            value = bulkText,
                            onValueChange = { bulkText = it },
                            placeholder = {
                                Text(
                                    "26L - Road Repair\n27L - Drain Work\n28L, 29L, 30L",
                                    fontSize = 13.sp,
                                )
                            },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = officeDate,
                            onValueChange = { officeDate = it },
                            label = { Text(t("कार्यालय से प्राप्ति तिथि (वैकल्पिक)", "Office Issue Date (optional)")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                if (bulkText.isBlank()) {
                                    Toast.makeText(ctx, t("कृपया कम से कम एक MB नंबर लिखें", "Enter at least one MB number"), Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                val raw = bulkText
                                val dt = officeDate
                                requirePhonePin(
                                    t("फ़ोन PIN सत्यापन", "Phone PIN Required"),
                                    t("नई MBs जोड़ने के लिए फ़ोन PIN डालें", "Enter Phone PIN to add office MBs"),
                                ) {
                                    val added = MbStore.addBooksBulk(ctx, raw, dt)
                                    if (added > 0) {
                                        bulkText = ""
                                        Toast.makeText(
                                            ctx,
                                            t("$added MBs सफलतापूर्वक जुड़ गईं ✓", "Added/updated $added MB(s) ✓"),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                        ) { Text(t("🔒 फ़ोन PIN से सभी MBs जोड़ें", "🔒 Add All MBs (Phone PIN)")) }
                    } else {
                        if (editingOldMb != null) {
                            Text(
                                t("MB एडिट करें: $editingOldMb", "Editing MB: $editingOldMb"),
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF1565C0),
                            )
                        }
                        OutlinedTextField(
                            value = singleMb,
                            onValueChange = { singleMb = it },
                            label = { Text(t("MB नंबर *", "MB Number *")) },
                            placeholder = { Text("26L / MB-104/2026") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AutocompleteField(
                            value = singleWork,
                            onValueChange = { singleWork = it },
                            label = t("कार्य का नाम (वैकल्पिक)", "Work Name (optional)"),
                            suggestions = workSuggestions.map { SuggestionItem(it) },
                            onSelect = { singleWork = it.title },
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = officeDate,
                                onValueChange = { officeDate = it },
                                label = { Text(t("ऑफ़िस प्राप्ति तिथि", "Office Date")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = singlePages,
                                onValueChange = { singlePages = it },
                                label = { Text(t("कुल पृष्ठ", "Pages")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (editingOldMb != null) {
                                TextButton(
                                    onClick = {
                                        editingOldMb = null
                                        singleMb = ""
                                        singleWork = ""
                                        singlePages = ""
                                    },
                                ) { Text(t("रद्द करें", "Cancel")) }
                            }
                            Button(
                                onClick = {
                                    if (singleMb.isBlank()) {
                                        Toast.makeText(ctx, t("कृपया MB नंबर भरें", "Enter MB number"), Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }
                                    val old = editingOldMb
                                    val num = singleMb.trim()
                                    val wk = singleWork.trim()
                                    val dt = officeDate.trim()
                                    val pg = singlePages.trim()
                                    requirePhonePin(
                                        t("फ़ोन PIN सत्यापन", "Phone PIN Required"),
                                        if (old != null) t("MB एडिट: $num", "Edit MB: $num") else t("नई MB जोड़ें: $num", "Add MB: $num"),
                                    ) {
                                        if (old != null) {
                                            MbStore.updateBook(ctx, old, num, wk, dt, pg)
                                            Toast.makeText(ctx, t("MB $num अपडेट हो गई ✓", "Updated MB $num ✓"), Toast.LENGTH_SHORT).show()
                                        } else {
                                            MbStore.addOrUpdateBook(ctx, num, wk, dt, pg)
                                            Toast.makeText(ctx, t("MB $num सेव हो गई ✓", "Saved MB $num ✓"), Toast.LENGTH_SHORT).show()
                                        }
                                        editingOldMb = null
                                        singleMb = ""
                                        singleWork = ""
                                        singlePages = ""
                                    }
                                },
                                modifier = Modifier.weight(1f).height(46.dp),
                            ) {
                                Text(
                                    if (editingOldMb != null) t("🔒 फ़ोन PIN से अपडेट करें", "🔒 Update MB (Phone PIN)")
                                    else t("🔒 फ़ोन PIN से MB जोड़ें", "🔒 Add MB (Phone PIN)"),
                                )
                            }
                        }
                    }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text(
                        t("दर्ज MB सूची (${bookStates.size})", "Registered MBs (${bookStates.size})"),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                    if (bookStates.isEmpty()) {
                        Text(t("अभी कोई MB नहीं जुड़ी है।", "No MBs added yet."), fontSize = 13.sp, color = Color.Gray)
                    } else {
                        bookStates.forEach { st ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenHistory(st.book.mbNumber) }
                                    .padding(vertical = 6.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "MB: ${st.book.mbNumber}" + if (st.isGivenOut) " · ${t("बाहर", "Out")}" else " · ${t("मेरे पास", "With Me")}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = if (st.isGivenOut) Color(0xFFE65100) else Color(0xFF1565C0),
                                    )
                                    val meta = listOf(
                                        st.book.workName,
                                        if (st.book.officeIssueDate.isNotBlank()) st.book.officeIssueDate else "",
                                        t("${st.historyCount} रिकॉर्ड", "${st.historyCount} entries"),
                                    ).filter { it.isNotBlank() }.joinToString(" · ")
                                    Text(meta, fontSize = 12.sp, color = Color.Gray)
                                }
                                TextButton(
                                    onClick = {
                                        bulkMode = false
                                        editingOldMb = st.book.mbNumber
                                        singleMb = st.book.mbNumber
                                        singleWork = st.book.workName
                                        officeDate = st.book.officeIssueDate
                                        singlePages = st.book.totalPages
                                    },
                                ) { Text(t("एडिट", "Edit"), fontSize = 12.5.sp) }
                                TextButton(
                                    onClick = {
                                        alsoDeleteHistory = false
                                        deleteConfirmMb = st.book.mbNumber
                                    },
                                ) {
                                    Text("✕", color = Color(0xFFC62828))
                                }
                            }
                            HorizontalDivider(color = Color(0xFFEDF1F5))
                        }
                    }
                }
            }
        }
    }

    deleteConfirmMb?.let { num ->
        AlertDialog(
            onDismissRequest = { deleteConfirmMb = null },
            title = { Text(t("MB हटाएँ?", "Delete MB $num?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        t(
                            "MB $num को हटाने के लिए आपका फ़ोन PIN सत्यापन आवश्यक है।",
                            "Your Phone PIN is required to remove MB $num.",
                        ),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = alsoDeleteHistory, onCheckedChange = { alsoDeleteHistory = it })
                        Text(
                            t("इस MB का पिछला सारा लेन-देन इतिहास भी हटाएँ", "Also delete all past handover history of this MB"),
                            fontSize = 12.5.sp,
                            modifier = Modifier.clickable { alsoDeleteHistory = !alsoDeleteHistory },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = num
                        val wipeHist = alsoDeleteHistory
                        deleteConfirmMb = null
                        requirePhonePin(
                            t("फ़ोन PIN सत्यापन", "Phone PIN Required"),
                            t("MB हटाएँ: $target", "Delete MB: $target"),
                        ) {
                            MbStore.deleteBook(ctx, target, deleteHistory = wipeHist)
                            if (editingOldMb.equals(target, ignoreCase = true)) {
                                editingOldMb = null
                                singleMb = ""
                                singleWork = ""
                                singlePages = ""
                            }
                            Toast.makeText(ctx, t("MB $target हटाई गई", "Removed MB $target"), Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text(t("🔒 हटाएँ", "🔒 Delete"), color = Color(0xFFC62828)) }
            },
            dismissButton = { TextButton(onClick = { deleteConfirmMb = null }) { Text(t("रद्द करें", "Cancel")) } },
        )
    }
}

/** Shows the complete issue/return history timeline of one selected MB. */
@Composable
private fun MbBookHistoryDialog(
    mbNumber: String,
    book: MbBook?,
    timeline: List<MbRecord>,
    timeFmt: SimpleDateFormat,
    en: Boolean,
    onDismiss: () -> Unit,
    onSelectRecord: (MbRecord) -> Unit,
    onGivenByMe: () -> Unit,
    onReturnedToMe: () -> Unit,
) {
    fun t(hi: String, enText: String) = if (en) enText else hi
    val latest = timeline.firstOrNull()
    val currentlyOut = latest?.isGivenOut == true

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF1565C0)).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("MB: $mbNumber", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        if (!book?.workName.isNullOrBlank()) {
                            Text(book!!.workName, color = Color(0xFFDCEBFF), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("✕", color = Color.White, fontSize = 18.sp) }
                }

                // Status & Quick Action Bar
                Card(
                    colors = CardDefaults.cardColors(containerColor = if (currentlyOut) Color(0xFFFFF3E0) else Color(0xFFE8F5E9)),
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (latest != null && latest.isGivenOut) {
                                t("वर्तमान स्थिति: बाहर (${latest.personName} के पास)", "Current Status: Given Out (with ${latest.personName})")
                            } else {
                                t("वर्तमान स्थिति: मेरे पास उपलब्ध", "Current Status: Available with Me")
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = if (currentlyOut) Color(0xFFE65100) else Color(0xFF2E7D32),
                        )
                        if (!book?.officeIssueDate.isNullOrBlank()) {
                            Text(t("कार्यालय से प्राप्ति तिथि: ", "Office Issue Date: ") + book!!.officeIssueDate, fontSize = 12.sp, color = Color(0xFF455A64))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onGivenByMe,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE65100)),
                                modifier = Modifier.weight(1f),
                            ) { Text(t("+ मैंने दी", "+ Given by Me"), fontSize = 13.sp) }
                            Button(
                                onClick = onReturnedToMe,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                                modifier = Modifier.weight(1f),
                            ) { Text(t("↩ वापस मिली", "↩ Returned to Me"), fontSize = 13.sp) }
                        }
                    }
                }

                Text(
                    t("लेन-देन का पूरा इतिहास (${timeline.size})", "Complete Handover Timeline (${timeline.size})"),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )

                if (timeline.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                        Text(
                            t("इस MB का अभी तक कोई लेन-देन दर्ज नहीं हुआ है।", "No handovers recorded for this MB yet."),
                            color = Color.Gray,
                            fontSize = 14.sp,
                        )
                    }
                } else {
                    LazyColumn(
                        Modifier.weight(1f).padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(timeline, key = { it.id }) { rec ->
                            val isOut = rec.isGivenOut
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFFAFCFF)),
                                border = BorderStroke(1.dp, Color(0xFFE0E6EE)),
                                modifier = Modifier.fillMaxWidth().clickable { onSelectRecord(rec) },
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            rec.actionLabel(en),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            color = if (isOut) Color(0xFFE65100) else Color(0xFF2E7D32),
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(timeFmt.format(Date(rec.timestamp)), fontSize = 11.5.sp, color = Color(0xFF5F6B7A))
                                    }
                                    Text(
                                        rec.personName + if (rec.designation.isNotBlank()) " (${rec.designation})" else "",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        "✓ ${rec.verificationSummary(en)}" + if (rec.receiptCode.isNotBlank()) " · ${rec.receiptCode}" else "",
                                        fontSize = 11.5.sp,
                                        color = if (rec.pinVerified) Color(0xFF2E7D32) else Color.Gray,
                                    )
                                    if (rec.remarks.isNotBlank()) {
                                        Text(rec.remarks, fontSize = 12.sp, color = Color.Gray)
                                    }
                                }
                            }
                        }
                        item { Spacer(Modifier.height(12.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MbEntryDialog(
    activity: ComponentActivity,
    preset: MbDraftPreset,
    bookStates: List<MbBookState>,
    personList: List<PersonProfile>,
    allRecords: List<MbRecord>,
    en: Boolean,
    requirePhonePin: (String, String, () -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSaved: (MbRecord) -> Unit,
) {
    fun t(hi: String, enText: String) = if (en) enText else hi

    var action by remember { mutableStateOf(preset.action) }
    var mbNumber by remember { mutableStateOf(preset.mbNumber) }
    var workName by remember { mutableStateOf(preset.workName) }
    var personName by remember { mutableStateOf(preset.personName) }
    var designation by remember { mutableStateOf(preset.designation) }
    var phone by remember { mutableStateOf(preset.phone) }
    var remarks by remember { mutableStateOf("") }

    // Recipient PIN states
    var pinInput by remember { mutableStateOf("") }
    var pinConfirm by remember { mutableStateOf("") }
    var allowNoPin by remember { mutableStateOf(false) }
    var showResetPinDialog by remember { mutableStateOf(false) }

    // Signature & optional photo states
    var hasSignature by remember { mutableStateOf(false) }
    var allowNoSignature by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    var sigViewRef by remember { mutableStateOf<SignaturePadView?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var capturedPhotoFile by remember { mutableStateOf<File?>(null) }
    var photoPreview by remember { mutableStateOf<Bitmap?>(null) }

    // Live person PIN lookup
    val existingPerson = remember(personName, personList) {
        val key = personName.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) null else personList.find { it.name.trim().lowercase(Locale.ROOT) == key }
    }
    val personHasPin = existingPerson?.hasPin == true

    // Autocomplete suggestion lists
    val mbSuggestions = remember(bookStates, en) {
        bookStates.map { st ->
            val tag = if (st.isGivenOut) t("बाहर: ${st.latest?.personName ?: ""}", "With ${st.latest?.personName ?: ""}")
            else t("मेरे पास", "With Me")
            SuggestionItem(title = st.book.mbNumber, subtitle = st.book.workName, tag = tag)
        }
    }
    val personSuggestions = remember(personList, allRecords, en) {
        MbStore.personSuggestions(personList, allRecords).map { p ->
            SuggestionItem(
                title = p.name,
                subtitle = listOf(p.designation, p.phone).filter { it.isNotBlank() }.joinToString(" · "),
                tag = if (p.hasPin) t("🔒 PIN सेट", "🔒 PIN Set") else t("नया PIN", "New PIN"),
            )
        }
    }
    val workSuggestions = remember(bookStates, allRecords) {
        MbStore.workSuggestions(bookStates.map { it.book }, allRecords).map { SuggestionItem(it) }
    }
    val desigSuggestions = remember(personList, allRecords) {
        MbStore.designationSuggestions(personList, allRecords).map { SuggestionItem(it) }
    }
    val phoneSuggestions = remember(personList, allRecords) {
        MbStore.phoneSuggestions(personList, allRecords).map { SuggestionItem(it) }
    }
    val remarkSuggestions = remember(allRecords) {
        MbStore.remarkSuggestions(allRecords).map { SuggestionItem(it) }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists() && file.length() > 0L) {
            capturedPhotoFile?.takeIf { it != file }?.delete()
            capturedPhotoFile = file
            photoPreview = decodeThumbnail(file)
        } else {
            file?.delete()
        }
        pendingCameraFile = null
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingCameraFile?.delete()
            capturedPhotoFile?.delete()
        }
    }

    fun onSaveClick() {
        formError = null
        if (mbNumber.isBlank()) {
            formError = t("कृपया माप-पुस्तिका क्रमांक (MB No.) चुनें या भरें।", "Please select or enter the MB Number.")
            return
        }
        if (personName.isBlank()) {
            formError = t("कृपया लेने/देने वाले व्यक्ति का नाम चुनें या भरें।", "Please select or enter the person's name.")
            return
        }

        // Verify or set recipient's 4-digit PIN
        var pinVerified = false
        var newPinToSave: String? = null
        if (!allowNoPin) {
            if (personHasPin) {
                if (pinInput.length != 4) {
                    formError = t(
                        "कृपया ${personName.trim()} से उनका 4-अंकों का PIN डलवाएँ।",
                        "Please ask ${personName.trim()} to enter their 4-digit PIN.",
                    )
                    return
                }
                if (!MbStore.verifyPersonPin(personName.trim(), pinInput)) {
                    formError = t(
                        "✗ गलत PIN! कृपया ${personName.trim()} का सही 4-अंकों का PIN डालें।",
                        "✗ Wrong PIN! Please enter ${personName.trim()}'s correct 4-digit PIN.",
                    )
                    return
                }
                pinVerified = true
            } else {
                if (pinInput.length != 4) {
                    formError = t(
                        "कृपया ${personName.trim()} से उनका नया 4-अंकों का गुप्त PIN सेट कराएँ (या 'बिना PIN' विकल्प चुनें)।",
                        "Please ask ${personName.trim()} to set their 4-digit PIN (or check 'Save without PIN').",
                    )
                    return
                }
                if (pinInput != pinConfirm) {
                    formError = t("दोनों PIN आपस में मेल नहीं खाते — फिर से डालें।", "Both PIN entries do not match — please re-enter.")
                    return
                }
                pinVerified = true
                newPinToSave = pinInput
            }
        }

        if (!hasSignature && !allowNoSignature) {
            formError = t(
                "कृपया नीचे बॉक्स में हस्ताक्षर कराएँ (या 'बिना हस्ताक्षर' विकल्प चुनें)।",
                "Please get a signature in the box below (or check 'Save without signature').",
            )
            return
        }

        val sigBmp = sigViewRef?.exportBitmap()
        val photo = capturedPhotoFile
        capturedPhotoFile = null
        val saved = MbStore.addRecord(
            ctx = activity,
            mbNumber = mbNumber,
            workName = workName,
            action = action,
            personName = personName,
            designation = designation,
            phone = phone,
            remarks = remarks,
            signatureBitmap = sigBmp,
            tempPhotoFile = photo,
            pinVerified = pinVerified,
            newPersonPin = newPinToSave,
        )
        sigBmp?.recycle()
        onSaved(saved)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
        ) {
            Column(Modifier.fillMaxSize()) {
                // Header
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF1565C0)).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        t("माप-पुस्तिका (MB) लेन-देन एंट्री", "Measurement Book (MB) Entry"),
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) { Text("✕", color = Color.White, fontSize = 18.sp) }
                }

                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Action toggle: Given by Me | Returned to Me
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val isGiven = action == MbStore.ACTION_ISSUE
                        Button(
                            onClick = { action = MbStore.ACTION_ISSUE },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isGiven) Color(0xFFE65100) else Color(0xFFECEFF4),
                                contentColor = if (isGiven) Color.White else Color(0xFF333333),
                            ),
                            modifier = Modifier.weight(1f),
                        ) { Text(t("मैंने दी", "Given by Me")) }
                        Button(
                            onClick = {
                                action = MbStore.ACTION_RETURN
                                val st = bookStates.find { it.book.mbNumber.equals(mbNumber.trim(), ignoreCase = true) }
                                if (st != null && st.isGivenOut && st.latest != null && personName.isBlank()) {
                                    personName = st.latest.personName
                                    if (designation.isBlank()) designation = st.latest.designation
                                    if (phone.isBlank()) phone = st.latest.phone
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (!isGiven) Color(0xFF2E7D32) else Color(0xFFECEFF4),
                                contentColor = if (!isGiven) Color.White else Color(0xFF333333),
                            ),
                            modifier = Modifier.weight(1f),
                        ) { Text(t("वापस मिली", "Returned to Me")) }
                    }

                    // MB Number with dropdown of all past / office MBs
                    AutocompleteField(
                        value = mbNumber,
                        onValueChange = { mbNumber = it },
                        label = t("माप-पुस्तिका क्रमांक (MB No.) *", "MB Number *"),
                        placeholder = "26L / MB-104/2026",
                        suggestions = mbSuggestions,
                        onSelect = { item ->
                            mbNumber = item.title
                            val st = bookStates.find { it.book.mbNumber.equals(item.title, ignoreCase = true) }
                            if (st != null) {
                                if (st.book.workName.isNotBlank()) workName = st.book.workName
                                // If returning an MB that's currently given out, auto-fill the current holder!
                                if (action == MbStore.ACTION_RETURN && st.isGivenOut && st.latest != null) {
                                    personName = st.latest.personName
                                    designation = st.latest.designation
                                    phone = st.latest.phone
                                    pinInput = ""
                                    pinConfirm = ""
                                }
                            }
                        },
                    )

                    AutocompleteField(
                        value = workName,
                        onValueChange = { workName = it },
                        label = t("कार्य का नाम / विवरण (वैकल्पिक)", "Work Name / Description (optional)"),
                        suggestions = workSuggestions,
                        onSelect = { workName = it.title },
                    )

                    // Person Name with dropdown (auto-fills designation + phone!)
                    AutocompleteField(
                        value = personName,
                        onValueChange = {
                            personName = it
                            pinInput = ""
                            pinConfirm = ""
                        },
                        label = if (action == MbStore.ACTION_ISSUE) t("किसे दी (व्यक्ति का नाम) *", "Given To (Person Name) *")
                        else t("किसने वापस की (व्यक्ति का नाम) *", "Returned By (Person Name) *"),
                        suggestions = personSuggestions,
                        onSelect = { item ->
                            personName = item.title
                            pinInput = ""
                            pinConfirm = ""
                            val found = MbStore.personSuggestions(personList, allRecords)
                                .find { it.name.equals(item.title, ignoreCase = true) }
                            if (found != null) {
                                if (found.designation.isNotBlank()) designation = found.designation
                                if (found.phone.isNotBlank()) phone = found.phone
                            }
                        },
                    )

                    AutocompleteField(
                        value = designation,
                        onValueChange = { designation = it },
                        label = t("पदनाम (वैकल्पिक)", "Designation (optional)"),
                        suggestions = desigSuggestions,
                        onSelect = { designation = it.title },
                    )

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AutocompleteField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = t("मोबाइल", "Phone"),
                            suggestions = phoneSuggestions,
                            onSelect = { phone = it.title },
                            keyboardType = KeyboardType.Phone,
                            modifier = Modifier.weight(1f),
                        )
                        AutocompleteField(
                            value = remarks,
                            onValueChange = { remarks = it },
                            label = t("टिप्पणी / पृष्ठ", "Remarks"),
                            suggestions = remarkSuggestions,
                            onSelect = { remarks = it.title },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    HorizontalDivider(Modifier.padding(vertical = 2.dp))

                    // Recipient's Secret PIN Verification Box
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF3F7FD)),
                        border = BorderStroke(1.dp, Color(0xFFBBDEFB)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (personHasPin) {
                                        t("🔒 ${personName.trim()} का 4-अंकों का PIN सत्यापन", "🔒 ${personName.trim()}'s 4-Digit PIN Verification")
                                    } else {
                                        t("🔑 व्यक्ति का 4-अंकों का गुप्त PIN सेट करें", "🔑 Set Person's Private 4-Digit PIN")
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = Color(0xFF0D47A1),
                                    modifier = Modifier.weight(1f),
                                )
                                if (personHasPin) {
                                    TextButton(onClick = { showResetPinDialog = true }) {
                                        Text(t("रीसेट", "Reset"), fontSize = 12.sp)
                                    }
                                }
                            }
                            Text(
                                if (personHasPin) {
                                    t(
                                        "कृपया ${personName.trim()} से स्वयं अपना 4-अंकों का PIN डलवाएँ ताकि लेन-देन का पक्का प्रूफ रहे।",
                                        "Ask ${personName.trim()} to enter their own 4-digit PIN as proof of handover.",
                                    )
                                } else {
                                    t(
                                        "पहली बार: MB लेने/देने वाले व्यक्ति से उनका निजी 4-अंकों का PIN सेट कराएँ। अगली बार वही PIN डालने पर ही लेन-देन दर्ज होगा।",
                                        "First time: ask the person to choose their secret 4-digit PIN. Future handovers will verify against this PIN.",
                                    )
                                },
                                fontSize = 12.sp,
                                color = Color(0xFF455A64),
                            )

                            if (!allowNoPin) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = pinInput,
                                        onValueChange = { v -> pinInput = v.filter { it.isDigit() }.take(4) },
                                        label = { Text(if (personHasPin) t("4-अंकों का PIN *", "Enter 4-Digit PIN *") else t("नया 4-अंकों का PIN *", "New 4-Digit PIN *")) },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (!personHasPin) {
                                        OutlinedTextField(
                                            value = pinConfirm,
                                            onValueChange = { v -> pinConfirm = v.filter { it.isDigit() }.take(4) },
                                            label = { Text(t("PIN दोहराएँ *", "Confirm PIN *")) },
                                            singleLine = true,
                                            visualTransformation = PasswordVisualTransformation(),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = allowNoPin, onCheckedChange = { allowNoPin = it })
                                Text(
                                    t("बिना PIN के सेव करें (केवल आपात स्थिति में)", "Save without PIN (emergency only)"),
                                    fontSize = 12.sp,
                                    color = Color.Gray,
                                    modifier = Modifier.clickable { allowNoPin = !allowNoPin },
                                )
                            }
                        }
                    }

                    // Digital Signature Pad
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                t("डिजिटल हस्ताक्षर (स्क्रीन पर उंगली से)", "Digital Signature (draw below)"),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                if (hasSignature) t("✓ हस्ताक्षर दर्ज हो गया", "✓ Signature captured")
                                else t("लेने/देने वाले व्यक्ति से यहाँ साइन कराएँ", "Ask the person to sign in the box"),
                                fontSize = 12.sp,
                                color = if (hasSignature) Color(0xFF2E7D32) else Color.Gray,
                            )
                        }
                        TextButton(onClick = { sigViewRef?.clear() }) { Text(t("साफ़ करें", "Clear")) }
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(145.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(
                                width = 1.5.dp,
                                color = if (hasSignature) Color(0xFF2E7D32) else Color(0xFF90A4AE),
                                shape = RoundedCornerShape(8.dp),
                            ),
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                SignaturePadView(ctx).also { v ->
                                    v.onInkChanged = { inked -> hasSignature = inked }
                                    sigViewRef = v
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowNoSignature, onCheckedChange = { allowNoSignature = it })
                        Text(
                            t("बिना हस्ताक्षर सेव करने की अनुमति दें", "Allow saving without signature"),
                            fontSize = 12.5.sp,
                            color = Color.Gray,
                            modifier = Modifier.clickable { allowNoSignature = !allowNoSignature },
                        )
                    }

                    // Optional Photo Proof
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    val tmp = MbStore.createTempPhotoFile(activity)
                                    pendingCameraFile = tmp
                                    val uri = FileProvider.getUriForFile(activity, "app.filesetu.files", tmp)
                                    cameraLauncher.launch(uri)
                                }.onFailure {
                                    Toast.makeText(activity, t("कैमरा नहीं खुल सका", "Could not open camera"), Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                if (photoPreview == null) t("📷 वैकल्पिक फ़ोटो लें (प्रमाण)", "📷 Take Optional Photo Proof")
                                else t("📷 नई फ़ोटो लें", "📷 Retake Photo"),
                            )
                        }
                        if (photoPreview != null) {
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = {
                                    capturedPhotoFile?.delete()
                                    capturedPhotoFile = null
                                    photoPreview = null
                                },
                            ) { Text(t("हटाएँ", "Remove"), color = Color(0xFFC62828)) }
                        }
                    }

                    photoPreview?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Photo proof",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(110.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, Color(0xFFCFD8DC), RoundedCornerShape(8.dp)),
                        )
                    }

                    formError?.let {
                        Text(it, color = Color(0xFFC62828), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }

                // Footer save button (NO fingerprint — uses Person PIN!)
                Surface(shadowElevation = 4.dp, color = Color(0xFFF8FAFC)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Button(
                            onClick = { onSaveClick() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (action == MbStore.ACTION_ISSUE) Color(0xFFE65100) else Color(0xFF2E7D32),
                            ),
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                        ) {
                            Text(
                                if (action == MbStore.ACTION_ISSUE) {
                                    t("✓ सत्यापित कर सेव करें (मैंने दी)", "✓ Verify PIN & Save (Given by Me)")
                                } else {
                                    t("✓ सत्यापित कर सेव करें (वापस मिली)", "✓ Verify PIN & Save (Returned to Me)")
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showResetPinDialog && personName.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { showResetPinDialog = false },
            title = { Text(t("PIN रीसेट करें?", "Reset Person's PIN?")) },
            text = {
                Text(
                    t(
                        "${personName.trim()} का पुराना PIN हटा दिया जाएगा ताकि वे नया 4-अंकों का PIN सेट कर सकें।",
                        "This will clear ${personName.trim()}'s existing PIN so they can set a new 4-digit PIN.",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = personName.trim()
                        showResetPinDialog = false
                        requirePhonePin(
                            t("फ़ोन PIN सत्यापन", "Phone PIN Required"),
                            t("$target का PIN रीसेट करें", "Reset PIN for $target"),
                        ) {
                            MbStore.resetPersonPin(activity, target)
                            pinInput = ""
                            pinConfirm = ""
                            Toast.makeText(activity, t("$target का PIN रीसेट हो गया", "PIN reset for $target"), Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text(t("🔒 रीसेट करें", "🔒 Reset"), color = Color(0xFFC62828)) }
            },
            dismissButton = { TextButton(onClick = { showResetPinDialog = false }) { Text(t("रद्द करें", "Cancel")) } },
        )
    }
}

@Composable
private fun MbDetailDialog(
    ctx: Context,
    record: MbRecord,
    timeText: String,
    en: Boolean,
    requirePhonePin: (String, String, () -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onOpenMbHistory: () -> Unit,
    onReturnClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleted: () -> Unit,
) {
    fun t(hi: String, enText: String) = if (en) enText else hi
    var confirmDelete by remember { mutableStateOf(false) }

    val sigBmp = remember(record.signatureFile) {
        record.signatureFile?.let { MbStore.mediaFile(ctx, it) }?.let { decodeThumbnail(it, 900) }
    }
    val photoBmp = remember(record.photoFile) {
        record.photoFile?.let { MbStore.mediaFile(ctx, it) }?.let { decodeThumbnail(it, 900) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MB: ${record.mbNumber}", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text(
                    record.shortBadge(en),
                    fontSize = 11.5.sp,
                    color = if (record.isGivenOut) Color(0xFFE65100) else Color(0xFF2E7D32),
                )
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (record.receiptCode.isNotBlank()) {
                    Text(t("रसीद क्र.: ", "Receipt ID: ") + record.receiptCode, fontSize = 12.sp, color = Color(0xFF1565C0), fontWeight = FontWeight.SemiBold)
                }
                if (record.workName.isNotBlank()) {
                    Text(t("कार्य: ", "Work: ") + record.workName, fontSize = 14.sp)
                }
                Text(
                    t("व्यक्ति: ", "Person: ") + record.personName +
                        if (record.designation.isNotBlank()) " (${record.designation})" else "",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (record.phone.isNotBlank()) Text(t("मोबाइल: ", "Phone: ") + record.phone, fontSize = 13.sp)
                Text(t("तारीख व समय: ", "Date & Time: ") + timeText, fontSize = 13.sp, color = Color(0xFF455A64))
                Text(
                    t("सत्यापन: ", "Verification: ") + "✓ " + record.verificationSummary(en),
                    fontSize = 13.sp,
                    color = if (record.pinVerified) Color(0xFF2E7D32) else Color(0xFF5F6B7A),
                    fontWeight = FontWeight.Medium,
                )
                if (record.remarks.isNotBlank()) Text(t("टिप्पणी: ", "Remarks: ") + record.remarks, fontSize = 13.sp)

                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { shareReceipt(ctx, record, en) }, modifier = Modifier.weight(1f)) {
                        Text(t("📤 रसीद शेयर", "📤 Share Proof"), fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onOpenMbHistory, modifier = Modifier.weight(1f)) {
                        Text(t("📜 MB इतिहास", "📜 MB History"), fontSize = 12.sp)
                    }
                }

                sigBmp?.let { bmp ->
                    Spacer(Modifier.height(4.dp))
                    Text(t("डिजिटल हस्ताक्षर:", "Digital Signature:"), fontSize = 12.sp, color = Color.Gray)
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Signature",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, Color(0xFFCFD8DC), RoundedCornerShape(6.dp))
                            .background(Color.White),
                    )
                }

                photoBmp?.let { bmp ->
                    Spacer(Modifier.height(4.dp))
                    Text(t("फ़ोटो प्रमाण:", "Photo Proof:"), fontSize = 12.sp, color = Color.Gray)
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, Color(0xFFCFD8DC), RoundedCornerShape(6.dp)),
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (record.isGivenOut) {
                    TextButton(onClick = onReturnClick) { Text(t("वापस मिली", "Returned")) }
                }
                TextButton(onClick = onDismiss) { Text(t("बंद करें", "Close")) }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(onClick = onEditClick) {
                    Text(t("✏️ एडिट", "✏️ Edit"))
                }
                TextButton(onClick = { confirmDelete = true }) {
                    Text(t("हटाएँ", "Delete"), color = Color(0xFFC62828))
                }
            }
        },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(t("रिकॉर्ड हटाएँ?", "Delete Record?")) },
            text = {
                Text(
                    "MB ${record.mbNumber} · ${record.personName} · $timeText\n\n" +
                        t("रिकॉर्ड हटाने के लिए आपका फ़ोन PIN आवश्यक है।", "Your Phone PIN is required to delete this record."),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        requirePhonePin(
                            t("फ़ोन PIN सत्यापन", "Phone PIN Required"),
                            t("रिकॉर्ड हटाएँ: MB ${record.mbNumber}", "Delete record: MB ${record.mbNumber}"),
                        ) {
                            MbStore.deleteRecord(ctx, record.id)
                            onDeleted()
                        }
                    },
                ) { Text(t("🔒 हटाएँ", "🔒 Delete"), color = Color(0xFFC62828)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(t("रद्द करें", "Cancel")) } },
        )
    }
}

private fun decodeThumbnail(file: File, maxDim: Int = 512): Bitmap? = runCatching {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, opts)
    var sample = 1
    while (opts.outWidth / sample > maxDim * 2 || opts.outHeight / sample > maxDim * 2) sample *= 2
    BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()
