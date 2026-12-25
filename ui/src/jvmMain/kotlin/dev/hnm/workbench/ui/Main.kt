package dev.hnm.workbench.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.hnm.workbench.core.companion.WorkspaceFiles
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.library.BuiltInPatterns
import dev.hnm.workbench.ui.desktop.DesktopPatternPlayer
import dev.hnm.workbench.ui.desktop.DesktopSoundFile
import dev.hnm.workbench.ui.desktop.DesktopWorkspaceStore
import dev.hnm.workbench.ui.desktop.SmokeTest
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.nav.AppTab
import org.jetbrains.skia.Image
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** The packaged version (see hafx.versionName in gradle.properties); "dev" from an IDE. */
private val VERSION: String = System.getProperty("hafx.version") ?: "dev"

/** Desktop entrypoint: `./gradlew :ui:run`, and the main class of the packaged app. */
fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "--version" -> return println("HAfx Studio $VERSION")
        "--smoke" -> {
            runCatching { SmokeTest.run(File(args.getOrElse(1) { "hafx-smoke" }), VERSION) }
                .onFailure { it.printStackTrace(); exitProcess(1) }
            exitProcess(0)
        }
    }
    val store = DesktopWorkspaceStore()
    application {
        val windowState = rememberWindowState(size = DpSize(1180.dp, 820.dp))
        // Light or dark app icon to match the OS appearance (the Android launcher icon does the same via
        // values-night). Where the OS theme can't be read, this falls back to the light icon.
        val darkOs = isSystemInDarkTheme()
        val icon = remember(darkOs) { AppIcon.painter(dark = darkOs) }
        val state = remember {
            // A moment after the last change, so dragging a slider is one write and a crash costs nothing.
            var draft: HapticAudioPattern? = null
            val autosave = Timer(500) { draft?.let { runCatching { store.saveDraft(it) } } }.apply { isRepeats = false }
            EditorState(store.library, store.loadDraft() ?: BuiltInPatterns.CONFIRM) { draft = it; autosave.restart() }.apply {
                player = DesktopPatternPlayer()
                playbackDeviceName = "This computer"
                shareLabel = "Copy"
                workspaceMessage = store.notice
                store.loadSettings(this)
            }
        }
        val firstTab = remember { if (state.isNewcomer) AppTab.MAKE else AppTab.FEEL }
        Window(
            onCloseRequest = {
                state.stopPlayback()
                runCatching { store.saveDraft(state.pattern); store.saveSettings(state) }
                    .onFailure { System.err.println("Could not save on exit: ${it.message}") }
                exitApplication()
            },
            state = windowState,
            title = "HAfx Studio",
            icon = icon,
        ) {
            remember(window) {
                window.minimumSize = Dimension(420, 560)
                connect(state, window)
            }
            AppShell(state = state, initialTab = firstTab)
        }
    }
}

/** Gives the shared UI this computer's file dialogs and clipboard. */
private fun connect(state: EditorState, window: Frame) {
    fun ask(title: String, mode: Int, suggested: String? = null): File? {
        val dialog = FileDialog(window, title, mode)
        if (suggested != null) dialog.file = suggested
        dialog.isVisible = true
        return dialog.files.firstOrNull()
    }
    state.importFile = {
        ask("Import effect or library", FileDialog.LOAD)?.let { file ->
            runCatching {
                require(file.length() <= WorkspaceFiles.MAX_BACKUP_BYTES) { "the file is larger than 4 MB" }
                state.library.importEffects(WorkspaceFiles.decode(file.readBytes(), file.nameWithoutExtension))
            }.onSuccess {
                state.libraryVersion++
                state.workspaceMessage = "Imported $it effects. Find them in Yours. Your draft is unchanged."
            }.onFailure { state.workspaceMessage = "Import failed: ${it.message}" }
        }
    }
    state.exportFile = { name, _, bytes ->
        ask("Save as", FileDialog.SAVE, name)?.let { file ->
            runCatching { file.writeBytes(bytes) }
                .onSuccess { state.workspaceMessage = "Saved ${file.name}" }
                .onFailure { state.workspaceMessage = "Could not save: ${it.message}" }
        }
    }
    state.shareExport = { text ->
        runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
            .onSuccess { state.workspaceMessage = "Copied" }
            .onFailure { state.workspaceMessage = "Could not copy: ${it.message}" }
    }
    state.pickSound = {
        ask("Choose a WAV, AIFF or AU file", FileDialog.LOAD)?.let { file ->
            state.soundLoading()
            thread(name = "hafx-sound", isDaemon = true) {
                val result = runCatching { DesktopSoundFile.decode(file).let { it to SoundToHaptics.analyze(it) } }
                SwingUtilities.invokeLater {
                    result.onSuccess { (clip, analysis) -> state.onSoundPicked(clip, analysis) }
                        .onFailure { state.onSoundFailed("Could not use this file: ${it.message}") }
                }
            }
        }
    }
}

/** The HAfx Studio app icon: 512 px renders of docs/brand/hafx-studio-icon-{light,dark}.svg. */
internal object AppIcon {
    fun painter(dark: Boolean): Painter {
        val path = if (dark) "/icons/hafx-studio-icon-dark.png" else "/icons/hafx-studio-icon-light.png"
        val bytes = checkNotNull(javaClass.getResourceAsStream(path)) { "missing app icon $path" }
            .use { it.readBytes() }
        return BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
    }
}
