package app.filesetu.transfer

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import app.filesetu.BuildConfig
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/** Files on a real phone. Received ones go to `Download/FileSetu`. */
class AndroidFiles(private val ctx: Context) : FileAccess {
    private val resolver: ContentResolver get() = ctx.contentResolver
    private val stagedDir = File(ctx.cacheDir, "shared_outbox")

    // ---- phone -> PC

    override fun open(uri: String, offset: Long): InputStream? {
        val u = Uri.parse(uri)
        if (offset > 0) {
            // A file descriptor jumps to the place; not every app offers one.
            val pfd = runCatching { resolver.openFileDescriptor(u, "r") }.getOrNull()
            if (pfd != null) {
                val input = FileInputStream(pfd.fileDescriptor)
                if (runCatching { input.channel.position(offset) }.isSuccess) {
                    return object : FilterInputStream(input) {
                        override fun close() = pfd.close()
                    }
                }
                pfd.close()
            }
        }
        val input = resolver.openInputStream(u) ?: return null
        var left = offset
        while (left > 0) {
            val n = input.skip(left)
            if (n > 0) left -= n else if (input.read() >= 0) left-- else break
        }
        return input
    }

    /** Name, size and type as the app that owns the file tells them. */
    override fun describe(uri: String): OutFile = describe(Uri.parse(uri), null)

    private fun describe(uri: Uri, mimeHint: String?): OutFile {
        var name: String? = null
        var size = 0L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let(c::getString)
                    size = c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let(c::getLong) ?: 0
                }
            }
        }
        val mime = listOf(runCatching { resolver.getType(uri) }.getOrNull(), mimeHint)
            .firstOrNull { !it.isNullOrBlank() && '*' !in it } ?: "application/octet-stream"
        var clean = Names.safe(name ?: uri.lastPathSegment ?: "file")
        if ('.' !in clean) MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { clean = "$clean.$it" }
        return OutFile(
            id = UUID.randomUUID().toString().take(8), uri = uri.toString(), name = clean, size = size.coerceAtLeast(0),
            mime = mime, sourcePath = PhonePaths.describe(ctx, uri, clean, size, mime),
        )
    }

    /**
     * The permission for a shared file ends with the app that shared it, so FileSetu keeps a copy.
     * When there is no room for one, the original is used as long as it can be read.
     */
    override fun stage(uri: String, mimeHint: String?): OutFile {
        val u = Uri.parse(uri)
        val f = describe(u, mimeHint)
        val copy = File(stagedDir, "${f.id}_${f.name}")
        return try {
            stagedDir.mkdirs()
            if (f.size > stagedDir.usableSpace - TransferServer.SPARE_BYTES) throw IOException("no room")
            val size = (resolver.openInputStream(u) ?: throw IOException("cannot open")).use { input ->
                copy.outputStream().use { input.copyTo(it, 256 * 1024) }
            }
            f.copy(uri = share(ctx, copy).toString(), size = size, stagedFilePath = copy.path)
        } catch (_: Exception) {
            copy.delete()
            f
        }
    }

    override fun clearStaged() {
        stagedDir.listFiles()?.forEach { it.delete() }
    }

    override fun release(file: OutFile) {
        file.stagedFilePath?.let { File(it).delete() }
        // Android only remembers a limited number of permissions; give back what is not needed.
        runCatching { resolver.releasePersistableUriPermission(Uri.parse(file.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    // ---- PC -> phone

    @Suppress("DEPRECATION")
    private val downloads: File get() = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

    override fun freeBytes(): Long = runCatching { StatFs(Environment.getExternalStorageDirectory().path).availableBytes }
        .getOrDefault(Long.MAX_VALUE)

    override fun newSink(name: String): Sink =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaSink(name) else FolderSink(name)

    private fun typeOf(name: String) =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(Names.extension(name)) ?: "application/octet-stream"

    /** Android 10 and newer: a "pending" entry in the media store, invisible until it is complete. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private inner class MediaSink(private val name: String) : Sink {
        private val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, typeOf(name))
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }) ?: throw IOException("the phone does not take a new file")
        private val out: OutputStream = resolver.openOutputStream(uri) ?: run {
            resolver.delete(uri, null, null)
            throw IOException("cannot write")
        }

        override fun write(buf: ByteArray, off: Int, len: Int) = out.write(buf, off, len)

        override fun finish(): Sink.Saved {
            out.close()
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            // Android may have added a number to the name.
            val final = runCatching {
                resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull()
            return Sink.Saved(final ?: name, uri.toString())
        }

        override fun abort() {
            runCatching { out.close() }
            runCatching { resolver.delete(uri, null, null) }
        }
    }

    /** Android 8 and 9: a `.part` file that gets its name when it is complete. */
    private inner class FolderSink(name: String) : Sink {
        private val dir = File(downloads, FOLDER).apply { mkdirs() }
        private val target = File(dir, Names.unique(name) { File(dir, it).exists() || File(dir, "$it.part").exists() })
        private val part = File(dir, "${target.name}.part")
        private val out = FileOutputStream(part)

        override fun write(buf: ByteArray, off: Int, len: Int) = out.write(buf, off, len)

        override fun finish(): Sink.Saved {
            out.close()
            if (!part.renameTo(target)) throw IOException("cannot rename ${part.name}")
            MediaScannerConnection.scanFile(ctx, arrayOf(target.path), arrayOf(typeOf(target.name)), null)
            return Sink.Saved(target.name, share(ctx, target).toString())
        }

        override fun abort() {
            runCatching { out.close() }
            part.delete()
        }
    }

    companion object {
        const val FOLDER = "FileSetu"
        const val AUTHORITY = BuildConfig.APPLICATION_ID + ".files"

        /** An address for [file] that other apps can open. */
        fun share(ctx: Context, file: File): Uri = FileProvider.getUriForFile(ctx, AUTHORITY, file)

        /**
         * Other apps may only share what is theirs: an address that points into FileSetu's own
         * private files would show, for example, the MB register to the PC.
         */
        fun mayShare(ctx: Context, uri: Uri): Boolean = when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT -> uri.authority?.substringAfterLast('@') != AUTHORITY
            ContentResolver.SCHEME_FILE -> {
                val path = runCatching { File(uri.path.orEmpty()).canonicalPath }.getOrDefault("")
                val own = listOfNotNull(ctx.dataDir, ctx.externalCacheDir?.parentFile).map { it.canonicalPath }
                path.isNotEmpty() && own.none { path.startsWith(it) } && "/${ctx.packageName}/" !in path
            }
            else -> false
        }
    }
}
