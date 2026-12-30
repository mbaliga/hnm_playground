package dev.hnm.workbench.core.widget

import kotlin.math.max
import kotlin.math.min

/** A size in density-independent pixels, the unit launchers report widget sizes in. */
data class DpSize(val width: Int, val height: Int) {
    fun fitsIn(other: DpSize): Boolean = width <= other.width && height <= other.height
}

/**
 * How tall one line of each text style is, in dp, at the text size the person chose. The widget measures
 * these on the phone, so every plan below holds at 100% and at 200% alike.
 */
data class LineHeights(val label: Int, val body: Int, val title: Int, val value: Int)

/**
 * What each home-screen widget draws at a given size. A widget sends the launcher one layout for each size the
 * launcher says it uses, and one for each size in the lists here for whatever comes next; the launcher picks
 * the closest that fits, so whatever a plan admits at a size has room there. Text is dropped whole, in order
 * of worth, rather than shortened: nothing here ever plans half a line.
 */
object WidgetPlans {

    const val TOUCH = 48
    const val PADDING = 10
    private const val GAP = 4

    /** Widths that change a layout: the narrowest allowed, two cells and up, then three cells and up. */
    const val NARROW = 110
    const val WIDE = 200

    // --- summary: one or two lines, for anything too small for the widget's own layout ---

    fun summarySizes(t: LineHeights): List<DpSize> =
        listOf(DpSize(40, 40), DpSize(40, max(40, summaryHeight(t)))).distinct()

    fun summaryHasSubtitle(height: Int, t: LineHeights): Boolean = height >= summaryHeight(t)

    private fun summaryHeight(t: LineHeights) = 4 + t.body + t.label

    // --- effect pads ---

    /** [count] pads in [columns] columns. */
    enum class Pads(val count: Int, val columns: Int, val rows: Int, val header: Boolean) {
        ONE(1, 1, 1, false),
        STRIP(2, 2, 1, false),
        STACK(2, 1, 2, false),
        GRID(4, 2, 2, false),
        FULL(6, 2, 3, true),
    }

    /** A pad holds its drawn shape and its name, and is never less than a finger tall. */
    private fun padHeight(t: LineHeights) = max(TOUCH, 16 + t.body + 4)

    fun padsSize(layout: Pads, t: LineHeights): DpSize = when (layout) {
        Pads.ONE -> DpSize(40, 40)
        Pads.STRIP -> DpSize(WIDE, 40)
        else -> DpSize(
            if (layout == Pads.STACK) NARROW else WIDE,
            PADDING + (if (layout.header) t.label + 2 else 0) + layout.rows * padHeight(t) + (layout.rows - 1) * GAP,
        )
    }

    /** The most pads that fit whole. */
    fun pads(size: DpSize, t: LineHeights): Pads =
        Pads.entries.last { it == Pads.ONE || padsSize(it, t).fitsIn(size) }

    fun padsSizes(t: LineHeights): List<DpSize> =
        listOf(DpSize(40, 40), DpSize(40, 72), DpSize(WIDE, 40), DpSize(WIDE, 72)) +
            listOf(Pads.STACK, Pads.GRID, Pads.FULL).map { padsSize(it, t) }

    /** Room for a pad's name when the widget is [width] wide. */
    fun padLabelWidth(layout: Pads, width: Int): Int =
        (width - 2 * PADDING - (layout.columns - 1) * GAP) / layout.columns - 8

    /** The drawn shape needs its own line; a strip too short for both shows names alone. */
    fun padShowsShape(layout: Pads, height: Int, t: LineHeights): Boolean =
        layout.rows > 1 || height >= 16 + t.body + 8

    // --- pattern of the day ---

    enum class CardLayout {
        /** Name and date beside a button. */
        ROW,

        /** Two cells wide: everything stacked, the button across the bottom. */
        TALL,

        /** Everything: description, how it plays here, its shape, two buttons. */
        FULL,
    }

