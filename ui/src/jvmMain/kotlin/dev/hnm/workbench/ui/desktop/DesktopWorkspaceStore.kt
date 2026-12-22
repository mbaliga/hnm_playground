package dev.hnm.workbench.ui.desktop

import dev.hnm.workbench.core.companion.PatternSafety
import dev.hnm.workbench.core.companion.WorkspaceFiles
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.PatternSerialization
import dev.hnm.workbench.core.library.PatternLibrary
import dev.hnm.workbench.core.playback.InterfaceFeelLevel
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.model.WorkspaceMode
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.readText

/**
 * The person's effects, the open draft and their settings, as plain files in the place the system keeps
 * application data. Every write goes to a temporary file first, so a crash can't leave half a library.
 */
class DesktopWorkspaceStore(private val directory: Path = defaultDirectory()) {
    private val libraryFile = directory.resolve("library.json")
    private val draftFile = directory.resolve("draft.json")
    private val settingsFile = directory.resolve("settings.properties")

    /** Something the person should know about loading, or null. */
    var notice: String? = null
        private set

    val library: PatternLibrary = runCatching {
        if (!libraryFile.exists()) PatternLibrary.withBuiltIns()
        else {
            require(libraryFile.fileSize() <= WorkspaceFiles.MAX_BACKUP_BYTES) { "the file is too large" }
            PatternLibrary.fromJson(libraryFile.readText()).also { it.all().forEach(PatternSafety::validate) }
        }
    }.getOrElse { problem ->
        // Never overwrite what could not be read: set it aside, say where, and start fresh.
        val aside = directory.resolve("library-unreadable-${System.currentTimeMillis()}.json")
        Files.move(libraryFile, aside)
        notice = "Your saved effects could not be read (${problem.message}). The file was kept as $aside."
        PatternLibrary.withBuiltIns()
    }.apply { persist = { write(libraryFile, it) } }

    fun loadDraft(): HapticAudioPattern? = runCatching {
        if (!draftFile.exists()) null else PatternSerialization.decode(draftFile.readText()).also(PatternSafety::validate)
    }.getOrNull()

    fun saveDraft(pattern: HapticAudioPattern) = write(draftFile, PatternSerialization.encode(pattern, pretty = false))

    fun loadSettings(into: EditorState) {
        val saved = Properties()
        if (settingsFile.exists()) runCatching { Files.newBufferedReader(settingsFile).use(saved::load) }
        runCatching { into.workspaceMode = WorkspaceMode.valueOf(saved.getProperty("mode")) }
        runCatching { into.interfaceFeelLevel = InterfaceFeelLevel.valueOf(saved.getProperty("feel")) }
        into.instantFeel = saved.getProperty("instant") != "false"
    }

    fun saveSettings(from: EditorState) = write(
        settingsFile,
        "mode=${from.workspaceMode.name}\nfeel=${from.interfaceFeelLevel.name}\ninstant=${from.instantFeel}\n",
    )

    private fun write(file: Path, text: String) {
        Files.createDirectories(directory)
        val temporary = Files.createTempFile(directory, file.fileName.toString(), ".tmp")
        try {
            Files.writeString(temporary, text)
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    companion object {
        fun defaultDirectory(
            os: String = System.getProperty("os.name"),
            home: String = System.getProperty("user.home"),
            env: (String) -> String? = System::getenv,
        ): Path = when {
            os.startsWith("Windows") -> Path.of(env("APPDATA") ?: "$home/AppData/Roaming", "HAfx Studio")
            os.startsWith("Mac") -> Path.of(home, "Library", "Application Support", "HAfx Studio")
            // The XDG spec says a relative path here must be ignored.
            else -> Path.of(env("XDG_DATA_HOME")?.takeIf { it.startsWith("/") } ?: "$home/.local/share", "hafx-studio")
        }
    }
}
