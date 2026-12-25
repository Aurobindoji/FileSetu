package app.filesetu.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Numbers and dates as text. The locale is fixed: digits stay 0-9 on every phone. */
object Formatters {
    private fun pattern(p: String) = DateTimeFormatter.ofPattern(p, Locale.ENGLISH)
    private val time = pattern("HH:mm")
    private val short = pattern("dd MMM, HH:mm")
    private val full = pattern("dd MMM yyyy, hh:mm a")
    private val csv = pattern("yyyy-MM-dd HH:mm")
    private val day = pattern("yyyy-MM-dd")

    private fun at(ms: Long, f: DateTimeFormatter) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(f)

    fun todayKey(): String = LocalDate.now().format(day)
    fun time(ms: Long): String = at(ms, time)
    fun shortDateTime(ms: Long): String = at(ms, short)
    fun fullDateTime(ms: Long): String = at(ms, full)
    fun csvDateTime(ms: Long): String = at(ms, csv)

    fun bytes(n: Long): String = when {
        n <= 0 -> "0 B"
        n < 1L shl 10 -> "$n B"
        n < 1L shl 20 -> "%.1f KB".format(Locale.US, n / 1024.0)
        n < 1L shl 30 -> "%.1f MB".format(Locale.US, n / 1048576.0)
        else -> "%.2f GB".format(Locale.US, n / 1073741824.0)
    }

    fun html(s: String): String = buildString(s.length + 16) {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(c)
        }
    }

    /**
     * One CSV cell. Text that Excel would run as a formula gets a quote mark in front.
     * [exact]: numbers that are names (MB 007, 12/3, +91...) stay as written instead of becoming
     * 7, a date, or a sum.
     */
    fun csvCell(raw: String, exact: Boolean = false): String {
        val s = raw.replace(Regex("[\r\n]+"), " ").trim()
        val cell = when {
            exact && s.any(Char::isDigit) && s.none { it.isLetter() || it == '"' } -> "=\"$s\""
            s.firstOrNull() in listOf('=', '+', '-', '@', '\t') -> "'$s"
            else -> s
        }
        return if (cell.any { it == ',' || it == '"' }) "\"${cell.replace("\"", "\"\"")}\"" else cell
    }
}
