package dev.hnm.workbench.android.widget

import android.content.Context
import android.util.TypedValue
import android.widget.RemoteViews
import dev.hnm.workbench.android.AndroidHaptics
import dev.hnm.workbench.android.R
import dev.hnm.workbench.core.ir.PrimitiveType
import dev.hnm.workbench.core.widget.DpSize
import dev.hnm.workbench.core.widget.HapticTier
import dev.hnm.workbench.core.widget.PhoneGlance
import dev.hnm.workbench.core.widget.PhoneGlances
import dev.hnm.workbench.core.widget.WidgetPlans

/**
 * "This phone's haptics": what the vibrator reports through the standard API, read by the same probe the
 * player uses: how many of the eight composition primitives it supports, its tier in the player's own honest
 * words, and (large) each primitive as a filled or hollow mark plus "yes" or "no", with amplitude control
 * and the predefined effects. No device model is shown.
 */
class PhoneHapticsWidget : HnmWidgetProvider<PhoneGlance>() {

    override fun load(context: Context): PhoneGlance {
        val vibrator = AndroidHaptics.vibrator(context)
        return PhoneGlances.of(AndroidHaptics.probe(vibrator), runCatching { AndroidHaptics.supportedEffects(vibrator) }.getOrDefault(emptyList()))
    }

    private fun value(context: Context, glance: PhoneGlance): String =
        if (glance.tier == HapticTier.NONE) {
            context.getString(R.string.widget_phone_value_none)
        } else {
            context.getString(R.string.widget_phone_value, glance.supportedPrimitives.size, glance.primitivesTotal)
        }

    /** What the count leaves unsaid; nothing when the count says it all. */
    private fun tier(context: Context, glance: PhoneGlance): String? = when (glance.tier) {
        HapticTier.PRIMITIVES, HapticTier.NONE -> null
        HapticTier.AMPLITUDE -> context.getString(R.string.widget_phone_tier_amplitude)
        HapticTier.ON_OFF -> context.getString(R.string.widget_phone_tier_on_off)
    }

