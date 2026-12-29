package com.rudnam.wallet.feature.record

import androidx.compose.material3.Surface
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.ui.AddFundContent
import com.rudnam.wallet.core.ui.CategoryPickerContent
import com.rudnam.wallet.core.ui.EditFundContent
import com.rudnam.wallet.core.ui.FundSaved
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.util.TimeZone

/** The record sheet's insides at phone size, into build/outputs/roborazzi (CI's native-screenshots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class RecordSheetScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun tokyo() = TimeZone.setDefault(TimeZone.getTimeZone(SampleWallet.zone))

    private val nothing = object : RecordActions {
        override fun kind(kind: TransactionKind) {}
        override fun press(key: PadKey) {}
        override fun pickCategory(id: Long?) {}
        override fun allCategories(show: Boolean) {}
        override fun payee(payee: String) {}
        override fun account(id: Long) {}
        override fun toAccount(id: Long) {}
        override fun fund(id: Long?) {}
        override fun units(units: String) {}
        override suspend fun searchFunds(query: String) = emptyList<com.rudnam.wallet.core.model.MarketFund>()
        override suspend fun addFund(input: com.rudnam.wallet.core.model.FundInput) = com.rudnam.wallet.core.ui.FundSaved.Done
        override fun time(at: Instant) {}
        override fun note(note: String) {}
        override fun addTag(text: String) {}
        override fun removeTag(tag: String) {}
        override fun save() {}
        override fun confirmChanges() {}
        override fun cancelChanges() {}
        override fun askDelete() {}
        override fun cancelDelete() {}
        override fun delete() {}
    }

    private fun state(form: RecordForm, record: com.rudnam.wallet.core.model.Transaction? = null, world: Boolean = false, japanese: Boolean = false) = RecordUiState.Ready(
        wallet = if (world) SampleWallet.World.wallet else if (japanese) SampleWallet.InJapanese.wallet else SampleWallet.wallet,
        form = form,
        record = record,
        recentPayees = if (record == null && form.payee.isEmpty()) listOf("Doutor", "Life Supermarket", "Ramen Taro").map { if (world) SampleWallet.World.payee(it) else it } else emptyList(),
        payeeSuggestions = emptyList(),
        tagSuggestions = listOf("dinner", "trip"),
        busy = false,
        problem = null,
        serverMessage = null,
        confirming = null,
        confirmingDelete = false,
    )

    private fun shot(name: String, state: RecordUiState.Ready, dark: Boolean = false) {
        compose.setContent {
            WalletTheme(darkTheme = dark) {
                Surface(color = WalletTheme.colors.surface) { RecordSheetContent(state, nothing) }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/record-$name.png")
    }

    private val newRecord = RecordForm(occurredAt = SampleWallet.now, amount = "1,280", categoryId = 10, accountId = 1, toAccountId = 3)

    @Test
    fun new() = shot("new", state(newRecord))

    // The store listing's screenshots (android/store): 9:16, the English one in
    // dollars (SampleWallet.World), the Japanese one in yen.
    @Test
    @Config(qualifiers = "w411dp-h731dp-xxhdpi")
    fun store() = shot("store", state(newRecord.copy(amount = "12.80"), world = true))

    @Test
    @Config(qualifiers = "ja-w411dp-h731dp-xxhdpi")
    fun storeJapanese() = shot("store-ja", state(newRecord, japanese = true))

    @Test
    fun dark() = shot("new-dark", state(newRecord), dark = true)

    @Test
    fun sheetDark() {
        compose.setContent {
            WalletTheme(darkTheme = true) {
                RecordSheet(state(newRecord), nothing, onDismiss = {})
            }
        }
        compose.waitForIdle()
        compose.onNode(isDialog()).captureRoboImage("build/outputs/roborazzi/record-sheet-dark.png")
    }

    @Test
    fun edit() {
        val record = SampleWallet.records.first { it.kind == TransactionKind.Expense }
        shot("edit", state(RecordForm.from(record, 0), record))
    }

    @Test
    fun editDark() {
        val record = SampleWallet.records.first { it.kind == TransactionKind.Expense }
        shot("edit-dark", state(RecordForm.from(record, 0), record), dark = true)
    }

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun japanese() = shot("new-ja", state(newRecord))

    @Test
    @Config(qualifiers = "w411dp-h1300dp-xxhdpi")
    fun review() {
        val record = SampleWallet.records.first { it.id == 20L }.copy(sourceLabel = "PayPay")
        shot("review", state(RecordForm.from(record, 0), record))
    }

    private val tree = treeWallet

    /** A chosen subcategory shows its path in the Category field. */
    @Test
    fun suggestions() {
        val cafes = tree.categories.first { it.name == "Cafés" }
        shot(
            "suggestions",
            state(newRecord.copy(categoryId = cafes.id)).copy(wallet = tree),
        )
    }

    /** All: the picker with every category, the chosen one ticked. */
    @Test
    @Config(qualifiers = "w411dp-h1300dp-xxhdpi")
    fun picker() {
        compose.setContent {
            WalletTheme {
                Surface(color = WalletTheme.colors.surface) {
                    CategoryPickerContent(tree, CategoryKind.Expense, selectedId = tree.categories.first { it.name == "Cafés" }.id, onPick = {})
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/record-picker.png")
    }

    /** A main category's page in the picker: back, it in general, then its subcategories, the chosen one ticked. */
    @Test
    @Config(qualifiers = "w411dp-h1300dp-xxhdpi")
    fun pickerPage() {
        val cafes = tree.categories.first { it.name == "Cafés" }
        compose.setContent {
            WalletTheme {
                Surface(color = WalletTheme.colors.surface) {
                    CategoryPickerContent(tree, CategoryKind.Expense, selectedId = cafes.id, onPick = {}, initialOpen = cafes.parentId)
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/record-picker-page.png")
    }

    @Test
    fun transfer() = shot("transfer", state(newRecord.copy(kind = TransactionKind.Transfer, amount = "10,000", accountId = 2, toAccountId = 3)))

    /** A buy: a transfer into an investment account, and the fund it goes into. */
    private fun buying(): RecordUiState.Ready {
        val wallet = SampleWallet.Investing.wallet
        val form = newRecord.copy(kind = TransactionKind.Transfer, amount = "30,000", accountId = 2, toAccountId = SampleWallet.Investing.ACCOUNT, units = "7,020")
        return state(form).copy(wallet = wallet, invested = form.invested(wallet), fund = wallet.fund(61))
    }

    @Test
    fun buy() = shot("buy", buying())

    @Test
    @Config(qualifiers = "ja-w411dp-h891dp-xxhdpi")
    fun buyInJapanese() = shot("buy-ja", buying())

    private fun sheet(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { WalletTheme { Surface(color = WalletTheme.colors.surface) { content() } } }
        // The search waits a moment for the typing to stop.
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/fund-$name.png")
    }

    private val market = listOf("eMAXIS Slim 米国株式（S&P500）", "eMAXIS Slim 全世界株式（オール・カントリー）", "eMAXIS Slim 先進国株式インデックス").mapIndexed { i, n -> MarketFund("$i", n) }

    @Test
    fun fundSearch() = sheet("search") { AddFundContent(SampleWallet.wallet.settings, { market }, { FundSaved.Done }, {}, initialQuery = "eMAXIS Slim") }

    @Test
    fun fundAdd() = sheet("add") { AddFundContent(SampleWallet.wallet.settings, { market }, { FundSaved.Done }, {}, initialPicked = market[0]) }

    @Test
    fun fundEdit() = sheet("edit") { EditFundContent(SampleWallet.Investing.wallet.fund(61)!!, SampleWallet.wallet.settings, { _, _ -> FundSaved.Done }, { FundSaved.Done }, {}) }

    @Test
    fun fundWorth() = sheet("worth") { EditFundContent(SampleWallet.Investing.wallet.fund(62)!!, SampleWallet.wallet.settings, { _, _ -> FundSaved.Done }, { FundSaved.Done }, {}) }
}
