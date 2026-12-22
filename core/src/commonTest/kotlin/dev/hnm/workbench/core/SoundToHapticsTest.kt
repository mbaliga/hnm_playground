package dev.hnm.workbench.core

import dev.hnm.workbench.core.companion.PatternSafety
import dev.hnm.workbench.core.design.SoundClip
import dev.hnm.workbench.core.design.SoundFeel
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.dsp.AmplitudeTimeline
import dev.hnm.workbench.core.dsp.DefaultPatternRenderer
import dev.hnm.workbench.core.dsp.PcmDecoder
import dev.hnm.workbench.core.dsp.PcmEncoding
import dev.hnm.workbench.core.export.AhapExporter
import dev.hnm.workbench.core.export.AhapImporter
import dev.hnm.workbench.core.export.KotlinVibrationEffectExporter
import dev.hnm.workbench.core.export.WaveformJsonExporter
import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.CurveParam
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.PatternSerialization
import dev.hnm.workbench.core.ir.Transient
import dev.hnm.workbench.core.library.BuiltInPatterns
import dev.hnm.workbench.core.library.StarterEffects
import dev.hnm.workbench.core.playback.HapticCapabilities
import dev.hnm.workbench.core.playback.PlayOneShot
import dev.hnm.workbench.core.playback.PlayWaveform
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SoundToHapticsTest {
    private val rate = 44_100

    /** A drum loop: a decaying hit at each of [at] seconds, over silence. */
    private fun hits(vararg at: Double, seconds: Double = 2.0, hz: Double = 120.0): FloatArray {
        val out = FloatArray((seconds * rate).toInt())
        for (start in at) for (i in 0 until rate / 5) {
            val idx = (start * rate).toInt() + i
            if (idx in out.indices) out[idx] += (0.8 * exp(-i / (0.03 * rate)) * sin(2 * PI * hz * i / rate)).toFloat()
        }
        return out
    }

    private fun taps(p: HapticAudioPattern) = (p.tracks.single() as HapticTrack).events.filterIsInstance<Transient>()

    @Test
    fun beatsInTheSoundBecomeTapsAtTheSameMoments() {
        val beats = doubleArrayOf(0.0, 0.5, 1.0, 1.5)
        val pattern = SoundToHaptics.toPattern(SoundToHaptics.analyze(SoundClip("Loop", hits(*beats), rate)))
        val times = taps(pattern).map { it.time }
        assertEquals(beats.size, times.size, "one tap per beat, got $times")
        beats.zip(times.toTypedArray()).forEach { (beat, tap) -> assertTrue(abs(beat - tap) <= 0.02, "tap at $tap for beat $beat") }
        assertEquals("Loop", pattern.name)
    }

    @Test
    fun leadingSilenceIsCutSoTheEffectStartsWhenTriggered() {
        val pattern = SoundToHaptics.toPattern(SoundToHaptics.analyze(SoundClip("Late", hits(0.8, 1.3), rate)))
        assertTrue(taps(pattern).first().time <= 0.02)
        assertTrue(abs(taps(pattern)[1].time - 0.5) <= 0.03, "the gap between beats is kept")
    }

    @Test
    fun quietAndLoudRecordingsFeelTheSame() {
        val loud = hits(0.0, 0.5)
        val quiet = FloatArray(loud.size) { loud[it] * 0.05f }
        val a = SoundToHaptics.toPattern(SoundToHaptics.analyze(SoundClip("x", loud, rate)))
        val b = SoundToHaptics.toPattern(SoundToHaptics.analyze(SoundClip("x", quiet, rate)))
        taps(a).zip(taps(b)).forEach { (l, q) -> assertEquals(l.intensity, q.intensity, 0.02) }
    }

    @Test
    fun aHissIsSharperThanARumble() {
        val noise = Random(4)
        val hiss = FloatArray(rate) { (noise.nextFloat() - 0.5f) }
        val rumble = FloatArray(rate) { sin(2 * PI * 60 * it / rate).toFloat() }
        fun sharpness(s: FloatArray) = (SoundToHaptics.toPattern(SoundToHaptics.analyze(SoundClip("x", s, rate)))
            .tracks.single() as HapticTrack).events.filterIsInstance<Continuous>().single().sharpness
        assertTrue(sharpness(hiss) > sharpness(rumble) + 0.4)
    }

    @Test
    fun theSlidersDoWhatTheySay() {
        val sound = SoundToHaptics.analyze(SoundClip("x", hits(0.0, 0.5, 1.0), rate))
        assertTrue(taps(SoundToHaptics.toPattern(sound, SoundFeel(taps = 0.0))).isEmpty())
        val onlyTaps = SoundToHaptics.toPattern(sound, SoundFeel(body = 0.0))
        assertTrue((onlyTaps.tracks.single() as HapticTrack).events.all { it is Transient })
        val soft = taps(SoundToHaptics.toPattern(sound, SoundFeel(strength = 0.3))).maxOf { it.intensity }
        val firm = taps(SoundToHaptics.toPattern(sound, SoundFeel(strength = 1.0))).maxOf { it.intensity }
        assertTrue(soft < firm)
        assertFailsWith<IllegalArgumentException> { SoundToHaptics.toPattern(sound, SoundFeel(taps = 0.0, body = 0.0)) }
    }

    @Test
    fun aLongBusySoundStaysWithinWhatTheAppCanSaveAndPlay() {
        val noise = Random(9)
        val busy = FloatArray(40 * rate) { i -> ((noise.nextFloat() - 0.5f) * (0.5 + 0.5 * sin(2 * PI * 7.3 * i / rate))).toFloat() }
        val sound = SoundToHaptics.analyze(SoundClip("Busy", busy, rate))
        assertTrue(sound.seconds <= SoundToHaptics.MAX_SECONDS + 0.01)
        val pattern = SoundToHaptics.toPattern(sound, SoundFeel(1.0, 1.0, 1.0))
        PatternSafety.validate(pattern)
        assertTrue(PatternSerialization.encode(pattern, pretty = false).length < PatternSafety.MAX_BYTES)
        assertEquals(pattern, PatternSerialization.decode(PatternSerialization.encode(pattern)))
    }

    @Test
    fun silenceAndTooShortSoundsAreRefusedInWords() {
        assertTrue(assertFailsWith<IllegalArgumentException> {
            SoundToHaptics.analyze(SoundClip("x", FloatArray(rate), rate))
        }.message!!.contains("silent"))
        assertTrue(assertFailsWith<IllegalArgumentException> {
            SoundToHaptics.analyze(SoundClip("x", FloatArray(100), rate))
        }.message!!.contains("short"))
    }

    @Test
    fun aSoundPlaysInTimeOnEveryKindOfMotor() {
        val pattern = SoundToHaptics.toPattern(SoundToHaptics.analyze(SoundClip("Loop", hits(0.0, 0.5, 1.0, 1.5), rate)))
        val renderer = DefaultPatternRenderer()
        val rich = renderer.scheduleHaptics(pattern, HapticCapabilities.LRA_FULL)
        val (timings, amplitudes) = AmplitudeTimeline.build(rich, 30)!!
        val end = (pattern.tracks.single() as HapticTrack).events.filterIsInstance<Continuous>().single().duration * 1000
        assertTrue(timings.sum() <= end + 60, "taps must not push the effect past its own length: ${timings.sum()} vs $end")
        // The motor is at its strongest just after each beat.
        for (beat in listOf(0, 500, 1000, 1500)) {
            var clock = 0L
            val at = timings.indices.first { clock += timings[it]; clock > beat + 15 }
            assertTrue(amplitudes[at] > 150, "beat at $beat ms has amplitude ${amplitudes[at]}")
        }
        // An on/off motor pulses with the beats instead of buzzing throughout.
        val basic = renderer.scheduleHaptics(pattern, HapticCapabilities.ERM_BASIC)
        assertTrue(basic.all { it is PlayOneShot })
        val onMs = AmplitudeTimeline.build(basic, 70)!!.let { (t, a) -> t.indices.filter { a[it] > 0 }.sumOf { t[it] } }
        assertTrue(onMs < end * 0.6, "on for $onMs of $end ms")
    }

    @Test
    fun overlappingCommandsKeepTheirOwnStartTimes() {
        val (timings, amplitudes) = AmplitudeTimeline.build(
            listOf(
                PlayWaveform(0.0, longArrayOf(100, 100), intArrayOf(80, 40)),
                PlayOneShot(0.05, 10, 200),
                PlayOneShot(0.30, 10, 200),
            ),
            minPulseMs = 20,
        )!!
        assertContentEquals(longArrayOf(50, 20, 30, 100, 100, 20), timings)
        assertContentEquals(intArrayOf(80, 200, 80, 40, 0, 200), amplitudes)
        assertEquals(null, AmplitudeTimeline.build(emptyList(), 20))
    }

    @Test
    fun generatedKotlinFollowsTheSoundsShape() {
        val pattern = SoundToHaptics.toPattern(
            SoundToHaptics.analyze(SoundClip("Swell", hits(0.0, 1.0), rate)), SoundFeel(taps = 0.0))
        val (_, amplitudes) = KotlinVibrationEffectExporter.buildAmplitudeTimeline(pattern.tracks.filterIsInstance<HapticTrack>())
        assertTrue(amplitudes.max() > 100)
        assertTrue(amplitudes.min() < 20, "the quiet part between the hits must stay quiet")
        assertTrue(KotlinVibrationEffectExporter.export(pattern).contains("createWaveform"))
    }

    @Test
    fun waveformFileFitsClackpadsImporter() {
        val long = SoundToHaptics.toPattern(SoundToHaptics.analyze(SoundClip("Loop", hits(0.0, 0.5, 1.0, 1.5), rate)))
        val held = HapticAudioPattern(name = "Held", tracks = listOf(HapticTrack("h", events = listOf(Continuous(0.0, 5.0, 0.5, 0.5)))))
        for (pattern in listOf(long, held) + BuiltInPatterns.ALL + StarterEffects.ALL) {
            val file = Json.parseToJsonElement(WaveformJsonExporter.export(pattern)).jsonObject
            val timings = file.getValue("timings").jsonArray.map { it.jsonPrimitive.long }
            val amplitudes = file.getValue("amplitudes").jsonArray.map { it.jsonPrimitive.int }
            assertEquals(pattern.name, file.getValue("name").jsonPrimitive.content)
            assertTrue(timings.size in 1..64, "${pattern.name}: ${timings.size} steps")
            assertEquals(timings.size, amplitudes.size)
            assertTrue(timings.all { it in 1..2000 } && amplitudes.all { it in 0..255 } && amplitudes.any { it > 0 })
        }
        assertEquals(5_000L, WaveformJsonExporter.steps(held).first.sum())
    }

    @Test
    fun appleExportKeepsLongCurvesWithinItsPointLimitAndComesBackTheSame() {
        val pattern = SoundToHaptics.toPattern(SoundToHaptics.analyze(SoundClip("Loop", hits(0.0, 0.3, 0.9, 1.5), rate)))
        val track = pattern.tracks.single() as HapticTrack
        val ahap = AhapExporter.export(pattern)
        val curves = Json.parseToJsonElement(ahap).jsonObject.getValue("Pattern").jsonArray.mapNotNull { it.jsonObject["ParameterCurve"] }
        assertTrue(curves.all { it.jsonObject.getValue("ParameterCurveControlPoints").jsonArray.size <= 16 })
        val back = AhapImporter.import(ahap).tracks.single() as HapticTrack
        for (parameter in listOf(CurveParam.HAPTIC_INTENSITY, CurveParam.HAPTIC_SHARPNESS)) {
            val sent = track.curves.single { it.parameter == parameter }.points
            val got = back.curves.single { it.parameter == parameter }.points
            assertEquals(sent.size, got.size)
            sent.zip(got).forEach { (s, g) ->
                assertEquals(s.time, g.time, 0.002)
                assertEquals(s.value, g.value, 0.002)
            }
        }
    }

    @Test
    fun everySampleLayoutDecodesToTheSameSignal() {
        val i16 = byteArrayOf(0x00, 0x40, 0x00, 0xC0.toByte()) // 0.5, -0.5
        assertContentEquals(floatArrayOf(0.5f, -0.5f), PcmDecoder.toMono(i16, PcmEncoding.INT16, 1))
        assertContentEquals(floatArrayOf(0f), PcmDecoder.toMono(i16, PcmEncoding.INT16, 2))
        assertContentEquals(floatArrayOf(0.5f, -0.5f), PcmDecoder.toMono(byteArrayOf(0xC0.toByte(), 0x40), PcmEncoding.UINT8, 1))
        assertContentEquals(floatArrayOf(0.5f, -0.5f),
            PcmDecoder.toMono(byteArrayOf(0, 0, 0x40, 0, 0, 0xC0.toByte()), PcmEncoding.INT24, 1))
        assertContentEquals(floatArrayOf(0.5f, -0.5f),
            PcmDecoder.toMono(byteArrayOf(0, 0, 0, 0x40, 0, 0, 0, 0xC0.toByte()), PcmEncoding.INT32, 1))
        val bits = (-0.5f).toRawBits()
        assertContentEquals(floatArrayOf(-0.5f),
            PcmDecoder.toMono(ByteArray(4) { (bits shr (8 * it)).toByte() }, PcmEncoding.FLOAT32, 1))
    }
}
