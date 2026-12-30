package com.rudnam.wallet.feature.check

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Payday
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.testing.SampleWallet
import java.time.LocalDate
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card on Home, the stack and its end, into build/outputs/roborazzi (WalletScreenshotTest says how). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class CheckScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun tokyo() = TimeZone.setDefault(TimeZone.getTimeZone(SampleWallet.zone))

    private var filed: Triple<Long, Long?, Boolean?>? = null
    private val dropped = mutableListOf<Long>()
    private val actions = object : CheckActions {
        override fun file(record: Transaction, categoryId: Long?, remember: Boolean?) {
            filed = Triple(record.id, categoryId, remember)
        }
        override fun drop(record: Transaction) {
            dropped += record.id
        }
        override fun fileAll() {}
        override fun keep(record: Transaction) {}
    }

    private val base = SampleWallet.records[1].copy(status = TransactionStatus.Review, sourceLabel = "PayPay Card")
    private val amazon = base.copy(id = 31, payee = "Amazon", amount = 1_280, categoryId = null, suggestedCategoryId = 11, guessedCategoryIds = listOf(11, 10, 12))
    private val lawson = base.copy(id = 30, payee = "Lawson", categoryId = 13)
    private val twin = base.copy(id = 32, duplicateOfId = 19)

    private fun ready(vararg list: Transaction, wallet: Wallet = SampleWallet.wallet) = CheckUiState.Ready(wallet, list.map { Waiting(it, SampleWallet.records[1].takeIf { _ -> it.duplicateOfId != null }) })

    private fun show(state: CheckUiState, dark: Boolean = false) = compose.setContent {
        WalletTheme(darkTheme = dark) { CheckScreen(state, actions, onEdit = {}, onClose = {}, now = SampleWallet.now) }
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/check-$name.png")

    @Test
    fun stack() {
        show(ready(amazon, lawson, base))
        shot("stack")
    }

    @Test
    fun stackDark() {
        show(ready(amazon, lawson, base), dark = true)
        shot("stack-dark")
    }

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun stackJapanese() {
        show(ready(amazon, lawson, wallet = SampleWallet.InJapanese.wallet))
        shot("stack-ja")
    }

    // For the store's listing (android/store).
    @Test
    @Config(qualifiers = "w411dp-h731dp-xxhdpi")
    fun store() {
        val pay = "Google Wallet"
        show(ready(amazon.copy(sourceLabel = pay), lawson.copy(payee = "Blue Bottle", sourceLabel = pay), base.copy(sourceLabel = pay), wallet = SampleWallet.World.wallet))
        shot("store")
    }

    @Test
    @Config(qualifiers = "ja-w411dp-h731dp-xxhdpi")
    fun storeJapanese() {
        show(ready(amazon, lawson, base, wallet = SampleWallet.InJapanese.wallet))
        shot("store-ja")
    }

    @Test
    fun duplicate() {
        show(ready(twin))
        shot("twin")
    }

    @Test
    fun allChecked() {
        val c = SampleWallet.wallet::category
        val payday = Payday(1, "Acme KK", 280_000, LocalDate.of(2026, 11, 10), LocalDate.of(2026, 12, 10), true, false, true, 0, 0, emptyList(), 124_300, 0)
        show(CheckUiState.Ready(SampleWallet.wallet, emptyList(), listOf(c(11)!! to 7_630L, c(13)!! to 1_460L), payday))
        shot("done")
    }

    private fun card(name: String, wallet: Wallet, vararg list: Transaction, first: Boolean = false) {
        compose.setContent {
            WalletTheme {
                LazyColumn(Modifier.background(WalletTheme.colors.ground).padding(16.dp)) { toCheckItems(ready(*list, wallet = wallet), actions, {}, SampleWallet.now)(first, 0.dp) }
            }
        }
        shot(name)
    }

    @Test
    @Config(qualifiers = "w411dp-h240dp-xxhdpi")
    fun onHome() = card("card", SampleWallet.wallet, amazon, lawson)

    @Test
    @Config(qualifiers = "ja-w411dp-h240dp-xxhdpi")
    fun onHomeJapanese() = card("card-ja", SampleWallet.InJapanese.wallet, amazon, first = true)

    /** A guess that doesn't fit beside the others isn't offered. */
    @Test
    @Config(qualifiers = "w411dp-h240dp-xxhdpi")
    fun longNames() = card(
        "card-long",
        SampleWallet.wallet.let { w -> w.copy(categories = w.categories.map { if (it.id == 11L) it.copy(name = "Groceries and household goods") else it }) },
        amazon,
    )

    @Test
    fun filesWithATapAndAsksAboutTheShopWhenItsKnownForAnother() {
        show(ready(lawson, amazon))
        compose.onNodeWithContentDescription("File Lawson under Coffee").performClick()
        compose.waitForIdle()
        assertEquals(Triple(30L, 13L, null), filed)
    }

    @Test
    fun swipesRightToFileAndLeftToDrop() {
        show(ready(amazon))
        compose.onNodeWithText("Amazon").performTouchInput { swipeRight(startX = centerX, endX = centerX + 600f) }
        compose.waitForIdle()
        assertEquals(Triple(31L, 11L, null), filed)
    }

    @Test
    fun swipesLeftToDrop() {
        show(ready(amazon))
        compose.onNodeWithText("Amazon").performTouchInput { swipeLeft(startX = centerX, endX = centerX - 600f) }
        compose.waitForIdle()
        assertEquals(listOf(31L), dropped)
    }
}
