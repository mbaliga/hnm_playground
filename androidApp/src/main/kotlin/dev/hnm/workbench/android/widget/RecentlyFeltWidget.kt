package dev.hnm.workbench.android.widget

import android.content.Context
import android.widget.RemoteViews
import dev.hnm.workbench.android.R
import dev.hnm.workbench.core.library.FeelEntry
import dev.hnm.workbench.core.library.FeelTestCatalog
import dev.hnm.workbench.core.widget.DpSize
import dev.hnm.workbench.core.widget.RecentFeel
import dev.hnm.workbench.core.widget.RecentlyFelt
import dev.hnm.workbench.core.widget.WidgetPlans

/**
 * "Recently felt": the last one to five of the app's own patterns felt in the app or from a widget, newest
 * first, each with the date and time it was felt (absolute, so it stays true without a redraw). A row plays
 * its pattern again. No counts or streaks: it is a shortcut, not a record.
 */
class RecentlyFeltWidget : HnmWidgetProvider<List<Pair<RecentFeel, FeelEntry>>>() {

    override fun load(context: Context): List<Pair<RecentFeel, FeelEntry>> =
        RecentlyFelt.resolve(RecentlyFeltStore(context).read(), FeelTestCatalog::find)

    override fun sizes(measure: Measure, data: List<Pair<RecentFeel, FeelEntry>>): List<DpSize> =
        if (data.isEmpty()) {
            nothingFeltSizes(measure)
        } else {
            WidgetPlans.summarySizes(measure.heights) + WidgetPlans.listSizes(measure.heights)
        }

    override fun views(
        context: Context,
        appWidgetId: Int,
        data: List<Pair<RecentFeel, FeelEntry>>,
        size: DpSize,
        measure: Measure,
    ): RemoteViews {
        val openFeel = WidgetIntents.openScreen(context, appWidgetId, WidgetIntents.Screen.FEEL)
        if (data.isEmpty()) {
            return nothingFelt(context, size, measure, body = context.getString(R.string.widget_recent_empty), tap = openFeel)
        }
        if (!WidgetPlans.holdsList(size, measure.heights)) {
            val (felt, entry) = data.first()
            return summary(
                context, size, measure,
                title = entry.name,
                subtitle = context.getString(R.string.widget_recent_name),
                description = rowDescription(context, felt, entry),
                tap = WidgetIntents.feel(context, appWidgetId, 0, entry.id),
            )
        }
        return ListRows.draw(
            context, size, measure,
            header = listOf(context.getString(R.string.widget_recent_name)),
            description = context.getString(R.string.widget_tap_open_feel),
            tap = openFeel,
            rows = data.mapIndexed { i, (felt, entry) ->
                val at = WidgetText.at(context, felt.feltAtEpochMillis)
                ListRows.Row(
                    title = entry.name,
                    metas = listOf(
                        context.getString(R.string.widget_two_parts, WidgetText.kind(context, entry.kind), at),
                        at,
                        WidgetText.date(context, felt.feltAtEpochMillis),
                    ),
                    trailing = context.getString(R.string.widget_recent_play),
                    description = rowDescription(context, felt, entry),
                    tap = WidgetIntents.feel(context, appWidgetId, i, entry.id),
                )
            },
        )
    }

    /** What a row shows, for TalkBack: its name, where it comes from and when it was felt. */
    private fun rowDescription(context: Context, felt: RecentFeel, entry: FeelEntry): String = context.getString(
        R.string.widget_recent_row_cd,
        entry.name,
        WidgetText.kind(context, entry.kind),
        WidgetText.at(context, felt.feltAtEpochMillis),
    )
}
