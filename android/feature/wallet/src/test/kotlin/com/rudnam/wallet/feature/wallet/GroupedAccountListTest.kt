package com.rudnam.wallet.feature.wallet

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.ui.MoneyFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Wallet's grouped account cards: grouped by kind, multi-account kinds expand, single-account kinds open directly. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class GroupedAccountListTest {
    @get:Rule
    val compose = createComposeRule()

    private val accounts = listOf(
        Account(1L, "MUFG", AccountKind.Bank, 0L, 1_000_000L, "#3b6ea8", false),
        Account(2L, "Rakuten Bank", AccountKind.Bank, 0L, 250_000L, "#2a8a8a", false),
        Account(3L, "Cash", AccountKind.Cash, 0L, 8_500L, "#4f8a4c", false),
    )

    @Test
    fun `groups by type, expands multi-account types, and opens single-account types directly`() {
        val opened = mutableListOf<Long>()
        compose.setContent {
            WalletTheme {
                GroupedAccountList(accounts, MoneyFormat(Locale.US, SampleWallet.wallet.settings), onOpen = { opened += it.id })
            }
        }

        // Bank account shows summed balance; Cash shows its own balance.
        compose.onNodeWithContentDescription("Bank account, ¥1,250,000").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cash, ¥8,500").assertIsDisplayed()

        // Tapping Cash opens it directly.
        compose.onNodeWithContentDescription("Cash, ¥8,500").performClick()
        assertEquals(listOf(3L), opened)

        // Tapping Bank account expands its child accounts; tapping MUFG opens it.
        compose.onNodeWithContentDescription("Bank account, ¥1,250,000").performClick()
        compose.onNodeWithText("MUFG").assertIsDisplayed().performClick()
        assertEquals(listOf(3L, 1L), opened)
    }
}
