package com.rudnam.wallet.feature.moments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.data.repository.GoalRepository
import com.rudnam.wallet.core.data.repository.MomentsRepository
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.GoalPart
import com.rudnam.wallet.core.model.Payday
import com.rudnam.wallet.core.model.PlanSettings
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.roundStep
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a moment's page needs, once it's there. */
sealed interface PaydayUiState {
    data object Loading : PaydayUiState

    /** There's no pay to share out: the page closes. */
    data object Gone : PaydayUiState

    data class Ready(
        val wallet: Wallet,
        val payday: Payday,
        val parts: List<Part>,
        /** What the user's birth year says of a goal years away. */
        val plan: PlanSettings,
        val busy: Boolean = false,
        /** Why it couldn't be saved. */
        val failed: ChangeResult? = null,
    ) : PaydayUiState {
        val aside: Long get() = parts.sumOf { it.amount }
        val left: Long get() = payday.leftWith(aside)

        /** How much a tap adds or takes off: a round fiftieth of the pay. */
        val step: Long get() = roundStep(payday.amount / 50.0)
    }

    /** A goal, and its part of the pay. */
    data class Part(val goal: Goal, val amount: Long, val needs: Long) {
        /** One step less, to a round amount. */
        fun less(step: Long): Long = ((amount + step - 1) / step - 1).coerceAtLeast(0) * step

        fun more(step: Long): Long = ((amount / step + 1) * step).coerceAtMost(needs)
    }
}

/** The day the pay comes in: what's left to spend until the next one, and each goal's part of it. */
@HiltViewModel
class PaydayViewModel @Inject constructor(
    wallet: WalletRepository,
    goals: GoalRepository,
    private val moments: MomentsRepository,
    private val clock: Clock,
) : ViewModel() {
    /** The parts as they were changed here. */
    private val changed = MutableStateFlow<Map<Long, Long>>(emptyMap())
    private val save = MutableStateFlow<Pair<Boolean, ChangeResult?>>(false to null)

    private val _finished = MutableStateFlow(false)
    val finished: StateFlow<Boolean> = _finished

    val uiState: StateFlow<PaydayUiState> = combine(wallet.wallet.filterNotNull(), goals.plan, moments.payday, changed, save) { w, plan, payday, changed, (busy, failed) ->
        if (plan == null || payday == null) return@combine PaydayUiState.Gone
        val parts = payday.goals.mapNotNull { s -> plan.goals.firstOrNull { it.id == s.goalId }?.let { PaydayUiState.Part(it, changed[s.goalId] ?: s.amount, s.needs) } }
        PaydayUiState.Ready(w, payday, parts, plan.settings, busy, failed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PaydayUiState.Loading)

    fun set(goalId: Long, amount: Long) = changed.update { it + (goalId to amount) }

    fun save() {
        val state = uiState.value as? PaydayUiState.Ready ?: return
        if (state.busy) return
        save.value = true to null
        viewModelScope.launch {
            val result = moments.share(state.payday.transactionId, state.parts.map { GoalPart(it.goal.id, it.amount) }, clock.zone)
            if (result == ChangeResult.Saved) _finished.value = true else save.value = false to result
        }
    }
}
