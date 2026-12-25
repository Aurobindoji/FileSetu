package app.filesetu.core

import android.app.Activity
import android.app.DownloadManager
import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.filesetu.BuildConfig
import app.filesetu.transfer.AndroidFiles
import app.filesetu.transfer.PhonePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

fun Context.toast(text: String, long: Boolean = false) =
    Toast.makeText(this, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

private fun Context.tryStart(i: Intent): Boolean = runCatching { startActivity(i) }.isSuccess

fun Context.openLink(url: String) = tryStart(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

fun Context.copyText(text: String) =
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("FileSetu", text))

private fun Context.typeOf(uri: Uri, hint: String?): String =
    listOf(runCatching { contentResolver.getType(uri) }.getOrNull(), hint).firstOrNull { !it.isNullOrBlank() } ?: "*/*"

fun Context.openFile(uri: String, mime: String? = null): Boolean {
    val u = Uri.parse(uri)
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(u, typeOf(u, mime)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return tryStart(Intent.createChooser(view, null))
}

fun Context.shareFile(uri: Uri, name: String, mime: String? = null): Boolean {
    val send = Intent(Intent.ACTION_SEND)
        .setType(typeOf(uri, mime))
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(name, uri) // some apps only get the permission this way
    return tryStart(Intent.createChooser(send, name))
}

fun Context.shareText(text: String, title: String) =
    tryStart(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), title))

/** Shows the folder in the phone's file manager. False when no app can, or the folder is not known. */
fun Context.openFolderOf(displayPath: String): Boolean {
    val folder = PhonePaths.folderDocument(displayPath) ?: return false
    return tryStart(Intent(Intent.ACTION_VIEW).setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR)) ||
        tryStart(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
}

/** Writes [bytes] to a private folder and shares the file. Old exports are deleted: they hold names and phone numbers. */
suspend fun Context.shareExport(name: String, mime: String, write: (File) -> Unit) {
    val file = withContext(Dispatchers.IO) {
        val dir = File(cacheDir, "exports").apply { deleteRecursively(); mkdirs() }
        File(dir, name).also(write)
    }
    shareFile(AndroidFiles.share(this, file), name, mime)
}

/** Shares this app itself, as an APK file. */
suspend fun Context.shareApp() {
    val file = withContext(Dispatchers.IO) {
        val dir = File(cacheDir, "app_share").apply { deleteRecursively(); mkdirs() }
        File(applicationInfo.sourceDir).copyTo(File(dir, "FileSetu-${BuildConfig.VERSION_NAME}.apk"))
    }
    shareFile(AndroidFiles.share(this, file), file.name, "application/vnd.android.package-archive")
}

/**
 * Runs an action only after the phone's screen lock was entered. Phones without a screen lock have
 * nothing to ask for, so there the action runs at once.
 */
@Composable
fun rememberScreenLock(): (title: String, action: () -> Unit) -> Unit {
    val ctx = LocalContext.current
    val lang = LocalLang.current
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val action = waiting
        waiting = null
        if (result.resultCode == Activity.RESULT_OK) action?.invoke()
        else ctx.toast(trFor(lang, "फ़ोन लॉक से पुष्टि नहीं हुई", "Not confirmed with the screen lock"))
    }
    return { title, action ->
        val km = ctx.getSystemService(KeyguardManager::class.java)
        if (!km.isDeviceSecure) action() else {
            @Suppress("DEPRECATION")
            val ask = km.createConfirmDeviceCredentialIntent(title, trFor(lang, "फ़ोन के स्क्रीन लॉक से पुष्टि करें", "Confirm with the phone's screen lock"))
            waiting = action
            if (ask == null || runCatching { launcher.launch(ask) }.isFailure) {
                waiting = null // never go on without the question
                ctx.toast(trFor(lang, "स्क्रीन लॉक नहीं खुल सका", "The screen lock could not be opened"))
            }
        }
    }
}
