package app.filesetu.theme

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.filesetu.core.BgStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lifecycle-aware tilt parallax sensor. Registers ONLY between ON_RESUME and ON_PAUSE
 * so zero battery is consumed in background, and exposes a State<Offset> consumed in
 * graphicsLayer (draw phase) for 0 recompositions per frame.
 */
@Composable
private fun rememberTiltOffsetState(enabled: Boolean): State<Offset> {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(enabled, lifecycleOwner) {
        if (!enabled) {
            state.value = Offset.Zero
            return@DisposableEffect onDispose {}
        }
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sm == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        var sx = 0f
        var sy = 0f
        var registered = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(ev: SensorEvent) {
                val tx = (-ev.values[0] / 9.81f).coerceIn(-1f, 1f) * 24f
                val ty = ((ev.values[1] - 4.5f) / 9.81f).coerceIn(-1f, 1f) * 24f
                sx += (tx - sx) * 0.14f
                sy += (ty - sy) * 0.14f
                state.value = Offset(sx, sy)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }

        fun register() {
            if (!registered) {
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                registered = true
            }
        }
        fun unregister() {
            if (registered) {
                sm.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }
    return state
}

@Composable
private fun rememberLoopPhaseState(durationMs: Int): State<Float> {
    val transition = rememberInfiniteTransition(label = "bgLoop")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "bgPhase",
    )
}

@Composable
fun AnimatedAppBackground(
    style: BgStyle,
    parallax: Boolean,
    modifier: Modifier = Modifier,
) {
    val fs = LocalFsColors.current
    val cs = MaterialTheme.colorScheme
    val randomPick = remember { BgStyle.animatedStyles.random() }
    val resolved = if (style == BgStyle.RANDOM) randomPick else style
    val tiltState = rememberTiltOffsetState(enabled = parallax && resolved != BgStyle.NONE)

    Box(modifier = modifier.fillMaxSize().background(fs.canvas)) {
        if (resolved == BgStyle.NONE) return@Box

        val bgMod = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val off = tiltState.value
                translationX = off.x
                translationY = off.y
                scaleX = if (parallax) 1.07f else 1f
                scaleY = if (parallax) 1.07f else 1f
            }

        val p = cs.primary
        val s = cs.secondary
        val t = cs.tertiary
        val isDark = fs.isDark

        when (resolved) {
            BgStyle.CIRCLES -> CirclesBg(bgMod, p, s, t, isDark)
            BgStyle.RINGS -> RingsBg(bgMod, p, t, isDark)
            BgStyle.MESH -> MeshBg(bgMod, p, s, t, isDark)
            BgStyle.SPACE -> SpaceBg(bgMod, p, t, isDark)
            BgStyle.SHAPES -> ShapesBg(bgMod, p, s, t, isDark)
            BgStyle.SNOW -> SnowBg(bgMod, p, isDark)
            BgStyle.GRID -> GridBg(bgMod, p, t, isDark)
            BgStyle.PARTICLES -> ParticlesBg(bgMod, p, t, isDark)
            BgStyle.LAVA -> LavaBg(bgMod, p, s, t, isDark)
            BgStyle.MATRIX -> MatrixBg(bgMod, p, t, isDark)
            BgStyle.NONE, BgStyle.RANDOM -> Unit
        }
    }
}

private data class OrbSpec(val cx: Float, val cy: Float, val r: Float, val rx: Float, val ry: Float, val phase: Float, val colorIdx: Int)

@Composable
private fun CirclesBg(modifier: Modifier, p: Color, s: Color, t: Color, isDark: Boolean) {
    val phase = rememberLoopPhaseState(22_000)
    val orbs = remember {
        listOf(
            OrbSpec(0.20f, 0.22f, 0.34f, 0.08f, 0.06f, 0.0f, 0),
            OrbSpec(0.82f, 0.30f, 0.30f, 0.09f, 0.07f, 1.7f, 2),
            OrbSpec(0.32f, 0.76f, 0.38f, 0.07f, 0.08f, 3.1f, 1),
            OrbSpec(0.78f, 0.80f, 0.28f, 0.08f, 0.06f, 4.6f, 0),
        )
    }
    val cols = remember(p, s, t, isDark) {
        val a = if (isDark) 0.24f else 0.18f
        listOf(p.copy(alpha = a), s.copy(alpha = a * 0.9f), t.copy(alpha = a))
    }
    Canvas(modifier) {
        val ang = phase.value * 2f * PI.toFloat()
        val m = size.minDimension
        for (o in orbs) {
            val x = size.width * (o.cx + cos(ang + o.phase) * o.rx)
            val y = size.height * (o.cy + sin(ang + o.phase) * o.ry)
            val rad = m * o.r
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(cols[o.colorIdx], Color.Transparent),
                    center = Offset(x, y),
                    radius = rad,
                ),
                radius = rad,
                center = Offset(x, y),
            )
        }
    }
}

