@file:OptIn(ExperimentalForeignApi::class, ExperimentalCoroutinesApi::class)

package dev.hnm.workbench.ui.ios

import dev.hnm.workbench.core.corehaptics.CoreHapticsMapper
import dev.hnm.workbench.core.corehaptics.EnginePatternPlayer
import dev.hnm.workbench.core.corehaptics.HapticEngine
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.export.AhapExporter
import dev.hnm.workbench.core.export.WavExporter
import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.ControlPoint
import dev.hnm.workbench.core.ir.CurveParam
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.ParameterCurve
import dev.hnm.workbench.core.ir.Primitive
import dev.hnm.workbench.core.ir.PrimitiveType
import dev.hnm.workbench.core.ir.Transient
import dev.hnm.workbench.core.library.BuiltInPatterns
import dev.hnm.workbench.core.library.StarterEffects
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.model.WorkspaceMode
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import platform.CoreHaptics.CHHapticPattern
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.writeToURL
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs on the iOS simulator against Apple's own frameworks. It has no motor, so feel is still a device check. */
class AppleFrameworkTest {
    private val folder = NSTemporaryDirectory() + "hafx-test-" + NSUUID().UUIDString
    private val files = NSFileManager.defaultManager

    @AfterTest fun clean() { files.removeItemAtPath(folder, null) }

    private fun file(name: String, bytes: ByteArray): NSURL {
        files.createDirectoryAtPath(folder, true, null, null)
        return NSURL.fileURLWithPath("$folder/$name").also { assertTrue(bytes.toNSData().writeToURL(it, true)) }
    }

    private val effects: List<HapticAudioPattern> = BuiltInPatterns.ALL + StarterEffects.ALL +
        PrimitiveType.entries.map { HapticAudioPattern(name = it.name, tracks = listOf(HapticTrack("h", events = listOf(Primitive(0.0, it, 0.8))))) } +
        HapticAudioPattern(
            name = "Long curve",
            tracks = listOf(HapticTrack(
                "h", events = listOf(Continuous(0.0, 12.0, 0.9, 0.4), Transient(3.0, 0.9, 0.9)),
                curves = listOf(
                    ParameterCurve(CurveParam.HAPTIC_INTENSITY, List(200) { ControlPoint(it * 0.06, (it % 7) / 7.0) }),
                    ParameterCurve(CurveParam.HAPTIC_SHARPNESS, List(60) { ControlPoint(it * 0.2, (it % 5) / 5.0) }),
                ),
            )),
        )

    @Test
    fun coreHapticsAcceptsEveryEffect() {
        for (effect in effects) for (layer in CoreHapticsMapper.plan(effect).layers) {
            val pattern = layer.toCHHapticPattern()
            val longest = layer.notes.maxOf { it.end }
            assertTrue(abs(pattern.duration - longest) < 0.35, "${effect.name}: ${pattern.duration} s for $longest s")
        }
    }

    @Test
    fun coreHapticsReadsEveryExportedFile() {
        for ((i, effect) in effects.withIndex()) {
            if (CoreHapticsMapper.plan(effect).isEmpty) continue
            val url = file("$i.ahap", AhapExporter.export(effect).encodeToByteArray())
            assertNotNull(cocoa { CHHapticPattern(contentsOfURL = url.forCoreHaptics(), error = it) }, effect.name)
        }
        val broken = file("broken.ahap", "{ \"Pattern\": 3 }".encodeToByteArray())
        assertFails { cocoa { CHHapticPattern(contentsOfURL = broken.forCoreHaptics(), error = it) } }
    }

    @Test
    fun aSoundFileBecomesAClip() {
        val clip = IosSoundFile.decode(file("Knock knock.wav", WavExporter.exportAudio(StarterEffects.UNLOCK)))
        assertEquals("Knock knock", clip.name)
        assertEquals(48_000, clip.sampleRate)
        assertTrue(clip.samples.any { abs(it) > 0.05f })
        assertTrue(SoundToHaptics.toPattern(SoundToHaptics.analyze(clip)).tracks.isNotEmpty())

        val long = IosSoundFile.decode(file("Long.wav", WavExporter.encode(FloatArray(8_000 * 20) { if (it / 4_000 % 2 == 0) 0.5f else 0f }, 8_000, 16)))
        assertTrue(long.truncated)
        assertEquals(SoundToHaptics.MAX_SECONDS, long.seconds, 0.01)
        assertFails { IosSoundFile.decode(file("notes.mp3", "hello".encodeToByteArray())) }
    }

    @Test
    fun effectsDraftAndSettingsSurviveARestart() {
        val first = IosWorkspaceStore(folder)
        val state = EditorState(first.library)
        state.load(StarterEffects.UNLOCK)
        state.workspaceMode = WorkspaceMode.TECHNICAL
        state.instantFeel = false
        val saved = assertNotNull(state.saveToLibrary())
        first.saveDraft(state.pattern)
        first.saveSettings(state)

        val second = IosWorkspaceStore(folder)
        val reopened = EditorState(second.library, assertNotNull(second.loadDraft())).also(second::loadSettings)
        assertEquals(saved, second.library.get(saved.name))
        assertEquals(state.pattern, reopened.pattern)
        assertEquals(WorkspaceMode.TECHNICAL, reopened.workspaceMode)
        assertEquals(false, reopened.instantFeel)
    }

    @Test
    fun anUnreadableLibraryIsKeptNotOverwritten() {
        file("library.json", "not a library".encodeToByteArray())
        val store = IosWorkspaceStore(folder)
        assertNotNull(store.notice)
        store.library.saveUser(StarterEffects.LOCK)
        val kept = files.contentsOfDirectoryAtPath(folder, null).orEmpty().map { it.toString() }.single { it.startsWith("library-unreadable-") }
        assertTrue(kept.endsWith(".json"))
        assertNull(IosWorkspaceStore(folder).notice)
    }

    @Test
    fun aDeviceWithoutAMotorPlaysTheHum() = runTest {
        val engine = SpeakerEngine {}
        assertEquals(false, (engine as HapticEngine).hasHaptics)
        val player = EnginePatternPlayer(engine, this, StandardTestDispatcher(testScheduler))
        player.play(BuiltInPatterns.CONFIRM)
        advanceUntilIdle()
        // A runner may have no sound output at all; then the player must say so and stay usable.
        val message = player.status.value.message
        assertTrue(message == "Ready" || message.startsWith("Could not play"), message)
        assertEquals(false, player.status.value.active)
    }
}
