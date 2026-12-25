package app.filesetu.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.filesetu.BuildConfig
import app.filesetu.TransferService
import app.filesetu.core.AppContainer
import app.filesetu.core.AppLang
import app.filesetu.core.AppSettings
import app.filesetu.core.AppUpdater
import app.filesetu.core.BgStyle
import app.filesetu.core.Formatters
import app.filesetu.core.ThemeMode
import app.filesetu.core.UpdateStatus
import app.filesetu.core.openLink
import app.filesetu.core.rememberScreenLock
import app.filesetu.core.shareApp
import app.filesetu.core.toast
import app.filesetu.core.tr
import app.filesetu.mb.MbState
import app.filesetu.theme.BgStyleIcon
import app.filesetu.theme.Buttons
import app.filesetu.theme.FsAsk
import app.filesetu.theme.FsButton
import app.filesetu.theme.FsCard
import app.filesetu.theme.FsLink
import app.filesetu.theme.FsOutlined
import app.filesetu.theme.FsPill
import app.filesetu.theme.FsProgress
import app.filesetu.theme.FsSwitch
import app.filesetu.theme.Hint
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.Title
import kotlinx.coroutines.launch

private fun set(change: AppSettings.() -> AppSettings) {
    AppContainer.settings.update(change)
    AppContainer.transfer.poke() // the PC page shows some of them
}

