package com.rudnam.wallet.feature.account

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.invoke
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.data.repository.CountResult
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.ui.FundSaved
import com.rudnam.wallet.core.testing.MainDispatcherRule
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestAccountRepository
import com.rudnam.wallet.core.testing.TestInvestmentRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import com.rudnam.wallet.feature.account.navigation.AccountRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccountViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val wallet = TestWalletRepository().apply { send(SampleWallet.wallet, SampleWallet.budgets, SampleWallet.records) }
    private val accounts = TestAccountRepository()
    private val investments = TestInvestmentRepository(SampleWallet.Investing.investments)
    private val clock = Clock.fixed(SampleWallet.now, SampleWallet.zone)

    private fun viewModel(id: Long) = AccountViewModel(SavedStateHandle(AccountRoute(id)), wallet, accounts, investments, clock)

    private suspend fun AccountViewModel.ready() = uiState.first { it is AccountUiState.Ready } as AccountUiState.Ready

    @Test
    fun `an account's month shows what went out and came in, transfers included`() = runTest {
        // PayPay: ¥480 + ¥0 to review (not counted) + ¥2,100 out; ¥10,000 in from MUFG.
        val paypay = viewModel(3).ready()
        assertEquals(2_580, paypay.out)
        assertEquals(10_000, paypay.into)
        assertTrue(paypay.records.all { it.accountId == 3L || it.toAccountId == 3L })
    }

    @Test
    fun `counting cash records the difference, or says it was right`() = runTest {
        val vm = viewModel(1)
        vm.ready()
        vm.startCounting()
        assertEquals("26450", vm.counting.value!!.text)
        vm.typeCount("abc")
        vm.saveCount()
        assertTrue(vm.counting.value!!.invalid)
        vm.typeCount("２５，０００円")
        vm.saveCount()
        assertEquals(listOf(1L to 25_000L), accounts.counted)
        assertNull(vm.counting.value)
        assertEquals(AccountMessage.AlreadyRight(25_000), vm.messages.value.single())

        accounts.countResult = CountResult.Offline
        vm.startCounting()
        vm.saveCount()
        assertEquals(AccountMessage.Offline, vm.messages.value.last())
    }

    @Test
    fun `an investment account shows its gain and every record, and asks again when its balance changes`() = runTest {
        wallet.send(SampleWallet.Investing.wallet, SampleWallet.budgets, SampleWallet.Investing.records + SampleWallet.records)
        val vm = viewModel(SampleWallet.Investing.ACCOUNT)
        val nisa = vm.ready()
        assertEquals(11_250L, nisa.investments!!.gain)
        assertEquals(listOf(32L, 31L, 30L), nisa.records.map { it.id })
        assertEquals(1, investments.refreshes)

        val dearer = SampleWallet.Investing.wallet.copy(accounts = SampleWallet.Investing.wallet.accounts.map { if (it.id == 6L) it.copy(balance = 140_000) else it })
        wallet.send(dearer, SampleWallet.budgets, SampleWallet.Investing.records)
        assertEquals(2, investments.refreshes)

        assertEquals(FundSaved.Done, vm.addFund(FundInput("Gold", "", 0, 5_000)))
        assertEquals(6L to "Gold", investments.created.single().let { (account, fund) -> account to fund.name })
        assertEquals(3, investments.refreshes)
        investments.result = ChangeResult.Refused("this fund has records")
        assertEquals(FundSaved.Refused("this fund has records"), vm.deleteFund(nisa.wallet.fund(61)!!))

        // The others don't ask.
        viewModel(1).ready()
        assertEquals(3, investments.refreshes)
    }

    @Test
    fun `offline before the server ever said, an investment account says so`() = runTest {
        wallet.send(SampleWallet.Investing.wallet, SampleWallet.budgets, SampleWallet.Investing.records)
        investments.answer.value = null
        val nisa = viewModel(6).ready()
        assertNull(nisa.investments)
        assertTrue(nisa.investmentsOffline)
        assertEquals(3, nisa.records.size)
    }

    @Test
    fun `months are named where they start, evenly where they don't all fit`() {
        val from = LocalDate.of(2026, 7, 30)
        fun named(count: Long, dayDp: Float) = (0L..count).map { from.plusDays(it) }.let { days ->
            days.indices.mapNotNull { i -> tickAt(days, i, dayDp)?.let { days[i].toString().take(7) to it } }
        }
        // A phone's width: every month, however many days it has.
        assertEquals(listOf("2026-08", "2026-09", "2026-10", "2026-11", "2026-12"), named(150, 1.8f).map { it.first })
        assertEquals(listOf("2026-09", "2026-11", "2027-01", "2027-03"), named(240, 1f).map { it.first })
        assertEquals(listOf("2027-01" to "y", "2028-01" to "y"), named(800, 0.2f))
        val days = (0L..9L).map { LocalDate.of(2026, 9, 1).plusDays(it) }
        // Within a month: its first and last day.
        assertEquals(listOf(0, 9), (0..9).filter { tickAt(days, it, 30f) == "MMMd" })
    }

    @Test
    fun `an account deleted elsewhere says so`() = runTest {
        assertEquals(AccountUiState.Gone, viewModel(99).uiState.first { it != AccountUiState.Loading })
    }
}
