package dev.hnm.workbench.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.library.BuiltInPatterns
import dev.hnm.workbench.core.playback.LiveFeel
import dev.hnm.workbench.core.playback.PatternPlayer
import dev.hnm.workbench.core.playback.PlaybackStatus
import dev.hnm.workbench.ui.components.TraceView
import dev.hnm.workbench.ui.model.EditorState
import dev.hnm.workbench.ui.nav.AppTab
import dev.hnm.workbench.ui.nav.MakeSourceKind
import dev.hnm.workbench.ui.screens.MakeSourceScreen
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The iPhone and iPad layouts, drawn off-screen at their real sizes, and the touch pad driven by a pointer. */
class TouchScreenLayoutTest {
    private class FakePlayer : PatternPlayer {
        override val status = MutableStateFlow(PlaybackStatus())
        val played = mutableListOf<HapticAudioPattern>()
        override fun play(pattern: HapticAudioPattern) {
            played += pattern
            status.value = PlaybackStatus(true, "Playing ${pattern.name}", pattern, played.size.toLong())
        }
    }

    private fun state(large: Boolean) = EditorState(initialPattern = BuiltInPatterns.SUCCESS).apply {
        player = FakePlayer()
        playbackDeviceName = if (large) "iPad" else "iPhone"
        touchPad = true
        showsTrace = true
        showsPlayback = large
        shareFile = { _, _, _ -> }
        exportFile = { _, _, _ -> }
        importFile = {}
        pickSound = {}
    }

    private fun draw(name: String, width: Int, height: Int, density: Float = 2f, act: ImageComposeScene.() -> Unit = {}, content: @Composable () -> Unit): Int {
        val scene = ImageComposeScene((width * density).toInt(), (height * density).toInt(), Density(density), content = content)
        try {
            scene.render(0)
            scene.act()
            repeat(6) { scene.render(3_000_000_000L + it * 100_000_000L) }
            val png = scene.render(3_700_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes
            File("build/preview").apply { mkdirs() }
            File("build/preview/$name.png").writeBytes(png)
            return png.size
        } finally {
            scene.close()
        }
    }

    @Test
    fun everyTabFitsAnIPhone12MiniAndFillsAnIPad() {
        for (tab in AppTab.entries) {
            assertTrue(draw("mini-${tab.name.lowercase()}", 375, 728) { AppShell(state(false), initialTab = tab) } > 10_000)
            assertTrue(draw("ipad-${tab.name.lowercase()}", 1180, 796, 1f) { AppShell(state(true), initialTab = tab) } > 10_000)
            assertTrue(draw("ipad-portrait-${tab.name.lowercase()}", 820, 1130, 1f) { AppShell(state(true), initialTab = tab) } > 10_000)
        }
        assertTrue(draw("mini-editor", 375, 728) { WorkbenchApp(state(false), onBack = {}) } > 10_000)
    }

    @Test
    fun drawingOnThePadMakesTheEffectAndTheMotorFollows() {
        val state = state(false)
        val felt = mutableListOf<String>()
        state.live = object : LiveFeel {
            override fun begin(strength: Double, sharpness: Double) { felt += "begin" }
            override fun move(strength: Double, sharpness: Double) { felt += "move" }
            override fun end() { felt += "end" }
        }
        draw("mini-touch", 375, 728, act = {
            var ms = 1_000L
            sendPointerEvent(PointerEventType.Press, Offset(120f, 560f), timeMillis = ms)
            for (i in 1..50) {
                ms += 16
                sendPointerEvent(PointerEventType.Move, Offset(120f + i * 10, 560f - i * 7), timeMillis = ms)
                render(ms * 1_000_000)
            }
            sendPointerEvent(PointerEventType.Release, Offset(620f, 210f), timeMillis = ms)
            render(ms * 1_000_000)
            Thread.sleep(1_100) // The pause that ends a drawing.
        }) { MakeSourceScreen(MakeSourceKind.TOUCH, state, onBack = {}, onOpenEditor = {}) }
        assertEquals("begin", felt.first())
        assertEquals("end", felt.last())
        assertTrue(felt.count { it == "move" } > 40)
        val buzz = state.hapticEvents.single() as Continuous
        assertEquals("Drawn", state.pattern.name)
        assertEquals(0.8, buzz.duration, 0.05)
        assertTrue((state.player as FakePlayer).played.isEmpty(), "the hand has just felt it")
    }

    @Test
    fun aPictureOfTheEffectMovesWhileItPlays() {
        val still = pictureAt(run = null, ms = 160)
        assertTrue(still.contentEquals(pictureAt(run = null, ms = 30)), "nothing moves while nothing plays")
        assertTrue(!pictureAt(run = 1, ms = 30).contentEquals(pictureAt(run = 1, ms = 160)))
        assertTrue(pictureAt(run = 1, ms = 5_000).contentEquals(still), "it settles when the effect is over")
    }

    private fun pictureAt(run: Long?, ms: Long): ByteArray {
        val scene = ImageComposeScene(800, 200, Density(1f)) { TraceView(BuiltInPatterns.SUCCESS, run, Modifier.fillMaxSize()) }
        try {
            // One frame to start, one to begin counting, and a few on the way there.
            scene.render(0)
            for (step in 0..10) scene.render(16_000_000 + ms * 100_000 * step)
            return scene.render(16_000_000 + ms * 1_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes
        } finally { scene.close() }
    }
}
