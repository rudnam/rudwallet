package com.rudnam.wallet.feature.start

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rudnam.wallet.core.common.Dispatcher
import com.rudnam.wallet.core.common.WalletDispatchers
import com.rudnam.wallet.core.data.notify.PaymentApps
import com.rudnam.wallet.core.data.repository.StartRepository
import com.rudnam.wallet.core.model.PhoneApp
import com.rudnam.wallet.core.ui.builtInApps
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class PayAppsUiState(
    /** The ones on this phone that people pay with, and those picked: each with whether it's read. */
    val apps: List<Pair<PhoneApp, Boolean>> = emptyList(),
    /** Every other app there is to pick from. */
    val others: List<PhoneApp> = emptyList(),
)

/** Which apps' payments to read, asked once someone new has an account. Settings › Payment notifications has them after that. */
@HiltViewModel
internal class PayAppsViewModel @Inject constructor(
    private val apps: PaymentApps,
    private val start: StartRepository,
    @param:Dispatcher(WalletDispatchers.IO) private val io: CoroutineDispatcher,
) : ViewModel() {
    private val installed = MutableStateFlow<List<PhoneApp>?>(null)

    val uiState: StateFlow<PayAppsUiState?> = combine(installed, apps.picked, apps.off) { all, picked, off ->
        if (all == null) return@combine null
        val known = builtInApps.filter { apps.icon(it.packageName) != null }
        // One that's picked stays where it was in the list.
        val likely = all.filter { it.packageName in LIKELY }
        val shown = known + likely + picked.filter { it !in likely }
        val on = picked.mapTo(HashSet()) { it.packageName }
        PayAppsUiState(
            shown.map { it to ((it in known || it.packageName in on) && it.packageName !in off) },
            all.filter { it !in shown },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { installed.value = withContext(io) { apps.installed() } }
    }

    fun setOn(app: PhoneApp, on: Boolean) {
        if (on && builtInApps.none { it.packageName == app.packageName }) apps.pick(app) else apps.setOn(app.packageName, on)
    }

    fun icon(packageName: String) = apps.icon(packageName)

    /** Answered, one way or the other: it isn't asked again. */
    fun done() {
        viewModelScope.launch { start.appsAsked() }
    }

    private companion object {
        /** Other apps people pay with: offered by name, and off until they're turned on. */
        val LIKELY = setOf(
            "jp.mufg.bk.applisp.app", "com.nttdocomo.keitai.payment", "jp.auone.wallet", "jp.co.rakuten.pay", "com.amazon.mShop.android.shopping",
            "com.revolut.revolut", "com.paypal.android.p2pmobile", "com.transferwise.android", "com.globe.gcash.android", "com.paymaya",
        )
    }
}
