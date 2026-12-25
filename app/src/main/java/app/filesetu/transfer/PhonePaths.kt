package app.filesetu.transfer

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore

/**
 * Where a file lies on the phone, for people ("Internal storage/Download/plan.pdf"). Android gives
 * apps an address, not a path, so this asks step by step and says less when it does not know.
 */
object PhonePaths {
    const val ROOT = "Internal storage"

    fun describe(ctx: Context, uri: Uri, name: String, size: Long, mime: String): String {
        if (uri.scheme == "file") return pretty(uri.path.orEmpty())
        val authority = uri.authority.orEmpty()
        if (DocumentsContract.isDocumentUri(ctx, uri)) {
            val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrDefault("")
            val rest = id.substringAfter(':')
            when (authority) {
                "com.android.externalstorage.documents" -> {
                    val volume = id.substringBefore(':')
                    return listOf(if (volume == "primary") ROOT else volume, rest.trim('/')).filter { it.isNotEmpty() }.joinToString("/")
                }
                "com.android.providers.downloads.documents" -> {
                    if (id.startsWith("raw:")) return pretty(rest)
                    return byId(ctx, rest, name) ?: "$ROOT/Download/$name"
                }
                "com.android.providers.media.documents" -> byId(ctx, rest, name)?.let { return it }
            }
        }
        query(ctx, uri, null, null, name, -1)?.let { return it }
        val files = MediaStore.Files.getContentUri("external")
        if (size > 0) query(ctx, files, "${MediaStore.MediaColumns.DISPLAY_NAME}=?", arrayOf(name), name, size)?.let { return it }
        chatFolder(authority, mime)?.let { return "$ROOT/$it/$name" }
        return listOfNotNull(appName(ctx, authority), name).joinToString(" / ")
    }

    private fun byId(ctx: Context, id: String, name: String): String? {
        val n = id.toLongOrNull() ?: return null
        return query(ctx, ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), n), null, null, name, -1)
    }

    /** The first match in the media store; with [size] >= 0 only a file of that size. */
    private fun query(ctx: Context, uri: Uri, where: String?, args: Array<String>?, name: String, size: Long): String? = runCatching {
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val place = if (modern) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
        ctx.contentResolver.query(uri, arrayOf(place, MediaStore.MediaColumns.SIZE), where, args, null)?.use { c ->
            while (c.moveToNext()) {
                val p = c.getString(0)
                if (p.isNullOrBlank() || (size >= 0 && c.getLong(1) != size)) continue
                return if (modern) "$ROOT/${p.trim('/')}/$name" else pretty(p)
            }
        }
        null
    }.getOrNull()

    private fun pretty(path: String): String {
        val inside = path.removePrefix("/storage/emulated/0").removePrefix("/sdcard")
        return if (inside == path) path else ROOT + inside
    }

    /** WhatsApp and Telegram do not tell the path, but they always use the same folders. */
    private fun chatFolder(authority: String, mime: String): String? {
        fun kind(image: String, video: String, audio: String, other: String) = when (mime.substringBefore('/')) {
            "image" -> image
            "video" -> video
            "audio" -> audio
            else -> other
        }
        return when {
            authority.startsWith("com.whatsapp.w4b") ->
                "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business " + kind("Images", "Video", "Audio", "Documents")
            authority.startsWith("com.whatsapp") ->
                "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp " + kind("Images", "Video", "Audio", "Documents")
            authority.startsWith("org.telegram.messenger") ->
                "Android/data/org.telegram.messenger/files/Telegram/Telegram " + kind("Images", "Video", "Audio", "Documents")
            else -> null
        }
    }

    private fun appName(ctx: Context, authority: String): String? = runCatching {
        val pm = ctx.packageManager
        pm.resolveContentProvider(authority, 0)?.applicationInfo?.let { pm.getApplicationLabel(it).toString() }
    }.getOrNull()?.ifBlank { null }

    /** The folder of a path made by [describe], as Android's file manager names it; null when it is not one. */
    fun folderDocument(display: String): Uri? {
        if (!display.startsWith(ROOT)) return null
        val folder = display.removePrefix(ROOT).trim('/').substringBeforeLast('/', "")
        return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$folder")
    }
}
