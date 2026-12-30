package com.rudnam.wallet.feature.account

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.EmptyState
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.PageLoading
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.QuietButton
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.ShowMessages
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.WalletTopBar
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.model.AccountKind
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.FundInput
import com.rudnam.wallet.core.model.MarketFund
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.ValuePoint
import com.rudnam.wallet.core.ui.AccountMark
import com.rudnam.wallet.core.ui.AccountMarkShape
import com.rudnam.wallet.core.ui.AddFundSheet
import com.rudnam.wallet.core.ui.AmountFigure
import com.rudnam.wallet.core.ui.EditFundSheet
import com.rudnam.wallet.core.ui.FundSaved
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.RecordDetail
import com.rudnam.wallet.core.ui.ServerText
import com.rudnam.wallet.core.ui.accountBalanceKey
import com.rudnam.wallet.core.ui.accountCardKey
import com.rudnam.wallet.core.ui.kindName
import com.rudnam.wallet.core.ui.recordDays
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.sharedBounds
import com.rudnam.wallet.core.ui.sharedText
import java.time.Instant

/** Where the account page's taps lead. */
interface AccountNavigation {
    fun back()

    /** Settings › Accounts, where the account is edited (on the web for now). */
    fun editAccounts()

    fun openRecord(record: Transaction)
}

@Composable
internal fun AccountDestination(navigation: AccountNavigation, snackbar: SnackbarHostState, viewModel: AccountViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val counting by viewModel.counting.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val haptics = rememberHaptics()

    ShowMessages(viewModel.messages, viewModel::messageShown) { message ->
        val ready = state as? AccountUiState.Ready
        val format = ready?.let { MoneyFormat(resources.configuration.locales[0], it.wallet.settings) }
        val text = when (message) {
            is AccountMessage.Counted -> resources.getString(R.string.feature_account_counted, format?.money(message.balance).orEmpty()).also { haptics.success() }
            is AccountMessage.AlreadyRight -> resources.getString(R.string.feature_account_already_right, format?.money(message.balance).orEmpty()).also { haptics.success() }
            AccountMessage.Offline -> resources.getString(R.string.feature_account_offline)
            is AccountMessage.Failed -> ServerText.translate(message.message, resources.configuration.locales[0])
        }
        snackbar.showSnackbar(text)
    }

    AccountScreen(
        state = state,
        counting = counting,
        navigation = navigation,
        actions = object : AccountActions {
            override fun count() = viewModel.startCounting()
            override fun type(text: String) = viewModel.typeCount(text)
            override fun save() = viewModel.saveCount()
            override fun cancel() = viewModel.cancelCounting()
            override suspend fun searchFunds(query: String) = viewModel.searchFunds(query)
            override suspend fun addFund(input: FundInput) = viewModel.addFund(input)
            override suspend fun updateFund(fund: Fund, input: FundInput, value: Long?) = viewModel.updateFund(fund, input, value)
            override suspend fun deleteFund(fund: Fund) = viewModel.deleteFund(fund)
        },
    )
}

/** What Count cash's controls do, and an investment account's funds. */
internal interface AccountActions {
    fun count()
    fun type(text: String)
    fun save()
    fun cancel()
    suspend fun searchFunds(query: String): List<MarketFund>
    suspend fun addFund(input: FundInput): FundSaved
    suspend fun updateFund(fund: Fund, input: FundInput, value: Long?): FundSaved
    suspend fun deleteFund(fund: Fund): FundSaved
}