    data class Card(val layout: CardLayout, val titleLines: Int = 1, val bodyLines: Int = 0, val metaLines: Int = 0, val image: Boolean = false)

    fun cardSizes(): List<DpSize> =
        listOf(DpSize(WIDE, 50), DpSize(NARROW, 160), DpSize(NARROW, 205)) +
            listOf(96, 130, 180, 215, 260, 330).map { DpSize(WIDE, it) }

    /** Whether [size] holds a card at all; anything less is a summary. */
    fun holdsCard(size: DpSize, t: LineHeights): Boolean =
        DpSize(WIDE, 50).fitsIn(size) || DpSize(NARROW, 2 * PADDING + t.label + 2 * t.title + TOUCH + 8).fitsIn(size)

    /** Lines a text needs across the whole card, and in a [CardLayout.ROW] next to the button. */
    data class Need(val full: Int, val besideButton: Int = full)

    fun card(size: DpSize, t: LineHeights, title: Need, body: Need, metaLines: Int): Card {
        val room = size.height - 2 * PADDING
        if (size.width < WIDE) {
            val rest = room - t.label - title.full * t.title - TOUCH - 8
            return Card(CardLayout.TALL, titleLines = title.full, image = rest >= MIN_IMAGE)
        }
        val fixed = t.label + title.full * t.title + TOUCH + 10
        var bodyLines = body.full
        var rest = room - fixed - bodyLines * t.body
        if (rest < 0) {
            val titleLines = if (title.besideButton > 1 && room >= t.label + 2 * t.title) 2 else 1
            val fits = room - t.label - titleLines * t.title - 4 >= body.besideButton * t.body
            // Tall enough for the picture but not the words: large text, usually. The picture says more than a gap.
            if (fits || room - fixed < MIN_IMAGE) return Card(CardLayout.ROW, titleLines, if (fits) body.besideButton else 0)
            bodyLines = 0
            rest = room - fixed
        }
        val meta = if (rest >= metaLines * t.label + 2 + if (bodyLines == 0) MIN_IMAGE else 0) metaLines else 0
        if (meta > 0) rest -= meta * t.label + 2
        return Card(CardLayout.FULL, title.full, bodyLines, meta, image = rest >= MIN_IMAGE)
    }

    /** The date sits above the name in a row only where both lines fit. */
    fun rowShowsDate(size: DpSize, t: LineHeights): Boolean = size.height >= t.label + t.title

    /** Below this a drawn shape is a smear. */
    private const val MIN_IMAGE = 32

    // --- pattern shape ---

    data class Shape(val legend: Boolean, val factLines: Int)

    fun shapeSizes(): List<DpSize> =
        listOf(DpSize(WIDE, 40)) + listOf(80, 170, 215).map { DpSize(NARROW, it) } +
            listOf(80, 130, 180, 215, 330).map { DpSize(WIDE, it) }

    /** One short row: the name beside its picture. */
    fun isRow(size: DpSize): Boolean = size.width >= WIDE

    fun holdsShape(size: DpSize, t: LineHeights): Boolean =
        size.width >= NARROW && size.height >= 2 * PADDING + t.body + GAP + MIN_IMAGE

    /** The picture keeps the lion's share; the legend, then the numbers, come in as there is room. */
    fun shape(size: DpSize, t: LineHeights, legendFits: Boolean, factLines: Int): Shape {
        var rest = size.height - 2 * PADDING - t.body - GAP
        val legend = legendFits && rest - t.label - 2 >= 56
        if (legend) rest -= t.label + 2
        val facts = if (rest - factLines * t.label - 2 >= 64) factLines else 0
        return Shape(legend, facts)
    }

    // --- nothing felt yet ---

    fun emptySizes(): List<DpSize> =
        listOf(NARROW, WIDE).flatMap { w -> listOf(76, 110, 170, 215).map { DpSize(w, it) } }

