package com.rudnam.wallet.feature.record

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudnam.wallet.core.data.repository.Fetched
import com.rudnam.wallet.core.data.repository.InvestmentRepository
import com.rudnam.wallet.core.data.repository.RecordEvent
import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.data.repository.RecordHabits
import com.rudnam.wallet.core.data.repository.RecordRepository
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.Again
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.model.RecordInput
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.FundSaved
import com.rudnam.wallet.core.ui.PadKey
import com.rudnam.wallet.core.ui.pressKey
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AddUiState {
    data object Loading : AddUiState

    data class Ready(
        val wallet: Wallet,
        val form: RecordForm,
        /** It happens when it's saved: no other time was chosen. */
        val now: Boolean,
        /** How often each category is used, to offer the likeliest. */
        val uses: Map<Long, Int>,
        /** Where the shop chosen went last. */
        val first: List<Long?>,
        val again: List<Again>,
        val payees: List<String>,
        val tags: List<String>,
        val invested: Account? = null,
        val fund: Fund? = null,
        val busy: Boolean = false,
        val problem: RecordProblem? = null,
        val serverMessage: String? = null,
    ) : AddUiState {
        /** Nothing typed yet: what the user keeps adding is offered instead of the categories. */
        val offersAgain: Boolean get() = form.amount.isEmpty() && form.kind == TransactionKind.Expense && again.isNotEmpty()

        /** A transfer that can go. */
        val movable: Boolean get() = !busy && (form.minorAmount(wallet.settings.currencyExponent) ?: 0) > 0 && form.accountId != form.toAccountId
    }
}

internal interface AddActions {
    fun kind(kind: TransactionKind)
    fun press(key: PadKey)
    fun account(id: Long)
    fun toAccount(id: Long)
    fun fund(id: Long?)
    fun units(units: String)
    suspend fun searchFunds(query: String): List<MarketFund>
    suspend fun addFund(input: FundInput): FundSaved
    fun time(at: Instant)
    fun payee(payee: String)
    fun note(note: String)
    fun addTag(text: String)
    fun removeTag(tag: String)

    /** Saves it under a category; a transfer, or a record without one, under none. */
    fun save(categoryId: Long?)
    fun add(again: Again)
}

