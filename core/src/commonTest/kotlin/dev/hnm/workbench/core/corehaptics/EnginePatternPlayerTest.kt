package dev.hnm.workbench.core.corehaptics

import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.Transient
import dev.hnm.workbench.core.library.BuiltInPatterns
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EnginePatternPlayerTest {
    private class FakeEngine(override val hasHaptics: Boolean = true) : HapticEngine {
        val calls = mutableListOf<String>()
        var sound = FloatArray(0)
        var failures = 0
        override fun start() { calls += "start"; if (failures-- > 0) error("no power") }
        override fun play(plan: CoreHapticsPlan, sound: FloatArray, sampleRate: Int) { calls += "play"; this.sound = sound }
        override fun stop() { calls += "stop" }
        val plays get() = calls.count { it == "play" }
        val starts get() = calls.count { it == "start" }
    }

    private val tap = HapticAudioPattern(name = "Tap", tracks = listOf(HapticTrack("h", events = listOf(Transient(0.0, 1.0, 1.0)))))

    private fun TestScope.player(engine: HapticEngine) = EnginePatternPlayer(engine, this, StandardTestDispatcher(testScheduler))

    @Test
    fun playsOnceAndReportsWhatIsPlaying() = runTest {
        val engine = FakeEngine()
        val player = player(engine)
        player.play(BuiltInPatterns.CONFIRM)
        assertTrue(player.status.value.active)
        runCurrent()
        assertEquals(BuiltInPatterns.CONFIRM, player.status.value.playing)
        advanceUntilIdle()
        assertFalse(player.status.value.active)
        assertEquals("Ready", player.status.value.message)
        assertEquals("stop", engine.calls.last())
        player.play(tap)
        advanceUntilIdle()
        assertEquals(1, engine.starts, "a running engine is not started again")
        assertEquals(2, engine.plays)
    }

    @Test
    fun aNewEffectReplacesTheOneThatIsPlaying() = runTest {
        val engine = FakeEngine()
        val player = player(engine)
        player.play(BuiltInPatterns.CONFIRM)
        runCurrent()
        player.play(tap)
        runCurrent()
        assertEquals("Tap", player.status.value.playing?.name)
        player.play(BuiltInPatterns.CONFIRM) // replaced before it was even prepared
        player.play(tap)
        advanceUntilIdle()
        assertEquals(3, engine.plays)
    }

    @Test
    fun stopSilencesAtOnceAndNothingFollows() = runTest {
        val engine = FakeEngine()
        val player = player(engine)
        player.play(BuiltInPatterns.CONFIRM)
        runCurrent()
        player.stop()
        assertEquals("stop", engine.calls.last())
        assertFalse(player.status.value.active)
        val before = engine.calls.size
        advanceUntilIdle()
        assertEquals(before, engine.calls.size)
    }

    @Test
    fun aCallEndsTheEffectAndTheNextTouchPowersUpAgain() = runTest {
        val engine = FakeEngine()
        val player = player(engine)
        player.play(BuiltInPatterns.CONFIRM)
        runCurrent()
        player.onEnded(HapticEngine.Ended.INTERRUPTED)
        assertFalse(player.status.value.active)
        assertTrue(player.status.value.message.startsWith("Stopped"))
        advanceUntilIdle()
        assertEquals(1, engine.plays)
        player.play(tap)
        advanceUntilIdle()
        assertEquals(2, engine.starts)
        assertEquals(2, engine.plays)
    }

    @Test
    fun afterAResetTheEffectPlaysAgainButOnlyOnce() = runTest {
        val engine = FakeEngine()
        val player = player(engine)
        player.play(BuiltInPatterns.CONFIRM)
        runCurrent()
        player.onEnded(HapticEngine.Ended.RESET)
        runCurrent()
        assertEquals(2, engine.plays)
        assertEquals(2, engine.starts)
        player.onEnded(HapticEngine.Ended.RESET)
        advanceUntilIdle()
        assertEquals(2, engine.plays, "a service that keeps crashing must not loop")
        assertFalse(player.status.value.active)
    }

    @Test
    fun anEngineThatEndsBetweenEffectsSaysNothing() = runTest {
        val engine = FakeEngine()
        val player = player(engine)
        player.prepare()
        player.onEnded(HapticEngine.Ended.IDLE)
        assertEquals("Ready", player.status.value.message)
        advanceTimeBy(1_000)
        player.play(tap)
        advanceUntilIdle()
        assertEquals(2, engine.starts)
    }

    @Test
    fun aFailureIsShownAndTheNextTouchRecovers() = runTest {
        val engine = FakeEngine().apply { failures = 1 }
        val player = player(engine)
        player.play(tap)
        advanceUntilIdle()
        assertEquals("Could not play: no power", player.status.value.message)
        player.play(tap)
        advanceUntilIdle()
        assertEquals("Ready", player.status.value.message)
        assertEquals(1, engine.plays)
    }

    @Test
    fun anUnplayableEffectNeverLooksLikeItIsPlaying() = runTest {
        val engine = FakeEngine()
        val player = player(engine)
        player.play(tap.copy(version = 9))
        advanceUntilIdle()
        assertFalse(player.status.value.active)
        assertTrue(player.status.value.message.startsWith("Could not play"))
        assertEquals(0, engine.plays)
    }

    @Test
    fun withoutAMotorTheHapticsAreHeard() = runTest {
        val phone = FakeEngine()
        val tablet = FakeEngine(hasHaptics = false)
        for (engine in listOf(phone, tablet)) { player(engine).play(tap); advanceUntilIdle() }
        assertEquals(0, phone.sound.size, "a phone adds no sound to an effect without one")
        assertTrue(tablet.sound.any { it != 0f })
    }

    @Test
    fun aRecordingReplacesTheEffectsOwnSound() = runTest {
        val engine = FakeEngine()
        val player = player(engine)
        player.playWith(BuiltInPatterns.CONFIRM, FloatArray(4_800) { 0.5f }, 48_000)
        runCurrent()
        assertEquals(4_800, engine.sound.size)
        player.stop()
        assertNull(player.status.value.playing)
    }
}
