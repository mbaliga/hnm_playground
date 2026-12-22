package dev.hnm.workbench.core.playback

import dev.hnm.workbench.core.ir.HapticAudioPattern
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The seam that lets the shared workbench UI trigger real playback without depending on any platform.
 *
 * The editor (commonMain Compose) holds a [PatternPlayer] and calls [play] when the user taps Play.
 * Desktop passes [None] (no actuator to feel anyway — it's a visual editor there); Android passes an
 * implementation wired to the real `Vibrator` + `AudioTrack`, so the same workbench both *designs* and
 * *feels* a pattern on the device.
 */
fun interface PatternPlayer {
    fun play(pattern: HapticAudioPattern)
    fun stop() {}

    /** Play [pattern] with a recording under it in place of its own sound. Hosts without audio ignore it. */
    fun playWith(pattern: HapticAudioPattern, recording: FloatArray, sampleRate: Int) = play(pattern)
    val status: StateFlow<PlaybackStatus> get() = idleStatus

    companion object {
        private val idleStatus = MutableStateFlow(PlaybackStatus())
        /** A no-op player for hosts without an actuator (e.g. the desktop window). */
        val None: PatternPlayer = PatternPlayer { }
    }
}

/** Dispatch state; never a claim that motor onset was physically measured. */
data class PlaybackStatus(
    val active: Boolean = false,
    val message: String = "Ready",
    /** What is playing from this moment on, for hosts that say so; a screen can follow it. */
    val playing: HapticAudioPattern? = null,
    /** Counts plays, so that the same effect played twice reads as two events. */
    val run: Long = 0,
)

/** A motor that follows a finger. Only hosts that can change a running vibration offer one. */
interface LiveFeel {
    fun begin(strength: Double, sharpness: Double)
    fun move(strength: Double, sharpness: Double)
    fun end()
}
