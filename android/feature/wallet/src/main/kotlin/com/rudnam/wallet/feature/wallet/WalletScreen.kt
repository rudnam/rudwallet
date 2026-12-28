package com.rudnam.wallet.feature.wallet

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.component.BudgetBar
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.EmptyState
import com.rudnam.wallet.core.designsystem.component.FilledPanel
import com.rudnam.wallet.core.designsystem.component.HeaderLink
import com.rudnam.wallet.core.designsystem.component.OutlinedButton
import com.rudnam.wallet.core.designsystem.component.PageLoading
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.Upcoming
import com.rudnam.wallet.core.model.UpcomingKind
import com.rudnam.wallet.core.model.UpcomingStatus
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.LocalHideAmounts
import com.rudnam.wallet.core.ui.LocalToggleHideAmounts
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.openNotificationAccess
import com.rudnam.wallet.core.ui.recordDays
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.rememberNotificationAccess
import com.rudnam.wallet.core.ui.serverText
import java.time.Instant
import com.rudnam.wallet.core.designsystem.R as DesignSystemR

/** Where Wallet's taps lead: other pages, by the website's paths for them (the app's openPath). */
interface WalletNavigation {
    /** A page by its web path, e.g. "records", "account?id=3", "settings?section=notifications". */
    fun openPage(path: String)

    fun openRecord(record: Transaction)

    fun addRecord()

    /** Leaving a demo for an account of one's own: the sign-in page opens on creating one. */
    fun createAccount()

    /** Update on a copy from the Play Store: Play's own update screen. */
    fun updateFromPlay() {}
}

@Composable
internal fun WalletDestination(
    navigation: WalletNavigation,
    snackbar: SnackbarHostState,
    viewModel: WalletViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()

    // Back from another page or app: what changed meanwhile (a payment, a record added elsewhere) shows.
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose {}
    }

    // Checked each time Wallet comes back into view, so coming back from Android's settings clears the card.
    val access = rememberNotificationAccess()
    LaunchedEffect(access) { access?.let(viewModel::onNotificationAccess) }

    val context = LocalContext.current
    val offline = stringResource(R.string.feature_wallet_offline)
    val failed = stringResource(R.string.feature_wallet_failed)
    LaunchedEffect(messages) {
        val message = messages.firstOrNull() ?: return@LaunchedEffect
        snackbar.showSnackbar(if (message == WalletMessage.Offline) offline else failed)
        viewModel.messageShown(message)
    }

    WalletScreen(
        state = state,
        navigation = navigation,
        onRefresh = { viewModel.refresh(userAsked = true) },
        onDismissSetup = viewModel::dismissSetup,
        onUpdateLater = viewModel::updateLater,
        onReorder = viewModel::reorder,
        onResend = viewModel::resendConfirmation,
        onLeaveDemo = {
            navigation.createAccount()
            viewModel.leaveDemo()
        },
        onTurnOnNotifications = { openNotificationAccess(context) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WalletScreen(
    state: WalletUiState,
    navigation: WalletNavigation,
    onRefresh: () -> Unit,
    onDismissSetup: () -> Unit,
    onUpdateLater: () -> Unit,
    onReorder: (List<Long>) -> Unit = {},
    onResend: () -> Unit = {},
    onLeaveDemo: () -> Unit = {},
    onTurnOnNotifications: () -> Unit = {},
    now: Instant = Instant.now(),
) {
    Scaffold(
        // The app's scaffold already keeps clear of the navigation bar.
        contentWindowInsets = TopAppBarDefaults.windowInsets,
    ) { padding ->
        val ready = state as? WalletUiState.Ready
        PullToRefreshBox(
            isRefreshing = ready?.refreshing == true,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            AnimatedContent(
                targetState = state,
                contentKey = { it::class },
                transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
                label = "wallet-state",
            ) { s ->
                when (s) {
                    WalletUiState.Loading -> PageLoading(Modifier.fillMaxSize())
                    WalletUiState.Unavailable -> Unavailable(onRefresh)
                    is WalletUiState.Ready -> Wallet(s, navigation, onDismissSetup, onUpdateLater, onReorder, onResend, onLeaveDemo, onTurnOnNotifications, now)
                }
            }
        }
    }
}

@Composable
private fun Unavailable(onRetry: () -> Unit) {
    // A list, so pulling down to refresh works here too.
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp)) {
        item {
            EmptyState(
                stringResource(R.string.feature_wallet_unavailable),
                Modifier.padding(top = 40.dp),
                action = { OutlinedButton(onClick = onRetry) { Text(stringResource(DesignSystemR.string.designsystem_try_again)) } },
            )
        }
    }
}