    fun holdsEmpty(size: DpSize, t: LineHeights, titleLines: Int): Boolean =
        size.width >= NARROW && size.height - 2 * PADDING >= titleLines * t.title

    fun emptyShowsBody(size: DpSize, t: LineHeights, titleLines: Int, bodyLines: Int): Boolean =
        size.height - 2 * PADDING >= titleLines * t.title + GAP + bodyLines * t.label

    // --- lists ---

    const val MAX_ROWS = 5
    private const val LIST_PADDING = 6
    private const val MAX_ROW = 62

    data class Rows(val count: Int, val rowHeight: Int)

    /** Room for a name and its second line, or a long name over two. */
    private fun minRow(t: LineHeights) = max(TOUCH, 2 * t.body)

    private fun listChrome(t: LineHeights) = 2 * LIST_PADDING + t.label

    /** One size per extra row at two widths, plus the two common tall ones, so rows spread to fill them. */
    fun listSizes(t: LineHeights): List<DpSize> {
        val heights = (1..MAX_ROWS).map { listChrome(t) + it * minRow(t) } + listOf(215, 330).filter { rows(it, t).count > 0 }
        return listOf(NARROW, WIDE).flatMap { w -> heights.distinct().sorted().map { DpSize(w, it) } }
    }

    fun holdsList(size: DpSize, t: LineHeights): Boolean = size.width >= NARROW && rows(size.height, t).count > 0

    fun rows(height: Int, t: LineHeights): Rows {
        val room = height - listChrome(t)
        val count = min(MAX_ROWS, room / minRow(t)).coerceAtLeast(0)
        return Rows(count, if (count == 0) 0 else min(max(MAX_ROW, minRow(t)), room / count))
    }

    // --- this phone's haptics ---

    data class Stat(
        val header: Boolean,
        val captionLines: Int,
        /** Height of each of the four rows of named parts; 0 leaves them out. */
        val partRow: Int,
        /** Lines for the same parts as sentences, where their names don't fit two to a row. */
        val partLines: Int,
        val amplitudeLines: Int,
        val effectLines: Int,
    )

    fun statSizes(): List<DpSize> =
        listOf(DpSize(WIDE, 40)) + listOf(90, 130, 215).map { DpSize(NARROW, it) } +
            listOf(90, 130, 180, 215, 260, 330).map { DpSize(WIDE, it) }

    fun holdsStat(size: DpSize, t: LineHeights): Boolean =
        size.width >= NARROW && size.height - 2 * PADDING >= max(56, t.value + t.label)

    /** Lines of label that fit under the number. */
    fun statLabelRoom(size: DpSize, t: LineHeights): Int = (size.height - 2 * PADDING - t.value) / t.label

    /** The number and its label always; then, while there is room, the rest in order of worth. */
    fun stat(
        size: DpSize,
        t: LineHeights,
        labelLines: Int,
        captionLines: Int,
        partsFitTwoToARow: Boolean,
        partLines: Int,
        amplitudeLines: Int,
        effectLines: Int,
    ): Stat {
        var rest = size.height - 2 * PADDING - t.value - labelLines * t.label
        fun take(height: Int): Boolean = (rest >= height).also { if (it) rest -= height }
        val header = take(t.label + 2)
        val caption = if (captionLines > 0 && take(captionLines * t.label + 2)) captionLines else 0
        var partRow = 0
        var sentences = 0
        if (size.width >= WIDE) {
            if (partsFitTwoToARow) {
                if (take(4 * t.label + 6)) partRow = t.label
            } else if (take(partLines * t.label + 6)) {
                sentences = partLines
            }
        }
        val amplitude = if (amplitudeLines > 0 && take(amplitudeLines * t.label + 6)) amplitudeLines else 0
        val effects = if (amplitude > 0 && take(effectLines * t.label)) effectLines else 0
        if (partRow > 0) partRow += min(20, rest / 4)
        return Stat(header, caption, partRow, sentences, amplitude, effects)
    }
}
