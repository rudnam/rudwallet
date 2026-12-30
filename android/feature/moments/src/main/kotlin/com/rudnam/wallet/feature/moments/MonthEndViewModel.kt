package com.rudnam.wallet.feature.moments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.data.repository.GoalRepository
import com.rudnam.wallet.core.data.repository.MomentsRepository
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.GoalPart
import com.rudnam.wallet.core.model.MonthEnd
import com.rudnam.wallet.core.model.PlanSettings
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.roundStep
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface MonthEndUiState {
    data object Loading : MonthEndUiState

    /** It's been looked at: the page closes. */
    data object Gone : MonthEndUiState

    data class Ready(
        val wallet: Wallet,
        val month: MonthEnd,
        /** The goal what's left over could go to; null if there's nothing left, or nowhere for it to go. */
        val goal: Goal? = null,
        /** What the user's birth year says of a goal years away. */
        val plan: PlanSettings? = null,
        val now: YearMonth = YearMonth.now(),
        val busy: Boolean = false,
        val failed: ChangeResult? = null,
    ) : MonthEndUiState {
        /** The most that can go to the goal. */
        val most: Long get() = goal?.let { minOf(month.leftOver, it.amount - it.saved) } ?: 0
        val step: Long get() = roundStep(most / 100.0)
    }
}

/** The first days of a month: what the last one came to, and whether some of what's left goes to a goal. */
@HiltViewModel
class MonthEndViewModel @Inject constructor(
    wallet: WalletRepository,
    goals: GoalRepository,
    private val moments: MomentsRepository,
    private val clock: Clock,
) : ViewModel() {
    enum class Finished { Closed, Saved }

    private val save = MutableStateFlow<Pair<Boolean, ChangeResult?>>(false to null)

    /** Set once it's answered: whether some of it went to a goal. */
    private val _finished = MutableStateFlow<Finished?>(null)
    val finished: StateFlow<Finished?> = _finished

    // Answered, the month is gone from the server's list, but not from the page before it closes.
    private val month = moments.monthEnd.runningFold(null as MonthEnd?) { seen, now -> now ?: seen }.drop(1)

    val uiState: StateFlow<MonthEndUiState> = combine(wallet.wallet.filterNotNull(), goals.plan, month, save) { w, plan, month, (busy, failed) ->
        if (month == null) return@combine MonthEndUiState.Gone
        val goal = plan?.goals?.firstOrNull { it.id == month.goalId }?.takeIf { month.leftOver > 0 && it.saved < it.amount }
        MonthEndUiState.Ready(w, month, goal, plan?.settings, YearMonth.now(clock), busy, failed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthEndUiState.Loading)

    /** It's been looked at; [amount] of what's left goes to the goal. */
    fun finish(amount: Long) {
        val state = uiState.value as? MonthEndUiState.Ready ?: return
        if (state.busy) return
        save.value = true to null
        val part = state.goal?.takeIf { amount > 0 }?.let { GoalPart(it.id, amount) }
        viewModelScope.launch {
            val result = moments.close(state.month.month, part, clock.zone)
            if (result == ChangeResult.Saved) _finished.value = if (part != null) Finished.Saved else Finished.Closed
            else save.value = false to result
        }
    }
}
