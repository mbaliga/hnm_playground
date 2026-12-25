package dev.hnm.workbench.ui.model

import dev.hnm.workbench.core.design.SoundClip
import dev.hnm.workbench.core.design.SoundFeel
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.library.StarterEffects
import dev.hnm.workbench.core.playback.PatternPlayer
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InstantFeelTest {
    private class Recorder : PatternPlayer {
        val played = mutableListOf<HapticAudioPattern>()
        var recording: FloatArray? = null
        override fun play(pattern: HapticAudioPattern) { played += pattern }
        override fun playWith(pattern: HapticAudioPattern, recording: FloatArray, sampleRate: Int) {
            this.recording = recording
            played += pattern
        }
    }

    private val rate = 8_000
    /** Half a second of silence, then two knocks. */
    private val knocks = SoundClip("Knocks", FloatArray(rate * 2) { i ->
        listOf(0.5, 1.0).sumOf { t -> (i - t * rate).let { d -> if (d < 0) 0.0 else 0.8 * exp(-d / 200) * sin(2 * PI * 200 * d / rate) } }.toFloat()
    }, rate)

    @Test
    fun choosingAndLettingGoOfASliderPlayTheResultOnce() {
        val player = Recorder()
        val state = EditorState().also { it.player = player }
        state.pick(StarterEffects.LOCK)
        state.setSelectedIntensity(0.4)
        state.setSelectedIntensity(0.5)
        assertEquals(1, player.played.size, "nothing plays while the slider is still moving")
        state.finishEdit()
        assertEquals(2, player.played.size)
        assertEquals(state.pattern, player.played.last())
        state.undo()
        assertEquals(StarterEffects.LOCK, state.pattern, "a drag is one undo step")
    }

    @Test
    fun itCanBeSwitchedOff() {
        val player = Recorder()
        val state = EditorState().also { it.player = player; it.instantFeel = false }
        state.pick(StarterEffects.LOCK)
        state.finishEdit()
        state.tickRhythm()
        assertTrue(player.played.isEmpty())
        state.playCurrent()
        assertEquals(1, player.played.size)
    }

    @Test
    fun aPickedSoundPlaysBesideItsHapticsUntilTheEffectBecomesSomethingElse() {
        val player = Recorder()
        val state = EditorState().also { it.player = player }
        state.soundLoading()
        assertTrue(state.soundBusy)
        state.onSoundPicked(knocks, SoundToHaptics.analyze(knocks))
        assertFalse(state.soundBusy)
        assertEquals("Knocks", state.pattern.name)
        assertEquals(1, player.played.size)
        // The recording starts at the first knock, as the haptics do.
        assertTrue(player.recording!!.size < knocks.samples.size - rate * 0.4)
        assertTrue(player.recording!!.take(rate / 20).any { it > 0.3f })

        state.shapeSound(SoundFeel(taps = 0.0, body = 0.0))
        assertTrue(state.soundError!!.contains("Taps"))
        state.shapeSound(SoundFeel(strength = 0.5))
        assertNull(state.soundError)

        player.recording = null
        state.saveToLibrary()
        state.feelSound()
        assertTrue(player.recording != null, "saving does not detach the sound")
        player.recording = null
        state.pick(StarterEffects.UNLOCK)
        state.feelSound()
        assertNull(player.recording)
    }

    @Test
    fun exportsAreNamedAfterTheEffect() {
        val state = EditorState()
        state.load(StarterEffects.UNLOCK.copy(name = "Knock / knock: \"who's\" there?"))
        val files = mutableListOf<String>()
        state.exportFile = { name, _, bytes -> assertTrue(bytes.isNotEmpty()); files += name }
        for (kind in ExportKind.entries) { state.exportKind = kind; state.saveCurrentExport() }
        assertEquals(listOf("knock-knock-who-s-there.hafx.json", "knock-knock-who-s-there.kt",
            "knock-knock-who-s-there.ahap", "knock-knock-who-s-there.waveform.json"), files)
    }

    @Test
    fun aNewcomerIsSomeoneWithNothingOfTheirOwn() {
        val state = EditorState()
        assertTrue(state.isNewcomer)
        state.saveToLibrary()
        assertFalse(state.isNewcomer)
    }
}