@Composable
private fun RingsBg(modifier: Modifier, p: Color, t: Color, isDark: Boolean) {
    val phase = rememberLoopPhaseState(16_000)
    Canvas(modifier) {
        val k = phase.value
        val maxR = size.maxDimension * 0.72f
        val centers = arrayOf(
            Offset(size.width * 0.25f, size.height * 0.28f),
            Offset(size.width * 0.78f, size.height * 0.74f),
        )
        val alphaBase = if (isDark) 0.28f else 0.22f
        for (ci in centers.indices) {
            val c = centers[ci]
            val col = if (ci == 0) p else t
            for (i in 0 until 5) {
                val frac = (k + i * 0.2f + ci * 0.1f) % 1f
                val r = maxR * frac
                val alpha = (1f - frac) * alphaBase
                drawCircle(
                    color = col.copy(alpha = alpha),
                    radius = r,
                    center = c,
                    style = Stroke(width = 2.2f),
                )
            }
        }
    }
}

@Composable
private fun MeshBg(modifier: Modifier, p: Color, s: Color, t: Color, isDark: Boolean) {
    val phase = rememberLoopPhaseState(18_000)
    val path = remember { Path() }
    Canvas(modifier) {
        val ang = phase.value * 2f * PI.toFloat()
        val alpha = if (isDark) 0.24f else 0.18f
        val cols = arrayOf(p.copy(alpha = alpha), s.copy(alpha = alpha), t.copy(alpha = alpha))
        val rows = 7
        val segs = 12
        for (r in 0 until rows) {
            path.reset()
            val baseY = size.height * (r + 0.5f) / rows
            for (i in 0..segs) {
                val x = size.width * i / segs
                val wave = sin(ang + i * 0.65f + r * 0.9f) * 28f
                val y = baseY + wave
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = cols[r % 3], style = Stroke(width = 1.6f))
        }
    }
}

private data class StarSpec(val x: Float, val y: Float, val r: Float, val speed: Float, val phase: Float, val tint: Boolean)

@Composable
private fun SpaceBg(modifier: Modifier, p: Color, t: Color, isDark: Boolean) {
    val phase = rememberLoopPhaseState(14_000)
    val stars = remember {
        val rng = Random(42)
        List(80) {
            StarSpec(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                r = 1.2f + rng.nextFloat() * 2.8f,
                speed = 0.25f + rng.nextFloat() * 0.75f,
                phase = rng.nextFloat() * 6.28f,
                tint = rng.nextBoolean(),
            )
        }
    }
    Canvas(modifier) {
        val k = phase.value
        val ang = k * 2f * PI.toFloat()
        val maxA = if (isDark) 0.75f else 0.45f
        for (st in stars) {
            val y = ((st.y + k * st.speed * 0.3f) % 1f) * size.height
            val x = st.x * size.width
            val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(ang * 2f + st.phase))
            val col = (if (st.tint) p else t).copy(alpha = maxA * tw)
            drawCircle(col, radius = st.r, center = Offset(x, y))
        }
    }
}

private data class ShapeSpec(val x: Float, val y: Float, val sz: Float, val sides: Int, val rotSpd: Float, val drift: Float, val colIdx: Int)

