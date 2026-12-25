@file:OptIn(ExperimentalForeignApi::class)

package dev.hnm.workbench.ui.ios

import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import dev.hnm.workbench.core.companion.WorkspaceFiles
import dev.hnm.workbench.core.companion.WristPatterns
import dev.hnm.workbench.core.corehaptics.EnginePatternPlayer
import dev.hnm.workbench.core.corehaptics.HapticEngine
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.device.DeviceDatabase
import dev.hnm.workbench.core.device.DeviceProfile
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.library.BuiltInPatterns
import dev.hnm.workbench.core.playback.ActuatorType
import dev.hnm.workbench.core.playback.HapticCapabilities
import dev.hnm.workbench.ui.AppShell
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.model.ExportKind
import dev.hnm.workbench.ui.nav.AppTab
import dev.hnm.workbench.ui.nav.MakeSourceKind
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.CoreHaptics.CHHapticEngine
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.pathExtension
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UIKit.UIDevice
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeAudio
import platform.UniformTypeIdentifiers.UTTypeAudiovisualContent
import platform.UniformTypeIdentifiers.UTTypeData
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.UniformTypeIdentifiers.conformsToType
import platform.posix.uname
import platform.posix.utsname

/** The app on iPhone and iPad: gives the shared screens this device's motor, speaker, storage and sheets. */
object Studio {
    private val scope = MainScope()
    private val store = IosWorkspaceStore()
    private val deviceKind = UIDevice.currentDevice.model // "iPhone" or "iPad"
    private val hasMotor = CHHapticEngine.capabilitiesForHardware().supportsHaptics
    private val taptic = if (hasMotor) TapticEngine(::engineEnded) else null
    private val player: EnginePatternPlayer = EnginePatternPlayer(taptic ?: SpeakerEngine(::engineEnded), scope, Dispatchers.Default)
    private var pendingDraft: Job? = null

    internal val state: EditorState = EditorState(store.library, store.loadDraft() ?: BuiltInPatterns.CONFIRM, ::draftChanged).apply {
        player = this@Studio.player
        playbackDeviceName = deviceKind
        workspaceMessage = store.notice
        touchPad = true
        showsTrace = true
        exportKind = ExportKind.AHAP
        if (hasMotor) {
            capabilities = PROFILE.toCapabilities()
            playbackCapabilities = capabilities
            playbackFacts = "Taptic Engine\nstrength: yes\nsharpness: yes\ncurves: yes"
            live = taptic?.live { this@Studio.player.stop(); this@Studio.player.prepare() }
        } else {
            noMotorNote = "This $deviceKind has no vibration motor. Effects play as a low hum, and you can watch them as they play."
            showsPlayback = true
        }
        importFile = { sheet { Sheets.open(EFFECT_TYPES) { importEffects(it) } } }
        pickSound = { sheet { Sheets.open(listOf(UTTypeAudio, UTTypeAudiovisualContent)) { useSound(it) } } }
        exportFile = { name, _, bytes -> sheet { Sheets.save(name, bytes) { workspaceMessage = "File saved" } } }
        shareFile = { name, _, bytes -> sheet { Sheets.share(name, bytes) } }
        store.loadSettings(this)
    }

