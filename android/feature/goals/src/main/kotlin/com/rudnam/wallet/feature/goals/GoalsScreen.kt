package com.rudnam.wallet.feature.goals

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.AddFirst
import com.rudnam.wallet.core.designsystem.component.IconCircle
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.PageLoading
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.ProblemMessage
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.ShareLine
import com.rudnam.wallet.core.designsystem.component.ShowMessages
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.WalletTopBar
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.R as CoreUiR
import com.rudnam.wallet.core.ui.ServerText
import com.rudnam.wallet.core.ui.goalGlyph
import com.rudnam.wallet.core.ui.goalKey
import com.rudnam.wallet.core.ui.percent
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import com.rudnam.wallet.core.ui.sharedPicture
import com.rudnam.wallet.core.ui.whenReady
import java.time.YearMonth
/** Where Goals' taps lead. */
interface GoalsNavigation {
    fun back()

    fun openGoal(id: Long)
}

@Composable
internal fun GoalsDestination(openNew: Boolean, navigation: GoalsNavigation, snackbar: SnackbarHostState, viewModel: GoalsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    KeepUpToDate(viewModel)
    Messages(viewModel, snackbar)
    GoalsScreen(state, viewModel, navigation, openNew)
}

@Composable
internal fun KeepUpToDate(viewModel: GoalsViewModel) = LifecycleResumeEffect(viewModel) {
    viewModel.onResume()
    onPauseOrDispose {}
}

@Composable
internal fun Messages(viewModel: GoalsViewModel, snackbar: SnackbarHostState) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val haptics = rememberHaptics()
    ShowMessages(viewModel.messages, viewModel::messageShown) { message ->
        val text = when (message) {
            is GoalsMessage.Added -> resources.getString(R.string.feature_goals_added_named, message.what).also { haptics.success() }
            is GoalsMessage.AddedMoney -> {
                val settings = (state as? GoalsUiState.Ready)?.wallet?.settings
                val amount = settings?.let { MoneyFormat(resources.configuration.locales[0], it).money(message.amount) }.orEmpty()
                resources.getString(R.string.feature_goals_added_named, amount).also { haptics.success() }
            }
            is GoalsMessage.Deleted -> resources.getString(R.string.feature_goals_deleted_named, message.name)
            GoalsMessage.DeletedMoney -> resources.getString(R.string.feature_goals_deleted)
            GoalsMessage.Saved -> resources.getString(R.string.feature_goals_saved_it).also { haptics.success() }
            GoalsMessage.Done -> resources.getString(DesignSystemR.string.designsystem_done).also { haptics.success() }
            GoalsMessage.Offline -> resources.getString(CoreUiR.string.core_ui_needs_connection).also { haptics.error() }
            is GoalsMessage.Refused -> ServerText.translate(message.message, resources.configuration.locales[0]).also { haptics.error() }
        }
        snackbar.showSnackbar(text)
    }
}

/**
 * What the user has now and will have as the years go by, with each goal where it's reached, and
 * the goals themselves (docs/design, "goals").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalsScreen(state: GoalsUiState, actions: GoalsActions, navigation: GoalsNavigation, openNew: Boolean = false) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    var adding by rememberSaveable { mutableStateOf(openNew) }
    var planning by rememberSaveable { mutableStateOf(false) }
    val ready = state as? GoalsUiState.Ready
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = TopAppBarDefaults.windowInsets,
        topBar = {
            WalletTopBar(
                title = { Text(stringResource(R.string.feature_goals_title)) },
                actions = { TopBarIconButton(WalletIcons.plus, stringResource(R.string.feature_goals_new), { adding = true }) },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        PullToRefreshBox(isRefreshing = ready?.refreshing == true, onRefresh = actions::refresh, modifier = Modifier.fillMaxSize().padding(padding)) {
            AnimatedContent(
                targetState = ready?.takeIf { it.plan != null || it.problem != null },
                contentKey = { if (it == null) 0 else if (it.plan == null) 1 else 2 },
                transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
                label = "goals-loading",
            ) { s ->
                val plan = s?.plan
                when {
                    s == null -> PageLoading(Modifier.fillMaxSize())
                    plan == null -> Problem(s.problem, actions::refresh)
                    else -> Goals(s, plan, navigation, onPlan = { planning = true }, onAdd = { adding = true })
                }
            }
        }
    }
    if (ready != null) {
        if (adding) GoalSheet(null, ready.wallet, actions, onDone = { adding = false }, onDeleted = {})
        ready.plan?.let { if (planning) PlanSheet(it.settings, ready.wallet.settings, ready.now, actions, onDone = { planning = false }) }
    }
}

/** Why there's nothing to show: only ever before the first answer, since the last one is kept. */
@Composable
internal fun Problem(problem: GoalsProblem?, onRetry: () -> Unit) {
    val text = when (problem) {
        null -> return
        GoalsProblem.Offline -> stringResource(R.string.feature_goals_offline)
        is GoalsProblem.Refused -> serverText(problem.message)
    }
    ProblemMessage(text, Modifier.padding(PageMargin), onRetry)
}

@Composable
private fun Goals(state: GoalsUiState.Ready, plan: Plan, navigation: GoalsNavigation, onPlan: () -> Unit, onAdd: () -> Unit) {
    val format = rememberMoneyFormat(state.wallet.settings)
    val colors = WalletTheme.colors
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PageMargin).padding(top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        WalletPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 14.dp, top = 6.dp, end = 14.dp, bottom = 12.dp)) {
                Row(
                    Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onPlan).heightIn(min = 44.dp).padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.feature_goals_saving, format.money(plan.settings.saving)), style = MaterialTheme.typography.titleSmall.figures(), color = colors.goal)
                    LineIcon(WalletIcons.edit, contentDescription = null, tint = colors.goal, size = 16.dp, stroke = 2.1f)
                }
                LifeChart(plan, plan.marks(state.now, format), state.now)
            }
        }
        if (plan.goals.isEmpty()) {
            AddFirst(stringResource(R.string.feature_goals_set), onAdd)
        } else {
            WalletPanel(Modifier.fillMaxWidth()) {
                plan.goals.forEachIndexed { i, goal ->
                    if (i > 0) RowDivider(start = IconRowInset)
                    key(goal.id) { GoalRow(goal, plan, state.now, format, Modifier.clickable { navigation.openGoal(goal.id) }) }
                }
            }
        }
    }
}

@Composable
private fun GoalRow(goal: Goal, plan: Plan, now: YearMonth, format: MoneyFormat, modifier: Modifier) {
    val colors = WalletTheme.colors
    val type = MaterialTheme.typography
    WalletListItem(
        modifier = modifier,
        leading = { IconCircle(goalGlyph(goal.icon), colors.goalFill, Modifier.sharedPicture(goalKey(goal.id))) },
        headline = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(goal.name, Modifier.weight(1f), style = type.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(format.money(goal.amount), style = type.titleSmall.figures())
            }
        },
        supporting = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(whenText(goal, plan, now, format), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(percent(goal), style = type.bodySmall.figures())
            }
            ShareLine("goal-${goal.id}", goal.share, colors.goalFill, Modifier.padding(top = 5.dp, bottom = 2.dp))
        },
    )
}

@Composable
private fun whenText(goal: Goal, plan: Plan, now: YearMonth, format: MoneyFormat): String {
    val ready = goal.ready
    return when {
        goal.done -> stringResource(DesignSystemR.string.designsystem_done)
        goal.reached -> stringResource(R.string.feature_goals_ready)
        ready != null -> whenReady(ready, plan.settings, format, now)
        else -> stringResource(R.string.feature_goals_no_date)
    }
}
