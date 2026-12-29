package com.rudnam.wallet.feature.record

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.testing.MainDispatcherRule
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestInvestmentRepository
import com.rudnam.wallet.core.testing.TestRecordRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import com.rudnam.wallet.feature.record.navigation.RecordRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RecordViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val wallet = TestWalletRepository().apply { send(SampleWallet.wallet, SampleWallet.budgets, SampleWallet.records) }
    private val records = TestRecordRepository().apply { records = SampleWallet.records.associateBy { it.id } }
    private val investments = TestInvestmentRepository()
    private val events = RecordEvents()

    private fun viewModel(id: Long = 18) =
        RecordViewModel(SavedStateHandle(RecordRoute(id)), wallet, records, investments, events)

    private suspend fun RecordViewModel.ready() = uiState.first { it is RecordUiState.Ready } as RecordUiState.Ready

    @Test
    fun `opening the category picker lets a category be picked or cleared`() = runTest {
        val vm = viewModel()
        vm.ready()
        vm.showAllCategories(true)
        assertTrue(vm.ready().pickingCategory)
        vm.pickCategory(13L)
        assertFalse(vm.ready().pickingCategory)
        assertEquals(13L, vm.ready().form.categoryId)
        vm.showAllCategories(true)
        vm.pickCategory(null)
        assertFalse(vm.ready().pickingCategory)
        assertEquals(null, vm.ready().form.categoryId)
    }

    @Test
    fun `an edit asks before saving what it changes, and offline it says a connection is needed`() = runTest {
        val vm = viewModel()
        vm.ready()
        vm.setKind(TransactionKind.Income)
        vm.save()
        // An expense's category doesn't fit an income, so it goes too.
        assertEquals(listOf(Change.Field.Type, Change.Field.Category), vm.ready().confirming!!.map { it.field })
        records.next = SaveResult.Offline
        vm.confirmChanges()
        assertEquals(RecordProblem.Offline, vm.ready().problem)
        assertEquals(18L, records.updated.single().first)
    }
}
