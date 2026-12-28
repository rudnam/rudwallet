package com.rudnam.wallet.feature.activity

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestActivityRepository
import com.rudnam.wallet.core.testing.TestRecordRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock

/** What Activity says after a change stays on screen, with its Undo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ActivityMessagesTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `after a payment isn't recorded, Undo is there to press`() {
        val wallet = TestWalletRepository().apply { send(SampleWallet.wallet, SampleWallet.budgets, SampleWallet.records) }
        val activity = TestActivityRepository().apply { sendReview(SampleWallet.records.take(1)) }
        val viewModel = ActivityViewModel(SavedStateHandle(), wallet, activity, TestRecordRepository(), Clock.fixed(SampleWallet.now, SampleWallet.zone))
        val snackbar = SnackbarHostState()
        val navigation = object : ActivityNavigation {
            override fun openRecord(record: Transaction) {}
            override fun addRecord() {}
            override fun openDuplicates() {}
            override fun back() {}
        }
        compose.setContent { WalletTheme { ActivityDestination(navigation, snackbar, viewModel) } }
        compose.waitForIdle()
        compose.runOnIdle { viewModel.discard((viewModel.uiState.value as ActivityUiState.Ready).toReview.single()) }
        compose.waitForIdle()
        assertEquals("Didn’t record FamilyMart", snackbar.currentSnackbarData?.visuals?.message)
        assertEquals("Undo", snackbar.currentSnackbarData?.visuals?.actionLabel)
    }
}
