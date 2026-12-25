package dev.hnm.workbench.core.dsp

import dev.hnm.workbench.core.playback.HapticCommand
import dev.hnm.workbench.core.playback.PlayEnvelope
import dev.hnm.workbench.core.playback.PlayOneShot
import dev.hnm.workbench.core.playback.PlayPrimitive
import dev.hnm.workbench.core.playback.PlayWaveform
import kotlin.math.max

/**
 * One motor can play one waveform at a time, so a schedule that mixes taps and buzzes has to be laid
 * over a single amplitude line. Every command keeps its own start time and the louder one wins where
 * two overlap; a tap landing on a buzz therefore never pushes the rest of the effect later.
 */
object AmplitudeTimeline {
    /** Longest effect the app plays (30 s) plus room for a tail. */
    private const val MAX_MS = 40_000

    /** Alternating (duration in ms, amplitude 0..255) steps, or null when nothing is audible to a motor. */
    fun build(commands: List<HapticCommand>, minPulseMs: Long): Pair<LongArray, IntArray>? {
        val spans = mutableListOf<Triple<Int, Int, Int>>() // start, end, amplitude
        fun span(startMs: Long, durationMs: Long, amplitude: Int) {
            if (amplitude <= 0) return
            val start = startMs.coerceIn(0, MAX_MS.toLong()).toInt()
            val end = (start + durationMs.coerceAtLeast(1)).coerceAtMost(MAX_MS.toLong()).toInt()
            if (end > start) spans += Triple(start, end, amplitude.coerceIn(1, 255))
        }
        for (command in commands) {
            val at = (command.atSeconds * 1000).toLong()
            when (command) {
                is PlayOneShot -> span(at, max(command.durationMs, minPulseMs), command.amplitude)
                is PlayPrimitive -> span(at, minPulseMs, (command.scale * 255).toInt())
                is PlayWaveform -> {
                    var local = 0L
                    for (i in command.timingsMs.indices) {
                        span(at + local, command.timingsMs[i], command.amplitudes.getOrElse(i) { 0 })
                        local += command.timingsMs[i]
                    }
                }
                is PlayEnvelope -> command.points.forEachIndexed { i, p ->
                    val next = command.points.getOrNull(i + 1)?.timeMs ?: (p.timeMs + 16L)
                    span(at + p.timeMs, next - p.timeMs, (p.amplitude * 255).toInt())
                }
            }
        }
        if (spans.isEmpty()) return null

        val line = IntArray(spans.maxOf { it.second })
        for ((start, end, amplitude) in spans) for (ms in start until end) line[ms] = max(line[ms], amplitude)
        return runs(line)
    }

    /** Run-length encodes a line sampled every millisecond. */
    fun runs(line: IntArray): Pair<LongArray, IntArray> {
        val timings = ArrayList<Long>()
        val amplitudes = ArrayList<Int>()
        var from = 0
        for (i in 1..line.size) if (i == line.size || line[i] != line[from]) {
            timings += (i - from).toLong()
            amplitudes += line[from]
            from = i
        }
        return timings.toLongArray() to amplitudes.toIntArray()
    }
}
