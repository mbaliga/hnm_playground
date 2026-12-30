package dev.hnm.workbench.android.widget

import android.content.Context
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import dev.hnm.workbench.core.widget.LineHeights
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Measures the widgets' words at the text size the person chose, so a layout is only sent at sizes where
 * its text fits whole. The styles here are the ones in `res/values/styles.xml`; keep the sizes in step.
 */
internal class Measure(context: Context) {

    enum class Style(val sp: Float, val bold: Boolean) {
        LABEL(12f, false),
        BODY(14f, false),
        BODY_BOLD(14f, true),
        TITLE(16f, true),
        VALUE(28f, true),
    }

    private val metrics = context.resources.displayMetrics

    val heights = LineHeights(height(Style.LABEL), height(Style.BODY), height(Style.TITLE), height(Style.VALUE))

    private fun paint(style: Style) = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, style.sp, metrics)
        typeface = if (style.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun height(style: Style): Int = paint(style).fontMetricsInt.let { ceil((it.descent - it.ascent) / metrics.density).toInt() }

    /** A little less than the real width: a launcher may round the other way. */
    private fun px(widthDp: Int) = ((widthDp - 2) * metrics.density).roundToInt().coerceAtLeast(1)

    fun fits(text: String, style: Style, widthDp: Int): Boolean = paint(style).measureText(text) <= px(widthDp)

    /** The first of [options], fullest first, that fits on one line; the last one if none does. */
    fun firstThatFits(style: Style, widthDp: Int, vararg options: String): String =
        options.firstOrNull { fits(it, style, widthDp) } ?: options.last()

    /** Lines [text] needs at [widthDp], or [NEVER] when a single word is wider than that. */
    fun lines(text: String, style: Style, widthDp: Int): Int {
        val paint = paint(style)
        if (text.split(' ').any { paint.measureText(it) > px(widthDp) }) return NEVER
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, px(widthDp))
            .setIncludePad(false)
            .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
            .build().lineCount
    }

    companion object {
        const val NEVER = 99
    }
}
