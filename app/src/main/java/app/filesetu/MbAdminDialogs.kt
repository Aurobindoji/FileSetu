package app.filesetu

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Guards sensitive add/edit/delete operations behind the device's system Phone PIN / Screen Lock
 * (using KeyguardManager — strictly phone screen lock credential, no fingerprint prompt).
 */
@Composable
fun rememberPhonePinGuard(ctx: Context): (title: String, subtitle: String, onVerified: () -> Unit) -> Unit {
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val action = pendingAction
        pendingAction = null
        if (res.resultCode == Activity.RESULT_OK) {
            action?.invoke()
        } else {
            Toast.makeText(
                ctx,
                tr("फ़ोन PIN सत्यापन रद्द किया गया", "Phone PIN verification cancelled"),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    return remember(ctx) {
        { title: String, subtitle: String, onVerified: () -> Unit ->
            val km = ctx.getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION")
            val intent = if (km != null && km.isDeviceSecure) {
                km.createConfirmDeviceCredentialIntent(title, subtitle)
            } else null

            if (intent != null) {
                pendingAction = onVerified
                runCatching { launcher.launch(intent) }.onFailure {
                    pendingAction = null
                    Toast.makeText(ctx, tr("फ़ोन PIN स्क्रीन नहीं खुल सकी", "Could not open Phone PIN screen"), Toast.LENGTH_SHORT).show()
                }
            } else {
                // Device has no screen lock set — allow gracefully
                onVerified()
            }
        }
    }
}

/** Dialog to Add, Edit, Reset PIN, or Delete Persons — all mutations protected by Phone PIN. */
@Composable
fun ManagePersonsDialog(
    ctx: Context,
    personList: List<PersonProfile>,
    allRecords: List<MbRecord>,
    en: Boolean,
    requirePhonePin: (String, String, () -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    fun t(hi: String, enText: String) = if (en) enText else hi

    val combined = remember(personList, allRecords) { MbStore.personSuggestions(personList, allRecords) }

    var editingOldName by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var designation by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var resetExistingPin by remember { mutableStateOf(false) }
    var deleteConfirmName by remember { mutableStateOf<String?>(null) }

    fun resetForm() {
        editingOldName = null
        name = ""
        designation = ""
        phone = ""
        newPin = ""
        resetExistingPin = false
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
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF1565C0)).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        t("👥 व्यक्ति सूची (जोड़ें / एडिट / हटाएँ)", "👥 Manage Persons (Add / Edit / Delete)"),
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
                    Text(
                        if (editingOldName != null) t("व्यक्ति एडिट करें: $editingOldName", "Edit Person: $editingOldName")
                        else t("नया व्यक्ति जोड़ें", "Add New Person"),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Color(0xFF1565C0),
                    )

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(t("व्यक्ति का नाम *", "Person Name *")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = designation,
                            onValueChange = { designation = it },
                            label = { Text(t("पदनाम", "Designation")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text(t("मोबाइल", "Phone")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { v -> newPin = v.filter { it.isDigit() }.take(4) },
                        label = {
                            Text(
                                if (editingOldName != null) t("नया 4-अंकों का PIN (बदलना हो तो)", "New 4-Digit PIN (optional)")
                                else t("4-अंकों का PIN (वैकल्पिक)", "4-Digit PIN (optional)"),
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (editingOldName != null && newPin.isBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = resetExistingPin, onCheckedChange = { resetExistingPin = it })
                            Text(
                                t("पुराना PIN हटाएँ (रीसेट करें)", "Clear / Reset existing PIN"),
                                fontSize = 13.sp,
                                modifier = Modifier.clickable { resetExistingPin = !resetExistingPin },
                            )
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (editingOldName != null) {
                            TextButton(onClick = { resetForm() }) { Text(t("रद्द करें", "Cancel")) }
                        }
                        Button(
                            onClick = {
                                if (name.isBlank()) {
                                    Toast.makeText(ctx, t("कृपया व्यक्ति का नाम भरें", "Please enter person's name"), Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                if (newPin.isNotEmpty() && newPin.length != 4) {
                                    Toast.makeText(ctx, t("PIN 4 अंकों का होना चाहिए", "PIN must be 4 digits"), Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                val old = editingOldName
                                val cleanName = name.trim()
                                val cleanDesig = designation.trim()
                                val cleanPhone = phone.trim()
                                val pinVal = newPin.takeIf { it.length == 4 }
                                val doReset = resetExistingPin
                                requirePhonePin(
                                    t("फ़ोन PIN सत्यापन", "Phone PIN Required"),
                                    if (old != null) t("व्यक्ति एडिट: $cleanName", "Edit person: $cleanName")
                                    else t("नया व्यक्ति जोड़ें: $cleanName", "Add person: $cleanName"),
                                ) {
                                    if (old != null) {
                                        MbStore.updatePerson(ctx, old, cleanName, cleanDesig, cleanPhone, resetPin = doReset, newPin = pinVal)
                                        Toast.makeText(ctx, t("$cleanName अपडेट हो गया ✓", "Updated $cleanName ✓"), Toast.LENGTH_SHORT).show()
                                    } else {
                                        MbStore.savePerson(ctx, cleanName, cleanDesig, cleanPhone, newPin = pinVal)
                                        Toast.makeText(ctx, t("$cleanName जुड़ गया ✓", "Added $cleanName ✓"), Toast.LENGTH_SHORT).show()
                                    }
                                    resetForm()
                                }
                            },
                            modifier = Modifier.weight(1f).height(46.dp),
                        ) {
                            Text(
                                if (editingOldName != null) t("🔒 फ़ोन PIN से अपडेट करें", "🔒 Save Changes (Phone PIN)")
                                else t("🔒 फ़ोन PIN से जोड़ें", "🔒 Add Person (Phone PIN)"),
                            )
                        }
                    }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text(
                        t("दर्ज व्यक्ति (${combined.size})", "Saved Persons (${combined.size})"),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )

                    if (combined.isEmpty()) {
                        Text(t("अभी कोई व्यक्ति दर्ज नहीं है।", "No persons saved yet."), fontSize = 13.sp, color = Color.Gray)
                    } else {
                        combined.forEach { p ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        p.name + if (p.designation.isNotBlank()) " (${p.designation})" else "",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                    )
                                    val meta = listOf(
                                        p.phone,
                                        if (p.hasPin) t("🔒 PIN सेट", "🔒 PIN Set") else t("PIN सेट नहीं", "No PIN"),
                                    ).filter { it.isNotBlank() }.joinToString(" · ")
                                    Text(meta, fontSize = 12.sp, color = Color.Gray)
                                }
                                TextButton(
                                    onClick = {
                                        editingOldName = p.name
                                        name = p.name
                                        designation = p.designation
                                        phone = p.phone
                                        newPin = ""
                                        resetExistingPin = false
                                    },
                                ) { Text(t("एडिट", "Edit"), fontSize = 12.5.sp) }
                                TextButton(onClick = { deleteConfirmName = p.name }) {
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

    deleteConfirmName?.let { victim ->
        AlertDialog(
            onDismissRequest = { deleteConfirmName = null },
            title = { Text(t("व्यक्ति हटाएँ?", "Delete Person?")) },
            text = {
                Text(
                    t(
                        "$victim को व्यक्ति सूची से हटाने के लिए आपका फ़ोन PIN लगेगा (पिछला लेन-देन इतिहास सुरक्षित रहेगा)।",
                        "Phone PIN is required to remove $victim from persons list (past handover history remains safe).",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = victim
                        deleteConfirmName = null
                        requirePhonePin(
                            t("फ़ोन PIN सत्यापन", "Phone PIN Required"),
                            t("व्यक्ति हटाएँ: $target", "Delete person: $target"),
                        ) {
                            MbStore.deletePerson(ctx, target)
                            if (editingOldName.equals(target, ignoreCase = true)) resetForm()
                            Toast.makeText(ctx, t("$target हटाया गया", "Removed $target"), Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text(t("🔒 हटाएँ", "🔒 Delete"), color = Color(0xFFC62828)) }
            },
            dismissButton = { TextButton(onClick = { deleteConfirmName = null }) { Text(t("रद्द करें", "Cancel")) } },
        )
    }
}

/** Dialog to Edit an existing MB Handover Record — requires Phone PIN to save. */
@Composable
fun EditMbRecordDialog(
    ctx: Context,
    record: MbRecord,
    en: Boolean,
    requirePhonePin: (String, String, () -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onUpdated: (MbRecord) -> Unit,
) {
    fun t(hi: String, enText: String) = if (en) enText else hi

    var action by remember { mutableStateOf(record.action) }
    var mbNumber by remember { mutableStateOf(record.mbNumber) }
    var workName by remember { mutableStateOf(record.workName) }
    var personName by remember { mutableStateOf(record.personName) }
    var designation by remember { mutableStateOf(record.designation) }
    var phone by remember { mutableStateOf(record.phone) }
    var remarks by remember { mutableStateOf(record.remarks) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("एंट्री एडिट करें", "Edit Entry"), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val isGiven = action == MbStore.ACTION_ISSUE
                    Button(
                        onClick = { action = MbStore.ACTION_ISSUE },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isGiven) Color(0xFFE65100) else Color(0xFFECEFF4),
                            contentColor = if (isGiven) Color.White else Color(0xFF333333),
                        ),
                        modifier = Modifier.weight(1f),
                    ) { Text(t("मैंने दी", "Given by Me"), fontSize = 12.sp) }
                    Button(
                        onClick = { action = MbStore.ACTION_RETURN },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!isGiven) Color(0xFF2E7D32) else Color(0xFFECEFF4),
                            contentColor = if (!isGiven) Color.White else Color(0xFF333333),
                        ),
                        modifier = Modifier.weight(1f),
                    ) { Text(t("वापस मिली", "Returned"), fontSize = 12.sp) }
                }
                OutlinedTextField(
                    value = mbNumber,
                    onValueChange = { mbNumber = it },
                    label = { Text(t("MB नंबर *", "MB Number *")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = workName,
                    onValueChange = { workName = it },
                    label = { Text(t("कार्य का नाम", "Work Name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = personName,
                    onValueChange = { personName = it },
                    label = { Text(t("व्यक्ति का नाम *", "Person Name *")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = designation,
                    onValueChange = { designation = it },
                    label = { Text(t("पदनाम", "Designation")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(t("मोबाइल", "Phone")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = remarks,
                    onValueChange = { remarks = it },
                    label = { Text(t("टिप्पणी / पृष्ठ", "Remarks")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    t("बदलाव सेव करने के लिए आपका फ़ोन PIN सत्यापन आवश्यक है।", "Your Phone PIN is required to save changes."),
                    fontSize = 11.5.sp,
                    color = Color.Gray,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (mbNumber.isBlank() || personName.isBlank()) {
                        Toast.makeText(ctx, t("MB नंबर व नाम आवश्यक हैं", "MB Number and Person Name are required"), Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    requirePhonePin(
                        t("फ़ोन PIN सत्यापन", "Phone PIN Required"),
                        t("एंट्री एडिट: MB ${mbNumber.trim()}", "Edit entry: MB ${mbNumber.trim()}"),
                    ) {
                        val updated = MbStore.updateRecord(
                            ctx = ctx,
                            id = record.id,
                            mbNumber = mbNumber,
                            workName = workName,
                            action = action,
                            personName = personName,
                            designation = designation,
                            phone = phone,
                            remarks = remarks,
                        )
                        if (updated != null) onUpdated(updated)
                    }
                },
            ) { Text(t("🔒 फ़ोन PIN से सेव करें", "🔒 Save (Phone PIN)")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t("रद्द करें", "Cancel")) }
        },
    )
}
