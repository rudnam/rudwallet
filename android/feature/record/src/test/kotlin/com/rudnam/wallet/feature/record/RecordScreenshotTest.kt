package com.rudnam.wallet.feature.record

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.designsystem.component.SheetContent
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Again
import com.rudnam.wallet.core.model.Shop
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.testing.SampleWallet
import java.time.Duration
import java.time.YearMonth
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Adding a record, and a payment opened, at phone size, into build/outputs/roborazzi (CI's native-screenshots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class RecordScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun tokyo() = TimeZone.setDefault(TimeZone.getTimeZone(SampleWallet.zone))

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent { WalletTheme(darkTheme = dark) { Surface(color = WalletTheme.colors.ground) { content() } } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/record-$name.png")
    }

    private val again = listOf(
        Again(TransactionKind.Expense, "Doutor", 380, 3, 13),
        Again(TransactionKind.Expense, "Life Supermarket", 3_420, 2, 11),
        Again(TransactionKind.Expense, "", 210, 3, 12),
    )

    private fun adding(amount: String = "", kind: TransactionKind = TransactionKind.Expense, wallet: Wallet = SampleWallet.wallet, change: (RecordForm) -> RecordForm = { it }) = AddUiState.Ready(
        wallet, change(RecordForm(kind, amount, null, 1, 3, SampleWallet.now)), now = true, uses = emptyMap(), first = emptyList(),
        again = again, payees = listOf("Doutor", "Life Supermarket", "Ramen Taro"), tags = listOf("dinner", "trip"),
    )

    private fun add(name: String, state: AddUiState.Ready, dark: Boolean = false) = shot(name, dark) { AddScreen(state, NoAddActions(), {}, SampleWallet.now) }

    @Test
    fun add() = add("add", adding())

    @Test
    fun addTyped() = add("add-typed", adding("850"))

    @Test
    fun addTypedDark() = add("add-typed-dark", adding("850"), dark = true)

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun addJapanese() = add("add-ja", adding(wallet = SampleWallet.InJapanese.wallet))

    @Test
    fun addMoreSubcategories() = add("add-tree", adding("850", wallet = treeWallet))

    // The store listing's screenshots (android/store): 9:16, the English one in
    // dollars (SampleWallet.World), the Japanese one in yen.
    @Test
    @Config(qualifiers = "w411dp-h731dp-xxhdpi")
    fun store() = add("store", adding("12.80", wallet = SampleWallet.World.wallet))

    @Test
    @Config(qualifiers = "ja-w411dp-h731dp-xxhdpi")
    fun storeJapanese() = add("store-ja", adding("1,280", wallet = SampleWallet.InJapanese.wallet))

    /** A buy: a transfer into an investment account, and the fund it goes into. */
    @Test
    fun buy() {
        val wallet = SampleWallet.Investing.wallet
        val state = adding("30,000", TransactionKind.Transfer, wallet) { it.copy(accountId = 2, toAccountId = SampleWallet.Investing.ACCOUNT, units = "7,020") }
        add("add-buy", state.copy(invested = state.form.invested(wallet), fund = wallet.fund(61)))
    }

    @Test
    fun more() = shot("more") {
        Surface(Modifier.fillMaxWidth(), color = WalletTheme.colors.surface) {
            SheetContent("Shop") { More(adding("850") { it.copy(note = "with Ren") }, NoAddActions(), "", {}, {}) }
        }
    }

    private fun shop(r: Transaction, months: List<Long>) = Shop(
        r.payee, 25,
        months.mapIndexed { i, v -> Shop.Month(YearMonth.of(2026, 11).minusMonths(5L - i), v, 6) },
        (0..5).map { r.copy(id = r.id - it, occurredAt = r.occurredAt.minus(Duration.ofHours(50L * it)), amount = r.amount - 140 * it) },
        mapOf(r.categoryId to 25),
    )

    private val market = SampleWallet.records.first { it.id == 16L }

    private fun market(wallet: Wallet = SampleWallet.wallet, r: Transaction = market) = PaymentUiState.Ready(wallet, r, shop(r, listOf(8_200, 12_400, 9_100, 14_300, 11_000, 7_630)))

    @Test
    fun payment(): Unit = shot("payment") { PaymentScreen(market(), NoPaymentActions(), {}, {}, SampleWallet.now) }

    @Test
    fun paymentDark() = shot("payment-dark", dark = true) { PaymentScreen(market(r = market.copy(note = "for the party", tags = listOf("party"))), NoPaymentActions(), {}, {}, SampleWallet.now) }

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun paymentJapanese() = shot("payment-ja") { PaymentScreen(market(SampleWallet.InJapanese.wallet, SampleWallet.InJapanese.records.first { it.id == 16L }), NoPaymentActions(), {}, {}, SampleWallet.now) }

    @Test
    fun paymentAlone() = shot("payment-alone") { PaymentScreen(PaymentUiState.Ready(SampleWallet.wallet, SampleWallet.records.first { it.kind == TransactionKind.Transfer }), NoPaymentActions(), {}, {}, SampleWallet.now) }

    @Test
    fun `tapping a month bar updates the header total and count while keeping the current payment in the list`() {
        compose.setContent {
            WalletTheme { PaymentScreen(market(), NoPaymentActions(), {}, {}, SampleWallet.now) }
        }
        compose.onNodeWithText("Here in November").assertIsDisplayed()
        compose.onNodeWithText("¥7,630").assertIsDisplayed()
        compose.onNodeWithContentDescription("October: ¥11,000").performClick()
        compose.onNodeWithText("Here in October").assertIsDisplayed()
        compose.onNodeWithText("¥11,000").assertIsDisplayed()
    }

    @Test
    fun `the amount goes under the category that's tapped`() {
        var saved: Long? = null
        compose.setContent {
            WalletTheme { AddScreen(adding("850"), object : NoAddActions() { override fun save(categoryId: Long?) { saved = categoryId } }, {}, SampleWallet.now) }
        }
        compose.onNodeWithText("Groceries").performClick()
        assertEquals(11L, saved)
    }
}
