package com.rudnam.wallet.feature.insights

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.component.PageLoading
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.PeriodArrows
import com.rudnam.wallet.core.designsystem.component.ProblemMessage
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.ShowMessages
import com.rudnam.wallet.core.designsystem.component.UnderlineTabs
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.WalletTopBar
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.component.stepTransform
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.RecordFilter
import com.rudnam.wallet.core.model.Stats
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.PaceChart
import com.rudnam.wallet.core.ui.AmountFigure
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.categoryColor
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import com.rudnam.wallet.core.designsystem.R as DesignSystemR

/** Where Insights' taps lead. */
interface InsightsNavigation {
    /** Activity, for one category's records in [month]; [categoryId] [RecordFilter.NO_CATEGORY] is "no category", null all of them. */
    fun openRecords(month: YearMonth, categoryId: Long?, accountId: Long?)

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

/** The space over each section of the page. */
private val SectionSpace = 36.dp

/** Spending and income over a week, a month, a year or any range, compared with the periods before (docs/design, "insights"). */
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
            Column(Modifier.fillMaxSize()) {
                UnderlineTabs(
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
                    modifier = Modifier.padding(horizontal = PageMargin),
                )
                PeriodHeading(state, format, actions, Modifier.padding(horizontal = PageMargin).padding(top = 8.dp)) { picking = true }
                // Stepping to the period before or after matches the bottom-bar tab transition;
                // the tabs and the period's title stay put while the figures below move.
                AnimatedContent(
                    targetState = state,
                    contentKey = { it.period to it.accountId },
                    transitionSpec = {
                        val side = if (initialState.period.span == targetState.period.span && initialState.accountId == targetState.accountId) {
                            targetState.period.from.compareTo(initialState.period.from)
                        } else {
                            0
                        }
                        stepTransform(side)
                    },
                    modifier = Modifier.weight(1f),
                    label = "insights-period",
                ) { page ->
                    val list = rememberLazyListState()
                    val stats = page.stats
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = list,
                        contentPadding = PaddingValues(start = PageMargin, end = PageMargin, top = 4.dp, bottom = 32.dp),
                    ) {
                        item(key = "problem") {
                            // Fading out, it still says what it said.
                            var last by remember { mutableStateOf(page.problem) }
                            page.problem?.let { last = it }
                            AnimatedVisibility(page.problem != null, enter = fadeIn(WalletMotion.fadeIn()) + expandVertically(), exit = fadeOut(WalletMotion.fadeOut()) + shrinkVertically()) {
                                Box(Modifier.padding(bottom = 16.dp)) { last?.let { Problem(it, hasFigures = stats != null) } }
                            }
                        }
                        item(key = "spent") { Spent(page, format) }
                        if (stats == null) {
                            if (page.problem == null) {
                                item(key = "loading") { Box(Modifier.animateItem().fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                            }
                            return@LazyColumn
                        }
                        page.pace?.let { pace -> item(key = "pace") { OverTime(pace, page, format, Modifier.padding(top = 20.dp)) } }
                        item(key = "figures") { Figures(page, stats, format, Modifier.padding(top = 24.dp)) }
                        page.budgets?.let { budgets ->
                            item(key = "budgets") {
                                BudgetsSection(page, budgets, changingBudgets, { changingBudgets = it }, format, budgetsActions, navigation, Modifier.padding(top = SectionSpace))
                            }
                        }
                        item(key = "went") { WhereItWent(page, format, navigation, Modifier.padding(top = SectionSpace)) }
                        if (page.income.isNotEmpty()) {
                            item(key = "came") {
                                Column(Modifier.padding(top = SectionSpace)) {
                                    SectionHeader(stringResource(R.string.feature_insights_where_it_came_from))
                                    Tally(page.income, compared = false, page, format, navigation)
                                }
                            }
                        }
                    }
                    if (toBudgets && page.budgets != null) {
                        LaunchedEffect(Unit) {
                            // The sections over the budgets: a problem's place, what was spent, the chart, the figures.
                            list.animateScrollToItem(if (page.pace != null) 4 else 3)
                            toBudgets = false
                        }
                    }
                }
            }
            if (picking) RangePicker(state.period, onDismiss = { picking = false }, onPick = { a, b -> picking = false; actions.setRange(a, b) })
        }
    }
    if (editor != null) BudgetSheet(state.wallet, editor, budgetsActions)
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

