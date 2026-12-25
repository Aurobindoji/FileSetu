package app.filesetu.theme

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.filesetu.core.BgStyle
import kotlinx.coroutines.awaitCancellation
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * Seconds since the background appeared. The clock runs on and on, so nothing jumps at the end of
 * a loop. It ticks about 30 times a second, stands still while the app is not visible, and does not
 * start when the user removed animations or the phone saves power.
 */
@Composable
private fun rememberSeconds(): State<Float> {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val scale = Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            if (scale == 0f || ctx.getSystemService(PowerManager::class.java).isPowerSaveMode) return@repeatOnLifecycle
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                if (now - last >= 30_000_000) {
                    seconds.floatValue += (now - last) / 1e9f
                    last = now
                }
            }
        }
    }
    return seconds
}

/** How the phone is held, as a small shift. The sensor is only on while the app is visible. */
@Composable
private fun rememberTilt(on: Boolean): State<Offset> {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val tilt = remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(on, owner) {
        tilt.value = Offset.Zero
        if (!on) return@LaunchedEffect
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return@LaunchedEffect
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val to = Offset((-e.values[0] / 9.81f).coerceIn(-1f, 1f), ((e.values[1] - 4.5f) / 9.81f).coerceIn(-1f, 1f)) * 24f
                val step = (to - tilt.value) * 0.14f
                if (step.getDistanceSquared() > 0.01f) tilt.value += step
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        }
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            try {
                awaitCancellation()
            } finally {
                sm.unregisterListener(listener)
            }
        }
    }
    return tilt
}

@Composable
fun AnimatedBackground(style: BgStyle, parallax: Boolean) {
    val fs = LocalFsColors.current
    val random = remember { BgStyle.animated.random() }
    val shown = if (style == BgStyle.RANDOM) random else style
    Box(Modifier.fillMaxSize().background(fs.canvas)) {
        if (shown == BgStyle.NONE) return@Box
        val cs = MaterialTheme.colorScheme
        val tilt = rememberTilt(parallax)
        val time = rememberSeconds()
        val scene = remember(shown) { Scene(shown) }
        val colors = listOf(cs.primary, cs.secondary, cs.tertiary)
        // Time and tilt are read while drawing, so the screens above are not composed again.
        Canvas(Modifier.fillMaxSize().graphicsLayer {
            translationX = tilt.value.x
            translationY = tilt.value.y
            if (parallax) { scaleX = 1.07f; scaleY = 1.07f }
        }) { with(scene) { draw(time.value, colors, fs.isDark) } }
    }
}

private const val TAU = (2 * PI).toFloat()

/** The part after the point, also right for negative numbers. */
private fun wrap(v: Float) = v - floor(v)

/** Something that moves: a place (0..1), a size, a speed, a phase and a colour. */
private class Thing(rng: Random, val index: Int) {
    val x = rng.nextFloat()
    val y = rng.nextFloat()
    val size = rng.nextFloat()
    val speed = rng.nextFloat()
    val phase = rng.nextFloat() * TAU
}

private class Scene(private val style: BgStyle) {
    private val things = Random(42).let { rng ->
        val n = when (style) {
            BgStyle.CIRCLES, BgStyle.LAVA -> 4
            BgStyle.SPACE -> 80
            BgStyle.SHAPES -> 16
            BgStyle.SNOW -> 48
            BgStyle.PARTICLES -> 32
            BgStyle.MATRIX -> 22
            else -> 0
        }
        List(n) { Thing(rng, it) }
    }
    private val path = Path()
    private val glyphs = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
    private val spots = Array(things.size) { Offset.Zero }

