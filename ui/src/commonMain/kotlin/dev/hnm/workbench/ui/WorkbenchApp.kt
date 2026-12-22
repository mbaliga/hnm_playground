package dev.hnm.workbench.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.hnm.workbench.ui.onboarding.OnboardingPreferences
import dev.hnm.workbench.ui.onboarding.OnboardingScreen
import dev.hnm.workbench.ui.splash.SplashPreferences
import dev.hnm.workbench.ui.splash.shouldShowSplash
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hnm.workbench.ui.components.AssistantPanel
import dev.hnm.workbench.ui.components.BatteryBadge
import dev.hnm.workbench.ui.components.CapabilityPanel
import dev.hnm.workbench.ui.components.EnvelopeEditor
import dev.hnm.workbench.ui.components.ExportPanel
import dev.hnm.workbench.ui.components.GlyphRec
import dev.hnm.workbench.ui.components.ImportPanel
import dev.hnm.workbench.ui.components.GlyphStop
import dev.hnm.workbench.ui.components.InspectorPanel
import dev.hnm.workbench.ui.components.KeypadCell
import dev.hnm.workbench.ui.components.LibraryPanel
import dev.hnm.workbench.ui.components.MaterialPalette
import dev.hnm.workbench.ui.components.MotionPalette
import dev.hnm.workbench.ui.components.NavigatorPanel
import dev.hnm.workbench.ui.components.PalettePanel
import dev.hnm.workbench.ui.components.RecordingDot
import dev.hnm.workbench.ui.components.RhythmCapturePanel
import dev.hnm.workbench.ui.components.ScanlineOverlay
import dev.hnm.workbench.ui.components.SpeakerGrille
import dev.hnm.workbench.ui.components.SplashScreen
import dev.hnm.workbench.ui.components.TexturePalette
import dev.hnm.workbench.ui.components.TimelineView
import dev.hnm.workbench.ui.components.WalkthroughCard
import dev.hnm.workbench.core.ir.PatternSerialization
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.model.WorkspaceMode
import dev.hnm.workbench.ui.theme.HyleRoles
import dev.hnm.workbench.ui.theme.LocalReducedMotion
import dev.hnm.workbench.ui.theme.WorkbenchColors
import dev.hnm.workbench.ui.theme.WorkbenchTheme

/**
 * Editor root using recorder2.html's all-dark device language:
 *   • Pitch-black page; device shell is a 160° near-black gradient with 42dp corners
 *   • Screen area #141210 with CRT scanlines for all content
 *   • Chin: dark battery pill + speaker grille
 *   • Transport: a monolithic keypad slab (#050402) of recessed crater keys, hairline seams
 * Responsive: narrow collapses to one scrolling column; wide uses two.
 */
@Composable
fun WorkbenchApp(
    state: EditorState = remember { EditorState() },
    onBack: (() -> Unit)? = null,
) {
    WorkbenchTheme {
        // Pitch-black page (recorder2 body background:#000)
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val narrow = maxWidth < 752.dp
                // On the smallest phones the drawn device would take a quarter of the width: show its screen alone.
                if (maxWidth < 400.dp) NarrowLayout(state, onBack) else DeviceShell(Modifier.padding(16.dp)) {
                    if (narrow) NarrowLayout(state, onBack)
                    else WideLayout(state, onBack)
                }
            }
        }
    }
}

/**
 * The app with a procedural splash overlaid on first launch, followed by the six-beat onboarding
 * walkthrough the first time it hasn't been completed. The splash's visual, sound and haptics all come
 * from one seed-selected [dev.hnm.workbench.core.design.SplashScene]; when it finishes (or is tapped)
 * onboarding shows (if not already done), then the workbench is revealed. [WorkbenchApp] itself stays
 * splash/onboarding-free so headless render tests of the editor are unaffected.
 */
