package com.rudnam.wallet.feature.insights

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.EmptyState
import com.rudnam.wallet.core.designsystem.component.FieldLabel
import com.rudnam.wallet.core.designsystem.component.FilterChip
import com.rudnam.wallet.core.designsystem.component.FormField
import com.rudnam.wallet.core.designsystem.component.HeaderLink
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.PageLoading
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.QuietButton
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.Segmented
import com.rudnam.wallet.core.designsystem.component.SelectField
import com.rudnam.wallet.core.designsystem.component.ShowMessages
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.WalletSheet
import com.rudnam.wallet.core.designsystem.component.WalletTopBar
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Recurring
import com.rudnam.wallet.core.model.RecurringKind
import com.rudnam.wallet.core.model.UpcomingItem
import com.rudnam.wallet.core.model.UpcomingKind
import com.rudnam.wallet.core.model.UpcomingStatus
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.AmountField
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.CategoryPickerExtra
import com.rudnam.wallet.core.ui.CategoryPickerSheet
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.TransferIcon
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
internal fun RecurringDestination(of: Repeating?, navigation: InsightsNavigation, snackbar: SnackbarHostState, viewModel: RecurringViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    val oneOff by viewModel.oneOff.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val haptics = rememberHaptics()

    ShowMessages(viewModel.messages, viewModel::messageShown) { message ->
        val text = when (message) {
            RecurringMessage.Offline -> resources.getString(R.string.feature_insights_recurring_offline).also { haptics.error() }
            is RecurringMessage.Deleted -> resources.getString(R.string.feature_insights_deleted, message.name)
            is RecurringMessage.Added -> resources.getQuantityString(R.plurals.feature_insights_recurring_added, message.count, message.count).also { haptics.success() }
        }
        snackbar.showSnackbar(text)
    }

    RecurringScreen(of, state, editor, viewModel, navigation, oneOff, viewModel)
}

/**
 * Two pages: what's coming up ([of] null), everything expected by date (one-offs such as a card's
 * bill, and each recurring payment's next) with the account's balance after it; and the recurring
 * payments of one kind, with those found in the records to add.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecurringScreen(
    of: Repeating?,
    state: RecurringUiState,
    editor: RecurringEditor?,
    actions: RecurringActions,
    navigation: InsightsNavigation,
    oneOff: OneOffEditor? = null,
    upcomingActions: UpcomingActions? = null,
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val ready = state as? RecurringUiState.Ready
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = TopAppBarDefaults.windowInsets,
        topBar = {
            WalletTopBar(
                title = { Text(stringResource(of?.heading ?: R.string.feature_insights_coming_up)) },
                onBack = navigation::back,
                actions = {
                    if (of == null) TopBarIconButton(WalletIcons.plus, stringResource(R.string.feature_insights_add_payment), actions::create)
                    else TopBarIconButton(WalletIcons.plus, stringResource(DesignSystemR.string.designsystem_add), { actions.createRepeating(of) })
                },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        AnimatedContent(
            targetState = ready,
            contentKey = { r -> r != null && ((if (of == null) r.upcoming else r.overview) != null || r.problem != null) },
            transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
            modifier = Modifier.fillMaxSize().padding(padding),
            label = "recurring-loading",
        ) { r ->
            val known = r != null && (if (of == null) r.upcoming else r.overview) != null
            if (r == null || (!known && r.problem == null)) {
                PageLoading(Modifier.fillMaxSize())
            } else {
                val format = rememberMoneyFormat(r.wallet.settings)
                PullToRefreshBox(isRefreshing = r.refreshing, onRefresh = actions::refresh, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(28.dp),
                    ) {
                        r.problem?.let { problem -> item(key = "problem") { Box(Modifier.animateItem()) { Problem(problem, hasFigures = known) } } }
                        if (of == null) {
                            val items = r.upcoming?.items ?: return@LazyColumn
                            item(key = "coming-up") {
                                Box(Modifier.animateItem()) {
                                    if (items.isEmpty()) Nothing(stringResource(R.string.feature_insights_nothing_coming))
                                    else ComingUp(items, r.wallet, r.today, format) { upcomingActions?.open(it) }
                                }
                            }
                            return@LazyColumn
                        }
                        val group = r.overview?.group(of) ?: return@LazyColumn
                        if (group.active.isNotEmpty()) {
                            item(key = "total") { Total(group, format, Modifier.animateItem()) }
                            item(key = "active") { Box(Modifier.animateItem()) { Group(group.active, r, format, actions) } }
                        } else if (group.found.isEmpty()) {
                            item(key = "none") { Box(Modifier.animateItem()) { Nothing(stringResource(R.string.feature_insights_none_yet)) } }
                        }
                        if (group.found.isNotEmpty()) item(key = "found") { Box(Modifier.animateItem()) { Found(group, r.wallet, format, actions) } }
                        if (group.stopped.isNotEmpty()) {
                            item(key = "stopped") {
                                Column(Modifier.animateItem()) {
                                    SectionHeader(stringResource(R.string.feature_insights_stopped))
                                    Group(group.stopped, r, format, actions)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // What's added from what's coming up can come once or repeat; a kind's own page says which.
    if (ready != null && editor != null) RecurringSheet(ready.wallet, editor, actions, upcomingActions.takeIf { of == null })
    if (ready != null && oneOff != null && upcomingActions != null) OneOffSheet(ready.wallet, oneOff, upcomingActions)
}

@Composable
private fun Nothing(text: String) = WalletPanel(Modifier.fillMaxWidth()) { EmptyState(text) }

/** What the active ones come to, in a month and in a year. */
@Composable
private fun Total(group: RecurringGroup, format: MoneyFormat, modifier: Modifier = Modifier) {
    val muted = WalletTheme.colors.muted
    val type = MaterialTheme.typography
    Column(modifier.padding(horizontal = 4.dp)) {
        Text(stringResource(R.string.feature_insights_every_month), style = type.bodyMedium, color = muted)
        RollingAmount(group.monthly, format::money, type.displayMedium.bigFigures(), name = "recurring-${group.of.key}")
        Text(stringResource(R.string.feature_insights_a_year, format.money(group.yearly)), style = type.bodyMedium.figures(), color = muted)
    }
}