    fun DrawScope.draw(t: Float, c: List<Color>, dark: Boolean) {
        val w = size.width
        val h = size.height
        val small = size.minDimension
        val strength = if (dark) 1f else 0.72f
        when (style) {
            BgStyle.CIRCLES -> blobs(t / 22, c, 0.24f * strength, 0.08f, 0.07f)
            BgStyle.LAVA -> blobs(t / 24, c, 0.33f * strength, 0.13f, 0.28f)
            BgStyle.RINGS -> for (k in 0..1) for (i in 0 until 5) {
                val f = wrap(t / 16 + i * 0.2f + k * 0.1f)
                val centre = if (k == 0) Offset(w * 0.25f, h * 0.28f) else Offset(w * 0.78f, h * 0.74f)
                drawCircle(c[k * 2].copy(alpha = (1 - f) * 0.28f * strength), size.maxDimension * 0.72f * f, centre, style = Stroke(2.2f))
            }
            BgStyle.MESH -> for (row in 0 until 7) {
                path.reset()
                for (i in 0..24) {
                    val y = h * (row + 0.5f) / 7 + sin(t * TAU / 18 + i * 0.33f + row * 0.9f) * 28
                    if (i == 0) path.moveTo(0f, y) else path.lineTo(w * i / 24, y)
                }
                drawPath(path, c[row % 3].copy(alpha = 0.24f * strength), style = Stroke(1.6f))
            }
            BgStyle.SPACE -> for (s in things) {
                val twinkle = 0.68f + 0.32f * sin(t * 0.9f + s.phase)
                val y = wrap(s.y + t * (0.005f + s.speed * 0.016f)) * h
                drawCircle(c[s.index % 2 * 2].copy(alpha = 0.7f * strength * twinkle), 1.2f + s.size * 2.8f, Offset(s.x * w, y))
            }
            BgStyle.SHAPES -> for (s in things) {
                val r = 26 + s.size * 44
                val centre = Offset(s.x * w, (wrap(s.y + t * (0.01f + s.speed * 0.025f)) * 1.16f - 0.08f) * h)
                polygon(centre, r, 3 + s.index % 4, t * TAU / 20 * (if (s.index % 2 == 0) 1 else -1))
                drawPath(path, c[s.index % 3].copy(alpha = 0.22f * strength), style = Stroke(2f))
            }
            BgStyle.SNOW -> for (s in things) {
                val r = 3 + s.size * 6.5f
                val at = Offset(s.x * w + sin(t * 0.4f + s.phase) * 26, (wrap(s.y + t * (0.028f + s.speed * 0.053f)) * 1.06f - 0.03f) * h)
                val col = (if (dark) Color.White else c[0]).copy(alpha = 0.48f * strength * (0.55f + 0.45f * s.size))
                if (s.index % 3 == 0) for (k in 0 until 3) {
                    val a = k * TAU / 6 + t * 0.1f
                    val d = Offset(cos(a), sin(a)) * (r * 1.4f)
                    drawLine(col, at - d, at + d, 1.6f, StrokeCap.Round)
                } else drawCircle(col, r * 0.6f, at)
            }
            BgStyle.GRID -> {
                val step = 52f
                val shift = wrap(t / 12) * step
                val line = c[0].copy(alpha = 0.14f * strength)
                for (i in 0..(w / step).toInt()) drawLine(line, Offset(shift + i * step, 0f), Offset(shift + i * step, h))
                for (i in 0..(h / step).toInt()) drawLine(line, Offset(0f, shift + i * step), Offset(w, shift + i * step))
                val y = wrap(t / 12) * (h + 180) - 90
                val glow = listOf(Color.Transparent, c[2].copy(alpha = 0.36f * strength), Color.Transparent)
                drawRect(Brush.verticalGradient(glow, y - 90, y + 90), Offset(0f, y - 90), Size(w, 180f))
            }
            BgStyle.PARTICLES -> {
                val reach = small * 0.24f
                for (s in things) {
                    val a = t * TAU / 18 + s.phase
                    spots[s.index] = Offset((s.x + sin(a) * 0.09f) * w, (s.y + cos(a * 1.3f) * 0.09f) * h)
                }
                for (i in spots.indices) {
                    for (j in i + 1 until spots.size) {
                        val d = (spots[i] - spots[j]).getDistance()
                        if (d < reach) drawLine(c[2].copy(alpha = 0.18f * strength * (1 - d / reach)), spots[i], spots[j], 1.2f)
                    }
                    drawCircle(c[0].copy(alpha = 0.52f * strength), 2.5f + things[i].size * 3.5f, spots[i])
                }
            }
            BgStyle.MATRIX -> {
                val cell = (w / things.size).coerceIn(22f, 44f)
                val rows = (h / cell).toInt() + 18
                glyphs.textSize = cell * 0.72f
                for (s in things) {
                    val head = (wrap(s.y + t * (0.07f + s.speed * 0.12f)) * rows).toInt()
                    val length = 8 + (s.size * 9).toInt()
                    for (d in 0 until length) {
                        val row = head - d
                        if (row < 0 || row * cell > h + cell) continue
                        val a = 0.7f * strength * if (d == 0) 1f else (1 - d.toFloat() / length) * 0.65f
                        glyphs.color = c[if (d == 0) 0 else 2].copy(alpha = a).toArgb()
                        val g = GLYPHS[(s.index * 131 + row * 7 + (t * 2).toInt()) % GLYPHS.length]
                        drawContext.canvas.nativeCanvas.drawText(g.toString(), (s.index + 0.5f) * w / things.size, row * cell, glyphs)
                    }
                }
            }
            BgStyle.NONE, BgStyle.RANDOM -> Unit
        }
    }

