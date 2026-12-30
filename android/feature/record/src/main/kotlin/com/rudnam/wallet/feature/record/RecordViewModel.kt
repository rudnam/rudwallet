package com.rudnam.wallet.feature.record

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.rudnam.wallet.core.data.repository.Fetched
import com.rudnam.wallet.core.data.repository.InvestmentRepository
import com.rudnam.wallet.core.data.repository.RecordEvent
import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.data.repository.RecordHabits
import com.rudnam.wallet.core.data.repository.RecordRepository
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.model.Pending
import com.rudnam.wallet.core.model.RecordInput
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.FundSaved
import com.rudnam.wallet.feature.record.navigation.RecordRoute
import dagger.hilt.android.lifecycle.HiltViewModel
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

/** Why the sheet can't do what was asked; each has words of its own. */
enum class RecordProblem { NoAmount, BadUnits, Offline, SentMeanwhile, SignedOut }

sealed interface RecordUiState {
    data object Loading : RecordUiState

    /** The record isn't on the phone (deleted meanwhile): the sheet closes. */
    data object Missing : RecordUiState

    data class Ready(
        val wallet: Wallet,
        val form: RecordForm,
        /** The record being changed. */
        val record: Transaction,
        /** The investment account a transfer is into or out of, and the fund it buys or sells there. */
        val invested: Account? = null,
        val fund: Fund? = null,
        /** The picker with every category is open. */
        val pickingCategory: Boolean = false,
        /** Payees matching what's typed, for the field's suggestions. */
        val payeeSuggestions: List<String>,
        val tagSuggestions: List<String>,
        val busy: Boolean,
        /** Why the last save didn't happen: a problem of the app's, or the server's own words. */
        val problem: RecordProblem?,
        val serverMessage: String?,
        /** An edit waiting for "Save changes?". */
        val confirming: List<Change>?,
        val confirmingDelete: Boolean,
    ) : RecordUiState {
        val reviewing: Boolean get() = record.status == TransactionStatus.Review
    }
}

