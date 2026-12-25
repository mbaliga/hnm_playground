package dev.hnm.workbench.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hnm.workbench.core.companion.WristPatterns
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.model.ExportKind
import dev.hnm.workbench.ui.theme.WorkbenchColors

/**
 * Live export preview (M5). The exporters are pure functions of the IR, so this always reflects the
 * current pattern + target. Includes the discrete haptic schedule so degradation is visible.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportPanel(state: EditorState, modifier: Modifier = Modifier) {
    Column(modifier) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (kind in ExportKind.entries) {
                FilterChip(
                    selected = state.exportKind == kind,
                    onClick = { state.exportKind = kind },
                    label = { Text(kind.label, fontSize = 12.sp) },
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.exportFile != null) Button(onClick = state::saveCurrentExport) { Text("Save as file") }
            if (state.shareExport != null) OutlinedButton(onClick = state::shareCurrentExport) { Text(state.shareLabel) }
            if (state.exportFile != null && WristPatterns.hasSound(state.pattern)) {
                OutlinedButton(onClick = state::exportAudio) { Text("Save sound WAV") }
            }
        }
        Text(
            when (state.exportKind) {
                ExportKind.JSON -> "Everything in the effect. Opens again in HAfx Studio."
                ExportKind.KOTLIN -> "Paste into an Android app."
                ExportKind.AHAP -> "For iPhone apps, through Core Haptics."
                ExportKind.WAVEFORM -> "Timings and strengths. Clackpad imports this as a custom key haptic."
            } + " The profile chosen under Compatibility preview shapes Android code.",
            color = WorkbenchColors.Muted,
            fontSize = 12.sp,
        )
        // No internal scroll/fillMaxSize: this panel always sits inside a scrolling parent column, so a
        // nested scroll here would measure with infinite height. Lay out at natural height instead.
        SelectionContainer { Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(
                state.exportText(),
                color = WorkbenchColors.OnSurface,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                "\n— scheduled commands (${state.capabilities.actuatorType}) —",
                color = WorkbenchColors.Muted,
                fontSize = 10.sp,
            )
            Text(
                state.scheduleSummary,
                color = WorkbenchColors.Muted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}
}
