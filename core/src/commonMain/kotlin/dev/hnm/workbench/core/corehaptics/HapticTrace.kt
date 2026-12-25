package dev.hnm.workbench.core.corehaptics

/**
 * An effect as something to look at: where the taps land, and how strong and how sharp the buzz is along the
 * way. It reads the same plan the motor plays, so the picture and the feeling cannot disagree.
 */
class HapticTrace(plan: CoreHapticsPlan, steps: Int, val seconds: Double = plan.seconds) {
    val taps: List<HapticNote> = plan.layers.flatMap { it.notes }.filter { it.duration == null }.sortedBy { it.time }

    /** Strength of the buzz per step, 0..1. */
    val level = FloatArray(steps)

    /** Sharpness of the buzz per step, 0..1; meaningless where [level] is 0. */
    val sharpness = FloatArray(steps)

    init {
        for (layer in plan.layers) for (note in layer.notes) {
            val duration = note.duration ?: continue
            if (seconds <= 0.0) continue
            val from = (note.time / seconds * steps).toInt().coerceIn(0, steps - 1)
            val to = ((note.time + duration) / seconds * steps).toInt().coerceIn(from, steps - 1)
            for (i in from..to) {
                val time = ((i + 0.5) / steps * seconds).coerceIn(note.time, note.end)
                val strength = (note.intensity * layer.controls.valueAt(ControlKind.INTENSITY, time)).toFloat()
                if (strength <= level[i]) continue
                level[i] = strength
                sharpness[i] = (note.sharpness + layer.controls.valueAt(ControlKind.SHARPNESS, time)).coerceIn(0.0, 1.0).toFloat()
            }
        }
    }

    /** How strong the effect is at [time], with a tap fading over [ring] seconds as it would on a motor. */
    fun strengthAt(time: Double, ring: Double = 0.12): Float {
        if (time < 0.0 || seconds <= 0.0) return 0f
        val buzz = if (time > seconds) 0f else level[(time / seconds * level.size).toInt().coerceIn(level.indices)]
        val tap = taps.lastOrNull { it.time <= time }
            ?.let { (it.intensity * (1.0 - (time - it.time) / ring)).coerceAtLeast(0.0).toFloat() } ?: 0f
        return maxOf(buzz, tap)
    }
}
