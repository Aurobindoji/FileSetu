package app.filesetu.ui.mb

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.filesetu.core.AppContainer
import app.filesetu.core.LocalLang
import app.filesetu.core.rememberDeviceAuthGuard
import app.filesetu.core.tr
import app.filesetu.core.trFor
import app.filesetu.mb.MbAction
import app.filesetu.mb.MbBook
import app.filesetu.mb.MbCrypto
import app.filesetu.mb.MbExporter
import app.filesetu.mb.MbRecord
import app.filesetu.mb.MbState
import app.filesetu.mb.PersonProfile
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.MorpheCard
import app.filesetu.theme.MorphePillButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ManageBooksDialog(
    mbState: MbState,
    onDismiss: () -> Unit,
) {
    val fs = LocalFsColors.current
    val lang = LocalLang.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableIntStateOf(0) } // 0 = Bulk, 1 = Single, 2 = Edit/Delete List
    var bulkText by remember { mutableStateOf("") }
    var bulkDate by remember { mutableStateOf("") }

    var singleMb by remember { mutableStateOf("") }
    var singleWork by remember { mutableStateOf("") }
    var singleDate by remember { mutableStateOf("") }
    var singlePages by remember { mutableStateOf("") }

    var editingBook by remember { mutableStateOf<MbBook?>(null) }
    var deletingBook by remember { mutableStateOf<MbBook?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 20.dp),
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
                    Text(
                        text = tr("📒 कार्यालय MB प्रबंधन", "📒 Manage Office MBs"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = fs.textPrimary,
                    )
                    TextButton(onClick = onDismiss) { Text("✕", color = fs.textMuted) }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MorphePillButton(
                        text = tr("थोक जोड़ें", "Bulk Add"),
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        modifier = Modifier.weight(1f),
                        height = 38.dp,
                    )
                    MorphePillButton(
                        text = tr("एक MB", "Single"),
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        modifier = Modifier.weight(1f),
                        height = 38.dp,
                    )
                    MorphePillButton(
                        text = tr("सूची (${mbState.books.size})", "List (${mbState.books.size})"),
                        selected = mode == 2,
                        onClick = { mode = 2 },
                        modifier = Modifier.weight(1f),
                        height = 38.dp,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (mode) {
                        0 -> {
                            Text(
                                text = tr(
                                    "कॉमा से अलग करके (101, 102, 103) या हर लाइन में 'MB संख्या - कार्य' लिखें:",
                                    "Enter comma-separated (101, 102, 103) or one per line as 'MB No - Work':",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = fs.textMuted,
                            )
                            OutlinedTextField(
                                value = bulkText,
                                onValueChange = { bulkText = it },
                                label = { Text(tr("MB संख्याएँ", "MB Numbers")) },
                                minLines = 4,
                                maxLines = 8,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = bulkDate,
                                onValueChange = { bulkDate = it },
                                label = { Text(tr("कार्यालय से प्राप्ति तिथि (वैकल्पिक)", "Office Issue Date (optional)")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = {
                                    scope.launch {
                                        val added = AppContainer.mb.addBulkBooks(bulkText, bulkDate)
                                        if (added > 0) {
                                            bulkText = ""
                                            Toast.makeText(
                                                ctx,
                                                trFor(lang, "$added नई MB जोड़ी गईं", "Added $added MB(s)"),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        } else {
                                            Toast.makeText(
                                                ctx,
                                                trFor(lang, "कोई नई MB नहीं मिली (शायद पहले से मौजूद हैं)", "No new MBs added (may already exist)"),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                },
                                enabled = bulkText.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text(tr("+ सभी MB जोड़ें", "+ Add All MBs"))
                            }
                        }

                        1 -> {
                            OutlinedTextField(
                                value = singleMb,
                                onValueChange = { singleMb = it },
                                label = { Text(tr("MB संख्या *", "MB Number *")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = singleWork,
                                onValueChange = { singleWork = it },
                                label = { Text(tr("कार्य का नाम (वैकल्पिक)", "Work Name (optional)")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = singleDate,
                                    onValueChange = { singleDate = it },
                                    label = { Text(tr("प्राप्ति तिथि", "Issue Date")) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = singlePages,
                                    onValueChange = { singlePages = it },
                                    label = { Text(tr("कुल पृष्ठ", "Pages")) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        val ok = AppContainer.mb.upsertBook(singleMb, singleWork, singleDate, singlePages)
                                        if (ok) {
                                            singleMb = ""; singleWork = ""; singleDate = ""; singlePages = ""
                                            Toast.makeText(ctx, trFor(lang, "MB सेव हो गई", "MB saved"), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                enabled = singleMb.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text(tr("✓ MB सेव करें", "✓ Save MB"))
                            }
                        }

                        else -> {
                            if (mbState.books.isEmpty()) {
                                Text(tr("अभी कोई MB नहीं जोड़ी गई है।", "No MBs added yet."), color = fs.textMuted)
                            } else {
                                for (b in mbState.books) {
                                    MorpheCard(padding = PaddingValues(12.dp), cornerRadius = 14.dp) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "MB ${b.mbNumber}",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = fs.textPrimary,
                                                )
                                                if (b.workName.isNotBlank()) {
                                                    Text(b.workName, style = MaterialTheme.typography.bodySmall, color = fs.textMuted)
                                                }
                                            }
                                            Row {
                                                TextButton(onClick = { editingBook = b }) {
                                                    Text(tr("संपादित", "Edit"), color = fs.accent)
                                                }
                                                TextButton(onClick = { deletingBook = b }) {
                                                    Text(tr("हटाएँ", "Del"), color = fs.danger)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingBook?.let { b ->
        var eNum by remember(b) { mutableStateOf(b.mbNumber) }
        var eWork by remember(b) { mutableStateOf(b.workName) }
        var eDate by remember(b) { mutableStateOf(b.officeIssueDate) }
        var ePages by remember(b) { mutableStateOf(b.totalPages) }
        AlertDialog(
            onDismissRequest = { editingBook = null },
            title = { Text(tr("MB संपादित करें", "Edit MB")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(eNum, { eNum = it }, label = { Text(tr("MB संख्या *", "MB Number *")) }, singleLine = true)
                    OutlinedTextField(eWork, { eWork = it }, label = { Text(tr("कार्य", "Work")) }, singleLine = true)
                    OutlinedTextField(eDate, { eDate = it }, label = { Text(tr("तिथि", "Office Date")) }, singleLine = true)
                    OutlinedTextField(ePages, { ePages = it }, label = { Text(tr("पृष्ठ", "Pages")) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val ok = AppContainer.mb.updateBook(b.mbNumber, eNum, eWork, eDate, ePages)
                        if (!ok) {
                            Toast.makeText(
                                ctx,
                                trFor(lang, "यह MB संख्या पहले से मौजूद है!", "That MB number already exists!"),
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            editingBook = null
                        }
                    }
                }) { Text(tr("सेव करें", "Save")) }
            },
            dismissButton = { TextButton(onClick = { editingBook = null }) { Text(tr("रद्द", "Cancel")) } },
        )
    }

    deletingBook?.let { b ->
        var wipeHistory by remember(b) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { deletingBook = null },
            title = { Text(tr("MB ${b.mbNumber} हटाएँ?", "Delete MB ${b.mbNumber}?")) },
            text = {
                Column {
                    Text(tr("यह MB आपकी सूची से हट जाएगी।", "This MB will be removed from your book list."))
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = wipeHistory, onCheckedChange = { wipeHistory = it })
                        Text(tr("इस MB का सारा लेन-देन इतिहास भी हटाएँ", "Also delete all handover history for this MB"))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            AppContainer.mb.deleteBook(b.mbNumber, wipeHistory)
                            deletingBook = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = fs.danger),
                ) { Text(tr("हटाएँ", "Delete")) }
            },
            dismissButton = { TextButton(onClick = { deletingBook = null }) { Text(tr("रद्द", "Cancel")) } },
        )
    }
}

@Composable
fun ManagePersonsDialog(
    mbState: MbState,
    onDismiss: () -> Unit,
) {
    val fs = LocalFsColors.current
    val lang = LocalLang.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val deviceAuth = rememberDeviceAuthGuard()

    var newName by remember { mutableStateOf("") }
    var newDesig by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }

    var editingPerson by remember { mutableStateOf<PersonProfile?>(null) }
    var deletingPerson by remember { mutableStateOf<PersonProfile?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 20.dp),
            shape = RoundedCornerShape(24.dp),
            color = fs.dialogBg,
            border = BorderStroke(1.dp, fs.cardBorder),
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = tr("👤 व्यक्ति व PIN प्रबंधन", "👤 Manage Persons & PINs"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = fs.textPrimary,
                    )
                    TextButton(onClick = onDismiss) { Text("✕", color = fs.textMuted) }
                }

                // Add new person form
                MorpheCard(padding = PaddingValues(12.dp), cornerRadius = 16.dp) {
                    Text(tr("नया व्यक्ति जोड़ें", "Add New Person"), style = MaterialTheme.typography.titleSmall, color = fs.accent)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(tr("नाम *", "Name *")) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newDesig,
                            onValueChange = { newDesig = it },
                            label = { Text(tr("पदनाम", "Designation")) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = newPhone,
                            onValueChange = { newPhone = it },
                            label = { Text(tr("फ़ोन", "Phone")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { raw -> MbCrypto.filterPinInput(raw)?.let { newPin = it } },
                        label = { Text(tr("4-अंकीय PIN (वैकल्पिक)", "4-Digit PIN (optional)")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            if (newPin.isNotEmpty() && newPin.length != 4) {
                                Toast.makeText(
                                    ctx,
                                    trFor(lang, "PIN पूरा 4 अंकों का होना चाहिए (या खाली छोड़ें)", "PIN must be 4 digits (or leave empty)"),
                                    Toast.LENGTH_SHORT,
                                ).show()
                                return@Button
                            }
                            scope.launch {
                                val ok = AppContainer.mb.upsertPerson(
                                    name = newName,
                                    designation = newDesig,
                                    phone = newPhone,
                                    newPin = newPin.takeIf { it.length == 4 },
                                )
                                if (ok) {
                                    newName = ""; newDesig = ""; newPhone = ""; newPin = ""
                                    Toast.makeText(ctx, trFor(lang, "व्यक्ति सेव हो गया", "Person saved"), Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = newName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(tr("+ व्यक्ति जोड़ें", "+ Add Person"))
                    }
                }

                Text(
                    text = tr("पंजीकृत व्यक्ति (${mbState.persons.size})", "Registered Persons (${mbState.persons.size})"),
                    style = MaterialTheme.typography.titleSmall,
                    color = fs.textPrimary,
                )

                for (p in mbState.persons) {
                    MorpheCard(padding = PaddingValues(12.dp), cornerRadius = 14.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = fs.textPrimary)
                                val sub = listOf(p.designation, p.phone).filter { it.isNotBlank() }.joinToString(" · ")
                                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = fs.textMuted)
                                Text(
                                    text = if (p.hasPin) tr("✓ PIN सेट है", "✓ PIN set") else tr("PIN सेट नहीं", "No PIN"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (p.hasPin) fs.success else fs.textMuted,
                                )
                            }
                            Row {
                                TextButton(onClick = { editingPerson = p }) {
                                    Text(tr("संपादित", "Edit"), color = fs.accent)
                                }
                                TextButton(onClick = { deletingPerson = p }) {
                                    Text(tr("हटाएँ", "Del"), color = fs.danger)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingPerson?.let { p ->
        var eName by remember(p) { mutableStateOf(p.name) }
        var eDesig by remember(p) { mutableStateOf(p.designation) }
        var ePhone by remember(p) { mutableStateOf(p.phone) }
        var eNewPin by remember(p) { mutableStateOf("") }
        var clearPin by remember(p) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { editingPerson = null },
            title = { Text(tr("व्यक्ति संपादित करें", "Edit Person")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(eName, { eName = it }, label = { Text(tr("नाम *", "Name *")) }, singleLine = true)
                    OutlinedTextField(eDesig, { eDesig = it }, label = { Text(tr("पदनाम", "Designation")) }, singleLine = true)
                    OutlinedTextField(ePhone, { ePhone = it }, label = { Text(tr("फ़ोन", "Phone")) }, singleLine = true)
                    OutlinedTextField(
                        value = eNewPin,
                        onValueChange = { raw ->
                            MbCrypto.filterPinInput(raw)?.let {
                                eNewPin = it
                                clearPin = false
                            }
                        },
                        label = { Text(tr("नया 4-अंकीय PIN (बदलने के लिए)", "New 4-Digit PIN (optional)")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    )
                    if (p.hasPin) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = clearPin, onCheckedChange = { clearPin = it; if (it) eNewPin = "" })
                            Text(tr("🔒 पुराना PIN हटाएँ / रीसेट (फ़ोन PIN आवश्यक)", "🔒 Reset / clear PIN (phone PIN required)"))
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (eNewPin.isNotEmpty() && eNewPin.length != 4) {
                        Toast.makeText(
                            ctx,
                            trFor(lang, "नया PIN पूरा 4 अंकों का होना चाहिए", "New PIN must be 4 digits"),
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@Button
                    }
                    val doSave: () -> Unit = {
                        scope.launch {
                            val ok = AppContainer.mb.updatePerson(
                                oldName = p.name,
                                newName = eName,
                                designation = eDesig,
                                phone = ePhone,
                                newPin = eNewPin.takeIf { it.length == 4 },
                                clearPin = clearPin,
                            )
                            if (!ok) {
                                Toast.makeText(ctx, trFor(lang, "यह नाम पहले से मौजूद है!", "That person name already exists!"), Toast.LENGTH_SHORT).show()
                            } else {
                                if (clearPin || eNewPin.length == 4) {
                                    Toast.makeText(
                                        ctx,
                                        trFor(
                                            lang,
                                            if (clearPin) "✓ PIN रीसेट हो गया" else "✓ PIN अपडेट हो गया",
                                            if (clearPin) "✓ PIN reset" else "✓ PIN updated",
                                        ),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                                editingPerson = null
                            }
                        }
                    }
                    val isChangingOrResettingPin = clearPin || (p.hasPin && eNewPin.length == 4)
                    if (isChangingOrResettingPin) {
                        deviceAuth(
                            trFor(lang, "PIN रीसेट / बदलने की अनुमति", "Authorize PIN Reset / Change"),
                            trFor(
                                lang,
                                "${p.name} का PIN रीसेट करने के लिए अपने फ़ोन का PIN दर्ज करें",
                                "Enter your phone PIN to reset or change ${p.name}'s PIN",
                            ),
                            doSave,
                        )
                    } else {
                        doSave()
                    }
                }) { Text(tr("सेव करें", "Save")) }
            },
            dismissButton = { TextButton(onClick = { editingPerson = null }) { Text(tr("रद्द", "Cancel")) } },
        )
    }

    deletingPerson?.let { p ->
        AlertDialog(
            onDismissRequest = { deletingPerson = null },
            title = { Text(tr("${p.name} को हटाएँ?", "Delete ${p.name}?")) },
            text = { Text(tr("प्रोफ़ाइल व PIN हट जाएगा, पर पुराना लेन-देन इतिहास सुरक्षित रहेगा।", "Profile & PIN will be removed; past handover records remain intact.")) },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            AppContainer.mb.deletePerson(p.name)
                            deletingPerson = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = fs.danger),
                ) { Text(tr("हटाएँ", "Delete")) }
            },
            dismissButton = { TextButton(onClick = { deletingPerson = null }) { Text(tr("रद्द", "Cancel")) } },
        )
    }
}

@Composable
fun EditRecordDialog(
    record: MbRecord,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var mbNum by remember(record) { mutableStateOf(record.mbNumber) }
    var work by remember(record) { mutableStateOf(record.workName) }
    var action by remember(record) { mutableStateOf(record.action) }
    var person by remember(record) { mutableStateOf(record.personName) }
    var desig by remember(record) { mutableStateOf(record.designation) }
    var phone by remember(record) { mutableStateOf(record.phone) }
    var remarks by remember(record) { mutableStateOf(record.remarks) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("प्रविष्टि संपादित करें", "Edit Handover Record")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MorphePillButton(
                        text = tr("मैंने दी", "Given"),
                        selected = action == MbAction.ISSUE,
                        onClick = { action = MbAction.ISSUE },
                        modifier = Modifier.weight(1f),
                        height = 38.dp,
                    )
                    MorphePillButton(
                        text = tr("वापस मिली", "Returned"),
                        selected = action == MbAction.RETURN,
                        onClick = { action = MbAction.RETURN },
                        modifier = Modifier.weight(1f),
                        height = 38.dp,
                    )
                }
                OutlinedTextField(mbNum, { mbNum = it }, label = { Text(tr("MB संख्या *", "MB Number *")) }, singleLine = true)
                OutlinedTextField(work, { work = it }, label = { Text(tr("कार्य", "Work")) }, singleLine = true)
                OutlinedTextField(person, { person = it }, label = { Text(tr("व्यक्ति *", "Person *")) }, singleLine = true)
                OutlinedTextField(desig, { desig = it }, label = { Text(tr("पदनाम", "Designation")) }, singleLine = true)
                OutlinedTextField(phone, { phone = it }, label = { Text(tr("फ़ोन", "Phone")) }, singleLine = true)
                OutlinedTextField(remarks, { remarks = it }, label = { Text(tr("टिप्पणी", "Remarks")) }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        val ok = AppContainer.mb.updateRecord(
                            record.id, mbNum, work, action, person, desig, phone, remarks,
                        )
                        if (ok) onSaved()
                    }
                },
                enabled = mbNum.isNotBlank() && person.isNotBlank(),
            ) { Text(tr("सेव करें", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("रद्द", "Cancel")) } },
    )
}

/**
 * In-app MB Export & Backup Dialog — share Excel CSV, Printable HTML Report (with embedded signatures/photos),
 * or Export/Restore a JSON Backup directly on the phone without needing a PC!
 */
@Composable
fun MbExportBackupDialog(
    mbState: MbState,
    onDismiss: () -> Unit,
) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val lang = LocalLang.current
    val scope = rememberCoroutineScope()

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = runCatching {
                val raw = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Cannot read file")
                }
                AppContainer.mb.importBackupJson(raw)
            }
            res.onSuccess { r ->
                Toast.makeText(
                    ctx,
                    trFor(
                        lang,
                        "✓ बैकअप रीस्टोर हुआ: ${r.addedBooks} MB, ${r.addedPersons} व्यक्ति, ${r.addedRecords} प्रविष्टियाँ जुड़ीं",
                        "✓ Restored: +${r.addedBooks} MBs, +${r.addedPersons} persons, +${r.addedRecords} records",
                    ),
                    Toast.LENGTH_LONG,
                ).show()
                onDismiss()
            }.onFailure {
                Toast.makeText(
                    ctx,
                    trFor(lang, "❌ अमान्य बैकअप फ़ाइल", "❌ Invalid backup JSON file"),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun shareBytes(fileName: String, mime: String, bytes: ByteArray) {
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                MbExporter.writeShareableExport(ctx, fileName, bytes)
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { ctx.startActivity(Intent.createChooser(intent, fileName)) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("📦 एक्सपोर्ट व बैकअप", "📦 Export & Backup")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = tr(
                        "फ़ोन से सीधे Excel, प्रिंट रिपोर्ट या सुरक्षित JSON बैकअप शेयर/रीस्टोर करें:",
                        "Share Excel CSV, Printable Report, or Export/Restore a JSON backup right from your phone:",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = fs.textMuted,
                )
                Button(
                    onClick = {
                        val bytes = MbExporter.buildCsvBytes(mbState, lang)
                        shareBytes("FileSetu_MB_Register.csv", "text/csv", bytes)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(tr("📊 Excel (CSV) शेयर करें", "📊 Share Excel (CSV)"))
                }
                Button(
                    onClick = {
                        scope.launch {
                            val html = withContext(Dispatchers.IO) {
                                MbExporter.buildPrintableHtml(
                                    state = mbState,
                                    lang = lang,
                                    embedImages = true,
                                    mbDir = AppContainer.mb.mbDir(),
                                )
                            }
                            shareBytes("FileSetu_MB_Report.html", "text/html", html.toByteArray(Charsets.UTF_8))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(tr("🖨 प्रिंट रिपोर्ट (हस्ताक्षर व फ़ोटो सहित)", "🖨 Share Printable Report (with photos)"))
                }
                HorizontalDivider(color = fs.cardBorder)
                OutlinedButton(
                    onClick = {
                        val json = MbExporter.buildBackupJson(mbState)
                        shareBytes("FileSetu_MB_Backup.json", "application/json", json.toByteArray(Charsets.UTF_8))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(tr("💾 JSON बैकअप एक्सपोर्ट करें", "💾 Export JSON Backup"))
                }
                OutlinedButton(
                    onClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(tr("📥 JSON बैकअप रीस्टोर / मर्ज करें", "📥 Restore / Merge JSON Backup"))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr("बंद करें", "Close")) }
        },
    )
}
