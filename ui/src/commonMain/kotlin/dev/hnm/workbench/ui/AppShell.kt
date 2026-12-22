package dev.hnm.workbench.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hnm.workbench.core.library.ChromeSemantic
import dev.hnm.workbench.ui.components.DotGridSubstrate
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.nav.AppRoute
import dev.hnm.workbench.ui.nav.AppTab
import dev.hnm.workbench.ui.nav.MakeSourceKind
import dev.hnm.workbench.ui.screens.DeviceScreen
import dev.hnm.workbench.ui.screens.FeelScreen
import dev.hnm.workbench.ui.screens.MakeScreen
import dev.hnm.workbench.ui.screens.MakeSourceScreen
import dev.hnm.workbench.ui.theme.HyleColors
import dev.hnm.workbench.ui.theme.HyleRoles
import dev.hnm.workbench.ui.theme.HyleTokens
import dev.hnm.workbench.ui.theme.WorkbenchTheme

/**
 * The single-activity shell (UX brief §3.1/§3.2 D1/D2): three tabs — Feel (home), Make, Device — plus
 * the full-screen Editor route, entered from a tab and always returning to it. [WorkbenchApp] is what
 * the Editor route hosts, now with a real top bar (back arrow, rename, undo/redo — Phase 4); the
 * dense panel body underneath is otherwise unchanged.
 */
