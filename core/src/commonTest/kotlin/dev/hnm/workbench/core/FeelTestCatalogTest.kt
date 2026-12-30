package dev.hnm.workbench.core

import dev.hnm.workbench.core.companion.PatternTransfer
import dev.hnm.workbench.core.design.MaterialPreset
import dev.hnm.workbench.core.design.ModalSynth
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.library.BuiltInPatterns
import dev.hnm.workbench.core.library.FeelKind
import dev.hnm.workbench.core.library.FeelTestCatalog
import dev.hnm.workbench.core.library.RegistryIndex
import dev.hnm.workbench.core.library.StarterEffects
import dev.hnm.workbench.core.widget.RecentlyFelt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FeelTestCatalogTest {

    private val entries = FeelTestCatalog.entries

    @Test
    fun listsTheFeelTabsEffectsThenMakesSources() {
        assertEquals(BuiltInPatterns.ALL.map { it.name }, entries.take(21).map { it.name })
        assertEquals(entries.map { it.kind }, entries.map { it.kind }.sortedBy { it.ordinal })
        val counts = entries.groupingBy { it.kind }.eachCount()
        assertEquals(15, counts[FeelKind.REFERENCE])
        assertEquals(6, counts[FeelKind.STARTER])
        assertEquals(8, counts[FeelKind.MOTION])
        assertEquals(14, counts[FeelKind.TEXTURE])
        assertEquals(5, counts[FeelKind.MATERIAL])
    }

    @Test
    fun idsAreUniqueStableSlugs() {
        val ids = entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "ids must be unique")
        assertTrue(ids.all { RecentlyFelt.isValidId(it) }, "every id must survive the recently-felt store")
        // Pinned: widgets and the recently-felt file refer to entries by these ids.
        listOf(
            "tap", "toggle-on", "unlock-confirmation", "motion-breath",
            "texture-fbm-smooth", "texture-perlin-mid-slow-scrub", "material-wood",
        ).forEach { id -> assertEquals(id, FeelTestCatalog.find(id)?.id, "missing pinned id $id") }
        assertNull(FeelTestCatalog.find("no-such-pattern"))
        assertNull(FeelTestCatalog.find("../tap"))
    }

    @Test
    fun builtInIdsMatchTheRegistry() {
        val registryIds = RegistryIndex.seed().withTag("reference").map { it.id }
        assertEquals(registryIds, entries.take(21).map { it.id })
    }

    @Test
    fun matchingFindsTheAppsOwnEffectsAndNothingAPersonMade() {
        assertEquals("tap", FeelTestCatalog.matching(BuiltInPatterns.TAP)?.id)
        assertEquals("lock-latch", FeelTestCatalog.matching(StarterEffects.LOCK)?.id)
        val wood = MaterialPreset.entries.first { it.displayName == "Wood" }
        assertEquals("material-wood", FeelTestCatalog.matching(ModalSynth.toPattern(wood.material))?.id)
        // No two entries share a pattern, so a play is never filed under another one's name.
        entries.forEach { assertEquals(it.id, FeelTestCatalog.matching(it.pattern)?.id) }
        // Renamed, changed or saved as their own: private, so unknown here.
        assertNull(FeelTestCatalog.matching(BuiltInPatterns.TAP.copy(name = "Asha's doorbell")))
        assertNull(FeelTestCatalog.matching(PatternTransfer.revise(BuiltInPatterns.TAP, "studio")))
        assertNull(FeelTestCatalog.matching(BuiltInPatterns.CHROME_CONFIRM))
    }

    @Test
    fun everyEntryHasADescriptionAndSomethingToFeel() {
        for (entry in entries) {
            assertTrue(entry.description.isNotBlank(), "${entry.id} has no description")
            val events = entry.pattern.tracks.filterIsInstance<HapticTrack>().flatMap { it.events }
            assertTrue(events.isNotEmpty(), "${entry.id} has no haptic events")
        }
    }

    @Test
    fun patternsAreBuiltOnceAndOnDemand() {
        val entry = FeelTestCatalog.find("motion-breath")!!
        assertSame(entry.pattern, entry.pattern)
    }
}
