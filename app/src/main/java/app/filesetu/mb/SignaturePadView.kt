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

    var onSignedChanged: ((Boolean) -> Unit)? = null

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
                lastX = x
                lastY = y
                onSignedChanged?.invoke(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                currentPath?.quadTo(lastX, lastY, (lastX + x) / 2f, (lastY + y) / 2f)
                lastX = x
                lastY = y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                currentPath?.lineTo(x, y)
                currentPath = null
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    fun clear() {
        strokes.clear()
        currentPath = null
        onSignedChanged?.invoke(false)
        invalidate()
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
