package app.filesetu.ui.mb

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.filesetu.core.Formatters
import app.filesetu.core.tr
import app.filesetu.mb.MbAction
import app.filesetu.mb.MbBook
import app.filesetu.mb.MbRecord
import app.filesetu.mb.MbStats
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.MorpheBadge
import app.filesetu.theme.MorpheCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class SuggestionKind { BOOK, PERSON, GENERIC }

data class SuggestionItem(
    val value: String,
    val subtitle: String = "",
    val badge: String = "",
    val kind: SuggestionKind = SuggestionKind.GENERIC,
)

/**
 * Gboard-safe inline autocomplete text field:
 * - Clears IME composing spans (`composition = null`) & places cursor at end on tap
 * - Guards against Gboard delayed composing flush for 350ms after selection
 */
@Composable
fun AutocompleteField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    suggestions: List<SuggestionItem>,
    onSelect: (SuggestionItem) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val fs = LocalFsColors.current
    val focusManager = LocalFocusManager.current
    var tfv by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    var focused by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var suppressImeUntil by remember { mutableLongStateOf(0L) }

    if (tfv.text != value && System.currentTimeMillis() >= suppressImeUntil) {
        tfv = TextFieldValue(value, TextRange(value.length))
    }

    val query = value.trim().lowercase()
    val filtered = remember(suggestions, query) {
        if (query.isEmpty()) suggestions.take(8)
        else suggestions.filter {
            it.value.lowercase().contains(query) || it.subtitle.lowercase().contains(query)
        }.take(8)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = tfv,
            onValueChange = { incoming ->
                if (System.currentTimeMillis() < suppressImeUntil && incoming.text != tfv.text) {
                    return@OutlinedTextField
                }
                tfv = incoming
                if (incoming.text != value) {
                    onValueChange(incoming.text)
                }
                expanded = true
            },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            placeholder = if (placeholder.isNotEmpty()) {
                { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(14.dp),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (value.isNotEmpty()) {
                        Text(
                            text = "✕",
                            color = fs.textMuted,
                            modifier = Modifier
                                .clickable {
                                    suppressImeUntil = System.currentTimeMillis() + 250L
                                    tfv = TextFieldValue("", TextRange.Zero)
                                    onValueChange("")
                                    expanded = false
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    if (suggestions.isNotEmpty()) {
                        Text(
                            text = if (expanded && focused) "▴" else "▾",
                            color = fs.textMuted,
                            modifier = Modifier
                                .clickable { expanded = !expanded }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { st ->
                    focused = st.isFocused
                    if (st.isFocused && suggestions.isNotEmpty() && System.currentTimeMillis() >= suppressImeUntil) {
                        expanded = true
                    } else if (!st.isFocused) {
                        expanded = false
                    }
                },
        )

        if (expanded && filtered.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .heightIn(max = 200.dp),
                shape = RoundedCornerShape(14.dp),
                color = fs.dialogBg,
                border = BorderStroke(1.dp, fs.accentBorder),
                shadowElevation = 6.dp,
            ) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    filtered.forEachIndexed { idx, item ->
                        if (idx > 0) HorizontalDivider(color = fs.cardBorder.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    suppressImeUntil = System.currentTimeMillis() + 350L
                                    tfv = TextFieldValue(
                                        text = item.value,
                                        selection = TextRange(item.value.length),
                                        composition = null,
                                    )
                                    expanded = false
                                    focusManager.clearFocus()
                                    onSelect(item)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fs.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.subtitle.isNotBlank()) {
                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = fs.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (item.badge.isNotBlank()) {
                                MorpheBadge(
                                    text = item.badge,
                                    textColor = fs.accent,
                                    bgColor = fs.accentContainer,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BlinkingAlertBanner(
    text: String,
    isCritical: Boolean,
    modifier: Modifier = Modifier,
) {
    val fs = LocalFsColors.current
    val pulse by rememberInfiniteTransition(label = "dupAlert").animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(480), RepeatMode.Reverse),
        label = "dupAlpha",
    )
    val bg = if (isCritical) fs.dangerBg else fs.warningBg
    val border = (if (isCritical) fs.dangerBorder else fs.warningBorder).copy(alpha = pulse)
    val fg = if (isCritical) fs.danger else fs.warning

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = bg.copy(alpha = 0.72f + 0.25f * pulse),
        border = BorderStroke(2.dp, border),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
fun MbStatsRow(
    stats: MbStats,
    activeFilter: Int,
    personMode: Boolean,
    onSelectFilter: (Int) -> Unit,
) {
    val fs = LocalFsColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatCard(
            count = stats.totalBooks,
            label = tr("मेरी MB", "My MB"),
            accent = fs.info,
            selected = !personMode && activeFilter == 0,
            onClick = { onSelectFilter(0) },
            modifier = Modifier.weight(1f),
        )
        StatCard(
            count = stats.givenOutCount,
            label = tr("दी गई (बाहर)", "Given Out"),
            accent = fs.orange,
            selected = !personMode && activeFilter == 1,
            onClick = { onSelectFilter(1) },
            modifier = Modifier.weight(1f),
        )
        StatCard(
            count = stats.withMeCount,
            label = tr("मेरे पास", "With Me"),
            accent = fs.success,
            selected = !personMode && activeFilter == 2,
            onClick = { onSelectFilter(2) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatCard(
    count: Int,
    label: String,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fs = LocalFsColors.current
    MorpheCard(
        modifier = modifier,
        containerColor = if (selected) accent.copy(alpha = 0.16f) else fs.cardBg,
        borderColor = if (selected) accent else fs.cardBorder,
        borderWidth = if (selected) 1.5.dp else 1.dp,
        cornerRadius = 16.dp,
        padding = PaddingValues(vertical = 10.dp, horizontal = 8.dp),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fs.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun MbPersonHeaderCard(
    personName: String,
    designation: String,
    phone: String,
    currentlyHoldingCount: Int,
    totalHandovers: Int,
    onClear: () -> Unit,
) {
    val fs = LocalFsColors.current
    MorpheCard(
        containerColor = fs.accentContainer,
        borderColor = fs.accentBorder,
        borderWidth = 1.4.dp,
        padding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "👤 $personName",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = fs.textPrimary,
                )
                val meta = listOf(designation, phone).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = fs.textMuted)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = tr(
                        "अभी इनके पास: $currentlyHoldingCount MB · कुल लेन-देन: $totalHandovers",
                        "Currently holding: $currentlyHoldingCount MB · Total handovers: $totalHandovers",
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = fs.accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            TextButton(onClick = onClear) {
                Text(tr("हटाएँ", "Clear"), color = fs.textMuted)
            }
        }
    }
}

@Composable
fun MbBookCard(
    book: MbBook,
    latest: MbRecord?,
    onOpenTimeline: () -> Unit,
    onQuickAction: () -> Unit,
    onOpenPerson: ((String) -> Unit)? = null,
) {
    val fs = LocalFsColors.current
    val isOut = latest?.action == MbAction.ISSUE

    MorpheCard(
        padding = PaddingValues(14.dp),
        cornerRadius = 18.dp,
        onClick = onOpenTimeline,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "MB ${book.mbNumber}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = fs.textPrimary,
                    )
                    MorpheBadge(
                        text = if (isOut) tr("बाहर", "Given Out") else tr("मेरे पास", "With Me"),
                        textColor = if (isOut) fs.orange else fs.success,
                        bgColor = if (isOut) fs.orangeBg else fs.successBg,
                    )
                }
                if (book.workName.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = book.workName,
                        style = MaterialTheme.typography.bodySmall,
                        color = fs.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (latest != null) {
                    Spacer(Modifier.height(5.dp))
                    val line = if (isOut) {
                        tr(
                            "👤 ${latest.personName} के पास · ${Formatters.formatShortDateTime(latest.timestamp)}",
                            "👤 With ${latest.personName} · ${Formatters.formatShortDateTime(latest.timestamp)}",
                        )
                    } else {
                        tr(
                            "👤 ${latest.personName} से वापस · ${Formatters.formatShortDateTime(latest.timestamp)}",
                            "👤 Returned by ${latest.personName} · ${Formatters.formatShortDateTime(latest.timestamp)}",
                        )
                    }
                    Text(
                        text = line,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (onOpenPerson != null) fs.accent else fs.textMuted,
                        modifier = if (onOpenPerson != null) {
                            Modifier.clickable { onOpenPerson(latest.personName) }.padding(vertical = 2.dp)
                        } else Modifier,
                    )
                } else if (book.officeIssueDate.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tr("कार्यालय से: ${book.officeIssueDate}", "Office issued: ${book.officeIssueDate}"),
                        style = MaterialTheme.typography.labelSmall,
                        color = fs.textMuted,
                    )
                }
            }
            TextButton(onClick = onQuickAction) {
                Text(
                    text = if (isOut) tr("वापस लें", "Retrieve") else tr("दें", "Give"),
                    color = if (isOut) fs.success else fs.orange,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun MbRecordCard(
    record: MbRecord,
    hidePersonName: Boolean,
    isCurrentlyGiven: Boolean = true,
    onClick: () -> Unit,
    onQuickReturn: (() -> Unit)? = null,
) {
    val fs = LocalFsColors.current
    val isIss = record.action == MbAction.ISSUE
    val isClosedIssue = isIss && !isCurrentlyGiven

    MorpheCard(
        padding = PaddingValues(14.dp),
        cornerRadius = 18.dp,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = "MB ${record.mbNumber}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = fs.textPrimary,
                )
                val badgeText = when {
                    isIss && isCurrentlyGiven -> tr("अभी बाहर (दी गई)", "Holding Now")
                    isClosedIssue -> tr("दी गई थी (वापस)", "Given (Returned)")
                    else -> tr("वापस मिली", "Returned")
                }
                val badgeFg = when {
                    isIss && isCurrentlyGiven -> fs.orange
                    isClosedIssue -> fs.textMuted
                    else -> fs.success
                }
                val badgeBg = when {
                    isIss && isCurrentlyGiven -> fs.orangeBg
                    isClosedIssue -> fs.cardBorder.copy(alpha = 0.35f)
                    else -> fs.successBg
                }
                MorpheBadge(
                    text = badgeText,
                    textColor = badgeFg,
                    bgColor = badgeBg,
                )
            }
            Text(
                text = Formatters.formatShortDateTime(record.timestamp),
                style = MaterialTheme.typography.labelSmall,
                color = fs.textMuted,
            )
        }

        if (record.workName.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = record.workName,
                style = MaterialTheme.typography.bodySmall,
                color = fs.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (!hidePersonName) {
            Spacer(Modifier.height(4.dp))
            val who = buildString {
                append(record.personName)
                if (record.designation.isNotBlank()) append(" (${record.designation})")
            }
            Text(
                text = who,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = fs.textPrimary,
            )
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val proof = buildList {
                if (record.pinVerified) add(tr("✓ PIN", "✓ PIN"))
                if (record.signatureFile != null) add(tr("✍ हस्ताक्षर", "✍ Signed"))
                if (record.photoFile != null) add(tr("📷 फ़ोटो", "📷 Photo"))
            }.joinToString(" · ").ifBlank { record.receiptCode }

            Text(
                text = proof,
                style = MaterialTheme.typography.labelSmall,
                color = if (record.pinVerified) fs.success else fs.textMuted,
            )
            if (onQuickReturn != null) {
                TextButton(
                    onClick = onQuickReturn,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(tr("↩ वापस लें", "↩ Retrieve"), color = fs.success, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Decodes an MB image file off the main thread so scrolling and detail dialogs stay smooth.
 */
@Composable
fun AsyncMbImage(
    file: File?,
    contentDescription: String,
    height: Dp,
    whiteBg: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val bmp by produceState<Bitmap?>(initialValue = null, key1 = file?.absolutePath, key2 = file?.lastModified()) {
        value = if (file != null && file.exists()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, opts)
                    var sample = 1
                    while (maxOf(opts.outWidth, opts.outHeight) / sample > 900) sample *= 2
                    BitmapFactory.decodeFile(
                        file.absolutePath,
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    )
                }.getOrNull()
            }
        } else null
    }

    val loaded = bmp
    if (loaded != null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(12.dp))
                .background(if (whiteBg) Color.White else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = if (whiteBg) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(height),
            )
        }
    }
}
