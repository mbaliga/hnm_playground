package dev.hnm.workbench.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.hnm.workbench.core.corehaptics.CoreHapticsMapper
import dev.hnm.workbench.core.corehaptics.HapticTrace
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.ui.theme.HyleRoles
import dev.hnm.workbench.ui.theme.LocalReducedMotion

/**
 * What an effect feels like, drawn: height is strength, grain is sharpness. A dull buzz is one solid mass and
 * a crisp one a run of fine lines; a dull tap is broad and a crisp one a needle. While it plays, each part
 * lights up at the moment a motor would move. [run] changes with every play and is null in between.
 */
@Composable
fun TraceView(pattern: HapticAudioPattern, run: Long?, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.semantics { contentDescription = "Shape of ${pattern.name}" }) {
        val steps = (maxWidth / PITCH).toInt().coerceIn(8, 600)
        val trace = remember(pattern, steps) { HapticTrace(CoreHapticsMapper.plan(pattern), steps) }
        // Seconds since it started; far past the end when nothing is playing.
        var at by remember { mutableFloatStateOf(Float.MAX_VALUE) }
        LaunchedEffect(run, trace) {
            if (run == null) { at = Float.MAX_VALUE; return@LaunchedEffect }
            val start = withFrameNanos { it }
            while (at == Float.MAX_VALUE || at < trace.seconds + RING) withFrameNanos { at = (it - start) / 1e9f }
            at = Float.MAX_VALUE
        }
        val calm = LocalReducedMotion.current
        Canvas(Modifier.matchParentSize()) { drawTrace(trace, at, calm) }
    }
}

private fun DrawScope.drawTrace(trace: HapticTrace, at: Float, calm: Boolean) {
    if (trace.seconds <= 0.0) return
    val playing = at != Float.MAX_VALUE
    val middle = size.height / 2
    val pitch = size.width / trace.level.size
    // Room at both ends for a tap at the very start or end.
    fun x(seconds: Double) = 6.dp.toPx() + (seconds / trace.seconds * (size.width - 12.dp.toPx())).toFloat()

    fun ink(passed: Boolean) = when { !playing -> 0.78f; passed -> 0.95f; else -> 0.28f }

    val head = if (playing) x(at.toDouble().coerceAtMost(trace.seconds)) else 0f
    if (playing && !calm) {
        val strength = trace.strengthAt(at.toDouble())
        if (strength > 0.01f) {
            val radius = size.height * (0.35f + 0.65f * strength)
            drawCircle(
                Brush.radialGradient(listOf(HyleRoles.PlaybackGlow.copy(alpha = 0.34f * strength), Color.Transparent), Offset(head, middle), radius),
                radius, Offset(head, middle),
            )
        }
    }

    for (i in trace.level.indices) {
        val level = trace.level[i]
        if (level <= 0.004f) continue
        val left = x(i.toDouble() / trace.level.size * trace.seconds)
        val width = pitch * (1f - 0.72f * trace.sharpness[i])
        val half = (level * middle * 0.86f).coerceAtLeast(0.5f)
        drawRect(BUZZ.copy(alpha = ink(left <= head) * 0.62f), Offset(left, middle - half), Size(width, half * 2))
    }
    for (tap in trace.taps) {
        val center = x(tap.time)
        val width = (9f - 7f * tap.sharpness.toFloat()).dp.toPx()
        val half = (tap.intensity.toFloat() * middle * 0.94f).coerceAtLeast(2f)
        val since = at - tap.time.toFloat()
        val passed = playing && since >= 0f
        val lit = passed && since < RING
        drawRoundRect(
            (if (lit) HyleRoles.PlaybackGlow else HyleRoles.OnSurface).copy(alpha = ink(passed)),
            Offset(center - width / 2, middle - half), Size(width, half * 2), CornerRadius(width / 2),
        )
        if (lit && !calm) {
            val spread = since / RING
            drawCircle(
                HyleRoles.PlaybackGlow.copy(alpha = (1f - spread) * 0.5f * tap.intensity.toFloat()),
                radius = size.height * (0.12f + 0.5f * spread) * tap.intensity.toFloat(),
                center = Offset(center, middle), style = Stroke(1.5.dp.toPx()),
            )
        }
    }
}

private val PITCH = 4.dp
private const val RING = 0.35f
private val BUZZ = Color(0xFFC98A5B)
