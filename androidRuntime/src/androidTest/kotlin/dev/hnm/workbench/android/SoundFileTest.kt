package dev.hnm.workbench.android

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.test.InstrumentationTestCase
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.dsp.DefaultPatternRenderer
import dev.hnm.workbench.core.export.WavExporter
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.Transient
import dev.hnm.workbench.core.library.StarterEffects
import dev.hnm.workbench.core.playback.readAll
import java.io.File

/** Android's own decoders, on the two kinds of file people are most likely to pick. */
@Suppress("DEPRECATION")
class SoundFileTest : InstrumentationTestCase() {
    private lateinit var directory: File
    override fun setUp() {
        super.setUp()
        directory = File(instrumentation.targetContext.cacheDir, "sound-test").apply { mkdirs() }
    }
    override fun tearDown() { directory.deleteRecursively(); super.tearDown() }

    private fun tapsIn(file: File): List<Transient> {
        val clip = SoundFileDecoder.decode(instrumentation.targetContext, Uri.fromFile(file))
        assertEquals(file.nameWithoutExtension, clip.name)
        return (SoundToHaptics.toPattern(SoundToHaptics.analyze(clip)).tracks.single() as HapticTrack).events.filterIsInstance<Transient>()
    }

    fun testAWavFileBecomesItsTwoBeats() {
        val file = File(directory, "Unlock.wav").apply { writeBytes(WavExporter.exportAudio(StarterEffects.UNLOCK)) }
        val taps = tapsIn(file)
        assertEquals(2, taps.size)
        assertEquals(0.10, taps[1].time - taps[0].time, 0.021)
    }

    fun testACompressedM4aFileDecodes() {
        val samples = DefaultPatternRenderer().renderAudio(StarterEffects.UNLOCK, 44_100).readAll()
        val file = File(directory, "Unlock.m4a")
        encodeAac(samples + FloatArray(22_050), file)
        val taps = tapsIn(file)
        assertTrue("found ${taps.size} taps", taps.size in 1..4)
    }

    fun testAFileThatIsNotASoundFailsCleanly() {
        val file = File(directory, "notes.txt").apply { writeText("hello") }
        try {
            SoundFileDecoder.decode(instrumentation.targetContext, Uri.fromFile(file))
            fail("text is not a sound")
        } catch (_: Exception) { }
    }

    private fun encodeAac(samples: FloatArray, file: File) {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44_100, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var at = 0
        var ended = false
        val info = MediaCodec.BufferInfo()
        while (true) {
            if (!ended) {
                val input = codec.dequeueInputBuffer(10_000)
                if (input >= 0) {
                    val buffer = codec.getInputBuffer(input)!!
                    val n = minOf(buffer.remaining() / 2, samples.size - at)
                    for (i in 0 until n) buffer.putShort((samples[at + i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
                    ended = at + n >= samples.size
                    codec.queueInputBuffer(input, 0, n * 2, at * 1_000_000L / 44_100, if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    at += n
                }
            }
            val output = codec.dequeueOutputBuffer(info, 10_000)
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = muxer.addTrack(codec.outputFormat); muxer.start() }
            else if (output >= 0) {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) muxer.writeSampleData(track, codec.getOutputBuffer(output)!!, info)
                codec.releaseOutputBuffer(output, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        muxer.stop(); muxer.release(); codec.stop(); codec.release()
    }
}
