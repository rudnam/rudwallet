package com.rudnam.wallet.feature.record

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.rudnam.wallet.core.data.repository.RecordEvent
import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.model.Shop
import com.rudnam.wallet.core.testing.MainDispatcherRule
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestRecordRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import com.rudnam.wallet.feature.record.navigation.PaymentRoute
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val market = SampleWallet.records.first { it.id == 16L }
    private val wallet = TestWalletRepository().apply { send(SampleWallet.wallet, SampleWallet.budgets, SampleWallet.records) }
    private val records = TestRecordRepository().apply { records = SampleWallet.records.associateBy { it.id } }
    private val events = RecordEvents()
    private val sent = mutableListOf<RecordEvent>()

    private fun TestScope.viewModel(id: Long = 16): PaymentViewModel {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { events.all.collect { sent += it } }
        return PaymentViewModel(SavedStateHandle(PaymentRoute(id)), wallet, records, events, Clock.fixed(SampleWallet.now, SampleWallet.zone))
    }

    private suspend fun PaymentViewModel.ready() = uiState.first { it is PaymentUiState.Ready } as PaymentUiState.Ready

    private fun shop(count: Int, categories: Map<Long?, Int>) = Shop("Life Supermarket", count, emptyList(), SampleWallet.records.filter { it.payee == "Life Supermarket" }, categories)

    @Test
    fun `another category asks about the shop's others, and all of them can go there`() = runTest {
        records.shop = shop(26, mapOf(11L to 25, 10L to 1))
        records.next = SaveResult.Saved(market.copy(categoryId = 10))
        val vm = viewModel()
        vm.ready()
        vm.change(10)
        // Only this one, until they say so: the shop keeps its category.
        assertEquals(10L to false, records.updated.single().second.let { it.categoryId to it.remember })
        assertEquals(24, vm.ready().asking?.others)
        assertEquals("Food & Drinks", vm.ready().asking?.category?.name)
        vm.answer(all = true)
        assertNull(vm.ready().asking)
        assertEquals(listOf("Life Supermarket" to 10L), records.filedShops)
        assertEquals(listOf<RecordEvent>(RecordEvent.ShopFiled(25, 10)), sent)
    }

    @Test
    fun `with no others it just changes, and can be undone`() = runTest {
        records.next = SaveResult.Saved(market.copy(categoryId = 10))
        val vm = viewModel()
        vm.ready()
        vm.change(10)
        assertNull(vm.ready().asking)
        assertEquals(11L, (sent.single() as RecordEvent.Changed).before.categoryId)
    }

    @Test
    fun `a change that doesn't go says so and leaves it as it was`() = runTest {
        records.next = SaveResult.Refused("No.")
        val vm = viewModel()
        vm.ready()
        vm.note("for the party")
        assertEquals("for the party", records.updated.single().second.note)
        assertEquals("", vm.ready().record.note)
        assertEquals(listOf<RecordEvent>(RecordEvent.Failed("No.")), sent)
    }

    @Test
    fun `it follows a change made elsewhere, and closes when the record is deleted`() = runTest {
        val vm = viewModel()
        assertEquals("", vm.ready().record.note)
        wallet.send(SampleWallet.wallet, SampleWallet.budgets, SampleWallet.records.map { if (it.id == 16L) it.copy(note = "milk") else it })
        assertEquals("milk", vm.ready().record.note)
        events.send(RecordEvent.Deleted(16, restorable = true))
        assertEquals(PaymentUiState.Gone, vm.uiState.first { it == PaymentUiState.Gone })
    }

    @Test
    fun `another time at the shop opens in its place`() = runTest {
        records.shop = shop(3, mapOf(11L to 3))
        val vm = viewModel()
        val other = vm.ready().shop!!.latest.first { it.id != 16L }
        vm.open(other)
        assertEquals(other.id, vm.ready().record.id)
    }
}
