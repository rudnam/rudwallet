package com.rudnam.wallet.feature.goals

import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.data.repository.Fetched
import com.rudnam.wallet.core.testing.MainDispatcherRule
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestGoalRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GoalsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val wallet = TestWalletRepository().apply { send(SampleWallet.wallet) }
    private val goals = TestGoalRepository(planAnswer = SampleWallet.plan)
    private val trip = SampleWallet.plan.goals.first()
    private fun viewModel() = GoalsViewModel(wallet, goals, Clock.fixed(SampleWallet.now, SampleWallet.zone))

    private suspend fun GoalsViewModel.ready(which: (GoalsUiState.Ready) -> Boolean = { true }) = uiState.first { it is GoalsUiState.Ready && which(it) } as GoalsUiState.Ready

    @Test
    fun `the plan comes up with the page, and a page with none says why`() = runTest {
        goals.failure = Fetched.Offline
        val vm = viewModel()
        vm.onResume()
        assertEquals(GoalsProblem.Offline, vm.ready { it.problem != null }.problem)
        // Nobody asked: nothing pops up.
        assertTrue(vm.messages.value.isEmpty())

        goals.failure = null
        vm.refresh()
        val ready = vm.ready { it.plan != null && it.problem == null }
        assertEquals(3, ready.plan!!.goals.size)
    }

    @Test
    fun `pulled down without a connection, it says so and keeps what it has`() = runTest {
        val vm = viewModel()
        vm.onResume()
        vm.ready { it.plan != null }
        goals.failure = Fetched.Offline
        vm.refresh()
        assertEquals(listOf<GoalsMessage>(GoalsMessage.Offline), vm.messages.value)
        assertNotNull(vm.ready().plan)
    }

    @Test
    fun `the slider saves only what goes towards it each month`() = runTest {
        viewModel().setMonthly(trip, 20_000)
        assertEquals(trip.id to trip.input.copy(monthly = 20_000), goals.updated.single())
    }

    @Test
    fun `a goal reached is marked done, and says so`() = runTest {
        val vm = viewModel()
        vm.markDone(trip)
        assertTrue(goals.updated.single().second.done)
        assertEquals(GoalsMessage.Done, vm.messages.value.single())
    }

    @Test
    fun `a change that can't be made says why, on the page or in its sheet`() = runTest {
        val vm = viewModel()
        goals.result = ChangeResult.Offline
        vm.deleteMoney(trip, trip.deposits.first())
        assertEquals(GoalsMessage.Offline, vm.messages.value.single())
        vm.messageShown(GoalsMessage.Offline)

        // The sheet stays open and says it itself.
        assertEquals(ChangeResult.Offline, vm.addMoney(trip, 5_000))
        assertTrue(vm.messages.value.isEmpty())

        goals.result = ChangeResult.Saved
        assertEquals(ChangeResult.Saved, vm.addMoney(trip, 5_000))
        assertEquals(GoalsMessage.AddedMoney(5_000), vm.messages.value.single())
    }

    @Test
    fun `no month is ready putting nothing towards it`() {
        assertNull(trip.readyAt(0, java.time.YearMonth.of(2026, 11)))
    }
}