/** The period's name, with the arrows to the one before and after; a range's opens its days. */
@Composable
private fun PeriodHeading(state: InsightsUiState.Ready, format: MoneyFormat, actions: InsightsActions, modifier: Modifier = Modifier, onPickRange: () -> Unit) {
    val period = state.period
    Row(modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(
            targetState = period,
            transitionSpec = { stepTransform(if (initialState.span == targetState.span) targetState.from.compareTo(initialState.from) else 0) },
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
            label = "insights-period-title",
        ) { p ->
            Row(
                Modifier.fillMaxWidth()
                    .then(if (p.span == Span.Range) Modifier.clip(MaterialTheme.shapes.extraSmall).clickable(role = Role.Button, onClick = onPickRange) else Modifier)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    periodTitle(p, format),
                    Modifier.weight(1f, fill = false).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (p.span == Span.Range) LineIcon(WalletIcons.calendar, contentDescription = null, tint = WalletTheme.colors.muted, size = 18.dp)
            }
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

/** What was spent, and how that compares with the average of up to three periods before, each up to the same point. */
@Composable
private fun Spent(state: InsightsUiState.Ready, format: MoneyFormat, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val s = state.stats
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(stringResource(R.string.feature_insights_spent), style = MaterialTheme.typography.bodySmall, color = colors.muted)
        val style = MaterialTheme.typography.displaySmall.figures()
        if (s != null) RollingAmount(s.spent, format::money, style, name = "insights") else Text("…", style = style)
        val by = state.ongoing
        // Keeps its line while there's nothing to say yet, so nothing below moves.
        Text(
            when (val t = state.trend) {
                null -> ""
                Trend.NotEnough -> stringResource(R.string.feature_insights_nothing_earlier)
                is Trend.Compared -> when (t.verdict) {
                    Verdict.Usual -> stringResource(if (by) R.string.feature_insights_usual_by_now else R.string.feature_insights_usual)
                    Verdict.More -> stringResource(if (by) R.string.feature_insights_more_by_now else R.string.feature_insights_more, t.percent)
                    Verdict.Less -> stringResource(if (by) R.string.feature_insights_less_by_now else R.string.feature_insights_less, t.percent)
                }
            },
            style = MaterialTheme.typography.bodySmall.figures(),
            color = if ((state.trend as? Trend.Compared)?.verdict == Verdict.Less) colors.positive else colors.muted,
        )
    }
}

/** A day on average and, when there was any, income and net. */
@Composable
private fun Figures(state: InsightsUiState.Ready, stats: Stats, format: MoneyFormat, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        AmountFigure(stringResource(R.string.feature_insights_per_day), if (state.days > 0) Math.round(stats.spent.toDouble() / state.days) else 0, format)
        if (stats.income > 0) {
            AmountFigure(stringResource(R.string.feature_insights_income), stats.income, format, color = WalletTheme.colors.positive)
            AmountFigure(stringResource(R.string.feature_insights_net), stats.income - stats.spent, format, signed = true)
        }
    }
}

/** A titled panel. */
@Composable
internal fun Section(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    WalletPanel(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                action?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun WhereItWent(state: InsightsUiState.Ready, format: MoneyFormat, navigation: InsightsNavigation, modifier: Modifier = Modifier) {
    Column(modifier) {
        SectionHeader(stringResource(R.string.feature_insights_where_it_went))
        if (state.spending.isEmpty()) {
            Text(stringResource(R.string.feature_insights_no_spending), Modifier.padding(top = 8.dp), color = WalletTheme.colors.muted, style = MaterialTheme.typography.bodyMedium)
        } else {
            val parts = state.spending.filter { it.amount > 0 }.map { it.amount to categoryColor(state.wallet.category(it.categoryId)) }
            if (parts.isNotEmpty()) ShareBar(parts, Modifier.padding(top = 12.dp, bottom = 4.dp))
            Tally(state.spending, compared = state.trend is Trend.Compared, state, format, navigation)
        }
    }
}

/** Main categories and their amounts: against their usual, or else ([compared] false) as shares of the whole. */
@Composable
private fun Tally(items: List<TallyItem>, compared: Boolean, state: InsightsUiState.Ready, format: MoneyFormat, navigation: InsightsNavigation) {
    val colors = WalletTheme.colors
    val total = items.sumOf { it.amount }
    // Records are listed a month at a time.
    val month = if (state.period.span == Span.Month) YearMonth.from(state.period.from) else null
    WalletPanel {
        items.forEachIndexed { i, item ->
            if (i > 0) RowDivider()
            val category = state.wallet.category(item.categoryId)
            Row(
                Modifier.fillMaxWidth()
                    .then(
                        if (month != null && item.amount > 0) {
                            Modifier.clickable { navigation.openRecords(month, item.categoryId ?: RecordFilter.NO_CATEGORY, state.accountId) }
                        } else {
                            Modifier
                        },
                    )
                    .semantics(mergeDescendants = true) {}
                    .padding(horizontal = PageMargin, vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryIcon(category, waiting = item.categoryId == null)
                Column(Modifier.weight(1f)) {
                    Text(category?.name ?: stringResource(R.string.feature_insights_no_category), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (compared) Text(stringResource(R.string.feature_insights_usually_amount, format.money(item.usual)), style = MaterialTheme.typography.bodySmall.figures(), color = colors.muted, maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(format.money(item.amount), style = MaterialTheme.typography.titleSmall.figures(), maxLines = 1)
                    if (compared) {
                        val diff = item.amount - item.usual
                        Text(if (diff == 0L) stringResource(R.string.feature_insights_same) else format.money(diff, signed = true), style = MaterialTheme.typography.bodySmall.figures(), color = colors.muted, maxLines = 1)
                    }
                }
                if (!compared) {
                    Text(
                        "${if (total > 0) (item.amount * 100.0 / total).roundToInt() else 0}%",
                        Modifier.widthIn(min = 40.dp),
                        style = MaterialTheme.typography.bodySmall.figures(),
                        color = colors.muted,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

/** "last 3 months", "last week", "last 2 30-day periods". */
@Composable
private fun lastPeriods(period: Period, n: Int): String = when (period.span) {
    Span.Week -> pluralStringResource(R.plurals.feature_insights_last_weeks, n, n)
    Span.Month -> pluralStringResource(R.plurals.feature_insights_last_months, n, n)
    Span.Year -> pluralStringResource(R.plurals.feature_insights_last_years, n, n)
    Span.Range -> if (n == 1) {
        stringResource(R.string.feature_insights_last_range, period.lengthInDays)
    } else {
        pluralStringResource(R.plurals.feature_insights_last_ranges, n, n, period.lengthInDays)
    }
}

@Composable
private fun OverTime(pace: Pace, state: InsightsUiState.Ready, format: MoneyFormat, modifier: Modifier = Modifier) {
    val period = state.period
    val days = pace.days
    val months = ChronoUnit.MONTHS.between(days.first().withDayOfMonth(1), days.last().withDayOfMonth(1)).toInt() + 1
    val usually = stringResource(R.string.feature_insights_usually)
    val usuallyByThen = stringResource(R.string.feature_insights_usually_by_then)
    PaceChart(
        days = days.size,
        now = pace.spent,
        against = pace.usual,
        labelFor = { i -> format.date(days[i], if (days.size <= 62) "EEEMMMd" else "yMMMd") },
        tick = { i, dayDp ->
            val d = days[i]
            when {
                period.span == Span.Week -> format.date(d, "EEE")
                // Day numbers every 5 or 10 days, and where a range starts.
                days.size <= 62 -> if (i == 0 || d.dayOfMonth % (if (dayDp < 14) 10 else 5) == 0) d.dayOfMonth.toString() else null
                // A year's months by name, where each starts.
                months <= 12 -> if (d.dayOfMonth == 1) format.date(d, if (dayDp * 30 >= 26) "MMM" else "MMMMM") else null
                // Over longer ranges, where each year starts (every other one if they're close).
                d.dayOfYear == 1 -> if (dayDp * 365 >= 30 || d.year % 2 == 0) d.year.toString() else null
                else -> null
            }
        },
        tell = { day ->
            val usual = pace.usual?.get(day)?.let { format.money(it) }
            when {
                day < pace.sofar && usual != null -> usually.format(format.money(pace.spent[day]), usual)
                day < pace.sofar -> format.money(pace.spent[day])
                usual != null -> usuallyByThen.format(usual)
                else -> ""
            }
        },
        compact = format::compact,
        nowKey = stringResource(if (state.ongoing) thisPeriod(period.span) else R.string.feature_insights_spent),
        againstKey = stringResource(R.string.feature_insights_pace_usual, lastPeriods(period, pace.periods)),
        description = stringResource(R.string.feature_insights_pace_chart),
        hint = stringResource(R.string.feature_insights_pace_hint),
        modifier = modifier,
    )
}

@Composable
private fun periodTitle(period: Period, format: MoneyFormat): String = when (period.span) {
    Span.Month -> format.date(period.from, "yMMMM")
    Span.Year -> format.date(period.from, "y")
    else -> format.dateRange(period.from, period.last)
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

private fun thisPeriod(span: Span) = when (span) {
    Span.Week -> R.string.feature_insights_this_week
    Span.Month -> R.string.feature_insights_this_month
    Span.Year -> R.string.feature_insights_this_year
    Span.Range -> R.string.feature_insights_this_range
}