@Composable
fun WorkbenchWithSplash(
    state: EditorState = remember { EditorState() },
    seed: Int = 0,
    onSelfTest: (() -> Unit)? = null,
    onCaptureDeviceReport: (() -> String)? = null,
    preferences: SplashPreferences = remember { SplashPreferences.inMemory() },
    onboardingPreferences: OnboardingPreferences = remember { OnboardingPreferences.inMemory() },
    reducedMotion: Boolean = false,
) {
    var showSplash by remember { mutableStateOf(preferences.shouldShowSplash()) }
    // If the splash won't show this launch, onboarding's gate needs to be decided up front instead of
    // waiting for a splash onFinished callback that will never fire.
    var showOnboarding by remember { mutableStateOf(!preferences.shouldShowSplash() && !onboardingPreferences.completed) }
    LaunchedEffect(Unit) { preferences.launchCount += 1 }
    val scene = remember(seed) { dev.hnm.workbench.core.design.SplashMotifs.generate(seed) }
    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        AppShell(
            state = state,
            onSelfTest = onSelfTest,
            onCaptureDeviceReport = onCaptureDeviceReport,
            onReplayOnboarding = { showOnboarding = true },
            onReplaySplash = { showSplash = true },
            reducedMotion = reducedMotion,
        )
        if (showSplash) {
            SplashScreen(
                scene = scene,
                onStart = { if (state.canPlay) state.player.play(scene.pattern) },
                onFinished = {
                    showSplash = false
                    showOnboarding = !onboardingPreferences.completed
                },
                reducedMotion = reducedMotion,
            )
        } else if (showOnboarding) {
            OnboardingScreen(
                onComplete = { mode ->
                    state.workspaceMode = mode
                    onboardingPreferences.completed = true
                    showOnboarding = false
                },
            )
        }
    }
}

/** Phone: one scrolling column inside the screen, transport slab pinned in the flow. */
@Composable
private fun NarrowLayout(state: EditorState, onBack: (() -> Unit)?) {
    val scroll = rememberScrollState()
    ScreenPanel(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            EditorTopBar(state, onBack)
            WalkthroughCard(initiallyOpen = false)
            AssistantPanel(state)
            HorizontalDivider(color = WorkbenchColors.Grid)
            TimelineView(state)
            ChinRow()
            KeypadSlab(state)
            InspectorPanel(state)
            HorizontalDivider(color = WorkbenchColors.Grid)
            CapabilityPanel(state)
            EnvelopeEditor(state)
            LibraryPanel(state)
            ImportPanel(state)
            RhythmCapturePanel(state)
            HorizontalDivider(color = WorkbenchColors.Grid)
            MotionPalette(state)
            TexturePalette(state)
            MaterialPalette(state)
            NavigatorPanel(state)
            PalettePanel(state)
            HorizontalDivider(color = WorkbenchColors.Grid)
            ExportPanel(state)
        }
    }
}

/** Desktop: two columns inside one dark screen. */
@Composable
private fun WideLayout(state: EditorState, onBack: (() -> Unit)?) {
    ScreenPanel(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            val leftScroll = rememberScrollState()
            Column(
                Modifier.weight(1.4f).verticalScroll(leftScroll),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                EditorTopBar(state, onBack)
                WalkthroughCard(initiallyOpen = state.isNewcomer)
                AssistantPanel(state)
                HorizontalDivider(color = WorkbenchColors.Grid)
                TimelineView(state)
                EnvelopeEditor(state)
                HorizontalDivider(color = WorkbenchColors.Grid)
                LibraryPanel(state)
                ImportPanel(state)
                HorizontalDivider(color = WorkbenchColors.Grid)
                RhythmCapturePanel(state)
                HorizontalDivider(color = WorkbenchColors.Grid)
                MotionPalette(state)
                TexturePalette(state)
                MaterialPalette(state)
                NavigatorPanel(state)
                PalettePanel(state)
            }
            val rightScroll = rememberScrollState()
            Column(
                Modifier.weight(1f).verticalScroll(rightScroll),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ChinRow()
                KeypadSlab(state)
                HorizontalDivider(color = WorkbenchColors.Grid)
                CapabilityPanel(state)
                InspectorPanel(state)
                HorizontalDivider(color = WorkbenchColors.Grid)
                ExportPanel(state)
            }
        }
    }
}

/**
 * Outer device shell (recorder2 .device): 160° near-black gradient, 42dp corners, thin border,
 * deep drop-shadow.
 */
@Composable
private fun DeviceShell(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .shadow(40.dp, RoundedCornerShape(42.dp))
            .clip(RoundedCornerShape(42.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        WorkbenchColors.ShellTop,
                        WorkbenchColors.ShellMid,
                        WorkbenchColors.ShellLo,
                    ),
                )
            )
            .border(1.dp, WorkbenchColors.ShellBorder, RoundedCornerShape(42.dp))
            .padding(14.dp),
    ) {
        content()
    }
}

/** Dark screen surface (recorder2 .screen): #141210, 20dp corners, CRT scanlines on top. */
@Composable
private fun ScreenPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(26.dp))
            .background(WorkbenchColors.Screen),
    ) {
        content()
        ScanlineOverlay(Modifier.matchParentSize())
    }
}

/**
 * Editor top bar (recorder2 .statusbar, extended for Phase 4): back arrow (when hosted inside
 * [dev.hnm.workbench.ui.AppShell]'s Editor route), the pattern name (tap to rename) with its event
 * counts, and undo/redo.
 */
