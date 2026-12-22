package dev.hnm.workbench.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hnm.workbench.core.design.TouchRecorder
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.theme.HyleRoles
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Make → Touch: the motor follows a finger, and what was drawn is the effect. Up is stronger, right is
 * sharper; the pad's own grain says so. A pause ends the drawing, and the next touch starts a new one.
 */
@Composable
fun TouchPanel(state: EditorState, modifier: Modifier = Modifier, height: Dp = 320.dp) {
    val recorder = remember { TouchRecorder() }
    val scope = rememberCoroutineScope()
    var drawn by remember { mutableIntStateOf(0) } // Redraws; the recorder itself is not observable.
    var finger by remember { mutableStateOf<Offset?>(null) }
    var finished by remember { mutableStateOf(false) }
    var pause by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) { onDispose { state.live?.end() } }

    fun finish() {
        val effect = recorder.toPattern() ?: return
        finished = true
        state.load(effect)
        // On a phone the hand has just felt it; where there is no motor this is the first time it is heard.
        if (state.live == null) state.feelChange()
    }

    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(24.dp)).background(HyleRoles.Surface)
                .semantics { contentDescription = "Touch pad. Up is stronger, right is sharper." }
                .pointerInput(state) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume() // Or the page would scroll away under the finger.
                        pause?.cancel()
                        if (finished) { recorder.clear(); finished = false }
                        fun strength(at: Offset) = (1.0 - at.y / size.height).coerceIn(0.02, 1.0)
                        fun sharpness(at: Offset) = (at.x / size.width.toDouble()).coerceIn(0.0, 1.0)
                        val recording = recorder.begin(down.uptimeMillis / 1000.0, strength(down.position), sharpness(down.position))
                        if (recording) state.live?.begin(strength(down.position), sharpness(down.position))
                        finger = down.position
                        drawn++
                        var last = down
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            last = change
                            if (!change.pressed) break
                            recorder.move(change.uptimeMillis / 1000.0, strength(change.position), sharpness(change.position))
                            if (recording) state.live?.move(strength(change.position), sharpness(change.position))
                            finger = change.position
                            drawn++
                        }
                        recorder.end(last.uptimeMillis / 1000.0)
                        state.live?.end()
                        finger = null
                        drawn++
                        pause = scope.launch { delay(PAUSE_MS); finish() }
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                // The grain: dots grow with strength and close up with sharpness.
                val rows = 11
                for (row in 0 until rows) {
                    val up = 1f - (row + 0.5f) / rows
                    val y = (row + 0.5f) / rows * size.height
                    var x = 14.dp.toPx()
                    while (x < size.width - 4.dp.toPx()) {
                        val right = x / size.width
                        drawCircle(HyleRoles.OnSurface.copy(alpha = 0.10f + 0.12f * up), (0.6f + 2.2f * up).dp.toPx(), Offset(x, y))
                        x += (26f - 18f * right).dp.toPx()
                    }
                }
                if (drawn < 0) return@Canvas // Reads the counter, so that every change redraws.
                val strokes = recorder.points
                strokes.forEachIndexed { index, stroke ->
                    val alpha = if (finished) 0.45f else (1f - 0.18f * (strokes.lastIndex - index)).coerceAtLeast(0.25f)
                    fun at(i: Int) = Offset(stroke[i].sharpness.toFloat() * size.width, (1f - stroke[i].strength.toFloat()) * size.height)
                    // Mixed rather than see-through, or every joint of the line would show.
                    val ink = lerp(HyleRoles.Surface, HyleRoles.PlaybackGlow, alpha)
                    if (stroke.size == 1) drawCircle(ink, 6.dp.toPx(), at(0))
                    for (i in 1 until stroke.size) drawLine(
                        ink, at(i - 1), at(i),
                        strokeWidth = (2f + 9f * stroke[i].strength.toFloat()).dp.toPx(), cap = StrokeCap.Round,
                    )
                }
                finger?.let {
                    val strength = 1f - it.y / size.height
                    val radius = (48f + 70f * strength).dp.toPx()
                    drawCircle(Brush.radialGradient(listOf(HyleRoles.PlaybackGlow.copy(alpha = 0.4f), Color.Transparent), it, radius), radius, it)
                }
            }
            Text("stronger", Modifier.align(Alignment.TopStart).padding(14.dp), HyleRoles.Muted, 11.sp)
            Text("sharper", Modifier.align(Alignment.BottomEnd).padding(14.dp), HyleRoles.Muted, 11.sp)
        }
        Text(
            if (finished) "Touch again to draw a new one." else "Tap or draw. Pause to finish.",
            Modifier.padding(top = 10.dp), HyleRoles.Muted, 13.sp,
        )
    }
}

private const val PAUSE_MS = 900L