@Composable
private fun Wallet(
    state: WalletUiState.Ready,
    navigation: WalletNavigation,
    onDismissSetup: () -> Unit,
    onUpdateLater: () -> Unit,
    onReorder: (List<Long>) -> Unit,
    onResend: () -> Unit,
    onLeaveDemo: () -> Unit,
    onTurnOnNotifications: () -> Unit,
    now: Instant,
) {
    val format = rememberMoneyFormat(state.wallet.settings)
    val colors = WalletTheme.colors
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        state.me?.takeIf { it.demo }?.let {
            item(key = "demo", contentType = "notice") { Box(Modifier.animateItem()) { DemoCard(onLeaveDemo) } }
        }
        state.me?.takeIf { it.confirmEmail && !it.demo }?.let { me ->
            item(key = "confirm", contentType = "notice") { Box(Modifier.animateItem()) { ConfirmEmailCard(me.email, state.confirmation, onResend) } }
        }
        if (state.notificationAccessLost) {
            item(key = "notifications", contentType = "notice") { Box(Modifier.animateItem()) { NotificationAccessCard(onTurnOnNotifications) } }
        }
        state.update?.let { update ->
            item(key = "update", contentType = "update") {
                val uri = LocalUriHandler.current
                Box(Modifier.animateItem()) {
                    UpdateCard(
                        update.versionName,
                        onInstall = { if (update.fromPlay) navigation.updateFromPlay() else uri.openUri(update.url) },
                        onLater = onUpdateLater,
                    )
                }
            }
        }
        state.setup?.let { setup ->
            item(key = "setup", contentType = "setup") {
                Box(Modifier.animateItem()) { SetupCard(setup, state.wallet.settings.currency, navigation::openPage, onDismissSetup) }
            }
        }
        item(key = "balance", contentType = "balance") {
            Column(Modifier.animateItem()) {
                TotalBalance(state.wallet.totalBalance, format)
                Spacer(Modifier.height(16.dp))
                CardStack(state.accounts, format, onOpen = { navigation.openPage("account?id=${it.id}") }, onReorder = onReorder)
            }
        }
        item(key = "month", contentType = "month") {
            Month(state.month, format, Modifier.animateItem()) { navigation.openPage("stats") }
        }
        state.upcoming?.let { upcoming ->
            item(key = "coming-up", contentType = "coming-up") {
                ComingUp(upcoming, state.wallet, format, Modifier.animateItem()) { navigation.openPage("recurring") }
            }
        }
        item(key = "latest", contentType = "heading") {
            SectionHeader(stringResource(R.string.feature_wallet_latest_records), Modifier.animateItem().padding(top = SectionSpace)) {
                HeaderLink(stringResource(R.string.feature_wallet_all_records), onClick = { navigation.openPage("records") })
                Spacer(Modifier.size(8.dp))
                TopBarIconButton(
                    glyph = WalletIcons.search,
                    contentDescription = stringResource(R.string.feature_wallet_search),
                    onClick = { navigation.openPage("records?search=1") },
                    // As tall as the heading, so the heading keeps its place; the button itself reaches past it.
                    modifier = Modifier.offset(x = 10.dp).height(24.dp).wrapContentHeight(unbounded = true),
                )
            }
        }
        if (state.latest.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                WalletPanel(Modifier.animateItem().fillMaxWidth()) {
                    EmptyState(
                        stringResource(R.string.feature_wallet_nothing_recorded),
                        action = { OutlinedButton(onClick = navigation::addRecord) { Text(stringResource(R.string.feature_wallet_add_a_record)) } },
                    )
                }
            }
        } else {
            recordDays(state.latest, state.wallet, format, navigation::openRecord, now, totals = false)
        }
    }
}

/** What sets one part of Home off from the next, on top of the space between any two items. */
private val SectionSpace = 12.dp

/** Everything in the accounts, with the eye that hides every amount beside it. */
@Composable
private fun TotalBalance(total: Long, format: MoneyFormat) {
    val hideAmounts = LocalHideAmounts.current
    val toggleHide = LocalToggleHideAmounts.current
    val label = stringResource(R.string.feature_wallet_title)
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).padding(top = 8.dp).semantics { paneTitle = label }) {
            Text(stringResource(R.string.feature_wallet_total_balance), Modifier.semantics { heading() }, style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted)
            RollingAmount(total, format::money, MaterialTheme.typography.displayMedium.figures(), name = "total")
        }
        if (toggleHide != null) {
            TopBarIconButton(
                glyph = if (hideAmounts) WalletIcons.eyeOff else WalletIcons.eye,
                contentDescription = stringResource(if (hideAmounts) R.string.feature_wallet_show_amounts else R.string.feature_wallet_hide_amounts),
                onClick = toggleHide,
                modifier = Modifier.offset(x = 10.dp),
                tint = WalletTheme.colors.muted,
            )
        }
    }
}

