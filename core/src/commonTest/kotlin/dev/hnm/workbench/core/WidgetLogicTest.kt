package dev.hnm.workbench.core

import dev.hnm.workbench.core.companion.PatternSafety
import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.Envelope
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.PrimitiveType
import dev.hnm.workbench.core.ir.Transient
import dev.hnm.workbench.core.library.BuiltInPatterns
import dev.hnm.workbench.core.library.FeelKind
import dev.hnm.workbench.core.library.FeelTestCatalog
import dev.hnm.workbench.core.playback.ActuatorType
import dev.hnm.workbench.core.playback.HapticCapabilities
import dev.hnm.workbench.core.widget.EffectPads
import dev.hnm.workbench.core.widget.HapticTier
import dev.hnm.workbench.core.widget.DpSize
import dev.hnm.workbench.core.widget.LibraryGlances
import dev.hnm.workbench.core.widget.LibraryShelf
import dev.hnm.workbench.core.widget.LineHeights
import dev.hnm.workbench.core.widget.PatternOfTheDay
import dev.hnm.workbench.core.widget.PatternSketch
import dev.hnm.workbench.core.widget.PhoneGlances
import dev.hnm.workbench.core.widget.RecentFeel
import dev.hnm.workbench.core.widget.RecentlyFelt
import dev.hnm.workbench.core.widget.RenderPath
import dev.hnm.workbench.core.widget.RenderPaths
import dev.hnm.workbench.core.widget.WidgetPlans
import dev.hnm.workbench.core.dsp.DefaultPatternRenderer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WidgetLogicTest {

    // --- sizes ---------------------------------------------------------------

    /** Line heights as measured at 100%, 150% and 200% text. */
    private val textSizes = listOf(LineHeights(15, 17, 19, 33), LineHeights(22, 25, 28, 47), LineHeights(29, 33, 37, 62))

    private fun every(check: (LineHeights) -> Unit) = textSizes.forEach(check)

    @Test
    fun everyWidgetListsAtMostSixteenDistinctSizes() = every { t ->
        // Android refuses a size-mapped widget with more than 16 layouts.
        val summary = WidgetPlans.summarySizes(t)
        val sets = mapOf(
            "pads" to WidgetPlans.padsSizes(t),
            "card" to summary + WidgetPlans.cardSizes(),
            "shape" to summary + WidgetPlans.shapeSizes(),
            "empty" to summary + WidgetPlans.emptySizes(),
            "list" to summary + WidgetPlans.listSizes(t),
            "stat" to summary + WidgetPlans.statSizes(),
        )
        for ((name, sizes) in sets) {
            assertTrue(sizes.distinct().size <= 16, "$name sends ${sizes.distinct().size}")
            assertTrue(DpSize(40, 40) in sizes, "$name has something for the smallest cell")
        }
    }

    @Test
    fun padsAreNeverSmallerThanAFinger() = every { t ->
        for (layout in listOf(WidgetPlans.Pads.STACK, WidgetPlans.Pads.GRID, WidgetPlans.Pads.FULL)) {
            val h = WidgetPlans.padsSize(layout, t).height
            val header = if (layout.header) t.label + 2 else 0
            assertTrue((h - 10 - header - 4 * (layout.rows - 1)) / layout.rows >= 48, "$layout at $t")
            assertEquals(layout.count, layout.columns * layout.rows)
        }
    }

    @Test
    fun listRowsFillTheHeightAndStayTappable() = every { t ->
        for (size in WidgetPlans.listSizes(t)) {
            val rows = WidgetPlans.rows(size.height, t)
            assertTrue(rows.count in 1..5, "$size")
            assertTrue(rows.rowHeight >= maxOf(48, 2 * t.body), "$size")
            assertTrue(12 + t.label + rows.count * rows.rowHeight <= size.height, "$size overflows")
        }
        assertEquals(0, WidgetPlans.rows(40, t).count)
    }

    @Test
    fun aFourByTwoListHoldsFourRowsAtNormalText() {
        assertEquals(4, WidgetPlans.rows(220, textSizes[0]).count)
        assertEquals(5, WidgetPlans.rows(338, textSizes[0]).count)
        assertEquals(1, WidgetPlans.rows(102, textSizes[1]).count, "one whole row still fits at 150%")
    }

    /** Any size a launcher may report, not only the listed ones. */
    private val anySize = (40..420 step 7).flatMap { w -> (40..420 step 7).map { DpSize(w, it) } }

    @Test
    fun padsTakeTheMostThatFitWhole() {
        val t = textSizes[0]
        assertEquals(WidgetPlans.Pads.ONE, WidgetPlans.pads(DpSize(130, 102), t))
        assertEquals(WidgetPlans.Pads.STRIP, WidgetPlans.pads(DpSize(276, 102), t))
        assertEquals(WidgetPlans.Pads.STACK, WidgetPlans.pads(DpSize(130, 220), t))
        assertEquals(WidgetPlans.Pads.FULL, WidgetPlans.pads(DpSize(276, 220), t))
    }

    @Test
    fun cardNeverPlansMoreThanFits() = every { t ->
        for (size in anySize) for (body in 1..5) for (title in 1..2) {
            if (!WidgetPlans.holdsCard(size, t)) continue
            val card = WidgetPlans.card(size, t, WidgetPlans.Need(title, title + 1), WidgetPlans.Need(body, body + 1), metaLines = 2)
            val text = t.label + card.titleLines * t.title + card.bodyLines * t.body
            when (card.layout) {
                WidgetPlans.CardLayout.FULL -> {
                    assertTrue(card.bodyLines == body || card.bodyLines == 0 && card.image, "a description is shown whole, or a picture is: $size $card")
                    val used = text + 48 + card.metaLines * t.label + if (card.image) 32 else 0
                    assertTrue(used <= size.height - 20, "$size $card")
                }
                WidgetPlans.CardLayout.ROW -> {
                    assertTrue(card.bodyLines == 0 || card.bodyLines == body + 1)
                    if (card.bodyLines > 0 || card.titleLines > 1) assertTrue(text <= size.height - 20, "$size $card")
                }
                WidgetPlans.CardLayout.TALL -> assertTrue(size.width < 200 && text + 48 <= size.height - 20, "$size $card")
            }
        }
    }

    @Test
    fun cardGrowsFromARowToEverything() {
        val t = textSizes[0]
        fun at(h: Int) = WidgetPlans.card(DpSize(276, h), t, WidgetPlans.Need(1), WidgetPlans.Need(2, 3), 1)
        assertEquals(WidgetPlans.Card(WidgetPlans.CardLayout.ROW), at(51))
        assertEquals(WidgetPlans.Card(WidgetPlans.CardLayout.ROW, bodyLines = 3), at(120))
        assertEquals(WidgetPlans.Card(WidgetPlans.CardLayout.FULL, 1, 2, 1, image = true), at(220))
        // At 150% a long description leaves no room: the picture takes its place.
        val large = WidgetPlans.card(DpSize(260, 204), textSizes[1], WidgetPlans.Need(1), WidgetPlans.Need(4, 6), 2)
        assertEquals(WidgetPlans.Card(WidgetPlans.CardLayout.FULL, 1, 0, 0, image = true), large)
    }

    @Test
    fun shapeKeepsRoomForItsPicture() = every { t ->
        for (size in anySize.filter { WidgetPlans.holdsShape(it, t) }) {
            val plan = WidgetPlans.shape(size, t, legendFits = true, factLines = 2)
            val picture = size.height - 24 - t.body - plan.factLines * t.label - if (plan.legend) t.label + 2 else 0
            assertTrue(picture >= 32, "$size at $t leaves $picture dp")
        }
    }

    @Test
    fun statShowsTheNumberFirstAndDropsWholeParts() = every { t ->
        for (size in anySize.filter { WidgetPlans.holdsStat(it, t) }) for (fit in listOf(true, false)) {
            val s = WidgetPlans.stat(size, t, 1, 1, partsFitTwoToARow = fit, partLines = 3, amplitudeLines = 2, effectLines = 1)
            val used = t.value + t.label + (if (s.header) t.label else 0) + s.captionLines * t.label + 4 * s.partRow +
                s.partLines * t.label + s.amplitudeLines * t.label + s.effectLines * t.label
            assertTrue(used <= size.height - 20, "$size at $t: $s")
            assertTrue(s.partRow == 0 || s.partLines == 0)
            if (size.width < 200) assertEquals(0, s.partRow + s.partLines)
        }
    }

    @Test
    fun nothingFeltFitsWhereItIsShown() = every { t ->
        for (size in anySize) for (title in 1..2) {
            if (WidgetPlans.holdsEmpty(size, t, title)) assertTrue(title * t.title <= size.height - 20)
            if (WidgetPlans.emptyShowsBody(size, t, title, 3)) assertTrue(title * t.title + 3 * t.label <= size.height - 20)
        }
    }

    // --- effect pads -----------------------------------------------------------

    @Test
    fun padsShowTheRightBuiltIns() {
        assertEquals(listOf(1, 2, 2, 4, 6), WidgetPlans.Pads.entries.map { EffectPads.pads(it.count).size })
        assertEquals(listOf("tap", "heartbeat"), EffectPads.pads(2).map { it.id })
        assertTrue(EffectPads.pads(6).all { it.kind == FeelKind.REFERENCE })
    }

    @Test
    fun padsStayShortBuiltIns() {
        // A pad is pressed by accident more easily than anything in the app: only these six, over in a moment.
        assertEquals(listOf("tap", "heartbeat", "confirm", "success", "snap", "notification"), EffectPads.pads(99).map { it.id })
        for (pad in EffectPads.pads(6)) assertTrue(PatternSafety.duration(pad.pattern) < 2.0, "${pad.id} runs on")
    }

    @Test
    fun padsSkipIdsTheCatalogueLacks() {
        val pads = EffectPads.pads(6) { id -> if (id == "heartbeat") null else FeelTestCatalog.find(id) }
        assertEquals(5, pads.size)
        assertTrue(pads.none { it.id == "heartbeat" })
    }

    // --- pattern of the day ------------------------------------------------------

    @Test
    fun patternOfTheDayIsStableForADay() {
        val day = 20_396L // 2025-11-04
        assertEquals(PatternOfTheDay.pick(day), PatternOfTheDay.pick(day))
        assertNotNull(PatternOfTheDay.pick(day))
    }

    @Test
    fun patternOfTheDayCyclesThroughEveryEligibleEntryOnce() {
        val cycle = PatternOfTheDay.cycle()
        val eligible = FeelTestCatalog.entries.filter { it.kind in PatternOfTheDay.KINDS }
        assertEquals(42, eligible.size)
        val start = 20_000L
        val picks = (0 until cycle.size).map { PatternOfTheDay.pick(start + it)!!.id }
        assertEquals(eligible.map { it.id }.toSet(), picks.toSet(), "one full cycle covers every eligible entry")
        assertEquals(picks.size, picks.toSet().size, "no repeats within a cycle")
        assertEquals(PatternOfTheDay.pick(start), PatternOfTheDay.pick(start + cycle.size))
    }

    @Test
    fun patternOfTheDayHandlesDaysBeforeTheEpochAndAnEmptyCatalogue() {
        assertNotNull(PatternOfTheDay.pick(-1L))
        assertNull(PatternOfTheDay.pick(5L, emptyList()))
        val onlyStarters = FeelTestCatalog.entries.filter { it.kind == FeelKind.STARTER }
        assertNull(PatternOfTheDay.pick(5L, onlyStarters), "starters carry sound, so they are never the pattern of the day")
    }

    // --- recently felt -------------------------------------------------------------

    @Test
    fun recordingMovesToTheFrontDedupesAndCaps() {
        var list = emptyList<RecentFeel>()
        listOf("tap", "confirm", "snap", "heartbeat", "success", "error").forEachIndexed { i, id ->
            list = RecentlyFelt.record(list, id, nowMillis = 1_000L * (i + 1))
        }
        assertEquals(listOf("error", "success", "heartbeat", "snap", "confirm"), list.map { it.id })
        list = RecentlyFelt.record(list, "snap", nowMillis = 9_000L)
        assertEquals(listOf("snap", "error", "success", "heartbeat", "confirm"), list.map { it.id })
        assertEquals(9_000L, list.first().feltAtEpochMillis)
        assertFailsWith<IllegalArgumentException> { RecentlyFelt.record(list, "Not an id", 1L) }
    }

    @Test
    fun storeTextRoundTrips() {
        val list = listOf(RecentFeel("tap", 1_700_000_000_000L), RecentFeel("material-wood", 5L))
        assertEquals(list, RecentlyFelt.decode(RecentlyFelt.encode(list)))
        assertEquals(emptyList(), RecentlyFelt.decode(""))
    }

    @Test
    fun decodeSkipsAnythingItDoesNotRecognise() {
        val text = listOf(
            "tap\t100",
            "../etc/passwd\t5",
            "Confirm\t6",
            "snap\t-1",
            "heartbeat",
            "success\tnot-a-number",
            "tap\t200",
            "material-wood\t300\textra",
            "  confirm\t400  ",
        ).joinToString("\n")
        assertEquals(listOf(RecentFeel("tap", 100), RecentFeel("confirm", 400)), RecentlyFelt.decode(text))
    }

    @Test
    fun resolveDropsIdsThisVersionDoesNotKnow() {
        val list = listOf(RecentFeel("removed-in-a-later-version", 1L), RecentFeel("tap", 2L))
        val resolved = RecentlyFelt.resolve(list, FeelTestCatalog::find)
        assertEquals(listOf("tap"), resolved.map { it.second.id })
    }

    // --- sketch ----------------------------------------------------------------------

    @Test
    fun tapSketchIsOneCrispImpulseAtTheStart() {
        val sketch = PatternSketch.of(BuiltInPatterns.TAP, columns = 8)
        assertEquals(1, sketch.eventCount)
        assertEquals(0.75, sketch.peakIntensity, 1e-9)
        assertEquals(0.85, sketch.sharpnessMin!!, 1e-9)
        assertEquals(0.75, sketch.intensity.first(), 1e-9)
        assertEquals(0.85, sketch.sharpness.first()!!, 1e-9)
        assertEquals(0.1, sketch.durationSeconds, 1e-9, "a lone tap is drawn in a 100 ms window")
        assertEquals("▇▇▁▁▁▁▁▁", sketch.sparkline())
    }

    @Test
    fun sketchCarriesEveryEventsSharpnessRange() {
        val sketch = PatternSketch.of(BuiltInPatterns.CONFIRM)
        assertEquals(2, sketch.eventCount)
        assertEquals(0.5, sketch.sharpnessMin!!, 1e-9)
        assertEquals(0.9, sketch.sharpnessMax!!, 1e-9)
        assertEquals(1.0, sketch.peakIntensity, 1e-9)
        // Silent columns between the two clicks carry no sharpness.
        sketch.intensity.zip(sketch.sharpness).forEach { (i, s) -> assertEquals(i <= 0.001, s == null) }
    }

    @Test
    fun heartbeatSparklineShowsTwoPulsesWithSilenceBetween() {
        val line = PatternSketch.of(BuiltInPatterns.HEARTBEAT, columns = 12).sparkline()
        assertTrue(line.first() != '▁', line)
        assertTrue('▁' in line, line)
        assertEquals(2, Regex("[▂▃▄▅▆▇█]+").findAll(line).count(), line)
    }

    @Test
    fun continuousSketchFollowsItsEnvelope() {
        val swell = HapticAudioPattern(
            name = "swell",
            tracks = listOf(
                HapticTrack(
                    id = "h",
                    events = listOf(
                        Continuous(0.0, 1.0, intensity = 1.0, sharpness = 0.3, envelope = Envelope(attack = 0.5, sustain = 1.0)),
                    ),
                ),
            ),
        )
        val sketch = PatternSketch.of(swell, columns = 10)
        assertTrue(sketch.intensity[0] < sketch.intensity[2], "attack rises")
        assertTrue(sketch.intensity[2] < sketch.intensity[5], "attack keeps rising until the sustain")
        assertEquals(0.3, sketch.sharpness[5]!!, 1e-9)
    }

    @Test
    fun sweptPrimitivesRiseAndTexturesMove() {
        val toggleOn = PatternSketch.of(BuiltInPatterns.TOGGLE_ON, columns = 24)
        assertTrue(toggleOn.intensity[1] < toggleOn.intensity[6], "the slow rise rises")
        val rough = PatternSketch.of(FeelTestCatalog.find("texture-worley-rough")!!.pattern, columns = 24)
        assertTrue(rough.intensity.distinct().size > 4, "a texture's intensity curve shows in the sketch")
    }

    @Test
    fun mutedAndEmptyPatternsAreSilent() {
        val muted = HapticAudioPattern(
            name = "muted",
            tracks = listOf(HapticTrack(id = "h", muted = true, events = listOf(Transient(0.0, 1.0, 1.0)))),
        )
        val sketch = PatternSketch.of(muted, columns = 6)
        assertTrue(sketch.isSilent)
        assertEquals("▁▁▁▁▁▁", sketch.sparkline())
        assertTrue(sketch.sharpness.all { it == null })
        assertTrue(PatternSketch.of(HapticAudioPattern(name = "empty", tracks = emptyList())).isSilent)
    }

    @Test
    fun everyCatalogueEntrySketchesWithinRange() {
        for (entry in FeelTestCatalog.entries) {
            val sketch = PatternSketch.of(entry.pattern, columns = 32)
            assertTrue(!sketch.isSilent, "${entry.id} sketches as silent")
            assertTrue(sketch.intensity.all { it in 0.0..1.0 }, entry.id)
            assertTrue(sketch.sharpness.all { it == null || it in 0.0..1.0 }, entry.id)
            assertTrue(sketch.durationSeconds > 0.0, entry.id)
        }
    }

    // --- glances ------------------------------------------------------------------------

    private val renderer = DefaultPatternRenderer()

    private fun pathOf(pattern: HapticAudioPattern, caps: HapticCapabilities) =
        RenderPaths.of(pattern, renderer.scheduleHaptics(pattern, caps), caps)

    @Test
    fun renderPathMatchesThePlayersLadder() {
        assertEquals(RenderPath.PRIMITIVES, pathOf(BuiltInPatterns.TAP, HapticCapabilities.LRA_FULL))
        assertEquals(RenderPath.WAVEFORM, pathOf(BuiltInPatterns.SUCCESS, HapticCapabilities.LRA_FULL))
        assertEquals(RenderPath.PREDEFINED, pathOf(BuiltInPatterns.TAP, HapticCapabilities.ERM_BASIC))
        assertEquals(RenderPath.PREDEFINED, pathOf(BuiltInPatterns.SPIN_LOCK, HapticCapabilities.ERM_BASIC))
        assertEquals(RenderPath.WAVEFORM, pathOf(BuiltInPatterns.NOTIFICATION, HapticCapabilities.ERM_BASIC))
        assertEquals(RenderPath.NOTHING, pathOf(BuiltInPatterns.TAP, HapticCapabilities.NONE))
    }

    @Test
    fun discreteTapsUseAWaveformWhereAmplitudeCanCarryThem() {
        val amplitudeOnly = HapticCapabilities(true, true, emptySet(), false, ActuatorType.LRA)
        assertEquals(RenderPath.WAVEFORM, pathOf(BuiltInPatterns.TAP, amplitudeOnly))
    }

    @Test
    fun libraryGlanceCountsTheFeelTabsShelves() {
        val fresh = LibraryGlances.of(BuiltInPatterns.ALL, HapticCapabilities.LRA_FULL)
        assertEquals(
            listOf(LibraryShelf.YOURS to 0, LibraryShelf.STARTERS to 6, LibraryShelf.BUILT_INS to 15),
            fresh.byShelf,
        )
        assertEquals(21, fresh.total)

        val mine = BuiltInPatterns.TAP.copy(name = "Asha's doorbell")
        val glance = LibraryGlances.of(BuiltInPatterns.ALL + mine, HapticCapabilities.LRA_FULL)
        assertEquals(LibraryShelf.YOURS to 1, glance.byShelf.first())
        assertEquals(glance.total, glance.byShelf.sumOf { it.second })
        assertEquals(glance.total, glance.byPath.sumOf { it.second })
        assertTrue(!glance.yoursUnreadable && "Asha" !in glance.toString(), "counts only, never a name")

        assertEquals(listOf(RenderPath.NOTHING to 21), LibraryGlances.of(BuiltInPatterns.ALL, HapticCapabilities.NONE).byPath)
    }

    @Test
    fun anUnreadableLibraryIsNotCountedAsEmpty() {
        val glance = LibraryGlances.of(null, HapticCapabilities.LRA_FULL)
        assertTrue(glance.yoursUnreadable)
        assertEquals(21, glance.total)
    }

    @Test
    fun phoneGlanceUsesThePlayersHonestTiers() {
        assertEquals(HapticTier.PRIMITIVES, PhoneGlances.tierOf(HapticCapabilities.LRA_FULL))
        assertEquals(HapticTier.ON_OFF, PhoneGlances.tierOf(HapticCapabilities.ERM_BASIC))
        assertEquals(HapticTier.NONE, PhoneGlances.tierOf(HapticCapabilities.NONE))
        val amplitudeOnly = HapticCapabilities(true, true, emptySet(), false, ActuatorType.LRA)
        assertEquals(HapticTier.AMPLITUDE, PhoneGlances.tierOf(amplitudeOnly))

        val partial = HapticCapabilities(true, true, setOf(PrimitiveType.CLICK, PrimitiveType.TICK), false, ActuatorType.LRA)
        val glance = PhoneGlances.of(partial, listOf("CLICK"))
        assertEquals(8, glance.primitivesTotal)
        assertEquals(8, glance.primitiveRows.size)
        assertEquals(2, glance.primitiveRows.count { it.second })

        val absent = PhoneGlances.of(HapticCapabilities.NONE.copy(supportedPrimitives = setOf(PrimitiveType.CLICK)), listOf("CLICK"))
        assertTrue(absent.supportedPrimitives.isEmpty() && absent.supportedEffects.isEmpty() && !absent.hasAmplitudeControl)
    }
}
