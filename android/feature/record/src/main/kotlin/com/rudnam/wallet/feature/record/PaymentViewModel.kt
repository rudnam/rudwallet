package com.rudnam.wallet.feature.record

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.rudnam.wallet.core.data.repository.Fetched
import com.rudnam.wallet.core.data.repository.RecordEvent
import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.data.repository.RecordRepository
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.RecordInput
import com.rudnam.wallet.core.model.Shop
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.asInput
import com.rudnam.wallet.feature.record.navigation.PaymentRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface PaymentUiState {
    data object Loading : PaymentUiState

    /** It isn't on the phone, or was deleted: the page closes. */
    data object Gone : PaymentUiState

    data class Ready(
        val wallet: Wallet,
        val record: Transaction,
        /** What else the user did at its shop; null when it has none, or until it's known. */
        val shop: Shop? = null,
        val uses: Map<Long, Int> = emptyMap(),
        /** Its category changed, and the shop's others aren't there. */
        val asking: Asking? = null,
    ) : PaymentUiState

    data class Asking(val category: Category, val others: Int)
}

internal interface PaymentActions {
    /** Another category, or none. */
    fun change(categoryId: Long?)

    /** Whether the shop's others go there too. */
    fun answer(all: Boolean)
    fun note(note: String)

    /** Another time at the shop, in place of this one. */
    fun open(record: Transaction)
}

/** A record, opened: what it was, what else the user spent there, and the few things to do with it. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PaymentViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val wallet: WalletRepository,
    private val records: RecordRepository,
    private val events: RecordEvents,
    private val clock: Clock,
) : ViewModel(), PaymentActions {
    private val route = savedState.toRoute<PaymentRoute>()

    private val record = MutableStateFlow<Transaction?>(null)
    private val gone = MutableStateFlow(false)
    private val shop = MutableStateFlow<Shop?>(null)
    private val uses = MutableStateFlow<Map<Long, Int>>(emptyMap())
    private val asking = MutableStateFlow<Pair<Long, Int>?>(null)

    val uiState: StateFlow<PaymentUiState> = combine(wallet.wallet, record, shop, uses, combine(asking, gone, ::Pair)) { w, r, s, u, (a, gone) ->
        when {
            gone -> PaymentUiState.Gone
            w == null || r == null -> PaymentUiState.Loading
            else -> PaymentUiState.Ready(w, r, s?.takeIf { it.records > 1 }, u, a?.let { (id, others) -> w.category(id)?.let { PaymentUiState.Asking(it, others) } })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PaymentUiState.Loading)

    init {
        viewModelScope.launch {
            load(route.id)
            uses.value = records.habits().categoryUse
        }
        // It follows what the phone has: a change made in the form over it, or undone.
        viewModelScope.launch {
            record.filterNotNull().distinctUntilChangedBy { it.id to it.occurredAt }
                .flatMapLatest { r -> wallet.transactions(r.occurredAt, r.occurredAt.plusMillis(1)).map { list -> list.firstOrNull { it.id == r.id } } }
                .collect { found -> if (found != null) record.update { if (it?.id == found.id) found else it } }
        }
        viewModelScope.launch {
            events.all.collect { event ->
                val id = record.value?.id
                if (event is RecordEvent.Changed && event.id == id) load(id)
                if (event is RecordEvent.Deleted && event.id == id) gone.value = true
            }
        }
        viewModelScope.launch {
            record.filterNotNull().distinctUntilChangedBy { Triple(it.payee, it.kind, it.categoryId) }.collectLatest { r ->
                if (r.payee.isEmpty() || r.kind == TransactionKind.Transfer) shop.value = null
                else records.shop(r.payee, r.kind, clock.zone)?.let { shop.value = it }
            }
        }
    }

    private suspend fun load(id: Long) {
        val found = records.get(id)
        if (found == null) gone.value = true else record.value = found
    }

    override fun open(record: Transaction) {
        this.record.value = record
    }

    override fun change(categoryId: Long?) {
        val r = record.value ?: return
        val s = shop.value
        val others = if (s != null && categoryId != null) s.records - 1 - (s.categories[categoryId] ?: 0) else 0
        viewModelScope.launch {
            // The shop's own category changes only once they've said so, or when this is all there is.
            if (!save(r, r.asInput(remember = if (others > 0) false else null).copy(categoryId = categoryId))) return@launch
            if (categoryId != null && others > 0) asking.value = categoryId to others
            else events.send(RecordEvent.Changed(r.id, r.toInputForUndo()))
        }
    }

    override fun answer(all: Boolean) {
        val (category, _) = asking.value ?: return
        asking.value = null
        val r = record.value ?: return
        if (!all) return
        viewModelScope.launch {
            when (val filed = records.fileShop(r.payee, category)) {
                is Fetched.Done -> events.send(RecordEvent.ShopFiled(filed.value + 1, category))
                is Fetched.Failed -> events.send(RecordEvent.Failed(filed.message))
                else -> events.send(RecordEvent.Failed(null))
            }
        }
    }

    override fun note(note: String) {
        val r = record.value ?: return
        val text = note.trim().take(500)
        if (text != r.note) viewModelScope.launch { save(r, r.asInput().copy(note = text)) }
    }

    private suspend fun save(r: Transaction, input: RecordInput): Boolean = when (val result = records.update(r.id, input)) {
        is SaveResult.Saved -> true.also { record.value = result.record }
        SaveResult.Queued, SaveResult.Done -> true.also { load(r.id) }
        else -> false.also { events.send(RecordEvent.Failed((result as? SaveResult.Refused)?.message)) }
    }
}
