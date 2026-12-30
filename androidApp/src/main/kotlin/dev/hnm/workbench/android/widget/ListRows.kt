package dev.hnm.workbench.android.widget

import android.app.PendingIntent
import android.content.Context
import android.util.TypedValue
import android.widget.RemoteViews
import dev.hnm.workbench.android.R
import dev.hnm.workbench.core.widget.DpSize
import dev.hnm.workbench.core.widget.WidgetPlans

/** The list layout both list widgets share: a header and up to five rows, each at least a finger tall. */
internal object ListRows {

    class Row(
        val title: String,
        /** The second line, fullest wording first; left out when none of them fits. */
        val metas: List<String>,
        val trailing: String,
        val description: String,
        val tap: PendingIntent,
    )

    /** [header] is the fullest wording first; the first that fits is shown. */
    fun draw(
        context: Context,
        size: DpSize,
        measure: Measure,
        header: List<String>,
        description: String,
        tap: PendingIntent,
        rows: List<Row>,
    ): RemoteViews {
        val plan = WidgetPlans.rows(size.height, measure.heights)
        val inner = size.width - 2 * WidgetPlans.PADDING
        val views = RemoteViews(context.packageName, R.layout.widget_list)
        views.setTextViewText(R.id.list_header, measure.firstThatFits(Measure.Style.LABEL, inner, *header.toTypedArray()))
        views.setContentDescription(android.R.id.background, description)
        views.setOnClickPendingIntent(android.R.id.background, tap)
        // A launcher redraws over the view it had, so what isn't shown any more has to be hidden.
        for (i in ROWS.indices) views.show(ROWS[i], i < minOf(plan.count, rows.size))
        rows.take(plan.count).forEachIndexed { i, row ->
            // The mark or count at the end gives way before a name is shortened.
            val trailingWidth = (0..80).first { measure.fits(row.trailing, Measure.Style.BODY, it) || it == 80 }
            val beside = inner - ROW_PADDING - TRAILING_GAP - trailingWidth
            val keepTrailing = row.trailing.any(Char::isDigit) || measure.fits(row.title, Measure.Style.BODY, beside)
            val width = if (keepTrailing) beside else inner - ROW_PADDING
            val titleLines = measure.lines(row.title, Measure.Style.BODY, width)
            // A name too long for one line takes the second line's place; one long word is set smaller.
            val meta = if (titleLines == 1) row.metas.firstOrNull { measure.fits(it, Measure.Style.LABEL, width) } else null
            views.setViewLayoutHeight(ROWS[i], plan.rowHeight.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            views.setTextViewText(TITLES[i], row.title)
            views.setTextViewText(METAS[i], meta.orEmpty())
            views.show(METAS[i], meta != null)
            views.setTextViewTextSize(TITLES[i], TypedValue.COMPLEX_UNIT_SP, if (titleLines == Measure.NEVER) 12f else 14f)
            val splits = measure.lines(row.title, if (titleLines == Measure.NEVER) Measure.Style.LABEL else Measure.Style.BODY, width) == Measure.NEVER
            views.setInt(TITLES[i], "setMaxLines", if (meta == null && !splits) 2 else 1)
            views.setTextViewText(TRAILING[i], row.trailing)
            views.show(TRAILING[i], keepTrailing)
            views.setContentDescription(ROWS[i], row.description)
            views.setOnClickPendingIntent(ROWS[i], row.tap)
        }
        return views
    }

    private const val ROW_PADDING = 8
    private const val TRAILING_GAP = 8

    private val ROWS = intArrayOf(R.id.row0, R.id.row1, R.id.row2, R.id.row3, R.id.row4)
    private val TITLES = intArrayOf(R.id.row0_title, R.id.row1_title, R.id.row2_title, R.id.row3_title, R.id.row4_title)
    private val METAS = intArrayOf(R.id.row0_meta, R.id.row1_meta, R.id.row2_meta, R.id.row3_meta, R.id.row4_meta)
    private val TRAILING = intArrayOf(R.id.row0_trailing, R.id.row1_trailing, R.id.row2_trailing, R.id.row3_trailing, R.id.row4_trailing)
}
