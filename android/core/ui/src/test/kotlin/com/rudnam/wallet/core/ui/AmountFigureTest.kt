package com.rudnam.wallet.core.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.testing.SampleWallet
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en")
class AmountFigureTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a figure is read as one`() {
        compose.setContent { WalletTheme { AmountFigure("Income", 8_200, MoneyFormat(Locale.US, SampleWallet.wallet.settings)) } }
        compose.onNodeWithText("Income").assert(
            SemanticsMatcher("merged with its value") { node ->
                (node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()).any { "¥8,200" in it }
            },
        )
    }
}
