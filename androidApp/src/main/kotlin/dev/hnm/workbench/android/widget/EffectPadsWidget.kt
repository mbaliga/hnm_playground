package dev.hnm.workbench.android.widget

import android.content.Context
import android.graphics.Bitmap
import android.util.TypedValue
import android.widget.RemoteViews
import dev.hnm.workbench.android.R
import dev.hnm.workbench.core.library.FeelEntry
import dev.hnm.workbench.core.widget.DpSize
import dev.hnm.workbench.core.widget.EffectPads
import dev.hnm.workbench.core.widget.PatternSketch
import dev.hnm.workbench.core.widget.WidgetPlans
import dev.hnm.workbench.core.widget.WidgetPlans.Pads

/**
 * "Effect pads": one to six built-in patterns as buttons, each with its shape. A tap opens the
 * translucent [dev.hnm.workbench.android.FeelActivity], because a background app's touch-feedback
 * vibration is dropped on Android 12+.
 */
class EffectPadsWidget : HnmWidgetProvider<List<EffectPadsWidget.Pad>>() {

    class Pad(val entry: FeelEntry, val shape: Bitmap)

    override fun load(context: Context): List<Pad> =
        EffectPads.pads(Pads.FULL.count).map { Pad(it, ShapeBitmap.bars(context, PatternSketch.of(it.pattern, columns = 8))) }

    override fun sizes(measure: Measure, data: List<Pad>): List<DpSize> = WidgetPlans.padsSizes(measure.heights)

    override fun views(context: Context, appWidgetId: Int, data: List<Pad>, size: DpSize, measure: Measure): RemoteViews {
        val layout = WidgetPlans.pads(size, measure.heights)
        val views = RemoteViews(
            context.packageName,
            when (layout) {
                Pads.ONE, Pads.STRIP -> R.layout.widget_pads_strip
                Pads.STACK -> R.layout.widget_pads_stack
                Pads.GRID -> R.layout.widget_pads_grid
                Pads.FULL -> R.layout.widget_pads_full
            },
        )
        val shapes = WidgetPlans.padShowsShape(layout, size.height, measure.heights)
        // The smallest listed size stands for "anything this small"; no widget is really narrower than two cells.
        val labelWidth = WidgetPlans.padLabelWidth(layout, maxOf(size.width, WidgetPlans.NARROW))
        val shown = data.take(layout.count)
        val sp = if (shown.all { measure.fits(it.entry.name, Measure.Style.BODY, labelWidth) }) 14f else 12f
        // One pad and two share a layout, and a launcher redraws over the view it had: hide what isn't shown.
        if (layout == Pads.ONE) views.show(PADS[1], false)
        for ((i, pad) in shown.withIndex()) {
            views.show(PADS[i], true)
            views.show(SHAPES[i], shapes)
            views.setImageViewBitmap(SHAPES[i], pad.shape)
            views.setTextViewText(LABELS[i], pad.entry.name)
            views.setTextViewTextSize(LABELS[i], TypedValue.COMPLEX_UNIT_SP, sp)
            views.setContentDescription(PADS[i], context.getString(R.string.widget_pad_cd, pad.entry.name))
            views.setOnClickPendingIntent(PADS[i], WidgetIntents.feel(context, appWidgetId, i, pad.entry.id))
        }
        return views
    }

    private companion object {
        val PADS = intArrayOf(R.id.pad0, R.id.pad1, R.id.pad2, R.id.pad3, R.id.pad4, R.id.pad5)
        val SHAPES = intArrayOf(R.id.pad0_shape, R.id.pad1_shape, R.id.pad2_shape, R.id.pad3_shape, R.id.pad4_shape, R.id.pad5_shape)
        val LABELS = intArrayOf(R.id.pad0_label, R.id.pad1_label, R.id.pad2_label, R.id.pad3_label, R.id.pad4_label, R.id.pad5_label)
    }
}
