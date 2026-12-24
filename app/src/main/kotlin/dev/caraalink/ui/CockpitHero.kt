package dev.caraalink.ui

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.caraalink.ui.theme.Dash
import dev.caraalink.ui.theme.Mono
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The cockpit hero drawn above the Home status: a front line-art car inside a gauge arc, with
 * faint airflow hairlines flowing behind it.
 *
 * Everything is one Canvas in a 168dp band -- no bitmaps, no blur, no shadow layers. The paths are
 * rebuilt per draw from a handful of points, the animation only moves a dash phase and a wave
 * phase, and it freezes completely when the system animator scale is off (reduced motion).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CockpitHero(
    tone: Color,
    progress: Float,
    plate: String,
    headlightsOn: Boolean,
    busy: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 650),
        label = "gaugeProgress",
    )
    val transition = rememberInfiniteTransition(label = "cockpitAirflow")
    val dashPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 56f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2400, easing = LinearEasing), RepeatMode.Restart),
        label = "airflowDash",
    )
    val wavePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(durationMillis = 9000, easing = LinearEasing), RepeatMode.Restart),
        label = "airflowWave",
    )

    Box(
        modifier
            .fillMaxWidth()
            .height(168.dp)
            .semantics { invisibleToUser() },
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCockpit(
                tone = tone,
                progress = animatedProgress,
                headlightsOn = headlightsOn,
                busy = busy,
                dashPhasePx = if (reducedMotion) 0f else dashPhase * density,
                wave = if (reducedMotion) 0f else wavePhase,
            )
        }
        Text(
            text = plate,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = 25.dp)
                .width(72.dp),
            color = tone.copy(alpha = 0.85f),
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = Mono, fontSize = 9.sp, letterSpacing = 0.8.sp),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

private fun DrawScope.drawCockpit(
    tone: Color,
    progress: Float,
    headlightsOn: Boolean,
    busy: Boolean,
    dashPhasePx: Float,
    wave: Float,
) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h * 0.54f

    drawAirflowLines(cx, cy, tone, busy, dashPhasePx, wave)
    drawGauge(cx, h * 0.62f, min(w * 0.30f, h * 0.52f), tone, progress)
    drawCar(cx, cy, tone, headlightsOn)
}

private fun DrawScope.drawAirflowLines(
    cx: Float,
    cy: Float,
    tone: Color,
    busy: Boolean,
    dashPhasePx: Float,
    wave: Float,
) {
    val w = size.width
    val spacing = 17.dp.toPx()
    val offsets = listOf(-2.4f, -1.5f, -0.6f, 0.6f, 1.5f, 2.4f)
    val dash = floatArrayOf(16.dp.toPx(), 12.dp.toPx())
    val alpha = if (busy) 0.16f else 0.10f

    offsets.forEachIndexed { index, offset ->
        val sign = when {
            offset > 0f -> 1f
            offset < 0f -> -1f
            else -> 0f
        }
        val baseY = cy + offset * spacing
        val wobble = sin(wave + index * 1.1f) * 2.dp.toPx()
        val path = Path().apply {
            moveTo(-24.dp.toPx(), baseY)
            cubicTo(
                x1 = w * 0.20f,
                y1 = baseY + wobble - sign * 3.dp.toPx(),
                x2 = w * 0.34f,
                y2 = baseY + wobble + sign * 18.dp.toPx(),
                x3 = w * 0.50f,
                y3 = baseY + sign * 26.dp.toPx(),
            )
            cubicTo(
                x1 = w * 0.66f,
                y1 = baseY + sign * 18.dp.toPx() - wobble,
                x2 = w * 0.80f,
                y2 = baseY + wobble + sign * 3.dp.toPx(),
                x3 = w + 24.dp.toPx(),
                y3 = baseY,
            )
        }
        drawPath(
            path = path,
            color = tone.copy(alpha = alpha * (1f - abs(offset) / 6f)),
            style = Stroke(
                width = 1.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(dash, phase = dashPhasePx),
            ),
        )
    }
}

