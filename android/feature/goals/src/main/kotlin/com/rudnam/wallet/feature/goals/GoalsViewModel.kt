package com.rudnam.wallet.feature.goals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.data.repository.Fetched
import com.rudnam.wallet.core.data.repository.GoalRepository
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.GoalInput
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.Wallet
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface GoalsUiState {
    data object Loading : GoalsUiState

    data class Ready(
        val wallet: Wallet,
        /** Null until the server's first answer. */
        val plan: Plan?,
        val now: YearMonth,
        /** Why it couldn't be asked, which the page shows while there's no plan. */
        val problem: GoalsProblem? = null,
        val refreshing: Boolean = false,
    ) : GoalsUiState
}

sealed interface GoalsProblem {
    data object Offline : GoalsProblem

    data class Refused(val message: String) : GoalsProblem
}

/** What just happened, said at the bottom of the page. */
sealed interface GoalsMessage {
    data class Added(val what: String) : GoalsMessage

    data class AddedMoney(val amount: Long) : GoalsMessage

    data class Deleted(val name: String) : GoalsMessage

    data object DeletedMoney : GoalsMessage

    data object Saved : GoalsMessage

    data object Done : GoalsMessage

    data object Offline : GoalsMessage

    data class Refused(val message: String) : GoalsMessage
}

/** What the pages do. The sheets' own changes answer how it went, for the sheet to close or say why not. */
interface GoalsActions {
    fun refresh()

    suspend fun save(id: Long?, input: GoalInput): ChangeResult

    suspend fun delete(goal: Goal): ChangeResult

    suspend fun addMoney(goal: Goal, amount: Long): ChangeResult

    suspend fun setPlan(monthly: Long?, growth: Int, birthYear: Int?): ChangeResult

    /** What goes towards it each month, from the slider. */
    fun setMonthly(goal: Goal, amount: Long)

    fun markDone(goal: Goal)

    fun deleteMoney(goal: Goal, deposit: Goal.Deposit)
}

/** Goals, and one goal: both show the same plan and change the same things in it. */
@HiltViewModel
class GoalsViewModel @Inject constructor(
    wallet: WalletRepository,
    private val goals: GoalRepository,
    private val clock: Clock,
) : ViewModel(), GoalsActions {
    private data class Asking(val refreshing: Boolean = false, val problem: GoalsProblem? = null)

    private val asking = MutableStateFlow(Asking())

    private val _messages = MutableStateFlow<List<GoalsMessage>>(emptyList())
    val messages: StateFlow<List<GoalsMessage>> = _messages.asStateFlow()

    val uiState: StateFlow<GoalsUiState> = combine(wallet.wallet, goals.plan, asking) { w, plan, a ->
        if (w == null) GoalsUiState.Loading else GoalsUiState.Ready(w, plan, YearMonth.now(clock), a.problem, a.refreshing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoalsUiState.Loading)

    /** Each time the page comes up: a record added since moves what's ahead. */
    fun onResume() {
        viewModelScope.launch { ask() }
    }

    override fun refresh() {
        asking.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            // Asked for by hand, it says why nothing changed; by itself, what's shown is enough.
            ask()
            when (val problem = asking.value.problem) {
                null -> Unit
                GoalsProblem.Offline -> post(GoalsMessage.Offline)
                is GoalsProblem.Refused -> post(GoalsMessage.Refused(problem.message))
            }
        }
    }

    private suspend fun ask() {
        val problem = when (val answer = goals.refreshPlan(clock.zone)) {
            is Fetched.Done, Fetched.SignedOut -> null
            Fetched.Offline -> GoalsProblem.Offline
            is Fetched.Failed -> GoalsProblem.Refused(answer.message)
        }
        asking.value = Asking(problem = problem)
    }

    override suspend fun save(id: Long?, input: GoalInput) = change(if (id == null) GoalsMessage.Added(input.name) else GoalsMessage.Saved) {
        if (id == null) goals.create(input) else goals.update(id, input)
    }

    override suspend fun delete(goal: Goal) = change(GoalsMessage.Deleted(goal.name)) { goals.delete(goal.id) }

    override suspend fun addMoney(goal: Goal, amount: Long) = change(GoalsMessage.AddedMoney(amount)) { goals.deposit(goal.id, amount) }

    override suspend fun setPlan(monthly: Long?, growth: Int, birthYear: Int?) = change(GoalsMessage.Saved) { goals.setPlan(monthly, growth, birthYear) }

    override fun setMonthly(goal: Goal, amount: Long) = onPage(null) { goals.update(goal.id, goal.input.copy(monthly = amount)) }

    override fun markDone(goal: Goal) = onPage(GoalsMessage.Done) { goals.update(goal.id, goal.input.copy(done = true)) }

    override fun deleteMoney(goal: Goal, deposit: Goal.Deposit) = onPage(GoalsMessage.DeletedMoney) { goals.deleteDeposit(goal.id, deposit.id) }

    /** Makes a change, sees it through even if its sheet is closed meanwhile, and asks for the plan it leaves. */
    private suspend fun change(done: GoalsMessage?, make: suspend () -> ChangeResult): ChangeResult = viewModelScope.async {
        make().also {
            if (it == ChangeResult.Saved) {
                ask()
                done?.let(::post)
            }
        }
    }.await()

    /** A change made on the page itself, which says so if it couldn't be. */
    private fun onPage(done: GoalsMessage?, make: suspend () -> ChangeResult) {
        viewModelScope.launch {
            when (val result = change(done, make)) {
                ChangeResult.Saved, ChangeResult.SignedOut -> Unit
                ChangeResult.Offline -> post(GoalsMessage.Offline)
                is ChangeResult.Refused -> post(GoalsMessage.Refused(result.message))
            }
        }
    }

    fun messageShown(message: GoalsMessage) = _messages.update { it - message }

    private fun post(message: GoalsMessage) = _messages.update { it + message }
}