@Composable
fun SettingsScreen(
    s: AppSettings,
    mb: MbState,
    update: UpdateStatus,
    batterySaving: Boolean,
    onBattery: () -> Unit,
    onUpdate: () -> Unit,
    onClose: () -> Unit,
) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lock = rememberScreenLock()
    var dialog by rememberSaveable { mutableStateOf("") }
    BackHandler(onBack = onClose)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title(tr("सेटिंग्स", "Settings"), modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            FsOutlined(tr("← वापस", "← Back"), onClose)
        }

        FsCard {
            Title(tr("📒 MB रजिस्टर", "📒 MB register"))
            Buttons {
                val books = tr("MB सूची खोलें", "Open the MB list")
                val people = tr("व्यक्ति सूची खोलें", "Open the list of persons")
                FsOutlined("MB (${mb.allBooks.size})", { lock(books) { dialog = "books" } }, Modifier.weight(1f))
                FsOutlined(tr("व्यक्ति (${mb.persons.size})", "Persons (${mb.persons.size})"), { lock(people) { dialog = "persons" } }, Modifier.weight(1f))
            }
            FsOutlined(tr("📦 बैकअप, Excel और प्रिंट", "📦 Backup, Excel and print"), { dialog = "export" }, Modifier.fillMaxWidth())
        }

        FsCard {
            Title("भाषा / Language")
            Buttons {
                FsPill("हिंदी", s.lang == AppLang.HI, { set { copy(lang = AppLang.HI) } }, Modifier.weight(1f))
                FsPill("English", s.lang == AppLang.EN, { set { copy(lang = AppLang.EN) } }, Modifier.weight(1f))
            }
        }

        Title(tr("PC और सुरक्षा", "PC and safety"), style = MaterialTheme.typography.titleMedium)
        FsSwitch(
            tr("PC से फ़ाइल लेने से पहले पूछें", "Ask before taking files from a PC"),
            tr("आपकी अनुमति के बिना फ़ोन में कुछ सेव नहीं होगा।", "Nothing is saved on the phone without your permission."),
            s.askBeforeReceiving,
        ) { on -> set { copy(askBeforeReceiving = on) } }
        FsSwitch(
            tr("MB रजिस्टर PC पर दिखाएँ", "Show the MB register on the PC"),
            tr("बंद करने पर PC को रजिस्टर का कुछ भी नहीं दिखेगा।", "When off, the PC sees nothing of the register."),
            s.showMbOnPc,
        ) { on -> set { copy(showMbOnPc = on) } }
        FsSwitch(
            tr("🔒 HTTPS (encrypted)", "🔒 HTTPS (encrypted)"),
            tr(
                "उसी नेटवर्क के दूसरे लोग फ़ाइलें, PIN या MB नहीं पढ़ सकेंगे। पहली बार browser चेतावनी देगा: Advanced → Proceed दबाएँ। बदलने पर चालू सर्वर दोबारा शुरू होगा।",
                "Others on the same network cannot read files, PIN or MBs. The browser warns the first time: choose Advanced → Proceed. A running server restarts.",
            ),
            s.useHttps,
        ) { on ->
            set { copy(useHttps = on) }
            if (AppContainer.transfer.state.value.running) TransferService.restart(ctx)
        }
        FsCard {
            Title(tr("बैटरी optimization", "Battery optimization"))
            if (batterySaving) Hint(tr("चालू है: फ़ोन बड़ी फ़ाइल के बीच में ट्रांसफ़र रोक सकता है।", "On: the phone may pause big transfers."), fs.warning.fg)
            else Hint(tr("✓ बंद है: बड़ी फ़ाइलें बिना रुके जाएँगी।", "✓ Off: big files go through."), fs.success.fg)
            Row {
                if (batterySaving) FsLink(tr("सेटिंग खोलें", "Open setting"), onClick = onBattery)
                if (s.batteryHintHidden) FsLink(tr("चेतावनी फिर दिखाएँ", "Show the hint again"), fs.muted) { set { copy(batteryHiddenForever = false, batteryHiddenDay = "") } }
            }
        }

        Title(tr("रूप", "Appearance"), style = MaterialTheme.typography.titleMedium)
        FsCard {
            Buttons {
                FsPill(tr("फ़ोन जैसा", "System"), s.themeMode == ThemeMode.SYSTEM, { set { copy(themeMode = ThemeMode.SYSTEM) } }, Modifier.weight(1f))
                FsPill(tr("लाइट", "Light"), s.themeMode == ThemeMode.LIGHT, { set { copy(themeMode = ThemeMode.LIGHT) } }, Modifier.weight(1f))
                FsPill(tr("डार्क", "Dark"), s.themeMode == ThemeMode.DARK, { set { copy(themeMode = ThemeMode.DARK) } }, Modifier.weight(1f))
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) FsSwitch(
            tr("वॉलपेपर के रंग", "Wallpaper colours"), tr("Material You: ऐप के रंग वॉलपेपर से", "Material You: the app takes its colours from the wallpaper"), s.dynamicColor,
        ) { on -> set { copy(dynamicColor = on) } }
        FsSwitch(tr("पूरा काला", "Pure black"), tr("डार्क थीम में AMOLED स्क्रीन के लिए", "In the dark theme, for AMOLED screens"), s.pureBlack) { on -> set { copy(pureBlack = on) } }
        FsCard {
            Title(tr("पीछे का एनिमेशन", "Background animation"))
            Hint(tr("Power saver में या एनिमेशन बंद होने पर यह रुका रहता है।", "Stands still in power saver or when animations are turned off."))
            for (row in BgStyle.entries.chunked(3)) Buttons {
                for (b in row) {
                    val on = s.bgStyle == b
                    FsCard(Modifier.weight(1f), if (on) fs.accent else null, if (on) 2.dp else 1.dp, 8.dp, { set { copy(bgStyle = b) } }) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            BgStyleIcon(b, fs.accent.fg)
                            Hint(tr(b.hi, b.en), fs.text)
                        }
                    }
                }
            }
        }
        FsSwitch(tr("झुकाने पर हिले", "Move when tilted"), tr("फ़ोन झुकाने पर background हल्का खिसकता है", "The background shifts a little with the phone"), s.bgParallax) { on -> set { copy(bgParallax = on) } }
        FsSwitch(
            tr("त्योहार वाले icon", "Festival icons"),
            tr("होली, दिवाली, ईद, क्रिसमस और नए साल पर। अगर home screen से icon ग़ायब हो जाता है तो इसे बंद करें।", "On Holi, Diwali, Eid, Christmas and New Year. Turn this off if the icon disappears from your home screen."),
            s.festivalIcons,
        ) { on -> set { copy(festivalIcons = on) } }

        Title(tr("ऐप", "App"), style = MaterialTheme.typography.titleMedium)
        FsSwitch(
            tr("रोज़ अपडेट देखें", "Look for updates daily"),
            tr("ऐप internet का उपयोग सिर्फ़ इसी के लिए करता है (GitHub)। बंद करने पर वह कभी internet पर नहीं जाता।", "The app uses the internet only for this (GitHub). When off, it never goes online by itself."),
            s.autoUpdateCheck,
        ) { on -> set { copy(autoUpdateCheck = on) } }
        FsCard(tone = if (update.news != null) fs.success else null) {
            Title("FileSetu v${BuildConfig.VERSION_NAME}")
            update.news?.let { Hint(tr("नया version v${it.version} उपलब्ध है", "New version v${it.version} is available"), fs.success.fg) }
            Hint(tr("कोई account, विज्ञापन या tracking नहीं। GPL-3.0", "No account, no ads, no tracking. GPL-3.0"))
            Buttons {
                FsOutlined(tr("अपडेट", "Updates"), { if (update.news == null) AppContainer.updater.check(); onUpdate() }, Modifier.weight(1f))
                val failed = tr("शेयर नहीं हो सका", "Could not be shared")
                FsOutlined(tr("ऐप शेयर करें", "Share the app"), {
                    scope.launch { runCatching { ctx.shareApp() }.onFailure { ctx.toast(failed) } }
                }, Modifier.weight(1f))
            }
        }
        FsCard {
            Title(tr("इसी developer के दूसरे ऐप", "Other apps by the same developer"))
            for ((name, repo, about) in listOf(
                Triple("FastPlanPDF", "FastPlanPDF", tr("बड़े इंजीनियरिंग plan की PDF देखने के लिए", "Viewer for large engineering plan PDFs")),
                Triple("FastPlanDWG", "FastPlanDWG", tr("AutoCAD .dwg / .dxf देखने और नापने के लिए", "Viewer for AutoCAD .dwg / .dxf with measuring")),
                Triple("GPS Photo Stamp", "gps-photo-stamp", tr("फ़ोटो पर जगह, समय और coordinates लगाने के लिए", "Puts place, time and coordinates on photos")),
            )) FsCard(padding = 10.dp, onClick = { ctx.openLink("https://github.com/Aurobindoji/$repo/releases/latest") }) {
                Title("$name ↗")
                Hint(about)
            }
        }
    }

    when (dialog) {
        "books" -> BooksDialog(mb) { dialog = "" }
        "persons" -> PersonsDialog(mb) { dialog = "" }
        "export" -> ExportDialog(mb) { dialog = "" }
    }
}

