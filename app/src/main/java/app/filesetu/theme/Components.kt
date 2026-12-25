package app.filesetu.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.filesetu.core.tr
import app.filesetu.mb.MbCrypto

// The building blocks of every screen.

@Composable
fun FsCard(
    modifier: Modifier = Modifier,
    tone: Tone? = null,
    borderWidth: Dp = 1.dp,
    padding: Dp = 14.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val fs = LocalFsColors.current
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = modifier.fillMaxWidth().clip(shape).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = tone?.bg ?: fs.card,
        border = BorderStroke(borderWidth, tone?.border ?: fs.cardBorder),
    ) {
        Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

/** One of several choices; the chosen one gets rounder and coloured. */
@Composable
fun FsPill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, tone: Tone = LocalFsColors.current.accent) {
    val fs = LocalFsColors.current
    val radius by animateDpAsState(if (selected) 26.dp else 14.dp, label = "radius")
    val bg by animateColorAsState(if (selected) tone.bg else fs.card, label = "bg")
    val shape = RoundedCornerShape(radius)
    Surface(
        modifier = modifier.heightIn(min = 44.dp).clip(shape).selectable(selected, role = Role.Tab, onClick = onClick),
        shape = shape,
        color = bg,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) tone.fg else fs.cardBorder),
    ) {
        Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
            Text(
                text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) tone.fg else fs.text,
            )
        }
    }
}

@Composable
fun FsSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    FsCard(Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Title(title)
                Hint(subtitle)
            }
            Switch(checked, onCheckedChange = null)
        }
    }
}

@Composable
fun FsCheck(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(checked, onCheckedChange = null)
        Hint(text)
    }
}

@Composable
fun FsBadge(text: String, tone: Tone) {
    Surface(shape = RoundedCornerShape(99.dp), color = tone.bg, border = BorderStroke(1.dp, tone.border)) {
        Text(
            text, Modifier.padding(horizontal = 9.dp, vertical = 2.dp), color = tone.fg, maxLines = 1,
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun Title(text: String, color: Color = LocalFsColors.current.text, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleSmall) =
    Text(text, modifier, color = color, style = style)

@Composable
fun Hint(text: String, color: Color = LocalFsColors.current.muted, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, style = MaterialTheme.typography.bodySmall)

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Title(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (action != null) FsLink(action, onClick = onAction)
    }
}

/** A coloured, full button. */
@Composable
fun FsButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    color: Color = LocalFsColors.current.accent.fg,
) {
    // White or black, whichever can be read on it.
    val on = if (0.299f * color.red + 0.587f * color.green + 0.114f * color.blue > 0.55f) Color(0xFF10140F) else Color.White
    Button(
        onClick, modifier.heightIn(min = 46.dp), enabled = enabled, shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = on),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }
}

/** The quieter button next to it. */
@Composable
fun FsOutlined(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    color: Color = LocalFsColors.current.accent.fg,
) {
    OutlinedButton(
        onClick, modifier.heightIn(min = 44.dp), enabled = enabled, shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }
}

@Composable
fun FsLink(text: String, color: Color = LocalFsColors.current.accent.fg, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TextButton(onClick, modifier, contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)) {
        Text(text, color = color, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun FsProgress(fraction: Float?, tone: Tone = LocalFsColors.current.info, modifier: Modifier = Modifier) {
    val m = modifier.fillMaxWidth().padding(vertical = 4.dp)
    if (fraction == null) LinearProgressIndicator(m, color = tone.fg)
    else LinearProgressIndicator({ fraction.coerceIn(0f, 1f) }, m, color = tone.fg)
}

@Composable
fun FsField(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text, lines: Int = 1,
) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), singleLine = lines == 1, minLines = lines, maxLines = maxOf(lines, 1) * 2,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), shape = RoundedCornerShape(14.dp),
    )
}

/** Four digits, not shown. Digits typed in another script are accepted. */
@Composable
fun FsPinField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value, { MbCrypto.pinInput(it)?.let(onChange) }, modifier.fillMaxWidth(), singleLine = true,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), shape = RoundedCornerShape(14.dp),
    )
}

/** A large dialog: a fixed title, a part that scrolls, and buttons that are always visible. */
@Composable
fun FsDialog(
    title: String, onClose: () -> Unit, subtitle: String = "",
    footer: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    val fs = LocalFsColors.current
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth().imePadding().padding(horizontal = 12.dp, vertical = 20.dp),
            shape = RoundedCornerShape(24.dp), color = fs.dialog, border = BorderStroke(1.dp, fs.cardBorder),
        ) {
            Column {
                Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Title(title, style = MaterialTheme.typography.titleMedium)
                        if (subtitle.isNotBlank()) Hint(subtitle)
                    }
                    FsLink(tr("बंद करें", "Close"), onClick = onClose)
                }
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
                )
                if (footer != null) Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), content = footer,
                )
            }
        }
    }
}

/** A short question or message. Without [cancel] there is only one button. */
@Composable
fun FsAsk(
    title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
    cancel: String? = tr("रद्द करें", "Cancel"), onCancel: () -> Unit = onDismiss,
    color: Color = LocalFsColors.current.accent.fg, extra: @Composable ColumnScope.() -> Unit = {},
) {
    val fs = LocalFsColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = fs.dialog,
        title = { Title(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (text.isNotEmpty()) Text(text, color = fs.text, style = MaterialTheme.typography.bodyMedium)
                extra()
            }
        },
        confirmButton = { FsButton(confirm, onConfirm, color = color) },
        dismissButton = if (cancel == null) null else ({ FsLink(cancel, fs.muted, onClick = onCancel) }),
    )
}

/** Buttons side by side, equally wide. */
@Composable
fun Buttons(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