    private fun name(primitive: PrimitiveType): String =
        primitive.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercaseChar() }

    private fun names(context: Context, glance: PhoneGlance, supported: Boolean): String =
        glance.primitiveRows.filter { it.second == supported }.joinToString(", ") { name(it.first) }
            .ifEmpty { context.getString(R.string.widget_none) }

    private fun amplitude(context: Context, glance: PhoneGlance): String =
        context.getString(if (glance.hasAmplitudeControl) R.string.widget_phone_amplitude_yes else R.string.widget_phone_amplitude_no)

    private fun effects(context: Context, glance: PhoneGlance): String =
        if (glance.supportedEffects.isEmpty()) {
            context.getString(R.string.widget_phone_effects_none)
        } else {
            context.getString(
                R.string.widget_phone_effects,
                glance.supportedEffects.joinToString(", ") { it.lowercase().replace('_', ' ') },
            )
        }

    override fun sizes(measure: Measure, data: PhoneGlance): List<DpSize> =
        WidgetPlans.summarySizes(measure.heights) + WidgetPlans.statSizes()

    override fun views(context: Context, appWidgetId: Int, data: PhoneGlance, size: DpSize, measure: Measure): RemoteViews {
        val none = data.tier == HapticTier.NONE
        val value = value(context, data)
        val fullLabel = context.getString(if (none) R.string.widget_phone_tier_none else R.string.widget_phone_primitives)
        val shortLabel = if (none) fullLabel else context.getString(R.string.widget_phone_primitives_short)
        val tap = WidgetIntents.openScreen(context, appWidgetId, WidgetIntents.Screen.DEVICE)
        val description = WidgetText.sentences(
            context.getString(R.string.widget_phone_value_label, value, fullLabel),
            tier(context, data),
            if (none) null else context.getString(R.string.widget_phone_supported, names(context, data, true)),
            if (none) null else context.getString(R.string.widget_phone_unsupported, names(context, data, false)),
            if (none) null else amplitude(context, data),
            if (none) null else effects(context, data),
            context.getString(R.string.widget_tap_open_device),
        )
        val inner = size.width - 2 * WidgetPlans.PADDING
        if (!WidgetPlans.holdsStat(size, measure.heights) && WidgetPlans.isRow(size)) {
            return RemoteViews(context.packageName, R.layout.widget_stat_row).apply {
                setTextViewText(R.id.stat_value, value)
                setTextViewText(R.id.stat_label, measure.firstThatFits(Measure.Style.LABEL, inner - ROW_VALUE, fullLabel, shortLabel))
                setContentDescription(android.R.id.background, description)
                setOnClickPendingIntent(android.R.id.background, tap)
            }
        }
        if (!WidgetPlans.holdsStat(size, measure.heights)) {
            val label = measure.firstThatFits(Measure.Style.LABEL, maxOf(size.width, WidgetPlans.NARROW) - 2 * WidgetPlans.PADDING, fullLabel, shortLabel)
            return summary(context, size, measure, value, label, description, tap)
        }
        val labelRoom = WidgetPlans.statLabelRoom(size, measure.heights).coerceAtMost(2)
        val label = if (measure.lines(fullLabel, Measure.Style.LABEL, inner) <= labelRoom) fullLabel else shortLabel
        val caption = tier(context, data)
        val parts = data.primitiveRows.map { (primitive, yes) ->
            context.getString(if (yes) R.string.widget_phone_primitive_yes else R.string.widget_phone_primitive_no, name(primitive))
        }
        val sentences = listOf(true, false).filter { yes -> data.primitiveRows.any { it.second == yes } }.map { yes ->
            context.getString(if (yes) R.string.widget_phone_supported else R.string.widget_phone_unsupported, names(context, data, yes))
        }
        val amplitude = amplitude(context, data)
        val effects = effects(context, data)
        val plan = WidgetPlans.stat(
            size, measure.heights,
            labelLines = measure.lines(label, Measure.Style.LABEL, inner).coerceAtMost(labelRoom),
            captionLines = caption?.let { measure.lines(it, Measure.Style.LABEL, inner) } ?: 0,
            partsFitTwoToARow = parts.all { measure.fits(it, Measure.Style.LABEL, (inner - COLUMN_GAP) / 2) },
            // Nothing to list when the phone reports no vibrator at all.
            partLines = if (none) Measure.NEVER else sentences.sumOf { measure.lines(it, Measure.Style.LABEL, inner) },
            amplitudeLines = if (none) 0 else measure.lines(amplitude, Measure.Style.LABEL, inner),
            effectLines = measure.lines(effects, Measure.Style.LABEL, inner),
        )
        return RemoteViews(context.packageName, R.layout.widget_stat).apply {
            setTextViewText(R.id.stat_value, value)
            setTextViewText(R.id.stat_label, label)
            show(R.id.stat_header, plan.header)
            setTextViewText(R.id.stat_caption, caption.orEmpty())
            show(R.id.stat_caption, plan.captionLines > 0)
            val grid = plan.partRow > 0 && !none
            show(R.id.stat_parts, grid)
            if (grid) {
                parts.forEachIndexed { i, part -> setTextViewText(PARTS[i], part) }
                PART_ROWS.forEach { setViewLayoutHeight(it, plan.partRow.toFloat(), TypedValue.COMPLEX_UNIT_DIP) }
            }
            show(R.id.stat_sentences, plan.partLines > 0)
            setTextViewText(R.id.stat_sentences, sentences.joinToString("\n"))
            setTextViewText(R.id.stat_amplitude, amplitude)
            show(R.id.stat_amplitude, plan.amplitudeLines > 0)
            setTextViewText(R.id.stat_effects, effects)
            show(R.id.stat_effects, plan.effectLines > 0)
            setContentDescription(android.R.id.background, description)
            setOnClickPendingIntent(android.R.id.background, tap)
        }
    }

    private companion object {
        const val COLUMN_GAP = 8

        /** Room the number takes beside its label in the one-row layout. */
        const val ROW_VALUE = 72
        val PARTS = intArrayOf(
            R.id.stat_part0, R.id.stat_part1, R.id.stat_part2, R.id.stat_part3,
            R.id.stat_part4, R.id.stat_part5, R.id.stat_part6, R.id.stat_part7,
        )
        val PART_ROWS = intArrayOf(R.id.stat_part_row0, R.id.stat_part_row1, R.id.stat_part_row2, R.id.stat_part_row3)
    }
}
