package app.filesetu.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import app.filesetu.BuildConfig
import app.filesetu.transfer.FileStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdateRelease(
    val versionName: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val apkName: String?,
    val apkUrl: String?,
    val apkSizeBytes: Long,
)

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data class UpToDate(val currentVersion: String, val checkedAt: Long) : UpdateStatus
    data class Available(val release: UpdateRelease) : UpdateStatus
    data class Downloading(
        val release: UpdateRelease,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateStatus {
        val fraction: Float
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
    }
    data class ReadyToInstall(val release: UpdateRelease, val apkFile: File) : UpdateStatus
    data class Error(val messageHi: String, val messageEn: String) : UpdateStatus
}

/**
 * Lightweight, zero-dependency inbuilt app updater backed by GitHub Releases.
 * Checks `Aurobindoji/FileSetu` latest release, streams the signed APK into `cacheDir/updates/`,
 * and launches the system package installer via FileProvider.
 */
class AppUpdater(
    private val ctx: Context,
    private val scope: CoroutineScope,
) {
    private val updatesDir: File = File(ctx.cacheDir, "updates").apply { mkdirs() }
    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status: StateFlow<UpdateStatus> = _status.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    @Volatile
    private var lastCheckMs: Long = 0L

    fun checkOnStartupOnce() {
        if (lastCheckMs > 0L) return
        lastCheckMs = System.currentTimeMillis()
        checkForUpdate(silent = true)
    }

    fun checkIfStale(minIntervalMs: Long = 5 * 60_000L) {
        val now = System.currentTimeMillis()
        if (now - lastCheckMs < minIntervalMs) return
        lastCheckMs = now
        checkForUpdate(silent = true)
    }

    fun checkForUpdate(silent: Boolean = false) {
        if (downloadJob?.isActive == true) return
        lastCheckMs = System.currentTimeMillis()
        checkJob?.cancel()
        checkJob = scope.launch(Dispatchers.IO) {
            if (!silent) {
                _status.value = UpdateStatus.Checking
            }
            try {
                val rel = fetchLatestRelease()
                if (rel == null) {
                    if (!silent) {
                        _status.value = UpdateStatus.UpToDate(BuildConfig.VERSION_NAME, System.currentTimeMillis())
                    }
                    return@launch
                }
                if (isNewerVersion(rel.versionName, BuildConfig.VERSION_NAME)) {
                    val cached = rel.apkName?.let { File(updatesDir, safeFileName(it)) }
                    if (cached != null && cached.exists() && cached.length() > 100_000L &&
                        (rel.apkSizeBytes <= 0L || cached.length() == rel.apkSizeBytes)
                    ) {
                        _status.value = UpdateStatus.ReadyToInstall(rel, cached)
                    } else {
                        _status.value = UpdateStatus.Available(rel)
                    }
                } else if (!silent) {
                    _status.value = UpdateStatus.UpToDate(BuildConfig.VERSION_NAME, System.currentTimeMillis())
                }
            } catch (_: CancellationException) {
                // Ignore
            } catch (e: Throwable) {
                if (!silent) {
                    _status.value = UpdateStatus.Error(
                        messageHi = "अपडेट जांच नहीं हो सकी। इंटरनेट कनेक्शन जाँचें।",
                        messageEn = "Could not check for updates. Check your internet connection.",
                    )
                }
            }
        }
    }

    fun downloadUpdate(release: UpdateRelease) {
        val url = release.apkUrl
        if (url.isNullOrBlank()) {
            _status.value = UpdateStatus.Error(
                messageHi = "इस रिलीज़ में APK फ़ाइल नहीं मिली। कृपया GitHub से डाउनलोड करें।",
                messageEn = "No APK asset found in this release. Please open GitHub.",
            )
            return
        }
        downloadJob?.cancel()
        downloadJob = scope.launch(Dispatchers.IO) {
            updatesDir.mkdirs()
            val fileName = safeFileName(release.apkName ?: "FileSetu-${release.versionName}.apk")
            val target = File(updatesDir, fileName)
            val part = File(updatesDir, "$fileName.part")
            runCatching { part.delete() }

            var conn: HttpURLConnection? = null
            try {
                _status.value = UpdateStatus.Downloading(release, 0L, release.apkSizeBytes)
                conn = openWithRedirects(url)
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("HTTP $code")
                }
                val total = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastEmit = 0L
                val buf = ByteArray(16 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(part).use { out ->
                        while (true) {
                            if (!isActive) throw CancellationException("Download cancelled")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            downloaded += n
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L) {
                                lastEmit = now
                                _status.value = UpdateStatus.Downloading(release, downloaded, total)
                            }
                        }
                        out.flush()
                    }
                }

                if (downloaded < 100_000L) {
                    error("Incomplete APK")
                }

                // Clean older APK files in cacheDir/updates
                updatesDir.listFiles()?.forEach { f ->
                    if (f != part && f != target) runCatching { f.delete() }
                }
                if (target.exists()) runCatching { target.delete() }
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    runCatching { part.delete() }
                }
                _status.value = UpdateStatus.ReadyToInstall(release, target)
            } catch (_: CancellationException) {
                runCatching { part.delete() }
                _status.value = UpdateStatus.Available(release)
            } catch (e: Throwable) {
                runCatching { part.delete() }
                _status.value = UpdateStatus.Error(
                    messageHi = "डाउनलोड विफल हुआ (${e.message ?: "नेटवर्क त्रुटि"})। कृपया दोबारा प्रयास करें।",
                    messageEn = "Download failed (${e.message ?: "network error"}). Please try again.",
                )
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    fun canInstallPackages(context: Context): Boolean =
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /**
     * Launches the Android system package installer for [apkFile].
     * Returns `true` if the installer was launched, or `false` if unknown-app-sources permission
     * still needs to be granted (in which case the settings screen is opened).
     */
    fun installApk(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        if (!canInstallPackages(context)) {
            openInstallPermissionSettings(context)
            return false
        }
        val uri = FileProvider.getUriForFile(context, FileStorage.FILE_PROVIDER_AUTHORITY, apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openReleasePage(context: Context, url: String = RELEASES_PAGE_URL) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun fetchLatestRelease(): UpdateRelease? {
        val conn = openWithRedirects(LATEST_RELEASE_API, accept = "application/vnd.github+json")
        try {
            val code = conn.responseCode
            if (code == 404) return null
            if (code !in 200..299) error("HTTP $code")
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim()
            if (tag.isEmpty()) return null
            val version = tag.removePrefix("v").removePrefix("V").trim()
            val title = json.optString("name", "").ifBlank { "FileSetu v$version" }
            val notes = json.optString("body", "").trim()
            val htmlUrl = json.optString("html_url", RELEASES_PAGE_URL).ifBlank { RELEASES_PAGE_URL }

            var apkName: String? = null
            var apkUrl: String? = null
            var apkSize = 0L
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkName = name
                        apkUrl = a.optString("browser_download_url", "").ifBlank { null }
                        apkSize = a.optLong("size", 0L)
                        break
                    }
                }
            }
            return UpdateRelease(
                versionName = version,
                tagName = tag,
                title = title,
                notes = notes,
                htmlUrl = htmlUrl,
                apkName = apkName,
                apkUrl = apkUrl,
                apkSizeBytes = apkSize,
            )
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun openWithRedirects(initialUrl: String, accept: String? = null): HttpURLConnection {
        var current = initialUrl
        for (hop in 0 until 6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 25_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "FileSetu/${BuildConfig.VERSION_NAME}")
                if (accept != null) setRequestProperty("Accept", accept)
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) error("Redirect without Location")
                current = URL(URL(current), loc).toString()
            } else {
                return conn
            }
        }
        error("Too many redirects")
    }

    private fun safeFileName(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "FileSetu-update.apk" }

    companion object {
        const val LATEST_RELEASE_API = "https://api.github.com/repos/Aurobindoji/FileSetu/releases/latest"
        const val RELEASES_PAGE_URL = "https://github.com/Aurobindoji/FileSetu/releases"

        fun isNewerVersion(remote: String, local: String): Boolean {
            val r = parseVersionParts(remote)
            val l = parseVersionParts(local)
            val max = maxOf(r.size, l.size)
            for (i in 0 until max) {
                val rv = r.getOrElse(i) { 0 }
                val lv = l.getOrElse(i) { 0 }
                if (rv != lv) return rv > lv
            }
            return false
        }

        private fun parseVersionParts(v: String): List<Int> =
            v.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
                .split('.')
                .map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    }
}
