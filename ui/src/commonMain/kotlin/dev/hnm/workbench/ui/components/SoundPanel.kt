package dev.hnm.workbench.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hnm.workbench.core.design.SoundAnalysis
import dev.hnm.workbench.core.design.SoundFeel
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.Transient
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.theme.HyleRoles
import dev.hnm.workbench.ui.theme.WorkbenchColors

/**
 * Make → Sound: choose a recording and it comes back as haptics. Three sliders shape the result, and
 * every change is felt as soon as the slider is released.
 */
@Composable
fun SoundPanel(state: EditorState, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Choose a sound. Its beats become taps, and the rest becomes a buzz that follows it.",
            color = HyleRoles.Muted,
            fontSize = 13.sp,
        )
        Button(
            onClick = { state.pickSound?.invoke() },
            enabled = state.pickSound != null && !state.soundBusy,
            colors = ButtonDefaults.buttonColors(containerColor = HyleRoles.PrimaryAction),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(
                when {
                    state.soundBusy -> "Listening…"
                    state.sound == null -> "Choose a sound file"
                    else -> "Choose another sound"
                },
                fontSize = 14.sp,
            )
        }
        state.soundError?.let { Text(it, color = HyleRoles.Destructive, fontSize = 13.sp) }

        val sound = state.sound ?: return@Column
        SoundShape(sound, state)
        Text(
            buildString {
                append("${sound.name} · ${(sound.seconds * 10).toInt() / 10.0} s")
                if (sound.truncated) append(" · first ${SoundToHaptics.MAX_SECONDS.toInt()} s of the file")
            },
            color = HyleRoles.Muted,
            fontSize = 12.sp,
        )
        FeelSlider(state, "Strength", state.soundFeel.strength) { copy(strength = it) }
        FeelSlider(state, "Taps", state.soundFeel.taps) { copy(taps = it) }
        FeelSlider(state, "Body", state.soundFeel.body) { copy(body = it) }
        if (state.canPlay) {
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(state.playSoundToo, role = Role.Switch) { state.playSoundToo = it }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Play the sound with it", color = HyleRoles.OnSurface, fontSize = 13.sp)
                    Text("For comparing. Only the haptics are saved.", color = HyleRoles.Muted, fontSize = 12.sp)
                }
                Switch(checked = state.playSoundToo, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun FeelSlider(state: EditorState, label: String, value: Double, change: SoundFeel.(Double) -> SoundFeel) {
    LabeledSlider(
        label = label,
        value = value,
        valueLabel = "${(value * 100).toInt()}%",
        onChangeFinished = { state.commitEdit(); if (state.instantFeel && state.canPlay) state.feelSound() },
    ) { state.shapeSound(state.soundFeel.change(it)) }
}

/** The sound's loudness, with the taps found in it. */
@Composable
private fun SoundShape(sound: SoundAnalysis, state: EditorState) {
    val taps = state.pattern.tracks.filterIsInstance<HapticTrack>().flatMap { it.events }.filterIsInstance<Transient>()
    Canvas(
        Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(12.dp)).background(WorkbenchColors.Surface).padding(8.dp),
    ) {
        val columns = size.width.toInt().coerceIn(1, 400)
        val stride = size.width / columns
        for (x in 0 until columns) {
            val from = x * sound.level.size / columns
            val to = ((x + 1) * sound.level.size / columns).coerceIn(from + 1, sound.level.size)
            var peak = 0.0
            for (i in from until to) peak = maxOf(peak, sound.level[i])
            val h = (peak * size.height).toFloat().coerceAtLeast(1f)
            drawLine(
                WorkbenchColors.Haptic.copy(alpha = 0.45f),
                Offset(x * stride, size.height), Offset(x * stride, size.height - h), stride,
            )
        }
        for (tap in taps) {
            val x = (tap.time / sound.seconds * size.width).toFloat().coerceIn(0f, size.width)
            drawLine(HyleRoles.PlaybackGlow, Offset(x, size.height), Offset(x, size.height * (1f - tap.intensity.toFloat())), 2.dp.toPx())
        }
    }
}
