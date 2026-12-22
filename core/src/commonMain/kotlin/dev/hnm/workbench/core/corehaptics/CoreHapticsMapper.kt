package dev.hnm.workbench.core.corehaptics

import dev.hnm.workbench.core.dsp.CurveSampler
import dev.hnm.workbench.core.dsp.DefaultPatternRenderer
import dev.hnm.workbench.core.dsp.EnvelopeFollower
import dev.hnm.workbench.core.dsp.EnvelopeShaper
import dev.hnm.workbench.core.ir.AudioTrack
import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.ControlPoint
import dev.hnm.workbench.core.ir.Coupling
import dev.hnm.workbench.core.ir.CouplingMode
import dev.hnm.workbench.core.ir.CurveParam
import dev.hnm.workbench.core.ir.Envelope
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.Interpolation
import dev.hnm.workbench.core.ir.ParameterCurve
import dev.hnm.workbench.core.ir.Primitive
import dev.hnm.workbench.core.ir.PrimitiveType
import dev.hnm.workbench.core.ir.Transient
import dev.hnm.workbench.core.playback.readAll
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Translates the app's own pattern into Core Haptics.
 *
 * - A tap is a transient with the same intensity and sharpness.
 * - A buzz is a continuous event. Its envelope and any intensity curve are multiplied into one control curve,
 *   because Core Haptics' own envelope has no sustain level. A sharpness curve becomes an offset from the
 *   event's sharpness, which is how that control works.
 * - An Android primitive is a tap, or a shaped buzz for the rises, the fall and the spin.
 * - Sound that drives the motor (a coupling) is followed here and becomes a shaped buzz.
 */
object CoreHapticsMapper {
    private const val STEP = 0.010
    private const val TOLERANCE = 0.01
    private const val MAX_BUZZ_LAYERS = 8

    fun plan(pattern: HapticAudioPattern): CoreHapticsPlan {
        val taps = mutableListOf<HapticNote>()
        val buzzes = mutableListOf<Buzz>()
        for (track in pattern.tracks) {
            if (track !is HapticTrack || track.muted) continue
            val intensity = track.curves.of(CurveParam.HAPTIC_INTENSITY)
            val sharpness = track.curves.of(CurveParam.HAPTIC_SHARPNESS)
            for (event in track.events) when (event) {
                is Transient -> taps += HapticNote(event.time, null, event.intensity.unit(), event.sharpness.unit())
                is Continuous -> buzzes += buzz(event, intensity, sharpness)
                is Primitive -> primitive(event).let { if (it.note.duration == null) taps += it.note else buzzes += it }
            }
        }
        for (coupling in pattern.couplings) {
            if (coupling.mode != CouplingMode.AUDIO_DRIVES_HAPTICS) continue
            val source = pattern.tracks.firstOrNull { it.id == coupling.sourceTrackId } as? AudioTrack ?: continue
            follow(source, coupling)?.let(buzzes::add)
        }
        val tapLayer = HapticLayer(taps.filter { it.intensity > 0.0 }.sortedBy { it.time })
        return CoreHapticsPlan(listOf(tapLayer).filter { it.notes.isNotEmpty() } + layers(buzzes.filter { it.note.intensity > 0.0 }))
    }

    // ----- one buzz ---------------------------------------------------------

    /** A continuous note and the shape it carries; a null shape is flat. Points hold absolute times. */
    private class Buzz(val note: HapticNote, val intensity: List<ControlPoint>?, val sharpness: List<ControlPoint>?)

