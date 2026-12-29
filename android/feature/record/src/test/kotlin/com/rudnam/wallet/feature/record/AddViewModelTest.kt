package com.rudnam.wallet.feature.record

import com.rudnam.wallet.core.data.repository.RecordEvent
import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.data.repository.RecordHabits
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.model.Again
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.testing.MainDispatcherRule
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestInvestmentRepository
import com.rudnam.wallet.core.testing.TestRecordRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import com.rudnam.wallet.core.ui.FundSaved
import com.rudnam.wallet.core.ui.PadKey
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class AddViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val wallet = TestWalletRepository().apply { send(SampleWallet.wallet, SampleWallet.budgets, SampleWallet.records) }
    private val records = TestRecordRepository()
    private val investments = TestInvestmentRepository()
    private val events = RecordEvents()
    private val clock = Clock.fixed(SampleWallet.now, SampleWallet.zone)
    private val saved = SampleWallet.records.first { it.id == 18L }

    private fun viewModel() = AddViewModel(wallet, records, investments, events, clock)

    private suspend fun AddViewModel.ready() = uiState.first { it is AddUiState.Ready } as AddUiState.Ready

    private fun AddViewModel.type(vararg keys: String) = keys.forEach { press(PadKey.Digits(it)) }

    @Test
    fun `it starts in the last account, and a tap on a category saves it as of now`() = runTest {
        records.lastAccount = 3
        records.next = SaveResult.Saved(saved)
        val sent = mutableListOf<RecordEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { events.all.collect { sent += it } }
        val vm = viewModel()
        assertEquals(3L, vm.ready().form.accountId)

        vm.save(10)
        assertEquals(RecordProblem.NoAmount, vm.ready().problem)
        assertFalse(vm.finished.value)

        vm.type("1", "200")
        vm.save(10)
        val input = records.added.single()
        assertEquals(listOf(1200L, 10L, 3L, SampleWallet.now), listOf(input.amount, input.categoryId, input.accountId, input.occurredAt))
        assertTrue(vm.finished.value)
        assertEquals(listOf<RecordEvent>(RecordEvent.Added(saved)), sent)
    }

    @Test
    fun `a shop paid before puts its category first, and its kind and account in`() = runTest {
        val coffee = SampleWallet.records.first { it.payee == "Doutor" }
        records.habits = RecordHabits(mapOf("Doutor" to coffee), mapOf(10L to 5), emptyList())
        val vm = viewModel()
        assertEquals(emptyList<Long?>(), vm.ready().first)
        vm.kind(TransactionKind.Income)
        vm.payee("Doutor")
        val state = vm.ready()
        assertEquals(listOf(coffee.categoryId), state.first)
        assertEquals(TransactionKind.Expense, state.form.kind)
        assertEquals(coffee.accountId, state.form.accountId)
        // For another kind it says nothing.
        vm.kind(TransactionKind.Income)
        assertEquals(emptyList<Long?>(), vm.ready().first)
    }

    @Test
    fun `what's added often is offered until something is typed, and goes in as it is`() = runTest {
        val coffee = Again(TransactionKind.Expense, "Doutor", 380, 3, 13)
        records.again.value = listOf(coffee, coffee.copy(categoryId = 999))
        val vm = viewModel()
        // One whose category is gone isn't offered.
        assertEquals(listOf(coffee), vm.ready().again)
        assertTrue(vm.ready().offersAgain)
        vm.type("5")
        assertFalse(vm.ready().offersAgain)
        vm.add(coffee)
        val input = records.added.single()
        assertEquals(listOf("Doutor", 380L, 3L, 13L), listOf(input.payee, input.amount, input.accountId, input.categoryId))
    }

    @Test
    fun `choosing the other side's account swaps the two`() = runTest {
        records.lastAccount = 1
        val vm = viewModel()
        vm.ready()
        vm.kind(TransactionKind.Transfer)
        vm.toAccount(3)
        assertEquals(1L to 3L, vm.ready().form.let { it.accountId to it.toAccountId })
        assertFalse(vm.ready().movable)
        vm.type("5")
        assertTrue(vm.ready().movable)
        vm.account(3)
        assertEquals(3L to 1L, vm.ready().form.let { it.accountId to it.toAccountId })
    }

    @Test
    fun `a transfer into an investment account buys the fund last bought there, until another is chosen`() = runTest {
        val nisa = SampleWallet.Investing.ACCOUNT
        wallet.send(SampleWallet.Investing.wallet, SampleWallet.budgets, SampleWallet.records)
        records.habits = RecordHabits(emptyMap(), emptyMap(), emptyList(), funds = mapOf(nisa to 61L))
        // Not taken, so the page stays for the next try.
        records.next = SaveResult.Offline
        val vm = viewModel()
        assertEquals(null, vm.ready().invested)
        vm.kind(TransactionKind.Transfer)
        vm.toAccount(nisa)
        assertEquals(61L, vm.ready().fund?.id)

        vm.type("5", "000")
        vm.units("many")
        vm.save(null)
        assertEquals(RecordProblem.BadUnits, vm.ready().problem)
        vm.units("1,170")
        vm.save(null)
        assertEquals(RecordProblem.Offline, vm.ready().problem)
        assertEquals(61L to 1_170L, records.added.last().let { it.fundId to it.units })

        // Worth what the user says: it has no units. And none chosen stays none.
        vm.fund(62)
        vm.save(null)
        assertEquals(62L to null, records.added.last().let { it.fundId to it.units })
        vm.fund(null)
        vm.save(null)
        assertEquals(null, records.added.last().fundId)

        // One added from the page is chosen.
        assertEquals(FundSaved.Done, vm.addFund(FundInput("Gold", "", 0, 0)))
        assertEquals(nisa, investments.created.single().first)
        assertEquals(101L, vm.ready().form.fundId)
    }
}