private fun DrawScope.drawGauge(cx: Float, cy: Float, radius: Float, tone: Color, progress: Float) {
    val topLeft = Offset(cx - radius, cy - radius)
    val arcSize = Size(radius * 2f, radius * 2f)
    val stroke = 1.5.dp.toPx()

    drawArc(
        color = Dash.Border.copy(alpha = 0.5f),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    if (progress > 0f) {
        drawArc(
            color = tone.copy(alpha = 0.8f),
            startAngle = 180f,
            sweepAngle = 180f * progress,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }

    for (i in 0..12) {
        val fraction = i / 12f
        val angle = Math.toRadians((180f + 180f * fraction).toDouble())
        val major = i % 3 == 0
        val inner = radius - (if (major) 9.dp.toPx() else 6.dp.toPx())
        drawLine(
            color = if (fraction <= progress) tone.copy(alpha = 0.55f) else Dash.Border.copy(alpha = 0.55f),
            start = Offset(cx + cos(angle).toFloat() * radius, cy + sin(angle).toFloat() * radius),
            end = Offset(cx + cos(angle).toFloat() * inner, cy + sin(angle).toFloat() * inner),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawCar(cx: Float, cy: Float, tone: Color, headlightsOn: Boolean) {
    val carW = min(size.width * 0.66f, 300.dp.toPx())
    val carH = carW * 0.44f
    val left = cx - carW / 2f
    val top = cy - carH * 0.56f

    fun x(f: Float) = left + carW * f
    fun y(f: Float) = top + carH * f

    val line = Dash.Text.copy(alpha = 0.72f)
    val faint = Dash.Muted.copy(alpha = 0.55f)
    val bodyStroke = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    val thinStroke = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

    // Ground shadow and line.
    drawOval(
        color = Color.Black.copy(alpha = 0.35f),
        topLeft = Offset(x(0.08f), y(0.97f)),
        size = Size(carW * 0.84f, 7.dp.toPx()),
    )
    drawLine(
        color = Dash.BorderStrong.copy(alpha = 0.45f),
        start = Offset(x(-0.02f), y(1.02f)),
        end = Offset(x(1.02f), y(1.02f)),
        strokeWidth = 1.2.dp.toPx(),
        cap = StrokeCap.Round,
    )

    // Body outline.
    val body = Path().apply {
        moveTo(x(0.07f), y(0.72f))
        cubicTo(x(0.04f), y(0.58f), x(0.06f), y(0.48f), x(0.15f), y(0.44f))
        lineTo(x(0.25f), y(0.17f))
        cubicTo(x(0.29f), y(0.08f), x(0.36f), y(0.06f), x(0.44f), y(0.06f))
        lineTo(x(0.56f), y(0.06f))
        cubicTo(x(0.64f), y(0.06f), x(0.71f), y(0.08f), x(0.75f), y(0.17f))
        lineTo(x(0.85f), y(0.44f))
        cubicTo(x(0.94f), y(0.48f), x(0.96f), y(0.58f), x(0.93f), y(0.72f))
        lineTo(x(0.90f), y(0.86f))
        lineTo(x(0.10f), y(0.86f))
        close()
    }
    drawPath(body, color = Dash.Surface.copy(alpha = 0.94f))
    drawPath(body, color = line, style = bodyStroke)

    // Glasshouse.
    val glass = Path().apply {
        moveTo(x(0.27f), y(0.19f))
        lineTo(x(0.36f), y(0.11f))
        lineTo(x(0.64f), y(0.11f))
        lineTo(x(0.73f), y(0.19f))
        lineTo(x(0.77f), y(0.40f))
        lineTo(x(0.23f), y(0.40f))
        close()
    }
    drawPath(glass, color = Dash.Background.copy(alpha = 0.55f))
    drawPath(glass, color = faint, style = thinStroke)
    drawLine(color = faint, start = Offset(x(0.50f), y(0.11f)), end = Offset(x(0.50f), y(0.40f)), strokeWidth = 1.dp.toPx())

    // Mirrors.
    listOf(0.105f to 0.155f, 0.845f to 0.895f).forEach { (a, b) ->
        drawRoundRect(
            color = line,
            topLeft = Offset(x(a), y(0.31f)),
            size = Size(carW * (b - a), carH * 0.09f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            style = thinStroke,
        )
    }

    // Hood crease.
    val hood = Path().apply {
        moveTo(x(0.18f), y(0.47f))
        cubicTo(x(0.34f), y(0.53f), x(0.66f), y(0.53f), x(0.82f), y(0.47f))
    }
    drawPath(hood, color = faint.copy(alpha = 0.7f), style = thinStroke)

    // Grille and bumper.
    drawRoundRect(
        color = faint,
        topLeft = Offset(x(0.36f), y(0.58f)),
        size = Size(carW * 0.28f, carH * 0.14f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx(), 6.dp.toPx()),
        style = thinStroke,
    )
    for (i in 0..4) {
        val fx = 0.41f + i * 0.045f
        drawLine(color = faint, start = Offset(x(fx), y(0.61f)), end = Offset(x(fx), y(0.69f)), strokeWidth = 1.dp.toPx())
    }
    drawLine(color = faint, start = Offset(x(0.18f), y(0.81f)), end = Offset(x(0.82f), y(0.81f)), strokeWidth = 1.dp.toPx())

    // Licence plate (the text itself is an overlay in the composable).
    drawRoundRect(
        color = Dash.Background.copy(alpha = 0.8f),
        topLeft = Offset(x(0.38f), y(0.69f)),
        size = Size(carW * 0.24f, carH * 0.15f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx()),
    )
    drawRoundRect(
        color = Dash.BorderStrong.copy(alpha = 0.7f),
        topLeft = Offset(x(0.38f), y(0.69f)),
        size = Size(carW * 0.24f, carH * 0.15f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx()),
        style = thinStroke,
    )

    // Headlights: soft halo behind, filled lamp in front.
    val lampAlpha = if (headlightsOn) 0.92f else 0.30f
    listOf(0.075f to 0.245f, 0.755f to 0.925f).forEach { (a, b) ->
        drawRoundRect(
            color = tone.copy(alpha = if (headlightsOn) 0.13f else 0.04f),
            topLeft = Offset(x(a - 0.012f), y(0.525f)),
            size = Size(carW * ((b - a) + 0.024f), carH * 0.12f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx(), 8.dp.toPx()),
        )
        drawRoundRect(
            color = tone.copy(alpha = lampAlpha),
            topLeft = Offset(x(a), y(0.54f)),
            size = Size(carW * (b - a), carH * 0.095f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(7.dp.toPx(), 7.dp.toPx()),
        )
    }

    // Wheels.
    listOf(0.055f to 0.175f, 0.825f to 0.945f).forEach { (a, b) ->
        drawRoundRect(
            color = Dash.Background.copy(alpha = 0.85f),
            topLeft = Offset(x(a), y(0.76f)),
            size = Size(carW * (b - a), carH * 0.26f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx(), 6.dp.toPx()),
        )
        drawRoundRect(
            color = faint,
            topLeft = Offset(x(a), y(0.76f)),
            size = Size(carW * (b - a), carH * 0.26f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = thinStroke,
        )
        drawCircle(
            color = faint,
            radius = 3.dp.toPx(),
            center = Offset(x((a + b) / 2f), y(0.89f)),
            style = thinStroke,
        )
    }
}