    private fun buzz(e: Continuous, intensity: ParameterCurve?, sharpness: ParameterCurve?): Buzz {
        val length = (e.duration + e.envelope.release).coerceAtLeast(0.001)
        val end = e.time + length
        val level = if (e.envelope.isFlat) intensity?.let { within(it, e.time, end) } else {
            val curve = intensity?.let(::CurveSampler)
            val envelope = EnvelopeShaper(e.envelope, e.duration)
            val corners = listOf(0.0, e.envelope.attack, e.envelope.attack + e.envelope.decay, e.duration).map { e.time + it } +
                intensity?.points.orEmpty().map { it.time }
            sampled(e.time, end, corners) { t -> (curve?.valueAt(t) ?: 1.0) * envelope.gainAt(t - e.time) }
        }
        return Buzz(
            HapticNote(e.time, length, e.intensity.unit(), e.sharpness.unit()),
            intensity = level?.map { it.copy(value = it.value.unit()) },
            sharpness = sharpness?.let { within(it, e.time, end) }
                ?.map { it.copy(value = (it.value - e.sharpness).coerceIn(-1.0, 1.0)) },
        )
    }

    /** The part of [curve] between [from] and [to]. A straight-line curve keeps its own points exactly. */
    private fun within(curve: ParameterCurve, from: Double, to: Double): List<ControlPoint> {
        val sampler = CurveSampler(curve)
        if (curve.interpolation != Interpolation.LINEAR) {
            val corners = curve.points.flatMap { listOf(it.time - 0.0005, it.time) }
            return sampled(from, to, corners, sampler::valueAt)
        }
        val inside = curve.points.sortedBy { it.time }.filter { it.time in from..to }
        return buildList {
            if (inside.isEmpty() || inside.first().time > from) add(ControlPoint(from, sampler.valueAt(from)))
            addAll(inside)
            if (inside.isNotEmpty() && inside.last().time < to && curve.points.any { it.time > to }) add(ControlPoint(to, sampler.valueAt(to)))
            if (inside.isEmpty()) add(ControlPoint(to, sampler.valueAt(to)))
        }
    }

    private fun primitive(e: Primitive): Buzz {
        val scale = e.scale.unit()
        fun tap(sharpness: Double) = Buzz(HapticNote(e.time, null, scale, sharpness), null, null)
        fun shaped(seconds: Double, sharpness: Double, level: (Double) -> Double) = Buzz(
            HapticNote(e.time, seconds, scale, sharpness),
            sampled(e.time, e.time + seconds, emptyList()) { t -> level((t - e.time) / seconds).unit() }, null,
        )
        // The same shapes the sound-only preview draws in DefaultPatternRenderer.
        return when (e.type) {
            PrimitiveType.TICK -> tap(0.95)
            PrimitiveType.LOW_TICK -> tap(0.6)
            PrimitiveType.CLICK -> tap(0.5)
            PrimitiveType.THUD -> tap(0.15)
            PrimitiveType.QUICK_RISE -> shaped(0.15, 0.7) { it }
            PrimitiveType.SLOW_RISE -> shaped(0.30, 0.5) { it }
            PrimitiveType.QUICK_FALL -> shaped(0.15, 0.6) { 1.0 - it }
            PrimitiveType.SPIN -> shaped(0.15, 0.4) { 0.5 + 0.5 * sin(2 * PI * 6 * it) }
        }
    }

    /** What the motor does under a sound that drives it: the sound's loudness and brightness every 10 ms. */
    private fun follow(source: AudioTrack, coupling: Coupling): Buzz? {
        val rate = 16_000
        val sound = DefaultPatternRenderer().renderAudio(HapticAudioPattern(name = "_", tracks = listOf(source)), rate).readAll()
        val hop = (rate * STEP).toInt()
        if (sound.size < 2 * hop) return null
        val follower = EnvelopeFollower(coupling.params.attackMs, coupling.params.releaseMs, rate)
        var previous = 0.0
        val level = ArrayList<ControlPoint>()
        val bright = ArrayList<ControlPoint>()
        for (step in 0 until sound.size / hop) {
            var envelope = 0.0
            var treble = 0.0
            for (i in step * hop until (step + 1) * hop) {
                val x = sound[i].toDouble()
                envelope = follower.process(x)
                treble += abs(x - previous)
                previous = x
            }
            level += ControlPoint(step * STEP, (coupling.params.gain * envelope).unit())
            bright += ControlPoint(step * STEP, (treble / hop * 4.0).unit() - 0.5)
        }
        if (level.all { it.value < TOLERANCE }) return null
        return Buzz(
            HapticNote(0.0, sound.size.toDouble() / rate, 1.0, 0.5),
            straightened(level),
            if (coupling.params.sharpnessFromBrightness) straightened(bright) else null,
        )
    }

