package dev.hnm.workbench.core.dsp

import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.playback.readAll

/** Haptics for a device with no motor: the low hum a motor makes, under the effect's own sound. */
object AudibleHaptics {
    fun mix(pattern: HapticAudioPattern, sound: FloatArray, sampleRate: Int): FloatArray {
        val hum = DefaultPatternRenderer().renderHapticWaveform(pattern, sampleRate).readAll()
        return FloatArray(maxOf(sound.size, hum.size)) {
            ((sound.getOrElse(it) { 0f }) * 0.8f + (hum.getOrElse(it) { 0f }) * 0.5f).coerceIn(-1f, 1f)
        }
    }
}
