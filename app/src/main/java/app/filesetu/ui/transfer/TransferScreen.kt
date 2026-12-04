package app.filesetu.ui.transfer

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.filesetu.BuildConfig
import app.filesetu.TransferService
import app.filesetu.core.AppContainer
import app.filesetu.core.AppSettings
import app.filesetu.core.Formatters
import app.filesetu.core.tr
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.MorpheBadge
import app.filesetu.theme.MorpheCard
import app.filesetu.theme.MorpheSectionHeader
import app.filesetu.transfer.EndpointKind
import app.filesetu.transfer.FileStorage
import app.filesetu.transfer.InFile
import app.filesetu.transfer.NetEndpoint
import app.filesetu.transfer.Notifier
import app.filesetu.transfer.OutFile
import app.filesetu.transfer.PendingUpload
import app.filesetu.transfer.TransferUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Global Accept / Reject card shown on ANY tab whenever PC requests permission to send a file.
 */
@Composable
fun PendingApprovalsBanner(
    pending: List<PendingUpload>,
    modifier: Modifier = Modifier,
) {
    if (pending.isEmpty()) return
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val pulse by rememberInfiniteTransition(label = "reqPulse").animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "reqAlpha",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (req in pending) {
            MorpheCard(
                containerColor = fs.warningBg,
                borderColor = fs.warningBorder.copy(alpha = pulse),
                borderWidth = 2.dp,
                padding = PaddingValues(14.dp),
            ) {
                Text(
                    text = tr("📥 PC से फ़ाइल आ रही है — अनुमति दें?", "📥 Incoming file from PC — Allow?"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = fs.warning,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = req.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = fs.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (req.size > 0) {
                    Text(
                        text = Formatters.formatBytes(req.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = fs.textMuted,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            AppContainer.transfer.resolveUploadApproval(req.id, accept = false)
                            Notifier.cancelIncomingApproval(ctx, req.id)
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, fs.dangerBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = fs.danger),
                    ) {
                        Text(tr("✕ अस्वीकार", "✕ Reject"), fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            AppContainer.transfer.resolveUploadApproval(req.id, accept = true)
                            Notifier.cancelIncomingApproval(ctx, req.id)
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = fs.success,
                            contentColor = fs.onAccent,
                        ),
                    ) {
                        Text(tr("✓ स्वीकार करें", "✓ Accept"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun TransferScreen(
    state: TransferUiState,
    settings: AppSettings,
    endpoints: List<NetEndpoint>,
    isBatteryOptimized: Boolean,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onPickFiles: () -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEn = settings.lang.key == "en"
    var noteDraft by rememberSaveable { mutableStateOf("") }

    // Pending file for "Copy file to folder..." (ACTION_CREATE_DOCUMENT)
    var pendingSaveSrcUri by remember { mutableStateOf<Uri?>(null) }
    var pendingSaveName by remember { mutableStateOf("") }
    val saveCopyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { dstUri ->
        val src = pendingSaveSrcUri
        val fname = pendingSaveName
        pendingSaveSrcUri = null
        pendingSaveName = ""
        if (dstUri == null || src == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                FileStorage.copyUriToDestination(ctx, src, dstUri)
            }
            Toast.makeText(
                ctx,
                if (ok) {
                    if (isEn) "✓ File copied: $fname" else "✓ फ़ाइल कॉपी हो गई: $fname"
                } else {
                    if (isEn) "❌ Could not copy file" else "❌ फ़ाइल कॉपी नहीं हो सकी"
                },
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun copyFileToFolder(srcUri: Uri, fileName: String) {
        pendingSaveSrcUri = srcUri
        pendingSaveName = fileName
        runCatching { saveCopyLauncher.launch(fileName) }.onFailure {
            Toast.makeText(
                ctx,
                if (isEn) "Could not open folder picker" else "फ़ोल्डर पिकर नहीं खुल सका",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun copyFileToClipboard(srcUri: Uri, fileName: String, stagedPath: String?) {
        scope.launch {
            val clipUri = withContext(Dispatchers.IO) {
                FileStorage.ensureFileProviderUri(ctx, srcUri, fileName, stagedPath)
            }
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newUri(ctx.contentResolver, fileName, clipUri))
                Toast.makeText(
                    ctx,
                    if (isEn) "✓ File copied to clipboard: $fileName" else "✓ फ़ाइल क्लिपबोर्ड में कॉपी हो गई: $fileName",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Server Status & Connection Card
        item(key = "server_card") {
            ServerStatusCard(
                state = state,
                endpoints = endpoints,
                onStart = onStartServer,
                onStop = onStopServer,
                onCopyUrl = { url ->
                    copyToClipboard(ctx, "FileSetu URL", url)
                    Toast.makeText(
                        ctx,
                        if (settings.lang.key == "en") "URL copied: $url" else "लिंक कॉपी हो गया: $url",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            )
        }

        // 2. Battery Optimization Alert Card (dismissible Daily or Permanently)
        if (settings.shouldShowBatteryAlert(isBatteryOptimized)) {
            item(key = "battery_alert") {
                MorpheCard(
                    containerColor = fs.warningBg,
                    borderColor = fs.warningBorder.copy(alpha = 0.7f),
                    padding = PaddingValues(14.dp),
                ) {
                    Text(
                        text = tr(
                            "बड़ी फ़ाइल भेजते समय फ़ोन ट्रांसफ़र रोक सकता है। बैटरी ऑप्टिमाइज़ेशन बंद करें।",
                            "The phone may pause big transfers. Turn off battery optimization.",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = fs.textPrimary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = onOpenBatterySettings,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                tr("बैटरी सेटिंग खोलें", "Open battery setting"),
                                color = fs.accent,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { AppContainer.settings.hideBatteryAlertToday() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(tr("आज छुपाएँ", "Hide today"), color = fs.textMuted)
                            }
                            TextButton(
                                onClick = { AppContainer.settings.hideBatteryAlertForever() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(tr("हमेशा बंद", "Hide forever"), color = fs.warning)
                            }
                        }
                    }
                }
            }
        }

        // 3. Live Incoming Upload Progress (PC -> Phone)
        state.incoming?.let { inc ->
            item(key = "live_incoming") {
                MorpheCard(
                    containerColor = fs.infoBg,
                    borderColor = fs.info.copy(alpha = 0.6f),
                    padding = PaddingValues(14.dp),
                ) {
                    Text(
                        text = tr("⬇ PC से फ़ाइल आ रही है...", "⬇ Receiving from PC..."),
                        style = MaterialTheme.typography.titleSmall,
                        color = fs.info,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = inc.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = fs.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (inc.total > 0) {
                        val frac = (inc.received.toFloat() / inc.total.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth().height(7.dp),
                            color = fs.info,
                            strokeCap = StrokeCap.Round,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${(frac * 100).toInt()}% · ${Formatters.formatBytes(inc.received)} / ${Formatters.formatBytes(inc.total)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = fs.textMuted,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(7.dp),
                            color = fs.info,
                            strokeCap = StrokeCap.Round,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = Formatters.formatBytes(inc.received),
                            style = MaterialTheme.typography.bodySmall,
                            color = fs.textMuted,
                        )
                    }
                }
            }
        }

        // 4. Outbox Section (Phone -> PC)
        item(key = "outbox_header") {
            MorpheSectionHeader(
                title = tr("PC को भेजने के लिए (${state.outbox.size})", "To send to PC (${state.outbox.size})"),
                trailing = {
                    if (state.outbox.isNotEmpty()) {
                        TextButton(onClick = { AppContainer.transfer.clearOutbox() }) {
                            Text(tr("साफ़ करें", "Clear"), color = fs.accent)
                        }
                    }
                },
            )
        }

        item(key = "choose_files") {
            OutlinedButton(
                onClick = onPickFiles,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, fs.accentBorder),
            ) {
                Text(
                    tr("+ फ़ाइलें चुनें", "+ Choose files"),
                    style = MaterialTheme.typography.labelLarge,
                    color = fs.accent,
                )
            }
        }

        if (state.stagingCount > 0) {
            item(key = "staging_banner") {
                MorpheCard(padding = PaddingValues(12.dp)) {
                    Text(
                        text = tr(
                            "शेयर की गई ${state.stagingCount} फ़ाइल तैयार हो रही है...",
                            "Preparing ${state.stagingCount} shared file(s)...",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = fs.accent,
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(5.dp),
                        color = fs.accent,
                        strokeCap = StrokeCap.Round,
                    )
                }
            }
        }

        items(state.outbox, key = { "out_${it.id}" }) { file ->
            OutboxFileRow(
                file = file,
                onOpen = { openUri(ctx, file.uri, file.mime) },
                onOpenPath = { openFolderPath(ctx, file.sourcePath, isEn) },
                onCopyFileToClipboard = { copyFileToClipboard(file.uri, file.name, file.stagedFilePath) },
                onCopyFileToFolder = { copyFileToFolder(file.uri, file.name) },
                onShareFile = { shareUri(ctx, file.uri, file.name, file.mime) },
                onCopyText = { text ->
                    copyToClipboard(ctx, "FileSetu", text)
                    Toast.makeText(ctx, if (isEn) "Copied" else "कॉपी हो गया", Toast.LENGTH_SHORT).show()
                },
                onRemove = { AppContainer.transfer.removeOutbox(file.id) },
            )
        }

        // 5. Two-way Text / Link Notes
        item(key = "notes_section") {
            MorpheCard(padding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (state.notes.isNotEmpty()) {
                            tr("टेक्स्ट / लिंक (दोनों तरफ़) (${state.notes.size})", "Text / Link (both ways) (${state.notes.size})")
                        } else {
                            tr("टेक्स्ट / लिंक (दोनों तरफ़)", "Text / Link (both ways)")
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = fs.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.notes.isNotEmpty()) {
                        TextButton(
                            onClick = { AppContainer.transfer.clearNotes() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) {
                            Text(tr("साफ़ करें", "Clear"), color = fs.accent)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text(
                                tr("नंबर, लिंक या छोटा नोट लिखें...", "Number, link, short note..."),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                    )
                    Button(
                        onClick = {
                            val txt = noteDraft.trim()
                            if (txt.isNotEmpty()) {
                                AppContainer.transfer.addNote(txt, fromPc = false)
                                noteDraft = ""
                                if (!state.running) onStartServer()
                            }
                        },
                        enabled = noteDraft.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    ) {
                        Text(tr("भेजें", "Send"))
                    }
                }
                if (state.notes.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = fs.cardBorder)
                    state.notes.forEachIndexed { idx, note ->
                        if (idx > 0) HorizontalDivider(color = fs.cardBorder.copy(alpha = 0.5f))
                        val matchingOut = note.linkedOutboxId?.let { id ->
                            state.outbox.firstOrNull { it.id == id }
                        } ?: state.outbox.firstOrNull { it.name.equals(note.text.trim(), ignoreCase = true) }
                        val matchingIn = state.received.firstOrNull { it.name.equals(note.text.trim(), ignoreCase = true) }
                        val isUrl = note.text.trim().startsWith("http://", ignoreCase = true) ||
                            note.text.trim().startsWith("https://", ignoreCase = true)
                        val notePath = note.sourcePath.ifBlank { matchingOut?.sourcePath.orEmpty() }

                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${if (note.fromPc) tr("PC से", "From PC") else tr("फ़ोन से", "From phone")} · ${Formatters.formatShortDateTime(note.time)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (note.fromPc) fs.info else fs.textMuted,
                                )
                                TextButton(
                                    onClick = { AppContainer.transfer.deleteNote(note.id) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                ) {
                                    Text("✕", color = fs.textMuted)
                                }
                            }
                            SelectionContainer {
                                Text(
                                    text = note.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = fs.textPrimary,
                                )
                            }
                            if (notePath.isNotBlank()) {
                                SelectionContainer {
                                    Text(
                                        text = "📁 $notePath",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fs.textMuted,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (notePath.isNotBlank()) {
                                    TextButton(
                                        onClick = { openFolderPath(ctx, notePath, settings.lang.key == "en") },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Text(tr("पाथ खोलें", "Open path"), color = fs.warning)
                                    }
                                }
                                if (matchingOut != null || matchingIn != null || isUrl) {
                                    TextButton(
                                        onClick = {
                                            when {
                                                matchingOut != null -> openUri(ctx, matchingOut.uri, matchingOut.mime)
                                                matchingIn != null -> openUri(ctx, matchingIn.uri)
                                                else -> runCatching {
                                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(note.text.trim())))
                                                }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Text(tr("खोलें", "Open"), color = fs.info)
                                    }
                                }
                                if (matchingOut != null || matchingIn != null) {
                                    val fUri = matchingOut?.uri ?: matchingIn!!.uri
                                    val fName = matchingOut?.name ?: matchingIn!!.name
                                    val fMime = matchingOut?.mime
                                    val fStaged = matchingOut?.stagedFilePath
                                    FileCopyMenuButton(
                                        fileName = fName,
                                        filePath = notePath,
                                        onCopyFileToClipboard = { copyFileToClipboard(fUri, fName, fStaged) },
                                        onCopyFileToFolder = { copyFileToFolder(fUri, fName) },
                                        onShareFile = { shareUri(ctx, fUri, fName, fMime) },
                                        onCopyText = { txt ->
                                            copyToClipboard(ctx, "FileSetu", txt)
                                            Toast.makeText(ctx, if (isEn) "Copied" else "कॉपी हो गया", Toast.LENGTH_SHORT).show()
                                        },
                                    )
                                } else {
                                    TextButton(
                                        onClick = {
                                            copyToClipboard(ctx, "FileSetu Note", note.text)
                                            Toast.makeText(
                                                ctx,
                                                if (isEn) "Copied" else "कॉपी हो गया",
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Text(tr("कॉपी", "Copy"), color = fs.accent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Received Files History (PC -> Phone)
        item(key = "received_header") {
            MorpheSectionHeader(
                title = tr("PC से आई फ़ाइलें (${state.received.size})", "Files from PC (${state.received.size})"),
                trailing = {
                    if (state.received.isNotEmpty()) {
                        TextButton(onClick = { AppContainer.transfer.clearReceived() }) {
                            Text(tr("लिस्ट साफ़ करें", "Clear list"), color = fs.textMuted)
                        }
                    }
                },
            )
            Text(
                text = tr("सेव स्थान: Download/FileSetu", "Saved in: Download/FileSetu"),
                style = MaterialTheme.typography.bodySmall,
                color = fs.textMuted,
            )
        }

        if (state.received.isEmpty()) {
            item(key = "received_empty") {
                Text(
                    text = tr("अभी कोई फ़ाइल नहीं आई है।", "No files received yet."),
                    style = MaterialTheme.typography.bodySmall,
                    color = fs.textMuted,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        } else {
            items(state.received, key = { "in_${it.time}_${it.uri}" }) { item ->
                ReceivedFileRow(
                    file = item,
                    onOpen = { openUri(ctx, item.uri) },
                    onOpenPath = {
                        openFolderPath(
                            ctx,
                            "Internal storage/Download/FileSetu/${item.name}",
                            isEn,
                        )
                    },
                    onCopyFileToClipboard = { copyFileToClipboard(item.uri, item.name, null) },
                    onCopyFileToFolder = { copyFileToFolder(item.uri, item.name) },
                    onShare = { shareUri(ctx, item.uri, item.name) },
                    onCopyText = { txt ->
                        copyToClipboard(ctx, "FileSetu", txt)
                        Toast.makeText(ctx, if (isEn) "Copied" else "कॉपी हो गया", Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }

        item(key = "footer_ver") {
            Text(
                text = "FileSetu v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = fs.textMuted,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun ServerStatusCard(
    state: TransferUiState,
    endpoints: List<NetEndpoint>,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onCopyUrl: (String) -> Unit,
) {
    val fs = LocalFsColors.current
    val bg = if (state.running) fs.successBg else fs.cardBg
    val border = if (state.running) fs.successBorder else fs.cardBorder

    MorpheCard(containerColor = bg, borderColor = border, borderWidth = 1.2.dp) {
        if (state.running) {
            Text(
                text = tr(
                    "PC के Chrome / Edge ब्राउज़र में यह पता खोलें:",
                    "Open this address in Chrome / Edge on the PC:",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = fs.textMuted,
            )
            Spacer(Modifier.height(8.dp))
            if (endpoints.isEmpty()) {
                Text(
                    text = tr(
                        "कोई Wi-Fi / Hotspot नेटवर्क नहीं मिला। Wi-Fi या Hotspot चालू करें।",
                        "No Wi-Fi / Hotspot found. Turn on Wi-Fi or Hotspot.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = fs.warning,
                )
            } else {
                endpoints.forEach { ep ->
                    val url = ep.url(state.port, state.https)
                    val badgeLabel = when (ep.kind) {
                        EndpointKind.HOTSPOT -> tr("हॉटस्पॉट", "Hotspot")
                        EndpointKind.USB -> "USB"
                        EndpointKind.WIFI -> "Wi-Fi"
                        EndpointKind.OTHER -> "LAN"
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = fs.accentContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, fs.accentBorder.copy(alpha = 0.6f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    MorpheBadge(
                                        text = badgeLabel,
                                        textColor = fs.accent,
                                        bgColor = fs.accentContainer,
                                    )
                                    if (state.https) {
                                        MorpheBadge(
                                            text = "🔒 HTTPS",
                                            textColor = fs.success,
                                            bgColor = fs.successBg,
                                        )
                                    }
                                    Text(
                                        text = ep.iface,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fs.textMuted,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onCopyUrl(url) },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    border = BorderStroke(1.dp, fs.accentBorder),
                                ) {
                                    Text(
                                        tr("कॉपी", "Copy"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = fs.accent,
                                    )
                                }
                            }
                            SelectionContainer {
                                Text(
                                    text = url,
                                    fontSize = 18.sp,
                                    lineHeight = 24.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = fs.textPrimary,
                                    softWrap = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
                if (state.https) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tr(
                            "🔒 TLS एन्क्रिप्टेड · पहली बार Chrome/Edge में Advanced → Proceed दबाएँ",
                            "🔒 TLS Encrypted · First time in Chrome/Edge click Advanced → Proceed",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = fs.success,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "PIN:",
                    style = MaterialTheme.typography.titleLarge,
                    color = fs.textMuted,
                )
                SelectionContainer {
                    Text(
                        text = state.pin,
                        fontSize = 32.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 4.sp,
                        color = fs.accent,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = state.statusLine.ifBlank { tr("चालू है — PC की प्रतीक्षा में", "On — waiting for PC") },
                style = MaterialTheme.typography.bodySmall,
                color = fs.success,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = tr(
                    "${TransferService.IDLE_MINUTES} मिनट बिना उपयोग के अपने आप बंद हो जाएगा।",
                    "Stops by itself after ${TransferService.IDLE_MINUTES} idle minutes.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = fs.textMuted,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onStop,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = fs.danger,
                    contentColor = androidx.compose.ui.graphics.Color.White,
                ),
            ) {
                Text(tr("बंद करें", "Stop"), style = MaterialTheme.typography.labelLarge)
            }
        } else {
            Text(
                text = tr(
                    "फ़ोन और PC के बीच बिना केबल तेज़ फ़ाइल ट्रांसफ़र। शुरू करने के लिए नीचे दबाएँ।",
                    "Fast wireless transfer between phone & PC. Tap below to start.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = fs.textMuted,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(25.dp),
            ) {
                Text(tr("शुरू करें", "Start"), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun FileCopyMenuButton(
    fileName: String,
    filePath: String,
    onCopyFileToClipboard: () -> Unit,
    onCopyFileToFolder: () -> Unit,
    onShareFile: () -> Unit,
    onCopyText: (String) -> Unit,
) {
    val fs = LocalFsColors.current
    var expanded by remember { mutableStateOf(false) }

    Box {
        TextButton(
            onClick = { expanded = true },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(tr("कॉपी ▾", "Copy ▾"), color = fs.accent)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(tr("📁 फ़ाइल को फ़ोल्डर में कॉपी करें...", "📁 Copy file to folder...")) },
                onClick = {
                    expanded = false
                    onCopyFileToFolder()
                },
            )
            DropdownMenuItem(
                text = { Text(tr("📋 फ़ाइल क्लिपबोर्ड में कॉपी करें", "📋 Copy file to clipboard")) },
                onClick = {
                    expanded = false
                    onCopyFileToClipboard()
                },
            )
            DropdownMenuItem(
                text = { Text(tr("📤 फ़ाइल शेयर करें", "📤 Share file")) },
                onClick = {
                    expanded = false
                    onShareFile()
                },
            )
            HorizontalDivider(color = fs.cardBorder)
            DropdownMenuItem(
                text = { Text(tr("📝 केवल नाम कॉपी करें", "📝 Copy file name")) },
                onClick = {
                    expanded = false
                    onCopyText(fileName)
                },
            )
            if (filePath.isNotBlank()) {
                DropdownMenuItem(
                    text = { Text(tr("🔗 पूरा पाथ कॉपी करें", "🔗 Copy full path")) },
                    onClick = {
                        expanded = false
                        onCopyText(filePath)
                    },
                )
            }
        }
    }
}

@Composable
private fun OutboxFileRow(
    file: OutFile,
    onOpen: () -> Unit,
    onOpenPath: () -> Unit,
    onCopyFileToClipboard: () -> Unit,
    onCopyFileToFolder: () -> Unit,
    onShareFile: () -> Unit,
    onCopyText: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val fs = LocalFsColors.current
    val pct = if (file.size > 0) (file.sentBytes.toFloat() / file.size.toFloat()).coerceIn(0f, 1f) else 0f
    val isSent = file.downloadedCount > 0 && !file.transferring
    val ext = extractFileTypeBadge(file.name, file.mime)

    MorpheCard(padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), cornerRadius = 16.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Row 1: Full-width filename (up to 2 lines) + clear File Type badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FileTypeBadge(ext = ext)
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = fs.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            if (file.sourcePath.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                SelectionContainer {
                    Text(
                        text = "📁 ${file.sourcePath}",
                        style = MaterialTheme.typography.labelSmall,
                        color = fs.textMuted,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // Row 2: Status line
            val statusText = when {
                file.transferring -> tr(
                    "भेजा जा रहा है ${(pct * 100).toInt()}% (${Formatters.formatBytes(file.sentBytes)} / ${Formatters.formatBytes(file.size)})",
                    "Sending ${(pct * 100).toInt()}% (${Formatters.formatBytes(file.sentBytes)} / ${Formatters.formatBytes(file.size)})",
                )
                isSent -> tr(
                    "✓ PC पर पहुँच गई · ${Formatters.formatTime(file.lastDownloadedAt)}",
                    "✓ Sent to PC · ${Formatters.formatTime(file.lastDownloadedAt)}",
                )
                else -> "${Formatters.formatBytes(file.size)} · ${tr("PC की प्रतीक्षा में", "Waiting for PC")}"
            }
            val statusColor = when {
                file.transferring -> fs.info
                isSent -> fs.success
                else -> fs.textMuted
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Row 3: Clean Action Bar (Open Path | Open | Copy File Menu | Remove)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (file.sourcePath.isNotBlank()) {
                    TextButton(
                        onClick = onOpenPath,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(tr("पाथ खोलें", "Open path"), color = fs.warning)
                    }
                }
                TextButton(
                    onClick = onOpen,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(tr("खोलें", "Open"), color = fs.info)
                }
                FileCopyMenuButton(
                    fileName = file.name,
                    filePath = file.sourcePath,
                    onCopyFileToClipboard = onCopyFileToClipboard,
                    onCopyFileToFolder = onCopyFileToFolder,
                    onShareFile = onShareFile,
                    onCopyText = onCopyText,
                )
                TextButton(
                    onClick = onRemove,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text("✕", color = fs.textMuted)
                }
            }

            if (file.transferring || isSent) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { if (isSent) 1f else pct },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    color = if (isSent) fs.success else fs.info,
                    strokeCap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
private fun ReceivedFileRow(
    file: InFile,
    onOpen: () -> Unit,
    onOpenPath: () -> Unit,
    onCopyFileToClipboard: () -> Unit,
    onCopyFileToFolder: () -> Unit,
    onShare: () -> Unit,
    onCopyText: (String) -> Unit,
) {
    val fs = LocalFsColors.current
    val ext = extractFileTypeBadge(file.name, null)
    val fullPath = "Internal storage/Download/FileSetu/${file.name}"

    MorpheCard(padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), cornerRadius = 16.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FileTypeBadge(ext = ext)
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = fs.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(3.dp))
            SelectionContainer {
                Text(
                    text = "📁 $fullPath",
                    style = MaterialTheme.typography.labelSmall,
                    color = fs.textMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${Formatters.formatBytes(file.size)} · ${Formatters.formatShortDateTime(file.time)}",
                style = MaterialTheme.typography.bodySmall,
                color = fs.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onOpenPath,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(tr("पाथ खोलें", "Open path"), color = fs.warning)
                }
                TextButton(
                    onClick = onOpen,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(tr("खोलें", "Open"), color = fs.info)
                }
                FileCopyMenuButton(
                    fileName = file.name,
                    filePath = fullPath,
                    onCopyFileToClipboard = onCopyFileToClipboard,
                    onCopyFileToFolder = onCopyFileToFolder,
                    onShareFile = onShare,
                    onCopyText = onCopyText,
                )
            }
        }
    }
}

@Composable
private fun FileTypeBadge(ext: String) {
    val fs = LocalFsColors.current
    val (fg, bg) = when (ext) {
        "PDF" -> fs.danger to fs.dangerBg
        "XLS", "XLSX", "CSV", "ODS" -> fs.success to fs.successBg
        "DOC", "DOCX", "TXT", "RTF" -> fs.info to fs.infoBg
        "JPG", "JPEG", "PNG", "WEBP", "GIF", "HEIC" -> fs.orange to fs.orangeBg
        "MP4", "MKV", "MOV", "AVI", "MP3", "WAV", "M4A" -> fs.warning to fs.warningBg
        "ZIP", "RAR", "7Z", "TAR" -> fs.warning to fs.warningBg
        else -> fs.accent to fs.accentContainer
    }
    MorpheBadge(text = ext, textColor = fg, bgColor = bg)
}

private fun extractFileTypeBadge(name: String, mime: String?): String {
    val dot = name.lastIndexOf('.')
    if (dot > 0 && dot < name.length - 1) {
        val rawExt = name.substring(dot + 1).trim().uppercase()
        if (rawExt.length in 1..6 && rawExt.all { it.isLetterOrDigit() }) {
            return rawExt
        }
    }
    val sub = mime?.substringAfter('/', "")?.substringBefore(';')?.trim()?.uppercase().orEmpty()
    return when {
        sub.contains("PDF") -> "PDF"
        sub.contains("SHEET") || sub.contains("EXCEL") -> "XLS"
        sub.contains("WORD") -> "DOC"
        sub.contains("ANDROID.PACKAGE") -> "APK"
        sub.contains("ZIP") -> "ZIP"
        mime?.startsWith("image/") == true -> "IMG"
        mime?.startsWith("video/") == true -> "VID"
        mime?.startsWith("audio/") == true -> "AUD"
        else -> "FILE"
    }
}

private fun copyToClipboard(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun openFolderPath(ctx: Context, displayPath: String, isEn: Boolean) {
    val cleanRel = displayPath
        .removePrefix("Internal storage/")
        .removePrefix("Internal storage")
        .trim('/')
        .let { p ->
            val last = p.substringAfterLast('/')
            when {
                last.contains('.') && p.contains('/') -> p.substringBeforeLast('/')
                last.contains('.') -> ""
                else -> p
            }
        }

    val docId = if (cleanRel.isNotEmpty()) "primary:$cleanRel" else "primary:"
    val docUri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId)

    // 1. Open exact folder directly in Android Files / DocumentsUI
    val dirIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { ctx.startActivity(dirIntent) }.isSuccess) return

    // 2. Fallback: view document URI without MIME restriction
    val viewIntent = Intent(Intent.ACTION_VIEW, docUri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { ctx.startActivity(viewIntent) }.isSuccess) return

    // 3. Fallback: open Downloads / Files app + copy full path to clipboard
    copyToClipboard(ctx, "FileSetu Path", displayPath)
    Toast.makeText(
        ctx,
        if (isEn) "Path copied: $displayPath" else "पाथ कॉपी हो गया: $displayPath",
        Toast.LENGTH_LONG,
    ).show()
    runCatching {
        ctx.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun openUri(ctx: Context, uri: Uri, hintMime: String? = null) {
    val detected = runCatching { ctx.contentResolver.getType(uri) }.getOrNull()
    val mime = detected?.takeIf { it.isNotBlank() && it != "*/*" }
        ?: hintMime?.takeIf { it.isNotBlank() && it != "*/*" }
        ?: "*/*"
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { ctx.startActivity(Intent.createChooser(intent, null)) }
}

private fun shareUri(ctx: Context, uri: Uri, name: String, hintMime: String? = null) {
    val detected = runCatching { ctx.contentResolver.getType(uri) }.getOrNull()
    val mime = detected?.takeIf { it.isNotBlank() && it != "*/*" }
        ?: hintMime?.takeIf { it.isNotBlank() && it != "*/*" }
        ?: "*/*"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { ctx.startActivity(Intent.createChooser(intent, name)) }
}
