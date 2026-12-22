package dev.hnm.workbench.ui.desktop

import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.export.WavExporter
import dev.hnm.workbench.core.ir.Transient
import dev.hnm.workbench.core.library.StarterEffects
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.model.WorkspaceMode
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopHostTest {
    private val directory: Path = Files.createTempDirectory("hafx-test")
    @AfterTest fun clean() { directory.toFile().deleteRecursively() }

    @Test
    fun effectsDraftAndSettingsSurviveARestart() {
        val first = DesktopWorkspaceStore(directory)
        val state = EditorState(first.library)
        state.load(StarterEffects.UNLOCK)
        state.workspaceMode = WorkspaceMode.TECHNICAL
        state.instantFeel = false
        val saved = assertNotNull(state.saveToLibrary())
        first.saveDraft(state.pattern)
        first.saveSettings(state)

        val second = DesktopWorkspaceStore(directory)
        val reopened = EditorState(second.library, second.loadDraft()!!).also(second::loadSettings)
        assertEquals(saved, second.library.get(saved.name))
        assertEquals(state.pattern, reopened.pattern)
        assertEquals(WorkspaceMode.TECHNICAL, reopened.workspaceMode)
        assertEquals(false, reopened.instantFeel)
        assertTrue(directory.toFile().list()!!.none { it.endsWith(".tmp") })
    }

    @Test
    fun anUnreadableLibraryIsKeptNotOverwritten() {
        Files.writeString(directory.resolve("library.json"), "not a library")
        val store = DesktopWorkspaceStore(directory)
        assertNotNull(store.notice)
        store.library.saveUser(StarterEffects.LOCK)
        val kept = directory.toFile().listFiles()!!.single { it.name.startsWith("library-unreadable-") }
        assertEquals("not a library", kept.readText())
        assertNull(DesktopWorkspaceStore(directory).notice)
    }

    @Test
    fun filesLiveWhereEachSystemExpectsThem() {
        val none: (String) -> String? = { null }
        assertEquals(Path.of("/home/a/.local/share/hafx-studio"), DesktopWorkspaceStore.defaultDirectory("Linux", "/home/a", none))
        assertEquals(Path.of("/data/hafx-studio"), DesktopWorkspaceStore.defaultDirectory("Linux", "/home/a") { "/data" })
        assertEquals(Path.of("/home/a/.local/share/hafx-studio"), DesktopWorkspaceStore.defaultDirectory("Linux", "/home/a") { "data" })
        assertEquals(Path.of("/Users/a/Library/Application Support/HAfx Studio"), DesktopWorkspaceStore.defaultDirectory("Mac OS X", "/Users/a", none))
    }

    @Test
    fun hapticsAreAudibleOnAComputer() {
        val silent = StarterEffects.DETENT // haptics only
        assertTrue(DesktopPatternPlayer.mix(silent).any { it != 0f })
    }

    @Test
    fun aWavFileBecomesTapsWhateverItsLayout() {
        val source = File(directory.toFile(), "Knock.wav").apply { writeBytes(WavExporter.exportAudio(StarterEffects.UNLOCK)) }
        val clip = DesktopSoundFile.decode(source)
        assertEquals("Knock", clip.name)
        val taps = SoundToHaptics.toPattern(SoundToHaptics.analyze(clip)).tracks.single()
            .let { it as dev.hnm.workbench.core.ir.HapticTrack }.events.filterIsInstance<Transient>()
        assertEquals(2, taps.size, "Unlock has two beats, 100 ms apart")
        assertEquals(0.10, taps[1].time - taps[0].time, 0.021)

        // The same sound as 24-bit stereo at another rate.
        val pcm = ByteArray(clip.samples.size * 6)
        clip.samples.forEachIndexed { i, v ->
            val s = (v * 8_388_607).toInt()
            for (c in 0..1) for (b in 0..2) pcm[i * 6 + c * 3 + b] = (s shr (8 * b)).toByte()
        }
        val stereo = File(directory.toFile(), "Stereo.wav")
        val format = AudioFormat(clip.sampleRate.toFloat(), 24, 2, true, false)
        AudioSystem.write(AudioInputStream(ByteArrayInputStream(pcm), format, clip.samples.size.toLong()), AudioFileFormat.Type.WAVE, stereo)
        val again = DesktopSoundFile.decode(stereo)
        assertEquals(clip.samples.size, again.samples.size)
        assertEquals(clip.samples[500], again.samples[500], 0.001f)
    }

    @Test
    fun aFileThatIsNotASoundIsExplained() {
        val text = File(directory.toFile(), "notes.mp3").apply { writeText("hello") }
        assertTrue(assertFailsWith<IllegalArgumentException> { DesktopSoundFile.decode(text) }.message!!.contains("WAV"))
    }
}
