package com.rudnam.wallet.feature.insights

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.EmptyState
import com.rudnam.wallet.core.designsystem.component.HeaderLink
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.PageLoading
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.PeriodArrows
import com.rudnam.wallet.core.designsystem.component.PeriodBar
import com.rudnam.wallet.core.designsystem.component.PeriodBars
import com.rudnam.wallet.core.designsystem.component.Periods
import com.rudnam.wallet.core.designsystem.component.ProblemMessage
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.ShareLine
import com.rudnam.wallet.core.designsystem.component.ShowMessages
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.WalletTopBar
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.component.stepTransform
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.RecordFilter
import com.rudnam.wallet.core.model.RecurringOverview
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.R as UiR
import com.rudnam.wallet.core.ui.categoryColor
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/** Where Insights' taps lead. */
interface InsightsNavigation {
    /** Activity, for one category's records in [month]; [categoryId] [RecordFilter.NO_CATEGORY] is "no category", null all of them. */
    fun openRecords(month: YearMonth, categoryId: Long?, accountId: Long?)

    /** Recurring payments of one kind. */
    fun openRecurring(of: Repeating)

    /** Everything due, by date. */
    fun openUpcoming()

    /** From the recurring payments, back to where they were opened. */
    fun back()
}

@Composable
internal fun InsightsDestination(
    navigation: InsightsNavigation,
    snackbar: SnackbarHostState,
    viewModel: InsightsViewModel = hiltViewModel(),
    budgets: BudgetsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val editor by budgets.editor.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val haptics = rememberHaptics()
    ShowMessages(budgets.messages, budgets::messageShown) { message ->
        val text = when (message) {
            BudgetsMessage.Offline -> resources.getString(R.string.feature_insights_budget_offline).also { haptics.error() }
            is BudgetsMessage.Deleted -> resources.getString(R.string.feature_insights_deleted, message.name)
        }
        snackbar.showSnackbar(text)
    }
    AnimatedContent(
        targetState = state,
        contentKey = { it is InsightsUiState.Ready },
        transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
        label = "insights-loading",
    ) { s ->
        when (s) {
            InsightsUiState.Loading -> PageLoading(Modifier.fillMaxSize())
            is InsightsUiState.Ready -> InsightsScreen(s, viewModel, editor, budgets, navigation, viewModel.openedForBudgets)
        }
    }
}

