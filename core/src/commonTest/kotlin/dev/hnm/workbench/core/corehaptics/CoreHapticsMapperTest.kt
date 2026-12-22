package dev.hnm.workbench.core.corehaptics

import dev.hnm.workbench.core.design.SoundClip
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.dsp.EnvelopeShaper
import dev.hnm.workbench.core.export.AhapExporter
import dev.hnm.workbench.core.export.AhapImporter
import dev.hnm.workbench.core.ir.*
import dev.hnm.workbench.core.library.BuiltInPatterns
import dev.hnm.workbench.core.library.StarterEffects
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoreHapticsMapperTest {
    private fun haptics(vararg events: HapticEvent, curves: List<ParameterCurve> = emptyList(), id: String = "h") =
        HapticAudioPattern(name = "Test", tracks = listOf(HapticTrack(id, events = events.toList(), curves = curves)))

    private fun curve(parameter: CurveParam, vararg points: Pair<Double, Double>, interpolation: Interpolation = Interpolation.LINEAR) =
        ParameterCurve(parameter, points.map { ControlPoint(it.first, it.second) }, interpolation)

    @Test
    fun aTapKeepsItsTimeStrengthAndSharpness() {
        val plan = CoreHapticsMapper.plan(haptics(Transient(0.2, 0.8, 0.3)))
        assertEquals(listOf(HapticLayer(listOf(HapticNote(0.2, null, 0.8, 0.3)))), plan.layers)
    }

    @Test
    fun aFlatBuzzNeedsNoCurves() {
        val layer = CoreHapticsMapper.plan(haptics(Continuous(0.1, 0.5, 0.7, 0.4))).layers.single()
        assertEquals(HapticNote(0.1, 0.5, 0.7, 0.4), layer.notes.single())
        assertTrue(layer.controls.isEmpty())
    }

    @Test
    fun anEnvelopeBecomesACurveThatFollowsIt() {
        val envelope = Envelope(attack = 0.05, decay = 0.1, sustain = 0.4, release = 0.2)
        val layer = CoreHapticsMapper.plan(haptics(Continuous(0.3, 0.4, 0.9, 0.5, envelope))).layers.single()
        assertEquals(0.6, layer.notes.single().duration!!, 1e-9, "the release is part of the event")
        val shaper = EnvelopeShaper(envelope, 0.4)
        for (ms in 0 until 600 step 7) {
            val t = ms / 1000.0
            assertEquals(shaper.gainAt(t), layer.controls.valueAt(ControlKind.INTENSITY, 0.3 + t), 0.02, "at $ms ms")
        }
    }

    @Test
    fun aCurveAndAnEnvelopeAreMultiplied() {
        val fade = curve(CurveParam.HAPTIC_INTENSITY, 0.0 to 1.0, 1.0 to 0.0)
        val layer = CoreHapticsMapper.plan(haptics(Continuous(0.0, 1.0, 1.0, 0.5, Envelope(attack = 0.5)), curves = listOf(fade))).layers.single()
        assertEquals(0.5 * 0.75, layer.controls.valueAt(ControlKind.INTENSITY, 0.25), 0.02)
        assertEquals(0.25, layer.controls.valueAt(ControlKind.INTENSITY, 0.75), 0.02)
    }

    @Test
    fun sharpnessIsAnOffsetFromTheEvent() {
        val rise = curve(CurveParam.HAPTIC_SHARPNESS, 0.0 to 0.1, 1.0 to 0.9)
        val layer = CoreHapticsMapper.plan(haptics(Continuous(0.0, 1.0, 1.0, 0.5), curves = listOf(rise))).layers.single()
        assertEquals(-0.4, layer.controls.valueAt(ControlKind.SHARPNESS, 0.0), 1e-6)
        assertEquals(0.4, layer.controls.valueAt(ControlKind.SHARPNESS, 1.0), 1e-6)
    }

    @Test
    fun aBuzzesCurveNeverReachesTheTapsOnIt() {
        val fade = curve(CurveParam.HAPTIC_INTENSITY, 0.0 to 0.2, 1.0 to 0.1)
        val plan = CoreHapticsMapper.plan(haptics(Continuous(0.0, 1.0, 1.0, 0.5), Transient(0.5, 0.9, 0.9), curves = listOf(fade)))
        assertEquals(2, plan.layers.size)
        assertTrue(plan.layers[0].notes.single().duration == null && plan.layers[0].controls.isEmpty())
    }

    @Test
    fun aFlatBuzzAfterAShapedOneStartsAtFullLevel() {
        val layer = CoreHapticsMapper.plan(
            haptics(Continuous(0.0, 0.2, 1.0, 0.5, Envelope(release = 0.1)), Continuous(0.5, 0.2, 0.8, 0.5)),
        ).layers.single()
        assertEquals(0.0, layer.controls.valueAt(ControlKind.INTENSITY, 0.31), 0.02)
        assertEquals(1.0, layer.controls.valueAt(ControlKind.INTENSITY, 0.5), 1e-9)
    }

    @Test
    fun overlappingBuzzesGetLayersOfTheirOwn() {
        val plan = CoreHapticsMapper.plan(haptics(Continuous(0.0, 1.0, 0.5, 0.2), Continuous(0.5, 1.0, 0.5, 0.8), Continuous(1.2, 0.2, 0.5, 0.5)))
        assertEquals(listOf(2, 1), plan.layers.map { it.notes.size })
        for (layer in plan.layers) assertTrue(layer.notes.zipWithNext().all { (a, b) -> a.end <= b.time })
    }

    @Test
    fun aStepCurveJumpsAndASmoothOneDoesNot() {
        val points = arrayOf(0.0 to 0.2, 0.5 to 1.0, 1.0 to 0.2)
        fun level(interpolation: Interpolation, at: Double) = CoreHapticsMapper.plan(
            haptics(Continuous(0.0, 1.0, 1.0, 0.5), curves = listOf(curve(CurveParam.HAPTIC_INTENSITY, *points, interpolation = interpolation))),
        ).layers.single().controls.valueAt(ControlKind.INTENSITY, at)
        assertEquals(0.2, level(Interpolation.STEP, 0.49), 0.02)
        assertEquals(1.0, level(Interpolation.STEP, 0.51), 0.02)
        assertTrue(level(Interpolation.SMOOTH, 0.25) in 0.5..0.8)
    }

    @Test
    fun mutedTracksAndSilentEventsPlayNothing() {
        val muted = HapticAudioPattern(name = "M", tracks = listOf(HapticTrack("h", muted = true, events = listOf(Transient(0.0, 1.0, 1.0)))))
        assertTrue(CoreHapticsMapper.plan(muted).isEmpty)
        assertTrue(CoreHapticsMapper.plan(haptics(Transient(0.0, 0.0, 1.0), Continuous(0.0, 1.0, 0.0, 0.5))).isEmpty)
        assertEquals(0.0, CoreHapticsMapper.plan(muted).seconds)
    }

    @Test
    fun soundThatDrivesTheMotorIsFelt() {
        val pattern = HapticAudioPattern(
            name = "Driven",
            tracks = listOf(
                AudioTrack("a", events = listOf(OscEvent(0.0, 0.2, Waveform.SINE, 200.0, 0.9), OscEvent(0.6, 0.2, Waveform.SINE, 200.0, 0.9))),
                HapticTrack("h"),
            ),
            couplings = listOf(Coupling("c", CouplingMode.AUDIO_DRIVES_HAPTICS, "a", "h")),
        )
        val controls = CoreHapticsMapper.plan(pattern).layers.single().controls
        assertTrue(controls.valueAt(ControlKind.INTENSITY, 0.1) > 0.4)
        assertTrue(controls.valueAt(ControlKind.INTENSITY, 0.5) < 0.1)
        assertTrue(controls.valueAt(ControlKind.INTENSITY, 0.7) > 0.4)
    }

    @Test
    fun everyEffectInTheAppStaysWithinWhatCoreHapticsAccepts() {
        val patterns = BuiltInPatterns.ALL + StarterEffects.ALL + PrimitiveType.entries.map { haptics(Primitive(0.0, it, 0.7)) } + fromSound()
        for (pattern in patterns) {
            val plan = CoreHapticsMapper.plan(pattern)
            for (layer in plan.layers) {
                assertTrue(layer.notes.isNotEmpty(), pattern.name)
                assertTrue(layer.notes.all { it.intensity in 0.0..1.0 && it.sharpness in 0.0..1.0 && it.time >= 0 && (it.duration ?: 1.0) in 0.0001..31.0 }, pattern.name)
                for (control in layer.controls) {
                    assertTrue(control.points.size in 1..HapticControl.MAX_POINTS, "${pattern.name}: ${control.points.size} points")
                    assertTrue(control.points.first().time >= 0.0 && control.points.zipWithNext().all { (a, b) -> b.time > a.time }, pattern.name)
                    val allowed = if (control.kind == ControlKind.INTENSITY) 0.0..1.0 else -1.0..1.0
                    assertTrue(control.points.all { it.value in allowed }, pattern.name)
                }
            }
        }
    }

    // ----- .ahap files ------------------------------------------------------

    @Test
    fun anExportedFileFeelsLikeThePreview() {
        // One pattern holds everything, so taps on a shaped buzz are raised by what its curve takes away.
        val dip = curve(CurveParam.HAPTIC_INTENSITY, 0.0 to 0.5, 1.0 to 0.5)
        val pattern = haptics(Continuous(0.0, 1.0, 1.0, 0.5), Transient(0.5, 0.4, 0.9), Transient(1.5, 0.6, 0.2), curves = listOf(dip))
        val file = AhapExporter.onePattern(CoreHapticsMapper.plan(pattern))
        fun felt(time: Double) = file.notes.single { it.time == time && it.duration == null }.let {
            it.intensity * file.controls.valueAt(ControlKind.INTENSITY, time) to it.sharpness + file.controls.valueAt(ControlKind.SHARPNESS, time)
        }
        assertEquals(0.4, felt(0.5).first, 1e-6)
        assertEquals(0.6, felt(1.5).first, 1e-6, "after the buzz, its curve is over")
        assertEquals(0.2, felt(1.5).second, 1e-6)

        val back = AhapImporter.import(AhapExporter.export(pattern)).tracks.single() as HapticTrack
        assertEquals(listOf(0.4, 0.6), back.events.filterIsInstance<Transient>().map { kotlin.math.round(it.intensity * 1000) / 1000 })
    }

    @Test
    fun fadesSurviveTheTripThroughAFile() {
        val pattern = haptics(Continuous(0.0, 0.4, 0.8, 0.5, Envelope(attack = 0.1, release = 0.3)), Continuous(1.0, 0.3, 0.6, 0.9))
        val there = CoreHapticsMapper.plan(pattern)
        val back = CoreHapticsMapper.plan(AhapImporter.import(AhapExporter.export(pattern)))
        val a = HapticTrace(there, 260)
        val b = HapticTrace(back, 260, a.seconds)
        for (i in 0 until 260) {
            assertEquals(a.level[i], b.level[i], 0.03f, "level at step $i")
            if (a.level[i] > 0.05f) assertEquals(a.sharpness[i], b.sharpness[i], 0.03f, "sharpness at step $i")
        }
    }

    @Test
    fun aCurveThatStartsLateLeavesTheBeginningAlone() {
        val ahap = """{ "Version": 1, "Pattern": [
          { "Event": { "Time": 0, "EventType": "HapticContinuous", "EventDuration": 1.0, "EventParameters": [
             { "ParameterID": "HapticIntensity", "ParameterValue": 0.8 }, { "ParameterID": "HapticSharpness", "ParameterValue": 0.5 } ] } },
          { "Event": { "Time": 0.8, "EventType": "HapticTransient", "EventParameters": [ { "ParameterID": "HapticIntensity", "ParameterValue": 1.0 } ] } },
          { "ParameterCurve": { "ParameterID": "HapticIntensityControl", "Time": 0.5, "ParameterCurveControlPoints": [
             { "Time": 0, "ParameterValue": 0.25 } ] } } ] }"""
        val pattern = AhapImporter.import(ahap)
        val trace = HapticTrace(CoreHapticsMapper.plan(pattern), 100)
        assertEquals(0.8f, trace.level[20], 0.02f)
        assertEquals(0.2f, trace.level[70], 0.02f)
        assertEquals(0.25, trace.taps.single().intensity, 1e-6, "the curve lowers the tap too, as it would on an iPhone")
    }

    @Test
    fun anAhapFileImportsLikeAnyOther() {
        val bytes = AhapExporter.export(haptics(Transient(0.0, 1.0, 1.0)).copy(name = "")).replace("\"Project\": \"\"", "\"Tool\": \"x\"").encodeToByteArray()
        val effect = dev.hnm.workbench.core.companion.WorkspaceFiles.decode(bytes, "door").single()
        assertEquals("door", effect.name)
        assertEquals("ahap", effect.metadata["imported"])
        val empty = """{ "Version": 1, "Pattern": [] }""".encodeToByteArray()
        assertTrue(runCatching { dev.hnm.workbench.core.companion.WorkspaceFiles.decode(empty) }.exceptionOrNull()!!.message!!.contains("no haptics"))
    }

    // ----- the picture ------------------------------------------------------

    @Test
    fun thePictureFollowsTheEffect() {
        val trace = HapticTrace(CoreHapticsMapper.plan(haptics(Transient(0.0, 0.9, 0.5), Continuous(0.5, 0.5, 0.6, 0.3))), 100)
        assertEquals(1.0, trace.seconds, 1e-9)
        assertEquals(0f, trace.level[20])
        assertEquals(0.6f, trace.level[75], 1e-6f)
        assertEquals(0.9f, trace.strengthAt(0.0), 1e-6f)
        assertTrue(trace.strengthAt(0.06) in 0.4f..0.5f)
        assertEquals(0f, trace.strengthAt(0.3))
        assertEquals(0f, trace.strengthAt(2.0))
        val nothing = HapticTrace(CoreHapticsPlan(emptyList()), 10)
        assertEquals(0f, nothing.strengthAt(0.0))
        assertNull(nothing.taps.firstOrNull())
    }

    private fun fromSound(): HapticAudioPattern {
        val rate = 22_050
        val samples = FloatArray(rate * 6) { i ->
            val t = i.toDouble() / rate
            val beat = t % 0.5
            (exp(-beat * 9) * sin(2 * PI * 180 * t) * 0.8 + 0.1 * sin(2 * PI * 2_000 * t) * abs(sin(t))).toFloat()
        }
        return SoundToHaptics.toPattern(SoundToHaptics.analyze(SoundClip("Loop", samples, rate)))
    }
}