/** This month: spent so far, against the budget for everything. Tapping it opens Insights. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Month(month: MonthSoFar, format: MoneyFormat, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val colors = WalletTheme.colors
    WalletPanel(modifier.fillMaxWidth(), onClick = onOpen) {
        Column(Modifier.padding(horizontal = PageMargin).padding(top = SectionSpace, bottom = 4.dp)) {
            SectionHeader(format.monthName(month.month)) {
                Text(pluralStringResource(R.plurals.feature_wallet_days_left, month.daysLeft, month.daysLeft), style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RollingAmount(month.spent, format::money, MaterialTheme.typography.headlineMedium.figures(), Modifier.alignByBaseline(), name = "month")
                Text(
                    month.budget?.let { stringResource(R.string.feature_wallet_spent_of, format.money(it)) } ?: stringResource(R.string.feature_wallet_spent),
                    Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
            month.budget?.let { budget ->
                BudgetBar(
                    used = if (budget > 0) month.used.toFloat() / budget else 1f,
                    over = month.over > 0,
                    Modifier.padding(top = 8.dp, bottom = 6.dp),
                    today = month.gone,
                    name = "budget-everything",
                )
                Text(
                    if (month.over > 0) stringResource(R.string.feature_wallet_over_budget, format.money(month.over))
                    else stringResource(R.string.feature_wallet_per_day, format.money(month.perDay)),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (month.over > 0) colors.danger else colors.muted,
                )
            }
        }
    }
}

/** The next two payments, and a warning when an account won't cover them. The whole list is on Upcoming. */
@Composable
private fun ComingUp(upcoming: Upcoming, wallet: Wallet, format: MoneyFormat, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val colors = WalletTheme.colors
    val next = upcoming.items.filter { it.status != UpcomingStatus.Paid }.take(2)
    Column(modifier.padding(top = SectionSpace)) {
        SectionHeader(stringResource(R.string.feature_wallet_coming_up_title)) {
            HeaderLink(stringResource(if (next.isEmpty()) R.string.feature_wallet_add_payment else R.string.feature_wallet_all), onClick = onOpen)
        }
        if (upcoming.soon.short) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(top = 8.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LineIcon(WalletIcons.warning, contentDescription = null, tint = colors.attention, size = 20.dp)
                Text(
                    stringResource(
                        R.string.feature_wallet_upcoming_short,
                        wallet.account(upcoming.soon.shortAccountId)?.name ?: stringResource(R.string.feature_wallet_an_account),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.attention,
                )
            }
        }
        if (next.isNotEmpty()) {
            WalletPanel(Modifier.fillMaxWidth(), onClick = onOpen) {
                next.forEachIndexed { i, item ->
                    if (i > 0) RowDivider()
                    Row(Modifier.padding(horizontal = PageMargin, vertical = 11.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            format.date(item.dueDate, "MMMd"),
                            Modifier.widthIn(min = 64.dp).alignByBaseline(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (item.status == UpcomingStatus.Late) colors.danger else colors.muted,
                        )
                        Text(item.name, Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val income = item.kind == UpcomingKind.Income
                        Text(
                            format.money(item.amount, signed = income),
                            Modifier.alignByBaseline(),
                            style = MaterialTheme.typography.titleSmall.figures(),
                            color = if (income) colors.positive else colors.text,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** A newer build: Play's store listing has what's new, so the card only says which version. */
@Composable
private fun UpdateCard(versionName: String, onInstall: () -> Unit, onLater: () -> Unit) {
    FilledPanel(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LineIcon(WalletIcons.download, contentDescription = null, size = 20.dp, tint = WalletTheme.colors.muted)
            Text(
                if (versionName.isNotEmpty()) stringResource(R.string.feature_wallet_update, versionName) else stringResource(R.string.feature_wallet_update_unnamed),
                Modifier.weight(1f).padding(horizontal = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onLater) { Text(stringResource(R.string.feature_wallet_update_later), color = WalletTheme.colors.muted) }
            TextButton(onClick = onInstall) { Text(stringResource(R.string.feature_wallet_update_install)) }
        }
    }
}

/** Notification access went off (a reinstall, say): payments aren't being recorded until it's back on. */
@Composable
private fun NotificationAccessCard(onTurnOn: () -> Unit) {
    FilledPanel(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LineIcon(WalletIcons.warning, contentDescription = null, tint = WalletTheme.colors.danger, size = 20.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(stringResource(R.string.feature_wallet_notifications_off), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.feature_wallet_notifications_off_detail), style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted)
            }
            TextButton(onClick = onTurnOn) { Text(stringResource(R.string.feature_wallet_notifications_turn_on)) }
        }
    }
}

/** In a demo: what this is, and the way to an account of one's own. */
@Composable
private fun DemoCard(onCreateAccount: () -> Unit) {
    FilledPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LineIcon(WalletIcons.spark, contentDescription = null, size = 20.dp)
                Text(stringResource(R.string.feature_wallet_demo), style = MaterialTheme.typography.titleSmall)
            }
            Text(stringResource(R.string.feature_wallet_demo_detail), style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted)
            Button(
                onClick = onCreateAccount,
            ) { Text(stringResource(R.string.feature_wallet_demo_create)) }
        }
    }
}

/** A reminder to open the link we emailed, with a way to send it again. */
@Composable
private fun ConfirmEmailCard(email: String, state: Confirmation, onResend: () -> Unit) {
    FilledPanel(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LineIcon(WalletIcons.mail, contentDescription = null, tint = WalletTheme.colors.muted, size = 20.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(
                    stringResource(if (state == Confirmation.Sent) R.string.feature_wallet_confirm_sent else R.string.feature_wallet_confirm, email),
                    style = MaterialTheme.typography.bodyMedium,
                )
                (state as? Confirmation.Failed)?.let {
                    Text(
                        it.message.ifEmpty { null }?.let { m -> serverText(m) } ?: stringResource(R.string.feature_wallet_offline),
                        style = MaterialTheme.typography.bodySmall,
                        color = WalletTheme.colors.danger,
                    )
                }
            }
            if (state != Confirmation.Sent) {
                TextButton(onClick = onResend, enabled = state != Confirmation.Sending) { Text(stringResource(R.string.feature_wallet_confirm_again)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupCard(setup: SetupChecklist, currency: String, openPage: (String) -> Unit, onHide: () -> Unit) {
    val colors = WalletTheme.colors
    WalletPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.feature_wallet_setup_title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.feature_wallet_setup_progress, setup.done, setup.total), style = MaterialTheme.typography.bodySmall.figures(), color = colors.muted)
                TextButton(onClick = onHide) { Text(stringResource(R.string.feature_wallet_setup_hide)) }
            }
            SetupStep(setup.accountsAdded, R.string.feature_wallet_setup_accounts, R.string.feature_wallet_setup_accounts_detail, R.string.feature_wallet_setup_accounts_action) {
                openPage("settings?section=accounts")
            }
            SetupStep(
                setup.notificationsOn,
                R.string.feature_wallet_setup_notifications,
                // PayPay and Vpass are Japan's; Google Wallet is everywhere.
                if (currency == "JPY") R.string.feature_wallet_setup_notifications_detail else R.string.feature_wallet_setup_notifications_detail_google,
                R.string.feature_wallet_setup_notifications_action,
            ) {
                openPage("settings?section=notifications")
            }
            SetupStep(setup.budgetSet, R.string.feature_wallet_setup_budget, R.string.feature_wallet_setup_budget_detail, R.string.feature_wallet_setup_budget_action) {
                openPage("budgets")
            }
            AnimatedVisibility(setup.noRecordsYet) {
                // Before the first record: the currency can still change, and history can come from another app.
                Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp)) {
                    Text(stringResource(R.string.feature_wallet_setup_currency, currency), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                    FlowRow {
                        TextButton(onClick = { openPage("settings?section=general") }) { Text(stringResource(R.string.feature_wallet_setup_change_currency)) }
                        TextButton(onClick = { openPage("settings?section=import") }) { Text(stringResource(R.string.feature_wallet_setup_import)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupStep(done: Boolean, title: Int, detail: Int, action: Int, onAction: () -> Unit) {
    val colors = WalletTheme.colors
    val doneLabel = stringResource(R.string.feature_wallet_setup_done)
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (done) LineIcon(WalletIcons.check, contentDescription = doneLabel, tint = colors.positive, size = 18.dp, stroke = 2.4f)
            else LineIcon(WalletIcons.dot, contentDescription = null, tint = colors.muted, size = 18.dp, stroke = 6f)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyMedium, color = if (done) colors.muted else colors.text)
            Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = colors.muted)
        }
        if (!done) TextButton(onClick = onAction) { Text(stringResource(action)) }
    }
}

@Preview
@Composable
private fun WalletScreenPreview() {
    WalletTheme {
        WalletScreen(
            state = WalletUiState.Unavailable,
            navigation = object : WalletNavigation {
                override fun createAccount() {}
                override fun openPage(path: String) {}
                override fun openRecord(record: Transaction) {}
                override fun addRecord() {}
            },
            onRefresh = {},
            onDismissSetup = {},
            onUpdateLater = {},
        )
    }
}
