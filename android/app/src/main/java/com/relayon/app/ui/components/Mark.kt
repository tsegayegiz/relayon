package com.relayon.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.relayon.app.ui.theme.Rc
import kotlin.math.PI
import kotlin.math.sin

/**
 * The Relayon mark (two opposed relay arrows), drawn live so it can animate.
 * [progress] draws the strokes in (0..1); [flow] nudges the arrows along their direction.
 */
@Composable
fun RelayonMark(
    size: Dp,
    modifier: Modifier = Modifier,
    color: Color = Rc.Ink,
    progress: Float = 1f,
    flow: Float = 0f,
) {
    Canvas(modifier.size(size)) { drawMark(color, progress, flow) }
}

private fun DrawScope.drawMark(color: Color, progress: Float, flow: Float) {
    val k = this.size.minDimension / 120f
    val stroke = Stroke(width = 10f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val shift = flow * 4f * k

    fun arrow(points: List<Offset>, dx: Float) {
        val full = Path().apply {
            moveTo(points[0].x * k + dx, points[0].y * k)
            for (i in 1 until points.size) lineTo(points[i].x * k + dx, points[i].y * k)
        }
        val path = if (progress >= 1f) {
            full
        } else {
            val pm = PathMeasure().apply { setPath(full, false) }
            Path().also { pm.getSegment(0f, pm.length * progress.coerceIn(0f, 1f), it, true) }
        }
        drawPath(path, color, style = stroke)
        val dotScale = ((progress - 0.15f) / 0.3f).coerceIn(0f, 1f)
        if (dotScale > 0f) drawCircle(color, radius = 6f * k * dotScale, center = Offset(points[0].x * k + dx, points[0].y * k))
    }

    arrow(listOf(Offset(24f, 74f), Offset(68f, 74f), Offset(50f, 92f)), shift)
    arrow(listOf(Offset(96f, 46f), Offset(52f, 46f), Offset(70f, 28f)), -shift)
}

/** The mark inside softly expanding rings: the "listening" heartbeat on the dashboard. */
@Composable
fun PulsingMark(size: Dp, active: Boolean, ringColor: Color = Rc.Ink, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "pulse")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "phase")
    val flowPhase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "flow")
    Box(modifier.size(size * 2.2f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size * 2.2f)) {
            val maxR = this.size.minDimension / 2f
            val minR = size.toPx() * 0.62f
            // Static guide rings.
            drawCircle(Rc.BorderSubtle, radius = minR, style = Stroke(1.dp.toPx()))
            drawCircle(Rc.BorderSubtle.copy(alpha = 0.6f), radius = (minR + maxR) / 2f, style = Stroke(1.dp.toPx()))
            if (!active) {
                // Stopped: a solid ring in the status colour, so "off" never looks like "fine".
                drawCircle(ringColor, radius = minR, style = Stroke(2.dp.toPx()))
            } else {
                for (i in 0 until 3) {
                    val p = (phase + i / 3f) % 1f
                    val r = minR + (maxR - minR) * p
                    drawCircle(ringColor.copy(alpha = (1f - p) * 0.22f), radius = r, style = Stroke(1.5.dp.toPx()))
                }
            }
        }
        val flow = if (active) sin(flowPhase * 2 * PI).toFloat() else 0f
        RelayonMark(size, flow = flow)
    }
}
