package app.filesetu.ui.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.filesetu.BuildConfig
import app.filesetu.core.AppContainer
import app.filesetu.core.Formatters
import app.filesetu.core.LocalLang
import app.filesetu.core.UpdateStatus
import app.filesetu.core.tr
import app.filesetu.core.trFor
import app.filesetu.theme.LocalFsColors
import java.io.File

@Composable
fun AppUpdateDialog(
    status: UpdateStatus,
    onDismiss: () -> Unit,
) {
    val fs = LocalFsColors.current
    val ctx = LocalContext.current
    val lang = LocalLang.current
    var waitingForInstallPerm by remember { mutableStateOf(false) }
    var autoLaunchedFile by remember { mutableStateOf<String?>(null) }

    fun launchInstall(apkFile: File) {
        val launched = AppContainer.updater.installApk(ctx, apkFile)
        if (!launched) {
            waitingForInstallPerm = true
            Toast.makeText(
                ctx,
                trFor(
                    lang,
                    "कृपया 'इस स्रोत से अनुमति दें' चालू करें, फिर वापस आएँ।",
                    "Please enable 'Allow from this source', then return to install.",
                ),
                Toast.LENGTH_LONG,
            ).show()
        } else {
            waitingForInstallPerm = false
        }
    }

    // Automatically launch installer as soon as download completes while dialog is open
    LaunchedEffect(status) {
        if (status is UpdateStatus.ReadyToInstall && autoLaunchedFile != status.apkFile.absolutePath) {
            autoLaunchedFile = status.apkFile.absolutePath
            if (AppContainer.updater.canInstallPackages(ctx)) {
                launchInstall(status.apkFile)
            }
        }
    }

    // Resume install automatically if user just returned from Unknown App Sources settings
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, status, waitingForInstallPerm) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && waitingForInstallPerm && status is UpdateStatus.ReadyToInstall) {
                if (AppContainer.updater.canInstallPackages(ctx)) {
                    waitingForInstallPerm = false
                    launchInstall(status.apkFile)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    AlertDialog(
        onDismissRequest = {
            if (status !is UpdateStatus.Downloading) onDismiss()
        },
        title = {
            val titleText = when (status) {
                is UpdateStatus.Checking -> tr("🔄 अपडेट जाँच हो रही है...", "🔄 Checking for Updates...")
                is UpdateStatus.UpToDate -> tr("✅ ऐप अप-टू-डेट है", "✅ App is Up to Date")
                is UpdateStatus.Available -> tr("⬇ नया अपडेट उपलब्ध!", "⬇ New Update Available!")
                is UpdateStatus.Downloading -> tr("⬇ अपडेट डाउनलोड हो रहा है...", "⬇ Downloading Update...")
                is UpdateStatus.ReadyToInstall -> tr("📦 अपडेट इंस्टॉल के लिए तैयार", "📦 Ready to Install Update")
                is UpdateStatus.Error -> tr("⚠ अपडेट त्रुटि", "⚠ Update Error")
                UpdateStatus.Idle -> tr("🔄 ऐप अपडेट", "🔄 App Update")
            }
            Text(
                text = titleText,
                fontWeight = FontWeight.Bold,
                color = when (status) {
                    is UpdateStatus.UpToDate, is UpdateStatus.ReadyToInstall -> fs.success
                    is UpdateStatus.Error -> fs.danger
                    else -> fs.textPrimary
                },
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (status) {
                    is UpdateStatus.Idle -> {
                        Text(
                            text = tr(
                                "वर्तमान वर्ज़न: FileSetu v${BuildConfig.VERSION_NAME}",
                                "Current version: FileSetu v${BuildConfig.VERSION_NAME}",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = fs.textPrimary,
                        )
                    }

                    is UpdateStatus.Checking -> {
                        Text(
                            text = tr(
                                "GitHub से FileSetu का नवीनतम वर्ज़न जाँचा जा रहा है...",
                                "Checking GitHub for the latest FileSetu release...",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = fs.textMuted,
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    is UpdateStatus.UpToDate -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = fs.successBg,
                            border = BorderStroke(1.dp, fs.success),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = tr(
                                    "आप FileSetu का नवीनतम वर्ज़न (v${status.currentVersion}) उपयोग कर रहे हैं।",
                                    "You are already running the latest version of FileSetu (v${status.currentVersion}).",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = fs.success,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    is UpdateStatus.Available -> {
                        val rel = status.release
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = fs.accentContainer,
                            border = BorderStroke(1.dp, fs.accentBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}  →  v${rel.versionName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = fs.accent,
                                )
                                if (rel.apkSizeBytes > 0L) {
                                    Text(
                                        text = tr(
                                            "APK आकार: ${Formatters.formatBytes(rel.apkSizeBytes)}",
                                            "APK size: ${Formatters.formatBytes(rel.apkSizeBytes)}",
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fs.textMuted,
                                    )
                                }
                            }
                        }
                        if (rel.notes.isNotBlank()) {
                            Text(
                                text = tr("नए बदलाव:", "What's new:"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = fs.textPrimary,
                            )
                            Text(
                                text = rel.notes.take(1200),
                                style = MaterialTheme.typography.bodySmall,
                                color = fs.textMuted,
                            )
                        }
                    }

                    is UpdateStatus.Downloading -> {
                        val rel = status.release
                        val pct = if (status.fraction >= 0f) (status.fraction * 100f).toInt() else -1
                        Text(
                            text = tr(
                                "FileSetu v${rel.versionName} डाउनलोड हो रहा है...",
                                "Downloading FileSetu v${rel.versionName}...",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = fs.textPrimary,
                        )
                        if (status.fraction >= 0f) {
                            LinearProgressIndicator(
                                progress = { status.fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val sizeLine = if (status.totalBytes > 0L) {
                                "${Formatters.formatBytes(status.downloadedBytes)} / ${Formatters.formatBytes(status.totalBytes)}"
                            } else {
                                Formatters.formatBytes(status.downloadedBytes)
                            }
                            Text(sizeLine, style = MaterialTheme.typography.labelSmall, color = fs.textMuted)
                            if (pct >= 0) {
                                Text("$pct%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = fs.accent)
                            }
                        }
                    }

                    is UpdateStatus.ReadyToInstall -> {
                        val rel = status.release
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = fs.successBg,
                            border = BorderStroke(1.dp, fs.success),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = tr(
                                    "FileSetu v${rel.versionName} डाउनलोड हो चुका है। नीचे 'इंस्टॉल करें' दबाएँ (आपका पूरा MB डेटा और सेटिंग्स सुरक्षित रहेंगी)।",
                                    "FileSetu v${rel.versionName} is downloaded. Tap 'Install Now' below (all your MB data and settings stay intact).",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = fs.success,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    is UpdateStatus.Error -> {
                        Text(
                            text = tr(status.messageHi, status.messageEn),
                            style = MaterialTheme.typography.bodySmall,
                            color = fs.danger,
                        )
                        Spacer(Modifier.height(2.dp))
                        OutlinedButton(
                            onClick = { AppContainer.updater.openReleasePage(ctx) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(tr("🌐 GitHub Releases खोलें", "🌐 Open GitHub Releases"))
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (status) {
                is UpdateStatus.Available -> {
                    Button(
                        onClick = { AppContainer.updater.downloadUpdate(status.release) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = fs.success,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(tr("⬇ डाउनलोड व इंस्टॉल", "⬇ Download & Install"))
                    }
                }

                is UpdateStatus.ReadyToInstall -> {
                    Button(
                        onClick = { launchInstall(status.apkFile) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = fs.success,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(tr("📦 इंस्टॉल करें", "📦 Install Now"))
                    }
                }

                is UpdateStatus.Error, UpdateStatus.Idle, is UpdateStatus.UpToDate -> {
                    Button(onClick = { AppContainer.updater.checkForUpdate(silent = false) }) {
                        Text(tr("🔄 फिर जाँचें", "🔄 Check Again"))
                    }
                }

                is UpdateStatus.Downloading -> {
                    TextButton(onClick = { AppContainer.updater.cancelDownload() }) {
                        Text(tr("रद्द करें", "Cancel"), color = fs.danger)
                    }
                }

                is UpdateStatus.Checking -> Unit
            }
        },
        dismissButton = {
            if (status !is UpdateStatus.Downloading) {
                TextButton(onClick = onDismiss) {
                    Text(tr("बंद करें", "Close"))
                }
            }
        },
    )
}
