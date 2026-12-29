package com.rudnam.wallet.feature.wallet

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.ui.MoneyFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home's accounts: a tap opens one; holding one and dragging moves it through the list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class AccountListTest {
    @get:Rule
    val compose = createComposeRule()

    private val accounts = SampleWallet.wallet.activeAccounts // Cash, PayPay, PayPay Card, MUFG

    @Test
    fun `a tap opens an account, and holding the last one and dragging it up moves it there`() {
        val opened = mutableListOf<Long>()
        val orders = mutableListOf<List<Long>>()
        compose.setContent {
            WalletTheme {
                AccountList(accounts, MoneyFormat(Locale.US, SampleWallet.wallet.settings), onOpen = { opened += it.id }, onReorder = { orders += it })
            }
        }
        compose.onNodeWithContentDescription("PayPay Card, −¥46,770").performTouchInput { click(center) }
        assertEquals(listOf(5L), opened)

        // The long press is timed by Compose's clock, so the test moves it on between pressing and dragging.
        val last = compose.onNodeWithContentDescription("MUFG, ¥1,001,780")
        last.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_000)
        last.performTouchInput {
            // Two rows of 58dp up.
            repeat(10) { moveBy(Offset(0f, -11.6.dp.toPx())) }
            up()
        }
        compose.waitForIdle()
        assertEquals(accounts.map { it.id }.let { listOf(it[0], it[3], it[1], it[2]) }, orders.last())
    }
}
