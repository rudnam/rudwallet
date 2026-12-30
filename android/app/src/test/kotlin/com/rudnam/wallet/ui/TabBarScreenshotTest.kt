package com.rudnam.wallet.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.navigation.TopLevelDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The bar along the bottom, with each tab chosen, one under the other. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h500dp-xxhdpi")
class TabBarScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<TopLevelDestination>()
    private var adding = false

    private fun shot(name: String, dark: Boolean = false) {
        compose.setContent {
            WalletTheme(darkTheme = dark) {
                Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TopLevelDestination.entries.forEachIndexed { i, tab ->
                        TabBar(tab, reviewCount = listOf(3, 12, 0, 1)[i], onSelect = { opened += it }, onAddRecord = { adding = true })
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tabs-$name.png")
    }

    @Test
    fun light() {
        shot("light")
        compose.onAllNodesWithText("Home").onFirst().assertIsSelected().performClick() // already there: nothing opens
        compose.onAllNodesWithText("Goals").onFirst().performClick()
        compose.onAllNodesWithContentDescription("Add record").onFirst().performClick()
        assertEquals(listOf(TopLevelDestination.Goals), opened)
        assertTrue(adding)
    }

    @Test
    fun dark() = shot("dark", dark = true)

    @Test
    @Config(qualifiers = "+ja")
    fun japanese() = shot("ja")
}
