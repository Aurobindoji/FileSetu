package app.filesetu.transfer

import java.net.URLEncoder
import java.util.Locale

/** File names, download headers and byte ranges. No Android here, so all of it is unit-tested. */
object Names {
    private val BAD_CHARS = Regex("""[\\/:*?"<>|\p{Cntrl}]""")

    /** The last path part of [raw], usable as a file name on the phone and on the PC. */
    fun safe(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(BAD_CHARS, "_").trim(' ', '.').ifBlank { "file" }
        if (base.length <= 150) return base
        val dot = base.lastIndexOf('.')
        val ext = if (dot >= base.length - 10) base.substring(dot) else ""
        return base.take(150 - ext.length).trimEnd() + ext
    }

    /** "a.txt" -> "a (1).txt" until [taken] says the name is free. */
    fun unique(name: String, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        return generateSequence(1) { it + 1 }
            .map { "${name.substring(0, dot)} ($it)${name.substring(dot)}" }
            .first { !taken(it) }
    }

    fun percent(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** `Content-Disposition` with a plain name for old clients and the real one (RFC 5987) for the rest. */
    fun attachment(name: String): String {
        val plain = name.map { if (it in ' '..'~' && it != '"' && it != '\\' && it != '%') it else '_' }.joinToString("")
        return "attachment; filename=\"$plain\"; filename*=UTF-8''${percent(name).replace("*", "%2A")}"
    }

    private val COMPRESSED = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif", "mp4", "mkv", "mov", "webm", "3gp", "avi",
        "mp3", "m4a", "aac", "ogg", "opus", "flac", "zip", "rar", "7z", "gz", "xz", "bz2", "apk", "aab", "jar",
        "pdf", "docx", "xlsx", "pptx", "odt",
    )

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    /** Packing these again only costs time. */
    fun isCompressed(name: String): Boolean = extension(name) in COMPRESSED
}

/** What a `Range` header asks for. */
sealed interface ByteRange {
    data object Whole : ByteRange
    data object Impossible : ByteRange
    data class Part(val first: Long, val last: Long) : ByteRange

    companion object {
        /** Only one range is served; several, or something unreadable, give the whole file as HTTP allows. */
        fun parse(header: String?, total: Long): ByteRange {
            val spec = header?.trim()?.takeIf { it.startsWith("bytes=") }?.removePrefix("bytes=") ?: return Whole
            if (total <= 0 || ',' in spec || '-' !in spec) return Whole
            val a = spec.substringBefore('-').trim()
            val b = spec.substringAfter('-').trim()
            val from = a.toLongOrNull()
            val to = b.toLongOrNull()
            return when {
                a.isEmpty() && to != null -> if (to <= 0) Impossible else Part((total - to).coerceAtLeast(0), total - 1)
                from == null || (b.isNotEmpty() && to == null) || (to != null && to < from) -> Whole
                from >= total -> Impossible
                else -> Part(from, (to ?: Long.MAX_VALUE).coerceAtMost(total - 1))
            }
        }
    }
}
