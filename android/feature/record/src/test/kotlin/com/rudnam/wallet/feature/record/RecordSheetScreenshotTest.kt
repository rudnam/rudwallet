package com.rudnam.wallet.feature.record

import androidx.compose.material3.Surface
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.ui.CategoryPickerContent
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
}
