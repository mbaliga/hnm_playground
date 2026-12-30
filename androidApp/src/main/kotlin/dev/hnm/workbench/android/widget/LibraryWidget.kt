package dev.hnm.workbench.android.widget

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import dev.hnm.workbench.android.AndroidHaptics
import dev.hnm.workbench.android.AndroidWorkspaceStore
import dev.hnm.workbench.android.R
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.widget.DpSize
import dev.hnm.workbench.core.widget.LibraryGlance
import dev.hnm.workbench.core.widget.LibraryGlances
import dev.hnm.workbench.core.widget.LibraryShelf
import dev.hnm.workbench.core.widget.WidgetPlans
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * "Library at a glance": how many effects are on each shelf of the Feel tab, then how this phone plays them
 * (native primitives, predefined effects or an amplitude waveform, each counted by running the renderer's
 * own schedule against this phone's probe). Counts only: the names of a person's own effects never appear.
 */
class LibraryWidget : HnmWidgetProvider<LibraryGlance>() {

    override fun load(context: Context): LibraryGlance =
        LibraryGlances.of(saved(context), AndroidHaptics.probe(AndroidHaptics.vibrator(context)))

    /** The saved library, copied on the main thread because that is where the app changes it; null if unreadable. */
    private fun saved(context: Context): List<HapticAudioPattern>? {
        val store = AndroidWorkspaceStore.get(context)
        val copy = FutureTask { if (store.needsRecovery) null else store.library.all() }
        Handler(Looper.getMainLooper()).post(copy)
        return copy.get(5, TimeUnit.SECONDS)
    }

    override fun sizes(measure: Measure, data: LibraryGlance): List<DpSize> =
        WidgetPlans.summarySizes(measure.heights) + WidgetPlans.listSizes(measure.heights)

    override fun views(context: Context, appWidgetId: Int, data: LibraryGlance, size: DpSize, measure: Measure): RemoteViews {
        val count = context.resources.getQuantityString(R.plurals.widget_library_count, data.total, data.total)
        val tap = WidgetIntents.openScreen(context, appWidgetId, WidgetIntents.Screen.FEEL)
        val name = context.getString(R.string.widget_library_label)
        val description = WidgetText.sentences(name, count, context.getString(R.string.widget_tap_open_feel))
        if (!WidgetPlans.holdsList(size, measure.heights)) {
            return summary(context, size, measure, title = count, subtitle = name, description = description, tap = tap)
        }
        val shelves = data.byShelf.map { (shelf, n) ->
            val unreadable = shelf == LibraryShelf.YOURS && data.yoursUnreadable
            Line(
                WidgetText.shelf(context, shelf),
                context.getString(if (unreadable) R.string.widget_library_unreadable else R.string.widget_library_shelf_meta),
                if (unreadable) context.getString(R.string.widget_library_unknown) else n.toString(),
            )
        }
        val paths = data.byPath.map { (path, n) ->
            Line(WidgetText.path(context, path), context.getString(R.string.widget_library_path_meta), n.toString())
        }
        return ListRows.draw(
            context, size, measure,
            header = listOf(context.getString(R.string.widget_two_parts, name, count), count),
            description = description,
            tap = tap,
            rows = (shelves + paths).map {
                ListRows.Row(it.title, listOf(it.meta), it.count, context.getString(R.string.widget_library_row_cd, it.title, it.meta, it.count), tap)
            },
        )
    }

    private class Line(val title: String, val meta: String, val count: String)
}