/** One account (docs/design, "account"): its card in full, this month in and out (or an investment account's gain and funds), and its records. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountScreen(
    state: AccountUiState,
    counting: AccountViewModel.CountState?,
    navigation: AccountNavigation,
    actions: AccountActions,
    now: Instant = Instant.now(),
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val ready = state as? AccountUiState.Ready
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = TopAppBarDefaults.windowInsets,
        topBar = {
            WalletTopBar(
                title = { Text(ready?.account?.name.orEmpty()) },
                onBack = navigation::back,
                actions = {
                    if (ready != null) {
                        TopBarIconButton(WalletIcons.edit, stringResource(R.string.feature_account_edit, ready.account.name), navigation::editAccounts)
                    }
                },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
            modifier = Modifier.fillMaxSize().padding(padding),
            label = "account-state",
        ) { s ->
            when (s) {
                AccountUiState.Loading -> PageLoading(Modifier.fillMaxSize())
                AccountUiState.Gone -> Box(Modifier.fillMaxSize().padding(24.dp)) {
                    Text(stringResource(R.string.feature_account_gone), color = WalletTheme.colors.muted)
                }
                is AccountUiState.Ready -> Account(s, navigation, actions, now, Modifier)
            }
        }
    }
    if (ready != null && counting != null) CountCashDialog(ready, counting, actions)
}

@Composable
private fun Account(state: AccountUiState.Ready, navigation: AccountNavigation, actions: AccountActions, now: Instant, modifier: Modifier) {
    val format = rememberMoneyFormat(state.wallet.settings)
    val invests = state.account.kind == AccountKind.Investment
    val history = state.investments?.history.orEmpty()
    // The day pointed at in the chart: its value shows in place of today's.
    var at by remember(history.size) { mutableStateOf<Int?>(null) }
    val point = at?.let(history::getOrNull)
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "balance") { Balance(state.account, point, format) }
        if (state.account.kind == AccountKind.Cash) {
            // Cash can't fill itself in: what's really there becomes the balance.
            item(key = "count") { QuietButton(onClick = actions::count) { Text(stringResource(R.string.feature_account_count)) } }
        }
        if (invests) {
            item(key = "gain") { PutInAndGain(state, point, format) }
            if (history.size > 1) item(key = "chart") { ValueOverTime(history, format, onPoint = { at = it }) }
            item(key = "funds") { Funds(state, format, onOpen = { editing = it.id }, onAdd = { adding = true }) }
        } else {
            item(key = "month") { InAndOut(state, format) }
        }
        if (state.records.isEmpty()) {
            if (!invests) item(key = "empty") { WalletPanel(Modifier.fillMaxWidth()) { EmptyState(stringResource(R.string.feature_account_nothing)) } }
        } else {
            recordDays(state.records, state.wallet, format, navigation::openRecord, now, detail = if (invests) RecordDetail.Fund else RecordDetail.Time)
        }
    }
    if (adding) AddFundSheet(state.wallet.settings, actions::searchFunds, actions::addFund, onDismiss = { adding = false })
    state.wallet.fund(editing)?.let { fund ->
        EditFundSheet(
            fund, state.wallet.settings,
            onSave = { input, value -> actions.updateFund(fund, input, value) },
            onDelete = { actions.deleteFund(fund) },
            onDismiss = { editing = null },
        )
    }
}

/** What's in the account, large, under its mark; both travel here from its row on Home. */
@Composable
private fun Balance(account: Account, point: ValuePoint?, format: MoneyFormat) {
    val type = MaterialTheme.typography
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AccountMark(account, Modifier.sharedBounds(accountCardKey(account.id), AccountMarkShape))
            Text(if (point != null) format.date(point.day, "yMMMd") else stringResource(kindName(account.kind)), style = type.bodyMedium, color = WalletTheme.colors.muted)
        }
        val big = type.displayMedium.bigFigures()
        if (point != null) {
            Text(format.money(point.value), style = big, maxLines = 1, softWrap = false)
        } else {
            RollingAmount(account.balance, format::money, big, Modifier.sharedText(accountBalanceKey(account.id)), name = "account-${account.id}")
        }
    }
}

@Composable
private fun InAndOut(state: AccountUiState.Ready, format: MoneyFormat) {
    Figures {
        AmountFigure(stringResource(R.string.feature_account_out, format.date(state.month.atDay(1), "MMMM")), state.out, format)
        AmountFigure(stringResource(R.string.feature_account_in), state.into, format)
    }
}

/** A few amounts side by side, in a group of their own. */
@Composable
internal fun Figures(content: @Composable RowScope.() -> Unit) {
    WalletPanel(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = PageMargin, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), content = content)
    }
}

/** Count cash: what's in the wallet now; the difference from the app's balance is recorded. */
@Composable
private fun CountCashDialog(state: AccountUiState.Ready, counting: AccountViewModel.CountState, actions: AccountActions) {
    val format = rememberMoneyFormat(state.wallet.settings)
    val exponent = state.wallet.settings.currencyExponent
    AlertDialog(
        onDismissRequest = actions::cancel,
        title = { Text(stringResource(R.string.feature_account_count)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.feature_account_count_explain, format.money(state.account.balance)), color = WalletTheme.colors.muted)
                FormField(
                    value = counting.text,
                    onValueChange = actions::type,
                    label = { Text(stringResource(R.string.feature_account_amount, state.wallet.settings.currency)) },
                    prefix = { Text(format.symbol) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineSmall.figures(),
                    isError = counting.invalid,
                    supportingText = if (counting.invalid) {
                        { Text(stringResource(if (exponent == 0) R.string.feature_account_no_amount_yen else R.string.feature_account_no_amount_cents)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = if (exponent == 0) KeyboardType.Number else KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { actions.save() }),
                )
            }
        },
        confirmButton = { TextButton(onClick = actions::save, enabled = !counting.busy) { Text(stringResource(DesignSystemR.string.designsystem_save)) } },
        dismissButton = { TextButton(onClick = actions::cancel) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
    )
}