@Composable
fun AppShell(
    state: EditorState,
    onSelfTest: (() -> Unit)? = null,
    onCaptureDeviceReport: (() -> String)? = null,
    onReplayOnboarding: (() -> Unit)? = null,
    onReplaySplash: (() -> Unit)? = null,
    reducedMotion: Boolean = false,
    initialTab: AppTab = AppTab.FEEL,
    modifier: Modifier = Modifier,
) {
    val routeSaver = Saver<AppRoute, String>(
        save = { when(it) { is AppRoute.Tab -> "tab:${it.tab.name}"; is AppRoute.MakeSource -> "source:${it.kind.name}"; AppRoute.Editor -> "editor" } },
        restore = { value -> when { value.startsWith("tab:") -> AppRoute.Tab(AppTab.valueOf(value.substringAfter(':'))); value.startsWith("source:") -> AppRoute.MakeSource(MakeSourceKind.valueOf(value.substringAfter(':'))); else -> AppRoute.Editor } },
    )
    var route by rememberSaveable(stateSaver = routeSaver) { mutableStateOf<AppRoute>(AppRoute.Tab(initialTab)) }
    var returnTab by rememberSaveable { mutableStateOf(initialTab) }

    fun switchTab(tab: AppTab) {
        val current = route
        if (current is AppRoute.Tab && current.tab == tab) return
        state.chrome.play(ChromeSemantic.NAVIGATE)
        route = AppRoute.Tab(tab)
    }

    fun openEditor(fromTab: AppTab) {
        returnTab = fromTab
        route = AppRoute.Editor
    }

    fun closeEditor() {
        route = AppRoute.Tab(returnTab)
    }

    fun openMakeSource(kind: MakeSourceKind) {
        route = AppRoute.MakeSource(kind)
    }

    LaunchedEffect(state.requestedSource) {
        state.requestedSource?.let { route = AppRoute.MakeSource(it) }
        state.requestedSource = null
    }

    WorkbenchTheme {
    // Edge to edge is not optional on Android 15+: paint behind the system bars, keep controls clear of
    // them, of cutouts and of the keyboard. On desktop these insets are zero.
    BoxWithConstraints(modifier.fillMaxSize().background(HyleRoles.Background).windowInsetsPadding(WindowInsets.safeDrawing)) {
    // The keyboard takes from the height, so it must not decide whether there is a stage.
    val large = state.showsPlayback && maxWidth >= 700.dp && (maxHeight >= 560.dp || WindowInsets.ime.getBottom(LocalDensity.current) > 0)
    val current = route
    if (large && current !is AppRoute.Editor) {
        LargeLayout(
            state = state, route = current, maxWidth = maxWidth, maxHeight = maxHeight,
            onSelect = ::switchTab, onOpenEditor = ::openEditor, onOpenSource = ::openMakeSource,
            onBackToMake = { route = AppRoute.Tab(AppTab.MAKE) },
            onSelfTest = onSelfTest, onCaptureDeviceReport = onCaptureDeviceReport,
        )
        return@BoxWithConstraints
    }
    Column(Modifier.fillMaxSize()) {
    PlaybackBar(state)
    Box(Modifier.weight(1f)) {
    when (val r = route) {
        is AppRoute.Editor -> {
            // The Editor's own top bar (WorkbenchApp's EditorTopBar) supplies the back arrow via onBack.
            WorkbenchApp(state = state, onBack = ::closeEditor)
            // Android Back follows the same route as the visible back action.
            WorkspaceBackHandler(onBack = ::closeEditor)
        }
        is AppRoute.MakeSource -> {
            WorkspaceBackHandler { route = AppRoute.Tab(AppTab.MAKE) }
            MakeSourceScreen(
                kind = r.kind,
                state = state,
                onBack = { route = AppRoute.Tab(AppTab.MAKE) },
                onOpenEditor = { openEditor(AppTab.MAKE) },
            )
        }
        is AppRoute.Tab -> {
            Scaffold(
                containerColor = HyleRoles.Background,
                bottomBar = {
                    TabBar(selected = r.tab, onSelect = ::switchTab)
                },
            ) { padding ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(HyleRoles.Background),
                ) {
                    DotGridSubstrate(modifier = Modifier.fillMaxSize())
                    // A quick cross-fade between tabs (Hyle's Duration.Calm) so switching reads as
                    // motion, not a hard cut — skipped entirely under reduced motion.
                    AnimatedContent(
                        targetState = r.tab,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(snap()) togetherWith fadeOut(snap())
                            } else {
                                fadeIn(tween(HyleTokens.Duration.Calm)) togetherWith
                                    fadeOut(tween(HyleTokens.Duration.Instant))
                            }
                        },
                        label = "tab-content",
                    ) { tab ->
                        // Desktop adaptive layout: these screens read as a phone-width list; on a wide
                        // window, cap and center that column instead of stretching text edge to edge.
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.fillMaxHeight().widthIn(max = DESKTOP_MAX_CONTENT_WIDTH)) {
                                when (tab) {
                                    AppTab.FEEL -> FeelScreen(
                                        state = state,
                                        modifier = Modifier.fillMaxSize(),
                                        onOpenEditor = { openEditor(AppTab.FEEL) },
                                        onSelfTest = onSelfTest,
                                        onJumpToMakeWithPrompt = { prompt ->
                                            state.lastPrompt = prompt
                                            switchTab(AppTab.MAKE)
                                        },
                                        contentPadding = padding,
                                    )
                                    AppTab.MAKE -> MakeScreen(
                                        state = state,
                                        onOpenEditor = { openEditor(AppTab.MAKE) },
                                        onOpenSource = ::openMakeSource,
                                        contentPadding = padding,
                                    )
                                    AppTab.DEVICE -> DeviceScreen(
                                        state = state,
                                        onCaptureDeviceReport = onCaptureDeviceReport,
                                        onReplayOnboarding = onReplayOnboarding,
                                        onReplaySplash = onReplaySplash,
                                        contentPadding = padding,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

}
}
}
}

/** iPad: the effect across the top, played and watched there; what it is made from below, as wide as it needs. */
@Composable
private fun LargeLayout(
    state: EditorState,
    route: AppRoute,
    maxWidth: Dp,
    maxHeight: Dp,
    onSelect: (AppTab) -> Unit,
    onOpenEditor: (AppTab) -> Unit,
    onOpenSource: (MakeSourceKind) -> Unit,
    onBackToMake: () -> Unit,
    onSelfTest: (() -> Unit)?,
    onCaptureDeviceReport: (() -> String)?,
) {
    val tab = (route as? AppRoute.Tab)?.tab ?: AppTab.MAKE
    val source = (route as? AppRoute.MakeSource)?.kind
    if (source != null) WorkspaceBackHandler(onBack = onBackToMake)
    Column(Modifier.fillMaxSize()) {
        Stage(
            state = state, selected = tab, onSelect = { if (source != null && it == AppTab.MAKE) onBackToMake() else onSelect(it) },
            onOpenEditor = { onOpenEditor(tab) },
            height = if (tab == AppTab.DEVICE) null else (maxHeight * 0.26f).coerceIn(110.dp, 300.dp),
            onFeel = { if (source == MakeSourceKind.SOUND) state.feelSound() else state.playCurrent() },
        )
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.TopCenter) {
            when {
                source != null -> MakeSourceScreen(
                    kind = source, state = state, onBack = onBackToMake, onOpenEditor = { onOpenEditor(AppTab.MAKE) },
                    modifier = Modifier.widthIn(max = 860.dp), showResult = false,
                )
                tab == AppTab.FEEL -> FeelScreen(
                    state = state, onOpenEditor = { onOpenEditor(AppTab.FEEL) }, modifier = Modifier.fillMaxSize(), onSelfTest = onSelfTest,
                    onJumpToMakeWithPrompt = { state.lastPrompt = it; onSelect(AppTab.MAKE) },
                    columns = (maxWidth / 330.dp).toInt().coerceIn(2, 4),
                )
                tab == AppTab.MAKE -> MakeScreen(
                    state = state, onOpenEditor = { onOpenEditor(AppTab.MAKE) }, onOpenSource = onOpenSource, columns = 4, showResult = false,
                )
                else -> DeviceScreen(state = state, onCaptureDeviceReport = onCaptureDeviceReport, modifier = Modifier.widthIn(max = 860.dp))
            }
        }
    }
}

private val DESKTOP_MAX_CONTENT_WIDTH = 640.dp

@Composable
private fun TabBar(selected: AppTab, onSelect: (AppTab) -> Unit) {
    NavigationBar(containerColor = HyleColors.ControlSurface) {
        NavigationBarItem(
            selected = selected == AppTab.FEEL,
            onClick = { onSelect(AppTab.FEEL) },
            icon = { Text("●", fontSize = 16.sp) },
            label = { Text("Feel") },
            colors = tabColors(),
        )
        NavigationBarItem(
            selected = selected == AppTab.MAKE,
            onClick = { onSelect(AppTab.MAKE) },
            icon = { Text("✦", fontSize = 16.sp) },
            label = { Text("Make") },
            colors = tabColors(),
        )
        NavigationBarItem(
            selected = selected == AppTab.DEVICE,
            onClick = { onSelect(AppTab.DEVICE) },
            icon = { Text("◐", fontSize = 16.sp) },
            label = { Text("Device") },
            colors = tabColors(),
        )
    }
}

@Composable
private fun tabColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = HyleRoles.OnPrimaryAction,
    selectedTextColor = HyleRoles.SelectionOutline,
    indicatorColor = HyleRoles.PrimaryAction,
    unselectedIconColor = HyleRoles.Muted,
    unselectedTextColor = HyleRoles.Muted,
)
