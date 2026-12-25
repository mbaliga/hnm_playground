package dev.hnm.workbench.core

import dev.hnm.workbench.core.companion.PatternSafety
import dev.hnm.workbench.core.design.TouchRecorder
import dev.hnm.workbench.core.dsp.CurveSampler
import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.CurveParam
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.Transient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TouchRecorderTest {
    private fun TouchRecorder.track() = toPattern()!!.also(PatternSafety::validate).tracks.single() as HapticTrack

    @Test
    fun aQuickTouchIsATap() {
        val pad = TouchRecorder()
        assertNull(pad.toPattern())
        pad.begin(100.0, 0.7, 0.9); pad.end(100.05)
        assertEquals(Transient(0.0, 0.7, 0.9), pad.track().events.single())
    }

    @Test
    fun aSweepBecomesABuzzThatFollowsTheFinger() {
        val pad = TouchRecorder()
        pad.begin(5.0, 0.0, 0.2)
        for (i in 1..100) pad.move(5.0 + i * 0.01, i / 100.0, 0.2 + 0.006 * i) // one second, rising
        pad.end(6.0)
        val track = pad.track()
        val buzz = track.events.single() as Continuous
        assertEquals(1.0, buzz.duration, 0.01)
        val level = CurveSampler(track.curves.single { it.parameter == CurveParam.HAPTIC_INTENSITY })
        val sharp = CurveSampler(track.curves.single { it.parameter == CurveParam.HAPTIC_SHARPNESS })
        for (t in listOf(0.1, 0.5, 0.9)) {
            assertEquals(t, level.valueAt(t), 0.03)
            assertEquals(0.2 + 0.6 * t, sharp.valueAt(t), 0.03)
        }
    }

    @Test
    fun strokesKeepTheirTimingAndTheirOwnShape() {
        val pad = TouchRecorder()
        pad.begin(0.0, 1.0, 0.5); pad.end(0.3)
        pad.begin(0.8, 0.5, 0.5); pad.end(0.82)
        pad.begin(1.0, 0.2, 0.9); pad.end(1.4)
        val track = pad.track()
        assertEquals(listOf(0.0, 0.8, 1.0), track.events.map { it.time })
        val level = CurveSampler(track.curves.first { it.parameter == CurveParam.HAPTIC_INTENSITY })
        assertEquals(1.0, level.valueAt(0.2), 0.01)
        assertEquals(0.2, level.valueAt(1.2), 0.01)
    }

    @Test
    fun aHeldFingerThatNeverMovesStillLastsAsLongAsItWasHeld() {
        val pad = TouchRecorder()
        pad.begin(0.0, 0.6, 0.6); pad.end(2.0)
        assertEquals(2.0, (pad.track().events.single() as Continuous).duration, 0.01)
    }

    @Test
    fun aLongAndBusySessionStaysWithinTheAppsLimits() {
        val pad = TouchRecorder()
        var now = 0.0
        var refused = false
        repeat(200) { stroke ->
            if (!pad.begin(now, 0.5, 0.5)) refused = true
            repeat(20) { now += 0.01; pad.move(now, (it * 7 + stroke) % 10 / 10.0, (it * 3) % 10 / 10.0) }
            pad.end(now)
            now += 0.02
        }
        assertTrue(refused)
        assertTrue(PatternSafety.duration(pad.toPattern()!!) <= TouchRecorder.MAX_SECONDS + 0.4)
        pad.track() // validates
        pad.clear()
        assertTrue(pad.isEmpty)
        assertFalse(pad.points.isNotEmpty())
    }
}
