@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.hnm.workbench.ui.ios

import dev.hnm.workbench.core.companion.PatternSafety
import dev.hnm.workbench.core.companion.WorkspaceFiles
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.PatternSerialization
import dev.hnm.workbench.core.library.PatternLibrary
import dev.hnm.workbench.core.playback.InterfaceFeelLevel
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.model.WorkspaceMode
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile

/** The person's effects, the open draft and their settings, as plain files that a crash cannot leave half written. */
internal class IosWorkspaceStore(private val directory: String = defaultDirectory()) {
    private val files = NSFileManager.defaultManager
    private val libraryFile = "$directory/library.json"
    private val draftFile = "$directory/draft.json"
    private val settingsFile = "$directory/settings.txt"

    /** Something the person should know about loading, or null. */
    var notice: String? = null
        private set

    val library: PatternLibrary = runCatching {
        if (!files.fileExistsAtPath(libraryFile)) PatternLibrary.withBuiltIns()
        else {
            val bytes = checkNotNull(read(libraryFile)) { "the file cannot be opened" }
            require(bytes.size <= WorkspaceFiles.MAX_BACKUP_BYTES) { "the file is too large" }
            PatternLibrary.fromJson(bytes.decodeToString()).also { it.all().forEach(PatternSafety::validate) }
        }
    }.getOrElse { problem ->
        // Never overwrite what could not be read: set it aside, say so, and start fresh.
        val aside = "library-unreadable-${NSDate().timeIntervalSince1970.toLong()}.json"
        cocoa { files.moveItemAtPath(libraryFile, "$directory/$aside", it) }
        notice = "Your saved effects could not be read (${problem.message}). The file was kept as $aside."
        PatternLibrary.withBuiltIns()
    }.apply { persist = { write(libraryFile, it) } }

    fun loadDraft(): HapticAudioPattern? = runCatching {
        read(draftFile)?.let { PatternSerialization.decode(it.decodeToString()).also(PatternSafety::validate) }
    }.getOrNull()

    fun saveDraft(pattern: HapticAudioPattern) = write(draftFile, PatternSerialization.encode(pattern, pretty = false))

    fun loadSettings(into: EditorState) {
        val saved = read(settingsFile)?.decodeToString().orEmpty().lines().associate { it.substringBefore('=') to it.substringAfter('=', "") }
        runCatching { into.workspaceMode = WorkspaceMode.valueOf(saved.getValue("mode")) }
        runCatching { into.interfaceFeelLevel = InterfaceFeelLevel.valueOf(saved.getValue("feel")) }
        into.instantFeel = saved["instant"] != "false"
    }

    fun saveSettings(from: EditorState) =
        write(settingsFile, "mode=${from.workspaceMode.name}\nfeel=${from.interfaceFeelLevel.name}\ninstant=${from.instantFeel}\n")

    private fun read(path: String): ByteArray? = NSData.dataWithContentsOfFile(path)?.toByteArray()

    private fun write(path: String, text: String) {
        cocoa { files.createDirectoryAtPath(directory, withIntermediateDirectories = true, attributes = null, error = it) }
        cocoa { check(text.encodeToByteArray().toNSData().writeToFile(path, NSDataWritingAtomic, it)) { "the device refused the file" } }
    }

    companion object {
        fun defaultDirectory(): String =
            NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String + "/HAfx Studio"
    }
}