@Composable
private fun ShapesBg(modifier: Modifier, p: Color, s: Color, t: Color, isDark: Boolean) {
    val phase = rememberLoopPhaseState(20_000)
    val shapes = remember {
        val rng = Random(77)
        List(16) {
            ShapeSpec(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                sz = 26f + rng.nextFloat() * 44f,
                sides = 3 + (it % 4),
                rotSpd = if (it % 2 == 0) 360f else -360f,
                drift = 0.2f + rng.nextFloat() * 0.5f,
                colIdx = it % 3,
            )
        }
    }
    val poly = remember { Path() }
    Canvas(modifier) {
        val k = phase.value
        val alpha = if (isDark) 0.22f else 0.16f
        val cols = arrayOf(p.copy(alpha = alpha), s.copy(alpha = alpha), t.copy(alpha = alpha))
        for (sh in shapes) {
            val cx = sh.x * size.width
            val cy = ((sh.y + k * sh.drift) % 1.15f - 0.08f) * size.height
            rotate(degrees = k * sh.rotSpd, pivot = Offset(cx, cy)) {
                poly.reset()
                for (i in 0 until sh.sides) {
                    val a = i * (2.0 * PI / sh.sides)
                    val px = cx + (cos(a) * sh.sz).toFloat()
                    val py = cy + (sin(a) * sh.sz).toFloat()
                    if (i == 0) poly.moveTo(px, py) else poly.lineTo(px, py)
                }
                poly.close()
                drawPath(poly, color = cols[sh.colIdx], style = Stroke(width = 2f))
            }
        }
    }
}

private data class FlakeSpec(val x: Float, val y: Float, val r: Float, val speed: Float, val sway: Float, val phase: Float, val crystal: Boolean)

@Composable
private fun SnowBg(modifier: Modifier, p: Color, isDark: Boolean) {
    val phase = rememberLoopPhaseState(16_000)
    val flakes = remember {
        val rng = Random(108)
        List(48) {
            FlakeSpec(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                r = 3f + rng.nextFloat() * 6.5f,
                speed = 0.45f + rng.nextFloat() * 0.85f,
                sway = 14f + rng.nextFloat() * 26f,
                phase = rng.nextFloat() * 6.28f,
                crystal = it % 3 == 0,
            )
        }
    }
    Canvas(modifier) {
        val k = phase.value
        val ang = k * 2f * PI.toFloat()
        val baseCol = if (isDark) Color.White else p
        val alpha = if (isDark) 0.48f else 0.34f
        for (f in flakes) {
            val y = ((f.y + k * f.speed) % 1.06f - 0.03f) * size.height
            val x = f.x * size.width + sin(ang + f.phase) * f.sway
            val c = baseCol.copy(alpha = alpha * (0.55f + 0.45f * (f.r / 9.5f)))
            if (f.crystal) {
                for (a in 0 until 3) {
                    val rad = (a * 60f + k * 90f) * (PI.toFloat() / 180f)
                    val dx = cos(rad) * f.r * 1.4f
                    val dy = sin(rad) * f.r * 1.4f
                    drawLine(c, Offset(x - dx, y - dy), Offset(x + dx, y + dy), strokeWidth = 1.6f, cap = StrokeCap.Round)
                }
            } else {
                drawCircle(c, radius = f.r * 0.6f, center = Offset(x, y))
            }
        }
    }
}

@Composable
private fun GridBg(modifier: Modifier, p: Color, t: Color, isDark: Boolean) {
    val phase = rememberLoopPhaseState(12_000)
    Canvas(modifier) {
        val k = phase.value
        val step = 52f
        val lineCol = p.copy(alpha = if (isDark) 0.14f else 0.12f)
        val dotCol = t.copy(alpha = if (isDark) 0.38f else 0.28f)
        val shift = k * step
        var x = (shift % step) - step
        while (x < size.width + step) {
            drawLine(lineCol, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            x += step
        }
        var y = (shift % step) - step
        while (y < size.height + step) {
            drawLine(lineCol, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            y += step
        }
        val pulseY = k * size.height
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, dotCol, Color.Transparent),
                startY = pulseY - 90f,
                endY = pulseY + 90f,
            ),
            topLeft = Offset(0f, pulseY - 90f),
            size = Size(size.width, 180f),
        )
    }
}

private data class ParticleSpec(val x: Float, val y: Float, val vx: Float, val vy: Float, val r: Float)

