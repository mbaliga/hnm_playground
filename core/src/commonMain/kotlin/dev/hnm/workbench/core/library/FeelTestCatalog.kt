package dev.hnm.workbench.core.library

import dev.hnm.workbench.core.design.MaterialPreset
import dev.hnm.workbench.core.design.ModalSynth
import dev.hnm.workbench.core.design.MotionPrimitive
import dev.hnm.workbench.core.design.MotionPrimitives
import dev.hnm.workbench.core.design.TextureField
import dev.hnm.workbench.core.design.TextureFieldType
import dev.hnm.workbench.core.design.TextureFields
import dev.hnm.workbench.core.ir.HapticAudioPattern
import kotlin.math.roundToInt

/** Where in the app an entry comes from: the Feel tab's two shelves, or one of Make's sources. */
enum class FeelKind { REFERENCE, STARTER, MOTION, TEXTURE, MATERIAL }

/**
 * One pattern the app itself offers: a stable [id] (a slug of [name]), a label, and the pattern itself,
 * built on first use so that looking an entry up (a widget pad, a "recently felt" row) doesn't generate
 * the others.
 */
class FeelEntry internal constructor(
    val id: String,
    val name: String,
    val kind: FeelKind,
    val description: String,
    build: () -> HapticAudioPattern,
) {
    val pattern: HapticAudioPattern by lazy(build)

    override fun toString(): String = "FeelEntry($id)"
}

/**
 * The patterns that come with the app, as data: the built-ins and starter effects on the Feel tab, and
 * the motions, textures and materials that Make offers, each with a stable id. The home-screen widgets
 * read it, so a widget can name, draw and replay exactly what the app plays. Nothing a person made or
 * imported is ever in it. Everything here is built from `core`, so it is the same on every platform.
 */
object FeelTestCatalog {

    val entries: List<FeelEntry> by lazy { buildEntries() }

    private val byId: Map<String, FeelEntry> by lazy { entries.associateBy { it.id } }

    fun find(id: String): FeelEntry? = byId[id]

    /**
     * The entry whose pattern is exactly [pattern], or null. A person's own effect, or a changed copy of a
     * built-in, is never equal to one of these, so its name can't leave the app through this. The first call
     * builds every pattern: keep it off the main thread.
     */
    fun matching(pattern: HapticAudioPattern): FeelEntry? = entries.firstOrNull { it.pattern == pattern }

    /** The id scheme: lower-case, every run of other characters becomes one '-' (as [RegistryIndex.seed]). */
    fun slug(name: String): String = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    /** Short descriptions of the built-ins, in the words of their definitions in [BuiltInPatterns]. */
    private val REFERENCE_NOTES: Map<String, String> = mapOf(
        BuiltInPatterns.TAP.name to
            "A single clean transient: selection feedback, a button press, a minimal acknowledgement.",
        BuiltInPatterns.SELECTION.name to "A very soft, gentle tick: cursor movement, a list scroll step.",
        BuiltInPatterns.DOUBLE_TAP.name to "Two sharp taps in quick succession: a double tap or a toggle confirmation.",
        BuiltInPatterns.CONFIRM.name to
            "A sharp tick, then a stronger, softer click 80 ms later. The canonical \"action confirmed\".",
        BuiltInPatterns.SUCCESS.name to "A satisfying upward sweep: task complete, all good.",
        BuiltInPatterns.ERROR.name to "Two hard thumps in quick succession: an unmistakable \"something went wrong\".",
        BuiltInPatterns.WARNING.name to "Three ascending pulses: pay attention, but keep going.",
        BuiltInPatterns.NOTIFICATION.name to
            "A gentle incoming notification: a soft long buzz with a finishing tick. Non-urgent.",
        BuiltInPatterns.TOGGLE_ON.name to "Light to firm, like latching a switch: a slow rise, then a crisp close.",
        BuiltInPatterns.TOGGLE_OFF.name to "Firm to light, the reverse of Toggle ON: a quick fall before a softer close.",
        BuiltInPatterns.SWIPE.name to "A short directional buzz that decays, like a swipe completing.",
        BuiltInPatterns.SNAP.name to "A spring-back snap: the finger goes, and the thing stays. Modal dismiss, rubber-band.",
        BuiltInPatterns.HEARTBEAT.name to "Two pulses (lub-dub), then silence: alive, loading, a pulse.",
        BuiltInPatterns.TRIPLE_TICK.name to "Three quick ticks: sent, delivered, an ellipsis becoming a result.",
        BuiltInPatterns.SPIN_LOCK.name to "A spin-up buzz, then a soft landing: reorder, drag complete, lock.",
    )

    private fun buildEntries(): List<FeelEntry> = buildList {
        fun entry(name: String, kind: FeelKind, description: String, build: () -> HapticAudioPattern) {
            add(FeelEntry(slug(name), name, kind, description, build))
        }

        BuiltInPatterns.ALL.filter { it !in StarterEffects.ALL }.forEach { p ->
            entry(p.name, FeelKind.REFERENCE, REFERENCE_NOTES[p.name].orEmpty()) { p }
        }
        StarterEffects.ALL.forEach { p ->
            entry(p.name, FeelKind.STARTER, p.metadata[StarterEffects.DESCRIPTION].orEmpty()) { p }
        }
        MotionPrimitive.entries.forEach { p ->
            entry("Motion · ${p.displayName}", FeelKind.MOTION, sentence(p.description)) { MotionPrimitives.toPattern(p) }
        }
        val roughnesses = listOf(0.2 to "smooth", 0.5 to "mid", 0.85 to "rough")
        for (type in TextureFieldType.entries) {
            for ((r, rLabel) in roughnesses) {
                val pct = (r * 100).roundToInt()
                val about = "${type.displayName} texture at $pct% roughness: ${type.description}."
                entry("Texture · ${type.displayName} · $rLabel", FeelKind.TEXTURE, about) {
                    TextureFields.toPattern(TextureField(type = type, roughness = r))
                }
            }
        }
        val midPerlin = TextureField(type = TextureFieldType.PERLIN, roughness = 0.5)
        for ((v, vLabel) in listOf(0.5 to "slow", 1.5 to "fast")) {
            entry("Texture · Perlin mid · $vLabel scrub", FeelKind.TEXTURE, "Mid Perlin texture, scrubbed $vLabel.") {
                TextureFields.toPattern(midPerlin, velocity = v)
            }
        }
        MaterialPreset.entries.forEach { m ->
            val ringMs = (ModalSynth.ringSeconds(m.material) * 1000).roundToInt()
            entry(
                "Material · ${m.displayName}",
                FeelKind.MATERIAL,
                "A struck ${m.displayName.lowercase()} surface: an impact, then a ring-down of about $ringMs ms.",
            ) { ModalSynth.toPattern(m.material) }
        }
    }

    private fun sentence(phrase: String): String = phrase.replaceFirstChar { it.uppercaseChar() }
}