    // ----- layers and curves ------------------------------------------------

    /** Puts every buzz on the first layer that is free when it starts. */
    private fun layers(buzzes: List<Buzz>): List<HapticLayer> {
        val lanes = mutableListOf<MutableList<Buzz>>()
        for (buzz in buzzes.sortedBy { it.note.time }) {
            val free = lanes.firstOrNull { it.last().note.end <= buzz.note.time + 1e-9 }
            when {
                free != null -> free += buzz
                lanes.size < MAX_BUZZ_LAYERS -> lanes += mutableListOf(buzz)
                else -> lanes.last() += buzz // More overlapping buzzes than a motor could ever tell apart.
            }
        }
        return lanes.map { lane ->
            HapticLayer(
                notes = lane.map { it.note },
                controls = ControlKind.entries.flatMap { kind ->
                    fun Buzz.shape() = if (kind == ControlKind.INTENSITY) intensity else sharpness
                    if (lane.all { it.shape() == null }) emptyList() else lane.flatMap { buzz ->
                        // A control holds its last value, so a flat note after a shaped one has to reset it.
                        pieces(kind, buzz.shape() ?: listOf(ControlPoint(buzz.note.time, kind.rest)))
                    }
                },
            )
        }
    }

    /** Splits a long curve; neighbours share their boundary point, so the line stays unbroken. */
    private fun pieces(kind: ControlKind, points: List<ControlPoint>): List<HapticControl> {
        val max = HapticControl.MAX_POINTS
        val parts = if (points.size <= max) listOf(points) else points.windowed(max, max - 1, partialWindows = true).filter { it.size > 1 }
        return parts.filter { it.isNotEmpty() }.map { part ->
            val start = part.first().time
            var last = -1.0
            HapticControl(kind, start, part.map { point ->
                // A jump is two points at one moment; keep them a hair apart so time always runs forward.
                last = max(micro(point.time - start), last + 0.0001).coerceAtLeast(0.0)
                ControlPoint(last, micro(point.value))
            })
        }
    }

    private fun sampled(from: Double, to: Double, corners: List<Double>, value: (Double) -> Double): List<ControlPoint> {
        val steps = max(1, ((to - from) / STEP).toInt())
        val times = (0..steps).map { from + (to - from) * it / steps } + corners.filter { it > from && it < to }
        return straightened(times.distinct().sorted().map { ControlPoint(it, value(min(it, to - 1e-9))) })
    }

    /** Fewest points that stay within [TOLERANCE] of the line (Ramer–Douglas–Peucker). */
    private fun straightened(points: List<ControlPoint>): List<ControlPoint> {
        if (points.size < 3) return points
        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true
        val pending = ArrayDeque<Pair<Int, Int>>().apply { add(0 to points.lastIndex) }
        while (pending.isNotEmpty()) {
            val (a, b) = pending.removeLast()
            var worst = -1
            var worstError = TOLERANCE
            for (i in a + 1 until b) {
                val along = (points[i].time - points[a].time) / (points[b].time - points[a].time)
                val error = abs(points[i].value - (points[a].value + (points[b].value - points[a].value) * along))
                if (error > worstError) { worst = i; worstError = error }
            }
            if (worst > 0) { keep[worst] = true; pending.add(a to worst); pending.add(worst to b) }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    private val Envelope.isFlat get() = attack <= 0.0 && release <= 0.0 && (decay <= 0.0 && sustain >= 1.0)
    private fun List<ParameterCurve>.of(parameter: CurveParam) = firstOrNull { it.parameter == parameter && it.points.isNotEmpty() }
    private fun Double.unit() = coerceIn(0.0, 1.0)
    private fun micro(v: Double) = (v * 1_000_000).roundToLong() / 1_000_000.0
}
