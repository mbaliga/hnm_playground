package dev.hnm.workbench.android.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dev.hnm.workbench.android.FeelActivity

/**
 * Every tap a widget offers, as an immutable PendingIntent to one of the app's own activities (explicit
 * components, no URL schemes). Request codes are unique per widget id and slot, so two widgets, or two
 * pads on one widget, never share or overwrite each other's intent.
 *
 * The workbench is started with the launcher's own intent shape (MAIN + LAUNCHER), so a later tap on the
 * app icon finds that task and brings it forward instead of stacking a second workbench on top.
 */
object WidgetIntents {

    /** A [dev.hnm.workbench.core.library.FeelTestCatalog] id; the receiving activity validates it. */
    const val EXTRA_PATTERN_ID = "dev.hnm.workbench.android.extra.PATTERN_ID"

    /** The name of a [Screen]; the receiving activity validates it. */
    const val EXTRA_SCREEN = "dev.hnm.workbench.android.extra.SCREEN"

    /** The screens a widget may open by name. */
    enum class Screen { FEEL, DEVICE }

    /**
     * The non-exported alias of [dev.hnm.workbench.android.WorkbenchActivity] (see the manifest) that every
     * "open the app" tap goes through. The workbench acts on the extras only when it was started through this
     * alias, so no other app can replace the pattern being edited by starting the exported launcher activity.
     */
    const val OPEN_ALIAS = "dev.hnm.workbench.android.WidgetOpen"

    /** Plays a catalogue pattern from the translucent [FeelActivity]. */
    const val ACTION_FEEL = "dev.hnm.workbench.android.action.FEEL"

    private const val SLOTS = 32
    const val SLOT_FEEL_MAIN = 25
    private const val SLOT_OPEN_PATTERN = 26
    private const val SLOT_OPEN_SCREEN = 27

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun requestCode(appWidgetId: Int, slot: Int): Int {
        require(slot in 0 until SLOTS) { "slot $slot out of range" }
        return appWidgetId * SLOTS + slot
    }

    /** Feel a pattern: slots 0..15 are pads and rows, [SLOT_FEEL_MAIN] a card's own button. */
    fun feel(context: Context, appWidgetId: Int, slot: Int, patternId: String): PendingIntent {
        val intent = Intent(context, FeelActivity::class.java)
            .setAction(ACTION_FEEL)
            .putExtra(EXTRA_PATTERN_ID, patternId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, requestCode(appWidgetId, slot), intent, FLAGS)
    }

    /** Opens the editor with a catalogue pattern loaded. */
    fun openPattern(context: Context, appWidgetId: Int, patternId: String): PendingIntent =
        open(context, requestCode(appWidgetId, SLOT_OPEN_PATTERN)) { putExtra(EXTRA_PATTERN_ID, patternId) }

    /** Opens one of the app's tabs. A widget only ever opens one, so they share a slot. */
    fun openScreen(context: Context, appWidgetId: Int, screen: Screen): PendingIntent =
        open(context, requestCode(appWidgetId, SLOT_OPEN_SCREEN)) { putExtra(EXTRA_SCREEN, screen.name) }

    /** Brings the workbench forward in its task, reusing a running one (its session and draft survive). */
    private fun open(context: Context, requestCode: Int, extras: Intent.() -> Unit): PendingIntent {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(context, OPEN_ALIAS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply(extras)
        return PendingIntent.getActivity(context, requestCode, intent, FLAGS)
    }
}
