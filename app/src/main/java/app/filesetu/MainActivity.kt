package app.filesetu

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.filesetu.core.AppContainer
import app.filesetu.core.UpdateStatus
import app.filesetu.core.tr
import app.filesetu.core.trFor
import app.filesetu.theme.AnimatedAppBackground
import app.filesetu.theme.FileSetuTheme
import app.filesetu.theme.LocalFsColors
import app.filesetu.theme.MorphePillButton
import app.filesetu.theme.resolveIsDark
import app.filesetu.ui.mb.MbScreen
import app.filesetu.ui.settings.AppUpdateDialog
import app.filesetu.ui.settings.SettingsOverlay
import app.filesetu.ui.transfer.PendingApprovalsBanner
import app.filesetu.ui.transfer.TransferScreen

class MainActivity : ComponentActivity() {
    private val tabSignal = mutableIntStateOf(0)

    private val pickFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        for (u in uris) {
            runCatching {
                contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        AppContainer.transfer.addPickedUris(uris)
        if (!AppContainer.transfer.state.value.running) {
            startServerWithPerms()
        }
    }

    private val requestPerms = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        TransferService.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContainer.init(this)
        AppContainer.updater.checkOncePerDay()
        publishShareShortcut()
        handleIncomingIntent(intent)

        setContent {
            val settings by AppContainer.settings.settings.collectAsState()
            val transferState by AppContainer.transfer.state.collectAsState()
            val mbState by AppContainer.mb.state.collectAsState()
            val endpoints by AppContainer.network.endpoints.collectAsState()
            val updateStatus by AppContainer.updater.status.collectAsState()

            val isDark = resolveIsDark(settings.themeMode)
            LaunchedEffect(isDark) {
                val style = if (isDark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            var selectedTab by rememberSaveable { mutableIntStateOf(0) }
            LaunchedEffect(tabSignal.intValue) {
                if (tabSignal.intValue > 0) {
                    selectedTab = 0
                }
            }

            var showSettings by rememberSaveable { mutableStateOf(false) }
            var showUpdateDialog by rememberSaveable { mutableStateOf(false) }
            var isBatteryOptimized by remember { mutableStateOf(checkBatteryOptimized()) }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val obs = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        isBatteryOptimized = checkBatteryOptimized()
                        AppContainer.network.refresh()
                        AppContainer.updater.checkOncePerDay()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(obs)
                onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
            }

            FileSetuTheme(settings = settings) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AnimatedAppBackground(
                        style = settings.bgStyle,
                        parallax = settings.bgParallax,
                    )

                    if (!showSettings) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp),
                        ) {
                            Spacer(Modifier.height(8.dp))
                            TopAppHeader(
                                updateStatus = updateStatus,
                                onOpenUpdate = { showUpdateDialog = true },
                                onOpenSettings = { showSettings = true },
                            )
                            Spacer(Modifier.height(10.dp))

                            // Morphe Tab Switcher
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                MorphePillButton(
                                    text = tr("फ़ाइल ट्रांसफ़र", "File Transfer"),
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    modifier = Modifier.weight(1f),
                                )
                                val mbLabel = if (mbState.stats.totalBooks > 0) {
                                    tr(
                                        "MB रजिस्टर (${mbState.stats.givenOutCount}/${mbState.stats.totalBooks})",
                                        "MB Register (${mbState.stats.givenOutCount}/${mbState.stats.totalBooks})",
                                    )
                                } else {
                                    tr("MB रजिस्टर", "MB Register")
                                }
                                MorphePillButton(
                                    text = mbLabel,
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            // Global Accept / Reject Banner (visible on ANY tab!)
                            if (transferState.pendingUploads.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                PendingApprovalsBanner(pending = transferState.pendingUploads)
                            }

                            Spacer(Modifier.height(12.dp))

                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                if (selectedTab == 0) {
                                    TransferScreen(
                                        state = transferState,
                                        settings = settings,
                                        endpoints = endpoints,
                                        isBatteryOptimized = isBatteryOptimized,
                                        onStartServer = { startServerWithPerms() },
                                        onStopServer = { TransferService.stop(this@MainActivity) },
                                        onPickFiles = { pickFiles.launch(arrayOf("*/*")) },
                                        onOpenBatterySettings = { openBatteryOptimizationSettings() },
                                    )
                                } else {
                                    MbScreen(mbState = mbState)
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showSettings,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        SettingsOverlay(
                            settings = settings,
                            mbState = mbState,
                            updateStatus = updateStatus,
                            isBatteryOptimized = isBatteryOptimized,
                            onOpenBatterySettings = { openBatteryOptimizationSettings() },
                            onOpenUpdateDialog = { showUpdateDialog = true },
                            onClose = { showSettings = false },
                        )
                    }

                    if (showUpdateDialog) {
                        AppUpdateDialog(
                            status = updateStatus,
                            onDismiss = { showUpdateDialog = false },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun startServerWithPerms() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.WRITE_EXTERNAL_STORAGE
        }
        if (needed.isNotEmpty()) {
            requestPerms.launch(needed.toTypedArray())
        } else {
            TransferService.start(this)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return

        val uris = LinkedHashSet<Uri>()
        if (action == Intent.ACTION_SEND) {
            @Suppress("DEPRECATION")
            val single = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (single != null) uris += single
        } else {
            @Suppress("DEPRECATION")
            val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            list?.forEach { uris += it }
        }
        intent.data?.let { uris += it }
        intent.clipData?.let { cd ->
            for (i in 0 until cd.itemCount) {
                cd.getItemAt(i).uri?.let { uris += it }
            }
        }

        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        var handled = false

        if (uris.isNotEmpty()) {
            handled = true
            val count = uris.size
            AppContainer.transfer.stageAndAddSharedUris(
                uris = uris.toList(),
                hintMime = intent.type,
                linkedText = sharedText,
            )
            val lang = AppContainer.settings.current.lang
            Toast.makeText(
                this,
                trFor(lang, "$count फ़ाइल PC को भेजने के लिए जोड़ी गई", "$count file(s) ready to send to PC"),
                Toast.LENGTH_SHORT,
            ).show()
        } else if (sharedText.isNotEmpty()) {
            handled = true
            AppContainer.transfer.addNote(sharedText, fromPc = false)
            val lang = AppContainer.settings.current.lang
            Toast.makeText(
                this,
                trFor(lang, "टेक्स्ट PC को भेजने के लिए जोड़ा गया", "Text ready to send to PC"),
                Toast.LENGTH_SHORT,
            ).show()
        }

        if (handled) {
            tabSignal.intValue++
            if (!AppContainer.transfer.state.value.running) {
                startServerWithPerms()
            }
        }
    }

    private fun checkBatteryOptimized(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return !pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun openBatteryOptimizationSettings() {
        val req = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(req) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }

    private fun publishShareShortcut() {
        runCatching {
            val shortcut = ShortcutInfoCompat.Builder(this, "share_to_pc")
                .setShortLabel("FileSetu")
                .setLongLabel("FileSetu — PC को भेजें")
                .setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher))
                .setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
                .setCategories(setOf("app.filesetu.category.SHARE_TARGET"))
                .setLongLived(true)
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(this, shortcut)
        }
    }
}

@Composable
private fun TopAppHeader(
    updateStatus: UpdateStatus,
    onOpenUpdate: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val fs = LocalFsColors.current
    val updateBadgeVersion = when (updateStatus) {
        is UpdateStatus.Available -> updateStatus.release.versionName
        is UpdateStatus.Downloading -> updateStatus.release.versionName
        is UpdateStatus.ReadyToInstall -> updateStatus.release.versionName
        else -> null
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "FileSetu",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = fs.accent,
                )
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium,
                    color = fs.textMuted,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
            Text(
                text = tr("PC ↔ फ़ोन ट्रांसफ़र व MB रजिस्टर", "PC ↔ phone transfer & MB register"),
                style = MaterialTheme.typography.bodySmall,
                color = fs.textMuted,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (updateBadgeVersion != null) {
                val updateBtnLabel = when (updateStatus) {
                    is UpdateStatus.Downloading -> tr("⬇ डाउनलोड...", "⬇ Updating...")
                    is UpdateStatus.ReadyToInstall -> tr("📦 इंस्टॉल", "📦 Install")
                    else -> tr("⬇ अपडेट", "⬇ Update")
                }
                Button(
                    onClick = onOpenUpdate,
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = fs.success,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                ) {
                    Text(
                        text = updateBtnLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            OutlinedButton(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, fs.cardBorder),
                contentPadding = PaddingValues(
                    horizontal = if (updateBadgeVersion != null) 10.dp else 14.dp,
                    vertical = 8.dp,
                ),
            ) {
                Text(
                    text = "⚙ ${tr("सेटिंग्स", "Settings")}",
                    style = MaterialTheme.typography.labelLarge,
                    color = fs.accent,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