@Composable
private fun ParticlesBg(modifier: Modifier, p: Color, t: Color, isDark: Boolean) {
    val phase = rememberLoopPhaseState(18_000)
    val pts = remember {
        val rng = Random(313)
        List(32) {
            ParticleSpec(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                vx = (rng.nextFloat() - 0.5f) * 0.22f,
                vy = (rng.nextFloat() - 0.5f) * 0.22f,
                r = 2.5f + rng.nextFloat() * 3.5f,
            )
        }
    }
    val posX = remember { FloatArray(pts.size) }
    val posY = remember { FloatArray(pts.size) }
    Canvas(modifier) {
        val ang = phase.value * 2f * PI.toFloat()
        val dotA = if (isDark) 0.52f else 0.38f
        val lineA = if (isDark) 0.18f else 0.14f
        val maxDist = size.minDimension * 0.24f
        val maxDistSq = maxDist * maxDist
        for (i in pts.indices) {
            val pt = pts[i]
            posX[i] = ((pt.x + sin(ang + i) * pt.vx + 1f) % 1f) * size.width
            posY[i] = ((pt.y + cos(ang + i * 1.3f) * pt.vy + 1f) % 1f) * size.height
        }
        for (i in pts.indices) {
            for (j in i + 1 until pts.size) {
                val dx = posX[i] - posX[j]
                val dy = posY[i] - posY[j]
                val dSq = dx * dx + dy * dy
                if (dSq < maxDistSq) {
                    val alpha = lineA * (1f - dSq / maxDistSq)
                    drawLine(t.copy(alpha = alpha), Offset(posX[i], posY[i]), Offset(posX[j], posY[j]), strokeWidth = 1.2f)
                }
            }
            drawCircle(p.copy(alpha = dotA), radius = pts[i].r, center = Offset(posX[i], posY[i]))
        }
    }
}

@Composable
private fun LavaBg(modifier: Modifier, p: Color, s: Color, t: Color, isDark: Boolean) {
    val phase = rememberLoopPhaseState(24_000)
    val blobs = remember {
        listOf(
            OrbSpec(0.25f, 0.50f, 0.36f, 0.12f, 0.28f, 0.0f, 0),
            OrbSpec(0.70f, 0.50f, 0.32f, 0.14f, 0.32f, 2.1f, 2),
            OrbSpec(0.48f, 0.45f, 0.40f, 0.16f, 0.24f, 4.2f, 1),
            OrbSpec(0.80f, 0.30f, 0.28f, 0.10f, 0.30f, 5.4f, 0),
        )
    }
    Canvas(modifier) {
        val ang = phase.value * 2f * PI.toFloat()
        val m = size.minDimension
        val a = if (isDark) 0.34f else 0.22f
        val cols = arrayOf(p.copy(alpha = a), s.copy(alpha = a), t.copy(alpha = a))
        for (b in blobs) {
            val x = size.width * (b.cx + sin(ang + b.phase) * b.rx)
            val y = size.height * (b.cy + cos(ang * 1.2f + b.phase) * b.ry)
            val rad = m * b.r * (0.92f + 0.12f * sin(ang * 2f + b.phase))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(cols[b.colorIdx], cols[b.colorIdx].copy(alpha = a * 0.35f), Color.Transparent),
                    center = Offset(x, y),
                    radius = rad,
                ),
                radius = rad,
                center = Offset(x, y),
            )
        }
    }
}

private data class MatrixCol(val xFrac: Float, val speed: Float, val offset: Float, val length: Int, val seed: Int)

@Composable
private fun MatrixBg(modifier: Modifier, p: Color, t: Color, isDark: Boolean) {
    val phase = rememberLoopPhaseState(9_000)
    val cols = remember {
        val rng = Random(2026)
        List(22) { i ->
            MatrixCol(
                xFrac = (i + 0.5f) / 22f,
                speed = 0.65f + rng.nextFloat() * 1.1f,
                offset = rng.nextFloat(),
                length = 8 + rng.nextInt(9),
                seed = rng.nextInt(10_000),
            )
        }
    }
    val glyphs = remember { "0123456789ABCDEF<>/:;=+*#".toCharArray() }
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
    }
    Canvas(modifier) {
        val k = phase.value
        val cellH = (size.width / 22f).coerceIn(22f, 44f)
        paint.textSize = cellH * 0.72f
        val rows = (size.height / cellH).toInt() + 14
        val headColor = if (isDark) p else p
        val tailColor = if (isDark) t else p
        val maxAlpha = if (isDark) 0.72f else 0.42f
        val nc = drawContext.canvas.nativeCanvas

        for (c in cols) {
            val x = c.xFrac * size.width
            val headRow = (((c.offset + k * c.speed) % 1f) * rows).toInt()
            for (d in 0 until c.length) {
                val r = headRow - d
                if (r < 0 || r * cellH > size.height + cellH) continue
                val frac = 1f - (d.toFloat() / c.length)
                val col = if (d == 0) headColor.copy(alpha = maxAlpha) else tailColor.copy(alpha = maxAlpha * frac * 0.65f)
                paint.color = col.toArgb()
                val ch = glyphs[(c.seed + r * 7 + (k * 16).toInt()) % glyphs.size].toString()
                nc.drawText(ch, x, r * cellH, paint)
            }
        }
    }
}

