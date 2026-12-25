package app.filesetu.mb

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import java.util.Locale

/**
 * A signature as strokes of points between 0 and 1. As text it survives everything that can happen
 * while it is on the screen: turning the phone, the camera app, Android ending the process.
 */
data class Strokes(val lines: List<List<Pair<Float, Float>>> = emptyList()) {
    val isEmpty: Boolean get() = lines.isEmpty()

    fun begin(x: Float, y: Float) = Strokes(lines.plusElement(listOf(x to y)))
    fun extend(x: Float, y: Float) =
        if (isEmpty) begin(x, y) else Strokes(lines.dropLast(1).plusElement(lines.last() + (x to y)))

    /** One smooth line per stroke, for a pad of [w] x [h] pixels. */
    fun paths(w: Float, h: Float): List<Path> = lines.map { pts ->
        Path().apply {
            var (px, py) = pts[0].first * w to pts[0].second * h
            moveTo(px, py)
            lineTo(px + 0.1f, py + 0.1f) // a tap is a dot
            for ((fx, fy) in pts.drop(1)) {
                val x = fx * w
                val y = fy * h
                quadTo(px, py, (px + x) / 2, (py + y) / 2)
                px = x
                py = y
            }
            lineTo(px, py)
        }
    }

    fun bitmap(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b).apply { drawColor(Color.WHITE) }
        val ink = ink(h / 24f)
        paths(w.toFloat(), h.toFloat()).forEach { c.drawPath(it, ink) }
    }

    fun encode(): String = lines.joinToString(";") { l ->
        l.joinToString(" ") { (x, y) -> "%.4f,%.4f".format(Locale.US, x, y) }
    }

    companion object {
        fun ink(width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 28, 56)
            style = Paint.Style.STROKE
            strokeWidth = width
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        fun decode(s: String) = Strokes(
            s.split(';').map { line ->
                line.trim().split(' ').mapNotNull { p ->
                    val x = p.substringBefore(',').toFloatOrNull()
                    val y = p.substringAfter(',', "").toFloatOrNull()
                    if (x != null && y != null) x to y else null
                }
            }.filter { it.isNotEmpty() },
        )
    }
}
