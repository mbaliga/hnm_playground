package dev.hnm.workbench.ui.desktop

import dev.hnm.workbench.core.companion.PatternSafety
import dev.hnm.workbench.core.dsp.DefaultPatternRenderer
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.playback.PatternPlayer
import dev.hnm.workbench.core.playback.PlaybackStatus
import dev.hnm.workbench.core.playback.readAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

/**
 * A computer has no vibration motor, so an effect is played as its own sound with the haptics mixed in as
 * the low hum a motor makes. It says when things happen and how strong they are, not how they will feel.
 */
class DesktopPatternPlayer : PatternPlayer {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "hafx-player").apply { isDaemon = true } }
    private val session = AtomicLong()
    @Volatile private var line: SourceDataLine? = null
    private val mutableStatus = MutableStateFlow(PlaybackStatus())
    override val status = mutableStatus.asStateFlow()

    override fun play(pattern: HapticAudioPattern) = start(pattern, null, RATE)

    override fun playWith(pattern: HapticAudioPattern, recording: FloatArray, sampleRate: Int) = start(pattern, recording, sampleRate)

    private fun start(pattern: HapticAudioPattern, recording: FloatArray?, sampleRate: Int) {
        stop()
        val mine = session.get()
        mutableStatus.value = PlaybackStatus(true, "Playing ${pattern.name}")
        worker.execute {
            val message = try {
                PatternSafety.validate(pattern)
                write(mix(pattern, recording, sampleRate), sampleRate, mine)
                "Ready"
            } catch (e: Exception) {
                "Could not play: ${e.message ?: "no sound output found"}"
            }
            if (session.get() == mine) mutableStatus.value = PlaybackStatus(false, message)
        }
    }

    private fun write(samples: FloatArray, sampleRate: Int, mine: Long) {
        val output = AudioSystem.getSourceDataLine(AudioFormat(sampleRate.toFloat(), 16, 1, true, false))
        output.open()
        line = output
        try {
            output.start()
            val block = ByteArray(BLOCK * 2)
            var at = 0
            while (at < samples.size && session.get() == mine) {
                val n = minOf(BLOCK, samples.size - at)
                for (i in 0 until n) {
                    val v = (samples[at + i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt()
                    block[i * 2] = v.toByte()
                    block[i * 2 + 1] = (v shr 8).toByte()
                }
                output.write(block, 0, n * 2)
                at += n
            }
            if (session.get() == mine) output.drain()
        } finally {
            line = null
            output.close()
        }
    }

    override fun stop() {
        session.incrementAndGet()
        runCatching { line?.flush(); line?.stop() }
        mutableStatus.value = PlaybackStatus(false, "Ready")
    }

    companion object {
        private const val RATE = 48_000
        private const val BLOCK = 1_024

        /** The effect's sound (or the given recording) with its haptics made audible underneath. */
        fun mix(pattern: HapticAudioPattern, recording: FloatArray? = null, sampleRate: Int = RATE): FloatArray {
            val renderer = DefaultPatternRenderer()
            val sound = recording ?: renderer.renderAudio(pattern, sampleRate).readAll()
            val hum = renderer.renderHapticWaveform(pattern, sampleRate).readAll()
            return FloatArray(maxOf(sound.size, hum.size)) {
                ((sound.getOrElse(it) { 0f }) * 0.8f + (hum.getOrElse(it) { 0f }) * 0.5f).coerceIn(-1f, 1f)
            }
        }
    }
}
