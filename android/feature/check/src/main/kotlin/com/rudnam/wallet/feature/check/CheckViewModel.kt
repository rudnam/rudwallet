package com.rudnam.wallet.feature.check

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudnam.wallet.core.data.repository.ActivityRepository
import com.rudnam.wallet.core.data.repository.BulkOutcome
import com.rudnam.wallet.core.data.repository.MomentsRepository
import com.rudnam.wallet.core.data.repository.RecordEvent
import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.data.repository.RecordRepository
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.BulkChange
import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.Payday
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.asInput
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A payment waiting for a check. */
data class Waiting(
    val record: Transaction,
    /** The record a possible duplicate looks like, once it's found. */
    val match: Transaction? = null,
    /** A possible duplicate the user said is another payment: filed like any other. */
    val kept: Boolean = false,
) {
    val twin: Boolean get() = record.duplicateOfId != null && !kept

    /** An amount, and nothing to settle first: a tap on a category files it. */
    val plain: Boolean get() = record.amount > 0 && !twin && record.kind != TransactionKind.Transfer

    /** It goes with all the others that have a category. */
    val ready: Boolean get() = plain && record.duplicateOfId == null && record.categoryId != null

    /** Where it may go, the likeliest first: what its shop is known for, then what the server suggests, then its guesses. */
    fun guesses(wallet: Wallet): List<Category> =
        (listOf(record.categoryId, record.suggestedCategoryId) + record.guessedCategoryIds).distinct().mapNotNull(wallet::category)

    /** Going against what its shop is known for: worth asking whether that's for good. */
    fun against(category: Category): Boolean = record.payee.isNotEmpty() && record.categoryId != null && category.id != record.categoryId
}

sealed interface CheckUiState {
    data object Loading : CheckUiState

    data class Ready(
        val wallet: Wallet,
        /** Newest first. */
        val waiting: List<Waiting>,
        /** What this month comes to in the categories just filed under, the most first. */
        val filed: List<Pair<Category, Long>> = emptyList(),
        /** What's left until the next pay, where that's followed. */
        val payday: Payday? = null,
    ) : CheckUiState {
        val ready: List<Waiting> get() = waiting.filter { it.ready }
    }
}

/** What can be done with what's waiting. */
interface CheckActions {
    /** Confirms it under a category (null for a transfer). [remember]: whether its shop goes there from now on. */
    fun file(record: Transaction, categoryId: Long?, remember: Boolean? = null)

    /** Doesn't record it. */
    fun drop(record: Transaction)

    /** Confirms every one that has a category. */
    fun fileAll()

    /** It isn't the payment it looks like. */
    fun keep(record: Transaction)
}

@HiltViewModel
class CheckViewModel @Inject constructor(
    private val wallet: WalletRepository,
    private val activity: ActivityRepository,
    private val records: RecordRepository,
    private val moments: MomentsRepository,
    private val events: RecordEvents,
    private val clock: Clock,
) : ViewModel(), CheckActions {
    // Answered here: gone at once, while the server hears about it.
    private val gone = MutableStateFlow<Set<Long>>(emptySet())
    private val kept = MutableStateFlow<Set<Long>>(emptySet())
    private val matches = MutableStateFlow<Map<Long, Transaction>>(emptyMap())
    private val filedUnder = MutableStateFlow<Set<Long>>(emptySet())

    private val month = YearMonth.now(clock)
    private val from = month.atDay(1).atStartOfDay(clock.zone).toInstant()
    private val to = month.plusMonths(1).atDay(1).atStartOfDay(clock.zone).toInstant()

    private val waiting = combine(activity.toReview, gone, kept, matches) { list, gone, kept, matches ->
        list.filter { it.id !in gone }.map { Waiting(it, it.duplicateOfId?.let(matches::get), it.id in kept) }
    }

    private val filed = combine(wallet.transactions(from, to), filedUnder, wallet.wallet) { list, ids, w ->
        ids.mapNotNull { w?.category(it) }
            .map { c -> c to list.filter { it.confirmed && it.categoryId == c.id }.sumOf { it.amount } }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(5)
    }

    val uiState: StateFlow<CheckUiState> = combine(wallet.wallet, waiting, filed, moments.payday) { w, list, filed, payday ->
        if (w == null) CheckUiState.Loading else CheckUiState.Ready(w, list, filed, payday?.takeIf { it.follow })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CheckUiState.Loading)

    init {
        viewModelScope.launch {
            activity.toReview.collect { list ->
                // One that left the list and comes back (Undo) shows again.
                val ids = list.mapTo(HashSet()) { it.id }
                gone.update { g -> g.filterTo(HashSet()) { it in ids } }
                for (t in list) {
                    val id = t.duplicateOfId ?: continue
                    if (id !in matches.value) activity.match(id, t.occurredAt)?.let { found -> matches.update { it + (id to found) } }
                }
            }
        }
    }

    /** What came since: asked when the stack opens. */
    fun refresh() {
        viewModelScope.launch { activity.refreshReview() }
    }

    override fun file(record: Transaction, categoryId: Long?, remember: Boolean?) = answer(record) {
        val result = records.update(record.id, record.asInput(remember).copy(categoryId = categoryId, status = TransactionStatus.Confirmed))
        if (result.ok) {
            categoryId?.let { id -> filedUnder.update { it + id } }
            events.send(RecordEvent.Filed(record, categoryId, learned = remember == true))
        }
        result
    }

    override fun drop(record: Transaction) = answer(record) {
        records.delete(record.id).also { if (it.ok) events.send(RecordEvent.Dropped(record)) }
    }

    override fun fileAll() {
        val all = (uiState.value as? CheckUiState.Ready)?.ready.orEmpty().map { it.record }
        if (all.isEmpty()) return
        gone.update { g -> g + all.map { it.id } }
        viewModelScope.launch {
            when (val outcome = activity.bulk(BulkChange.Confirm(all.map { it.id }))) {
                is BulkOutcome.Done -> {
                    filedUnder.update { ids -> ids + all.mapNotNull { it.categoryId } }
                    events.send(RecordEvent.FiledAll(outcome.result.changed))
                    changed()
                }
                else -> {
                    gone.update { g -> g - all.map { it.id }.toSet() }
                    events.send(RecordEvent.Failed((outcome as? BulkOutcome.Refused)?.message))
                }
            }
        }
    }

    override fun keep(record: Transaction) = kept.update { it + record.id }

    /** Takes it away and does [what]; it's back if that fails. */
    private fun answer(record: Transaction, what: suspend () -> SaveResult) {
        gone.update { it + record.id }
        viewModelScope.launch {
            val result = what()
            if (result.ok) {
                changed()
            } else {
                gone.update { it - record.id }
                events.send(RecordEvent.Failed((result as? SaveResult.Refused)?.message))
            }
        }
    }

    /** The totals, what's left of the pay, and the list, after a change. */
    private suspend fun changed() {
        wallet.refresh(from, to)
        activity.refreshReview()
        moments.refresh(clock.zone)
    }

    private val SaveResult.ok get() = this is SaveResult.Saved || this == SaveResult.Done || this == SaveResult.Queued
}
