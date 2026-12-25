package dev.hnm.workbench.core.design

import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.ControlPoint
import dev.hnm.workbench.core.ir.CurveParam
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticEvent
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.ParameterCurve
import dev.hnm.workbench.core.ir.Transient

/** Where a finger is on the pad: up is stronger, right is sharper. All values 0..1. */
data class TouchPoint(val time: Double, val strength: Double, val sharpness: Double)

/**
 * Turns strokes on the touch pad into an effect. A quick touch is a tap; a longer one is a buzz that follows
 * the finger. Strokes keep their timing, so a tap and a sweep drawn one after the other stay apart.
 */
class TouchRecorder {
    private val strokes = mutableListOf<MutableList<TouchPoint>>()
    private var down = false
    private var start: Double? = null

    val isEmpty: Boolean get() = strokes.isEmpty()
    val points: List<List<TouchPoint>> get() = strokes

    /** False when the effect has reached its longest and the touch is not recorded. */
    fun begin(now: Double, strength: Double, sharpness: Double): Boolean {
        val t0 = start ?: now.also { start = it }
        if (now - t0 >= MAX_SECONDS || strokes.size >= MAX_STROKES) return false
        strokes += mutableListOf(TouchPoint(now - t0, strength.unit(), sharpness.unit()))
        down = true
        return true
    }

    fun move(now: Double, strength: Double, sharpness: Double) {
        if (!down) return
        val time = (now - (start ?: return)).coerceAtMost(MAX_SECONDS)
        val stroke = strokes.last()
        if (time - stroke.last().time < SAMPLE) return
        stroke += TouchPoint(time, strength.unit(), sharpness.unit())
    }

    /** Lifting the finger ends the stroke where the finger last was. */
    fun end(now: Double) {
        if (!down) return
        down = false
        val time = (now - (start ?: return)).coerceAtMost(MAX_SECONDS)
        val stroke = strokes.last()
        if (time > stroke.last().time) stroke += stroke.last().copy(time = time)
    }

    fun clear() { strokes.clear(); start = null; down = false }

    /** The effect so far, starting with its first touch. Null before one. */
    fun toPattern(name: String = "Drawn"): HapticAudioPattern? {
        if (strokes.isEmpty()) return null
        val events = mutableListOf<HapticEvent>()
        val level = mutableListOf<ControlPoint>()
        val sharp = mutableListOf<ControlPoint>()
        val each = MAX_POINTS / strokes.size.coerceAtLeast(1)
        for (stroke in strokes) {
            val first = stroke.first()
            val length = stroke.last().time - first.time
            if (length < TAP_SECONDS) {
                val peak = stroke.maxBy { it.strength }
                events += Transient(round(first.time), peak.strength, peak.sharpness)
                continue
            }
            events += Continuous(round(first.time), round(length), 1.0, stroke.map { it.sharpness }.average())
            level += thinned(stroke, each) { it.strength }
            sharp += thinned(stroke, each) { it.sharpness }
        }
        val curves = if (level.isEmpty()) emptyList() else listOf(
            ParameterCurve(CurveParam.HAPTIC_INTENSITY, level),
            ParameterCurve(CurveParam.HAPTIC_SHARPNESS, sharp),
        )
        return HapticAudioPattern(
            name = name,
            tracks = listOf(HapticTrack(id = "touch", name = "Drawn", events = events, curves = curves)),
            metadata = mapOf("hafx.made.from" to "touch"),
        )
    }

    private fun thinned(stroke: List<TouchPoint>, limit: Int, value: (TouchPoint) -> Double): List<ControlPoint> {
        // Evenly spaced readings on the recorder's own grid, then only the ones that carry the shape.
        val from = stroke.first().time
        val steps = ((stroke.last().time - from) / SoundToHaptics.STEP_SECONDS).toInt().coerceAtLeast(1)
        var at = 0
        val even = DoubleArray(steps + 1) { i ->
            val time = from + i * SoundToHaptics.STEP_SECONDS
            while (at < stroke.lastIndex - 1 && stroke[at + 1].time <= time) at++
            val a = stroke[at]
            val b = stroke[(at + 1).coerceAtMost(stroke.lastIndex)]
            if (b.time <= a.time) value(a)
            else value(a) + (value(b) - value(a)) * ((time - a.time) / (b.time - a.time)).coerceIn(0.0, 1.0)
        }
        return SoundToHaptics.simplify(even, limit.coerceAtLeast(2)).map { it.copy(time = round(it.time + from)) }
    }

    private fun round(v: Double) = kotlin.math.round(v * 1000) / 1000.0
    private fun Double.unit() = coerceIn(0.0, 1.0)

    companion object {
        const val MAX_SECONDS = 10.0
        const val MAX_STROKES = 60

        /** Shorter than this, a touch is a tap. */
        const val TAP_SECONDS = 0.12
        private const val SAMPLE = 0.008
        private const val MAX_POINTS = 240
    }
}