/** Adding a record: an amount, then a category, and that tap saves it. */
@HiltViewModel
class AddViewModel @Inject constructor(
    wallet: WalletRepository,
    private val records: RecordRepository,
    private val investments: InvestmentRepository,
    private val events: RecordEvents,
    private val clock: Clock,
) : ViewModel(), AddActions {
    private data class Draft(
        val form: RecordForm? = null,
        val now: Boolean = true,
        // Null until known (a moment, from the phone): the categories open in their order and stay there.
        val habits: RecordHabits? = null,
        val busy: Boolean = false,
        val problem: RecordProblem? = null,
        val serverMessage: String? = null,
    )

    private val draft = MutableStateFlow(Draft())

    /** True once it's saved: the page closes. */
    private val _finished = MutableStateFlow(false)
    val finished: StateFlow<Boolean> = _finished

    val uiState: StateFlow<AddUiState> = combine(wallet.wallet.filterNotNull(), records.again, draft) { w, again, d ->
        val form = d.form
        val habits = d.habits
        if (form == null || habits == null) return@combine AddUiState.Loading
        val known = habits.payees[form.payee]
        AddUiState.Ready(
            wallet = w,
            form = form,
            now = d.now,
            uses = habits.categoryUse,
            first = if (known?.kind == form.kind) listOf(known.categoryId) else emptyList(),
            again = again.filter { a -> w.category(a.categoryId) != null },
            payees = habits.payees.keys.toList(),
            tags = habits.tags.filter { t -> form.tags.none { it.equals(t, ignoreCase = true) } },
            invested = form.invested(w),
            fund = form.fund(w, habits.funds),
            busy = d.busy,
            problem = d.problem,
            serverMessage = d.serverMessage,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AddUiState.Loading)

    private val ready get() = uiState.value as? AddUiState.Ready

    init {
        viewModelScope.launch {
            val active = wallet.wallet.filterNotNull().first().activeAccounts
            val account = records.lastAccount()?.takeIf { id -> active.any { it.id == id } } ?: active.firstOrNull()?.id ?: 0
            draft.update { it.copy(form = RecordForm(occurredAt = clock.instant(), accountId = account, toAccountId = active.firstOrNull { a -> a.id != account }?.id ?: 0)) }
        }
        viewModelScope.launch {
            val habits = records.habits()
            draft.update { it.copy(habits = habits) }
            // The server's latest, for the next time: this one keeps its order.
            records.refreshHabits()
        }
        viewModelScope.launch { records.refreshAgain() }
    }

    private fun edit(change: (RecordForm) -> RecordForm) = draft.update { d -> d.form?.let { d.copy(form = change(it), problem = null, serverMessage = null) } ?: d }

    override fun kind(kind: TransactionKind) = edit { it.copy(kind = kind) }

    override fun press(key: PadKey) {
        val exponent = ready?.wallet?.settings?.currencyExponent ?: return
        edit { it.copy(amount = pressKey(it.amount, key, exponent)) }
    }

    override fun account(id: Long) = edit { it.from(id).copy(fundId = null, fundChosen = false) }

    override fun toAccount(id: Long) = edit { it.to(id).copy(fundId = null, fundChosen = false) }

    override fun fund(id: Long?) = edit { it.copy(fundId = id, fundChosen = true) }

    override fun units(units: String) = edit { it.copy(units = units.take(20)) }

    override suspend fun searchFunds(query: String) = investments.search(query)

    override suspend fun addFund(input: FundInput): FundSaved {
        val account = ready?.invested ?: return FundSaved.Offline
        return when (val added = investments.create(account.id, input)) {
            is Fetched.Done -> FundSaved.Done.also { fund(added.value.id) }
            Fetched.Offline, Fetched.SignedOut -> FundSaved.Offline
            is Fetched.Failed -> FundSaved.Refused(added.message)
        }
    }

    override fun time(at: Instant) {
        draft.update { it.copy(now = false) }
        edit { it.copy(occurredAt = at) }
    }

    /** One paid before brings what was chosen there last. */
    override fun payee(payee: String) {
        val habit = draft.value.habits?.payees?.get(payee)?.takeIf { it.kind != TransactionKind.Transfer }
        val active = ready?.wallet?.activeAccounts.orEmpty()
        edit { f ->
            if (habit == null) f.copy(payee = payee)
            else f.copy(payee = payee, kind = habit.kind, accountId = if (active.any { it.id == habit.accountId }) habit.accountId else f.accountId)
        }
    }

    override fun note(note: String) = edit { it.copy(note = note.take(500)) }

    override fun addTag(text: String) = edit { it.copy(tags = addTag(it.tags, text)) }

    override fun removeTag(tag: String) = edit { it.copy(tags = it.tags - tag) }

    override fun save(categoryId: Long?) {
        val state = ready ?: return
        val input = state.form.copy(categoryId = categoryId, occurredAt = at(state)).toInput(state.wallet.settings.currencyExponent, record = null, state.fund)
        when {
            input == null -> draft.update { it.copy(problem = RecordProblem.NoAmount) }
            state.form.badUnits(state.fund) -> draft.update { it.copy(problem = RecordProblem.BadUnits) }
            else -> commit(input)
        }
    }

    override fun add(again: Again) {
        val state = ready ?: return
        commit(RecordInput(again.kind, again.amount, again.accountId, null, again.categoryId, at(state), again.payee, "", TransactionStatus.Confirmed, emptyList()))
    }

    private fun at(state: AddUiState.Ready): Instant = if (state.now) clock.instant() else state.form.occurredAt

    private fun commit(input: RecordInput) {
        if (draft.value.busy) return
        draft.update { it.copy(busy = true, problem = null, serverMessage = null) }
        viewModelScope.launch {
            when (val result = records.add(input)) {
                is SaveResult.Saved -> done(RecordEvent.Added(result.record))
                SaveResult.Queued, SaveResult.Done -> done(RecordEvent.Queued)
                else -> draft.update {
                    it.copy(
                        busy = false,
                        problem = when (result) {
                            SaveResult.Offline -> RecordProblem.Offline
                            SaveResult.SignedOut -> RecordProblem.SignedOut
                            else -> null
                        },
                        serverMessage = (result as? SaveResult.Refused)?.message,
                    )
                }
            }
        }
    }

    private fun done(event: RecordEvent) {
        events.send(event)
        _finished.value = true
    }
}