/**
 * Spending over a week, a month, a year or any range, beside the ones before; where the money went
 * and came from; in a month, its budgets; and what comes back every month (docs/design, "insights").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InsightsScreen(
    state: InsightsUiState.Ready,
    actions: InsightsActions,
    editor: BudgetEditor?,
    budgetsActions: BudgetsActions,
    navigation: InsightsNavigation,
    /** Opened to change the budgets: the page starts at them. */
    openedForBudgets: Boolean = false,
) {
    val format = rememberMoneyFormat(state.wallet.settings)
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    var picking by rememberSaveable { mutableStateOf(false) }
    var changingBudgets by rememberSaveable { mutableStateOf(openedForBudgets) }
    var toBudgets by rememberSaveable { mutableStateOf(openedForBudgets) }
    // While a period not seen before is on its way, the last one's figures stay, faded.
    var shown by remember { mutableStateOf(state) }
    if (state.stats != null || state.problem != null) shown = state
    val waiting by animateFloatAsState(if (shown === state) 1f else 0.5f, WalletMotion.fadeIn(), label = "insights-waiting")
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = TopAppBarDefaults.windowInsets,
        topBar = {
            WalletTopBar(
                title = { Text(stringResource(R.string.feature_insights_title)) },
                actions = { AccountChoice(state.wallet, state.accountId, actions::setAccount) },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = actions::refresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PageMargin).padding(top = 4.dp, bottom = 32.dp)) {
                Periods(
                    choices = listOf(
                        Span.Week to stringResource(R.string.feature_insights_week),
                        Span.Month to stringResource(R.string.feature_insights_month),
                        Span.Year to stringResource(R.string.feature_insights_year),
                        Span.Range to stringResource(R.string.feature_insights_range),
                    ),
                    selected = state.period.span,
                    onSelect = { span ->
                        if (span == Span.Range && state.period.span != Span.Range) picking = true
                        actions.setSpan(span)
                    },
                    description = stringResource(R.string.feature_insights_period),
                )
                Problems(state.problem, hasFigures = state.stats != null)
                SpentCard(state, shown, format, actions, Modifier.padding(top = 16.dp), Modifier.graphicsLayer { alpha = waiting }) { picking = true }
                val budgets = remember { BringIntoViewRequester() }
                AnimatedVisibility(
                    visible = shown.budgets != null,
                    modifier = Modifier.bringIntoViewRequester(budgets),
                    enter = expandVertically(WalletMotion.piece()) + fadeIn(WalletMotion.fadeIn()),
                    exit = shrinkVertically(WalletMotion.piece()) + fadeOut(WalletMotion.fadeOut()),
                ) {
                    // On their way out, they still show what they did.
                    val last = remember { arrayOf(shown) }
                    if (shown.budgets != null) last[0] = shown
                    last[0].budgets?.let {
                        BudgetsSection(last[0], it, changingBudgets, { on -> changingBudgets = on }, format, budgetsActions, navigation, Modifier.padding(top = SectionSpace).graphicsLayer { alpha = waiting })
                    }
                }
                if (toBudgets && shown.budgets != null) {
                    LaunchedEffect(Unit) {
                        budgets.bringIntoView()
                        toBudgets = false
                    }
                }
                // Stepping to the period before or after, only the breakdown under "Where it went" moves aside.
                if (shown.stats != null) {
                    Column(Modifier.padding(top = SectionSpace)) {
                        SectionHeader(stringResource(R.string.feature_insights_where_it_went))
                        AnimatedContent(
                            targetState = shown,
                            contentKey = { it.period to it.accountId },
                            transitionSpec = {
                                val side = if (initialState.period.span == targetState.period.span && initialState.accountId == targetState.accountId) {
                                    targetState.period.from.compareTo(initialState.period.from)
                                } else {
                                    0
                                }
                                stepTransform(side)
                            },
                            modifier = Modifier.graphicsLayer { alpha = waiting },
                            label = "insights-period",
                        ) { page -> if (page.stats != null) WhereItWent(page, format, navigation) }
                    }
                }
                state.recurring?.let { EveryMonth(it, format, navigation, Modifier.padding(top = SectionSpace)) }
            }
            if (picking) RangePicker(state.period, onDismiss = { picking = false }, onPick = { a, b -> picking = false; actions.setRange(a, b) })
        }
    }
    if (editor != null) BudgetSheet(state.wallet, editor, budgetsActions)
}

/** The space over each section of the page. */
private val SectionSpace = 28.dp

/** Why the figures are old or missing, opening and closing its own room. */
@Composable
private fun Problems(problem: InsightsProblem?, hasFigures: Boolean) {
    // Fading out, it still says what it said.
    var last by remember { mutableStateOf(problem) }
    problem?.let { last = it }
    AnimatedVisibility(problem != null, enter = fadeIn(WalletMotion.fadeIn()) + expandVertically(), exit = fadeOut(WalletMotion.fadeOut()) + shrinkVertically()) {
        Box(Modifier.padding(top = 16.dp)) { last?.let { Problem(it, hasFigures) } }
    }
}

/**
 * What was spent, how that compares with the average of up to three periods before (each up to the
 * same point), and the periods around it as bars. It stays where it is from one period to the next:
 * the figure rolls on and the bars change colour. [shown] is what's known, [state] what's asked for.
 */
