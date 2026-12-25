@file:OptIn(ExperimentalForeignApi::class)

package dev.hnm.workbench.ui.ios

import dev.hnm.workbench.core.corehaptics.ControlKind
import dev.hnm.workbench.core.corehaptics.HapticControl
import dev.hnm.workbench.core.corehaptics.HapticLayer
import dev.hnm.workbench.core.corehaptics.HapticNote
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreHaptics.CHHapticDynamicParameterIDHapticIntensityControl
import platform.CoreHaptics.CHHapticDynamicParameterIDHapticSharpnessControl
import platform.CoreHaptics.CHHapticEvent
import platform.CoreHaptics.CHHapticEventParameter
import platform.CoreHaptics.CHHapticEventParameterIDHapticIntensity
import platform.CoreHaptics.CHHapticEventParameterIDHapticSharpness
import platform.CoreHaptics.CHHapticEventTypeHapticContinuous
import platform.CoreHaptics.CHHapticEventTypeHapticTransient
import platform.CoreHaptics.CHHapticParameterCurve
import platform.CoreHaptics.CHHapticParameterCurveControlPoint
import platform.CoreHaptics.CHHapticPattern

/** One layer of a plan as Apple's own object. Everything that decides how it feels is in `core`. */
internal fun HapticLayer.toCHHapticPattern(): CHHapticPattern = cocoa { error ->
    CHHapticPattern(events = notes.map { it.toEvent() }, parameterCurves = controls.map { it.toCurve() }, error = error)
}

private fun HapticNote.toEvent(): CHHapticEvent {
    val parameters = listOf(
        CHHapticEventParameter(parameterID = CHHapticEventParameterIDHapticIntensity, value = intensity.toFloat()),
        CHHapticEventParameter(parameterID = CHHapticEventParameterIDHapticSharpness, value = sharpness.toFloat()),
    )
    val length = duration
    return if (length == null) CHHapticEvent(CHHapticEventTypeHapticTransient, parameters, time)
        else CHHapticEvent(CHHapticEventTypeHapticContinuous, parameters, time, length)
}

private fun HapticControl.toCurve() = CHHapticParameterCurve(
    parameterID = when (kind) {
        ControlKind.INTENSITY -> CHHapticDynamicParameterIDHapticIntensityControl
        ControlKind.SHARPNESS -> CHHapticDynamicParameterIDHapticSharpnessControl
    },
    controlPoints = points.map { CHHapticParameterCurveControlPoint(relativeTime = it.time, value = it.value.toFloat()) },
    relativeTime = time,
)
