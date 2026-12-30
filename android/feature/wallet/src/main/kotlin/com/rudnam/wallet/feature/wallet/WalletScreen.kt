package com.rudnam.wallet.feature.wallet

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.AddFirst
import com.rudnam.wallet.core.designsystem.component.EmptyState
import com.rudnam.wallet.core.designsystem.component.HeaderLink
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.IconTile
import com.rudnam.wallet.core.designsystem.component.PageLoading
import com.rudnam.wallet.core.designsystem.component.QuietButton
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.Upcoming
import com.rudnam.wallet.core.model.UpcomingItem
import com.rudnam.wallet.core.model.UpcomingKind
import com.rudnam.wallet.core.model.UpcomingStatus
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.RecordGroup
import com.rudnam.wallet.core.ui.TransferIcon
import com.rudnam.wallet.core.ui.openNotificationAccess
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.rememberNotificationAccess
import com.rudnam.wallet.core.ui.serverText
import kotlin.math.abs

/** Where Wallet's taps lead: other pages, by the website's paths for them (the app's openPath). */
interface WalletNavigation {
    /** A page by its web path, e.g. "records", "account?id=3", "settings?section=notifications". */
    fun openPage(path: String)

    fun openRecord(record: Transaction)

    fun addRecord()

    /** The pay, shared out between the goals. */
    fun openPayday()

    /** The month that just ended, looked back on. */
    fun openMonthEnd()

    /** Update on a copy from the Play Store: Play's own update screen. */
    fun updateFromPlay() {}
}

@Composable
internal fun WalletDestination(
    navigation: WalletNavigation,
    snackbar: SnackbarHostState,
    toCheck: LazyListScope.(first: Boolean, below: Dp) -> Unit,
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
        toCheck = toCheck,
        onRefresh = { viewModel.refresh(userAsked = true) },
        onUpdateLater = viewModel::updateLater,
        onReorder = viewModel::reorder,
        onSetAccountsByType = viewModel::setAccountsByType,
        onResend = viewModel::resendConfirmation,
        onTurnOnNotifications = { openNotificationAccess(context) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WalletScreen(
    state: WalletUiState,
    navigation: WalletNavigation,
    onRefresh: () -> Unit,
    onUpdateLater: () -> Unit,
    onReorder: (List<Long>) -> Unit = {},
    onSetAccountsByType: (Boolean) -> Unit = {},
    onResend: () -> Unit = {},
    onTurnOnNotifications: () -> Unit = {},
    /** What's waiting for a check, under the tiles. */
    toCheck: LazyListScope.(first: Boolean, below: Dp) -> Unit = { _, _ -> },
) {
    Scaffold(
        // The app's scaffold already keeps clear of the navigation bar.
        containerColor = WalletTheme.colors.ground,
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
                    is WalletUiState.Ready -> Wallet(s, navigation, onUpdateLater, onReorder, onSetAccountsByType, onResend, onTurnOnNotifications, toCheck)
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
                action = { QuietButton(onClick = onRetry) { Text(stringResource(DesignSystemR.string.designsystem_try_again)) } },
            )
        }
    }
}

@Composable
private fun Wallet(
    state: WalletUiState.Ready,
    navigation: WalletNavigation,
    onUpdateLater: () -> Unit,
    onReorder: (List<Long>) -> Unit,
    onSetAccountsByType: (Boolean) -> Unit,
    onResend: () -> Unit,
    onTurnOnNotifications: () -> Unit,
    toCheck: LazyListScope.(first: Boolean, below: Dp) -> Unit,
) {
    val format = rememberMoneyFormat(state.wallet.settings)
    val colors = WalletTheme.colors
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        state.me?.takeIf { it.confirmEmail }?.let { me ->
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
        item(key = "net-worth", contentType = "net-worth") {
            NetWorth(
                state.wallet.totalBalance, state.worth, format,
                onSearch = { navigation.openPage("records?search=1") },
                onSettings = { navigation.openPage("settings") },
                Modifier.animateItem(),
            )
        }
        state.moment?.let { moment ->
            item(key = "moment", contentType = "moment") {
                when (moment) {
                    is Moment.Pay -> MomentCard(stringResource(R.string.feature_wallet_payday), moment.payday.amount, null, stringResource(R.string.feature_wallet_share_it_out), format, navigation::openPayday, Modifier.animateItem(), color = colors.positive)
                    is Moment.Month -> {
                        val kept = moment.month.kept
                        MomentCard(
                            format.date(moment.month.month.atDay(1), "MMMM"), abs(kept), stringResource(if (kept < 0) R.string.feature_wallet_more_out else R.string.feature_wallet_kept),
                            stringResource(R.string.feature_wallet_look_back), format, navigation::openMonthEnd, Modifier.animateItem(),
                        )
                    }
                }
            }
        }
        item(key = "tiles", contentType = "tiles") {
            // As tall as each other, whatever's in them.
            Row(Modifier.animateItem().fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val following = state.following
                if (following != null) PaydayTile(following, state.month.lastMonths, format, navigation::openPayday, Modifier.weight(1f).fillMaxHeight())
                else MonthTile(state.month, format, { navigation.openPage("stats") }, Modifier.weight(1f).fillMaxHeight())
                GoalTile(state.plan, format, { navigation.openPage(if (it != null) "goal?id=${it.id}" else "goals?new=1") }, Modifier.weight(1f).fillMaxHeight())
            }
        }
        toCheck(state.latest.isEmpty(), 0.dp)
        state.upcoming?.takeIf { it.next.isNotEmpty() }?.let { upcoming ->
            item(key = "coming-up", contentType = "coming-up") {
                ComingUp(upcoming, state.wallet, format, Modifier.animateItem()) { navigation.openPage("upcoming") }
            }
        }
        item(key = "accounts", contentType = "accounts") {
            Column(Modifier.animateItem()) {
                SectionHeader(stringResource(R.string.feature_wallet_accounts)) {
                    if (state.accounts.size >= 2) {
                        AccountViewToggle(state.accountsByType, onSetAccountsByType)
                    }
                }
                if (state.accountsByType && state.accounts.size >= 2) {
                    GroupedAccountList(state.accounts, format, onOpen = { navigation.openPage("account?id=${it.id}") })
                } else {
                    AccountList(state.accounts, format, onOpen = { navigation.openPage("account?id=${it.id}") }, onReorder = onReorder)
                }
            }
        }
        item(key = "latest", contentType = "latest") {
            Column(Modifier.animateItem()) {
                SectionHeader(stringResource(R.string.feature_wallet_latest)) {
                    if (state.latest.isNotEmpty()) {
                        HeaderLink(stringResource(R.string.feature_wallet_all), onClick = { navigation.openPage("records") }, description = stringResource(R.string.feature_wallet_all_records))
                    }
                }
                if (state.latest.isEmpty()) {
                    AddFirst(stringResource(R.string.feature_wallet_add_a_record), navigation::addRecord)
                } else {
                    RecordGroup(state.latest, state.wallet, format, onClick = navigation::openRecord)
                }
            }
        }
    }
}

