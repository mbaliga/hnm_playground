package dev.hnm.workbench.android

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.hnm.workbench.android.widget.HnmWidgets
import dev.hnm.workbench.android.widget.LibraryWidget
import dev.hnm.workbench.android.widget.WidgetIntents
import dev.hnm.workbench.core.companion.WorkspaceFiles
import dev.hnm.workbench.core.companion.WristPatterns
import dev.hnm.workbench.core.design.SoundToHaptics
import dev.hnm.workbench.core.device.DeviceDatabase
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.library.BuiltInPatterns
import dev.hnm.workbench.core.library.FeelTestCatalog
import dev.hnm.workbench.core.playback.InterfaceFeelLevel
import dev.hnm.workbench.core.playback.PatternPlayer
import dev.hnm.workbench.ui.AppShell
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.model.WorkspaceMode
import dev.hnm.workbench.ui.nav.AppRoute
import dev.hnm.workbench.ui.nav.AppTab
import dev.hnm.workbench.ui.theme.WorkbenchTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The app's only screen: hosts the shared Compose UI and gives it the phone's motor, speaker, private
 * storage and file pickers.
 */
class WorkbenchActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val draftHandler = Handler(Looper.getMainLooper())
    private lateinit var state: EditorState
    private lateinit var player: AndroidPatternPlayer
    private lateinit var store: AndroidWorkspaceStore

    /** Where a home-screen widget asked to go; the shell takes it once and clears it. */
    private var requestedRoute by mutableStateOf<AppRoute?>(null)

    private val pendingExport get() = File(cacheDir, "hafx-pending-export")

    private val openDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val effects = withContext(Dispatchers.IO) {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBounded(WorkspaceFiles.MAX_BACKUP_BYTES) }
                        ?: error("File unavailable")
                    WorkspaceFiles.decode(bytes)
                }
                val added = store.library.importEffects(effects)
                state.workspaceMessage = "Imported $added effects. Find them in Yours. Your draft is unchanged."
            }.onFailure { state.workspaceMessage = "Import failed: ${it.message}" }
        }
    }

    private val openSound = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            state.soundLoading()
            runCatching {
                withContext(Dispatchers.IO) {
                    val clip = SoundFileDecoder.decode(applicationContext, uri)
                    clip to SoundToHaptics.analyze(clip)
                }
            }.onSuccess { (clip, analysis) -> state.onSoundPicked(clip, analysis) }
                .onFailure { state.onSoundFailed("Could not use this file: ${it.message ?: "unknown format"}") }
        }
    }

    private val createDocument = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == RESULT_OK && uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri, "wt")?.use { out -> pendingExport.inputStream().use { it.copyTo(out) } }
                        ?: error("File unavailable")
                }
                state.workspaceMessage = "File saved"
            }.onFailure { state.workspaceMessage = "Export failed: ${it.message}" }
            pendingExport.delete()
        } else pendingExport.delete()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is dark in both system themes, so the bars always need light icons.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        store = AndroidWorkspaceStore.get(this)
        val vibrator = AndroidHaptics.vibrator(this)
        val capabilities = AndroidHaptics.probe(vibrator)
        player = AndroidPatternPlayer(vibrator, applicationContext, capabilities)
        state = EditorState(store.library, store.loadDraft() ?: BuiltInPatterns.CONFIRM) { pattern ->
            draftHandler.removeCallbacksAndMessages(null)
            draftHandler.postDelayed({
                runCatching { store.saveDraft(pattern) }.onFailure { state.workspaceMessage = "Draft not saved: ${it.message}" }
            }, 250)
        }.apply {
            this.capabilities = capabilities
            playbackCapabilities = capabilities
            playbackDeviceName = "${Build.MANUFACTURER} ${Build.MODEL}"
            this.player = noticedByWidgets(this@WorkbenchActivity.player)
            workspaceMessage = store.notice.value
            recoveryAvailable = store.needsRecovery
            recoveryBackupAvailable = store.hasRecoveryBackup
            exportRecoveryBackup = {
                runCatching { store.recoveryBackup() }
                    .onSuccess { exportFile?.invoke("hafx-library-recovery.json", "application/json", it) }
                    .onFailure { workspaceMessage = "Could not export recovery file: ${it.message}" }
            }
            recoverLibrary = {
                runCatching { store.recoverLibrary() }
                    .onSuccess {
                        recoveryAvailable = false
                        recoveryBackupAvailable = store.hasRecoveryBackup
                        workspaceMessage = store.notice.value
                    }
                    .onFailure { workspaceMessage = "Recovery failed: ${it.message}" }
            }
            importFile = { launchPicker { openDocument.launch(arrayOf("application/json", "text/*", "application/octet-stream")) } }
            pickSound = { launchPicker { openSound.launch(arrayOf("audio/*", "application/ogg")) } }
            exportFile = { name, mime, bytes ->
                launchPicker {
                    pendingExport.writeBytes(bytes)
                    createDocument.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = mime
                        putExtra(Intent.EXTRA_TITLE, name)
                    })
                }
            }
            shareExport = { text ->
                launchPicker {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }, "Share HAfx export"))
                }
            }
        }
        val preferences = getSharedPreferences("hafx_workspace", MODE_PRIVATE)
        runCatching { state.workspaceMode = WorkspaceMode.valueOf(preferences.getString("mode", "VIBE")!!) }
        runCatching { state.interfaceFeelLevel = InterfaceFeelLevel.valueOf(preferences.getString("feel", "SUBTLE")!!) }
        state.instantFeel = preferences.getBoolean("instant", true)
        scope.launch {
            store.version.collect {
                state.libraryVersion = it
                HnmWidgets.refresh(this@WorkbenchActivity, listOf(LibraryWidget::class.java))
            }
        }
        // Only a fresh start acts on a widget's request: not a rotation, nor a return from Recents, either of
        // which would bring the same intent back and replace what has been edited since.
        if (savedInstanceState == null) {
            openFromWidget(intent)
            HnmWidgets.refresh(this) // the text size, or the app itself, may have changed since they were drawn
        }

        // Someone with nothing of their own yet starts where things are made; everyone else at home.
        val firstTab = if (state.isNewcomer) AppTab.MAKE else AppTab.FEEL
        setContent {
            WorkbenchTheme {
                AppShell(
                    state = state,
                    onSelfTest = { state.audition(WristPatterns.doublePulse()) },
                    onCaptureDeviceReport = { DeviceDatabase(listOf(AndroidHaptics.probeProfile(vibrator))).toJson() },
                    reducedMotion = isSystemReducedMotion(this),
                    initialTab = firstTab,
                    requestedRoute = requestedRoute,
                    onRouteOpened = { requestedRoute = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFromWidget(intent)
    }

    /**
     * Goes where a widget tap asked: one of the app's own patterns in the editor, or a tab. Only an intent
     * that came through the app's own non-exported alias counts, so another app starting this exported
     * activity can't replace the pattern being edited; anything else, or an unknown name, is ignored.
     */
    private fun openFromWidget(intent: Intent?) {
        if (intent?.component?.className != WidgetIntents.OPEN_ALIAS) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val pattern = intent.getStringExtra(WidgetIntents.EXTRA_PATTERN_ID)?.let(FeelTestCatalog::find)?.pattern
        if (pattern != null) {
            state.load(pattern) // one undo step, so what was there is an Undo away
            requestedRoute = AppRoute.Editor
            return
        }
        requestedRoute = when (intent.getStringExtra(WidgetIntents.EXTRA_SCREEN)) {
            WidgetIntents.Screen.FEEL.name -> AppRoute.Tab(AppTab.FEEL)
            WidgetIntents.Screen.DEVICE.name -> AppRoute.Tab(AppTab.DEVICE)
            else -> return
        }
    }

    /** Tells the "Recently felt" and "Pattern shape" widgets what was played; they keep only the app's own patterns. */
    private fun noticedByWidgets(player: PatternPlayer): PatternPlayer = object : PatternPlayer by player {
        override fun play(pattern: HapticAudioPattern) {
            player.play(pattern)
            HnmWidgets.recordFelt(this@WorkbenchActivity, pattern)
        }
    }

    /** Some phones ship without a file picker or share target; say so instead of crashing. */
    private fun launchPicker(open: () -> Unit) {
        runCatching(open).onFailure { state.workspaceMessage = "Could not open that: ${it.message}" }
    }

    override fun onStop() {
        player.stop()
        draftHandler.removeCallbacksAndMessages(null)
        runCatching { store.saveDraft(state.pattern) }.onFailure { state.workspaceMessage = "Draft not saved: ${it.message}" }
        getSharedPreferences("hafx_workspace", MODE_PRIVATE).edit()
            .putString("mode", state.workspaceMode.name)
            .putString("feel", state.interfaceFeelLevel.name)
            .putBoolean("instant", state.instantFeel)
            .apply()
        super.onStop()
    }

    override fun onDestroy() {
        draftHandler.removeCallbacksAndMessages(null)
        player.close()
        scope.cancel()
        super.onDestroy()
    }
}
