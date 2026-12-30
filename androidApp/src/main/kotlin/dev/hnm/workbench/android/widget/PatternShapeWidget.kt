package dev.hnm.workbench.android.widget

import android.content.Context
import android.graphics.Bitmap
import android.widget.RemoteViews
import dev.hnm.workbench.android.R
import dev.hnm.workbench.core.library.FeelEntry
import dev.hnm.workbench.core.library.FeelTestCatalog
import dev.hnm.workbench.core.widget.DpSize
import dev.hnm.workbench.core.widget.PatternSketch
import dev.hnm.workbench.core.widget.RecentFeel
import dev.hnm.workbench.core.widget.RecentlyFelt
import dev.hnm.workbench.core.widget.WidgetPlans

/**
 * "Pattern shape": the intensity and sharpness of the pattern last felt, drawn by the app as one picture
 * whose alt text carries its numbers. A tap opens that pattern in the editor. Before anything has been
 * felt it says so instead of drawing a stand-in.
 */
class PatternShapeWidget : HnmWidgetProvider<PatternShapeWidget.Data?>() {

    class Data(val felt: RecentFeel, val entry: FeelEntry, val sketch: PatternSketch, val shape: Bitmap)

    override fun load(context: Context): Data? {
        val (felt, entry) = RecentlyFelt.resolve(RecentlyFeltStore(context).read(), FeelTestCatalog::find)
            .firstOrNull() ?: return null
        val sketch = PatternSketch.of(entry.pattern)
        return Data(felt, entry, sketch, ShapeBitmap.forWidget(context, sketch))
    }

    override fun sizes(measure: Measure, data: Data?): List<DpSize> =
        if (data == null) {
            nothingFeltSizes(measure)
        } else {
            WidgetPlans.summarySizes(measure.heights) + WidgetPlans.shapeSizes()
        }

    override fun views(context: Context, appWidgetId: Int, data: Data?, size: DpSize, measure: Measure): RemoteViews {
        if (data == null) {
            return nothingFelt(
                context, size, measure,
                body = context.getString(R.string.widget_shape_empty),
                tap = WidgetIntents.openScreen(context, appWidgetId, WidgetIntents.Screen.FEEL),
            )
        }
        val name = data.entry.name
        val felt = context.getString(R.string.widget_shape_felt_at, WidgetText.at(context, data.felt.feltAtEpochMillis))
        // The widget is one tap target, so TalkBack reads only this: the shape's numbers, when, and the tap.
        val description = WidgetText.sentences(
            context.getString(R.string.widget_shape_label),
            WidgetText.shapeFacts(context, name, data.sketch),
            felt,
            context.getString(R.string.widget_tap_open_editor),
        )
        val tap = WidgetIntents.openPattern(context, appWidgetId, data.entry.id)
        if (!WidgetPlans.holdsShape(size, measure.heights) && WidgetPlans.isRow(size)) {
            return RemoteViews(context.packageName, R.layout.widget_shape_row).apply {
                setTextViewText(R.id.shape_title, name)
                setImageViewBitmap(R.id.shape_image, data.shape)
                setContentDescription(android.R.id.background, description)
                setOnClickPendingIntent(android.R.id.background, tap)
            }
        }
        if (!WidgetPlans.holdsShape(size, measure.heights)) {
            return summary(context, size, measure, name, context.getString(R.string.widget_shape_label), description, tap)
        }
        val inner = size.width - 2 * WidgetPlans.PADDING
        val facts = context.getString(R.string.widget_two_parts, WidgetText.facts(context, data.sketch), felt)
        val plan = WidgetPlans.shape(
            size, measure.heights,
            legendFits = measure.fits(context.getString(R.string.widget_shape_legend), Measure.Style.LABEL, inner),
            factLines = measure.lines(facts, Measure.Style.LABEL, inner),
        )
        // More lines than this is a paragraph, not a caption.
        val showFacts = plan.factLines in 1..3
        return RemoteViews(context.packageName, R.layout.widget_shape).apply {
            setTextViewText(
                R.id.shape_title,
                measure.firstThatFits(Measure.Style.BODY_BOLD, inner, context.getString(R.string.widget_shape_title, name), name),
            )
            setImageViewBitmap(R.id.shape_image, data.shape)
            show(R.id.shape_legend, plan.legend)
            show(R.id.shape_facts, showFacts)
            setTextViewText(R.id.shape_facts, facts)
            setContentDescription(android.R.id.background, description)
            setOnClickPendingIntent(android.R.id.background, tap)
        }
    }
}
