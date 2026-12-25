package dev.hnm.workbench.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hnm.workbench.core.companion.WristPatterns
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.theme.HyleRoles

/** What was just made, with everything a person would do next in one place: feel it, keep it, refine it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResultCard(
    state: EditorState,
    onOpenEditor: () -> Unit,
    modifier: Modifier = Modifier,
    onFeel: () -> Unit = state::playCurrent,
) {
    // Saving only adds bookkeeping to the effect, so "Saved" stays until its content changes.
    var savedTracks by remember { mutableStateOf<Any?>(null) }
    val saved = savedTracks == state.pattern.tracks
    GlassSurface(modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(state.pattern.name, color = HyleRoles.OnSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (state.showsTrace) {
                val playback by state.player.status.collectAsState()
                TraceView(state.pattern, playback.run.takeIf { playback.playing == state.pattern }, Modifier.fillMaxWidth().height(64.dp))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onFeel,
                    enabled = state.canPlay,
                    colors = ButtonDefaults.buttonColors(containerColor = HyleRoles.PrimaryAction),
                ) { Text(playLabel(state), fontSize = 13.sp) }
                OutlinedButton(
                    onClick = { if (state.saveToLibrary() != null) savedTracks = state.pattern.tracks },
                    enabled = !saved,
                ) { Text(if (saved) "Saved ✓" else "Save", fontSize = 13.sp) }
                OutlinedButton(onClick = onOpenEditor) { Text("Refine or export", fontSize = 13.sp) }
            }
        }
    }
}

private fun playLabel(state: EditorState): String = when {
    !WristPatterns.hasSound(state.pattern) -> "▶ Feel it"
    WristPatterns.hasHaptics(state.pattern) -> "▶ Hear & feel it"
    else -> "▶ Hear it"
}
