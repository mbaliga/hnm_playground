package dev.hnm.workbench.core.export

import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.CurveParam
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.ParameterCurve
import dev.hnm.workbench.core.ir.Primitive
import dev.hnm.workbench.core.ir.PrimitiveType
import dev.hnm.workbench.core.ir.Transient
import kotlin.math.roundToLong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Exports the haptic tracks of a pattern to Apple's AHAP JSON (§5c). The IR was modelled on Core
 * Haptics so this mapping is direct. Primitives have no AHAP equivalent, so they are decomposed into
 * their transient/continuous form on export (surfaced via [decomposedPrimitiveCount] for the UI note).
 */
object AhapExporter {

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private val json = Json { prettyPrint = true; prettyPrintIndent = "  " }

    /** Number of IR primitives that had to be decomposed (no native AHAP equivalent). */
    fun decomposedPrimitiveCount(pattern: HapticAudioPattern): Int =
        pattern.tracks.filterIsInstance<HapticTrack>().sumOf { t -> t.events.count { it is Primitive } }

    fun export(pattern: HapticAudioPattern): String {
        val patternArray = buildJsonArray {
            for (track in pattern.tracks.filterIsInstance<HapticTrack>()) {
                if (track.muted) continue
                for (event in track.events) {
                    when (event) {
                        is Transient -> add(transientEvent(event.time, event.intensity, event.sharpness))
                        is Continuous -> add(continuousEvent(event))
                        is Primitive -> decomposePrimitive(event).forEach { add(it) }
                    }
                }
                val sharpness = AhapSharpness.base(track.events)
                for (curve in track.curves) {
                    parameterCurves(curve, sharpness).forEach { add(it) }
                }
            }
        }

        val root = buildJsonObject {
            put("Version", 1.0)
            if (pattern.metadata.isNotEmpty() || pattern.name.isNotEmpty()) {
                putJsonObject("Metadata") { put("Project", pattern.name) }
            }
            put("Pattern", patternArray)
        }
        return json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), root)
    }

    private fun transientEvent(time: Double, intensity: Double, sharpness: Double) = buildJsonObject {
        putJsonObject("Event") {
            put("Time", time)
            put("EventType", "HapticTransient")
            putJsonArray("EventParameters") {
                addParam("HapticIntensity", intensity)
                addParam("HapticSharpness", sharpness)
            }
        }
    }

    private fun continuousEvent(e: Continuous) = buildJsonObject {
        putJsonObject("Event") {
            put("Time", e.time)
            put("EventType", "HapticContinuous")
            put("EventDuration", e.duration)
            putJsonArray("EventParameters") {
                addParam("HapticIntensity", e.intensity)
                addParam("HapticSharpness", e.sharpness)
            }
        }
    }

    /** Primitives have no AHAP equivalent -> decompose into transient/continuous form. */
    private fun decomposePrimitive(p: Primitive): List<kotlinx.serialization.json.JsonObject> = when (p.type) {
        PrimitiveType.QUICK_RISE, PrimitiveType.SLOW_RISE, PrimitiveType.QUICK_FALL, PrimitiveType.SPIN -> {
            val dur = if (p.type == PrimitiveType.SLOW_RISE) 0.30 else 0.15
            val sharp = primitiveSharpness(p.type)
            listOf(
                buildJsonObject {
                    putJsonObject("Event") {
                        put("Time", p.time)
                        put("EventType", "HapticContinuous")
                        put("EventDuration", dur)
                        putJsonArray("EventParameters") {
                            addParam("HapticIntensity", p.scale)
                            addParam("HapticSharpness", sharp)
                        }
                    }
                },
            )
        }
        else -> listOf(transientEvent(p.time, p.scale, primitiveSharpness(p.type)))
    }

    private fun primitiveSharpness(type: PrimitiveType): Double = when (type) {
        PrimitiveType.TICK -> 0.95
        PrimitiveType.LOW_TICK -> 0.6
        PrimitiveType.CLICK -> 0.5
        PrimitiveType.THUD -> 0.15
        else -> 0.5
    }

    /** Core Haptics accepts at most 16 control points per curve, so longer ones become several in a row. */
    private fun parameterCurves(curve: ParameterCurve, sharpness: Double): List<kotlinx.serialization.json.JsonObject> {
        val controlId = when (curve.parameter) {
            CurveParam.HAPTIC_INTENSITY -> "HapticIntensityControl"
            CurveParam.HAPTIC_SHARPNESS -> "HapticSharpnessControl"
            else -> return emptyList() // audio curves have no AHAP representation
        }
        // Neighbouring segments share their boundary point, so the line stays continuous.
        val segments = if (curve.points.size <= MAX_CURVE_POINTS) listOf(curve.points).filter { it.isNotEmpty() }
            else curve.points.windowed(MAX_CURVE_POINTS, MAX_CURVE_POINTS - 1, partialWindows = true).filter { it.size > 1 }
        return segments.map { points ->
            buildJsonObject {
                putJsonObject("ParameterCurve") {
                    put("ParameterID", controlId)
                    val start = points.first().time
                    put("Time", start)
                    putJsonArray("ParameterCurveControlPoints") {
                        for (pt in points) {
                            addJsonObject {
                                // Relative to the curve's own Time, as the format defines it.
                                put("Time", ((pt.time - start) * 1_000_000).roundToLong() / 1_000_000.0)
                                val value = if (curve.parameter == CurveParam.HAPTIC_SHARPNESS) pt.value - sharpness else pt.value
                                put("ParameterValue", (value * 1_000_000).roundToLong() / 1_000_000.0)
                            }
                        }
                    }
                }
            }
        }
    }

    private const val MAX_CURVE_POINTS = 16

    private fun kotlinx.serialization.json.JsonArrayBuilder.addParam(id: String, value: Double) {
        addJsonObject {
            put("ParameterID", id)
            put("ParameterValue", value)
        }
    }
}

/**
 * AHAP's sharpness control is an offset added to each event's own sharpness, while the IR's curve is the
 * sharpness itself. Both directions translate around the track's average continuous sharpness.
 */
internal object AhapSharpness {
    fun base(events: List<dev.hnm.workbench.core.ir.HapticEvent>): Double =
        events.filterIsInstance<Continuous>().map { it.sharpness }.ifEmpty { listOf(0.0) }.average()
}
