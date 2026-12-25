package dev.hnm.workbench.core.corehaptics

import dev.hnm.workbench.core.ir.ControlPoint

/**
 * An effect in the terms of Apple's Core Haptics, without touching the framework: what the iPhone app plays
 * and what an `.ahap` file says. Everything here is plain data, so the whole mapping is tested off the device.
 *
 * Each layer becomes one `CHHapticPattern`. Core Haptics applies a control curve to every event of its
 * pattern, so a buzz with a shape of its own must not share one with the taps that land on it.
 */
data class CoreHapticsPlan(val layers: List<HapticLayer>) {
    val isEmpty: Boolean get() = layers.all { it.notes.isEmpty() }
    val seconds: Double get() = layers.maxOfOrNull { l -> l.notes.maxOfOrNull { it.end } ?: 0.0 } ?: 0.0
}

/** Notes in time order that never overlap within a buzz layer, and the curves that shape them. */
data class HapticLayer(val notes: List<HapticNote>, val controls: List<HapticControl> = emptyList())

/** One Core Haptics event: a `hapticTransient` when [duration] is null, else a `hapticContinuous`. */
data class HapticNote(val time: Double, val duration: Double?, val intensity: Double, val sharpness: Double) {
    val end: Double get() = time + (duration ?: 0.0)
}

enum class ControlKind(val ahapId: String, /** Its value before any curve sets it. */ val rest: Double) {
    /** Multiplies the intensity of the notes it covers, 0..1. */
    INTENSITY("HapticIntensityControl", 1.0),

    /** Is added to the sharpness of the notes it covers, -1..1. */
    SHARPNESS("HapticSharpnessControl", 0.0),
}

/** One `CHHapticParameterCurve`: at most [MAX_POINTS] points, timed from [time]. */
data class HapticControl(val kind: ControlKind, val time: Double, val points: List<ControlPoint>) {
    companion object {
        /** Core Haptics refuses a curve with more. */
        const val MAX_POINTS = 16
    }
}

/** What a control stands at [time] seconds: straight between a curve's points, held after its last one. */
fun List<HapticControl>.valueAt(kind: ControlKind, time: Double): Double {
    val control = lastOrNull { it.kind == kind && it.time <= time } ?: return kind.rest
    val local = time - control.time
    val next = control.points.indexOfFirst { it.time > local }
    if (next < 0) return control.points.last().value
    if (next == 0) return control.points.first().value
    val a = control.points[next - 1]
    val b = control.points[next]
    return a.value + (b.value - a.value) * (local - a.time) / (b.time - a.time)
}
