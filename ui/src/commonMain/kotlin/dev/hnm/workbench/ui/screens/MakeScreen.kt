package dev.hnm.workbench.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hnm.workbench.ui.components.AssistantPanel
import dev.hnm.workbench.ui.components.GlassSurface
import dev.hnm.workbench.ui.components.ResultCard
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.nav.MakeSourceKind
import dev.hnm.workbench.ui.theme.HyleRoles

/**
 * Make — the create tab (UX brief §6.2). Top: the Assistant, one prompt box for describe-and-generate.
 * Below: a grid of source mini-flows (sound, rhythm, material…), each
 * opening a focused one-screen flow ([MakeSourceScreen]) that reuses the panel already built for it.
 */
@Composable
fun MakeScreen(
    state: EditorState,
    onOpenEditor: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSource: (MakeSourceKind) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
    columns: Int = 2,
    /** False where the effect and its actions are already on screen, on the stage of a large one. */
    showResult: Boolean = true,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().background(HyleRoles.Background),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 16.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // The stage of a large screen already says where this is.
        if (showResult) item {
            Text("Make something you can feel", color = HyleRoles.OnSurface, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "Say what it should feel like, or start from a sound, a rhythm or a material.",
                color = HyleRoles.Muted,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        item { AssistantPanel(state) }
        if (showResult && state.assistantMessage != null) {
            item { ResultCard(state, onOpenEditor) }
        }
        item {
            Text(
                "Or start from",
                color = HyleRoles.Muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        item {
            val kinds = MakeSourceKind.entries.filter { it != MakeSourceKind.TOUCH || state.touchPad }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cell = (maxWidth - TILE_GAP * (columns - 1)) / columns
                Column(verticalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                    for (row in tileRows(kinds, columns)) Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(TILE_GAP)) {
                        for (kind in row) SourceTile(kind, Modifier.width(cell * tileSpan(kind) + TILE_GAP * (tileSpan(kind) - 1))) { onOpenSource(kind) }
                    }
                }
            }
        }
    }
}

private val TILE_GAP = 10.dp

/** The touch pad is the most direct way in, so its tile is two wide. */
private fun tileSpan(kind: MakeSourceKind) = if (kind == MakeSourceKind.TOUCH) 2 else 1

private fun tileRows(kinds: List<MakeSourceKind>, columns: Int): List<List<MakeSourceKind>> {
    val rows = mutableListOf(mutableListOf<MakeSourceKind>())
    for (kind in kinds) {
        if (rows.last().sumOf(::tileSpan) + tileSpan(kind) > columns) rows += mutableListOf<MakeSourceKind>()
        rows.last() += kind
    }
    return rows
}

@Composable
private fun SourceTile(kind: MakeSourceKind, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GlassSurface(modifier = modifier.fillMaxHeight().heightIn(min = 92.dp).clickable(role = Role.Button) { onClick() }) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(kind.title, color = HyleRoles.OnSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(kind.blurb, color = HyleRoles.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
