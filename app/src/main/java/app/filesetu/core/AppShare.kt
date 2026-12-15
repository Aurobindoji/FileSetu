package app.filesetu.core

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.FileProvider
import app.filesetu.BuildConfig
import java.io.File

/**
 * "Share app": copies this app's own installed APK to a private cache folder as
 * FileSetu-<version>.apk and hands only that one file to the system share sheet (read-only grant).
 */
object AppShare {
    private const val DIR = "app_share"
    private const val AUTHORITY = "app.filesetu.files"
    private const val APK_MIME = "application/vnd.android.package-archive"

    /** Labels come from the caller (tr() is composable): chooser title, share error, copy error. */
    fun shareApk(ctx: Context, chooserTitle: String, shareFailed: String, prepareFailed: String) {
        val app = ctx.applicationContext
        val main = Handler(Looper.getMainLooper())
        Thread {
            val result = runCatching {
                val src = File(app.applicationInfo.sourceDir)
                val dir = File(app.cacheDir, DIR).apply { mkdirs() }
                val name = "FileSetu-${BuildConfig.VERSION_NAME}.apk"
                // Keep only the current version's copy.
                dir.listFiles()?.forEach { if (it.name != name) it.delete() }
                val out = File(dir, name)
                if (!out.exists() || out.length() != src.length() || out.lastModified() < src.lastModified()) {
                    val tmp = File(dir, "$name.part")
                    src.inputStream().use { input -> tmp.outputStream().use { input.copyTo(it, 256 * 1024) } }
                    if (out.exists()) out.delete()
                    if (!tmp.renameTo(out)) error("rename failed")
                }
                FileProvider.getUriForFile(app, AUTHORITY, out) to name
            }
            main.post {
                result.onSuccess { (uri, name) ->
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = APK_MIME
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TITLE, name)
                        clipData = ClipData.newRawUri(name, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(send, chooserTitle).apply {
                        if (ctx !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { ctx.startActivity(chooser) }.onFailure {
                        Toast.makeText(app, shareFailed, Toast.LENGTH_SHORT).show()
                    }
                }.onFailure {
                    Toast.makeText(app, prepareFailed, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }
}
