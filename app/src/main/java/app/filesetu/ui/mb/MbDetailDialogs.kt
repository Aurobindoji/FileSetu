package app.filesetu.ui.mb

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.filesetu.core.AppContainer
import app.filesetu.core.AppLang
import app.filesetu.core.Formatters
import app.filesetu.core.LocalLang
import app.filesetu.core.tr
import app.filesetu.mb.MbAction
import app.filesetu.mb.MbExporter
import app.filesetu.mb.MbRecord
import app.filesetu.mb.MbState
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.MorpheBadge
import app.filesetu.theme.MorpheCard

fun shareWhatsAppReceipt(ctx: Context, record: MbRecord, lang: AppLang) {
    val text = MbExporter.buildWhatsAppReceipt(record, lang)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { ctx.startActivity(Intent.createChooser(intent, "MB ${record.mbNumber}")) }
}

@Composable
fun MbReceiptDialog(
    record: MbRecord,
    onDismiss: () -> Unit,
) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val lang = LocalLang.current
    val receiptText = remember(record, lang) { MbExporter.buildWhatsAppReceipt(record, lang) }
    val isIssue = record.action == MbAction.ISSUE

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (record.pinVerified) {
                    tr("✅ सफल! PIN सत्यापित व सेव", "✅ Success! PIN Verified & Saved")
                } else {
                    tr("✅ सफल! प्रविष्टि सेव हो गई", "✅ Success! Entry Saved")
                },
                color = fs.success,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = fs.successBg,
                    border = BorderStroke(1.dp, fs.success),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (isIssue) {
                            tr(
                                "MB ${record.mbNumber} → ${record.personName} को सफलतापूर्वक दी गई।",
                                "MB ${record.mbNumber} successfully given to ${record.personName}.",
                            )
                        } else {
                            tr(
                                "MB ${record.mbNumber} ← ${record.personName} से सफलतापूर्वक वापस मिली।",
                                "MB ${record.mbNumber} successfully returned by ${record.personName}.",
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = fs.success,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                Text(
                    text = receiptText,
                    style = MaterialTheme.typography.bodySmall,
                    color = fs.textPrimary,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    shareWhatsAppReceipt(ctx, record, lang)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = fs.success,
                    contentColor = androidx.compose.ui.graphics.Color.White,
                ),
            ) {
                Text(tr("📤 रसीद शेयर करें", "📤 Share Receipt"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("ठीक है", "OK"))
            }
        },
    )
}

@Composable
fun MbRecordDetailDialog(
    record: MbRecord,
    isCurrentlyGiven: Boolean,
    onDismiss: () -> Unit,
    onOpenTimeline: () -> Unit,
    onQuickReturn: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val lang = LocalLang.current
    var askDelete by remember { mutableStateOf(false) }

    val sigFile = remember(record.signatureFile) {
        record.signatureFile?.let { AppContainer.mb.resolveMediaFile(it) }
    }
    val photoFile = remember(record.photoFile) {
        record.photoFile?.let { AppContainer.mb.resolveMediaFile(it) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = fs.dialogBg,
            border = BorderStroke(1.dp, fs.cardBorder),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "MB ${record.mbNumber}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = fs.textPrimary,
                        )
                        val isIss = record.action == MbAction.ISSUE
                        val isClosedIss = isIss && !isCurrentlyGiven
                        MorpheBadge(
                            text = when {
                                isIss && isCurrentlyGiven -> tr("अभी बाहर (दी गई)", "Holding Now")
                                isClosedIss -> tr("दी गई थी (वापस)", "Given (Returned)")
                                else -> tr("वापस मिली", "Returned")
                            },
                            textColor = when {
                                isIss && isCurrentlyGiven -> fs.orange
                                isClosedIss -> fs.textMuted
                                else -> fs.success
                            },
                            bgColor = when {
                                isIss && isCurrentlyGiven -> fs.orangeBg
                                isClosedIss -> fs.cardBorder.copy(alpha = 0.35f)
                                else -> fs.successBg
                            },
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("✕", color = fs.textMuted) }
                }

                DetailRow(tr("कार्य", "Work"), record.workName.ifBlank { "—" })
                DetailRow(
                    tr("व्यक्ति", "Person"),
                    record.personName + if (record.designation.isNotBlank()) " (${record.designation})" else "",
                )
                if (record.phone.isNotBlank()) DetailRow(tr("फ़ोन", "Phone"), record.phone)
                DetailRow(tr("दिनांक व समय", "Date & Time"), Formatters.formatFullDateTime(record.timestamp))
                DetailRow(
                    tr("सत्यापन", "Verification"),
                    if (record.pinVerified) tr("✓ PIN सत्यापित", "✓ PIN Verified") else tr("मैनुअल", "Manual"),
                )
                if (record.remarks.isNotBlank()) DetailRow(tr("टिप्पणी", "Remarks"), record.remarks)
                DetailRow(tr("रसीद कोड", "Receipt Code"), record.receiptCode, mono = true)

                if (sigFile != null) {
                    Text(tr("हस्ताक्षर:", "Signature:"), style = MaterialTheme.typography.labelMedium, color = fs.textMuted)
                    AsyncMbImage(file = sigFile, contentDescription = "Signature", height = 110.dp, whiteBg = true)
                }
                if (photoFile != null) {
                    Text(tr("फ़ोटो प्रमाण:", "Photo proof:"), style = MaterialTheme.typography.labelMedium, color = fs.textMuted)
                    AsyncMbImage(file = photoFile, contentDescription = "Photo", height = 180.dp)
                }

                HorizontalDivider(color = fs.cardBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { shareWhatsAppReceipt(ctx, record, lang) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(tr("📤 रसीद शेयर", "📤 Share"))
                    }
                    OutlinedButton(
                        onClick = onOpenTimeline,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(tr("📜 MB इतिहास", "📜 History"))
                    }
                }

                if (isCurrentlyGiven) {
                    Button(
                        onClick = onQuickReturn,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = fs.success,
                            contentColor = androidx.compose.ui.graphics.Color.White,
                        ),
                    ) {
                        Text(tr("↩ इस MB को वापस प्राप्त करें", "↩ Mark MB Returned"))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = onEdit) {
                        Text(tr("✏ संपादित करें (PIN)", "✏ Edit (PIN)"), color = fs.accent)
                    }
                    TextButton(onClick = { askDelete = true }) {
                        Text(tr("🗑 हटाएँ (PIN)", "🗑 Delete (PIN)"), color = fs.danger)
                    }
                }
            }
        }
    }

    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text(tr("प्रविष्टि हटाएँ?", "Delete Entry?")) },
            text = {
                Text(
                    tr(
                        "MB ${record.mbNumber} की यह प्रविष्टि व इसके हस्ताक्षर/फ़ोटो स्थायी रूप से हट जाएँगे।",
                        "This handover record and its signature/photo will be permanently deleted.",
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        askDelete = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = fs.danger),
                ) {
                    Text(tr("हटाएँ", "Delete"))
                }
            },
            dismissButton = {
                TextButton(onClick = { askDelete = false }) { Text(tr("रद्द करें", "Cancel")) }
            },
        )
    }
}

