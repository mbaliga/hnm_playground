package dev.hnm.workbench.core.export

import dev.hnm.workbench.core.corehaptics.ControlKind
import dev.hnm.workbench.core.corehaptics.CoreHapticsMapper
import dev.hnm.workbench.core.corehaptics.CoreHapticsPlan
import dev.hnm.workbench.core.corehaptics.HapticControl
import dev.hnm.workbench.core.corehaptics.HapticLayer
import dev.hnm.workbench.core.corehaptics.HapticNote
import dev.hnm.workbench.core.corehaptics.valueAt
import dev.hnm.workbench.core.ir.ControlPoint
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.Primitive
import kotlin.math.roundToLong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Exports the haptic tracks of a pattern to Apple's AHAP JSON (§5c). It writes the same [CoreHapticsPlan]
 * the iPhone app plays, so the file feels like the preview.
 *
 * The app plays each layer as a pattern of its own; a file holds only one, whose curves act on every event.
 * So the longest shaped buzz keeps its curves, and whatever overlaps it is raised by as much as they would
 * lower it. That is exact until an event would have to exceed full strength.
 */
object AhapExporter {

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private val json = Json { prettyPrint = true; prettyPrintIndent = "  " }

    /** Number of IR primitives that had to be decomposed (no native AHAP equivalent). */
    fun decomposedPrimitiveCount(pattern: HapticAudioPattern): Int =
        pattern.tracks.filterIsInstance<HapticTrack>().sumOf { t -> t.events.count { it is Primitive } }

    fun export(pattern: HapticAudioPattern): String {
        val layer = onePattern(CoreHapticsMapper.plan(pattern))
        val root = buildJsonObject {
            put("Version", 1.0)
            if (pattern.metadata.isNotEmpty() || pattern.name.isNotEmpty()) {
                putJsonObject("Metadata") { put("Project", pattern.name) }
            }
            putJsonArray("Pattern") {
                layer.notes.forEach { add(event(it)) }
                layer.controls.forEach { add(curve(it)) }
            }
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    internal fun onePattern(plan: CoreHapticsPlan): HapticLayer {
        val shaped = plan.layers.filter { it.controls.isNotEmpty() }.maxByOrNull { l -> l.notes.sumOf { it.duration ?: 0.0 } }
            ?: return HapticLayer(plan.layers.flatMap { it.notes }.sortedBy { it.time })
        val others = plan.layers.filter { it !== shaped }.flatMap { it.notes }
        // The curves stop mattering where the buzz they shape ends, or they would mute what comes after it.
        val resets = shaped.notes.flatMapIndexed { i, note ->
            val next = shaped.notes.getOrNull(i + 1)?.time ?: Double.MAX_VALUE
            if (others.none { it.time >= note.end && it.time < next }) emptyList()
            else shaped.controls.map { it.kind }.distinct().map { HapticControl(it, note.end, listOf(ControlPoint(0.0, it.rest))) }
        }
        val controls = (shaped.controls + resets).sortedBy { it.time }
        val evened = others.map { note ->
            val level = controls.valueAt(ControlKind.INTENSITY, note.time)
            note.copy(
                intensity = if (level > 0.0) (note.intensity / level).coerceAtMost(1.0) else 1.0,
                sharpness = (note.sharpness - controls.valueAt(ControlKind.SHARPNESS, note.time)).coerceIn(0.0, 1.0),
            )
        }
        return HapticLayer((shaped.notes + evened).sortedBy { it.time }, controls.sortedBy { it.kind })
    }

    private fun event(note: HapticNote) = buildJsonObject {
        putJsonObject("Event") {
            put("Time", micro(note.time))
            put("EventType", if (note.duration == null) "HapticTransient" else "HapticContinuous")
            note.duration?.let { put("EventDuration", micro(it)) }
            putJsonArray("EventParameters") {
                addParam("HapticIntensity", note.intensity)
                addParam("HapticSharpness", note.sharpness)
            }
        }
    }

    private fun curve(control: HapticControl) = buildJsonObject {
        putJsonObject("ParameterCurve") {
            put("ParameterID", control.kind.ahapId)
            put("Time", micro(control.time))
            putJsonArray("ParameterCurveControlPoints") {
                for (point in control.points) addJsonObject {
                    // Relative to the curve's own Time, as the format defines it.
                    put("Time", point.time)
                    put("ParameterValue", point.value)
                }
            }
        }
    }

    private fun JsonArrayBuilder.addParam(id: String, value: Double) {
        addJsonObject {
            put("ParameterID", id)
            put("ParameterValue", micro(value))
        }
    }

    private fun micro(v: Double) = (v * 1_000_000).roundToLong() / 1_000_000.0
}