@Composable
private fun EditorTopBar(state: EditorState, onBack: (() -> Unit)?) {
    var renaming by remember { mutableStateOf(false) }
    var editingJson by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (onBack != null) BarKey("←", "Back", onClick = onBack) else Text("EDIT", color = WorkbenchColors.Muted, fontSize = 11.sp)
        Column(
            Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = "Rename") { renaming = true },
            verticalArrangement = Arrangement.Center,
        ) {
            Text(state.pattern.name, color = WorkbenchColors.Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${state.hapticEvents.size} haptic · ${state.audioEvents.size} sound · tap to rename",
                color = WorkbenchColors.InkDim,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Technical-workspace-only: Edit-as-JSON is a power-user tool, hidden in the default Vibe mode.
        if (state.workspaceMode == WorkspaceMode.TECHNICAL) BarKey("{ }", "Edit as JSON") { editingJson = true }
        BarKey("↶", "Undo", enabled = state.canUndo) { state.undo(); state.feelChange() }
        BarKey("↷", "Redo", enabled = state.canRedo) { state.redo(); state.feelChange() }
    }
    if (renaming) {
        RenamePatternDialog(state = state, onDismiss = { renaming = false })
    }
    if (editingJson) {
        EditAsJsonSheet(state = state, onDismiss = { editingJson = false })
    }
}

/** A top-bar key: a glyph with a full-size touch target and a spoken name. */
@Composable
private fun BarKey(glyph: String, name: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClickLabel = name, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            glyph,
            color = if (enabled) WorkbenchColors.Ink else WorkbenchColors.Muted,
            fontSize = 18.sp,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun RenamePatternDialog(state: EditorState, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(state.pattern.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename pattern") },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
        },
        confirmButton = {
            TextButton(onClick = { state.renamePattern(text); onDismiss() }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * The "Edit as JSON" sheet (Phase 5, technical workspace): the raw IR, round-tripped through
 * [PatternSerialization] rather than through sliders. Applying invalid JSON shows an inline error
 * and leaves the pattern untouched — it never throws into the UI.
 */
@Composable
private fun EditAsJsonSheet(state: EditorState, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(PatternSerialization.encode(state.pattern)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit as JSON") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().height(320.dp),
                )
                state.jsonEditError?.let {
                    Text(it, color = HyleRoles.Destructive, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (state.applyPatternJson(text)) onDismiss() }) { Text("Apply") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** Chin row (recorder2 .chinrow): dark battery pill + speaker grille. */
@Composable
private fun ChinRow() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("HAFX STUDIO", color = WorkbenchColors.Muted, fontSize = 12.sp)
        SpeakerGrille(Modifier.weight(1f).height(34.dp))
    }
}

/**
 * The transport slab (recorder2 .controls): one rounded #050402 surface with 2dp seams.
 * Layout: [big Play] [big Stop] [Replay].
 * Mapping to the workbench: Play → play current; Stop → cancel current playback; Replay → play current again.
 * (The third column used to also hold a "Gallery" key into the legacy native-Views feel-test gallery;
 * that activity is gone as of Phase 7, so Replay now fills the whole column.)
 */
@Composable
private fun KeypadSlab(state: EditorState) {
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(WorkbenchColors.SlabBg)
                .padding(2.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().height(120.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // Big Play key: violet action glyph (GlyphRec), radium "armed/live" glow when playable —
                // the D5 split between primary-action color and playback/live-state color.
                KeypadCell(
                    onClick = { state.playCurrent() },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    domeFraction = 0.80f,
                    glow = if (state.canPlay) HyleRoles.PlaybackGlow else Color.Transparent,
                    glyph = { Column(horizontalAlignment=Alignment.CenterHorizontally) { Text("▶",color=WorkbenchColors.Icon,fontSize=22.sp); Text("Play",color=WorkbenchColors.OnSurface,fontSize=12.sp) } },
                )
                // Big Stop key
                KeypadCell(
                    onClick = { state.stopPlayback() },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    domeFraction = 0.80f,
                    glyph = { Column(horizontalAlignment=Alignment.CenterHorizontally) { GlyphStop(); Text("Stop",color=WorkbenchColors.OnSurface,fontSize=12.sp) } },
                )
                // Replay key
                KeypadCell(
                    onClick = { state.playCurrent() },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    domeFraction = 0.70f,
                    glyph = { Column(horizontalAlignment=Alignment.CenterHorizontally) { Text("↻", color=WorkbenchColors.Icon,fontSize=22.sp); Text("Replay",color=WorkbenchColors.OnSurface,fontSize=12.sp) } },
                )
            }
        }
        if (!state.canPlay) {
            Text(
                "Nothing here can play sound or vibration",
                color = WorkbenchColors.InkDim,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}
