package dev.hnm.workbench.core.export

import dev.hnm.workbench.core.corehaptics.ControlKind
import dev.hnm.workbench.core.corehaptics.HapticControl
import dev.hnm.workbench.core.corehaptics.valueAt
import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.ControlPoint
import dev.hnm.workbench.core.ir.CurveParam
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticEvent
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.Interpolation
import dev.hnm.workbench.core.ir.ParameterCurve
import dev.hnm.workbench.core.ir.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Imports Apple AHAP JSON into the IR — the inverse of [AhapExporter]. This is the "borrow from the
 * ecosystem" path: there is a large body of existing `.ahap` content (game assets, sample packs, web
 * designers like Captain AHAP), and AHAP's schema is publicly documented, so ingesting it gives users a
 * head start instead of authoring from scratch.
 *
 * Mapping (Core Haptics → IR), per Apple's AHAP reference:
 *  - `HapticTransient`  → [Transient] (HapticIntensity → intensity, HapticSharpness → sharpness)
 *  - `HapticContinuous` → [Continuous] (+ EventDuration)
 *  - `ParameterCurve`(HapticIntensityControl/HapticSharpnessControl) → [ParameterCurve], and the level and
 *    sharpness of any tap it covers: in AHAP a curve acts on every event, in the IR only on the buzzes
 *  - Audio events (`AudioCustom`/`AudioContinuous`) are ignored — this importer covers the haptic track.
 * Unknown keys are tolerated; missing intensity/sharpness default to 1.0/0.5.
 */
object AhapImporter {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    class AhapParseException(message: String) : IllegalArgumentException(message)

    /** Parse AHAP text into a pattern. [name] names the resulting pattern (AHAP Metadata.Project wins if present). */
    fun import(text: String, name: String = "Imported AHAP"): HapticAudioPattern {
        val root = try {
            json.parseToJsonElement(text).jsonObject
        } catch (t: Throwable) {
            throw AhapParseException("Not valid AHAP JSON: ${t.message}")
        }

        val patternArray = root["Pattern"]?.jsonArray
            ?: throw AhapParseException("AHAP has no top-level \"Pattern\" array")

        val events = mutableListOf<HapticEvent>()
        val controls = mutableListOf<HapticControl>()

        for (element in patternArray) {
            val obj = element as? JsonObject ?: continue
            obj["Event"]?.jsonObject?.let { parseEvent(it)?.let(events::add) }
            obj["ParameterCurve"]?.jsonObject?.let { parseCurve(it)?.let(controls::add) }
        }

        controls.sortBy { it.time }
        val felt = events.sortedBy { it.time }.map { event ->
            if (event !is Transient) event else event.copy(
                intensity = (event.intensity * controls.valueAt(ControlKind.INTENSITY, event.time)).coerceIn(0.0, 1.0),
                sharpness = (event.sharpness + controls.valueAt(ControlKind.SHARPNESS, event.time)).coerceIn(0.0, 1.0),
            )
        }

        val projectName = root["Metadata"]?.jsonObject?.get("Project")?.jsonPrimitive?.contentOrNull() ?: name

        return HapticAudioPattern(
            name = projectName,
            tracks = listOf(
                HapticTrack(
                    id = "h1",
                    events = felt,
                    curves = joinCurves(controls, felt.filterIsInstance<Continuous>()),
                ),
            ),
            metadata = mapOf("imported" to "ahap"),
        )
    }

    /** Best-effort: returns null on malformed input instead of throwing (for batch import). */
    fun importOrNull(text: String, name: String = "Imported AHAP"): HapticAudioPattern? =
        runCatching { import(text, name) }.getOrNull()

