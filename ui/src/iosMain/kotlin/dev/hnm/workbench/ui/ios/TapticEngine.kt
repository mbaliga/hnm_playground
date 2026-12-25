@file:OptIn(ExperimentalForeignApi::class)

package dev.hnm.workbench.ui.ios

import dev.hnm.workbench.core.corehaptics.CoreHapticsPlan
import dev.hnm.workbench.core.corehaptics.HapticEngine
import dev.hnm.workbench.core.corehaptics.HapticLayer
import dev.hnm.workbench.core.corehaptics.HapticNote
import dev.hnm.workbench.core.design.TouchRecorder
import dev.hnm.workbench.core.export.WavExporter
import dev.hnm.workbench.core.playback.LiveFeel
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.AVAudioSession
import platform.CoreHaptics.CHHapticDynamicParameter
import platform.CoreHaptics.CHHapticDynamicParameterIDHapticIntensityControl
import platform.CoreHaptics.CHHapticDynamicParameterIDHapticSharpnessControl
import platform.CoreHaptics.CHHapticEngine
import platform.CoreHaptics.CHHapticEngineStoppedReason
import platform.CoreHaptics.CHHapticEngineStoppedReasonApplicationSuspended
import platform.CoreHaptics.CHHapticEngineStoppedReasonAudioSessionInterrupt
import platform.CoreHaptics.CHHapticEngineStoppedReasonIdleTimeout
import platform.CoreHaptics.CHHapticEvent
import platform.CoreHaptics.CHHapticPattern
import platform.CoreHaptics.CHHapticPatternPlayerProtocol
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.writeToURL

// Core Haptics only names these two classes ahead of time, so its bindings have their own types for them.
private fun AVAudioSession.forCoreHaptics() = this as objcnames.classes.AVAudioSession
internal fun NSURL.forCoreHaptics() = this as objcnames.classes.NSURL

/**
 * The iPhone's Taptic Engine. Sound goes through the same engine as the haptics and starts on the same clock,
 * so the two cannot drift apart.
 */
internal class TapticEngine(private val onEnded: (HapticEngine.Ended) -> Unit) : HapticEngine {
    override val hasHaptics = true
    private var engine: CHHapticEngine? = null
    private val players = mutableListOf<CHHapticPatternPlayerProtocol>()
    private var soundId: ULong? = null
    private var soundFile: NSURL? = null
    private var finger: CHHapticPatternPlayerProtocol? = null

    override fun start() {
        val current = engine ?: create().also { engine = it }
        cocoa { current.startAndReturnError(it) }
    }

    private fun create(): CHHapticEngine {
        prepareAudioSession()
        val made = cocoa { CHHapticEngine(audioSession = AVAudioSession.sharedInstance().forCoreHaptics(), error = it) }
        made.autoShutdownEnabled = true // Powers down by itself between effects; onEnded(IDLE) says so.
        // Both arrive on a thread of the framework's own. An engine that was already replaced has no say.
        made.stoppedHandler = { reason -> onMain { if (engine === made) ended(reason) } }
        made.resetHandler = { onMain { if (engine === made) { forget(); onEnded(HapticEngine.Ended.RESET) } } }
        return made
    }

    private fun ended(reason: CHHapticEngineStoppedReason) = when (reason) {
        CHHapticEngineStoppedReasonAudioSessionInterrupt -> onEnded(HapticEngine.Ended.INTERRUPTED)
        CHHapticEngineStoppedReasonIdleTimeout, CHHapticEngineStoppedReasonApplicationSuspended -> onEnded(HapticEngine.Ended.IDLE)
        else -> { forget(); onEnded(HapticEngine.Ended.RESET) }
    }

    /** A reset or a system error invalidates the engine's players and sounds: start over with a new one. */
    private fun forget() {
        engine = null
        players.clear()
        finger = null
        soundId = null
        deleteSound()
    }

    override fun play(plan: CoreHapticsPlan, sound: FloatArray, sampleRate: Int) {
        val engine = checkNotNull(engine) { "the engine is not running" }
        stop()
        plan.layers.mapTo(players) { layer -> player(engine, layer.toCHHapticPattern()) }
        if (sound.isNotEmpty()) players += player(engine, soundPattern(engine, sound, sampleRate))
        // One moment just ahead for all of them, rather than one after the other.
        val at = engine.currentTime + LEAD_SECONDS
        for (player in players) cocoa { player.startAtTime(at, it) }
    }

    private fun player(engine: CHHapticEngine, pattern: CHHapticPattern): CHHapticPatternPlayerProtocol =
        checkNotNull(cocoa { engine.createPlayerWithPattern(pattern, it) }) { "the effect could not be loaded" }

    private fun soundPattern(engine: CHHapticEngine, sound: FloatArray, sampleRate: Int): CHHapticPattern {
        val file = NSURL.fileURLWithPath(NSTemporaryDirectory() + "hafx-${NSUUID().UUIDString}.wav")
        check(WavExporter.encode(sound, sampleRate, 16).toNSData().writeToURL(file, atomically = false)) { "no room for the sound" }
        soundFile = file
        val id = cocoa { engine.registerAudioResource(file.forCoreHaptics(), emptyMap<Any?, Any?>(), it) }
        soundId = id
        return cocoa {
            CHHapticPattern(events = listOf(CHHapticEvent(audioResourceID = id, parameters = emptyList<Any>(), relativeTime = 0.0)),
                parameters = emptyList<Any>(), error = it)
        }
    }

    override fun stop() {
        for (player in players) runCatching { cocoa { player.stopAtTime(0.0, it) } }
        players.clear()
        soundId?.let { id -> engine?.let { e -> runCatching { cocoa { e.unregisterAudioResource(id, it) } } } }
        soundId = null
        deleteSound()
    }

    private fun deleteSound() {
        soundFile?.let { NSFileManager.defaultManager.removeItemAtURL(it, null) }
        soundFile = null
    }

    /** A long, plain buzz whose level and sharpness follow the finger. [power] starts the engine if it sleeps. */
    fun live(power: () -> Unit) = object : LiveFeel {
        override fun begin(strength: Double, sharpness: Double) {
            runCatching {
                power()
                val running = engine ?: return
                val buzz = HapticLayer(listOf(HapticNote(0.0, TouchRecorder.MAX_SECONDS + 1, 1.0, MIDDLE)))
                val player = player(running, buzz.toCHHapticPattern())
                finger = player
                cocoa { player.startAtTime(0.0, it) }
                move(strength, sharpness)
            }
        }

        override fun move(strength: Double, sharpness: Double) {
            val player = finger ?: return
            runCatching {
                cocoa {
                    player.sendParameters(
                        listOf(
                            CHHapticDynamicParameter(CHHapticDynamicParameterIDHapticIntensityControl, strength.toFloat(), 0.0),
                            CHHapticDynamicParameter(CHHapticDynamicParameterIDHapticSharpnessControl, (sharpness - MIDDLE).toFloat(), 0.0),
                        ),
                        atTime = 0.0, error = it,
                    )
                }
            }
        }

        override fun end() {
            finger?.let { player -> runCatching { cocoa { player.stopAtTime(0.0, it) } } }
            finger = null
        }
    }

    private companion object {
        const val LEAD_SECONDS = 0.02
        const val MIDDLE = 0.5
    }
}
