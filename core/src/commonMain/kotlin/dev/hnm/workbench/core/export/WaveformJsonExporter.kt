package dev.hnm.workbench.core.export

import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.abs

/**
 * A plain waveform file: `{"name", "timings": [ms], "amplitudes": [0-255]}`, the two arrays Android's
 * `VibrationEffect.createWaveform` takes. Clackpad's "Custom Haptic (Workbench)" setting imports exactly
 * this file, and it accepts at most 64 steps of at most 2 seconds, so longer effects are simplified to fit.
 */
object WaveformJsonExporter {
    const val MAX_STEPS = 64
    const val MAX_STEP_MS = 2_000L

    fun export(pattern: HapticAudioPattern): String {
        val (timings, amplitudes) = steps(pattern)
        require(timings.isNotEmpty()) { "This effect has no vibration to export" }
        return json.encodeToString(
            kotlinx.serialization.json.JsonObject.serializer(),
            buildJsonObject {
                put("name", JsonPrimitive(pattern.name))
                putJsonArray("timings") { timings.forEach { add(it) } }
                putJsonArray("amplitudes") { amplitudes.forEach { add(it) } }
            },
        )
    }

    fun steps(pattern: HapticAudioPattern): Pair<LongArray, IntArray> {
        val tracks = pattern.tracks.filterIsInstance<HapticTrack>().filterNot { it.muted }
        val (timings, amplitudes) = KotlinVibrationEffectExporter.buildAmplitudeTimeline(tracks)
        if (amplitudes.none { it > 0 }) return LongArray(0) to IntArray(0)

        val t = timings.toMutableList()
        val a = amplitudes.map { it.toDouble() }.toMutableList()
        if (a.last() == 0.0) { t.removeAt(t.lastIndex); a.removeAt(a.lastIndex) } // trailing rest does nothing
        // Over the limit: keep merging the neighbours whose difference is felt least (level × time).
        while (t.size > MAX_STEPS) {
            var best = -1
            var bestCost = Double.MAX_VALUE
            for (i in 0 until t.lastIndex) {
                if (t[i] + t[i + 1] > MAX_STEP_MS) continue
                val cost = abs(a[i] - a[i + 1]) * minOf(t[i], t[i + 1])
                if (cost < bestCost) { best = i; bestCost = cost }
            }
            if (best < 0) break
            val total = t[best] + t[best + 1]
            a[best] = (a[best] * t[best] + a[best + 1] * t[best + 1]) / total
            t[best] = total
            t.removeAt(best + 1); a.removeAt(best + 1)
        }
        // A single long hold is split rather than rejected by the importer.
        val outT = mutableListOf<Long>()
        val outA = mutableListOf<Int>()
        for (i in t.indices) {
            var left = t[i]
            while (left > 0) {
                val step = minOf(left, MAX_STEP_MS)
                outT += step; outA += a[i].toInt().coerceIn(0, 255); left -= step
            }
        }
        return outT.toLongArray() to outA.toIntArray()
    }

    private val json = Json { prettyPrint = false }
}
