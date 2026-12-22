package dev.hnm.workbench.core.corehaptics

import dev.hnm.workbench.core.companion.PatternSafety
import dev.hnm.workbench.core.companion.WristPatterns
import dev.hnm.workbench.core.dsp.AudibleHaptics
import dev.hnm.workbench.core.dsp.DefaultPatternRenderer
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.playback.PatternPlayer
import dev.hnm.workbench.core.playback.PlaybackStatus
import dev.hnm.workbench.core.playback.readAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The hardware side of [EnginePatternPlayer]. All calls and callbacks are on the main thread. */
interface HapticEngine {
    /** False where there is no motor (an iPad, a simulator); such an engine only plays sound. */
    val hasHaptics: Boolean

    /** Power up. Called again after every [Ended]; may throw. */
    fun start()

    /** Load everything, then begin haptics and [sound] at one moment. An empty array is silence. May throw. */
    fun play(plan: CoreHapticsPlan, sound: FloatArray, sampleRate: Int)

    /** Silence at once. The engine stays powered. */
    fun stop()

    /** The system took the engine away. */
    enum class Ended {
        /** Nothing played for a while, or the app went to the background. */
        IDLE,

        /** A call, an alarm or another app needs the sound. */
        INTERRUPTED,

        /** The system's audio or haptic service restarted; everything loaded is gone. */
        RESET,
    }
}

/** Plays one effect at a time on a [HapticEngine], and outlives everything the system does to that engine. */
class EnginePatternPlayer(
    private val engine: HapticEngine,
    private val scope: CoroutineScope,
    private val background: CoroutineDispatcher,
) : PatternPlayer {
    private val renderer = DefaultPatternRenderer()
    private var job: Job? = null

    /** The effect that is preparing or playing; 0 is none. A finished or replaced one must not touch the next. */
    private var session = 0L
    private var sessions = 0L
    private var powered = false
    private var replay: (() -> Unit)? = null
    private val mutableStatus = MutableStateFlow(PlaybackStatus())
    override val status = mutableStatus.asStateFlow()

    override fun play(pattern: HapticAudioPattern) = begin(pattern, null, RATE)

    override fun playWith(pattern: HapticAudioPattern, recording: FloatArray, sampleRate: Int) = begin(pattern, recording, sampleRate)

    /** Power up ahead of the first touch, so that it is not late. */
    fun prepare() { runCatching { power() } }

    private fun power() {
        if (powered) return
        engine.start()
        powered = true
    }

    private fun begin(pattern: HapticAudioPattern, recording: FloatArray?, sampleRate: Int, again: Boolean = false) {
        silence()
        replay = if (again) null else { { begin(pattern, recording, sampleRate, again = true) } }
        mutableStatus.value = PlaybackStatus(true, "Preparing ${pattern.name}")
        val mine = ++sessions
        session = mine
        job = scope.launch {
            val message = try {
                PatternSafety.validate(pattern)
                val (plan, sound) = withContext(background) {
                    val plan = CoreHapticsMapper.plan(pattern)
                    val own = recording ?: if (WristPatterns.hasSound(pattern)) renderer.renderAudio(pattern, sampleRate).readAll() else FloatArray(0)
                    // Without a motor the haptics are played as the low hum one makes.
                    plan to if (engine.hasHaptics) own else AudibleHaptics.mix(pattern, own, sampleRate)
                }
                ensureActive()
                power()
                engine.play(plan, sound, sampleRate)
                val seconds = maxOf(plan.seconds, sound.size / sampleRate.toDouble())
                mutableStatus.value = PlaybackStatus(true, "Playing ${pattern.name}", pattern, mine)
                delay((seconds * 1000).toLong() + TAIL_MS)
                "Ready"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                powered = false // Whatever failed, the next touch starts from a fresh engine.
                "Could not play: ${e.message ?: "the engine did not start"}"
            }
            if (session == mine) {
                session = 0
                engine.stop()
                mutableStatus.value = PlaybackStatus(false, message)
            }
        }
    }

    /** The host reports what the system did to the engine. */
    fun onEnded(ended: HapticEngine.Ended) {
        powered = false
        if (session == 0L) return
        val again = replay
        silence()
        when (ended) {
            HapticEngine.Ended.RESET -> if (again != null) again() else mutableStatus.value = PlaybackStatus(false, "Stopped. Try it again")
            HapticEngine.Ended.INTERRUPTED -> mutableStatus.value = PlaybackStatus(false, "Stopped: something else needs the sound")
            HapticEngine.Ended.IDLE -> mutableStatus.value = PlaybackStatus(false, "Stopped")
        }
    }

    override fun stop() {
        silence()
        mutableStatus.value = PlaybackStatus(false, "Stopped")
    }

    private fun silence() {
        session = 0
        job?.cancel()
        job = null
        engine.stop()
    }

    private companion object {
        const val RATE = 48_000
        const val TAIL_MS = 100L
    }
}
