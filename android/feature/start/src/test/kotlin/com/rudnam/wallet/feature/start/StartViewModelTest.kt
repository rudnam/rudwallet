package com.rudnam.wallet.feature.start

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.model.Start
import com.rudnam.wallet.core.testing.MainDispatcherRule
import com.rudnam.wallet.core.testing.TestAuthRepository
import com.rudnam.wallet.core.testing.TestSettingsRepository
import com.rudnam.wallet.core.testing.TestStartRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import com.rudnam.wallet.feature.start.navigation.StartRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The first screens' answers, and what's made of them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "ja-rJP")
class StartViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val start = TestStartRepository()
    private val settings = TestSettingsRepository()

    private fun viewModel(inside: Boolean = false) =
        StartViewModel(SavedStateHandle(StartRoute(inside)), start, settings, TestWalletRepository(), TestAuthRepository())

    private val names = Place.entries.associateWith { it.name }

    @Test
    fun `a goal is planned in the phone's currency, at about what's usual`() {
        val vm = viewModel()
        vm.choose(GoalKind.Car)
        assertEquals(StartStep.Amount, vm.uiState.value.step)
        vm.next() // nothing typed yet
        assertEquals(StartStep.Amount, vm.uiState.value.step)
        vm.type("1,000,000")
        vm.next()
        vm.has(Place.Bank, 300_000)
        vm.has(Place.Card, 20_000)
        assertEquals(280_000L, vm.uiState.value.total)
        vm.next()
        val s = vm.uiState.value
        assertEquals("JPY", s.currency)
        assertEquals(85_000L, s.each) // 1,000,000 over 12 months, in round steps
        vm.setSaved(400_000)
        assertEquals(600_000L, vm.uiState.value.left)
        vm.finish("Car", names)
        assertEquals(
            Start(
                "JPY",
                listOf(Start.Account("Bank", AccountKind.Bank, "#3b6ea8", 300_000), Start.Account("Card", AccountKind.CreditCard, "#c8463d", -20_000)),
                Start.Goal("Car", "car", 1_000_000, 50_000, 400_000, true),
            ),
            start.kept,
        )
        assertEquals(0, start.sent) // nobody to send it for yet
    }

    @Test
    fun `it goes on to signing up, and coming back finds the plan`() = runTest {
        val vm = viewModel()
        vm.choose(GoalKind.Trip)
        vm.type("100,000")
        vm.next()
        vm.next()
        vm.finish("Trip", names)
        vm.signUp.first()
        assertEquals(StartStep.Plan, vm.uiState.value.step)
        assertFalse(vm.uiState.value.busy)
    }

    @Test
    fun `only tracking has no goal, and an amount left empty isn't an account`() {
        val vm = viewModel(inside = true)
        vm.choose(null)
        assertEquals(StartStep.Have, vm.uiState.value.step)
        vm.has(Place.Cash, 5_000)
        vm.has(Place.Cash, null)
        vm.has(Place.PayPay, 0)
        vm.finish("", names)
        assertNull(start.kept!!.goal)
        assertEquals(listOf("PayPay" to 0L), start.kept!!.accounts.map { it.name to it.balance })
        assertEquals(1, start.sent)
        vm.back()
        assertEquals(StartStep.What, vm.uiState.value.step)
    }

    @Test
    fun `another currency starts the amounts over`() {
        val vm = viewModel()
        vm.choose(GoalKind.Car)
        vm.type("1,000,000")
        vm.next()
        vm.has(Place.PayPay, 1_000)
        vm.setCurrency("USD")
        val s = vm.uiState.value
        assertEquals(StartStep.Amount, s.step)
        assertEquals("" to 2, s.typed to s.exponent)
        assertEquals(emptyMap<Place, Long>(), s.has)
        assertFalse(Place.PayPay in s.places)
        assertEquals(listOf(500_000L, 1_000_000L, 2_000_000L), GoalKind.Car.amounts("USD", 2))
    }

    @Test
    fun `something else needs a name, and another kind starts its amount over`() {
        val vm = viewModel()
        vm.choose(GoalKind.Other)
        vm.next()
        assertEquals(StartStep.Name, vm.uiState.value.step)
        vm.setName("A piano")
        vm.next()
        vm.type("50,000")
        vm.back()
        vm.back()
        vm.choose(GoalKind.Other)
        assertEquals("50,000", vm.uiState.value.typed)
        vm.back()
        vm.choose(GoalKind.Home)
        assertEquals("", vm.uiState.value.typed)
    }

    @Test
    fun `someone inside is told what's in the way, and can skip it`() {
        val vm = viewModel(inside = true)
        start.result = ChangeResult.Offline
        vm.choose(null)
        vm.finish("", names)
        assertEquals(ChangeResult.Offline, vm.uiState.value.failed)
        vm.back()
        assertNull(vm.uiState.value.failed)
        vm.skip()
        assertFalse(vm.uiState.value.busy)
    }
}