@Composable
fun UpdateDialog(status: UpdateStatus, onClose: () -> Unit) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val updater = AppContainer.updater
    var waiting by remember { mutableStateOf(false) }

    fun install(s: UpdateStatus.Ready) {
        waiting = !updater.canInstall()
        if (waiting) updater.openInstallPermission(ctx) else updater.install(ctx, s.apk)
    }
    // Goes on by itself after the user allowed it in Android's settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (waiting && status is UpdateStatus.Ready && updater.canInstall()) install(status)
    }
    var wanted by remember { mutableStateOf(false) }
    LaunchedEffect(status) {
        if (wanted && status is UpdateStatus.Ready) { wanted = false; install(status) }
    }

    val close = tr("बंद करें", "Close")
    val title = tr("FileSetu अपडेट", "FileSetu update")
    when (status) {
        is UpdateStatus.Available -> FsAsk(
            title, "v${BuildConfig.VERSION_NAME} → v${status.release.version}" + if (status.release.size > 0) " · ${Formatters.bytes(status.release.size)}" else "",
            tr("डाउनलोड और इंस्टॉल", "Download and install"), { wanted = true; updater.download(status.release) }, onClose, close, color = fs.success.fg,
        ) { Hint(status.release.notes.take(1500)) }
        is UpdateStatus.Downloading -> FsAsk(
            title, tr("v${status.release.version} डाउनलोड हो रहा है", "Downloading v${status.release.version}"),
            tr("छिपाएँ", "Hide"), onClose, onClose, tr("रद्द करें", "Cancel"), onCancel = updater::cancel,
        ) {
            val all = status.release.size
            FsProgress(if (all > 0) status.done.toFloat() / all else null)
            Hint("${Formatters.bytes(status.done)} / ${Formatters.bytes(all)}")
        }
        is UpdateStatus.Ready -> FsAsk(
            title, tr("v${status.release.version} की जाँच हो गई है और यह तैयार है। आपका MB data और settings बने रहेंगे।", "v${status.release.version} is checked and ready. Your MB data and settings stay."),
            tr("इंस्टॉल करें", "Install"), { install(status) }, onClose, close, color = fs.success.fg,
        ) { if (waiting) Hint(tr("Android की सेटिंग में “इस स्रोत से अनुमति दें” चालू करके वापस आएँ।", "Turn on “Allow from this source” in Android's settings, then come back."), fs.warning.fg) }
        UpdateStatus.Checking -> FsAsk(title, tr("जाँच हो रही है...", "Checking..."), close, onClose, onClose, cancel = null) { FsProgress(null) }
        is UpdateStatus.Failed -> FsAsk(
            title, tr(status.hi, status.en), tr("फिर कोशिश करें", "Try again"), { updater.check() }, onClose, close,
        ) { FsLink(tr("GitHub पर खोलें", "Open on GitHub")) { ctx.openLink(AppUpdater.PAGE) } }
        UpdateStatus.Idle, UpdateStatus.UpToDate -> FsAsk(
            title, if (status == UpdateStatus.Idle) "v${BuildConfig.VERSION_NAME}" else tr("✓ आपके पास सबसे नया version है (v${BuildConfig.VERSION_NAME})", "✓ You have the newest version (v${BuildConfig.VERSION_NAME})"),
            tr("फिर जाँचें", "Check again"), { updater.check() }, onClose, close,
        )
    }
}
