package dev.hnm.workbench.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MakeScreen(
    state: EditorState,
    onOpenEditor: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSource: (MakeSourceKind) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().background(HyleRoles.Background),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = contentPadding.calculateTopPadding() + 16.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Make something you can feel", color = HyleRoles.OnSurface, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "Say what it should feel like, or start from a sound, a rhythm or a material.",
                color = HyleRoles.Muted,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        item { AssistantPanel(state) }
        if (state.assistantMessage != null) {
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
            // A plain FlowRow (as the other palettes already use) rather than a LazyVerticalGrid, which
            // would need an explicit bounded height to nest inside this LazyColumn's item.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = 2,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (kind in MakeSourceKind.entries) {
                    SourceTile(
                        kind = kind,
                        modifier = Modifier.weight(1f).widthIn(min = 140.dp),
                        onClick = { onOpenSource(kind) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceTile(kind: MakeSourceKind, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GlassSurface(modifier = modifier.heightIn(min = 92.dp).clickable(role = Role.Button) { onClick() }) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(kind.title, color = HyleRoles.OnSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(kind.blurb, color = HyleRoles.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
