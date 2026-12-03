package app.filesetu.ui.mb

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import app.filesetu.core.AppContainer
import app.filesetu.core.LocalLang
import app.filesetu.core.rememberDeviceAuthGuard
import app.filesetu.core.tr
import app.filesetu.core.trFor
import app.filesetu.mb.MbAction
import app.filesetu.mb.MbCrypto
import app.filesetu.mb.MbEntryInput
import app.filesetu.mb.MbRecord
import app.filesetu.mb.MbState
import app.filesetu.mb.SignaturePadView
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.MorpheCard
import app.filesetu.theme.MorphePillButton
import app.filesetu.transfer.FileStorage
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun MbEntryDialog(
    mbState: MbState,
    prefillMb: String = "",
    prefillAction: MbAction = MbAction.ISSUE,
    onDismiss: () -> Unit,
    onSaved: (MbRecord) -> Unit,
) {
    val fs = LocalFsColors.current
    val lang = LocalLang.current
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val deviceAuth = rememberDeviceAuthGuard()

    // Use rememberSaveable so launching the external Camera app NEVER loses form inputs or photo!
    var actionWire by rememberSaveable(prefillAction) { mutableStateOf(prefillAction.wire) }
    val action = MbAction.fromWire(actionWire)

    val prefillLatest = remember(prefillMb, mbState) {
        if (prefillMb.isNotBlank()) mbState.latestRecordForMb(prefillMb) else null
    }
    val prefillBook = remember(prefillMb, mbState) {
        if (prefillMb.isNotBlank()) mbState.findBook(prefillMb) else null
    }

    var mbNumber by rememberSaveable(prefillMb) { mutableStateOf(prefillMb) }
    var workName by rememberSaveable(prefillMb) {
        mutableStateOf(prefillBook?.workName ?: prefillLatest?.workName ?: "")
    }
    var personName by rememberSaveable(prefillMb, prefillAction) {
        mutableStateOf(if (prefillAction == MbAction.RETURN) prefillLatest?.personName ?: "" else "")
    }
    var designation by rememberSaveable(prefillMb, prefillAction) {
        mutableStateOf(if (prefillAction == MbAction.RETURN) prefillLatest?.designation ?: "" else "")
    }
    var phone by rememberSaveable(prefillMb, prefillAction) {
        mutableStateOf(if (prefillAction == MbAction.RETURN) prefillLatest?.phone ?: "" else "")
    }
    var remarks by rememberSaveable { mutableStateOf("") }

    var pin1 by rememberSaveable { mutableStateOf("") }
    var pin2 by rememberSaveable { mutableStateOf("") }
    var skipPin by rememberSaveable { mutableStateOf(false) }
    var skipSignature by rememberSaveable { mutableStateOf(false) }
    var hasSignature by remember { mutableStateOf(false) }
    var signaturePadRef by remember { mutableStateOf<SignaturePadView?>(null) }

    // Camera temp paths survive process/activity recreation cleanly in cacheDir/mb_camera/
    var pendingCamPath by rememberSaveable { mutableStateOf("") }
    var capturedPhotoPath by rememberSaveable { mutableStateOf("") }

    var errorText by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var showDupConfirm by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        if (ok && pendingCamPath.isNotEmpty() && File(pendingCamPath).let { it.exists() && it.length() > 0 }) {
            if (capturedPhotoPath.isNotEmpty() && capturedPhotoPath != pendingCamPath) {
                runCatching { File(capturedPhotoPath).delete() }
            }
            capturedPhotoPath = pendingCamPath
        } else if (pendingCamPath.isNotEmpty()) {
            runCatching { File(pendingCamPath).delete() }
        }
        pendingCamPath = ""
    }

    val existingPerson = remember(personName, mbState.persons) {
        if (personName.isBlank()) null else mbState.findPerson(personName)
    }

    val dupWarning = remember(mbNumber, action, personName, mbState.records) {
        AppContainer.mb.checkDuplicate(mbNumber, action, personName)
    }

    // Play debounced loud Windows-style chime + haptic alert once per unique duplicate key
    var lastAlertKey by remember { mutableStateOf("") }
    LaunchedEffect(dupWarning?.key) {
        val k = dupWarning?.key.orEmpty()
        if (k.isNotEmpty() && k != lastAlertKey) {
            lastAlertKey = k
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            AppContainer.sound.playDuplicateWarning()
        } else if (k.isEmpty()) {
            lastAlertKey = ""
        }
    }

    // Build autocomplete suggestion lists
    val mbSuggestions = remember(mbState) {
        mbState.allMbNumbers().map { num ->
            val b = mbState.findBook(num)
            val latest = mbState.latestRecordForMb(num)
            val isOut = latest?.action == MbAction.ISSUE
            SuggestionItem(
                value = num,
                subtitle = b?.workName?.ifBlank { latest?.workName ?: "" } ?: latest?.workName ?: "",
                badge = if (isOut) "Out: ${latest?.personName}" else "In",
                kind = SuggestionKind.BOOK,
            )
        }
    }
    val personSuggestions = remember(mbState) {
        mbState.allPersonNames().map { name ->
            val p = mbState.findPerson(name)
            SuggestionItem(
                value = name,
                subtitle = listOfNotNull(p?.designation?.ifBlank { null }, p?.phone?.ifBlank { null })
                    .joinToString(" · "),
                badge = if (p?.hasPin == true) "PIN ✓" else "",
                kind = SuggestionKind.PERSON,
            )
        }
    }
    val workSuggestions = remember(mbState) { mbState.allWorkNames().map { SuggestionItem(it) } }
    val desigSuggestions = remember(mbState) { mbState.allDesignations().map { SuggestionItem(it) } }
    val phoneSuggestions = remember(mbState) { mbState.allPhones().map { SuggestionItem(it) } }
    val remarkSuggestions = remember(mbState) { mbState.allRemarks().map { SuggestionItem(it) } }

    fun validateAndSave(forceDuplicate: Boolean) {
        val cleanMb = mbNumber.trim()
        val cleanPerson = personName.trim()
        if (cleanMb.isEmpty()) {
            errorText = trFor(lang, "कृपया MB संख्या लिखें।", "Please enter MB number.")
            return
        }
        if (cleanPerson.isEmpty()) {
            errorText = trFor(lang, "कृपया व्यक्ति का नाम लिखें।", "Please enter person name.")
            return
        }

        // Validate PIN unless skipped
        var pinVerified = false
        var newPinToSet: String? = null
        if (!skipPin) {
            val prof = existingPerson
            if (prof != null && prof.hasPin) {
                if (pin1.length != 4) {
                    errorText = trFor(lang, "व्यक्ति का 4-अंकीय PIN दर्ज करें।", "Enter person's 4-digit PIN.")
                    return
                }
                if (!MbCrypto.verifyPin(prof, pin1)) {
                    errorText = trFor(lang, "❌ गलत PIN! कृपया सही 4-अंकीय PIN दर्ज करें।", "❌ Incorrect PIN! Please try again.")
                    return
                }
                pinVerified = true
            } else {
                if (pin1.length != 4 || !pin1.all { it.isDigit() }) {
                    errorText = trFor(lang, "पहली बार 4-अंकीय PIN सेट करें।", "Set a 4-digit PIN (digits only).")
                    return
                }
                if (pin1 != pin2) {
                    errorText = trFor(lang, "दोनों PIN मेल नहीं खा रहे।", "PINs do not match.")
                    return
                }
                pinVerified = true
                newPinToSet = pin1
            }
        }

        val sigBitmap = if (skipSignature) null else signaturePadRef?.exportBitmap()
        if (!skipSignature && sigBitmap == null) {
            errorText = trFor(lang, "कृपया हस्ताक्षर करें या 'बिना हस्ताक्षर' चुनें।", "Please sign or check 'Save without signature'.")
            return
        }

        if (dupWarning != null && !forceDuplicate) {
            showDupConfirm = true
            return
        }

        errorText = ""
        saving = true
        val photoFile = capturedPhotoPath.takeIf { it.isNotEmpty() }?.let { File(it) }
        scope.launch {
            val saved = AppContainer.mb.addRecord(
                MbEntryInput(
                    mbNumber = cleanMb,
                    workName = workName,
                    action = action,
                    personName = cleanPerson,
                    designation = designation,
                    phone = phone,
                    remarks = remarks,
                    pinVerified = pinVerified,
                    newPinToSet = newPinToSet,
                    signatureBitmap = sigBitmap,
                    tempPhotoFile = photoFile,
                )
            )
            saving = false
            onSaved(saved)
        }
    }

    Dialog(
        onDismissRequest = {
            if (!saving) {
                if (capturedPhotoPath.isNotEmpty()) runCatching { File(capturedPhotoPath).delete() }
                onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 18.dp),
            shape = RoundedCornerShape(24.dp),
            color = fs.dialogBg,
            border = BorderStroke(1.dp, fs.cardBorder),
        ) {
            Column {
                // Header
                Surface(color = fs.accentContainer) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = tr("माप-पुस्तिका (MB) प्रविष्टि", "Measurement Book (MB) Entry"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = fs.textPrimary,
                        )
                        TextButton(onClick = {
                            if (capturedPhotoPath.isNotEmpty()) runCatching { File(capturedPhotoPath).delete() }
                            onDismiss()
                        }) {
                            Text("✕", color = fs.textPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Form Scroll Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Given / Returned Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MorphePillButton(
                            text = tr("मैंने दी (Given)", "Given by Me"),
                            selected = action == MbAction.ISSUE,
                            onClick = { actionWire = MbAction.ISSUE.wire },
                            selectedBg = fs.orange,
                            selectedBorder = fs.orange,
                            selectedText = androidx.compose.ui.graphics.Color.White,
                            modifier = Modifier.weight(1f),
                        )
                        MorphePillButton(
                            text = tr("वापस मिली (Returned)", "Returned to Me"),
                            selected = action == MbAction.RETURN,
                            onClick = {
                                actionWire = MbAction.RETURN.wire
                                val latest = mbState.latestRecordForMb(mbNumber)
                                if (latest != null && latest.action == MbAction.ISSUE && personName.isBlank()) {
                                    personName = latest.personName
                                    designation = latest.designation
                                    phone = latest.phone
                                    if (workName.isBlank()) workName = latest.workName
                                }
                            },
                            selectedBg = fs.success,
                            selectedBorder = fs.success,
                            selectedText = androidx.compose.ui.graphics.Color.White,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // MB Number Autocomplete
                    AutocompleteField(
                        value = mbNumber,
                        onValueChange = { mbNumber = it },
                        label = tr("MB संख्या *", "MB Number *"),
                        suggestions = mbSuggestions,
                        onSelect = { item ->
                            mbNumber = item.value
                            val book = mbState.findBook(item.value)
                            val latest = mbState.latestRecordForMb(item.value)
                            if (book != null && book.workName.isNotBlank()) {
                                workName = book.workName
                            } else if (latest != null && latest.workName.isNotBlank()) {
                                workName = latest.workName
                            }
                            if (action == MbAction.RETURN && latest != null && latest.action == MbAction.ISSUE) {
                                personName = latest.personName
                                designation = latest.designation
                                phone = latest.phone
                            }
                        },
                    )

                    // Work Name
                    AutocompleteField(
                        value = workName,
                        onValueChange = { workName = it },
                        label = tr("कार्य का नाम / विवरण (वैकल्पिक)", "Work Name / Description (optional)"),
                        suggestions = workSuggestions,
                        onSelect = { workName = it.value },
                    )

                    // Person Name
                    AutocompleteField(
                        value = personName,
                        onValueChange = { personName = it },
                        label = if (action == MbAction.ISSUE) {
                            tr("किसे दी (व्यक्ति का नाम) *", "Given To (Person Name) *")
                        } else {
                            tr("किसने वापस की (व्यक्ति का नाम) *", "Returned By (Person Name) *")
                        },
                        suggestions = personSuggestions,
                        onSelect = { item ->
                            personName = item.value
                            mbState.findPerson(item.value)?.let { p ->
                                if (p.designation.isNotBlank()) designation = p.designation
                                if (p.phone.isNotBlank()) phone = p.phone
                            }
                        },
                    )

                    // Blinking Duplicate Handover Alert
                    if (dupWarning != null) {
                        BlinkingAlertBanner(
                            text = tr(dupWarning.messageHi, dupWarning.messageEn),
                            isCritical = dupWarning.isSamePerson,
                        )
                    }

                    // Designation
                    AutocompleteField(
                        value = designation,
                        onValueChange = { designation = it },
                        label = tr("पदनाम (वैकल्पिक)", "Designation (optional)"),
                        suggestions = desigSuggestions,
                        onSelect = { designation = it.value },
                    )

                    // Phone & Remarks
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AutocompleteField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = tr("फ़ोन", "Phone"),
                            suggestions = phoneSuggestions,
                            onSelect = { phone = it.value },
                            keyboardType = KeyboardType.Phone,
                            modifier = Modifier.weight(1f),
                        )
                        AutocompleteField(
                            value = remarks,
                            onValueChange = { remarks = it },
                            label = tr("टिप्पणी", "Remarks"),
                            suggestions = remarkSuggestions,
                            onSelect = { remarks = it.value },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Recipient 4-Digit PIN Section
                    MorpheCard(
                        containerColor = fs.accentContainer.copy(alpha = 0.55f),
                        borderColor = fs.accentBorder,
                        padding = PaddingValues(12.dp),
                        cornerRadius = 16.dp,
                    ) {
                        val hasExistingPin = existingPerson?.hasPin == true
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (hasExistingPin) {
                                    tr("🔑 व्यक्ति का 4-अंकीय PIN सत्यापित करें", "🔑 Verify Person's 4-Digit PIN")
                                } else {
                                    tr("🔑 व्यक्ति का निजी 4-अंकीय PIN सेट करें", "🔑 Set Person's Private 4-Digit PIN")
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = fs.accent,
                            )
                            if (hasExistingPin) {
                                TextButton(
                                    onClick = {
                                        val pName = existingPerson?.name ?: return@TextButton
                                        deviceAuth(
                                            trFor(lang, "PIN रीसेट करने की पुष्टि", "Confirm PIN Reset"),
                                            trFor(lang, "फ़ोन लॉक से पुष्टि करें", "Verify with phone screen lock"),
                                        ) {
                                            scope.launch {
                                                AppContainer.mb.resetPersonPin(pName)
                                                pin1 = ""
                                                pin2 = ""
                                                Toast.makeText(
                                                    ctx,
                                                    trFor(lang, "PIN रीसेट हो गया — अब नया PIN सेट करें", "PIN reset — set new PIN now"),
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                ) {
                                    Text(tr("रीसेट", "Reset"), color = fs.warning, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        if (!skipPin) {
                            Spacer(Modifier.height(6.dp))
                            if (!hasExistingPin) {
                                Text(
                                    text = tr(
                                        "पहली बार: व्यक्ति से अपना गुप्त 4-अंकीय PIN चुनने को कहें। आगे के लेन-देन में यही PIN सत्यापित होगा।",
                                        "First time: ask the person to choose their secret 4-digit PIN. Future handovers verify against it.",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = fs.textMuted,
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = pin1,
                                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin1 = it },
                                    label = { Text(tr("4-अंकीय PIN", "4-Digit PIN")) },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                if (!hasExistingPin) {
                                    OutlinedTextField(
                                        value = pin2,
                                        onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin2 = it },
                                        label = { Text(tr("दोबारा लिखें", "Confirm PIN")) },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Checkbox(checked = skipPin, onCheckedChange = { skipPin = it })
                            Text(
                                text = tr("बिना PIN के सेव करें (आपात स्थिति)", "Save without PIN (emergency)"),
                                style = MaterialTheme.typography.bodySmall,
                                color = fs.textMuted,
                            )
                        }
                    }

                    // Digital Signature Pad
                    MorpheCard(padding = PaddingValues(12.dp), cornerRadius = 16.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = tr("✍ डिजिटल हस्ताक्षर", "✍ Digital Signature"),
                                style = MaterialTheme.typography.titleSmall,
                                color = fs.textPrimary,
                            )
                            if (hasSignature && !skipSignature) {
                                TextButton(
                                    onClick = { signaturePadRef?.clear() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                ) {
                                    Text(tr("मिटाएँ", "Clear"), color = fs.warning)
                                }
                            }
                        }
                        if (!skipSignature) {
                            Spacer(Modifier.height(6.dp))
                            AndroidView(
                                factory = { c ->
                                    SignaturePadView(c).also { pad ->
                                        pad.onSignedChanged = { signed -> hasSignature = signed }
                                        signaturePadRef = pad
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = skipSignature, onCheckedChange = { skipSignature = it })
                            Text(
                                text = tr("बिना हस्ताक्षर के सेव करें", "Save without signature"),
                                style = MaterialTheme.typography.bodySmall,
                                color = fs.textMuted,
                            )
                        }
                    }

                    // Optional Camera Photo Proof
                    MorpheCard(padding = PaddingValues(12.dp), cornerRadius = 16.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = tr("📷 फ़ोटो प्रमाण (वैकल्पिक)", "📷 Photo Proof (optional)"),
                                style = MaterialTheme.typography.titleSmall,
                                color = fs.textPrimary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (capturedPhotoPath.isNotEmpty()) {
                                    TextButton(onClick = {
                                        runCatching { File(capturedPhotoPath).delete() }
                                        capturedPhotoPath = ""
                                    }) {
                                        Text(tr("हटाएँ", "Remove"), color = fs.danger)
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        val tmp = AppContainer.mb.createCameraTempFile()
                                        pendingCamPath = tmp.absolutePath
                                        val uri = FileProvider.getUriForFile(
                                            ctx,
                                            FileStorage.FILE_PROVIDER_AUTHORITY,
                                            tmp,
                                        )
                                        runCatching { cameraLauncher.launch(uri) }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        if (capturedPhotoPath.isNotEmpty()) tr("फिर लें", "Retake")
                                        else tr("फ़ोटो लें", "Take Photo"),
                                    )
                                }
                            }
                        }
                        if (capturedPhotoPath.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            AsyncMbImage(
                                file = File(capturedPhotoPath),
                                contentDescription = "Photo preview",
                                height = 140.dp,
                            )
                        }
                    }

                    if (errorText.isNotBlank()) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = fs.danger,
                        )
                    }
                }

                // Bottom Save Button
                Surface(color = fs.dialogBg) {
                    val btnColor = if (action == MbAction.ISSUE) fs.orange else fs.success
                    val btnText = when {
                        saving -> tr("सेव हो रहा है...", "Saving...")
                        skipPin && action == MbAction.ISSUE -> tr("✓ सेव करें (मैंने दी)", "✓ Save (Given by Me)")
                        skipPin && action == MbAction.RETURN -> tr("✓ सेव करें (वापस मिली)", "✓ Save (Returned to Me)")
                        action == MbAction.ISSUE -> tr("✓ PIN सत्यापित व सेव (मैंने दी)", "✓ Verify PIN & Save (Given)")
                        else -> tr("✓ PIN सत्यापित व सेव (वापस मिली)", "✓ Verify PIN & Save (Returned)")
                    }
                    Button(
                        onClick = { validateAndSave(forceDuplicate = false) },
                        enabled = !saving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .height(50.dp),
                        shape = RoundedCornerShape(25.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = btnColor,
                            contentColor = androidx.compose.ui.graphics.Color.White,
                        ),
                    ) {
                        Text(btnText, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }

    if (showDupConfirm && dupWarning != null) {
        AlertDialog(
            onDismissRequest = { showDupConfirm = false },
            title = { Text(tr("⚠ डुप्लीकेट प्रविष्टि चेतावनी", "⚠ Duplicate Entry Warning")) },
            text = { Text(tr(dupWarning.messageHi, dupWarning.messageEn)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDupConfirm = false
                        validateAndSave(forceDuplicate = true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = fs.warning),
                ) {
                    Text(tr("फिर भी सेव करें", "Save Anyway"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDupConfirm = false }) {
                    Text(tr("रद्द करें", "Cancel"))
                }
            },
        )
    }
}