    private fun DrawScope.blobs(turns: Float, c: List<Color>, alpha: Float, rx: Float, ry: Float) {
        val places = listOf(Offset(0.22f, 0.24f), Offset(0.80f, 0.32f), Offset(0.34f, 0.76f), Offset(0.78f, 0.80f))
        places.forEachIndexed { i, p ->
            val a = turns * TAU + i * 1.6f
            val centre = Offset((p.x + cos(a) * rx) * size.width, (p.y + sin(a) * ry) * size.height)
            val r = size.minDimension * (0.38f - i * 0.03f)
            drawCircle(Brush.radialGradient(listOf(c[i % 3].copy(alpha = alpha), Color.Transparent), centre, r), r, centre)
        }
    }

    private fun polygon(centre: Offset, r: Float, sides: Int, turn: Float) {
        path.reset()
        for (i in 0 until sides) {
            val a = turn + i * TAU / sides
            val p = centre + Offset(cos(a), sin(a)) * r
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
    }

    private companion object {
        const val GLYPHS = "0123456789ABCDEF<>/:;=+*#"
    }
}

/** The small picture of a background in the settings. */
@Composable
fun BgStyleIcon(style: BgStyle, tint: Color, size: Dp = 24.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val stroke = Stroke(w * 0.08f, cap = StrokeCap.Round)
        fun p(x: Float, y: Float) = Offset(x * w, y * w)
        fun line(a: Offset, b: Offset) = drawLine(tint, a, b, stroke.width, StrokeCap.Round)
        fun dot(x: Float, y: Float, r: Float = 0.08f) = drawCircle(tint, r * w, p(x, y))
        fun ring(x: Float, y: Float, r: Float) = drawCircle(tint, r * w, p(x, y), style = stroke)
        when (style) {
            BgStyle.CIRCLES -> ring(0.5f, 0.5f, 0.36f)
            BgStyle.RINGS -> { ring(0.5f, 0.5f, 0.38f); dot(0.5f, 0.5f, 0.16f) }
            BgStyle.MESH -> for (o in listOf(0.35f, 0.65f)) { line(p(o, 0.15f), p(o, 0.85f)); line(p(0.15f, o), p(0.85f, o)) }
            BgStyle.SPACE -> { line(p(0.44f, 0.22f), p(0.44f, 0.78f)); line(p(0.16f, 0.5f), p(0.72f, 0.5f)); dot(0.8f, 0.24f) }
            BgStyle.SHAPES -> { val a = p(0.5f, 0.14f); val b = p(0.86f, 0.8f); val c = p(0.14f, 0.8f); line(a, b); line(b, c); line(c, a) }
            BgStyle.SNOW -> for (i in 0 until 3) { val d = Offset(cos(i * TAU / 6), sin(i * TAU / 6)) * (w * 0.36f); line(center - d, center + d) }
            BgStyle.GRID -> for (r in 0..2) for (c in 0..2) dot(0.24f + c * 0.26f, 0.24f + r * 0.26f)
            BgStyle.PARTICLES -> { ring(0.34f, 0.62f, 0.14f); ring(0.68f, 0.36f, 0.12f); dot(0.66f, 0.72f) }
            BgStyle.LAVA -> { ring(0.5f, 0.62f, 0.26f); dot(0.5f, 0.18f, 0.1f) }
            BgStyle.MATRIX -> { line(p(0.38f, 0.3f), p(0.18f, 0.5f)); line(p(0.18f, 0.5f), p(0.38f, 0.7f)); line(p(0.62f, 0.3f), p(0.82f, 0.5f)); line(p(0.82f, 0.5f), p(0.62f, 0.7f)) }
            BgStyle.NONE -> { ring(0.5f, 0.5f, 0.34f); line(p(0.26f, 0.26f), p(0.74f, 0.74f)) }
            BgStyle.RANDOM -> { line(p(0.2f, 0.24f), p(0.8f, 0.76f)); line(p(0.2f, 0.76f), p(0.8f, 0.24f)); dot(0.8f, 0.24f); dot(0.8f, 0.76f) }
        }
    }
}
