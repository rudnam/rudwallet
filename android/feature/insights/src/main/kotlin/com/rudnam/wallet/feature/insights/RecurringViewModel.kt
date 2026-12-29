package com.rudnam.wallet.feature.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.data.repository.Fetched
import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.data.repository.RecurringRepository
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.model.OneOffInput
import com.rudnam.wallet.core.model.Recurring
import com.rudnam.wallet.core.model.RecurringInput
import com.rudnam.wallet.core.model.RecurringKind
import com.rudnam.wallet.core.model.RecurringOverview
import com.rudnam.wallet.core.model.RecurringPayment
import com.rudnam.wallet.core.model.RecurringSuggestion
import com.rudnam.wallet.core.model.Upcoming
import com.rudnam.wallet.core.model.UpcomingItem
import com.rudnam.wallet.core.model.UpcomingKind
import com.rudnam.wallet.core.model.UpcomingStatus
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.amountInput
import com.rudnam.wallet.core.model.parseAmount
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface RecurringUiState {
    data object Loading : RecurringUiState

    data class Ready(
        val wallet: Wallet,
        /** Null until the server has answered once. */
        val overview: RecurringOverview?,
        /** One-offs and recurring payments by date; null until the server has answered once. */
        val upcoming: Upcoming?,
        val today: LocalDate,
        val refreshing: Boolean,
        val problem: InsightsProblem?,
    ) : RecurringUiState
}

/** How often a recurring payment comes, in months: the choices offered. */
val recurringMonths = listOf(1, 2, 3, 6, 12)

/**
 * The recurring payment being added or changed: [id] null for a new one,
 * [suggestion] the key of the suggestion it comes from, if any.
 */
data class RecurringEditor(
    val id: Long?,
    val suggestion: String?,
    val kind: RecurringKind,
    val name: String,
    val amount: String,
    val months: Int,
    val startDate: LocalDate,
    val categoryId: Long?,
    val accountId: Long?,
    /** Texts its records carry, separated by commas. */
    val matches: String,
    val active: Boolean,
    val payments: List<RecurringPayment>,
    val invalidName: Boolean = false,
    val invalidAmount: Boolean = false,
    val refused: String? = null,
    val busy: Boolean = false,
    val confirmingDelete: Boolean = false,
    /** Goes into an account of the user's own, [toAccountId], as a monthly buy does; [kind] is then left as it was. */
    val transfer: Boolean = false,
    val toAccountId: Long? = null,
    val invalidAccounts: Boolean = false,
)

/** A one-off payment being added or changed: [id] null for a new one. */
data class OneOffEditor(
    val id: Long?,
    val kind: UpcomingKind,
    val name: String,
    val amount: String,
    val dueDate: LocalDate,
    val accountId: Long?,
    val toAccountId: Long?,
    val categoryId: Long?,
    val note: String,
    val paid: Boolean = false,
    val invalidAmount: Boolean = false,
    val invalidAccount: Boolean = false,
    val refused: String? = null,
    val busy: Boolean = false,
    val confirmingDelete: Boolean = false,
)

/** What the upcoming list and the one-off sheet do. */
interface UpcomingActions {
    /** Opens what an upcoming payment is: a one-off's sheet, or its recurring payment's. */
    fun open(item: UpcomingItem)
    /** While adding: whether it repeats (a recurring payment) or comes once (a one-off). */
    fun setRepeats(repeats: Boolean)
    fun setOneOffKind(kind: UpcomingKind)
    fun setOneOffName(text: String)
    fun setOneOffAmount(text: String)
    fun setOneOffDate(date: LocalDate)
    fun setOneOffFrom(accountId: Long)
    fun setOneOffTo(accountId: Long)
    fun setOneOffCategory(categoryId: Long?)
    fun setOneOffNote(text: String)
    fun saveOneOff()
    fun askDeleteOneOff(asking: Boolean)
    fun deleteOneOff()
    fun closeOneOff()
}

sealed interface RecurringMessage {
    data object Offline : RecurringMessage

    data class Deleted(val name: String) : RecurringMessage

    data class Added(val count: Int) : RecurringMessage
}

/** What the recurring payments page's controls do. */
interface RecurringActions {
    fun refresh()
    /** Adds a suggestion as it is. */
    fun add(suggestion: RecurringSuggestion)
    fun addAll(suggestions: List<RecurringSuggestion>)
    /** Says a suggestion isn't recurring. */
    fun dismiss(suggestion: RecurringSuggestion)
    fun create()
    /** Adds a recurring payment of this kind. */
    fun createRepeating(of: Repeating)
    fun review(suggestion: RecurringSuggestion)
    fun edit(recurring: Recurring)
    fun setKind(kind: RecurringKind)
    /** Makes it a transfer into an account of the user's own. */
    fun setTransfer()
    fun setToAccount(accountId: Long)
    fun setName(text: String)
    fun setAmount(text: String)
    fun setMonths(months: Int)
    fun setStartDate(date: LocalDate)
    fun setCategory(categoryId: Long?)
    fun setAccount(accountId: Long?)
    fun setMatches(text: String)
    fun setActive(active: Boolean)
    fun save()
    fun askDelete(asking: Boolean)
    fun delete()
    fun close()
}

