package com.rudnam.wallet.feature.moments

import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.model.GoalPart
import com.rudnam.wallet.core.testing.MainDispatcherRule
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestGoalRepository
import com.rudnam.wallet.core.testing.TestMomentsRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MomentsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val wallet = TestWalletRepository().apply { send(SampleWallet.wallet, SampleWallet.budgets, SampleWallet.records) }
    private val goals = TestGoalRepository().apply { plan.value = SampleWallet.plan }
    private val moments = TestMomentsRepository()
    private val clock = Clock.fixed(SampleWallet.now, SampleWallet.zone)

    @Test
    fun `parts move in round steps, up to what a goal needs, and what's left follows`() = runTest {
        moments.payday.value = payday
        val vm = PaydayViewModel(wallet, goals, moments, clock)
        suspend fun ready() = vm.uiState.first { it is PaydayUiState.Ready } as PaydayUiState.Ready
        // A fiftieth of 280,000 is 5,600: ten thousand at a time.
        assertEquals(10_000L, ready().step)
        assertEquals(payday.left, ready().left)
        val trip = ready().parts.first()
        assertEquals(20_000L, trip.more(ready().step))
        assertEquals(10_000L, trip.less(ready().step))
        assertEquals(68_000L, trip.copy(amount = 65_000).more(ready().step))
        assertEquals(0L, trip.copy(amount = 0).less(ready().step))

        vm.set(1, 25_000)
        assertEquals(payday.left - 10_000, ready().left)
        moments.result = ChangeResult.Offline
        vm.save()
        assertEquals(ChangeResult.Offline, ready().failed)
        assertFalse(vm.finished.value)
        moments.result = ChangeResult.Saved
        vm.save()
        assertEquals(payday.transactionId to listOf(GoalPart(1, 25_000), GoalPart(2, 8_000)), moments.shared.last())
        assertTrue(vm.finished.value)
    }

    @Test
    fun `what's left over can go to the goal, up to what it needs, and the month stays till the page closes`() = runTest {
        moments.monthEnd.value = monthEnd
        val vm = MonthEndViewModel(wallet, goals, moments, clock)
        suspend fun ready() = vm.uiState.first { it is MonthEndUiState.Ready } as MonthEndUiState.Ready
        assertEquals("Trip to Okinawa", ready().goal?.name)
        assertEquals(54_200L, ready().most)
        assertEquals(1_000L, ready().step)
        vm.finish(30_000)
        assertEquals(monthEnd.month to GoalPart(1, 30_000), moments.closed.single())
        assertEquals(MonthEndViewModel.Finished.Saved, vm.finished.value)
        assertEquals(monthEnd, ready().month)
    }

    @Test
    fun `with nothing left over there's no goal to ask about`() = runTest {
        moments.monthEnd.value = monthEnd.copy(leftOver = 0)
        val vm = MonthEndViewModel(wallet, goals, moments, clock)
        assertNull((vm.uiState.first { it is MonthEndUiState.Ready } as MonthEndUiState.Ready).goal)
        vm.finish(0)
        assertEquals(MonthEndViewModel.Finished.Closed, vm.finished.value)
    }

    @Test
    fun `with nothing to show the pages close`() = runTest {
        assertEquals(PaydayUiState.Gone, PaydayViewModel(wallet, goals, moments, clock).uiState.first { it != PaydayUiState.Loading })
        assertEquals(MonthEndUiState.Gone, MonthEndViewModel(wallet, goals, moments, clock).uiState.first { it != MonthEndUiState.Loading })
    }
}
