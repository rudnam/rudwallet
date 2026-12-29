package com.rudnam.wallet.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.Give
import com.rudnam.wallet.core.designsystem.component.LineChart
import com.rudnam.wallet.core.designsystem.component.Rows
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.WalletSnackbar
import com.rudnam.wallet.core.designsystem.component.gives
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The rules at the top of theme/Motion.kt, frame by frame. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-mdpi")
class MotionTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { WalletTheme(darkTheme = false) { content() } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    /** What [seen] says at each frame of [ms]. */
    private fun <T> frames(ms: Int, seen: () -> T): List<T> = List(ms / 16) {
        compose.mainClock.advanceTimeBy(16)
        seen()
    }

    private fun image() = compose.onRoot().captureToImage().asAndroidBitmap()

    @Test
    fun `a tap too quick to see still gives, and comes back`() {
        val press = MutableInteractionSource()
        lateinit var scope: CoroutineScope
        show {
            scope = rememberCoroutineScope()
            Box(Modifier.size(220.dp)) { Box(Modifier.gives(press, Give.Small).size(200.dp).background(Color.Red)) }
        }
        fun width() = image().let { b -> (0 until 220).count { x -> android.graphics.Color.green(b.getPixel(x, 100)) < 100 } }
        assertEquals(200, width())
        compose.runOnUiThread {
            scope.launch {
                val down = PressInteraction.Press(Offset.Zero)
                press.emit(down)
                press.emit(PressInteraction.Release(down))
            }
        }
        val seen = frames(600, ::width)
        assertTrue("never went down: $seen", seen.min() <= 188)
        assertEquals("didn't come back: $seen", 200, seen.last())
        assertTrue("not back within 400 ms: $seen", seen.drop(25).all { it >= 198 })
    }

    @Test
    fun `a row that goes closes up, and one that comes opens its place`() {
        var items by mutableStateOf(listOf("A", "B", "C"))
        show {
            Column {
                WalletPanel { Rows(items, { it }) { Text(it, Modifier.fillMaxWidth().height(60.dp)) } }
                Text("Under")
            }
        }
        fun top() = compose.onNodeWithText("Under").fetchSemanticsNode().positionInRoot.y
        val three = top()
        compose.runOnUiThread { items = listOf("A", "C") }
        val closing = frames(500, ::top)
        val two = closing.last()
        assertEquals(61f, three - two, 1f)
        assertTrue("jumped: $closing", closing.any { it < three - 10 && it > two + 10 })
        assertTrue("not steady: $closing", closing.zipWithNext().all { (a, b) -> b <= a + 1f })
        compose.onAllNodesWithText("B").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        compose.runOnUiThread { items = listOf("A", "D", "C") }
        val opening = frames(500, ::top)
        assertEquals(three, opening.last(), 1f)
        assertTrue("jumped: $opening", opening.any { it < three - 10 && it > two + 10 })
    }

    @Test
    fun `a row changed is changed at once`() {
        var items by mutableStateOf(listOf(1 to "Coffee", 2 to "Tea"))
        show { WalletPanel { Rows(items, { it.first }) { Text(it.second) } } }
        compose.runOnUiThread { items = listOf(1 to "Espresso", 2 to "Tea") }
        val seen = frames(160) { compose.onAllNodesWithText("Espresso").fetchSemanticsNodes().size to compose.onAllNodesWithText("Coffee").fetchSemanticsNodes().size }
        assertTrue("not at once: $seen", seen.indexOf(1 to 0) in 0..2)
    }

    @Test
    fun `a chart's line bends into the next one from where it stands`() {
        var values by mutableStateOf(listOf(0L, 100, 0))
        show { LineChart(values, emptyList(), {}, "A line") }
        compose.mainClock.advanceTimeBy(1000)

        /** How high the line runs in the middle: the first green pixel from the top. */
        fun middle(): Int {
            val b = image()
            return (0 until 170).first { y -> b.getPixel(175, y).let { android.graphics.Color.green(it) - android.graphics.Color.red(it) > 60 } }
        }
        val high = middle()
        // As many points more: a longer period.
        compose.runOnUiThread { values = listOf(100L, 50, 0, 50, 100) }
        val seen = frames(700, ::middle)
        val low = seen.last()
        assertTrue("from $high to $low", low > high + 60)
        assertTrue("it jumped: $seen", seen.any { it > high + 15 && it < low - 15 })
        assertTrue("it started elsewhere: $seen", seen.first() < high + 40)
        assertTrue("not steady: $seen", seen.zipWithNext().all { (a, b) -> b >= a - 1 })
    }

    @Test
    fun `what's said comes up a short way, and goes back down`() {
        val snackbar = SnackbarHostState()
        lateinit var scope: CoroutineScope
        show {
            scope = rememberCoroutineScope()
            Box(Modifier.fillMaxSize(), Alignment.BottomCenter) { WalletSnackbar(snackbar) }
        }
        fun top() = compose.onAllNodesWithText("Saved").fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y
        compose.runOnUiThread { scope.launch { snackbar.showSnackbar("Saved") } }
        val up = frames(500, ::top).filterNotNull()
        assertTrue("didn't come up: $up", up.first() > up.last() + 5)
        compose.mainClock.advanceTimeBy(3_300)
        assertTrue("gone too soon", top() != null)
        val down = frames(900, ::top)
        assertTrue("still there: $down", down.last() == null)
        assertTrue("didn't go down: $down", down.filterNotNull().last() > up.last() + 3)
    }
}
