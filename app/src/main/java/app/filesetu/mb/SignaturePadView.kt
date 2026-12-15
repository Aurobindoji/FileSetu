package app.filesetu.mb

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View

/**
 * Smooth quadratic-Bezier touch signature pad.
 * Displays a dashed signing guide line on screen but omits it from the exported white-background PNG.
 */
class SignaturePadView(context: Context) : View(context) {
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(18, 28, 56)
        style = Paint.Style.STROKE
        strokeWidth = 6.5f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 120, 130, 145)
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
        pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
    }

    private val strokes = mutableListOf<Path>()
    private var currentPath: Path? = null
    private var lastX = 0f
    private var lastY = 0f

    // The same strokes as points scaled to 0..1, so they can be saved (process death while the
    // camera is open) and drawn again at any view size
    private val strokePts = mutableListOf<MutableList<Float>>()
    private var currentPts: MutableList<Float>? = null

    var onSignedChanged: ((Boolean) -> Unit)? = null
    /** Called after each finished stroke and on clear, with [exportStrokes]. */
    var onStrokesChanged: ((String) -> Unit)? = null

    val hasSignature: Boolean get() = strokes.isNotEmpty()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.WHITE)
        val guideY = height * 0.76f
        canvas.drawLine(width * 0.06f, guideY, width * 0.94f, guideY, guidePaint)
        for (p in strokes) canvas.drawPath(p, inkPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val p = Path().apply {
                    moveTo(x, y)
                    lineTo(x + 0.1f, y + 0.1f)
                }
                strokes += p
                currentPath = p
                currentPts = mutableListOf<Float>().also { strokePts += it }
                addPt(x, y)
                lastX = x
                lastY = y
                onSignedChanged?.invoke(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                currentPath?.quadTo(lastX, lastY, (lastX + x) / 2f, (lastY + y) / 2f)
                addPt(x, y)
                lastX = x
                lastY = y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                currentPath?.lineTo(x, y)
                currentPath = null
                currentPts = null
                parent?.requestDisallowInterceptTouchEvent(false)
                onStrokesChanged?.invoke(exportStrokes())
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    fun clear() {
        strokes.clear()
        strokePts.clear()
        currentPath = null
        currentPts = null
        onSignedChanged?.invoke(false)
        onStrokesChanged?.invoke("")
        invalidate()
    }

    private fun addPt(x: Float, y: Float) {
        val w = width.coerceAtLeast(1).toFloat()
        val h = height.coerceAtLeast(1).toFloat()
        currentPts?.apply { add(x / w); add(y / h) }
    }

    /** "x,y x,y;x,y ..." with points scaled to 0..1 (strokes separated by ';'). */
    fun exportStrokes(): String = encodeStrokes(strokePts)

    /** Restores strokes saved by [exportStrokes]; drawn once the view has a size. */
    fun importStrokes(data: String) {
        strokePts.clear()
        strokePts += decodeStrokes(data)
        rebuildPaths()
        onSignedChanged?.invoke(strokePts.isNotEmpty())
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildPaths()
    }

    private fun rebuildPaths() {
        strokes.clear()
        if (width <= 0 || height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        for (pts in strokePts) {
            if (pts.size < 2) continue
            var px = pts[0] * w
            var py = pts[1] * h
            val p = Path().apply { moveTo(px, py); lineTo(px + 0.1f, py + 0.1f) }
            var i = 2
            while (i + 1 < pts.size) {
                val x = pts[i] * w
                val y = pts[i + 1] * h
                p.quadTo(px, py, (px + x) / 2f, (py + y) / 2f)
                px = x; py = y
                i += 2
            }
            p.lineTo(px, py)
            strokes += p
        }
    }

    companion object {
        fun encodeStrokes(strokes: List<List<Float>>): String =
            strokes.filter { it.size >= 2 }.joinToString(";") { pts ->
                pts.chunked(2).filter { it.size == 2 }.joinToString(" ") { "%.4f,%.4f".format(java.util.Locale.US, it[0], it[1]) }
            }

        fun decodeStrokes(data: String): List<MutableList<Float>> =
            data.split(';').mapNotNull { st ->
                val pts = mutableListOf<Float>()
                for (pair in st.trim().split(' ')) {
                    val xy = pair.split(',')
                    val x = xy.getOrNull(0)?.toFloatOrNull()
                    val y = xy.getOrNull(1)?.toFloatOrNull()
                    if (x != null && y != null) { pts += x; pts += y }
                }
                pts.takeIf { it.size >= 2 }
            }
    }

    fun exportBitmap(): Bitmap? {
        if (!hasSignature || width <= 0 || height <= 0) return null
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        for (p in strokes) c.drawPath(p, inkPaint)
        return bmp
    }
}