@Composable
fun MbTimelineDialog(
    mbNumber: String,
    mbState: MbState,
    onDismiss: () -> Unit,
    onSelectRecord: (MbRecord) -> Unit,
    onQuickHandover: (MbAction) -> Unit,
) {
    val fs = LocalFsColors.current
    val book = remember(mbNumber, mbState.books) { mbState.findBook(mbNumber) }
    val timeline = remember(mbNumber, mbState.records) { mbState.timelineForMb(mbNumber) }
    val latest = timeline.firstOrNull()
    val isOut = latest?.action == MbAction.ISSUE

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = fs.dialogBg,
            border = BorderStroke(1.dp, fs.cardBorder),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "📒 MB $mbNumber",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = fs.textPrimary,
                        )
                        if (!book?.workName.isNullOrBlank()) {
                            Text(book!!.workName, style = MaterialTheme.typography.bodySmall, color = fs.textMuted)
                        }
                        if (!book?.officeIssueDate.isNullOrBlank()) {
                            Text(
                                text = tr("कार्यालय से प्राप्ति: ${book!!.officeIssueDate}", "Office issued: ${book!!.officeIssueDate}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = fs.textMuted,
                            )
                        }
                    }
                    TextButton(onClick = onDismiss) { Text("✕", color = fs.textMuted) }
                }

                // Current status bar
                MorpheCard(
                    containerColor = if (isOut) fs.orangeBg else fs.successBg,
                    borderColor = if (isOut) fs.orange else fs.success,
                    padding = PaddingValues(12.dp),
                    cornerRadius = 14.dp,
                ) {
                    Text(
                        text = if (isOut) {
                            tr("वर्तमान स्थिति: ${latest!!.personName} के पास है", "Current status: With ${latest!!.personName}")
                        } else {
                            tr("वर्तमान स्थिति: आपके पास सुरक्षित है", "Current status: Currently with you")
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isOut) fs.orange else fs.success,
                    )
                }

                // Quick Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onQuickHandover(MbAction.ISSUE) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = fs.orange),
                    ) {
                        Text(tr("↗ किसी को दें", "↗ Give MB"))
                    }
                    Button(
                        onClick = { onQuickHandover(MbAction.RETURN) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = fs.success),
                    ) {
                        Text(tr("↩ वापस लें", "↩ Return MB"))
                    }
                }

                Text(
                    text = tr("पूरा लेन-देन इतिहास (${timeline.size})", "Complete History (${timeline.size})"),
                    style = MaterialTheme.typography.titleSmall,
                    color = fs.textPrimary,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (timeline.isEmpty()) {
                        Text(
                            text = tr("इस MB का अभी कोई लेन-देन नहीं हुआ है।", "No handovers recorded for this MB yet."),
                            style = MaterialTheme.typography.bodySmall,
                            color = fs.textMuted,
                        )
                    } else {
                        for (rec in timeline) {
                            MbRecordCard(
                                record = rec,
                                hidePersonName = false,
                                isCurrentlyGiven = rec.id in mbState.stats.currentlyGivenRecordIds,
                                onClick = { onSelectRecord(rec) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, mono: Boolean = false) {
    val fs = LocalFsColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = fs.textMuted)
        Spacer(Modifier.height(1.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.Medium,
            color = fs.textPrimary,
        )
    }
}
