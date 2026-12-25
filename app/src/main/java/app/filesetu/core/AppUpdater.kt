package app.filesetu.core

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.filesetu.BuildConfig
import app.filesetu.transfer.AndroidFiles
import app.filesetu.transfer.Names
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Release(val version: String, val notes: String, val apkName: String, val apkUrl: String, val size: Long) {
    fun toJson(): String = JSONObject().put("versionName", version).put("notes", notes)
        .put("apkName", apkName).put("apkUrl", apkUrl).put("apkSizeBytes", size).toString()

    companion object {
        /** Also reads what version 1.0 remembered. */
        fun fromJson(s: String): Release? = runCatching {
            val o = JSONObject(s)
            Release(o.getString("versionName"), o.optString("notes"), o.optString("apkName"), o.optString("apkUrl"), o.optLong("apkSizeBytes"))
        }.getOrNull()
    }
}

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data object UpToDate : UpdateStatus
    data class Available(val release: Release) : UpdateStatus
    data class Downloading(val release: Release, val done: Long) : UpdateStatus
    data class Ready(val release: Release, val apk: File) : UpdateStatus
    data class Failed(val hi: String, val en: String) : UpdateStatus

    /** The new version, when there is one. */
    val news: Release?
        get() = when (this) {
            is Available -> release
            is Downloading -> release
            is Ready -> release
            else -> null
        }
}

/** Updates from the app's own GitHub releases. Nothing about the phone or the user is sent. */
class AppUpdater(private val ctx: Context, private val prefs: SharedPreferences, private val scope: CoroutineScope) {
    private val dir = File(ctx.cacheDir, "updates")
    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status: StateFlow<UpdateStatus> = _status.asStateFlow()
    private var job: Job? = null

    /** What an earlier check found stays visible; a new check runs once a day, if the user wants that. */
    fun checkOncePerDay(allowed: Boolean) {
        if (_status.value == UpdateStatus.Idle) {
            prefs.getString(KEY_RELEASE, null)?.let(Release::fromJson)?.let { if (isNewer(it.version, BuildConfig.VERSION_NAME)) found(it) }
        }
        if (allowed && prefs.getString(KEY_DAY, "") != Formatters.todayKey()) check(silent = true)
    }

    private fun found(r: Release) {
        val apk = File(dir, Names.safe(r.apkName))
        _status.value = if (r.apkName.isNotEmpty() && problemWith(apk, r) == null) UpdateStatus.Ready(r, apk) else UpdateStatus.Available(r)
    }

    fun check(silent: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch {
            if (!silent) _status.value = UpdateStatus.Checking
            try {
                val r = latest()
                prefs.edit().putString(KEY_DAY, Formatters.todayKey()).apply()
                if (r != null && isNewer(r.version, BuildConfig.VERSION_NAME)) {
                    prefs.edit().putString(KEY_RELEASE, r.toJson()).apply()
                    found(r)
                } else {
                    prefs.edit().remove(KEY_RELEASE).apply()
                    _status.value = if (silent) UpdateStatus.Idle else UpdateStatus.UpToDate
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!silent) _status.value = UpdateStatus.Failed("अपडेट की जाँच नहीं हो सकी। इंटरनेट देखें।", "Could not check for updates. Is the internet on?")
            }
        }
    }

    private fun latest(): Release? {
        val c = open(API)
        try {
            if (c.responseCode == 404) return null
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val o = JSONObject(c.inputStream.use { it.reader().readText() })
            val assets = o.optJSONArray("assets")
            val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") }
            return Release(
                version = o.getString("tag_name").trimStart('v', 'V'),
                notes = o.optString("body").trim(),
                apkName = apk?.optString("name").orEmpty(),
                apkUrl = apk?.optString("browser_download_url").orEmpty(),
                size = apk?.optLong("size") ?: 0,
            )
        } finally {
            c.disconnect()
        }
    }

    fun download(r: Release) {
        job?.cancel()
        job = scope.launch {
            val apk = File(dir, Names.safe(r.apkName))
            val part = File(dir, "${apk.name}.part")
            try {
                if (r.apkUrl.isEmpty()) throw IOException("no APK in this release")
                _status.value = UpdateStatus.Downloading(r, 0)
                dir.deleteRecursively()
                dir.mkdirs()
                val c = open(r.apkUrl)
                try {
                    if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
                    c.inputStream.use { input ->
                        part.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L
                            var told = 0L
                            while (true) {
                                ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                if (done - told > 100_000) {
                                    told = done
                                    _status.value = UpdateStatus.Downloading(r, done)
                                }
                            }
                        }
                    }
                } finally {
                    c.disconnect()
                }
                problemWith(part, r)?.let { throw IOException(it) }
                if (!part.renameTo(apk)) throw IOException("rename")
                _status.value = UpdateStatus.Ready(r, apk)
            } catch (e: CancellationException) {
                part.delete()
                _status.value = UpdateStatus.Available(r)
                throw e
            } catch (e: Exception) {
                part.delete()
                _status.value = UpdateStatus.Failed("डाउनलोड नहीं हो सका (${e.message})।", "The download failed (${e.message}).")
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    /** Null for a complete APK of FileSetu, newer than this one and signed with the same key. */
    private fun problemWith(apk: File, r: Release): String? {
        if (!apk.isFile) return "missing"
        if (r.size > 0 && apk.length() != r.size) return "incomplete"
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val new = pm.getPackageArchiveInfo(apk.path, flag) ?: return "not an APK"
        if (new.packageName != ctx.packageName) return "another app"
        val signers = signers(new)
        return if (signers.isEmpty() || signers != signers(pm.getPackageInfo(ctx.packageName, flag))) "another signature" else null
    }

    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo): Set<String> {
        val all = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) p.signingInfo?.apkContentsSigners else p.signatures
        return all.orEmpty().map { it.toCharsString() }.toSet()
    }

    /** Follows redirects itself, but only from GitHub to GitHub and only over HTTPS. */
    private fun open(address: String): HttpURLConnection {
        var url = URL(address)
        repeat(6) {
            if (!trusted(url)) throw IOException("unexpected address ${url.host}")
            val c = url.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 6_000
            c.readTimeout = 25_000
            c.setRequestProperty("User-Agent", "FileSetu")
            if (c.responseCode !in 300..399) return c
            url = URL(url, c.getHeaderField("Location") ?: throw IOException("redirect to nowhere"))
            c.disconnect()
        }
        throw IOException("too many redirects")
    }

    // ---- installing: Android shows its own question

    fun canInstall(): Boolean = ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(from: Context) {
        runCatching { from.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))) }
    }

    fun install(from: Context, apk: File): Boolean = runCatching {
        from.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(AndroidFiles.share(ctx, apk), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }.isSuccess

    companion object {
        const val PAGE = "https://github.com/Aurobindoji/FileSetu/releases"
        private const val API = "https://api.github.com/repos/Aurobindoji/FileSetu/releases/latest"
        private const val KEY_DAY = "upd_last_check_day"
        private const val KEY_RELEASE = "upd_cached_release"

        internal fun trusted(u: URL): Boolean {
            val h = u.host.lowercase()
            return u.protocol == "https" && listOf("github.com", "githubusercontent.com").any { h == it || h.endsWith(".$it") }
        }

        internal fun isNewer(remote: String, local: String): Boolean {
            fun parts(v: String) = v.trim().trimStart('v', 'V').substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val (r, l) = parts(remote) to parts(local)
            for (i in 0 until maxOf(r.size, l.size)) {
                val d = r.getOrElse(i) { 0 } - l.getOrElse(i) { 0 }
                if (d != 0) return d > 0
            }
            return false
        }
    }
}