/**
 * Custom crisp Canvas icons for the 3x4 Morphe Background Animation picker.
 */
@Composable
fun BgStyleIcon(
    style: BgStyle,
    tint: Color,
    size: Dp = 24.dp,
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val sw = w * 0.08f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round)

        when (style) {
            BgStyle.CIRCLES -> drawCircle(tint, radius = w * 0.36f, style = stroke)
            BgStyle.RINGS -> {
                drawCircle(tint, radius = w * 0.38f, style = stroke)
                drawCircle(tint, radius = w * 0.16f)
            }
            BgStyle.MESH -> {
                for (i in 0..1) {
                    val o = w * (0.35f + i * 0.3f)
                    drawLine(tint, Offset(o, h * 0.15f), Offset(o, h * 0.85f), sw, StrokeCap.Round)
                    drawLine(tint, Offset(w * 0.15f, o), Offset(w * 0.85f, o), sw, StrokeCap.Round)
                }
            }
            BgStyle.SPACE -> {
                drawStar(cx - w * 0.06f, cy, w * 0.28f, tint, sw)
                drawCircle(tint, radius = w * 0.07f, center = Offset(w * 0.78f, h * 0.26f))
            }
            BgStyle.SHAPES -> {
                val path = Path()
                for (i in 0 until 5) {
                    val a = -PI / 2 + i * (2 * PI / 5)
                    val px = cx + (cos(a) * w * 0.36f).toFloat()
                    val py = cy + (sin(a) * w * 0.36f).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                drawPath(path, tint, style = stroke)
            }
            BgStyle.SNOW -> {
                for (i in 0 until 3) {
                    val a = (i * 60.0) * PI / 180.0
                    val dx = (cos(a) * w * 0.36f).toFloat()
                    val dy = (sin(a) * w * 0.36f).toFloat()
                    drawLine(tint, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), sw, StrokeCap.Round)
                }
            }
            BgStyle.GRID -> {
                for (r in 0..2) for (c in 0..2) {
                    drawCircle(tint, radius = w * 0.07f, center = Offset(w * (0.24f + c * 0.26f), h * (0.24f + r * 0.26f)))
                }
            }
            BgStyle.PARTICLES -> {
                drawCircle(tint, radius = w * 0.14f, center = Offset(w * 0.34f, h * 0.62f), style = stroke)
                drawCircle(tint, radius = w * 0.12f, center = Offset(w * 0.68f, h * 0.36f), style = stroke)
                drawCircle(tint, radius = w * 0.08f, center = Offset(w * 0.66f, h * 0.70f))
            }
            BgStyle.LAVA -> {
                val p = Path().apply {
                    moveTo(cx, h * 0.14f)
                    cubicTo(w * 0.82f, h * 0.50f, w * 0.80f, h * 0.86f, cx, h * 0.86f)
                    cubicTo(w * 0.20f, h * 0.86f, w * 0.18f, h * 0.50f, cx, h * 0.14f)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }
            BgStyle.MATRIX -> {
                drawLine(tint, Offset(w * 0.38f, h * 0.30f), Offset(w * 0.18f, cy), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.18f, cy), Offset(w * 0.38f, h * 0.70f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.30f), Offset(w * 0.82f, cy), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.82f, cy), Offset(w * 0.62f, h * 0.70f), sw, StrokeCap.Round)
            }
            BgStyle.NONE -> {
                drawCircle(tint, radius = w * 0.32f, style = stroke)
                drawLine(tint, Offset(w * 0.20f, h * 0.20f), Offset(w * 0.80f, h * 0.80f), sw, StrokeCap.Round)
            }
            BgStyle.RANDOM -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.24f), Offset(w * 0.78f, h * 0.76f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.22f, h * 0.76f), Offset(w * 0.78f, h * 0.24f), sw, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.08f, center = Offset(w * 0.78f, h * 0.24f))
                drawCircle(tint, radius = w * 0.08f, center = Offset(w * 0.78f, h * 0.76f))
            }
        }
    }
}

private fun DrawScope.drawStar(cx: Float, cy: Float, r: Float, color: Color, sw: Float) {
    drawLine(color, Offset(cx, cy - r), Offset(cx, cy + r), sw, StrokeCap.Round)
    drawLine(color, Offset(cx - r, cy), Offset(cx + r, cy), sw, StrokeCap.Round)
}
