@file:OptIn(ExperimentalForeignApi::class)

package dev.hnm.workbench.ui.ios

import dev.hnm.workbench.core.design.SoundClip
import dev.hnm.workbench.core.design.SoundToHaptics
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import platform.AVFAudio.AVAudioFile
import platform.AVFAudio.AVAudioPCMBuffer
import platform.Foundation.NSURL
import platform.Foundation.lastPathComponent

/** Reads the start of any sound the system can play (M4A, MP3, WAV, AIFF, CAF, FLAC). Blocking. */
internal object IosSoundFile {
    fun decode(url: NSURL): SoundClip {
        val file = cocoa { AVAudioFile(forReading = url, error = it) }
        val format = file.processingFormat // Always 32-bit float, one buffer per channel.
        val rate = format.sampleRate
        val channels = format.channelCount.toInt()
        val wanted = minOf(file.length, (SoundToHaptics.MAX_SECONDS * rate).toLong()).toInt()
        require(wanted > 0) { "There is no sound in this file" }
        val samples = FloatArray(wanted)
        var at = 0
        val buffer = AVAudioPCMBuffer(pCMFormat = format, frameCapacity = BLOCK.toUInt())
        while (at < wanted) {
            // A compressed file can end a little before the length it states.
            if (runCatching { cocoa { file.readIntoBuffer(buffer, frameCount = minOf(BLOCK, wanted - at).toUInt(), error = it) } }.isFailure) break
            val frames = buffer.frameLength.toInt()
            if (frames == 0) break
            val data = checkNotNull(buffer.floatChannelData) { "Unsupported sample format" }
            for (i in 0 until frames) {
                var sum = 0f
                for (c in 0 until channels) sum += data[c]!![i]
                samples[at + i] = (sum / channels).coerceIn(-1f, 1f)
            }
            at += frames
        }
        require(at > 0) { "The sound in this file could not be read" }
        return SoundClip(
            name = url.fileName().ifBlank { "From a sound" },
            samples = if (at == wanted) samples else samples.copyOf(at),
            sampleRate = rate.toInt(),
            truncated = file.length > wanted,
        )
    }

    private const val BLOCK = 16_384
}

/** The file's name without its extension, which becomes the effect's name. */
internal fun NSURL.fileName(): String = lastPathComponent.orEmpty().substringBeforeLast('.').trim().take(120)
