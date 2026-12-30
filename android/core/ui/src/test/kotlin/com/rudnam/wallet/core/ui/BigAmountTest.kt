package com.rudnam.wallet.core.ui

import android.graphics.Color
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.testing.SampleWallet
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "en-w360dp-h640dp-mdpi")
class BigAmountTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a digit more moves the others along, from where they were`() {
        var typed by mutableStateOf("12")
        compose.setContent { WalletTheme(darkTheme = false) { BigAmount(typed, MoneyFormat(Locale.US, SampleWallet.wallet.settings), "Amount", Modifier.width(340.dp)) } }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false

        /** Where the ¥ starts. */
        fun left(): Int {
            val b = compose.onRoot().captureToImage().asAndroidBitmap()
            return (0 until b.width).first { x -> (0 until b.height).any { y -> b.getPixel(x, y).let { Color.alpha(it) > 128 && Color.red(it) < 128 } } }
        }
        val before = left()
        compose.runOnUiThread { typed = "123" }
        val seen = List(20) {
            compose.mainClock.advanceTimeBy(16)
            left()
        }
        val after = seen.last()
        assertTrue("from $before to $after", after < before - 10)
        assertTrue("jumped: $seen", seen.any { it < before - 2 && it > after + 2 })
        assertTrue("not steady: $seen", (listOf(before) + seen).zipWithNext().all { (a, b) -> b <= a + 1 })
        assertEquals("longer than a digit should take: $seen", after, seen[14])
    }
}
