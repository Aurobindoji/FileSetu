package app.filesetu.ui.mb

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.filesetu.core.AppContainer
import app.filesetu.core.LocalLang
import app.filesetu.core.rememberDeviceAuthGuard
import app.filesetu.core.tr
import app.filesetu.core.trFor
import app.filesetu.mb.MbAction
import app.filesetu.mb.MbCrypto
import app.filesetu.mb.MbRecord
import app.filesetu.mb.MbState
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.MorpheCard
import kotlinx.coroutines.launch

@Composable
fun MbScreen(mbState: MbState) {
    val fs = LocalFsColors.current
    val lang = LocalLang.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val deviceAuth = rememberDeviceAuthGuard()

    // 3 primary buttons: 0 = My MB (all office-issued), 1 = Given Out (currently with others), 2 = With Me (in my custody)
    var activeFilter by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var focusedPerson by rememberSaveable { mutableStateOf("") }

    // Dialog states
    var showEntryDialog by rememberSaveable { mutableStateOf(false) }
    var entryPrefillMb by rememberSaveable { mutableStateOf("") }
    var entryPrefillActionWire by rememberSaveable { mutableStateOf(MbAction.ISSUE.wire) }

    var savedReceipt by remember { mutableStateOf<MbRecord?>(null) }
    var savedReceiptId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailRecord by remember { mutableStateOf<MbRecord?>(null) }
    var timelineMb by rememberSaveable { mutableStateOf<String?>(null) }
    var editingRecord by remember { mutableStateOf<MbRecord?>(null) }

    var showManageBooks by rememberSaveable { mutableStateOf(false) }
    var showManagePersons by rememberSaveable { mutableStateOf(false) }
    var showExportBackup by rememberSaveable { mutableStateOf(false) }

    fun openNewHandover(mb: String = "", action: MbAction = MbAction.ISSUE) {
        entryPrefillMb = mb
        entryPrefillActionWire = action.wire
        showEntryDialog = true
    }

    val allUnifiedBooks = remember(mbState) { mbState.unifiedBooks() }

    // Typed search suggestions combining MBs and Persons cleanly
    val searchSuggestions = remember(mbState, allUnifiedBooks) {
        val list = mutableListOf<SuggestionItem>()
        for (book in allUnifiedBooks) {
            val latest = mbState.latestRecordForMb(book.mbNumber)
            list += SuggestionItem(
                value = book.mbNumber,
                subtitle = book.workName.ifBlank { latest?.workName ?: "" },
                badge = "MB",
                kind = SuggestionKind.BOOK,
            )
        }
        for (name in mbState.allPersonNames()) {
            val p = mbState.findPerson(name)
            list += SuggestionItem(
                value = name,
                subtitle = listOfNotNull(p?.designation?.ifBlank { null }, p?.phone?.ifBlank { null })
                    .joinToString(" · "),
                badge = "👤",
                kind = SuggestionKind.PERSON,
            )
        }
        list
    }

    // Activates Person History view when a person is picked or exact-matched
    val resolvedPersonName = remember(focusedPerson, searchQuery, mbState) {
        if (focusedPerson.isNotBlank()) {
            focusedPerson
        } else {
            val q = MbCrypto.norm(searchQuery)
            if (q.length >= 2) {
                mbState.allPersonNames().firstOrNull { MbCrypto.norm(it) == q } ?: ""
            } else ""
        }
    }

    val personMode = resolvedPersonName.isNotBlank()
    var showPersonHistory by rememberSaveable(resolvedPersonName) { mutableStateOf(false) }
    val qLower = searchQuery.trim().lowercase()

    // Person's full handover history when a person is selected
    val personHistoryRecords = remember(mbState, resolvedPersonName) {
        if (resolvedPersonName.isBlank()) emptyList()
        else {
            val pk = MbCrypto.norm(resolvedPersonName)
            mbState.records.filter { MbCrypto.norm(it.personName) == pk }
        }
    }

    // Filtered MB list for the 3 buttons: My MB / Given Out / With Me
    val visibleBooks = remember(mbState, allUnifiedBooks, activeFilter, qLower) {
        val byTab = when (activeFilter) {
            1 -> allUnifiedBooks.filter { mbState.latestRecordForMb(it.mbNumber)?.action == MbAction.ISSUE }
            2 -> allUnifiedBooks.filter { mbState.latestRecordForMb(it.mbNumber)?.action != MbAction.ISSUE }
            else -> allUnifiedBooks
        }
        if (qLower.isEmpty()) {
            byTab
        } else {
            byTab.filter { b ->
                val latest = mbState.latestRecordForMb(b.mbNumber)
                b.mbNumber.lowercase().contains(qLower) ||
                    b.workName.lowercase().contains(qLower) ||
                    (latest?.personName?.lowercase()?.contains(qLower) == true)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Primary Action Buttons
        item(key = "mb_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { openNewHandover() },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(24.dp),
                ) {
                    Text(
                        text = tr("+ नया लेन-देन (MB दें / वापस लें)", "+ New Handover (Give / Return MB)"),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            deviceAuth(
                                trFor(lang, "MB प्रबंधन लॉक", "Unlock MB Manager"),
                                trFor(lang, "फ़ोन स्क्रीन लॉक से पुष्टि करें", "Verify with phone screen lock"),
                            ) { showManageBooks = true }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, fs.cardBorder),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(tr("📒 MBs", "📒 MBs"), style = MaterialTheme.typography.labelMedium, color = fs.textPrimary)
                    }
                    OutlinedButton(
                        onClick = {
                            deviceAuth(
                                trFor(lang, "व्यक्ति प्रबंधन लॉक", "Unlock Persons Manager"),
                                trFor(lang, "फ़ोन स्क्रीन लॉक से पुष्टि करें", "Verify with phone screen lock"),
                            ) { showManagePersons = true }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, fs.cardBorder),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(tr("👤 व्यक्ति", "👤 Persons"), style = MaterialTheme.typography.labelMedium, color = fs.textPrimary)
                    }
                    OutlinedButton(
                        onClick = { showExportBackup = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, fs.accentBorder),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(tr("📦 बैकअप", "📦 Export"), style = MaterialTheme.typography.labelMedium, color = fs.accent)
                    }
                }
            }
        }

        // 2. Single Clean Row of 3 Buttons: My MB | Given Out | With Me (ALWAYS works, even while searching a person!)
        item(key = "mb_stats") {
            MbStatsRow(
                stats = mbState.stats,
                activeFilter = activeFilter,
                personMode = personMode,
                onSelectFilter = {
                    activeFilter = it
                    focusedPerson = ""
                    searchQuery = ""
                    focusManager.clearFocus()
                },
            )
        }

        // 3. Unified Autocomplete Search (Pick any MB -> MB History, Pick any Person -> Person History)
        item(key = "mb_search") {
            AutocompleteField(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    if (it.isBlank()) focusedPerson = ""
                },
                label = tr("MB संख्या या व्यक्ति खोजें...", "Search MB number or person..."),
                suggestions = searchSuggestions,
                onSelect = { item ->
                    when (item.kind) {
                        SuggestionKind.BOOK -> {
                            searchQuery = item.value
                            focusedPerson = ""
                            timelineMb = item.value
                        }
                        SuggestionKind.PERSON -> {
                            searchQuery = item.value
                            focusedPerson = item.value
                        }
                        SuggestionKind.GENERIC -> {
                            searchQuery = item.value
                        }
                    }
                },
            )
        }

        // 4. Person Mode -> Single Person Heading + Active Holding MBs + Collapsible Past History
        if (personMode) {
            val activeHoldingRecords = personHistoryRecords.filter {
                it.id in mbState.stats.currentlyGivenRecordIds
            }
            val pastHistoryRecords = personHistoryRecords.filterNot {
                it.id in mbState.stats.currentlyGivenRecordIds
            }

            item(key = "person_header") {
                val prof = mbState.findPerson(resolvedPersonName)
                MbPersonHeaderCard(
                    personName = resolvedPersonName,
                    designation = prof?.designation ?: personHistoryRecords.firstOrNull()?.designation.orEmpty(),
                    phone = prof?.phone ?: personHistoryRecords.firstOrNull()?.phone.orEmpty(),
                    currentlyHoldingCount = activeHoldingRecords.size,
                    totalHandovers = personHistoryRecords.size,
                    onClear = {
                        focusedPerson = ""
                        searchQuery = ""
                    },
                )
            }

            // 4a. Currently Holding Section (always crystal clear!)
            item(key = "person_holding_header") {
                Text(
                    text = tr(
                        "📌 अभी इनके पास (${activeHoldingRecords.size} MB)",
                        "📌 Currently Holding (${activeHoldingRecords.size} MB)",
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (activeHoldingRecords.isNotEmpty()) fs.orange else fs.success,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (activeHoldingRecords.isEmpty()) {
                item(key = "person_holding_empty") {
                    MorpheCard(
                        containerColor = fs.successBg,
                        borderColor = fs.success.copy(alpha = 0.6f),
                        padding = PaddingValues(12.dp),
                        cornerRadius = 14.dp,
                    ) {
                        Text(
                            text = tr(
                                "✓ अभी $resolvedPersonName के पास कोई भी MB बकाया नहीं है (0 MB)।",
                                "✓ $resolvedPersonName is currently holding 0 MBs — all returned.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = fs.success,
                        )
                    }
                }
            } else {
                items(activeHoldingRecords, key = { "phold_${it.id}" }) { rec ->
                    MbRecordCard(
                        record = rec,
                        hidePersonName = true,
                        isCurrentlyGiven = true,
                        onClick = { detailRecord = rec },
                        onQuickReturn = { openNewHandover(mb = rec.mbNumber, action = MbAction.RETURN) },
                    )
                }
            }

            // 4b. Past Completed Handover History Section (collapsed by default — tap to view right here!)
            if (pastHistoryRecords.isNotEmpty()) {
                item(key = "person_history_toggle") {
                    OutlinedButton(
                        onClick = { showPersonHistory = !showPersonHistory },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (showPersonHistory) fs.accentBorder else fs.cardBorder),
                    ) {
                        Text(
                            text = if (showPersonHistory) {
                                tr(
                                    "📜 इतिहास छुपाएँ (${pastHistoryRecords.size}) ▴",
                                    "📜 Hide History (${pastHistoryRecords.size}) ▴",
                                )
                            } else {
                                tr(
                                    "📜 इतिहास देखें (${pastHistoryRecords.size}) ▾",
                                    "📜 View History (${pastHistoryRecords.size}) ▾",
                                )
                            },
                            color = if (showPersonHistory) fs.accent else fs.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (showPersonHistory) {
                    items(pastHistoryRecords, key = { "prec_${it.id}" }) { rec ->
                        MbRecordCard(
                            record = rec,
                            hidePersonName = true,
                            isCurrentlyGiven = false,
                            onClick = { detailRecord = rec },
                            onQuickReturn = null,
                        )
                    }
                }
            } else if (personHistoryRecords.isEmpty()) {
                item(key = "empty_person_records") {
                    Text(
                        text = tr("इस व्यक्ति का अभी कोई लेन-देन इतिहास नहीं है।", "No handover history for this person yet."),
                        style = MaterialTheme.typography.bodySmall,
                        color = fs.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    )
                }
            }
        } else {
            // 5. MB List for My MB / Given Out / With Me — tapping ANY MB opens its complete history!
            if (visibleBooks.isEmpty()) {
                item(key = "empty_books") {
                    val emptyMsg = when (activeFilter) {
                        1 -> tr("अभी कोई भी MB दूसरे को नहीं दी गई है — सभी आपके पास हैं।", "No MBs currently given out — all are with you.")
                        2 -> tr("अभी आपके पास कोई MB नहीं है।", "No MBs currently with you.")
                        else -> tr(
                            "अभी कोई MB पंजीकृत नहीं है। ऊपर '📒 MBs' से अपनी कार्यालय MBs जोड़ें।",
                            "No office MBs registered yet. Tap '📒 MBs' above to add yours.",
                        )
                    }
                    Text(
                        text = emptyMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = fs.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    )
                }
            } else {
                items(visibleBooks, key = { "book_${it.mbNumber}" }) { book ->
                    val latest = mbState.latestRecordForMb(book.mbNumber)
                    val isOut = latest?.action == MbAction.ISSUE
                    MbBookCard(
                        book = book,
                        latest = latest,
                        onOpenTimeline = { timelineMb = book.mbNumber },
                        onQuickAction = {
                            openNewHandover(
                                mb = book.mbNumber,
                                action = if (isOut) MbAction.RETURN else MbAction.ISSUE,
                            )
                        },
                        onOpenPerson = { personName ->
                            searchQuery = personName
                            focusedPerson = personName
                        },
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    // ---- Dialogs ----

    if (showEntryDialog) {
        MbEntryDialog(
            mbState = mbState,
            prefillMb = entryPrefillMb,
            prefillAction = MbAction.fromWire(entryPrefillActionWire),
            onDismiss = { showEntryDialog = false },
            onSaved = { rec ->
                showEntryDialog = false
                savedReceipt = rec
                savedReceiptId = rec.id
            },
        )
    }

    val activeReceipt = savedReceipt ?: savedReceiptId?.let { id ->
        mbState.records.firstOrNull { it.id == id }
    }
    activeReceipt?.let { rec ->
        MbReceiptDialog(
            record = rec,
            onDismiss = {
                savedReceipt = null
                savedReceiptId = null
            },
        )
    }

    detailRecord?.let { rec ->
        val isGivenNow = rec.id in mbState.stats.currentlyGivenRecordIds
        MbRecordDetailDialog(
            record = rec,
            isCurrentlyGiven = isGivenNow,
            onDismiss = { detailRecord = null },
            onOpenTimeline = {
                detailRecord = null
                timelineMb = rec.mbNumber
            },
            onQuickReturn = {
                detailRecord = null
                openNewHandover(mb = rec.mbNumber, action = MbAction.RETURN)
            },
            onEdit = {
                deviceAuth(
                    trFor(lang, "प्रविष्टि संपादित करें", "Edit Entry"),
                    trFor(lang, "फ़ोन स्क्रीन लॉक से पुष्टि करें", "Verify with phone screen lock"),
                ) {
                    editingRecord = rec
                    detailRecord = null
                }
            },
            onDelete = {
                deviceAuth(
                    trFor(lang, "प्रविष्टि हटाएँ", "Delete Entry"),
                    trFor(lang, "फ़ोन स्क्रीन लॉक से पुष्टि करें", "Verify with phone screen lock"),
                ) {
                    scope.launch {
                        AppContainer.mb.deleteRecord(rec.id)
                        detailRecord = null
                    }
                }
            },
        )
    }

    timelineMb?.let { mbNum ->
        MbTimelineDialog(
            mbNumber = mbNum,
            mbState = mbState,
            onDismiss = { timelineMb = null },
            onSelectRecord = { rec ->
                timelineMb = null
                detailRecord = rec
            },
            onQuickHandover = { act ->
                timelineMb = null
                openNewHandover(mb = mbNum, action = act)
            },
        )
    }

    editingRecord?.let { rec ->
        EditRecordDialog(
            record = rec,
            onDismiss = { editingRecord = null },
            onSaved = { editingRecord = null },
        )
    }

    if (showManageBooks) {
        ManageBooksDialog(mbState = mbState, onDismiss = { showManageBooks = false })
    }

    if (showManagePersons) {
        ManagePersonsDialog(mbState = mbState, onDismiss = { showManagePersons = false })
    }

    if (showExportBackup) {
        MbExportBackupDialog(mbState = mbState, onDismiss = { showExportBackup = false })
    }
}
