package dev.hnm.workbench.core

import dev.hnm.workbench.core.companion.PatternSafety
import dev.hnm.workbench.core.companion.WristPatterns
import dev.hnm.workbench.core.design.OnDevicePatternGenerator
import dev.hnm.workbench.core.ir.AudioTrack
import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.Transient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Describing a feeling has to give that feeling, starting with the prompts the app itself suggests. */
class SceneSynthTest {
    private val gen = OnDevicePatternGenerator()
    private fun HapticAudioPattern.taps() = tracks.filterIsInstance<HapticTrack>().flatMap { it.events }.filterIsInstance<Transient>()
    private fun HapticAudioPattern.gaps() = taps().map { it.time }.zipWithNext { a, b -> b - a }

    @Test
    fun theAppsOwnSuggestionsGiveWhatTheySay() = runTest {
        val rain = gen.generate("rain on a tin roof", null).pattern
        assertTrue(rain.taps().size > 15, "rain is many drops, got ${rain.taps().size}")
        assertTrue(rain.gaps().map { (it * 100).toInt() }.distinct().size > 4, "rain is irregular")

        val heart = gen.generate("a heartbeat that speeds up", null).pattern
        val beats = heart.taps().filterIndexed { i, _ -> i % 2 == 0 }.map { it.time }.zipWithNext { a, b -> b - a }
        assertTrue(beats.size >= 3 && beats.last() < beats.first() * 0.7, "the beats must come closer together: $beats")

        val switch = gen.generate("a heavy switch", null).pattern
        assertTrue(switch.taps().size >= 2 && switch.taps().maxOf { it.intensity } > 0.9)
    }

    @Test
    fun changeOverTimeIsPartOfTheDescription() = runTest {
        val fading = gen.generate("footsteps fading into the distance", null).pattern.taps()
        assertTrue(fading.last().intensity < fading.first().intensity * 0.5)
        val growing = gen.generate("a train getting closer", null).pattern.taps()
        assertTrue(growing.last().intensity > growing.first().intensity)
        val slowing = gen.generate("a clock slowing down", null).pattern.gaps()
        assertTrue(slowing.last() > slowing.first())
    }

    @Test
    fun theSameWordsAlwaysGiveTheSameEffect() = runTest {
        assertEquals(gen.generate("light rain", null).pattern, gen.generate("light rain", null).pattern)
    }

    @Test
    fun everySceneIsPlayableAndHasSoundAndTouch() = runTest {
        for (words in listOf("rain", "thunder", "explosion", "a cat purring", "an engine", "ocean waves", "wind", "a clock", "typing",
            "footsteps", "a horse galloping", "a train", "a drum roll", "a zip", "a spark", "a campfire", "a camera shutter",
            "a dripping tap", "a bouncing ball", "a phone ringing", "a lever", "a heartbeat")) {
            for (how in listOf("", " speeding up", " slowing down", " fading out", " slow and heavy")) {
                val pattern = gen.generate(words + how, null).pattern
                PatternSafety.validate(pattern)
                assertTrue(WristPatterns.hasSound(pattern) && WristPatterns.hasHaptics(pattern), words + how)
            }
        }
    }

    @Test
    fun wordsInsideOtherWordsDoNotCount() = runTest {
        assertTrue(gen.generate("broken", null).explanation.contains("Synthesized"))
        assertTrue(gen.generate("scar", null).explanation.contains("Synthesized"))
        assertTrue(gen.generate("island", null).explanation.contains("Synthesized"))
        assertTrue(gen.generate("be careful", null).explanation.contains("warning"))
    }

    @Test
    fun editsMoveSoundAndTouchTogether() = runTest {
        val rain = gen.generate("rain", null).pattern
        val slower = gen.generate("make it slower", rain).pattern
        assertEquals(slower.taps().map { it.time }, slower.tracks.filterIsInstance<AudioTrack>().single().events.map { it.time })
        assertTrue(slower.taps().last().time > rain.taps().last().time * 1.5)

        val waves = gen.generate("ocean waves", null).pattern
        val longer = gen.generate("longer", waves).pattern
        val buzz = longer.tracks.filterIsInstance<HapticTrack>().single()
        assertEquals(buzz.events.filterIsInstance<Continuous>().single().duration, buzz.curves.single().points.last().time, 0.001)

        assertTrue(gen.generate("slower rain", waves).pattern.taps().size > 15, "naming a thing asks for that thing")
        assertTrue(gen.generate("make it rain", waves).pattern.taps().size > 15)
        assertEquals(rain.taps().size, gen.generate("make the rain softer", rain).pattern.taps().size)
    }
}
