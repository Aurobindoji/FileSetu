package app.filesetu.mb

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File

object Pictures {
    /** Reads a picture with its longer side at most about [max] pixels, so a camera photo fits in memory. */
    fun read(file: File, max: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        val side = maxOf(o.outWidth, o.outHeight)
        if (side <= 0) return null
        var step = 1
        while (side / (step * 2) >= max) step *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = step })
    }

    /** Makes a register photo of a camera picture: upright, at most 1024 pixels, JPEG. */
    fun shrink(from: File, to: File): Boolean = runCatching {
        val raw = read(from, 1024) ?: return false
        val scale = (1024f / maxOf(raw.width, raw.height)).coerceAtMost(1f)
        val turn = when (ExifInterface(from.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val m = Matrix().apply { postScale(scale, scale); postRotate(turn) }
        val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        to.outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, 82, it) }
    }.getOrDefault(false)

    fun png(b: Bitmap): ByteArray = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}
