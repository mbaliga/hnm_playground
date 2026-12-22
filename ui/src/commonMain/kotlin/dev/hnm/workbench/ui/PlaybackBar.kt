package dev.hnm.workbench.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hnm.workbench.ui.components.TraceView
import dev.hnm.workbench.ui.model.EditorState

/** Outside scrolling content: physical output can always be stopped. */
@Composable
fun PlaybackBar(state: EditorState) {
    val playback by state.player.status.collectAsState()
    Surface {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (state.canPlay) "${state.playbackDeviceName} · ${playback.message}" else "Preview only · no playback device", modifier = Modifier.weight(1f), fontSize = 12.sp, maxLines = 2)
                Button(onClick = state::stopPlayback, enabled = playback.active) { Text("Stop") }
            }
            val playing = playback.playing
            if (state.showsPlayback && playing != null) TraceView(playing, playback.run, Modifier.fillMaxWidth().height(44.dp))
            state.workspaceMessage?.let { message ->
                Row {
                    Text(message, Modifier.weight(1f), fontSize = 13.sp)
                    TextButton(onClick = { state.workspaceMessage = null }) { Text("Dismiss") }
                }
            }
        }
    }
}
