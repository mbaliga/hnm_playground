@file:OptIn(ExperimentalForeignApi::class)

package dev.hnm.workbench.ui.ios

import dev.hnm.workbench.core.corehaptics.CoreHapticsPlan
import dev.hnm.workbench.core.corehaptics.HapticEngine
import dev.hnm.workbench.core.export.WavExporter
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionMixWithOthers
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionMediaServicesWereResetNotification
import platform.AVFAudio.setActive
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber

/** Sound plays with the silent switch on, as in any audio tool, and never stops someone's music. */
internal fun prepareAudioSession() {
    runCatching {
        cocoa {
            AVAudioSession.sharedInstance()
                .setCategory(AVAudioSessionCategoryPlayback, withOptions = AVAudioSessionCategoryOptionMixWithOthers, error = it)
        }
    }
}

/** An iPad has no motor: `core` turns the haptics into a hum and this plays it. */
internal class SpeakerEngine(onEnded: (HapticEngine.Ended) -> Unit) : HapticEngine {
    override val hasHaptics = false
    private var player: AVAudioPlayer? = null

    init {
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(AVAudioSessionInterruptionNotification, null, null) { note ->
            val type = (note?.userInfo?.get(AVAudioSessionInterruptionTypeKey) as? NSNumber)?.unsignedIntegerValue
            if (type == AVAudioSessionInterruptionTypeBegan) onMain { onEnded(HapticEngine.Ended.INTERRUPTED) }
        }
        center.addObserverForName(AVAudioSessionMediaServicesWereResetNotification, null, null) {
            onMain { player = null; onEnded(HapticEngine.Ended.RESET) }
        }
    }

    override fun start() {
        prepareAudioSession()
        cocoa { AVAudioSession.sharedInstance().setActive(true, error = it) }
    }

    override fun play(plan: CoreHapticsPlan, sound: FloatArray, sampleRate: Int) {
        stop()
        if (sound.isEmpty()) return
        val made = cocoa { AVAudioPlayer(data = WavExporter.encode(sound, sampleRate, 16).toNSData(), error = it) }
        player = made
        check(made.play()) { "no sound output found" }
    }

    override fun stop() {
        player?.stop()
        player = null
    }
}