    init {
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, null) { _ -> leave() }
        center.addObserverForName(UIApplicationWillEnterForegroundNotification, null, null) { _ -> player.prepare() }
        // Powered up before the first touch, but not before the first picture.
        scope.launch { delay(400); player.prepare() }
    }

    private fun engineEnded(ended: HapticEngine.Ended) = player.onEnded(ended)

    /** A moment after the last change, so dragging a slider is one write and a crash costs nothing. */
    private fun draftChanged(pattern: HapticAudioPattern) {
        pendingDraft?.cancel()
        pendingDraft = scope.launch {
            delay(300)
            runCatching { store.saveDraft(pattern) }.onFailure { state.workspaceMessage = "Draft not saved: ${it.message}" }
        }
    }

    private fun leave() {
        player.stop()
        pendingDraft?.cancel()
        runCatching { store.saveDraft(state.pattern); store.saveSettings(state) }
            .onFailure { state.workspaceMessage = "Draft not saved: ${it.message}" }
    }

    private fun sheet(open: () -> Unit) {
        runCatching(open).onFailure { state.workspaceMessage = "Could not open that: ${it.message}" }
    }

    /** A file from the share sheet, Files or AirDrop. The system hands over a copy. */
    fun open(url: NSURL) {
        val type = url.pathExtension?.let { UTType.typeWithFilenameExtension(it) }
        if (type != null && (type.conformsToType(UTTypeAudiovisualContent) || type.conformsToType(UTTypeAudio))) {
            state.requestedSource = MakeSourceKind.SOUND
            useSound(url)
        } else importEffects(url)
    }

    private fun importEffects(url: NSURL) {
        scope.launch {
            runCatching {
                val effects = withContext(Dispatchers.IO) {
                    val data = checkNotNull(NSData.dataWithContentsOfURL(url)) { "the file cannot be opened" }
                    require(data.length.toLong() <= WorkspaceFiles.MAX_BACKUP_BYTES) { "the file is larger than 4 MB" }
                    WorkspaceFiles.decode(data.toByteArray(), url.fileName())
                }
                state.library.importEffects(effects)
            }.onSuccess {
                state.libraryVersion++
                state.workspaceMessage = "Imported $it ${if (it == 1) "effect" else "effects"}. Find ${if (it == 1) "it" else "them"} under Yours in Feel."
            }.onFailure { state.workspaceMessage = "Import failed: ${it.message}" }
            discard(url)
        }
    }

    private fun useSound(url: NSURL) {
        state.soundLoading()
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { IosSoundFile.decode(url).let { it to SoundToHaptics.analyze(it) } } }
                .onSuccess { (clip, analysis) -> state.onSoundPicked(clip, analysis) }
                .onFailure { state.onSoundFailed("Could not use this file: ${it.message}") }
            discard(url)
        }
    }

    /** Only ever the system's copy, in the app's own folders; the original is out of reach. */
    private fun discard(url: NSURL) { NSFileManager.defaultManager.removeItemAtURL(url, null) }

    internal fun selfTest() = state.audition(WristPatterns.doublePulse())

    internal fun report(): String = DeviceDatabase(listOf(PROFILE)).toJson()

    internal val canFeel get() = hasMotor

    private val PROFILE: DeviceProfile get() = DeviceProfile(
        id = "apple-${machine().lowercase().replace(',', '-')}",
        manufacturer = "Apple",
        model = machine(),
        marketName = deviceKind,
        platform = DeviceProfile.Platform.IOS,
        os = "${UIDevice.currentDevice.systemName} ${UIDevice.currentDevice.systemVersion}",
        actuatorType = if (hasMotor) ActuatorType.LRA else ActuatorType.NONE,
        hasAmplitudeControl = hasMotor,
        hasFrequencyControl = hasMotor,
        hasEnvelopeControl = hasMotor,
        source = DeviceProfile.Source.PROBED,
    )

    private fun machine(): String = memScoped { alloc<utsname>().also { uname(it.ptr) }.machine.toKString() }

    private val EFFECT_TYPES = listOfNotNull(UTTypeJSON, UTType.typeWithFilenameExtension("ahap"), UTTypeData)
}

/** The app's one screen, for the Swift side to show. */
fun StudioViewController(): UIViewController {
    val state = Studio.state
    // Someone with nothing of their own yet starts where things are made; everyone else at home.
    val firstTab = if (state.isNewcomer) AppTab.MAKE else AppTab.FEEL
    return ComposeUIViewController(configure = { onFocusBehavior = OnFocusBehavior.DoNothing }) {
        AppShell(
            state = state,
            onSelfTest = if (Studio.canFeel) Studio::selfTest else null,
            onCaptureDeviceReport = Studio::report,
            reducedMotion = UIAccessibilityIsReduceMotionEnabled(),
            initialTab = firstTab,
        )
    }
}
