package dev.hnm.workbench.core.companion

import dev.hnm.workbench.core.export.AhapImporter
import dev.hnm.workbench.core.ir.*
import dev.hnm.workbench.core.library.PatternLibrary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** Native effects and library backups carry every synthesized layer and reference; `.ahap` files come in as haptics. */
object WorkspaceFiles {
    const val MAX_BACKUP_BYTES = 4 * 1024 * 1024
    /** [name] is the file's own name, for a format that may not carry one. */
    fun decode(bytes: ByteArray, name: String = "Imported AHAP"): List<HapticAudioPattern> {
        require(bytes.size <= MAX_BACKUP_BYTES) { "File exceeds 4 MiB" }
        val text = bytes.decodeToString(throwOnInvalidSequence = true).trim()
        val effects = when {
            text.startsWith("[") -> PatternLibrary.fromJson(text).all()
            isAhap(text) -> listOf(AhapImporter.import(text, name.trim().take(120).ifEmpty { "Imported AHAP" }).also {
                require(WristPatterns.hasHaptics(it)) { "There are no haptics in this AHAP file" }
            })
            else -> listOf(PatternSerialization.decode(text))
        }
        require(effects.size <= 256) { "Backup has too many effects" }
        effects.forEach { effect ->
            PatternSafety.validate(effect)
            require(PatternSerialization.encode(effect, pretty=false).encodeToByteArray().size <= PatternSafety.MAX_BYTES) { "Effect exceeds 64 KiB" }
            require(effect.tracks.filterIsInstance<AudioTrack>().none { t -> t.events.any { it is SampleEvent } }) {
                "Sample audio files are not included. Import synthesized effects instead."
            }
        }
        return effects
    }

    /** Only AHAP has a top-level "Pattern"; the app's own files say "tracks". */
    private fun isAhap(text: String): Boolean =
        runCatching { "Pattern" in Json.parseToJsonElement(text).jsonObject }.getOrDefault(false)
}
