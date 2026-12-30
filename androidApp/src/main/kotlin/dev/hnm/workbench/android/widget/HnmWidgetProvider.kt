package dev.hnm.workbench.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import dev.hnm.workbench.android.R
import dev.hnm.workbench.core.widget.DpSize
import dev.hnm.workbench.core.widget.WidgetPlans

/**
 * Shared plumbing for the app's widgets. Data is loaded once per update on [HnmWidgets.executor]
 * (inside `goAsync`, so the receiver stays alive), then each instance gets one size-mapped
 * [RemoteViews]: a layout for each size the launcher says it uses, and for a list of common ones, so a
 * resize has something that fits before the exact layout arrives. A failure draws the error state in words instead of a blank tile.
 */
abstract class HnmWidgetProvider<T> : AppWidgetProvider() {

    /** Reads the app's data for this widget. Runs on a background thread. */
    protected abstract fun load(context: Context): T

    /** Common sizes worth a layout of their own, smallest first, one of them small enough for any cell. */
    internal abstract fun sizes(measure: Measure, data: T): List<DpSize>

    /** The layout for [size]: one of [sizes], or whatever the launcher uses. */
    internal abstract fun views(context: Context, appWidgetId: Int, data: T, size: DpSize, measure: Measure): RemoteViews

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        renderAsync(context, appWidgetIds)
    }

    /** The person resized it, or turned the phone: draw for the new size. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        renderAsync(context, intArrayOf(appWidgetId))
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            HnmWidgets.ACTION_REFRESH,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            -> {
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(context, javaClass))
                if (ids.isNotEmpty()) renderAsync(context, ids)
            }
            else -> super.onReceive(context, intent)
        }
    }

    private fun renderAsync(context: Context, appWidgetIds: IntArray) {
        val app = context.applicationContext
        val pending = goAsync()
        HnmWidgets.executor.execute {
            try {
                val manager = AppWidgetManager.getInstance(app)
                val data = runCatching { load(app) }
                    .onFailure { Log.w(TAG, "${javaClass.simpleName}: could not read widget data", it) }
                for (id in appWidgetIds) {
                    val views = data.mapCatching { sized(app, id, it) }
                        .onFailure { Log.w(TAG, "${javaClass.simpleName}: could not draw widget", it) }
                        .getOrElse { error(app, id) }
                    // An update can still be refused (e.g. too large); fall back to the error state.
                    runCatching { manager.updateAppWidget(id, views) }
                        .onFailure {
                            Log.w(TAG, "${javaClass.simpleName}: launcher refused the update", it)
                            runCatching { manager.updateAppWidget(id, error(app, id)) }
                        }
                }
                runCatching { afterRender(app) }
            } finally {
                pending.finish()
            }
        }
    }

    /** Hook for scheduling the next boundary redraw after an update. */
    protected open fun afterRender(context: Context) = Unit

    private fun sized(context: Context, appWidgetId: Int, data: T): RemoteViews {
        val measure = Measure(context)
        return bySize(reported(context, appWidgetId), sizes(measure, data)) { views(context, appWidgetId, data, it, measure) }
    }

    /** The sizes the launcher shows this widget at, usually one per orientation; empty if it doesn't say. */
    private fun reported(context: Context, appWidgetId: Int): List<SizeF> = runCatching {
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
        } else {
            @Suppress("DEPRECATION")
            options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
        }.orEmpty().filter { it.width >= 1f && it.height >= 1f }
    }.getOrDefault(emptyList())

    private fun bySize(reported: List<SizeF>, common: List<DpSize>, draw: (DpSize) -> RemoteViews): RemoteViews {
        val all = reported.map { it to DpSize(it.width.toInt(), it.height.toInt()) } +
            common.map { SizeF(it.width.toFloat(), it.height.toFloat()) to it }
        return RemoteViews(all.distinctBy { it.first }.take(MAX_LAYOUTS).associate { (key, size) -> key to draw(size) })
    }

    private fun error(context: Context, appWidgetId: Int): RemoteViews {
        val measure = Measure(context)
        return bySize(emptyList(), WidgetPlans.summarySizes(measure.heights)) { size ->
            summary(
                context, size, measure,
                title = context.getString(R.string.widget_error_title),
                subtitle = context.getString(R.string.widget_error_subtitle),
                description = context.getString(R.string.widget_error_cd),
                tap = WidgetIntents.openScreen(context, appWidgetId, WidgetIntents.Screen.FEEL),
            )
        }
    }

    /** One or two lines and one tap target covering the whole widget, for sizes too small for more. */
    internal fun summary(
        context: Context,
        size: DpSize,
        measure: Measure,
        title: CharSequence,
        subtitle: CharSequence,
        description: CharSequence,
        tap: PendingIntent,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.widget_summary).apply {
        setTextViewText(R.id.summary_title, title)
        setTextViewText(R.id.summary_subtitle, subtitle)
        show(R.id.summary_subtitle, WidgetPlans.summaryHasSubtitle(size.height, measure.heights))
        setContentDescription(android.R.id.background, description)
        setOnClickPendingIntent(android.R.id.background, tap)
    }

    /** "Nothing felt yet", and what to do about it where there is room to say so whole. */
    internal fun nothingFelt(
        context: Context,
        size: DpSize,
        measure: Measure,
        body: String,
        tap: PendingIntent,
    ): RemoteViews {
        val title = context.getString(R.string.widget_nothing_felt)
        val description = WidgetText.sentences(title, body, context.getString(R.string.widget_tap_open_feel))
        val inner = size.width - 2 * WidgetPlans.PADDING
        val titleLines = measure.lines(title, Measure.Style.TITLE, inner)
        if (!WidgetPlans.holdsEmpty(size, measure.heights, titleLines)) {
            return summary(context, size, measure, title, context.getString(R.string.widget_open_feel), description, tap)
        }
        val showBody = WidgetPlans.emptyShowsBody(size, measure.heights, titleLines, measure.lines(body, Measure.Style.LABEL, inner))
        return RemoteViews(context.packageName, R.layout.widget_empty).apply {
            setTextViewText(R.id.empty_title, title)
            setTextViewText(R.id.empty_body, body)
            show(R.id.empty_body, showBody)
            setContentDescription(android.R.id.background, description)
            setOnClickPendingIntent(android.R.id.background, tap)
        }
    }

    internal fun nothingFeltSizes(measure: Measure): List<DpSize> =
        WidgetPlans.summarySizes(measure.heights) + WidgetPlans.emptySizes()

    private companion object {
        const val TAG = "HnmWidgets"

        /** The system refuses a size-mapped widget with more. */
        const val MAX_LAYOUTS = 16
    }
}

internal fun RemoteViews.show(id: Int, visible: Boolean) = setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)
