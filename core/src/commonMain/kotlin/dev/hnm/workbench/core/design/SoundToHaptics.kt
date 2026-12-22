package dev.hnm.workbench.core.design

import dev.hnm.workbench.core.dsp.Biquad
import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.ControlPoint
import dev.hnm.workbench.core.ir.CurveParam
import dev.hnm.workbench.core.ir.FilterType
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.ParameterCurve
import dev.hnm.workbench.core.ir.Transient
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A decoded mono recording, as every host hands it over (samples in -1..1). */
class SoundClip(
    val name: String,
    val samples: FloatArray,
    val sampleRate: Int,
    /** True when the file was longer than [SoundToHaptics.MAX_SECONDS] and only its start was kept. */
    val truncated: Boolean = false,
) {
    val seconds: Double get() = if (sampleRate > 0) samples.size.toDouble() / sampleRate else 0.0
}

/** The three choices a person makes about how a sound should feel. All are 0..1. */
data class SoundFeel(
    /** Overall level. */
    val strength: Double = 0.85,
    /** How readily a beat in the sound becomes a distinct tap; 0 leaves taps out. */
    val taps: Double = 0.6,
    /** How much of the sustained rumble under the beats is kept; 0 leaves only taps. */
    val body: Double = 0.6,
)

/**
 * What a sound looks like to a motor: loudness, brightness and beats on a fixed 10 ms grid. Computed
 * once per file so that moving a slider only re-shapes the result instead of re-reading the audio.
 */
class SoundAnalysis internal constructor(
    val name: String,
    /** Where the sound itself begins in the recording; silence before it was cut. */
    val startSeconds: Double,
    val seconds: Double,
    val truncated: Boolean,
    /** Loudness per step, normalized so that the loudest stretches reach 1. */
    val level: DoubleArray,
    /** Spectral brightness per step: 0 is a rumble, 1 is a hiss. */
    val brightness: DoubleArray,
    /** How suddenly the sound gets louder at each step, normalized to 0..1. */
    internal val onset: DoubleArray,
)

/**
 * Turns a recording into an editable haptic effect: beats become taps, sustained sound becomes a
 * shaped buzz, and brightness becomes sharpness. The result is ordinary IR (transients plus one
 * continuous event with curves), so everything else in the app — editor, export, library — works on it.
 */
object SoundToHaptics {
    const val MAX_SECONDS = 15.0
    const val STEP_SECONDS = 0.010

    private const val GATE = 0.05 // quieter than this is treated as silence
    private const val MIN_TAP_GAP_STEPS = 8 // 80 ms: closer taps blur together on a phone motor
    private const val MAX_TAPS = 96
    private const val MAX_LEVEL_POINTS = 200
    private const val MAX_SHARPNESS_POINTS = 60

    fun analyze(clip: SoundClip): SoundAnalysis {
        require(clip.sampleRate in 4_000..384_000) { "Unsupported sample rate" }
        val hop = max(1, (clip.sampleRate * STEP_SECONDS).roundToInt())
        val usable = min(clip.samples.size, (MAX_SECONDS * clip.sampleRate).toInt())
        val steps = usable / hop
        require(steps >= 2) { "This sound is too short to feel" }

        val highpass = Biquad(FilterType.HIGHPASS, clip.sampleRate, 0.7).apply { setCutoff(1_500.0) }
        val raw = DoubleArray(steps)
        val high = DoubleArray(steps)
        for (s in 0 until steps) {
            var full = 0.0
            var treble = 0.0
            for (i in s * hop until (s + 1) * hop) {
                val x = clip.samples[i].toDouble().let { if (it.isNaN() || it.isInfinite()) 0.0 else it.coerceIn(-1.0, 1.0) }
                val h = highpass.process(x)
                full += x * x
                treble += h * h
            }
            raw[s] = sqrt(full / hop)
            high[s] = sqrt(treble / hop)
        }

        // Normalize to the loud parts, not the single loudest click, so one pop can't flatten the rest.
        val reference = raw.sortedArray()[((steps - 1) * 0.98).toInt()].coerceAtLeast(raw.max() * 0.5)
        require(reference > 1e-4) { "This sound is silent" }

        // Cut the silence at both ends: an effect has to start when it is triggered.
        val audible = raw.indices.filter { raw[it] / reference > GATE }
        val first = audible.first()
        val last = audible.last()
        val count = last - first + 1

        // A gentle power curve brings up detail a motor would otherwise swallow.
        val level = DoubleArray(count) {
            val v = (raw[first + it] / reference).coerceIn(0.0, 1.0)
            if (v < GATE) 0.0 else v.pow(0.8)
        }
        val brightness = DoubleArray(count) {
            val r = raw[first + it]
            if (r <= 1e-6) 0.0 else (high[first + it] / r).coerceIn(0.0, 1.0)
        }
        val onset = DoubleArray(count) { i ->
            val before = if (i == 0) 0.0 else max(level[i - 1], if (i >= 2) level[i - 2] else 0.0)
            (level[i] - before).coerceAtLeast(0.0)
        }
        val strongest = onset.max()
        if (strongest > 0) for (i in onset.indices) onset[i] /= strongest
        return SoundAnalysis(clip.name, first * STEP_SECONDS, count * STEP_SECONDS, clip.truncated, level, smooth(brightness, 3), onset)
    }

