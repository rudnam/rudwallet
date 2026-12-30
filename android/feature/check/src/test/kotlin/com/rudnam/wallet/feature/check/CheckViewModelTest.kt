package com.rudnam.wallet.feature.check

import com.rudnam.wallet.core.data.repository.RecordEvent
import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.model.BulkChange
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.testing.TestActivityRepository
import com.rudnam.wallet.core.testing.TestMomentsRepository
import com.rudnam.wallet.core.testing.TestRecordRepository
import com.rudnam.wallet.core.testing.TestWalletRepository
import java.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CheckViewModelTest {
    private val wallet = TestWalletRepository()
    private val activity = TestActivityRepository()
    private val records = TestRecordRepository()
    private val moments = TestMomentsRepository()
    private val events = RecordEvents()
    private val heard = mutableListOf<RecordEvent>()

    private val family = SampleWallet.records.first() // no amount yet
    private val coffee = SampleWallet.records[1].copy(id = 30, status = TransactionStatus.Review, categoryId = 13)
    private val new = coffee.copy(id = 31, payee = "Amazon", categoryId = null, suggestedCategoryId = 11, guessedCategoryIds = listOf(11, 10, 99))

    @Before
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun done() = Dispatchers.resetMain()

    private fun TestScope.model(vararg waiting: Transaction): CheckViewModel {
        wallet.send(SampleWallet.wallet, transactions = SampleWallet.records)
        activity.sendReview(waiting.toList())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { events.all.collect { heard += it } }
        return CheckViewModel(wallet, activity, records, moments, events, Clock.fixed(SampleWallet.now, SampleWallet.zone)).also { vm ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        }
    }

    private val CheckViewModel.ready get() = uiState.value as CheckUiState.Ready

    @Test
    fun guessesTheLikeliestFirstAndOnlyWhatTheWalletHas() {
        val names = { t: Transaction -> Waiting(t).guesses(SampleWallet.wallet).map { it.name } }
        assertEquals(listOf("Groceries", "Food & Drinks"), names(new))
        assertEquals(listOf("Coffee"), names(coffee))
        assertFalse(Waiting(family).plain)
        assertTrue(Waiting(coffee).against(SampleWallet.wallet.category(11)!!))
        assertFalse(Waiting(new).against(SampleWallet.wallet.category(11)!!))
    }

    @Test
    fun filesOneAndSaysHowToUndoIt() = runTest {
        val vm = model(new, coffee)
        vm.file(new, 11)
        val (id, input) = records.updated.single()
        assertEquals(31L, id)
        assertEquals(TransactionStatus.Confirmed, input.status)
        assertEquals(11L, input.categoryId)
        assertEquals(RecordEvent.Filed(new, 11, learned = false), heard.single())
        assertEquals(listOf(30L), vm.ready.waiting.map { it.record.id })
        // What this month comes to there: Life Supermarket, twice.
        assertEquals(listOf("Groceries" to 7_630L), vm.ready.filed.map { it.first.name to it.second })
    }

    @Test
    fun comesBackWhenItCouldNotBeFiled() = runTest {
        val vm = model(new)
        records.next = SaveResult.Refused("no")
        vm.file(new, 11)
        assertEquals(listOf(31L), vm.ready.waiting.map { it.record.id })
        assertEquals(RecordEvent.Failed("no"), heard.single())
    }

    @Test
    fun comesBackWithUndo() = runTest {
        val vm = model(new)
        vm.drop(new)
        assertEquals(listOf(31L), records.deleted)
        assertTrue(vm.ready.waiting.isEmpty())
        activity.sendReview(emptyList())
        activity.sendReview(listOf(new))
        assertEquals(listOf(31L), vm.ready.waiting.map { it.record.id })
    }

    @Test
    fun confirmsTheOnesWithACategoryTogether() = runTest {
        val vm = model(family, new, coffee, coffee.copy(id = 32), coffee.copy(id = 33, duplicateOfId = 19))
        vm.fileAll()
        assertEquals(BulkChange.Confirm(listOf(30, 32)), activity.changes.single())
        assertEquals(RecordEvent.FiledAll(2), heard.single())
        assertEquals(listOf(20L, 31L, 33L), vm.ready.waiting.map { it.record.id })
    }

    @Test
    fun aPossibleDuplicateShowsWhatItLooksLikeUntilItsKept() = runTest {
        activity.matches = mapOf(19L to SampleWallet.records[1])
        val vm = model(coffee.copy(duplicateOfId = 19))
        assertTrue(vm.ready.waiting.single().twin)
        assertEquals(19L, vm.ready.waiting.single().match?.id)
        vm.keep(coffee)
        assertFalse(vm.ready.waiting.single().twin)
        assertTrue(vm.ready.waiting.single().plain)
    }
}
