package app.filesetu

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.filesetu.core.AppContainer
import app.filesetu.core.UpdateStatus
import app.filesetu.core.toast
import app.filesetu.core.tr
import app.filesetu.core.trFor
import app.filesetu.theme.AnimatedBackground
import app.filesetu.theme.FileSetuTheme
import app.filesetu.theme.FsButton
import app.filesetu.theme.FsOutlined
import app.filesetu.theme.FsPill
import app.filesetu.theme.Hint
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.Title
import app.filesetu.theme.isDark
import app.filesetu.transfer.AndroidFiles
import app.filesetu.ui.MbScreen
import app.filesetu.ui.SettingsScreen
import app.filesetu.ui.TransferScreen
import app.filesetu.ui.UpdateDialog
import app.filesetu.ui.UploadQuestions

class MainActivity : ComponentActivity() {
    /** Counts shares from other apps: each one brings the transfer tab to the front. */
    private var shares by mutableStateOf(0)
    private val lang get() = AppContainer.settings.current.lang

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        for (u in uris) runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        AppContainer.transfer.addPicked(uris.map(Uri::toString))
        startServer()
    }

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        if (answers[Manifest.permission.WRITE_EXTERNAL_STORAGE] == false) {
            toast(trFor(lang, "Storage की अनुमति के बिना PC से फ़ाइलें सेव नहीं होंगी।", "Without the storage permission, files from the PC cannot be saved."), long = true)
        }
        TransferService.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FestivalIcon.scheduleNext(this)
        ShareShortcut.publish(this)
        // After turning the phone, or from the list of recent apps, the same share comes again.
        val again = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !again) takeShare(intent)
        setContent { App() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeShare(intent)
    }

    override fun onStop() {
        super.onStop()
        FestivalIcon.apply(applicationContext) // only while nobody looks: some home screens redraw
    }

    @Composable
    private fun App() {
        val settings by AppContainer.settings.settings.collectAsState()
        val transfer by AppContainer.transfer.state.collectAsState()
        val mb by AppContainer.mb.state.collectAsState()
        val endpoints by AppContainer.network.endpoints.collectAsState()
        val update by AppContainer.updater.status.collectAsState()

        val dark = isDark(settings.themeMode)
        LaunchedEffect(dark) {
            val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            enableEdgeToEdge(bars, bars)
        }
        var tab by rememberSaveable { mutableStateOf(0) }
        var showSettings by rememberSaveable { mutableStateOf(false) }
        var showUpdate by rememberSaveable { mutableStateOf(false) }
        var batterySaving by remember { mutableStateOf(false) }
        LaunchedEffect(shares) { if (shares > 0) { tab = 0; showSettings = false } }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            batterySaving = !getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
            AppContainer.network.refresh()
            AppContainer.updater.checkOncePerDay(settings.autoUpdateCheck)
        }

        FileSetuTheme(settings) {
            Box(Modifier.fillMaxSize()) {
                AnimatedBackground(settings.bgStyle, settings.bgParallax)
                Column(
                    Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // A PC may ask at any time, so the question shows on every screen.
                    UploadQuestions(transfer.pendingUploads)
                    if (showSettings) {
                        SettingsScreen(settings, mb, update, batterySaving, ::openBatterySettings, { showUpdate = true }) { showSettings = false }
                    } else {
                        Header(update, { showUpdate = true }) { showSettings = true }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FsPill(tr("फ़ाइल ट्रांसफ़र", "File transfer"), tab == 0, { tab = 0 }, Modifier.weight(1f))
                            val count = if (mb.stats.totalBooks > 0) " (${mb.stats.givenOutCount}/${mb.stats.totalBooks})" else ""
                            FsPill(tr("MB रजिस्टर", "MB register") + count, tab == 1, { tab = 1 }, Modifier.weight(1f))
                        }
                        if (tab == 0) {
                            TransferScreen(
                                transfer, endpoints, showBatteryHint = batterySaving && !settings.batteryHintHidden,
                                onStart = ::startServer, onStop = { TransferService.stop(this@MainActivity) },
                                onPick = { pickFiles.launch(arrayOf("*/*")) }, onBattery = ::openBatterySettings,
                            )
                        } else {
                            MbScreen(mb)
                        }
                    }
                }
            }
            if (showUpdate) UpdateDialog(update) { showUpdate = false }
        }
    }

    @Composable
    private fun Header(update: UpdateStatus, onUpdate: () -> Unit, onSettings: () -> Unit) {
        val fs = LocalFsColors.current
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Title("FileSetu", fs.accent.fg, style = MaterialTheme.typography.headlineMedium)
                Hint("v${BuildConfig.VERSION_NAME}")
            }
            if (update.news != null) {
                val text = if (update is UpdateStatus.Ready) tr("इंस्टॉल", "Install") else tr("⬇ अपडेट", "⬇ Update")
                FsButton(text, onUpdate, color = fs.success.fg)
            }
            FsOutlined("⚙ " + tr("सेटिंग्स", "Settings"), onSettings)
        }
    }

    private fun startServer() {
        if (AppContainer.transfer.state.value.running) return
        val wanted = listOfNotNull(
            Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU },
            Manifest.permission.WRITE_EXTERNAL_STORAGE.takeIf { Build.VERSION.SDK_INT <= Build.VERSION_CODES.P },
        ).filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isEmpty()) TransferService.start(this) else askPermissions.launch(wanted.toTypedArray())
    }

    private fun takeShare(i: Intent) {
        if (i.action != Intent.ACTION_SEND && i.action != Intent.ACTION_SEND_MULTIPLE) return
        val uris = LinkedHashSet<Uri>()
        IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::addAll)
        IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.let(uris::add)
        i.clipData?.let { c -> (0 until c.itemCount).mapNotNullTo(uris) { c.getItemAt(it).uri } }
        val files = uris.filter { AndroidFiles.mayShare(this, it) }.map(Uri::toString)
        val text = i.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        when {
            files.isNotEmpty() -> {
                AppContainer.transfer.addShared(files, i.type, text)
                toast(trFor(lang, "${files.size} फ़ाइल PC के लिए जोड़ी गई", "${files.size} file(s) added for the PC"))
            }
            AppContainer.transfer.addNote(text, fromPc = false) ->
                toast(trFor(lang, "टेक्स्ट PC के लिए जोड़ा गया", "Text added for the PC"))
            else -> return toast(trFor(lang, "इसमें भेजने लायक कुछ नहीं मिला", "There is nothing to send in this"))
        }
        shares++
        startServer()
    }

    private fun openBatterySettings() {
        runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            .recoverCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }
}
