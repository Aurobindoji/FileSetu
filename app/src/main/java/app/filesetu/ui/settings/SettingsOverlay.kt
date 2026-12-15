package app.filesetu.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.filesetu.BuildConfig
import app.filesetu.TransferService
import app.filesetu.core.AppContainer
import app.filesetu.core.AppLang
import app.filesetu.core.AppShare
import app.filesetu.core.AppSettings
import app.filesetu.core.BgStyle
import app.filesetu.core.LocalLang
import app.filesetu.core.ThemeMode
import app.filesetu.core.UpdateStatus
import app.filesetu.core.rememberDeviceAuthGuard
import app.filesetu.core.tr
import app.filesetu.core.trFor
import app.filesetu.mb.MbState
import app.filesetu.theme.BgStyleIcon
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.MorpheCard
import app.filesetu.theme.MorphePillButton
import app.filesetu.theme.MorpheSwitchCard
import app.filesetu.ui.mb.ManageBooksDialog
import app.filesetu.ui.mb.ManagePersonsDialog
import app.filesetu.ui.mb.MbExportBackupDialog

@Composable
fun SettingsOverlay(
    settings: AppSettings,
    mbState: MbState,
    updateStatus: UpdateStatus,
    isBatteryOptimized: Boolean,
    onOpenBatterySettings: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onClose: () -> Unit,
) {
    val lang = LocalLang.current
    val deviceAuth = rememberDeviceAuthGuard()
    var showBgPicker by rememberSaveable { mutableStateOf(false) }
    var showManageBooks by rememberSaveable { mutableStateOf(false) }
    var showManagePersons by rememberSaveable { mutableStateOf(false) }
    var showExportBackup by rememberSaveable { mutableStateOf(false) }

    BackHandler {
        if (showBgPicker) showBgPicker = false else onClose()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Transparent,
    ) {
        AnimatedContent(
            targetState = showBgPicker,
            label = "settingsPage",
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) { pickerOpen ->
            if (pickerOpen) {
                BackgroundPickerPage(
                    settings = settings,
                    onBack = { showBgPicker = false },
                )
            } else {
                MainSettingsPage(
                    settings = settings,
                    mbState = mbState,
                    updateStatus = updateStatus,
                    isBatteryOptimized = isBatteryOptimized,
                    onOpenBgPicker = { showBgPicker = true },
                    onOpenManageBooks = {
                        deviceAuth(
                            trFor(lang, "MB प्रबंधन लॉक", "Unlock MB Manager"),
                            trFor(lang, "फ़ोन स्क्रीन लॉक से पुष्टि करें", "Verify with phone screen lock"),
                        ) { showManageBooks = true }
                    },
                    onOpenManagePersons = {
                        deviceAuth(
                            trFor(lang, "व्यक्ति प्रबंधन लॉक", "Unlock Persons Manager"),
                            trFor(lang, "फ़ोन स्क्रीन लॉक से पुष्टि करें", "Verify with phone screen lock"),
                        ) { showManagePersons = true }
                    },
                    onOpenExportBackup = { showExportBackup = true },
                    onOpenBatterySettings = onOpenBatterySettings,
                    onOpenUpdateDialog = onOpenUpdateDialog,
                    onClose = onClose,
                )
            }
        }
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

@Composable
private fun MainSettingsPage(
    settings: AppSettings,
    mbState: MbState,
    updateStatus: UpdateStatus,
    isBatteryOptimized: Boolean,
    onOpenBgPicker: () -> Unit,
    onOpenManageBooks: () -> Unit,
    onOpenManagePersons: () -> Unit,
    onOpenExportBackup: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onClose: () -> Unit,
) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val lang = LocalLang.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = tr("सेटिंग्स", "Settings"),
            style = MaterialTheme.typography.headlineMedium,
            color = fs.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
        Text(
            text = tr("MB प्रबंधन, थीम, सुरक्षा और अपडेट", "MB management, theme, privacy & updates"),
            style = MaterialTheme.typography.bodySmall,
            color = fs.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        // MB Register Management Card (MBs | Persons | Export)
        MorpheCard(padding = PaddingValues(14.dp)) {
            Text(
                text = tr("📒 MB रजिस्टर प्रबंधन", "📒 MB Register Management"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = fs.textPrimary,
            )
            Text(
                text = tr(
                    "कार्यालय MB जोड़ें/संपादित करें (${mbState.books.size}), व्यक्ति व PIN (${mbState.persons.size}) तथा बैकअप/एक्सपोर्ट",
                    "Manage office MBs (${mbState.books.size}), persons & PINs (${mbState.persons.size}), and export/backup",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = fs.textMuted,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenManageBooks,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, fs.cardBorder),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    Text(tr("📒 MBs", "📒 MBs"), style = MaterialTheme.typography.labelMedium, color = fs.textPrimary)
                }
                OutlinedButton(
                    onClick = onOpenManagePersons,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, fs.cardBorder),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    Text(tr("👤 व्यक्ति", "👤 Persons"), style = MaterialTheme.typography.labelMedium, color = fs.textPrimary)
                }
                OutlinedButton(
                    onClick = onOpenExportBackup,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, fs.accentBorder),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    Text(tr("📦 बैकअप", "📦 Export"), style = MaterialTheme.typography.labelMedium, color = fs.accent)
                }
            }
        }

        // Background Animation shortcut card
        MorpheCard(onClick = onOpenBgPicker) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BgStyleIcon(style = settings.bgStyle, tint = fs.accent, size = 28.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("बैकग्राउंड एनिमेशन", "Background animation"),
                        style = MaterialTheme.typography.titleMedium,
                        color = fs.textPrimary,
                    )
                    Text(
                        text = tr(settings.bgStyle.labelHi, settings.bgStyle.labelEn) +
                            if (settings.bgParallax) " · Parallax" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = fs.accent,
                    )
                }
                Text("›", style = MaterialTheme.typography.headlineMedium, color = fs.textMuted)
            }
        }

        // Theme Mode (System / Light / Dark)
        MorpheCard {
            Text(
                text = tr("थीम मोड", "Theme mode"),
                style = MaterialTheme.typography.titleSmall,
                color = fs.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MorphePillButton(
                    text = tr("सिस्टम", "System"),
                    selected = settings.themeMode == ThemeMode.SYSTEM,
                    onClick = { AppContainer.settings.setThemeMode(ThemeMode.SYSTEM) },
                    modifier = Modifier.weight(1f),
                    height = 42.dp,
                )
                MorphePillButton(
                    text = tr("लाइट", "Light"),
                    selected = settings.themeMode == ThemeMode.LIGHT,
                    onClick = { AppContainer.settings.setThemeMode(ThemeMode.LIGHT) },
                    modifier = Modifier.weight(1f),
                    height = 42.dp,
                )
                MorphePillButton(
                    text = tr("डार्क", "Dark"),
                    selected = settings.themeMode == ThemeMode.DARK,
                    onClick = { AppContainer.settings.setThemeMode(ThemeMode.DARK) },
                    modifier = Modifier.weight(1f),
                    height = 42.dp,
                )
            }
        }

        // Material You Dynamic Color (Android 12+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MorpheSwitchCard(
                title = tr("Material You रंग", "Material You colors"),
                subtitle = tr(
                    "फ़ोन के वॉलपेपर से रंग ऑटो-मैच करें",
                    "Match colors automatically with your wallpaper",
                ),
                checked = settings.dynamicColor,
                onCheckedChange = { AppContainer.settings.setDynamicColor(it) },
            )
        }

        // Pure Black AMOLED
        MorpheSwitchCard(
            title = tr("प्योर ब्लैक (AMOLED)", "Pure Black (AMOLED)"),
            subtitle = tr(
                "डार्क मोड में गहरा काला बैकग्राउंड",
                "Deep OLED black canvas in dark mode",
            ),
            checked = settings.pureBlack,
            onCheckedChange = { AppContainer.settings.setPureBlack(it) },
        )

        // Language
        MorpheCard {
            Text(
                text = tr("भाषा / Language", "Language / भाषा"),
                style = MaterialTheme.typography.titleSmall,
                color = fs.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MorphePillButton(
                    text = "हिंदी",
                    selected = settings.lang == AppLang.HI,
                    onClick = { AppContainer.settings.setLang(AppLang.HI) },
                    modifier = Modifier.weight(1f),
                    height = 42.dp,
                )
                MorphePillButton(
                    text = "English",
                    selected = settings.lang == AppLang.EN,
                    onClick = { AppContainer.settings.setLang(AppLang.EN) },
                    modifier = Modifier.weight(1f),
                    height = 42.dp,
                )
            }
        }

        // PC Privacy & Receive Approval
        MorpheSwitchCard(
            title = tr("PC ब्राउज़र पर MB रजिस्टर दिखाएँ", "Show MB Register on PC browser"),
            subtitle = tr(
                "बंद करने पर PC ब्राउज़र से MB विवरण और रिपोर्ट पूरी तरह छिप जाएँगे",
                "When off, MB details & reports are completely hidden from PC browser",
            ),
            checked = settings.showMbOnPc,
            onCheckedChange = {
                AppContainer.settings.setShowMbOnPc(it)
                AppContainer.transfer.emitSse("state")
            },
        )

        MorpheSwitchCard(
            title = tr("PC से फ़ाइल आने पर अनुमति पूछें", "Ask Accept / Reject from PC"),
            subtitle = tr(
                "चालू होने पर आपकी अनुमति के बिना कोई फ़ाइल मोबाइल में सेव नहीं होगी",
                "When on, files from PC wait for your Accept before saving",
            ),
            checked = settings.askBeforeReceiving,
            onCheckedChange = {
                AppContainer.settings.setAskBeforeReceiving(it)
                AppContainer.transfer.emitSse("state")
            },
        )

        MorpheSwitchCard(
            title = tr("🔒 HTTPS (एन्क्रिप्टेड ट्रांसफ़र)", "🔒 HTTPS (Encrypted Transfer)"),
            subtitle = tr(
                "चालू होने पर फ़ाइल, PIN और MB डेटा TLS से एन्क्रिप्ट होंगे (ब्राउज़र में पहली बार Advanced → Proceed दबाएँ)",
                "Encrypts files, PIN & MB data over TLS (first time in browser click Advanced → Proceed)",
            ),
            checked = settings.useHttps,
            onCheckedChange = { enabled ->
                AppContainer.settings.setUseHttps(enabled)
                if (AppContainer.transfer.state.value.running) {
                    TransferService.restart(ctx)
                    Toast.makeText(
                        ctx,
                        trFor(
                            lang,
                            if (enabled) "🔒 HTTPS चालू — सर्वर पुनः शुरू हो रहा है" else "HTTP मोड — सर्वर पुनः शुरू हो रहा है",
                            if (enabled) "🔒 HTTPS enabled — restarting server" else "HTTP mode — restarting server",
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        )

        // Battery Status & Alert Restore
        MorpheCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("बैटरी ऑप्टिमाइज़ेशन", "Battery optimization"),
                        style = MaterialTheme.typography.titleSmall,
                        color = fs.textPrimary,
                    )
                    Text(
                        text = if (isBatteryOptimized) {
                            tr("चालू है (बड़ी फ़ाइलें रुक सकती हैं)", "Restricted (may pause big transfers)")
                        } else {
                            tr("✓ अनरिस्ट्रिक्टेड — बैकग्राउंड ट्रांसफ़र सुरक्षित", "✓ Unrestricted — safe for big transfers")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isBatteryOptimized) fs.warning else fs.success,
                    )
                }
                TextButton(onClick = onOpenBatterySettings) {
                    Text(tr("खोलें", "Open"), color = fs.accent)
                }
            }
            if (settings.isBatteryAlertDismissed()) {
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = { AppContainer.settings.resetBatteryAlert() },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Text(
                        tr("बैटरी चेतावनी फिर से दिखाएँ", "Show battery warning again"),
                        color = fs.accent,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        // Inbuilt App Update Card (GitHub Releases)
        val hasUpdate = updateStatus is UpdateStatus.Available ||
            updateStatus is UpdateStatus.Downloading ||
            updateStatus is UpdateStatus.ReadyToInstall
        MorpheCard(
            containerColor = if (hasUpdate) fs.successBg else fs.cardBg,
            borderColor = if (hasUpdate) fs.success else fs.cardBorder,
            padding = PaddingValues(14.dp),
            onClick = {
                if (updateStatus is UpdateStatus.Idle || updateStatus is UpdateStatus.UpToDate || updateStatus is UpdateStatus.Error) {
                    AppContainer.updater.checkForUpdate(silent = false)
                }
                onOpenUpdateDialog()
            },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("🔄 ऐप अपडेट (इनबिल्ट)", "🔄 App Update (In-App)"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = fs.textPrimary,
                    )
                    val subText = when (updateStatus) {
                        is UpdateStatus.Checking -> tr("नए वर्ज़न की जाँच हो रही है...", "Checking for updates...")
                        is UpdateStatus.UpToDate -> tr(
                            "✓ नवीनतम वर्ज़न v${updateStatus.currentVersion} इंस्टॉल है",
                            "✓ Latest version v${updateStatus.currentVersion} installed",
                        )
                        is UpdateStatus.Available -> tr(
                            "⬇ नया वर्ज़न v${updateStatus.release.versionName} उपलब्ध है!",
                            "⬇ New version v${updateStatus.release.versionName} available!",
                        )
                        is UpdateStatus.Downloading -> tr(
                            "⬇ v${updateStatus.release.versionName} डाउनलोड हो रहा है...",
                            "⬇ Downloading v${updateStatus.release.versionName}...",
                        )
                        is UpdateStatus.ReadyToInstall -> tr(
                            "📦 v${updateStatus.release.versionName} इंस्टॉल करने के लिए तैयार",
                            "📦 v${updateStatus.release.versionName} ready to install",
                        )
                        is UpdateStatus.Error -> tr(updateStatus.messageHi, updateStatus.messageEn)
                        UpdateStatus.Idle -> tr(
                            "वर्तमान वर्ज़न v${BuildConfig.VERSION_NAME} · GitHub से नया अपडेट जाँचें",
                            "Current v${BuildConfig.VERSION_NAME} · Check GitHub for new releases",
                        )
                    }
                    Text(
                        text = subText,
                        style = MaterialTheme.typography.bodySmall,
                        color = when (updateStatus) {
                            is UpdateStatus.Available, is UpdateStatus.ReadyToInstall, is UpdateStatus.UpToDate -> fs.success
                            is UpdateStatus.Error -> fs.danger
                            else -> fs.textMuted
                        },
                    )
                }
                TextButton(
                    onClick = {
                        if (updateStatus is UpdateStatus.Idle || updateStatus is UpdateStatus.UpToDate || updateStatus is UpdateStatus.Error) {
                            AppContainer.updater.checkForUpdate(silent = false)
                        }
                        onOpenUpdateDialog()
                    },
                ) {
                    Text(
                        text = when (updateStatus) {
                            is UpdateStatus.Available -> tr("अपडेट करें", "Update")
                            is UpdateStatus.ReadyToInstall -> tr("इंस्टॉल", "Install")
                            is UpdateStatus.Downloading -> tr("देखें", "View")
                            else -> tr("जाँचें", "Check")
                        },
                        color = if (hasUpdate) fs.success else fs.accent,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // About App & Other Offline Apps Card
        MorpheCard(padding = PaddingValues(14.dp)) {
            Text(
                text = tr("ℹ️ ऐप के बारे में · FileSetu v${BuildConfig.VERSION_NAME}", "ℹ️ About App · FileSetu v${BuildConfig.VERSION_NAME}"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = fs.textPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = tr(
                    "बिना इंटरनेट Wi-Fi/हॉटस्पॉट/USB से PC ↔ Android तेज़ फ़ाइल ट्रांसफ़र (केवल PC ब्राउज़र से) और ऑफ़लाइन MB रजिस्टर।",
                    "Offline PC ↔ Android high-speed file transfer over Wi-Fi/Hotspot/USB using only a PC browser, plus offline MB Register.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = fs.textMuted,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = tr(
                    "फ़ाइल सेव स्थान: Download/FileSetu · ऑटो-स्टॉप: ${TransferService.IDLE_MINUTES} मिनट · रीयल-टाइम PC सिंक (SSE)",
                    "Save folder: Download/FileSetu · Auto-stop: ${TransferService.IDLE_MINUTES} min · Real-time PC sync (SSE)",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = fs.textMuted,
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = fs.successBg,
                border = BorderStroke(1.dp, fs.success.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = tr(
                        "100% ऑफ़लाइन • शून्य ट्रैकिंग • शून्य विज्ञापन",
                        "Full Offline • Zero Telemetry Tracking • Zero Ads",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = fs.success,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            val shareTitle = tr("ऐप शेयर करें", "Share app")
            val shareFailed = tr("शेयर नहीं हो सका", "Could not share")
            val prepareFailed = tr("APK तैयार नहीं हो सकी", "Could not prepare the APK")
            OutlinedButton(
                onClick = { AppShare.shareApk(ctx, shareTitle, shareFailed, prepareFailed) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, fs.accentBorder),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
            ) {
                Text(
                    tr("📤 ऐप शेयर करें (APK फ़ाइल)", "📤 Share app (APK file)"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = fs.accent,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = tr(
                    "अन्य ऐप्स भी देखें — पूर्ण ऑफ़लाइन, शून्य ट्रैकिंग, शून्य विज्ञापन",
                    "Check out other apps — Full Offline, Zero Telemetry Tracking, Zero Ads",
                ),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = fs.accent,
            )
            Spacer(Modifier.height(8.dp))
            val otherApps = listOf(
                Triple(
                    "FastPlanPDF",
                    tr(
                        "बड़े इंजीनियरिंग प्लान और सैकड़ों पेजों की PDF के लिए 60 FPS वेक्टर व HD रास्टर व्यूअर।",
                        "60 FPS CAD vector & HD raster PDF viewer for large engineering plans and multi-page documents.",
                    ),
                    "https://github.com/Aurobindoji/FastPlanPDF/releases/latest",
                ),
                Triple(
                    "FastPlanDWG",
                    tr(
                        "लेयर्स, माप (OSNAP), सर्च और 360° रोटेशन के साथ हल्का 60 FPS ऑफ़लाइन AutoCAD .dwg/.dxf व्यूअर।",
                        "Lightweight 60 FPS offline AutoCAD .dwg & .dxf viewer with layers, OSNAP measure, search & 360° rotation.",
                    ),
                    "https://github.com/Aurobindoji/FastPlanDWG/releases/latest",
                ),
                Triple(
                    "GPS Photo Stamp",
                    tr(
                        "लाइव GPS कैमरा और गैलरी फ़ोटो पर लोकेशन, कोऑर्डिनेट, समय, मौसम व EXIF स्टैम्प लगाने का ऐप।",
                        "Live GPS camera & gallery stamper with editable location, coordinates, timestamp, weather & EXIF.",
                    ),
                    "https://github.com/Aurobindoji/gps-photo-stamp/releases/latest",
                ),
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                otherApps.forEach { (appName, appDesc, appUrl) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = fs.pillIdleBg,
                        border = BorderStroke(1.dp, fs.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(appUrl)))
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = appName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = fs.textPrimary,
                                )
                                Text(
                                    text = appDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = fs.textMuted,
                                )
                            }
                            Text(
                                text = "↗",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = fs.accent,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        OutlinedButton(
            onClick = onClose,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, fs.cardBorder),
        ) {
            Text(tr("बंद करें", "Close"), color = fs.textPrimary)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun BackgroundPickerPage(
    settings: AppSettings,
    onBack: () -> Unit,
) {
    val fs = LocalFsColors.current
    val styles = BgStyle.entries

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = tr("बैकग्राउंड एनिमेशन", "Background animation"),
            style = MaterialTheme.typography.headlineMedium,
            color = fs.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = tr(
                "ऐप की स्क्रीन के पीछे चलने वाला एनिमेशन चुनें",
                "The animation that plays behind the app's screens",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = fs.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))

        // 3x4 Morphe Grid
        for (row in styles.chunked(3)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (st in row) {
                    val selected = settings.bgStyle == st
                    BgStyleTile(
                        style = st,
                        selected = selected,
                        onClick = { AppContainer.settings.setBgStyle(st) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        MorpheSwitchCard(
            title = tr("पैरेलैक्स इफ़ेक्ट", "Parallax effect"),
            subtitle = tr(
                "फ़ोन झुकाने पर बैकग्राउंड हल्के से खिसकेगा (बैकग्राउंड में बैटरी-सेफ़)",
                "Smooth background shifting when tilting the device",
            ),
            checked = settings.bgParallax,
            onCheckedChange = { AppContainer.settings.setBgParallax(it) },
        )

        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(24.dp),
        ) {
            Text(tr("वापस", "Done"))
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun BgStyleTile(
    style: BgStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fs = LocalFsColors.current
    val radius by animateDpAsState(
        targetValue = if (selected) 26.dp else 14.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bgTileRadius",
    )
    val bg by animateColorAsState(
        targetValue = if (selected) fs.pillSelectedBg else fs.pillIdleBg,
        label = "bgTileBg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) fs.pillSelectedBorder else fs.pillIdleBorder,
        label = "bgTileBorder",
    )
    val shape = RoundedCornerShape(radius)

    Surface(
        modifier = modifier
            .height(74.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = bg,
        border = BorderStroke(if (selected) 1.6.dp else 1.dp, border),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BgStyleIcon(
                style = style,
                tint = if (selected) fs.pillSelectedText else fs.accent,
                size = 24.dp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = tr(style.labelHi, style.labelEn),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) fs.pillSelectedText else fs.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
