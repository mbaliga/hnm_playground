package dev.hnm.workbench.android.widget

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.widget.RemoteViews
import dev.hnm.workbench.android.AndroidHaptics
import dev.hnm.workbench.android.R
import dev.hnm.workbench.core.dsp.DefaultPatternRenderer
import dev.hnm.workbench.core.library.FeelEntry
import dev.hnm.workbench.core.widget.DpSize
import dev.hnm.workbench.core.widget.PatternOfTheDay
import dev.hnm.workbench.core.widget.PatternSketch
import dev.hnm.workbench.core.widget.RenderPath
import dev.hnm.workbench.core.widget.RenderPaths
import dev.hnm.workbench.core.widget.WidgetPlans

/**
 * "Pattern of the day": one of the app's patterns per local day, its description, how this phone will play
 * it, its shape, and buttons to feel it or open it in the editor. It redraws at local midnight (an inexact
 * alarm) and prints the date it is for at every size, so a late redraw is visible as such.
 */
class PatternOfDayWidget : HnmWidgetProvider<PatternOfDayWidget.Data>() {

    class Data(
        val entry: FeelEntry,
        val date: String,
        val sketch: PatternSketch,
        val path: RenderPath,
        val shape: Bitmap,
    )

    override fun load(context: Context): Data {
        val day = HnmWidgets.localEpochDay()
        val entry = checkNotNull(PatternOfTheDay.pick(day)) { "the catalogue has no pattern of the day" }
        val capabilities = AndroidHaptics.probe(AndroidHaptics.vibrator(context))
        val commands = DefaultPatternRenderer().scheduleHaptics(entry.pattern, capabilities)
        val sketch = PatternSketch.of(entry.pattern)
        return Data(
            entry, WidgetText.day(day), sketch,
            RenderPaths.of(entry.pattern, commands, capabilities),
            ShapeBitmap.forWidget(context, sketch),
        )
    }

    override fun afterRender(context: Context) = HnmWidgets.scheduleNextDay(context)

    override fun onDisabled(context: Context) {
        HnmWidgets.cancelNextDay(context)
        super.onDisabled(context)
    }

    override fun sizes(measure: Measure, data: Data): List<DpSize> =
        WidgetPlans.summarySizes(measure.heights) + WidgetPlans.cardSizes()

    override fun views(context: Context, appWidgetId: Int, data: Data, size: DpSize, measure: Measure): RemoteViews {
        val name = data.entry.name
        val feel = WidgetIntents.feel(context, appWidgetId, WidgetIntents.SLOT_FEEL_MAIN, data.entry.id)
        if (!WidgetPlans.holdsCard(size, measure.heights)) {
            return summary(
                context, size, measure,
                title = name,
                // The date it is for, so a late midnight redraw shows at this size too.
                subtitle = data.date,
                description = context.getString(R.string.widget_daily_small_cd, data.date, name),
                tap = feel,
            )
        }
        val inner = size.width - 2 * WidgetPlans.PADDING
        val button = context.getString(R.string.widget_daily_feel)
        val besideButton = inner - BUTTON_CHROME - measuredWidth(measure, button)
        val meta = context.getString(
            R.string.widget_three_parts,
            WidgetText.path(context, data.path),
            WidgetText.events(context, data.sketch.eventCount),
            WidgetText.duration(context, data.sketch.durationSeconds),
        )
        val plan = WidgetPlans.card(
            size, measure.heights,
            title = WidgetPlans.Need(
                measure.lines(name, Measure.Style.TITLE, inner).coerceAtMost(2),
                measure.lines(name, Measure.Style.TITLE, besideButton),
            ),
            body = WidgetPlans.Need(
                measure.lines(data.entry.description, Measure.Style.BODY, inner),
                measure.lines(data.entry.description, Measure.Style.BODY, besideButton),
            ),
            metaLines = measure.lines(meta, Measure.Style.LABEL, inner),
        )
        val row = plan.layout == WidgetPlans.CardLayout.ROW
        val full = plan.layout == WidgetPlans.CardLayout.FULL
        val dated = context.getString(R.string.widget_daily_label_dated, data.date)
        val facts = WidgetText.shapeFacts(context, name, data.sketch)
        // The card is one tap target, so TalkBack reads only its description: it carries what the card shows.
        val description = WidgetText.sentences(
            context.getString(R.string.widget_daily_card_cd, data.date, name),
            data.entry.description,
            facts.takeIf { plan.image },
            context.getString(R.string.widget_daily_plays_cd, WidgetText.path(context, data.path)).takeIf { plan.metaLines > 0 },
            context.getString(R.string.widget_tap_open_editor),
        )
        val layout = when (plan.layout) {
            WidgetPlans.CardLayout.ROW -> R.layout.widget_card_row
            WidgetPlans.CardLayout.TALL -> R.layout.widget_card_tall
            WidgetPlans.CardLayout.FULL -> R.layout.widget_card_full
        }
        return RemoteViews(context.packageName, layout).apply {
            setTextViewText(R.id.card_label, measure.firstThatFits(Measure.Style.LABEL, if (row) besideButton else inner, dated, data.date))
            show(R.id.card_label, !row || WidgetPlans.rowShowsDate(size, measure.heights))
            setTextViewText(R.id.card_title, name)
            setInt(R.id.card_title, "setMaxLines", plan.titleLines)
            setContentDescription(android.R.id.background, description)
            setOnClickPendingIntent(android.R.id.background, WidgetIntents.openPattern(context, appWidgetId, data.entry.id))
            setContentDescription(R.id.card_feel, context.getString(R.string.widget_daily_feel_cd, name))
            setOnClickPendingIntent(R.id.card_feel, feel)
            if (row || full) {
                setTextViewText(R.id.card_body, data.entry.description)
                setInt(R.id.card_body, "setMaxLines", maxOf(1, plan.bodyLines))
                show(R.id.card_body, plan.bodyLines > 0)
            }
            if (!row) {
                setImageViewBitmap(R.id.card_image, data.shape)
                // Kept in place when there is no room for it: it is what holds the button at the bottom.
                setViewVisibility(R.id.card_image, if (plan.image) View.VISIBLE else View.INVISIBLE)
            }
            if (full) {
                setTextViewText(R.id.card_meta, meta)
                show(R.id.card_meta, plan.metaLines > 0)
                setContentDescription(R.id.card_open, context.getString(R.string.widget_daily_open_cd, name))
                setOnClickPendingIntent(R.id.card_open, WidgetIntents.openPattern(context, appWidgetId, data.entry.id))
            }
        }
    }

    private fun measuredWidth(measure: Measure, text: String): Int =
        (WidgetPlans.TOUCH - BUTTON_PADDING..160).first { measure.fits(text, Measure.Style.BODY, it) || it == 160 }

    private companion object {
        /** `HnmWidget.Button`'s own padding, then the gap before it. */
        const val BUTTON_PADDING = 24
        const val BUTTON_CHROME = BUTTON_PADDING + 8
    }
}