/** Everything due, by date: when, from which account, and what that account has left after it. */
@Composable
private fun ComingUp(items: List<UpcomingItem>, wallet: Wallet, today: LocalDate, format: MoneyFormat, onOpen: (UpcomingItem) -> Unit) {
    val colors = WalletTheme.colors
    // The next two weeks (and anything late); the rest on asking, since the
    // recurring ones are listed again below. At least the next three.
    var all by rememberSaveable { mutableStateOf(false) }
    val near = items.filter { !it.dueDate.isAfter(today.plusDays(14)) || it.status == UpcomingStatus.Late }
    val shown = if (all) items else if (near.size >= 3) near else items.take(3)
    Column(Modifier.animateContentSize(WalletMotion.piece()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        WalletPanel(Modifier.fillMaxWidth()) {
            shown.forEachIndexed { i, it ->
                if (i > 0) RowDivider(start = IconRowInset)
                val edit = stringResource(R.string.feature_insights_edit_named, it.name)
                val day = format.date(it.dueDate, "MMMd")
                val whenText = when (it.status) {
                    UpcomingStatus.Paid -> stringResource(R.string.feature_insights_paid_was_due, day)
                    UpcomingStatus.Late -> stringResource(R.string.feature_insights_was_due, day)
                    UpcomingStatus.Due -> day
                }
                val from = wallet.account(it.accountId)?.name
                val to = wallet.account(it.toAccountId)?.name
                val balance = if (it.status != UpcomingStatus.Paid) it.balanceAfter else null
                // The route on its own line; what's left goes under the amount.
                val accountLine = when {
                    from == null || it.status == UpcomingStatus.Paid -> null
                    it.short -> stringResource(R.string.feature_insights_would_be_short, from)
                    to != null -> "$from → $to"
                    else -> from
                }
                WalletListItem(
                    modifier = Modifier.clickable(role = Role.Button, onClickLabel = edit) { onOpen(it) },
                    leading = {
                        if (it.kind == UpcomingKind.Transfer) {
                            TransferIcon()
                        } else {
                            CategoryIcon(wallet.category(it.categoryId))
                        }
                    },
                    headline = { Text(it.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supporting = {
                        Column {
                            Text(whenText, color = if (it.status == UpcomingStatus.Late) colors.danger else colors.muted)
                            accountLine?.let { line -> Text(line, color = if (it.short) colors.danger else colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    },
                    trailing = {
                        val sign = if (it.kind == UpcomingKind.Income) "+" else ""
                        val approx = if (!it.oneOff && it.kind == UpcomingKind.Expense) "≈ " else ""
                        Column(horizontalAlignment = Alignment.End) {
                            Text(approx + sign + format.money(it.amount), style = MaterialTheme.typography.titleSmall.figures(), color = if (it.kind == UpcomingKind.Income) colors.positive else colors.text, maxLines = 1)
                            balance?.let { b ->
                                Text(
                                    stringResource(R.string.feature_insights_left_after, format.money(b)),
                                    style = MaterialTheme.typography.bodySmall.figures(),
                                    color = if (it.short) colors.danger else colors.muted,
                                    maxLines = 1,
                                )
                            }
                        }
                    },
                )
            }
        }
        if (items.size > 3 && (all || shown.size < items.size)) {
            QuietButton(onClick = { all = !all }) { Text(if (all) stringResource(R.string.feature_insights_show_less) else stringResource(R.string.feature_insights_show_all, items.size)) }
        }
    }
}

/** Once or repeating, while adding: a one-off's sheet or a recurring payment's. */
@Composable
private fun RepeatsChoice(repeats: Boolean, onChange: (Boolean) -> Unit) {
    val colors = WalletTheme.colors
    val options = listOf(false to R.string.feature_insights_once, true to R.string.feature_insights_repeats)
    Segmented(options.map { (value, label) -> value to stringResource(label) }, repeats, onChange, stringResource(R.string.feature_insights_repeats))
}

/** Adding or changing a one-off: a card's bill (a transfer from the bank to the card), a payment, or income. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OneOffSheet(wallet: Wallet, editor: OneOffEditor, actions: UpcomingActions) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val format = rememberMoneyFormat(wallet.settings)
    val colors = WalletTheme.colors
    WalletSheet(onDismissRequest = actions::closeOneOff, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(if (editor.id == null) R.string.feature_insights_new_upcoming else R.string.feature_insights_edit_upcoming),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            if (editor.id == null) RepeatsChoice(repeats = false, onChange = actions::setRepeats)

            val kinds = listOf(
                UpcomingKind.Transfer to R.string.feature_insights_bill_or_transfer,
                UpcomingKind.Expense to R.string.feature_insights_payment,
                UpcomingKind.Income to R.string.feature_insights_income,
            )
            Segmented(kinds.map { (kind, label) -> kind to stringResource(label) }, editor.kind, actions::setOneOffKind, stringResource(R.string.feature_insights_kind))

            AmountField(
                value = editor.amount,
                onValueChange = actions::setOneOffAmount,
                label = stringResource(R.string.feature_insights_amount, wallet.settings.currency),
                settings = wallet.settings,
                problem = if (editor.invalidAmount) stringResource(R.string.feature_insights_enter_amount) else null,
                imeAction = ImeAction.Done,
            )

            var picking by rememberSaveable { mutableStateOf(false) }
            Box {
                FormField(
                    value = format.date(editor.dueDate),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.feature_insights_due)) },
                    trailingIcon = { LineIcon(WalletIcons.calendar, contentDescription = null, size = 18.dp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(Modifier.matchParentSize().clickable(role = Role.Button) { picking = true })
            }
            if (picking) DuePicker(editor.dueDate, onDismiss = { picking = false }, onPick = { picking = false; actions.setOneOffDate(it) })

            ChooseAccount(
                wallet,
                stringResource(if (editor.kind == UpcomingKind.Income) R.string.feature_insights_into else R.string.feature_insights_from),
                editor.accountId,
                exclude = null,
                isError = editor.invalidAccount && editor.accountId == null,
                onChoose = actions::setOneOffFrom,
            )
            if (editor.kind == UpcomingKind.Transfer) {
                ChooseAccount(
                    wallet,
                    stringResource(R.string.feature_insights_to),
                    editor.toAccountId,
                    exclude = editor.accountId,
                    isError = editor.invalidAccount && editor.toAccountId == null,
                    onChoose = actions::setOneOffTo,
                )
            }

            FormField(
                value = editor.name,
                onValueChange = actions::setOneOffName,
                label = { Text(stringResource(R.string.feature_insights_name)) },
                placeholder = if (editor.kind == UpcomingKind.Transfer) {
                    { Text(wallet.account(editor.toAccountId)?.name.orEmpty()) }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (editor.kind != UpcomingKind.Transfer) {
                var choosing by rememberSaveable { mutableStateOf(false) }
                val chosen = wallet.category(editor.categoryId)
                val none = stringResource(R.string.feature_insights_no_category)
                Box {
                    FormField(
                        value = wallet.categoryPath(chosen?.id) ?: none,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.feature_insights_category)) },
                        leadingIcon = chosen?.let { { CategoryIcon(it, Modifier.size(28.dp)) } },
                        trailingIcon = { LineIcon(WalletIcons.expand, contentDescription = null, size = 18.dp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(Modifier.matchParentSize().clickable(role = Role.Button) { choosing = true })
                }
                if (choosing) {
                    CategoryPickerSheet(
                        wallet = wallet,
                        kind = if (editor.kind == UpcomingKind.Income) com.rudnam.wallet.core.model.CategoryKind.Income else com.rudnam.wallet.core.model.CategoryKind.Expense,
                        selectedId = chosen?.id,
                        onPick = { actions.setOneOffCategory(it.id) },
                        onDismiss = { choosing = false },
                        title = stringResource(R.string.feature_insights_category),
                        extras = listOf(CategoryPickerExtra(none, chosen == null) { actions.setOneOffCategory(null) }),
                    )
                }
            }

            FormField(
                value = editor.note,
                onValueChange = actions::setOneOffNote,
                label = { Text(stringResource(R.string.feature_insights_note)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (editor.paid) Text(stringResource(R.string.feature_insights_paid_record_found), style = MaterialTheme.typography.bodySmall, color = colors.muted)
            editor.refused?.let { Text(serverText(it), color = colors.danger, style = MaterialTheme.typography.bodySmall) }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (editor.id != null) {
                    QuietButton(onClick = { actions.askDeleteOneOff(true) }, enabled = !editor.busy) {
                        Text(stringResource(DesignSystemR.string.designsystem_delete), color = colors.danger)
                    }
                }
                Box(Modifier.weight(1f))
                Button(
                    onClick = actions::saveOneOff,
                    enabled = !editor.busy,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(if (editor.id == null) DesignSystemR.string.designsystem_add else DesignSystemR.string.designsystem_save),
                            Modifier.alpha(if (editor.busy) 0f else 1f),
                        )
                        if (editor.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.onAction)
                    }
                }
            }
        }
    }
    if (editor.confirmingDelete) {
        AlertDialog(
            onDismissRequest = { actions.askDeleteOneOff(false) },
            text = { Text(stringResource(R.string.feature_insights_delete_recurring_question, editor.name)) },
            confirmButton = { TextButton(onClick = actions::deleteOneOff) { Text(stringResource(DesignSystemR.string.designsystem_delete), color = colors.danger) } },
            dismissButton = { TextButton(onClick = { actions.askDeleteOneOff(false) }) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
        )
    }
}

/** One of the accounts, for a one-off's from or to. */
@Composable
private fun ChooseAccount(wallet: Wallet, label: String, accountId: Long?, exclude: Long?, isError: Boolean, onChoose: (Long) -> Unit) =
    SelectField(wallet.account(accountId)?.name ?: stringResource(R.string.feature_insights_choose_account), label, isError = isError) { close ->
        for (a in wallet.activeAccounts.filter { it.id != exclude }) {
            DropdownMenuItem(text = { Text(a.name) }, onClick = { close(); onChoose(a.id) })
        }
    }

@Composable
private fun kindName(kind: RecurringKind) = stringResource(
    when (kind) {
        RecurringKind.Subscription -> R.string.feature_insights_subscription
        RecurringKind.Bill -> R.string.feature_insights_bill
        RecurringKind.Income -> R.string.feature_insights_income
    },
)

@Composable
private fun everyName(months: Int) = when (months) {
    1 -> stringResource(R.string.feature_insights_every_month)
    12 -> stringResource(R.string.feature_insights_every_year)
    else -> stringResource(R.string.feature_insights_every_months, months)
}

/** "a month", "every 3 months", "a year": under an amount. */
@Composable
internal fun perName(months: Int) = when (months) {
    1 -> stringResource(R.string.feature_insights_per_month)
    12 -> stringResource(R.string.feature_insights_per_year)
    else -> stringResource(R.string.feature_insights_per_months, months)
}

/** Recurring payments found in the records: each to add with a tap, or to say it isn't one. */
@Composable
private fun Found(group: RecurringGroup, wallet: Wallet, format: MoneyFormat, actions: RecurringActions) {
    val type = MaterialTheme.typography
    Column {
        SectionHeader(stringResource(R.string.feature_insights_found)) {
            if (group.found.size > 1) HeaderLink(stringResource(R.string.feature_insights_add_all), onClick = { actions.addAll(group.found) })
        }
        WalletPanel(Modifier.fillMaxWidth().animateContentSize(WalletMotion.piece())) {
            group.found.forEachIndexed { i, s ->
                if (i > 0) RowDivider(start = IconRowInset)
                val review = stringResource(R.string.feature_insights_review_named, s.input.name)
                WalletListItem(
                    modifier = Modifier.clickable(role = Role.Button, onClickLabel = review) { actions.review(s) },
                    leading = { if (s.input.toAccountId != null) TransferIcon() else CategoryIcon(wallet.category(s.input.categoryId)) },
                    headline = { Text(s.input.name, style = type.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supporting = { Text(pluralStringResource(R.plurals.feature_insights_payments, s.payments.size, s.payments.size)) },
                    trailing = { AmountEvery(format.money(s.input.amount), s.input.months) },
                )
                Row(Modifier.padding(start = IconRowInset, end = PageMargin, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val add = stringResource(R.string.feature_insights_add_named, s.input.name)
                    val room = PaddingValues(horizontal = 16.dp)
                    Button(onClick = { actions.add(s) }, modifier = Modifier.height(38.dp).semantics { contentDescription = add }, contentPadding = room) { Text(stringResource(DesignSystemR.string.designsystem_add)) }
                    QuietButton(onClick = { actions.dismiss(s) }, modifier = Modifier.height(38.dp), contentPadding = room) {
                        Text(stringResource(if (group.of == Repeating.Subscriptions) R.string.feature_insights_not_subscription else R.string.feature_insights_not_recurring), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** An amount, and under it how often it comes. */
@Composable
private fun AmountEvery(amount: String, months: Int) {
    Column(horizontalAlignment = Alignment.End) {
        Text(amount, style = MaterialTheme.typography.titleSmall.figures(), maxLines = 1)
        Text(perName(months), style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted, maxLines = 1)
    }
}

/** Recurring payments, each with when it's next due. */
@Composable
private fun Group(items: List<Recurring>, state: RecurringUiState.Ready, format: MoneyFormat, actions: RecurringActions) {
    WalletPanel(Modifier.fillMaxWidth()) {
        items.forEachIndexed { i, r ->
            if (i > 0) RowDivider(start = IconRowInset)
            RecurringRow(r, state, format) { actions.edit(r) }
        }
    }
}

@Composable
private fun RecurringRow(r: Recurring, state: RecurringUiState.Ready, format: MoneyFormat, onClick: () -> Unit) {
    val colors = WalletTheme.colors
    val edit = stringResource(R.string.feature_insights_edit_named, r.name)
    val line = status(r, format)
    WalletListItem(
        modifier = Modifier.clickable(role = Role.Button, onClickLabel = edit, onClick = onClick),
        leading = { if (r.transfer) TransferIcon() else CategoryIcon(state.wallet.category(r.input.categoryId)) },
        headline = { Text(r.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = if (line.isEmpty()) null else {
            { Text(line, color = if (r.active && r.late) colors.danger else colors.muted) }
        },
        trailing = {
            val approx = if (r.kind == RecurringKind.Bill && !r.transfer && r.payments.size > 1) "≈ " else ""
            AmountEvery(approx + format.money(r.estimate), r.input.months)
        },
    )
}

/** When it's next due, or was last paid. */
@Composable
private fun status(r: Recurring, format: MoneyFormat): String {
    val day = { d: LocalDate -> format.date(d, "MMMd") }
    val last = r.lastPaid
    val next = r.nextDue
    return when {
        !r.active -> last?.let { stringResource(R.string.feature_insights_last_paid, day(it.date)) } ?: stringResource(R.string.feature_insights_stopped)
        next == null -> ""
        r.late -> stringResource(R.string.feature_insights_was_due, day(next))
        else -> stringResource(R.string.feature_insights_next, day(next))
    }
}

/** Adding or changing a recurring payment; one being changed can be stopped or deleted. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RecurringSheet(wallet: Wallet, editor: RecurringEditor, actions: RecurringActions, upcomingActions: UpcomingActions?) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val format = rememberMoneyFormat(wallet.settings)
    val colors = WalletTheme.colors
    WalletSheet(onDismissRequest = actions::close, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(if (editor.id == null) R.string.feature_insights_new_recurring else R.string.feature_insights_edit_recurring),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            // Adding from scratch: it can still be a one-off.
            if (editor.id == null && editor.suggestion == null && upcomingActions != null) RepeatsChoice(repeats = true, onChange = upcomingActions::setRepeats)

            // Null: a transfer into an account of the user's own.
            val kinds = RecurringKind.entries + null
            Segmented(
                kinds.map { kind -> kind to (kind?.let { kindName(it) } ?: stringResource(R.string.feature_insights_transfer)) },
                editor.kind.takeUnless { editor.transfer },
                { kind -> if (kind == null) actions.setTransfer() else actions.setKind(kind) },
                stringResource(R.string.feature_insights_kind),
            )

            FormField(
                value = editor.name,
                onValueChange = actions::setName,
                label = { Text(stringResource(R.string.feature_insights_name)) },
                placeholder = if (editor.transfer) wallet.account(editor.toAccountId)?.let { { Text(it.name) } } else null,
                singleLine = true,
                isError = editor.invalidName,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            AmountField(
                value = editor.amount,
                onValueChange = actions::setAmount,
                label = stringResource(if (editor.kind == RecurringKind.Bill && !editor.transfer) R.string.feature_insights_about_how_much else R.string.feature_insights_amount, wallet.settings.currency),
                settings = wallet.settings,
                problem = if (editor.invalidAmount) stringResource(R.string.feature_insights_enter_amount) else null,
                imeAction = ImeAction.Done,
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FieldLabel(stringResource(R.string.feature_insights_how_often))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in recurringMonths) {
                        FilterChip(selected = editor.months == m, onClick = { actions.setMonths(m) }, label = { Text(everyName(m)) })
                    }
                }
            }

            // When it's next due: Material's date picker.
            var picking by rememberSaveable { mutableStateOf(false) }
            Box {
                FormField(
                    value = format.date(editor.startDate),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.feature_insights_next_due)) },
                    trailingIcon = { LineIcon(WalletIcons.calendar, contentDescription = null, size = 18.dp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(Modifier.matchParentSize().clickable(role = Role.Button) { picking = true })
            }
            if (picking) DuePicker(editor.startDate, onDismiss = { picking = false }, onPick = { picking = false; actions.setStartDate(it) })

            if (editor.transfer) {
                AccountField(wallet, editor.accountId, actions::setAccount, stringResource(R.string.feature_insights_from))
                ChooseAccount(wallet, stringResource(R.string.feature_insights_to), editor.toAccountId, exclude = editor.accountId, isError = editor.invalidAccounts, onChoose = actions::setToAccount)
            } else {
                // The category, of the kind's kind: none is a choice.
                var choosing by rememberSaveable { mutableStateOf(false) }
                val chosen = wallet.category(editor.categoryId)
                val none = stringResource(R.string.feature_insights_no_category)
                Box {
                    FormField(
                        value = wallet.categoryPath(chosen?.id) ?: none,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.feature_insights_category)) },
                        leadingIcon = chosen?.let { { CategoryIcon(it, Modifier.size(28.dp)) } },
                        trailingIcon = { LineIcon(WalletIcons.expand, contentDescription = null, size = 18.dp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(Modifier.matchParentSize().clickable(role = Role.Button) { choosing = true })
                }
                if (choosing) {
                    CategoryPickerSheet(
                        wallet = wallet,
                        kind = editor.kind.recordKind,
                        selectedId = chosen?.id,
                        onPick = { actions.setCategory(it.id) },
                        onDismiss = { choosing = false },
                        title = stringResource(R.string.feature_insights_category),
                        extras = listOf(CategoryPickerExtra(none, chosen == null) { actions.setCategory(null) }),
                    )
                }

                AccountField(wallet, editor.accountId, actions::setAccount)

                FormField(
                    value = editor.matches,
                    onValueChange = actions::setMatches,
                    label = { Text(stringResource(R.string.feature_insights_matches)) },
                    placeholder = { Text(editor.name) },
                    supportingText = { Text(stringResource(R.string.feature_insights_matches_detail)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (editor.id != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.feature_insights_stopped_detail), Modifier.weight(1f))
                    Switch(checked = !editor.active, onCheckedChange = { actions.setActive(!it) })
                }
            }

            if (editor.payments.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader(stringResource(R.string.feature_insights_its_records))
                    for (p in editor.payments) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(format.date(p.date, "MMMd"), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                            Text(p.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(format.money(p.amount), style = MaterialTheme.typography.bodySmall.figures())
                        }
                    }
                }
            }

            editor.refused?.let { Text(serverText(it), color = colors.danger, style = MaterialTheme.typography.bodySmall) }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (editor.id != null) {
                    QuietButton(onClick = { actions.askDelete(true) }, enabled = !editor.busy) {
                        Text(stringResource(DesignSystemR.string.designsystem_delete), color = colors.danger)
                    }
                }
                Box(Modifier.weight(1f))
                Button(
                    onClick = actions::save,
                    enabled = !editor.busy,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(if (editor.id == null) DesignSystemR.string.designsystem_add else DesignSystemR.string.designsystem_save),
                            Modifier.alpha(if (editor.busy) 0f else 1f),
                        )
                        if (editor.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.onAction)
                    }
                }
            }
        }
    }
    if (editor.confirmingDelete) {
        AlertDialog(
            onDismissRequest = { actions.askDelete(false) },
            text = { Text(stringResource(R.string.feature_insights_delete_recurring_question, editor.name)) },
            confirmButton = { TextButton(onClick = actions::delete) { Text(stringResource(DesignSystemR.string.designsystem_delete), color = colors.danger) } },
            dismissButton = { TextButton(onClick = { actions.askDelete(false) }) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
        )
    }
}

/** Which account it's paid from: any, or one of them. */
@Composable
private fun AccountField(wallet: Wallet, accountId: Long?, onChoose: (Long?) -> Unit, label: String = stringResource(R.string.feature_insights_account)) {
    val any = stringResource(R.string.feature_insights_any_account)
    SelectField(wallet.account(accountId)?.name ?: any, label) { close ->
        DropdownMenuItem(text = { Text(any) }, onClick = { close(); onChoose(null) })
        for (a in wallet.activeAccounts) {
            DropdownMenuItem(text = { Text(a.name) }, onClick = { close(); onChoose(a.id) })
        }
    }
}

/** Choosing the day it's next due; the picker works in UTC days. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DuePicker(date: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } }) {
                Text(stringResource(R.string.feature_insights_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
    ) { DatePicker(state) }
}
