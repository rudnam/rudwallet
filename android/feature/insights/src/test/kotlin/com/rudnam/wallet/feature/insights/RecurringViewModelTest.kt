package com.rudnam.wallet.feature.insights

import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.model.RecurringKind
import com.rudnam.wallet.core.testing.MainDispatcherRule
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestRecurringRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RecurringViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val nisa = SampleWallet.Investing.ACCOUNT
    private val wallet = TestWalletRepository().apply { send(SampleWallet.Investing.wallet, SampleWallet.budgets, SampleWallet.records) }
    private val recurring = TestRecurringRepository()

    @Test
    fun `a monthly buy is a transfer into the investment account, named by it unless named`() = runTest {
        val vm = RecurringViewModel(wallet, recurring, RecordEvents(), Clock.fixed(SampleWallet.now, SampleWallet.zone))
        vm.uiState.first { it is RecurringUiState.Ready }
        vm.setRepeats(true)
        vm.setCategory(13)
        vm.setTransfer()
        vm.setAmount("30,000")
        assertEquals(nisa, vm.editor.value!!.toAccountId)

        // Not from the account it goes into.
        vm.setAccount(nisa)
        vm.save()
        assertTrue(vm.editor.value!!.invalidAccounts)
        vm.setAccount(2)
        vm.save()
        val saved = recurring.created.single()
        assertEquals("NISA", saved.name)
        assertEquals(RecurringKind.Bill, saved.kind)
        assertEquals(2L to nisa, saved.accountId to saved.toAccountId)
        assertNull(saved.categoryId)

        // Anything else needs a name, and goes nowhere of the user's own.
        vm.setRepeats(true)
        vm.setAmount("1590")
        vm.setTransfer()
        vm.setKind(RecurringKind.Subscription)
        vm.save()
        assertTrue(vm.editor.value!!.invalidName)
        vm.setName("Netflix")
        vm.save()
        assertNull(recurring.created.last().toAccountId)
    }

    @Test
    fun `adding from a kind's page starts as that kind`() = runTest {
        val vm = RecurringViewModel(wallet, recurring, RecordEvents(), Clock.fixed(SampleWallet.now, SampleWallet.zone))
        vm.uiState.first { it is RecurringUiState.Ready }
        vm.createRepeating(Repeating.Bills)
        assertEquals(RecurringKind.Bill, vm.editor.value!!.kind)
        vm.createRepeating(Repeating.Transfers)
        assertTrue(vm.editor.value!!.transfer)
        assertEquals(nisa, vm.editor.value!!.toAccountId)
    }
}
