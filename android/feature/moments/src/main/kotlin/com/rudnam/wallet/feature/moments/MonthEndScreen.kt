package com.rudnam.wallet.feature.moments

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Cta
import com.rudnam.wallet.core.designsystem.component.FactRow
import com.rudnam.wallet.core.designsystem.component.FlowHeading
import com.rudnam.wallet.core.designsystem.component.FlowLayout
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.QuietCta
import com.rudnam.wallet.core.designsystem.component.Ring
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.component.stepTransition
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.MoneySlider
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.whenReady
import java.time.YearMonth
import kotlin.math.abs

@Composable
internal fun MonthEndDestination(onGoals: () -> Unit, onClose: () -> Unit, viewModel: MonthEndViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val finished by viewModel.finished.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    LaunchedEffect(finished, state == MonthEndUiState.Gone) {
        when {
            finished == MonthEndViewModel.Finished.Saved -> {
                haptics.success()
                onClose()
                onGoals()
            }
            finished != null || state == MonthEndUiState.Gone -> onClose()
        }
    }
    MonthEndScreen(state, viewModel::finish, onClose)
}

@Composable
internal fun MonthEndScreen(state: MonthEndUiState, onFinish: (Long) -> Unit, onClose: () -> Unit, startAsking: Boolean = false) {
    if (state !is MonthEndUiState.Ready) {
        FlowLayout(onClose = onClose) {}
        return
    }
    val format = rememberMoneyFormat(state.wallet.settings)
    val title = stringResource(R.string.feature_moments_month_over, format.monthName(state.month.month))
    var asking by rememberSaveable { mutableStateOf(startAsking) }
    BackHandler(asking) { asking = false }
    // One step to the next: the second comes from the right, and leaves that way.
    AnimatedContent(
        asking && state.goal != null,
        Modifier.semantics { paneTitle = title }.background(WalletTheme.colors.ground),
        transitionSpec = { stepTransition(forward = targetState) },
        label = "month-end",
    ) { second ->
        val goal = state.goal
        if (second && goal != null) TowardGoal(state, goal, format, onFinish) { asking = false }
        else LookBack(state, title, format, onNext = { if (goal != null) asking = true else onFinish(0) }, onClose)
    }
}

@Composable
private fun LookBack(state: MonthEndUiState.Ready, title: String, format: MoneyFormat, onNext: () -> Unit, onClose: () -> Unit) {
    val month = state.month
    val colors = WalletTheme.colors
    FlowLayout(
        onClose = onClose,
        foot = {
            if (state.goal == null) Failed(state.failed)
            Cta(stringResource(if (state.goal != null) R.string.feature_moments_next else DesignSystemR.string.designsystem_done), onNext, enabled = !state.busy)
        },
    ) {
        FlowHeading(title)
        Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 8.dp)) {
            Text(stringResource(if (month.kept < 0) R.string.feature_moments_over else R.string.feature_moments_kept), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            RollingAmount(abs(month.kept), { format.money(it) }, FlowFigure)
        }
        WalletPanel(Modifier.fillMaxWidth()) {
            FactRow(stringResource(R.string.feature_moments_came_in), format.money(month.income), color = colors.positive)
            RowDivider()
            FactRow(stringResource(R.string.feature_moments_spent), format.money(month.spent))
            if (month.setAside > 0) {
                RowDivider()
                FactRow(stringResource(R.string.feature_moments_aside), format.money(month.setAside), color = colors.goal)
            }
            if (month.leftOver > 0) {
                RowDivider()
                FactRow(stringResource(R.string.feature_moments_left_over), format.money(month.leftOver))
            }
        }
        if (month.changed.isNotEmpty()) {
            Column(Modifier.padding(top = 14.dp)) {
                SectionHeader(stringResource(R.string.feature_moments_changed_most))
                WalletPanel(Modifier.fillMaxWidth()) {
                    month.changed.forEachIndexed { i, c ->
                        if (i > 0) RowDivider(start = IconRowInset)
                        val category = state.wallet.category(c.categoryId)
                        val by = format.money(abs(c.spent - c.usual))
                        WalletListItem(
                            headline = { Text(category?.name.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leading = { CategoryIcon(category) },
                            trailing = {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(format.money(c.spent), style = MaterialTheme.typography.titleSmall.figures())
                                    Text(stringResource(if (c.spent < c.usual) R.string.feature_moments_less else R.string.feature_moments_more, by), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TowardGoal(state: MonthEndUiState.Ready, goal: Goal, format: MoneyFormat, onFinish: (Long) -> Unit, onBack: () -> Unit) {
    val colors = WalletTheme.colors
    var amount by rememberSaveable { mutableLongStateOf(state.most) }
    val then = goal.copy(saved = goal.saved + amount)
    val before = goal.readyAt(goal.monthly, state.now) ?: goal.ready
    val after = then.readyAt(goal.monthly, state.now) ?: goal.ready
    val said = @Composable { month: YearMonth -> state.plan?.let { whenReady(month, it, format, state.now) } ?: format.date(month.atDay(1), "yMMM") }
    FlowLayout(
        onBack = onBack,
        foot = {
            Failed(state.failed)
            Cta(stringResource(R.string.feature_moments_put_in), { onFinish(amount) }, enabled = !state.busy && amount > 0)
            QuietCta(stringResource(R.string.feature_moments_leave), { onFinish(0) }, enabled = !state.busy)
        },
    ) {
        FlowHeading(stringResource(R.string.feature_moments_put_toward, format.money(amount), goal.name))
        Box(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp), contentAlignment = Alignment.Center) {
            Ring("goal-${goal.id}", goal.share, 230.dp, 22.dp, more = then.share) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // The room for the old date is kept while there's none, so the new one stays where it is.
                    val moved = before != null && after != null && after != before
                    Text(if (moved) said(before!!) else "", style = MaterialTheme.typography.bodyMedium, color = colors.muted, textDecoration = TextDecoration.LineThrough, maxLines = 1)
                    Text(
                        if (then.reached) stringResource(R.string.feature_moments_ready) else after?.let { said(it) }.orEmpty(),
                        Modifier.padding(bottom = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 33.sp, lineHeight = 38.sp).bigFigures(), maxLines = 1,
                    )
                }
            }
        }
        MoneySlider(stringResource(R.string.feature_moments_from_left_over), amount, state.most, state.step, format, onMove = { amount = it })
    }
}