@HiltViewModel
class RecurringViewModel @Inject constructor(
    walletRepository: WalletRepository,
    private val recurring: RecurringRepository,
    recordEvents: RecordEvents,
    private val clock: Clock,
) : ViewModel(), RecurringActions, UpcomingActions {
    private val status = MutableStateFlow(Status(refreshing = false, problem = null))

    private data class Status(val refreshing: Boolean, val problem: InsightsProblem?)

    val uiState: StateFlow<RecurringUiState> = combine(walletRepository.wallet, recurring.overview, recurring.upcoming, status) { w, o, u, s ->
        if (w == null) RecurringUiState.Loading else RecurringUiState.Ready(w, o, u, LocalDate.now(clock), s.refreshing, s.problem)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecurringUiState.Loading)

    private val _editor = MutableStateFlow<RecurringEditor?>(null)
    val editor: StateFlow<RecurringEditor?> = _editor.asStateFlow()

    private val _oneOff = MutableStateFlow<OneOffEditor?>(null)
    val oneOff: StateFlow<OneOffEditor?> = _oneOff.asStateFlow()

    private val _messages = MutableStateFlow<List<RecurringMessage>>(emptyList())
    val messages: StateFlow<List<RecurringMessage>> = _messages.asStateFlow()

    init {
        viewModelScope.launch { load(userAsked = false) }
        // A record added or changed may be one of their payments.
        viewModelScope.launch { recordEvents.all.collect { load(userAsked = false) } }
    }

    private suspend fun load(userAsked: Boolean) {
        if (userAsked) status.update { it.copy(refreshing = true) }
        val problem = listOf(recurring.refresh(clock.zone), recurring.refreshUpcoming(clock.zone)).firstNotNullOfOrNull { r ->
            when (r) {
                is Fetched.Done, Fetched.SignedOut -> null
                Fetched.Offline -> InsightsProblem.Offline
                is Fetched.Failed -> InsightsProblem.Failed(r.message)
            }
        }
        status.value = Status(refreshing = false, problem = problem)
    }

    override fun refresh() {
        viewModelScope.launch { load(userAsked = true) }
    }

    private val wallet: Wallet? get() = (uiState.value as? RecurringUiState.Ready)?.wallet

    private val exponent: Int get() = wallet?.settings?.currencyExponent ?: 0

    override fun add(suggestion: RecurringSuggestion) {
        viewModelScope.launch { saved(recurring.create(suggestion.input), added = 1) }
    }

    override fun addAll(suggestions: List<RecurringSuggestion>) {
        viewModelScope.launch {
            var added = 0
            for (s in suggestions) {
                val r = recurring.create(s.input)
                if (r != ChangeResult.Saved) return@launch saved(r, added)
                added++
            }
            saved(ChangeResult.Saved, added)
        }
    }

    override fun dismiss(suggestion: RecurringSuggestion) {
        viewModelScope.launch { saved(recurring.dismiss(suggestion.key)) }
    }

    /** After a change: asks again for what it changed, or says why it couldn't. */
    private suspend fun saved(result: ChangeResult, added: Int = 0) {
        if (added > 0) post(RecurringMessage.Added(added))
        when (result) {
            ChangeResult.Saved -> load(userAsked = false)
            ChangeResult.Offline -> post(RecurringMessage.Offline)
            ChangeResult.SignedOut -> Unit
            is ChangeResult.Refused -> status.update { it.copy(problem = InsightsProblem.Failed(result.message)) }
        }
        if (added > 0 && result != ChangeResult.Saved) load(userAsked = false)
    }

    private fun open(id: Long?, suggestion: String?, input: RecurringInput, payments: List<RecurringPayment>, nextDue: LocalDate? = null) {
        _editor.value = RecurringEditor(
            id = id,
            suggestion = suggestion,
            kind = input.kind,
            name = input.name,
            amount = if (input.amount > 0) amountInput(input.amount, exponent) else "",
            months = input.months,
            startDate = nextDue ?: input.startDate,
            categoryId = input.categoryId,
            accountId = input.accountId,
            matches = input.matches.joinToString(", "),
            active = input.active,
            payments = payments,
            transfer = input.toAccountId != null,
            // What repeats between the user's own accounts is mostly investing.
            toAccountId = input.toAccountId ?: wallet?.activeAccounts?.firstOrNull { it.kind == AccountKind.Investment }?.id,
        )
    }

    /** Adding starts with a one-off (a card's bill, say); [setRepeats] switches to a recurring payment. */
    override fun create() {
        _editor.value = null
        _oneOff.value = newOneOff()
    }

    override fun createRepeating(of: Repeating) {
        _oneOff.value = null
        newRecurring(of.kind ?: RecurringKind.Bill)
        if (of == Repeating.Transfers) setTransfer()
    }

    private fun newRecurring(kind: RecurringKind = RecurringKind.Subscription) = open(
        null,
        null,
        RecurringInput("", kind, emptyList(), 0, 1, LocalDate.now(clock), null, null, active = true),
        emptyList(),
    )

    /** A card's bill from the bank, if there are both: what's added most. */
    private fun newOneOff(): OneOffEditor {
        val accounts = wallet?.activeAccounts.orEmpty()
        val from = accounts.firstOrNull { it.kind == AccountKind.Bank } ?: accounts.firstOrNull()
        val to = accounts.firstOrNull { it.kind == AccountKind.CreditCard && it.id != from?.id }
        return OneOffEditor(
            id = null,
            kind = if (to != null) UpcomingKind.Transfer else UpcomingKind.Expense,
            name = "",
            amount = "",
            dueDate = LocalDate.now(clock),
            accountId = from?.id,
            toAccountId = to?.id,
            categoryId = null,
            note = "",
        )
    }

    override fun setRepeats(repeats: Boolean) {
        if (repeats) {
            _oneOff.value = null
            newRecurring()
        } else {
            _editor.value = null
            _oneOff.value = newOneOff()
        }
    }

    override fun open(item: UpcomingItem) {
        if (!item.oneOff) {
            val r = (uiState.value as? RecurringUiState.Ready)?.overview?.recurring?.firstOrNull { it.id == item.id } ?: return
            return edit(r)
        }
        _oneOff.value = OneOffEditor(
            id = item.id,
            kind = item.kind,
            name = item.name,
            amount = amountInput(item.amount, exponent),
            dueDate = item.dueDate,
            accountId = item.accountId,
            toAccountId = item.toAccountId,
            categoryId = item.categoryId,
            note = item.note,
            paid = item.status == UpcomingStatus.Paid,
        )
    }

    override fun setOneOffKind(kind: UpcomingKind) = _oneOff.update { e ->
        // A category of the other kind doesn't fit any more; a transfer has none.
        e?.copy(kind = kind, categoryId = e.categoryId.takeIf { kind == e.kind }, refused = null)
    }

    override fun setOneOffName(text: String) = _oneOff.update { it?.copy(name = text.take(60), refused = null) }

    override fun setOneOffAmount(text: String) = _oneOff.update { it?.copy(amount = text, invalidAmount = false, refused = null) }

    override fun setOneOffDate(date: LocalDate) = _oneOff.update { it?.copy(dueDate = date, refused = null) }

    override fun setOneOffFrom(accountId: Long) = _oneOff.update { e ->
        e?.copy(accountId = accountId, toAccountId = e.toAccountId.takeIf { it != accountId }, invalidAccount = false, refused = null)
    }

    override fun setOneOffTo(accountId: Long) = _oneOff.update { it?.copy(toAccountId = accountId, invalidAccount = false, refused = null) }

    override fun setOneOffCategory(categoryId: Long?) = _oneOff.update { it?.copy(categoryId = categoryId, refused = null) }

    override fun setOneOffNote(text: String) = _oneOff.update { it?.copy(note = text.take(200), refused = null) }

    override fun saveOneOff() {
        val e = _oneOff.value ?: return
        if (e.busy) return
        val minor = parseAmount(e.amount, exponent)?.takeIf { it > 0 }
        val from = e.accountId
        val noAccount = from == null || (e.kind == UpcomingKind.Transfer && e.toAccountId == null)
        if (minor == null || noAccount) {
            _oneOff.value = e.copy(invalidAmount = minor == null, invalidAccount = noAccount)
            return
        }
        val input = OneOffInput(e.name.trim(), e.kind, minor, e.dueDate, from!!, e.toAccountId, e.categoryId, e.note.trim())
        _oneOff.value = e.copy(busy = true)
        viewModelScope.launch {
            val result = if (e.id == null) recurring.createOneOff(input) else recurring.updateOneOff(e.id, input)
            finishOneOff(result)
            if (result == ChangeResult.Saved) load(userAsked = false)
        }
    }

    override fun askDeleteOneOff(asking: Boolean) = _oneOff.update { it?.copy(confirmingDelete = asking) }

    override fun deleteOneOff() {
        val e = _oneOff.value ?: return
        val id = e.id ?: return
        _oneOff.value = e.copy(busy = true, confirmingDelete = false)
        viewModelScope.launch {
            val result = recurring.deleteOneOff(id)
            finishOneOff(result)
            if (result == ChangeResult.Saved) {
                post(RecurringMessage.Deleted(e.name))
                load(userAsked = false)
            }
        }
    }

    private fun finishOneOff(result: ChangeResult) {
        when (result) {
            ChangeResult.Saved, ChangeResult.SignedOut -> _oneOff.value = null
            ChangeResult.Offline -> {
                _oneOff.update { it?.copy(busy = false) }
                post(RecurringMessage.Offline)
            }
            is ChangeResult.Refused -> _oneOff.update { it?.copy(busy = false, refused = result.message) }
        }
    }

    override fun closeOneOff() {
        _oneOff.value = null
    }

    override fun review(suggestion: RecurringSuggestion) = open(null, suggestion.key, suggestion.input, suggestion.payments)

    override fun edit(recurring: Recurring) = open(recurring.id, null, recurring.input, recurring.payments, recurring.nextDue)

    override fun setKind(kind: RecurringKind) = _editor.update { e ->
        // A category of the other kind (an expense's, for income) doesn't fit any more.
        val keep = e?.categoryId?.takeIf { kind.recordKind == e.kind.recordKind }
        e?.copy(kind = kind, transfer = false, categoryId = keep, refused = null)
    }

    override fun setTransfer() = _editor.update { it?.copy(transfer = true, invalidName = false, refused = null) }

    override fun setToAccount(accountId: Long) = _editor.update { it?.copy(toAccountId = accountId, invalidAccounts = false, refused = null) }

    override fun setName(text: String) = _editor.update { it?.copy(name = text.take(60), invalidName = false, refused = null) }

    override fun setAmount(text: String) = _editor.update { it?.copy(amount = text, invalidAmount = false, refused = null) }

    override fun setMonths(months: Int) = _editor.update { it?.copy(months = months, refused = null) }

    override fun setStartDate(date: LocalDate) = _editor.update { it?.copy(startDate = date, refused = null) }

    override fun setCategory(categoryId: Long?) = _editor.update { it?.copy(categoryId = categoryId, refused = null) }

    override fun setAccount(accountId: Long?) = _editor.update { it?.copy(accountId = accountId, invalidAccounts = false, refused = null) }

    override fun setMatches(text: String) = _editor.update { it?.copy(matches = text, refused = null) }

    override fun setActive(active: Boolean) = _editor.update { it?.copy(active = active, refused = null) }

    override fun save() {
        val e = _editor.value ?: return
        if (e.busy) return
        val minor = parseAmount(e.amount, exponent)?.takeIf { it > 0 }
        val to = if (e.transfer) wallet?.account(e.toAccountId) else null
        // A transfer without a name goes by the account it goes into.
        val name = e.name.trim().ifEmpty { to?.name.orEmpty() }
        val noAccounts = e.transfer && (to == null || to.id == e.accountId)
        if (minor == null || (name.isEmpty() && !e.transfer) || noAccounts) {
            _editor.value = e.copy(invalidAmount = minor == null, invalidName = name.isEmpty() && !e.transfer, invalidAccounts = noAccounts)
            return
        }
        val input = RecurringInput(
            name = name,
            kind = if (e.transfer) RecurringKind.Bill else e.kind,
            matches = e.matches.split(',', '、').map { it.trim() }.filter { it.isNotEmpty() },
            amount = minor,
            months = e.months,
            startDate = e.startDate,
            categoryId = e.categoryId.takeIf { !e.transfer },
            accountId = e.accountId,
            active = e.active,
            toAccountId = to?.id,
        )
        _editor.value = e.copy(busy = true)
        viewModelScope.launch {
            val result = if (e.id == null) recurring.create(input) else recurring.update(e.id, input)
            finish(result)
            if (result == ChangeResult.Saved) load(userAsked = false)
        }
    }

    override fun askDelete(asking: Boolean) = _editor.update { it?.copy(confirmingDelete = asking) }

    override fun delete() {
        val e = _editor.value ?: return
        val id = e.id ?: return
        _editor.value = e.copy(busy = true, confirmingDelete = false)
        viewModelScope.launch {
            val result = recurring.delete(id)
            finish(result)
            if (result == ChangeResult.Saved) {
                post(RecurringMessage.Deleted(e.name))
                load(userAsked = false)
            }
        }
    }

    private fun finish(result: ChangeResult) {
        when (result) {
            ChangeResult.Saved, ChangeResult.SignedOut -> _editor.value = null
            ChangeResult.Offline -> {
                _editor.update { it?.copy(busy = false) }
                post(RecurringMessage.Offline)
            }
            is ChangeResult.Refused -> _editor.update { it?.copy(busy = false, refused = result.message) }
        }
    }

    override fun close() {
        _editor.value = null
    }

    fun messageShown(message: RecurringMessage) = _messages.update { it - message }

    private fun post(message: RecurringMessage) = _messages.update { it + message }
}
