package com.rudnam.wallet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudnam.wallet.core.data.notify.PaymentNotificationSender
import com.rudnam.wallet.core.data.repository.ActivityRepository
import com.rudnam.wallet.core.data.repository.RecordEvent
import com.rudnam.wallet.core.data.repository.RecordEvents
import com.rudnam.wallet.core.data.repository.RecordRepository
import com.rudnam.wallet.core.data.repository.SaveResult
import com.rudnam.wallet.core.data.repository.SessionEvents
import com.rudnam.wallet.core.data.repository.SettingsRepository
import com.rudnam.wallet.core.data.repository.SignOutReason
import com.rudnam.wallet.core.data.repository.StartRepository
import com.rudnam.wallet.core.data.repository.WalletRepository
import com.rudnam.wallet.core.datastore.Appearance
import com.rudnam.wallet.core.datastore.SessionStore
import com.rudnam.wallet.core.datastore.UserPreferencesRepository
import com.rudnam.wallet.core.model.TransactionStatus
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.model.asInput
import com.rudnam.wallet.notify.CategoryAsk
import com.rudnam.wallet.ui.Gate
import com.rudnam.wallet.widget.WidgetUpdater
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the app as a whole shows: who's signed in, how it looks, the Activity tab's count, and what happened to records. */
@HiltViewModel
class MainActivityViewModel @Inject constructor(
    session: SessionStore,
    private val preferences: UserPreferencesRepository,
    sessionEvents: SessionEvents,
    private val widgets: WidgetUpdater,
    private val notifications: PaymentNotificationSender,
    private val wallet: WalletRepository,
    recordEvents: RecordEvents,
    private val start: StartRepository,
    private val activity: ActivityRepository,
    private val shops: SettingsRepository,
    private val asks: CategoryAsk,
    private val records: RecordRepository,
    private val clock: Clock,
) : ViewModel() {
    /** What was answered on the first screens has been sent, or was tried and is kept for later. */
    private val startTried = MutableStateFlow(false)

    /** Where someone is before the app's own pages; null while that's being set up. */
    private val gate: Flow<Gate?> = combine(
        session.token.map { it != null }, combine(start.knownHere, start.waiting, start.askApps, ::Triple), startTried, wallet.wallet.map { it?.settings },
    ) { signedIn, (knownHere, waiting, askApps), tried, settings ->
        when {
            !signedIn -> if (knownHere) Gate.SignIn else Gate.Start
            waiting && !tried -> null
            // Not sent yet: there's nothing more to ask till it is.
            settings?.currencyChosen == false && !waiting -> Gate.StartInside
            askApps -> Gate.PayApps
            else -> Gate.Open
        }
    }

    val uiState: StateFlow<MainUiState> = combine(session.token, preferences.preferences, gate) { token, prefs, gate ->
        MainUiState.Ready(signedIn = token != null, gate = gate, appearance = prefs.appearance, hideAmounts = prefs.hideAmounts)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState.Loading)

    fun toggleHideAmounts() {
        val next = !((uiState.value as? MainUiState.Ready)?.hideAmounts ?: false)
        viewModelScope.launch { preferences.setHideAmounts(next) }
    }

    /** Records waiting for a check, for the Activity tab's badge. */
    val reviewCount: StateFlow<Int> = wallet.wallet.map { it?.reviewCount ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** What happened to records (the record sheet), for the snackbar. */
    val recordEvents: SharedFlow<RecordEvent> = recordEvents.all

    /** Sign-outs made in the app's own Settings, for the web view to follow. */
    val signOuts: SharedFlow<SignOutReason> = sessionEvents.signedOut


    /** The wallet, for its currency and the categories' names in the snackbar. */
    val current: StateFlow<Wallet?> = wallet.wallet
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // Signed out (here, in the web view, or by the server): the next person starts from nothing.
        viewModelScope.launch {
            session.token.map { it != null }.distinctUntilChanged().drop(1).filter { !it }.collect {
                wallet.forget()
                preferences.setMe(null)
            }
        }
        // Signed in or out: the widgets show who; payment notifications kept while signed out go now.
        viewModelScope.launch {
            session.token.map { it != null }.distinctUntilChanged().drop(1).collect { signedIn ->
                widgets.refresh()
                if (signedIn) notifications.schedule()
            }
        }
        // What the first screens asked sets the wallet up as soon as there's someone to set it up for.
        viewModelScope.launch {
            session.token.map { it != null }.distinctUntilChanged().collect { signedIn ->
                if (signedIn && start.waiting.first()) start.send()
                startTried.value = signedIn
            }
        }
        // Answered in the app: the notification that asked goes.
        viewModelScope.launch {
            recordEvents.all.collect { event ->
                when (event) {
                    is RecordEvent.Filed -> asks.answered(event.before.id)
                    is RecordEvent.Dropped -> asks.answered(event.record.id)
                    is RecordEvent.FiledAll -> asks.allAnswered()
                    else -> Unit
                }
            }
        }
    }

    /** Undo, from the snackbar: things as they were before it. */
    suspend fun undo(event: RecordEvent): SaveResult = when (event) {
        is RecordEvent.Added -> records.delete(event.record.id)
        is RecordEvent.Changed -> records.update(event.id, event.before)
        is RecordEvent.Filed -> unfile(event)
        is RecordEvent.Dropped -> restore(event.record.id)
        is RecordEvent.Deleted -> restore(event.id)
        else -> SaveResult.Done
    }

    /** It waits for a check again, and what filing it taught about its shop goes too. */
    private suspend fun unfile(event: RecordEvent.Filed): SaveResult {
        val before = event.before
        val result = records.update(before.id, before.asInput().copy(status = TransactionStatus.Review))
        if (result is SaveResult.Saved || result == SaveResult.Done) {
            val category = before.categoryId
            when {
                before.payee.isEmpty() -> Unit
                category == null -> activity.forgetShop(before.payee)
                event.learned -> shops.setShop(before.payee, category)
            }
            refreshLists()
        }
        return result
    }

    private suspend fun restore(id: Long): SaveResult = records.restore(id).also { result ->
        // It comes back to the lists with the server's answer.
        if (result == SaveResult.Done || result is SaveResult.Saved) refreshLists()
    }

    private suspend fun refreshLists() {
        val month = YearMonth.now(clock)
        wallet.refresh(month.atDay(1).atStartOfDay(clock.zone).toInstant(), month.plusMonths(1).atDay(1).atStartOfDay(clock.zone).toInstant())
        activity.refreshReview()
    }
}

sealed interface MainUiState {
    data object Loading : MainUiState

    data class Ready(val signedIn: Boolean, val gate: Gate?, val appearance: Appearance, val hideAmounts: Boolean = false) : MainUiState
}
