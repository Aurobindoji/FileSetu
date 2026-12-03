package app.filesetu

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
 * Smooth touch signature pad that prevents parent scroll containers from intercepting drag gestures
 * and renders to a crisp white-background Bitmap for storage and PC viewing.
 */
class SignaturePadView(context: Context) : View(context) {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(13, 43, 107)
        style = Paint.Style.STROKE
        strokeWidth = 6f * resources.displayMetrics.density / 2.5f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(208, 215, 226)
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
    }

    private val path = Path()
    private var lastX = 0f
    private var lastY = 0f
    private var hasInk = false

    var onInkChanged: ((Boolean) -> Unit)? = null

    fun hasSignature(): Boolean = hasInk

    fun clear() {
        path.reset()
        hasInk = false
        onInkChanged?.invoke(false)
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                path.moveTo(x, y)
                // Draw tiny line so a single dot still registers
                path.lineTo(x + 0.5f, y + 0.5f)
                lastX = x
                lastY = y
                if (!hasInk) {
                    hasInk = true
                    onInkChanged?.invoke(true)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val midX = (lastX + x) / 2f
                val midY = (lastY + y) / 2f
                path.quadTo(lastX, lastY, midX, midY)
                lastX = x
                lastY = y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                path.lineTo(x, y)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.WHITE)
        val lineY = height * 0.78f
        canvas.drawLine(24f, lineY, width - 24f, lineY, guidePaint)
        canvas.drawPath(path, strokePaint)
    }

    /** Exports the signature onto a clean white Bitmap (without the dashed guide line). */
    fun exportBitmap(): Bitmap? {
        if (!hasInk || width <= 0 || height <= 0) return null
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.drawPath(path, strokePaint)
        return bmp
    }
}
