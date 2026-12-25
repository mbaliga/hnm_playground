package dev.hnm.workbench.ui.desktop

import dev.hnm.workbench.core.design.SoundClip
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.dsp.PcmDecoder
import dev.hnm.workbench.core.dsp.PcmEncoding
import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.UnsupportedAudioFileException

/** Reads the start of a WAV, AIFF or AU file: what Java itself can decode, with nothing extra installed. */
object DesktopSoundFile {
    fun decode(file: File): SoundClip = try {
        AudioSystem.getAudioInputStream(file).use { source ->
            val from = source.format
            val floating = from.encoding == AudioFormat.Encoding.PCM_FLOAT && from.sampleSizeInBits == 32
            val target = if (floating) AudioFormat(from.encoding, from.sampleRate, 32, from.channels, 4 * from.channels, from.sampleRate, false)
                else AudioFormat(from.sampleRate, 16, from.channels, true, false)
            AudioSystem.getAudioInputStream(target, source).use { pcm ->
                val limit = (SoundToHaptics.MAX_SECONDS * from.sampleRate).toInt() * target.frameSize
                val bytes = pcm.readNBytes(limit)
                val more = pcm.read(ByteArray(target.frameSize)) > 0
                SoundClip(
                    name = file.nameWithoutExtension,
                    samples = PcmDecoder.toMono(bytes, if (floating) PcmEncoding.FLOAT32 else PcmEncoding.INT16, from.channels),
                    sampleRate = from.sampleRate.toInt(),
                    truncated = more,
                )
            }
        }
    } catch (_: UnsupportedAudioFileException) {
        throw IllegalArgumentException("${file.name} is not a WAV, AIFF or AU file. Convert it to WAV first")
    }
}