@HiltViewModel
class RecordViewModel @Inject constructor(
    savedState: SavedStateHandle,
    wallet: WalletRepository,
    private val records: RecordRepository,
    private val investments: InvestmentRepository,
    private val events: RecordEvents,
) : ViewModel() {
    private val route = savedState.toRoute<RecordRoute>()

    private data class Sheet(
        val form: RecordForm? = null,
        val record: Transaction? = null,
        val missing: Boolean = false,
        // Null until known: the sheet waits for it (a moment, from the phone), so the
        // categories open in their order and stay there.
        val habits: RecordHabits? = null,
        val pickingCategory: Boolean = false,
        val busy: Boolean = false,
        val problem: RecordProblem? = null,
        val serverMessage: String? = null,
        val confirming: Pair<List<Change>, RecordInput>? = null,
        val confirmingDelete: Boolean = false,
    )

    private val sheet = MutableStateFlow(Sheet())

    /** True once the sheet is done (saved, deleted): it closes. */
    private val _finished = MutableStateFlow(false)
    val finished: StateFlow<Boolean> = _finished

    val uiState: StateFlow<RecordUiState> = combine(wallet.wallet.filterNotNull(), sheet) { w, s ->
        val form = s.form
        when {
            s.missing -> RecordUiState.Missing
            form == null || s.record == null || s.habits == null -> RecordUiState.Loading
            else -> ready(w, form, s.record, s, s.habits)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecordUiState.Loading)

    init {
        viewModelScope.launch {
            val w = wallet.wallet.filterNotNull().first()
            val record = records.get(route.id)
            if (record == null) {
                sheet.update { it.copy(missing = true) }
                return@launch
            }
            sheet.update { it.copy(form = RecordForm.from(record, w.settings.currencyExponent), record = record) }
        }
        viewModelScope.launch {
            val habits = records.habits()
            sheet.update { it.copy(habits = habits) }
            // The server's latest, for the next sheet: this one keeps its order.
            records.refreshHabits()
        }
    }

    private fun ready(w: Wallet, form: RecordForm, record: Transaction, s: Sheet, habits: RecordHabits): RecordUiState.Ready {
        val typed = form.payee.trim()
        return RecordUiState.Ready(
            wallet = w,
            form = form,
            record = record,
            invested = form.invested(w),
            fund = form.fund(w, habits.funds),
            pickingCategory = s.pickingCategory,
            payeeSuggestions = if (typed.isEmpty()) emptyList() else habits.payees.keys.filter { it.contains(typed, ignoreCase = true) && it != typed }.take(5),
            tagSuggestions = habits.tags.filter { t -> form.tags.none { it.equals(t, ignoreCase = true) } },
            busy = s.busy,
            problem = s.problem,
            serverMessage = s.serverMessage,
            confirming = s.confirming?.first,
            confirmingDelete = s.confirmingDelete,
        )
    }

    private fun edit(change: (RecordForm) -> RecordForm) {
        sheet.update { s -> s.form?.let { s.copy(form = change(it), problem = null, serverMessage = null) } ?: s }
    }

    fun setKind(kind: TransactionKind) {
        edit { f ->
            val keep = (uiState.value as? RecordUiState.Ready)?.wallet?.category(f.categoryId)?.kind?.apiName == kind.apiName
            f.copy(kind = kind, categoryId = if (keep) f.categoryId else null)
        }
    }

    /** The amount as typed, or empty for none. */
    fun setAmount(amount: String) = edit { it.copy(amount = amount) }

    /** A category picked from the picker (or null to clear it): it's chosen, and the picker closes. */
    fun pickCategory(id: Long?) {
        sheet.update { it.copy(pickingCategory = false) }
        edit { it.copy(categoryId = id) }
    }

    /** Opens or closes the picker with every category. */
    fun showAllCategories(show: Boolean) = sheet.update { it.copy(pickingCategory = show) }

    fun setPayee(payee: String) = edit { it.copy(payee = payee) }

    /** Another account; for a transfer, the other side's swaps them. */
    fun setAccount(id: Long) = edit { it.from(id) }

    fun setToAccount(id: Long) = edit { it.to(id) }

    /** A fund chosen, or null for none. */
    fun setFund(id: Long?) = edit { it.copy(fundId = id, fundChosen = true) }

    fun setUnits(units: String) = edit { it.copy(units = units.take(20)) }

    suspend fun searchFunds(query: String): List<MarketFund> = investments.search(query)

    /** Adds a fund to the account the transfer invests in, and chooses it. */
    suspend fun addFund(input: FundInput): FundSaved {
        val account = (uiState.value as? RecordUiState.Ready)?.invested ?: return FundSaved.Offline
        return when (val added = investments.create(account.id, input)) {
            is Fetched.Done -> FundSaved.Done.also { setFund(added.value.id) }
            Fetched.Offline, Fetched.SignedOut -> FundSaved.Offline
            is Fetched.Failed -> FundSaved.Refused(added.message)
        }
    }

    fun setTime(at: java.time.Instant) = edit { it.copy(occurredAt = at) }

    fun setNote(note: String) = edit { it.copy(note = note.take(500)) }

    fun addTag(text: String) = edit { it.copy(tags = addTag(it.tags, text)) }

    fun removeTag(tag: String) = edit { it.copy(tags = it.tags - tag) }

    /** Save (or Confirm). An edit first shows what it changes. */
    fun save(): Boolean {
        val state = uiState.value as? RecordUiState.Ready ?: return false
        val input = state.form.toInput(state.wallet.settings.currencyExponent, state.record, state.fund)
        if (input == null) {
            sheet.update { it.copy(problem = RecordProblem.NoAmount) }
            return false
        }
        if (state.form.badUnits(state.fund)) {
            sheet.update { it.copy(problem = RecordProblem.BadUnits) }
            return false
        }
        val record = state.record
        if (!state.reviewing) {
            val changes = describeChanges(record, input)
            if (changes.isEmpty()) {
                _finished.value = true
                return true
            }
            sheet.update { it.copy(confirming = changes to input) }
            return true
        }
        commit(input)
        return true
    }

    fun confirmChanges() {
        val input = sheet.value.confirming?.second ?: return
        commit(input)
    }

    fun cancelChanges() = sheet.update { it.copy(confirming = null) }

    private fun commit(input: RecordInput) {
        val record = sheet.value.record ?: return
        sheet.update { it.copy(busy = true, confirming = null) }
        viewModelScope.launch {
            val result = records.update(record.id, input)
            when (result) {
                is SaveResult.Saved, SaveResult.Queued, SaveResult.Done -> {
                    events.send(
                        when {
                            record.status == TransactionStatus.Review -> RecordEvent.Confirmed
                            // Not on the server yet (the outbox): nothing to put back.
                            record.id < 0 -> RecordEvent.Queued
                            // Putting the old one back mustn't teach its category to the shop again.
                            else -> RecordEvent.Changed(record.id, record.toInputForUndo())
                        },
                    )
                    _finished.value = true
                }
                else -> fail(result)
            }
        }
    }

    fun askDelete() = sheet.update { it.copy(confirmingDelete = true) }

    fun cancelDelete() = sheet.update { it.copy(confirmingDelete = false) }

    fun delete() {
        val record = sheet.value.record ?: return
        sheet.update { it.copy(busy = true, confirmingDelete = false) }
        viewModelScope.launch {
            when (val result = records.delete(record.id)) {
                SaveResult.Done -> {
                    events.send(RecordEvent.Deleted(record.id, restorable = record.id > 0))
                    _finished.value = true
                }
                else -> fail(result)
            }
        }
    }

    private fun fail(result: SaveResult) = sheet.update {
        it.copy(
            busy = false,
            problem = when (result) {
                SaveResult.Offline -> RecordProblem.Offline
                SaveResult.SentMeanwhile -> RecordProblem.SentMeanwhile
                SaveResult.SignedOut -> RecordProblem.SignedOut
                else -> null
            },
            serverMessage = (result as? SaveResult.Refused)?.message,
        )
    }
}

internal fun Transaction.toInputForUndo() = RecordInput(
    kind, amount, accountId, toAccountId, categoryId, occurredAt, payee, note, status, tags, remember = false, fundId = fundId, units = units,
)

/** Why a record from the outbox wasn't taken, if the server said. */
internal val Transaction.refusal: String? get() = (pending as? Pending.Refused)?.message
