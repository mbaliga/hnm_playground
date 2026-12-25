package dev.hnm.workbench.ui.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.export.WavExporter
import dev.hnm.workbench.core.library.StarterEffects
import dev.hnm.workbench.ui.AppShell
import dev.hnm.workbench.ui.WorkbenchApp
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.model.ExportKind
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.nio.file.Path

/**
 * `hafx-studio --smoke DIR`: walks an installed build through its main job without a display, a sound
 * card or the person's own files, writes what it made to DIR and exits non-zero if anything fails. CI
 * runs it on every package, because a package can miss a runtime module that a normal build has.
 */
object SmokeTest {
    fun run(directory: File, version: String) {
        directory.mkdirs()
        val store = DesktopWorkspaceStore(Path.of(directory.path, "data"))
        val state = EditorState(store.library)
        runBlocking { check(state.generate("rain on a tin roof")) { "describing an effect failed" } }
        val saved = checkNotNull(state.saveToLibrary()) { state.workspaceMessage ?: "saving failed" }
        store.saveDraft(state.pattern)
        val reopened = DesktopWorkspaceStore(Path.of(directory.path, "data"))
        check(reopened.library.get(saved.name) == saved) { "the saved effect did not come back" }
        check(reopened.loadDraft() == state.pattern) { "the draft did not come back" }

        val wav = File(directory, "source.wav").apply { writeBytes(WavExporter.exportAudio(StarterEffects.UNLOCK)) }
        val clip = DesktopSoundFile.decode(wav)
        state.onSoundPicked(clip, SoundToHaptics.analyze(clip))
        check(state.soundError == null && state.hapticEvents.isNotEmpty()) { "turning a sound into haptics failed" }
        check(DesktopPatternPlayer.mix(state.pattern).any { it != 0f }) { "nothing to hear" }
        for (kind in ExportKind.entries) {
            state.exportKind = kind
            File(directory, state.fileName(kind.fileSuffix)).writeText(state.exportText().also { check(it.length > 20) { "$kind is empty" } })
        }

        shot(File(directory, "home.png")) { AppShell(state) }
        shot(File(directory, "editor.png")) { WorkbenchApp(state) }
        println("HAfx Studio $version: smoke test passed")
    }

    private fun shot(file: File, content: @androidx.compose.runtime.Composable () -> Unit) {
        val scene = ImageComposeScene(1180, 820, Density(1f), content = content)
        try {
            val png = checkNotNull(scene.render().encodeToData(EncodedImageFormat.PNG)) { "could not draw ${file.name}" }.bytes
            check(png.size > 5_000) { "${file.name} is blank" }
            file.writeBytes(png)
        } finally {
            scene.close()
        }
    }
}