/** Compact pill toggle between flat account list and grouped by-type cards. */
@Composable
private fun AccountViewToggle(byType: Boolean, onSelect: (Boolean) -> Unit) {
    val colors = WalletTheme.colors
    val label = stringResource(R.string.feature_wallet_accounts_view)
    val choices = listOf(
        false to stringResource(R.string.feature_wallet_all),
        true to stringResource(R.string.feature_wallet_view_by_type),
    )
    Row(
        Modifier
            .clip(CircleShape)
            .background(colors.sunken)
            .padding(2.dp)
            .selectableGroup()
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        choices.forEach { (value, text) ->
            val selected = byType == value
            Box(
                Modifier
                    .clip(CircleShape)
                    .then(if (selected) Modifier.background(colors.raised, CircleShape) else Modifier)
                    .selectable(selected = selected, role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) colors.text else colors.muted,
                    maxLines = 1,
                )
            }
        }
    }
}

/** What's still to be paid, of which Home shows the next three. */
private val Upcoming.next: List<UpcomingItem> get() = items.filter { it.status != UpcomingStatus.Paid }.take(3)

/** The next payments, and a warning when an account won't cover them. */
@Composable
private fun ComingUp(upcoming: Upcoming, wallet: Wallet, format: MoneyFormat, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val colors = WalletTheme.colors
    val type = MaterialTheme.typography
    Column(modifier) {
        SectionHeader(stringResource(R.string.feature_wallet_coming_up_title)) {
            HeaderLink(stringResource(R.string.feature_wallet_all), onClick = onOpen, description = stringResource(R.string.feature_wallet_all_upcoming))
        }
        WalletPanel(Modifier.fillMaxWidth()) {
            if (upcoming.soon.short) {
                WalletListItem(
                    headline = {
                        Text(
                            stringResource(
                                R.string.feature_wallet_upcoming_short,
                                wallet.account(upcoming.soon.shortAccountId)?.name ?: stringResource(R.string.feature_wallet_an_account),
                            ),
                            style = type.titleSmall,
                            color = colors.attention,
                        )
                    },
                    Modifier.clickable(onClick = onOpen),
                    leading = { IconTile(WalletIcons.warning, colors.attention) },
                )
            }
            upcoming.next.forEachIndexed { i, item ->
                if (i > 0 || upcoming.soon.short) RowDivider(start = IconRowInset)
                val income = item.kind == UpcomingKind.Income
                WalletListItem(
                    headline = { Text(item.name, style = type.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    Modifier.clickable(onClick = onOpen),
                    leading = { if (item.kind == UpcomingKind.Transfer) TransferIcon() else CategoryIcon(wallet.category(item.categoryId)) },
                    supporting = { Text(format.date(item.dueDate, "MMMd"), color = if (item.status == UpcomingStatus.Late) colors.danger else colors.muted) },
                    trailing = {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(format.money(item.amount, signed = income), style = type.titleSmall, color = if (income) colors.positive else colors.text, maxLines = 1)
                            wallet.account(item.accountId)?.let { Text(it.name, style = type.bodySmall, color = colors.muted, maxLines = 1) }
                        }
                    },
                )
            }
        }
    }
}

/** A newer build: Play's store listing has what's new, so the card only says which version. */
@Composable
private fun UpdateCard(versionName: String, onInstall: () -> Unit, onLater: () -> Unit) {
    WalletPanel(Modifier.fillMaxWidth()) {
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
    WalletPanel(Modifier.fillMaxWidth()) {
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

/** A reminder to open the link we emailed, with a way to send it again. */
@Composable
private fun ConfirmEmailCard(email: String, state: Confirmation, onResend: () -> Unit) {
    WalletPanel(Modifier.fillMaxWidth()) {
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

@Preview
@Composable
private fun WalletScreenPreview() {
    WalletTheme {
        WalletScreen(
            state = WalletUiState.Unavailable,
            navigation = object : WalletNavigation {
                override fun openPage(path: String) {}
                override fun openRecord(record: Transaction) {}
                override fun addRecord() {}
                override fun openPayday() {}
                override fun openMonthEnd() {}
            },
            onRefresh = {},
            onUpdateLater = {},
        )
    }
}