    private fun parseEvent(event: JsonObject): HapticEvent? {
        val type = event["EventType"]?.jsonPrimitive?.contentOrNull() ?: return null
        val time = event["Time"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        val params = paramMap(event["EventParameters"]?.jsonArray)
        val intensity = (params["HapticIntensity"] ?: 1.0).coerceIn(0.0, 1.0)
        val sharpness = (params["HapticSharpness"] ?: 0.5).coerceIn(0.0, 1.0)
        return when (type) {
            "HapticTransient" -> Transient(time = time, intensity = intensity, sharpness = sharpness)
            "HapticContinuous" -> {
                val duration = event["EventDuration"]?.jsonPrimitive?.doubleOrNull ?: 0.1
                Continuous(time = time, duration = duration, intensity = intensity, sharpness = sharpness)
            }
            else -> null // AudioCustom / AudioContinuous etc. — not a haptic event
        }
    }

    /**
     * AHAP splits long curves into 16-point pieces and holds each one's last value; the IR has one curve per
     * parameter. Its sharpness curve is the sharpness itself, while AHAP's is an offset from the event's own.
     */
    private fun joinCurves(controls: List<HapticControl>, buzzes: List<Continuous>): List<ParameterCurve> =
        if (buzzes.isEmpty()) emptyList() else controls.groupBy { it.kind }.map { (kind, pieces) ->
            val points = mutableListOf<ControlPoint>()
            // Until the first curve starts, a buzz plays as written.
            if (buzzes.first().time < pieces.first().time - JOIN) points += ControlPoint(pieces.first().time - JOIN, kind.rest)
            for (piece in pieces) {
                val previous = points.lastOrNull()
                if (previous != null && piece.time - previous.time > JOIN) points += previous.copy(time = piece.time - JOIN)
                points += piece.points.map { ControlPoint(piece.time + it.time, it.value) }
            }
            val joined = points.filterIndexed { i, p -> i == 0 || p.value != points[i - 1].value || p.time - points[i - 1].time > JOIN }
            if (kind == ControlKind.INTENSITY) {
                ParameterCurve(CurveParam.HAPTIC_INTENSITY, joined.map { it.copy(value = it.value.coerceIn(0.0, 1.0)) }.ordered(), Interpolation.LINEAR)
            } else {
                fun own(time: Double) = (buzzes.lastOrNull { it.time <= time + JOIN } ?: buzzes.first()).sharpness
                ParameterCurve(CurveParam.HAPTIC_SHARPNESS, joined.map { it.copy(value = (it.value + own(it.time)).coerceIn(0.0, 1.0)) }.ordered(), Interpolation.LINEAR)
            }
        }

    private fun List<ControlPoint>.ordered() = map { it.copy(time = it.time.coerceAtLeast(0.0)) }.sortedBy { it.time }

    private const val JOIN = 0.0005

    private fun parseCurve(curve: JsonObject): HapticControl? {
        val id = curve["ParameterID"]?.jsonPrimitive?.contentOrNull()
        val kind = ControlKind.entries.firstOrNull { it.ahapId == id } ?: return null
        val points = curve["ParameterCurveControlPoints"]?.jsonArray.orEmptyArray().mapNotNull { cp ->
            val o = cp as? JsonObject ?: return@mapNotNull null
            val t = o["Time"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val v = o["ParameterValue"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            ControlPoint(time = t, value = v)
        }.sortedBy { it.time }
        if (points.isEmpty()) return null
        return HapticControl(kind, curve["Time"]?.jsonPrimitive?.doubleOrNull ?: 0.0, points)
    }

    private fun paramMap(array: JsonArray?): Map<String, Double> {
        val out = mutableMapOf<String, Double>()
        array.orEmptyArray().forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val id = o["ParameterID"]?.jsonPrimitive?.contentOrNull() ?: return@forEach
            val value = o["ParameterValue"]?.jsonPrimitive?.doubleOrNull ?: return@forEach
            out[id] = value
        }
        return out
    }

    private fun JsonArray?.orEmptyArray(): JsonArray = this ?: JsonArray(emptyList())

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNull(): String? =
        if (isString) content else content.ifEmpty { null }
}
