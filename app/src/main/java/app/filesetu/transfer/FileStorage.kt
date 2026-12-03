package app.filesetu.transfer

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.UUID

object FileStorage {
    const val SUBDIR = "FileSetu"
    const val STAGED_DIR = "shared_outbox"
    const val FILE_PROVIDER_AUTHORITY = "app.filesetu.files"

    private val BAD_CHARS = Regex("""[\\/:*?"<>|\p{Cntrl}]""")

    fun safeName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(BAD_CHARS, "_")
            .trim(' ', '.')
            .ifBlank { "file" }
        if (base.length <= 150) return base
        val dot = base.lastIndexOf('.')
        val ext = if (dot in (base.length - 10) until base.length) base.substring(dot) else ""
        return base.take(150 - ext.length) + ext
    }

    fun stagedDir(ctx: Context): File = File(ctx.cacheDir, STAGED_DIR).apply { mkdirs() }

    fun cleanupStagedDir(ctx: Context) {
        runCatching {
            val d = File(ctx.cacheDir, STAGED_DIR)
            if (d.exists()) d.listFiles()?.forEach { it.delete() }
        }
    }

    /**
     * Ensures a FileProvider URI (owned by app.filesetu.files) for clipboard/share interoperability.
     */
    fun ensureFileProviderUri(ctx: Context, uri: Uri, name: String, stagedPath: String?): Uri {
        if (!stagedPath.isNullOrBlank()) {
            val existing = File(stagedPath)
            if (existing.exists() && existing.length() > 0) {
                return FileProvider.getUriForFile(ctx, FILE_PROVIDER_AUTHORITY, existing)
            }
        }
        if (uri.authority == FILE_PROVIDER_AUTHORITY) return uri
        return runCatching {
            val copyFile = File(stagedDir(ctx), "clip_${System.currentTimeMillis()}_${safeName(name)}")
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(copyFile).use { out -> input.copyTo(out, 64 * 1024) }
            }
            FileProvider.getUriForFile(ctx, FILE_PROVIDER_AUTHORITY, copyFile)
        }.getOrDefault(uri)
    }

    /**
     * Copies full file bytes from [srcUri] into user-chosen destination [dstUri].
     */
    fun copyUriToDestination(ctx: Context, srcUri: Uri, dstUri: Uri): Boolean = runCatching {
        ctx.contentResolver.openInputStream(srcUri)?.use { input ->
            ctx.contentResolver.openOutputStream(dstUri)?.use { out ->
                input.copyTo(out, 64 * 1024)
            } ?: return false
        } ?: return false
        true
    }.getOrDefault(false)

    /**
     * Stages a shared content URI into cacheDir/shared_outbox so temporary share-grant
     * permissions from WhatsApp/Telegram/Scanners cannot expire before PC downloads.
     */
    fun stageSharedUri(ctx: Context, uri: Uri, hintMime: String?): OutFile {
        val id = UUID.randomUUID().toString().take(8)
        val meta = queryMeta(ctx, uri, hintMime)
        val displayPath = resolveDisplayPath(ctx, uri, meta.name, meta.size, meta.mime)
        val stagedFile = File(stagedDir(ctx), "${id}_${meta.name}")
        return try {
            val copiedBytes = ctx.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(stagedFile).use { out ->
                    input.copyTo(out, 64 * 1024)
                }
            } ?: throw IllegalStateException("Cannot open input stream")
            val providerUri = FileProvider.getUriForFile(ctx, FILE_PROVIDER_AUTHORITY, stagedFile)
            OutFile(
                id = id,
                uri = providerUri,
                name = meta.name,
                size = if (copiedBytes > 0) copiedBytes else meta.size,
                mime = meta.mime,
                sourcePath = displayPath,
                stagedFilePath = stagedFile.absolutePath,
            )
        } catch (_: Throwable) {
            runCatching { stagedFile.delete() }
            OutFile(
                id = id,
                uri = uri,
                name = meta.name,
                size = meta.size,
                mime = meta.mime,
                sourcePath = displayPath,
                stagedFilePath = null,
            )
        }
    }

    fun resolvePickedUri(ctx: Context, uri: Uri): OutFile {
        val id = UUID.randomUUID().toString().take(8)
        val meta = queryMeta(ctx, uri, null)
        val displayPath = resolveDisplayPath(ctx, uri, meta.name, meta.size, meta.mime)
        return OutFile(
            id = id,
            uri = uri,
            name = meta.name,
            size = meta.size,
            mime = meta.mime,
            sourcePath = displayPath,
        )
    }

    /**
     * Resolves the maximum possible full phone path (folder + filename) for SAF, MediaStore,
     * file://, WhatsApp/Telegram, or third-party FileProvider URIs.
     */
    fun resolveDisplayPath(
        ctx: Context,
        uri: Uri,
        fileName: String,
        size: Long = -1L,
        mime: String = "",
    ): String {
        fun prettifyFsPath(raw: String, includeFileIfMissing: Boolean = true): String {
            val clean = raw.trim()
                .removePrefix("/storage/emulated/0/")
                .removePrefix("/storage/emulated/0")
                .removePrefix("/sdcard/")
                .removePrefix("/sdcard")
                .trim('/')
            val base = if (clean.isEmpty()) "Internal storage" else "Internal storage/$clean"
            return if (includeFileIfMissing && fileName.isNotBlank() && !base.endsWith(fileName, ignoreCase = true)) {
                "$base/$fileName"
            } else base
        }

        // 1. Direct file:// URI
        if (uri.scheme.equals("file", ignoreCase = true)) {
            uri.path?.let { return prettifyFsPath(it, includeFileIfMissing = false) }
        }

        // 2. DocumentsContract SAF URIs (Choose files / Files app / Downloads)
        if (DocumentsContract.isDocumentUri(ctx, uri)) {
            val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull().orEmpty()
            when (uri.authority) {
                "com.android.externalstorage.documents" -> {
                    val split = docId.split(':', limit = 2)
                    if (split.size == 2) {
                        val vol = if (split[0].equals("primary", ignoreCase = true)) "Internal storage" else split[0]
                        val rel = split[1].trim('/')
                        return if (rel.isNotEmpty()) "$vol/$rel" else "$vol/$fileName"
                    }
                }
                "com.android.providers.downloads.documents" -> {
                    if (docId.startsWith("raw:")) {
                        return prettifyFsPath(docId.removePrefix("raw:"), includeFileIfMissing = false)
                    }
                    val numId = docId.removePrefix("msf:").toLongOrNull()
                    if (numId != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        queryMediaPath(ctx, MediaStore.Downloads.EXTERNAL_CONTENT_URI, numId, fileName)?.let { return it }
                    }
                    return "Internal storage/Download/$fileName"
                }
                "com.android.providers.media.documents" -> {
                    val split = docId.split(':', limit = 2)
                    val numId = split.getOrNull(1)?.toLongOrNull()
                    if (numId != null) {
                        val baseUri = when (split[0]) {
                            "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                            "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                            else -> MediaStore.Files.getContentUri("external")
                        }
                        queryMediaPath(ctx, baseUri, numId, fileName)?.let { return it }
                    }
                }
            }
        }

        // 3. Direct MediaStore or content provider exposing RELATIVE_PATH / _data
        queryDirectContentPath(ctx, uri)?.let { return prettifyFsPath(it) }

        // 4. Lookup real indexed location in MediaStore by filename (+ size match)
        queryMediaStoreByName(ctx, fileName, size)?.let { return it }

        // 5. Known messaging / cloud apps with opaque FileProvider URIs (e.g. WhatsApp /item/<uuid>)
        val auth = uri.authority.orEmpty().lowercase()
        if (auth.contains("com.whatsapp.w4b")) {
            val sub = whatsappMediaSubfolder(mime, fileName, business = true)
            return "Internal storage/Android/media/com.whatsapp.w4b/WhatsApp Business/Media/$sub/$fileName"
        }
        if (auth.contains("com.whatsapp")) {
            val sub = whatsappMediaSubfolder(mime, fileName, business = false)
            return "Internal storage/Android/media/com.whatsapp/WhatsApp/Media/$sub/$fileName"
        }
        if (auth.contains("org.telegram.messenger")) {
            val sub = telegramMediaSubfolder(mime, fileName)
            return "Internal storage/Android/data/org.telegram.messenger/files/Telegram/$sub/$fileName"
        }

        // 6. Generic FileProvider path fallback — preserve full path segments
        val rawPath = Uri.decode(uri.path.orEmpty()).trim('/')
        val stripped = rawPath
            .removePrefix("external_files/")
            .removePrefix("external_storage_root/")
            .removePrefix("external/")
            .removePrefix("root/storage/emulated/0/")
            .removePrefix("storage/emulated/0/")
            .trim('/')

        val knownFolders = listOf("Download", "Documents", "DCIM", "Pictures", "Movies", "Music", "WhatsApp", "Android/media", "Android/data")
        if (knownFolders.any { stripped.startsWith(it, ignoreCase = true) }) {
            return prettifyFsPath(stripped)
        }

        val appLabel = resolveProviderAppLabel(ctx, uri.authority.orEmpty())
        return when {
            appLabel != null && stripped.isNotEmpty() -> "$appLabel / $stripped"
            appLabel != null -> "$appLabel / $fileName"
            stripped.isNotEmpty() -> stripped
            else -> "Internal storage/$fileName"
        }
    }

    private fun whatsappMediaSubfolder(mime: String, fileName: String, business: Boolean): String {
        val prefix = if (business) "WhatsApp Business " else "WhatsApp "
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when {
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "heic") -> "${prefix}Images"
            mime.startsWith("video/") || ext in setOf("mp4", "mkv", "mov", "3gp") -> "${prefix}Video"
            mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "ogg", "opus", "wav", "aac") -> "${prefix}Audio"
            else -> "${prefix}Documents"
        }
    }

    private fun telegramMediaSubfolder(mime: String, fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when {
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp") -> "Telegram Images"
            mime.startsWith("video/") || ext in setOf("mp4", "mkv", "mov") -> "Telegram Video"
            mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "ogg", "wav") -> "Telegram Audio"
            else -> "Telegram Documents"
        }
    }

    private fun queryMediaStoreByName(ctx: Context, fileName: String, size: Long): String? {
        if (fileName.isBlank()) return null
        return runCatching {
            val table = MediaStore.Files.getContentUri("external")
            val cols = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                arrayOf(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    MediaStore.MediaColumns.DATA,
                    MediaStore.MediaColumns.SIZE,
                )
            } else {
                arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE)
            }
            var bestPath: String? = null
            ctx.contentResolver.query(
                table,
                cols,
                "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(fileName),
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    var candidate: String? = null
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val ri = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                        if (ri >= 0 && !c.isNull(ri)) {
                            val rel = c.getString(ri).trim('/')
                            if (rel.isNotEmpty()) candidate = "Internal storage/$rel/$fileName"
                        }
                    }
                    if (candidate == null) {
                        val di = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                        if (di >= 0 && !c.isNull(di)) {
                            val data = c.getString(di)
                            if (!data.isNullOrBlank()) {
                                val clean = data.removePrefix("/storage/emulated/0/").removePrefix("/storage/emulated/0").trim('/')
                                candidate = if (clean.isEmpty()) "Internal storage/$fileName" else "Internal storage/$clean"
                            }
                        }
                    }
                    if (candidate != null) {
                        val si = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                        val rowSize = if (si >= 0 && !c.isNull(si)) c.getLong(si) else -1L
                        if (size > 0 && rowSize == size) return candidate
                        if (bestPath == null) bestPath = candidate
                    }
                }
            }
            bestPath
        }.getOrNull()
    }

    private fun queryMediaPath(ctx: Context, tableUri: Uri, id: Long, fileName: String): String? = runCatching {
        val cols = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DATA)
        } else {
            arrayOf(MediaStore.MediaColumns.DATA)
        }
        ctx.contentResolver.query(tableUri, cols, "${MediaStore.MediaColumns._ID}=?", arrayOf(id.toString()), null)?.use { c ->
            if (c.moveToFirst()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val ri = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                    if (ri >= 0 && !c.isNull(ri)) {
                        val rel = c.getString(ri).trim('/')
                        if (rel.isNotEmpty()) return "Internal storage/$rel/$fileName"
                    }
                }
                val di = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                if (di >= 0 && !c.isNull(di)) {
                    val data = c.getString(di)
                    if (!data.isNullOrBlank()) {
                        val clean = data.removePrefix("/storage/emulated/0/").removePrefix("/storage/emulated/0").trim('/')
                        return if (clean.isEmpty()) "Internal storage/$fileName" else "Internal storage/$clean"
                    }
                }
            }
        }
        null
    }.getOrNull()

    private fun queryDirectContentPath(ctx: Context, uri: Uri): String? = runCatching {
        val cols = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DATA)
        } else {
            arrayOf(MediaStore.MediaColumns.DATA)
        }
        ctx.contentResolver.query(uri, cols, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val ri = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                    if (ri >= 0 && !c.isNull(ri)) {
                        val rel = c.getString(ri).trim('/')
                        if (rel.isNotEmpty()) return rel
                    }
                }
                val di = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                if (di >= 0 && !c.isNull(di)) {
                    val data = c.getString(di)
                    if (!data.isNullOrBlank() && data.startsWith("/")) {
                        return data
                    }
                }
            }
        }
        null
    }.getOrNull()

    private fun resolveProviderAppLabel(ctx: Context, authority: String): String? {
        if (authority.isBlank()) return null
        return runCatching {
            val pm = ctx.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveContentProvider(authority, PackageManager.ComponentInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveContentProvider(authority, 0)
            }
            val appInfo = info?.applicationInfo ?: return null
            pm.getApplicationLabel(appInfo).toString().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private data class UriMeta(val name: String, val size: Long, val mime: String)

    private fun queryMeta(ctx: Context, uri: Uri, hintMime: String?): UriMeta {
        var name: String? = null
        var size = -1L
        runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        }
        val detectedMime = runCatching { ctx.contentResolver.getType(uri) }.getOrNull()
        val mime = detectedMime?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: hintMime?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: "application/octet-stream"

        var resolvedName = safeName(name ?: uri.lastPathSegment ?: "shared_file")
        if (!resolvedName.contains('.')) {
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            if (!ext.isNullOrBlank()) resolvedName = "$resolvedName.$ext"
        }
        return UriMeta(resolvedName, size.coerceAtLeast(0L), mime)
    }

    interface Sink {
        val stream: OutputStream
        fun finish(): Pair<Uri, String>
        fun abort()
    }

    fun openDownloadSink(ctx: Context, rawName: String, mime: String?): Sink {
        val clean = safeName(rawName)
        val contentType = mime?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = ctx.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, clean)
                put(MediaStore.Downloads.MIME_TYPE, contentType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$SUBDIR")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore insert failed")
            val out = resolver.openOutputStream(uri) ?: run {
                resolver.delete(uri, null, null)
                error("Cannot open MediaStore stream")
            }
            object : Sink {
                override val stream = out
                override fun finish(): Pair<Uri, String> {
                    out.flush()
                    out.close()
                    val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                    var finalName = clean
                    runCatching {
                        resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) finalName = c.getString(0) ?: clean
                        }
                    }
                    return uri to finalName
                }

                override fun abort() {
                    runCatching { out.close() }
                    runCatching { resolver.delete(uri, null, null) }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                SUBDIR,
            ).apply { mkdirs() }
            var target = File(dir, clean)
            val dot = clean.lastIndexOf('.')
            val base = if (dot > 0) clean.substring(0, dot) else clean
            val ext = if (dot > 0) clean.substring(dot) else ""
            var i = 1
            while (target.exists() || File(dir, "${target.name}.part").exists()) {
                target = File(dir, "$base ($i)$ext")
                i++
            }
            val part = File(dir, "${target.name}.part")
            val out = FileOutputStream(part)
            object : Sink {
                override val stream = out
                override fun finish(): Pair<Uri, String> {
                    out.flush()
                    out.close()
                    if (!part.renameTo(target)) {
                        part.copyTo(target, overwrite = true)
                        part.delete()
                    }
                    MediaScannerConnection.scanFile(ctx, arrayOf(target.absolutePath), arrayOf(contentType), null)
                    val uri = FileProvider.getUriForFile(ctx, FILE_PROVIDER_AUTHORITY, target)
                    return uri to target.name
                }

                override fun abort() {
                    runCatching { out.close() }
                    runCatching { part.delete() }
                }
            }
        }
    }
}