    fun toPattern(sound: SoundAnalysis, feel: SoundFeel = SoundFeel()): HapticAudioPattern {
        val strength = feel.strength.coerceIn(0.05, 1.0)
        val body = feel.body.coerceIn(0.0, 1.0)
        val taps = if (feel.taps <= 0.0) emptyList() else findTaps(sound, feel.taps.coerceIn(0.0, 1.0), strength)
        val duration = sound.level.size * STEP_SECONDS

        val events = buildList {
            if (body > 0.0) add(
                Continuous(
                    time = 0.0,
                    duration = duration,
                    // Kept under the taps, so a beat still stands out from the buzz it lands on.
                    intensity = strength * (0.25 + 0.6 * body),
                    sharpness = sound.brightness.average().coerceIn(0.0, 1.0),
                ),
            )
            addAll(taps)
        }
        val curves = if (body <= 0.0) emptyList() else listOf(
            ParameterCurve(CurveParam.HAPTIC_INTENSITY, simplify(sound.level, MAX_LEVEL_POINTS)),
            ParameterCurve(CurveParam.HAPTIC_SHARPNESS, simplify(sound.brightness, MAX_SHARPNESS_POINTS)),
        )
        // Both sliders at zero would be an effect with nothing in it.
        require(events.isNotEmpty()) { "Turn up Taps or Body to feel something" }
        return HapticAudioPattern(
            name = sound.name.ifBlank { "From a sound" }.take(120),
            tracks = listOf(HapticTrack(id = "sound", name = "From sound", events = events, curves = curves)),
            metadata = mapOf("hafx.made.from" to "sound"),
        )
    }

    private fun findTaps(sound: SoundAnalysis, readiness: Double, strength: Double): List<Transient> {
        // 0 -> only the hardest hits; 1 -> nearly every attack.
        val threshold = 0.85 - 0.70 * readiness
        val onset = sound.onset
        val picked = mutableListOf<Int>()
        for (i in onset.indices.sortedByDescending { onset[it] }) {
            if (onset[i] < threshold || onset[i] <= 0.0 || picked.size >= MAX_TAPS) break
            if (picked.none { abs(it - i) < MIN_TAP_GAP_STEPS }) picked += i
        }
        return picked.sorted().map { i ->
            // The attack step often catches only half of the hit; the peak follows within 30 ms.
            val peak = (i..min(i + 3, sound.level.lastIndex)).maxOf { sound.level[it] }
            Transient(
                time = i * STEP_SECONDS,
                intensity = (strength * (0.45 + 0.55 * peak)).coerceIn(0.0, 1.0),
                sharpness = sound.brightness[i].coerceIn(0.0, 1.0),
            )
        }
    }

    private fun smooth(values: DoubleArray, radius: Int) = DoubleArray(values.size) { i ->
        var sum = 0.0
        var n = 0
        for (j in max(0, i - radius)..min(values.lastIndex, i + radius)) { sum += values[j]; n++ }
        sum / n
    }

    /** Fewest breakpoints that stay close to [values] (Ramer–Douglas–Peucker), so attacks stay sharp. */
    internal fun simplify(values: DoubleArray, maxPoints: Int): List<ControlPoint> {
        var tolerance = 0.02
        while (true) {
            val keep = BooleanArray(values.size)
            keep[0] = true
            keep[values.lastIndex] = true
            val pending = ArrayDeque<Pair<Int, Int>>().apply { add(0 to values.lastIndex) }
            while (pending.isNotEmpty()) {
                val (a, b) = pending.removeLast()
                var worst = -1
                var worstError = tolerance
                for (i in a + 1 until b) {
                    val line = values[a] + (values[b] - values[a]) * (i - a) / (b - a)
                    val error = abs(values[i] - line)
                    if (error > worstError) { worst = i; worstError = error }
                }
                if (worst > 0) { keep[worst] = true; pending.add(a to worst); pending.add(worst to b) }
            }
            val points = values.indices.filter { keep[it] }
            if (points.size <= maxPoints) {
                return points.map { ControlPoint(round3(it * STEP_SECONDS), round3(values[it].coerceIn(0.0, 1.0))) }
            }
            tolerance *= 1.4
        }
    }

    private fun round3(v: Double) = (v * 1000).roundToInt() / 1000.0
}
