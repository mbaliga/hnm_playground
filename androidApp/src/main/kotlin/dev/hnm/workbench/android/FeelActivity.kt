package dev.hnm.workbench.android

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import dev.hnm.workbench.android.widget.HnmWidgets
import dev.hnm.workbench.android.widget.WidgetIntents
import dev.hnm.workbench.core.library.FeelEntry
import dev.hnm.workbench.core.library.FeelTestCatalog
import dev.hnm.workbench.core.widget.RecentlyFelt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Plays one catalogue pattern for a home-screen widget, then gets out of the way. On Android 12+ a
 * touch-feedback vibration from an app in the background is dropped, so a pad can't play from a
 * broadcast; this small translucent activity puts the app in the foreground just long enough to play the
 * pattern (haptics and its sound, exactly as the Feel tab does), shows its name, and finishes. Leaving it
 * stops the motor and the sound. Not exported: only the app's own PendingIntents reach it, and it plays
 * nothing but catalogue ids.
 */
class FeelActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var showing: Job? = null
    private lateinit var player: AndroidPatternPlayer
    private lateinit var chip: TextView
    private lateinit var root: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val vibrator = AndroidHaptics.vibrator(this)
        player = AndroidPatternPlayer(vibrator, applicationContext, AndroidHaptics.probe(vibrator)) {
            Toast.makeText(this, it, Toast.LENGTH_SHORT).show()
        }
        chip = TextView(this).apply {
            setTextColor(getColor(R.color.hnm_widget_ink))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            maxLines = 2
            background = GradientDrawable().apply {
                setColor(getColor(R.color.hnm_widget_surface))
                setStroke(dp(1), getColor(R.color.hnm_widget_stroke))
                cornerRadius = dp(12).toFloat()
            }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        root = FrameLayout(this).apply {
            addView(
                chip,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(96)
                },
            )
            // A tap anywhere ends it early; the pattern is short either way.
            setOnClickListener { finish() }
            contentDescription = getString(R.string.feel_dismiss_cd)
        }
        setContentView(root)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        player.close()
        super.onDestroy()
    }

    private fun handle(intent: Intent?) {
        showing?.cancel()
        val entry = entryFrom(intent)
        if (entry == null) {
            Toast.makeText(this, R.string.feel_unknown, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        chip.text = getString(R.string.feel_playing, entry.name)
        // The whole screen is the dismiss target, so TalkBack lands on it: say what is playing and what a tap does.
        root.contentDescription = getString(R.string.feel_playing_cd, entry.name)

        player.play(entry.pattern)
        HnmWidgets.recordFelt(this, entry.pattern)

        // Stay in the foreground until the whole pattern (and its sound) has played, and no longer than that.
        showing = scope.launch {
            withTimeoutOrNull(MAX_HOLD_MS) {
                delay(MIN_HOLD_MS)
                player.status.first { !it.active }
                delay(TAIL_MS)
            }
            finish()
        }
    }

    private fun entryFrom(intent: Intent?): FeelEntry? {
        if (intent?.action != WidgetIntents.ACTION_FEEL) return null
        val id = intent.getStringExtra(WidgetIntents.EXTRA_PATTERN_ID) ?: return null
        if (!RecentlyFelt.isValidId(id)) return null
        return FeelTestCatalog.find(id)
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private companion object {
        const val TAIL_MS = 300L
        const val MIN_HOLD_MS = 700L
        const val MAX_HOLD_MS = 5_000L
    }
}
