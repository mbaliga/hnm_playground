package dev.hnm.workbench.android

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import dev.hnm.workbench.core.design.SoundClip
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.dsp.PcmDecoder
import dev.hnm.workbench.core.dsp.PcmEncoding

/**
 * Reads the start of any audio file the phone itself can play (MP3, M4A, OGG, FLAC, WAV…) into a mono
 * clip, using Android's own decoders. Blocking: call it off the main thread.
 */
object SoundFileDecoder {
    private const val TIMEOUT_US = 10_000L
    private const val MAX_IDLE_ROUNDS = 500 // five seconds without a byte: the decoder is stuck

    fun decode(context: Context, uri: Uri): SoundClip {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("There is no sound in this file")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            return decode(extractor, format, displayName(context, uri))
        } finally {
            extractor.release()
        }
    }

    private fun decode(extractor: MediaExtractor, input: MediaFormat, name: String): SoundClip {
        val codec = MediaCodec.createDecoderByType(input.getString(MediaFormat.KEY_MIME)!!)
        try {
            codec.configure(input, null, null, 0)
            codec.start()
            var rate = input.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = input.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = PcmEncoding.INT16
            val blocks = mutableListOf<FloatArray>()
            var frames = 0
            var inputDone = false
            var truncated = false
            var idle = 0
            val info = MediaCodec.BufferInfo()
            while (true) {
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val output = codec.outputFormat
                    rate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    encoding = encodingOf(output)
                } else if (index >= 0) {
                    idle = 0
                    if (info.size > 0) {
                        val bytes = ByteArray(info.size)
                        codec.getOutputBuffer(index)!!.apply { position(info.offset); limit(info.offset + info.size) }.get(bytes)
                        val block = PcmDecoder.toMono(bytes, encoding, channels)
                        val room = (SoundToHaptics.MAX_SECONDS * rate).toInt() - frames
                        if (block.size > room) truncated = true
                        blocks += if (block.size > room) block.copyOf(room) else block
                        frames += blocks.last().size
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (truncated || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else if (++idle > MAX_IDLE_ROUNDS) {
                    error("The phone could not decode this file")
                }
            }
            val samples = FloatArray(frames)
            var at = 0
            for (block in blocks) { block.copyInto(samples, at); at += block.size }
            return SoundClip(name, samples, rate, truncated)
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
    }

    private fun encodingOf(format: MediaFormat): PcmEncoding {
        if (!format.containsKey(MediaFormat.KEY_PCM_ENCODING)) return PcmEncoding.INT16
        return when (val id = format.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
            AudioFormat.ENCODING_PCM_16BIT -> PcmEncoding.INT16
            AudioFormat.ENCODING_PCM_8BIT -> PcmEncoding.UINT8
            AudioFormat.ENCODING_PCM_FLOAT -> PcmEncoding.FLOAT32
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> PcmEncoding.INT24
            AudioFormat.ENCODING_PCM_32BIT -> PcmEncoding.INT32
            else -> error("Unsupported sample format $id")
        }
    }

    /** The file's own name without its extension, which becomes the effect's name. */
    private fun displayName(context: Context, uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment.orEmpty()
        return name.substringAfterLast('/').substringBeforeLast('.').trim().take(120).ifBlank { "From a sound" }
    }
}
