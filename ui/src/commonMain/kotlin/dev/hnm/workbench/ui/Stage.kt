package dev.hnm.workbench.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hnm.workbench.ui.components.TraceView
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.nav.AppTab
import dev.hnm.workbench.ui.theme.HyleRoles

/**
 * The top of a large screen that cannot be felt: the current effect drawn across its whole width, played by
 * a touch anywhere on it. The three tabs sit above it as plain words, and their content uses the rest.
 */
@Composable
fun Stage(
    state: EditorState,
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    onOpenEditor: () -> Unit,
    /** Null shows the tabs alone, for a screen that is not about an effect. */
    height: Dp?,
    onFeel: () -> Unit = state::playCurrent,
) {
    val playback by state.player.status.collectAsState()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            for (tab in AppTab.entries) {
                val on = tab == selected
                Text(
                    tab.title,
                    Modifier.selectable(on, role = Role.Tab) { onSelect(tab) }.padding(horizontal = 12.dp, vertical = 14.dp),
                    color = if (on) HyleRoles.OnSurface else HyleRoles.Muted,
                    fontSize = 20.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            Spacer(Modifier.weight(1f))
            val message = state.workspaceMessage ?: playback.message.takeIf { !playback.active && it != "Ready" && it != "Stopped" }
            if (message != null) Text(
                message,
                Modifier.weight(3f, fill = false).clickable(onClickLabel = "Dismiss") { state.workspaceMessage = null }.padding(8.dp),
                color = HyleRoles.Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (height == null) return@Column
        val shown = playback.playing ?: state.pattern
        Box(
            Modifier.fillMaxWidth().height(height).clickable(
                remember { MutableInteractionSource() }, indication = null,
                onClickLabel = if (playback.active) "Stop" else "Play", role = Role.Button,
            ) { if (playback.active) state.stopPlayback() else onFeel() },
        ) {
            TraceView(shown, playback.run.takeIf { playback.playing != null }, Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 12.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 32.dp, end = 24.dp, bottom = 8.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(shown.name, color = HyleRoles.OnSurface, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (playback.active) "Tap the shape to stop" else "Tap the shape to play", color = HyleRoles.Muted, fontSize = 12.sp)
            }
            // Saving only adds bookkeeping to the effect, so "Saved" stays until its content changes.
            var savedTracks by remember { mutableStateOf<Any?>(null) }
            val saved = savedTracks == state.pattern.tracks
            TextButton(onClick = { if (state.saveToLibrary() != null) savedTracks = state.pattern.tracks }, enabled = !saved) {
                Text(if (saved) "Saved" else "Save", fontSize = 15.sp)
            }
            TextButton(onClick = onOpenEditor) { Text("Refine or export", fontSize = 15.sp) }
        }
    }
}