@Composable
private fun SpentCard(
    state: InsightsUiState.Ready,
    shown: InsightsUiState.Ready,
    format: MoneyFormat,
    actions: InsightsActions,
    modifier: Modifier,
    figures: Modifier,
    onPickRange: () -> Unit,
) {
    val colors = WalletTheme.colors
    val period = state.period
    WalletPanel(modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = PageMargin).padding(top = 8.dp, bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                val head = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                if (period.span == Span.Range) {
                    Row(
                        Modifier.weight(1f).clip(MaterialTheme.shapes.extraSmall).clickable(role = Role.Button, onClick = onPickRange),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(periodTitle(period, state.today, format), Modifier.weight(1f).semantics { heading() }, style = head, color = colors.spend, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        LineIcon(WalletIcons.calendar, contentDescription = null, tint = colors.muted, size = 20.dp)
                    }
                } else {
                    AnimatedContent(
                        targetState = period,
                        transitionSpec = { stepTransform(if (initialState.span == targetState.span) targetState.from.compareTo(initialState.from) else 0) },
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                        label = "insights-period-title",
                    ) { p ->
                        Text(
                            stringResource(R.string.feature_insights_spent_in, periodTitle(p, state.today, format)),
                            Modifier.fillMaxWidth().semantics { heading() },
                            style = head, color = colors.spend, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    PeriodArrows(
                        previous = stringResource(previousLabel(period.span)),
                        next = stringResource(nextLabel(period.span)),
                        onPrevious = { actions.step(-1) },
                        onNext = { actions.step(1) },
                        nextEnabled = !state.atLatest,
                    )
                }
            }
            Column(figures.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                val style = MaterialTheme.typography.displaySmall
                val s = shown.stats
                // Its room is kept while there's nothing to say yet, so nothing below moves.
                if (s != null) RollingAmount(s.spent, format::money, style, name = "insights") else Text("…", style = style, color = colors.muted)
                Text(verdict(shown, format), style = MaterialTheme.typography.bodySmall, color = if (shown.trend?.verdict == Verdict.Less) colors.positive else colors.muted)
            }
            if (state.around.isNotEmpty()) {
                val spent = state.spentAround ?: shown.spentAround.takeIf { shown.around == state.around }
                PeriodBars(
                    bars = state.around.mapIndexed { i, p ->
                        val amount = spent?.getOrNull(i) ?: 0
                        PeriodBar("${p.span.key}-${p.from}-${state.accountId ?: ""}", barLabel(p, format), amount, periodTitle(p, state.today, format) + ", " + format.money(amount))
                    },
                    chosen = state.around.indexOf(period),
                    onChoose = { actions.step(it - state.around.indexOf(period)) },
                    modifier = Modifier.padding(top = 18.dp),
                )
            }
        }
    }
}

@Composable
private fun verdict(state: InsightsUiState.Ready, format: MoneyFormat): String {
    val t = state.trend ?: return ""
    val byNow = state.ongoing
    val away = format.money(t.away)
    return when (t.verdict) {
        Verdict.Usual -> stringResource(if (byNow) R.string.feature_insights_usual_by_now else R.string.feature_insights_usual)
        Verdict.More -> stringResource(if (byNow) R.string.feature_insights_more_by_now else R.string.feature_insights_more, away)
        Verdict.Less -> stringResource(if (byNow) R.string.feature_insights_less_by_now else R.string.feature_insights_less, away)
    }
}

/** Whose records count: every account's, or the one picked. */
@Composable
private fun AccountChoice(wallet: Wallet, accountId: Long?, onChoose: (Long?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val chosen = wallet.account(accountId)
    val ink = if (chosen != null) WalletTheme.colors.text else WalletTheme.colors.muted
    Box {
        TextButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(
                chosen?.name ?: stringResource(R.string.feature_insights_all_accounts),
                Modifier.widthIn(max = 180.dp),
                style = MaterialTheme.typography.labelLarge,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LineIcon(WalletIcons.expand, contentDescription = null, Modifier.padding(start = 6.dp), tint = ink, size = 16.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (a in listOf(null) + wallet.activeAccounts) {
                DropdownMenuItem(
                    text = { Text(a?.name ?: stringResource(R.string.feature_insights_all_accounts)) },
                    onClick = {
                        open = false
                        onChoose(a?.id)
                    },
                    trailingIcon = if (a?.id == accountId) {
                        { LineIcon(WalletIcons.check, contentDescription = null, tint = WalletTheme.colors.action, size = 18.dp) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/** Choosing a range of days; the picker works in UTC days. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RangePicker(period: Period, onDismiss: () -> Unit, onPick: (LocalDate, LocalDate) -> Unit) {
    fun millis(d: LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun day(m: Long) = Instant.ofEpochMilli(m).atZone(ZoneOffset.UTC).toLocalDate()
    val state = rememberDateRangePickerState(initialSelectedStartDateMillis = millis(period.from), initialSelectedEndDateMillis = millis(period.last))
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            val start = state.selectedStartDateMillis
            TextButton(onClick = { start?.let { onPick(day(it), day(state.selectedEndDateMillis ?: it)) } }, enabled = start != null) {
                Text(stringResource(R.string.feature_insights_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignSystemR.string.designsystem_cancel)) } },
    ) {
        DateRangePicker(
            state,
            title = { Text(stringResource(R.string.feature_insights_choose_range), Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun Problem(problem: InsightsProblem, hasFigures: Boolean) {
    val text = when (problem) {
        InsightsProblem.Offline -> stringResource(if (hasFigures) R.string.feature_insights_offline else R.string.feature_insights_offline_nothing)
        is InsightsProblem.Failed -> problem.message.ifEmpty { null }?.let { serverText(it) } ?: stringResource(R.string.feature_insights_failed)
    }
    ProblemMessage(text)
}

/** Where a period's money went and came from. */
@Composable
private fun WhereItWent(state: InsightsUiState.Ready, format: MoneyFormat, navigation: InsightsNavigation) {
    Column {
        if (state.spending.isEmpty()) {
            WalletPanel(Modifier.fillMaxWidth()) { EmptyState(stringResource(R.string.feature_insights_no_spending)) }
        } else {
            Tally("spending", state.spending, state, format, navigation)
        }
        if (state.income.isNotEmpty()) {
            Column(Modifier.padding(top = SectionSpace)) {
                SectionHeader(stringResource(R.string.feature_insights_where_it_came_from))
                Tally("income", state.income, state, format, navigation)
            }
        }
    }
}

/** Categories and their amounts, each with a bar beside the largest. */
@Composable
private fun Tally(name: String, items: List<TallyItem>, state: InsightsUiState.Ready, format: MoneyFormat, navigation: InsightsNavigation) {
    // Records are listed a month at a time.
    val month = if (state.period.span == Span.Month) YearMonth.from(state.period.from) else null
    val colors = WalletTheme.colors
    val style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
    val subStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
    var expanded by rememberSaveable(name, state.period.from, state.period.to, state.accountId) { mutableStateOf(emptySet<Long>()) }
    val toggle: (Long) -> Unit = { id -> expanded = if (id in expanded) expanded - id else expanded + id }
    WalletPanel {
        items.forEachIndexed { i, item ->
            if (i > 0) RowDivider(start = IconRowInset)
            val category = state.wallet.category(item.categoryId)
            val categoryName = category?.name ?: stringResource(R.string.feature_insights_no_category)
            val hasSubs = item.categoryId != null && item.subs.isNotEmpty()
            val isOpen = hasSubs && item.categoryId in expanded
            val rotation by animateFloatAsState(if (isOpen) 180f else 0f, label = "tally-caret")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                WalletListItem(
                    modifier = Modifier.weight(1f).then(
                        when {
                            month != null -> Modifier.clickable { navigation.openRecords(month, item.categoryId ?: RecordFilter.NO_CATEGORY, state.accountId) }
                            hasSubs -> Modifier.clickable { toggle(item.categoryId) }
                            else -> Modifier
                        },
                    ),
                    leading = { CategoryIcon(category) },
                    headline = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(categoryName, Modifier.weight(1f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(format.money(item.amount), style = style, maxLines = 1)
                            }
                            ShareLine("$name-${item.categoryId}", item.amount.toFloat() / items.first().amount, categoryColor(category))
                        }
                    },
                    trailing = if (month == null && hasSubs) {
                        {
                            LineIcon(
                                WalletIcons.expand,
                                contentDescription = null,
                                Modifier.graphicsLayer { rotationZ = rotation },
                                tint = colors.muted,
                                size = 18.dp,
                            )
                        }
                    } else {
                        null
                    },
                )
                if (month != null && hasSubs) {
                    IconButton(
                        onClick = { toggle(item.categoryId) },
                        modifier = Modifier.padding(end = 6.dp).size(40.dp),
                    ) {
                        LineIcon(
                            WalletIcons.expand,
                            contentDescription = stringResource(
                                if (isOpen) R.string.feature_insights_hide_subcategories else R.string.feature_insights_show_subcategories,
                                categoryName,
                            ),
                            Modifier.graphicsLayer { rotationZ = rotation },
                            tint = colors.muted,
                            size = 18.dp,
                        )
                    }
                }
            }
            if (hasSubs) {
                AnimatedVisibility(
                    visible = isOpen,
                    enter = fadeIn(WalletMotion.fadeIn()) + expandVertically(),
                    exit = fadeOut(WalletMotion.fadeOut()) + shrinkVertically(),
                ) {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        for (sub in item.subs) {
                            val subCategory = state.wallet.category(sub.categoryId)
                            val subName = if (sub.general) {
                                stringResource(UiR.string.core_ui_general, subCategory?.name ?: categoryName)
                            } else {
                                subCategory?.name.orEmpty()
                            }
                            Row(
                                Modifier.fillMaxWidth()
                                    .then(
                                        if (month != null && !sub.general) {
                                            Modifier.clickable { navigation.openRecords(month, sub.categoryId, state.accountId) }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .semantics(mergeDescendants = true) {}
                                    .heightIn(min = 44.dp)
                                    .padding(start = IconRowInset, end = PageMargin, top = 6.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CategoryIcon(subCategory, Modifier.size(28.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(
                                            subName,
                                            Modifier.weight(1f),
                                            style = subStyle,
                                            color = if (sub.general) colors.muted else colors.text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(format.money(sub.amount), style = subStyle, maxLines = 1)
                                    }
                                    ShareLine(
                                        "$name-${sub.categoryId}-${sub.general}",
                                        sub.amount.toFloat() / item.amount,
                                        categoryColor(subCategory),
                                        Modifier.height(4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What comes back every month: how many of each kind, what they come to, and the way to each. */
@Composable
private fun EveryMonth(overview: RecurringOverview, format: MoneyFormat, navigation: InsightsNavigation, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    Column(modifier) {
        SectionHeader(stringResource(R.string.feature_insights_every_month)) {
            HeaderLink(stringResource(R.string.feature_insights_coming_up), onClick = navigation::openUpcoming)
        }
        WalletPanel {
            overview.groups.forEachIndexed { i, group ->
                if (i > 0) RowDivider()
                WalletListItem(
                    modifier = Modifier.clickable { navigation.openRecurring(group.of) },
                    headline = { Text(stringResource(group.of.heading), style = MaterialTheme.typography.titleSmall) },
                    supporting = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (group.active.isEmpty()) stringResource(R.string.feature_insights_none_yet) else stringResource(R.string.feature_insights_active, group.active.size))
                            if (group.found.isNotEmpty()) Text(stringResource(R.string.feature_insights_n_found, group.found.size), color = colors.attention)
                        }
                    },
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (group.active.isNotEmpty()) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(format.money(group.monthly), style = MaterialTheme.typography.titleSmall, color = if (group.of == Repeating.Income) colors.positive else colors.text)
                                    Text(perName(1), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                                }
                            }
                            LineIcon(WalletIcons.chevron, contentDescription = null, tint = colors.muted, size = 18.dp)
                        }
                    },
                )
            }
        }
    }
}

/** "November" (this year's months go by name alone), "2026", or the days it runs over. */
@Composable
private fun periodTitle(period: Period, today: LocalDate, format: MoneyFormat): String = when (period.span) {
    Span.Month -> format.date(period.from, if (period.from.year == today.year) "MMMM" else "yMMMM")
    Span.Year -> format.date(period.from, "y")
    else -> format.dateRange(period.from, period.last)
}

/** Under a bar: the month, the year, or the day the week starts. */
private fun barLabel(period: Period, format: MoneyFormat): String = when (period.span) {
    Span.Month -> format.date(period.from, "MMM")
    Span.Year -> period.from.year.toString()
    else -> format.date(period.from, "Md")
}

private fun previousLabel(span: Span) = when (span) {
    Span.Week -> R.string.feature_insights_previous_week
    Span.Month -> R.string.feature_insights_previous_month
    Span.Year -> R.string.feature_insights_previous_year
    Span.Range -> R.string.feature_insights_previous_range
}

private fun nextLabel(span: Span) = when (span) {
    Span.Week -> R.string.feature_insights_next_week
    Span.Month -> R.string.feature_insights_next_month
    Span.Year -> R.string.feature_insights_next_year
    Span.Range -> R.string.feature_insights_next_range
}
