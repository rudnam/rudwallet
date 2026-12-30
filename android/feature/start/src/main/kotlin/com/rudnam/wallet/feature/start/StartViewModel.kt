package com.rudnam.wallet.feature.start

import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.rudnam.wallet.core.data.repository.AuthRepository
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.data.repository.SettingsRepository
import com.rudnam.wallet.core.data.repository.StartRepository
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.Start
import com.rudnam.wallet.core.model.WalletSettings
import com.rudnam.wallet.core.ui.Currencies
import com.rudnam.wallet.core.ui.kindColor
import com.rudnam.wallet.core.ui.typedMinor
import com.rudnam.wallet.feature.start.navigation.StartRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Currency
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class StartStep { What, Name, Amount, Have, Plan }

internal data class StartUiState(
    /** For someone signed in already, whose wallet is new: they can skip it. */
    val inside: Boolean = false,
    val step: StartStep = StartStep.What,
    val currency: String = "USD",
    /** The one to offer first. */
    val guess: String = currency,
    /** Null: only tracking what's spent. */
    val kind: GoalKind? = null,
    val name: String = "",
    /** What the goal costs, as typed. */
    val typed: String = "",
    val saved: Long = 0,
    /** What's put in each month, once it's moved from the usual. */
    val monthly: Long? = null,
    /** What each place holds; below zero, what's owed. */
    val has: Map<Place, Long> = emptyMap(),
    val busy: Boolean = false,
    val failed: ChangeResult? = null,
) {
    val exponent: Int = runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrNull()?.coerceIn(0, 3) ?: 2
    val settings: WalletSettings = WalletSettings(currency, exponent, autoConfirm = false, defaultAccountId = null)
    val amount: Long = typedMinor(typed, exponent) ?: 0
    val left: Long = (amount - saved).coerceAtLeast(0)
    val places: List<Place> = Place.of(currency)
    val total: Long = places.sumOf { has[it] ?: 0 }

    /** What's put in each month. */
    val each: Long get() = kind?.let { (monthly ?: it.usual(left)).coerceIn(it.scale(amount).step, it.scale(amount).max) } ?: 0
}

/** What the first screens' controls do. */
internal interface StartActions {
    fun choose(kind: GoalKind?)
    fun setName(name: String)
    fun type(typed: String)
    fun next()
    fun back()
    fun has(place: Place, amount: Long?)
    fun setMonthly(amount: Long)
    fun setSaved(amount: Long?)
    fun setCurrency(code: String)

    /** Everything's answered: the goal's name, and each place's, in the user's language. */
    fun finish(name: String, places: Map<Place, String>)

    /** Straight to the app, in the currency shown. */
    fun skip()
}

/**
 * The first screens: what someone saves for, what they have now, and when they'd get there
 * (the website's Start.tsx). Only then does it ask for an account, with a plan already theirs to
 * keep. Someone who signed up another way sees them once inside.
 */
@HiltViewModel
internal class StartViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val start: StartRepository,
    private val settings: SettingsRepository,
    wallet: WalletRepository,
    auth: AuthRepository,
) : ViewModel(), StartActions {
    private val inside = savedState.toRoute<StartRoute>().inside

    private val _uiState = MutableStateFlow(
        (Currencies.phone().firstOrNull() ?: "USD").let { StartUiState(inside, currency = it, guess = it) },
    )
    val uiState: StateFlow<StartUiState> = _uiState.asStateFlow()

    private val _signUp = Channel<Unit>(Channel.CONFLATED)

    /** Answered, by someone without an account: what's left is to make one. */
    val signUp: Flow<Unit> = _signUp.receiveAsFlow()

    init {
        // The phone names no region: what the server makes of its language.
        if (Currencies.phone().isEmpty()) {
            viewModelScope.launch {
                val guess = if (inside) wallet.wallet.first { it != null }?.settings?.currency.orEmpty() else auth.options().currency
                if (guess.isNotEmpty()) _uiState.update { if (it.currency == it.guess && it.typed.isEmpty() && it.has.isEmpty()) it.copy(currency = guess, guess = guess) else it }
            }
        }
    }

    override fun choose(kind: GoalKind?) = _uiState.update {
        val same = if (kind == it.kind) it else it.copy(typed = "", saved = 0, monthly = null)
        same.copy(
            kind = kind,
            step = when (kind) {
                null -> StartStep.Have
                GoalKind.Other -> StartStep.Name
                else -> StartStep.Amount
            },
        )
    }

    override fun setName(name: String) = _uiState.update { it.copy(name = name.take(MAX_NAME)) }

    override fun type(typed: String) = _uiState.update {
        if (typed == it.typed) return@update it
        val next = it.copy(typed = typed, monthly = null)
        next.copy(saved = minOf(next.saved, next.amount))
    }

    override fun next() = _uiState.update {
        when (it.step) {
            StartStep.Name -> if (it.name.isBlank()) it else it.copy(step = StartStep.Amount)
            StartStep.Amount -> if (it.amount <= 0) it else it.copy(step = StartStep.Have)
            StartStep.Have -> if (it.kind == null) it else it.copy(step = StartStep.Plan)
            else -> it
        }
    }

    override fun back() = _uiState.update {
        it.copy(
            failed = null,
            step = when (it.step) {
                StartStep.Plan -> StartStep.Have
                StartStep.Have -> if (it.kind == null) StartStep.What else StartStep.Amount
                StartStep.Amount -> if (it.kind == GoalKind.Other) StartStep.Name else StartStep.What
                else -> StartStep.What
            },
        )
    }

    override fun has(place: Place, amount: Long?) = _uiState.update {
        it.copy(has = if (amount == null) it.has - place else it.has + (place to if (place.owed) -amount else amount))
    }

    override fun setMonthly(amount: Long) = _uiState.update { it.copy(monthly = amount) }

    override fun setSaved(amount: Long?) = _uiState.update { it.copy(saved = minOf(amount ?: 0, it.amount), monthly = null) }

    override fun setCurrency(code: String) = _uiState.update {
        // What was typed was in the other one.
        if (code == it.currency) it
        else it.copy(currency = code, typed = "", saved = 0, monthly = null, has = emptyMap(), step = if (it.step == StartStep.Have && it.kind != null) StartStep.Amount else it.step)
    }

    override fun finish(name: String, places: Map<Place, String>) {
        val s = _uiState.value
        if (s.busy) return
        val answers = Start(
            s.currency,
            s.places.filter { it in s.has }.map { Start.Account(places.getValue(it), it.kind, kindColor(it.kind), s.has.getValue(it)) },
            s.kind?.let { Start.Goal(name, it.icon, s.amount, s.each, s.saved, it.spends) },
        )
        _uiState.value = s.copy(busy = true, failed = null)
        viewModelScope.launch {
            start.keep(answers)
            val result = if (inside) start.send() else ChangeResult.Saved
            _uiState.update { it.copy(busy = false, failed = result.takeIf { r -> r != ChangeResult.Saved }) }
            if (!inside) _signUp.send(Unit)
        }
    }

    override fun skip() {
        val s = _uiState.value
        if (s.busy) return
        _uiState.value = s.copy(busy = true, failed = null)
        viewModelScope.launch {
            val result = settings.setCurrency(s.currency)
            _uiState.update { it.copy(busy = false, failed = result.takeIf { r -> r != ChangeResult.Saved }) }
        }
    }

    private companion object {
        const val MAX_NAME = 60
    }
}
