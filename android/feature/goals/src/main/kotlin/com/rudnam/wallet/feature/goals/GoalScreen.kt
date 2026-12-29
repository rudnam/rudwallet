package com.rudnam.wallet.feature.goals

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Button
import com.rudnam.wallet.core.designsystem.component.EmptyState
import com.rudnam.wallet.core.designsystem.component.PageLoading
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.Ring
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.WalletTopBar
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.GoalFollows
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.goalKey
import com.rudnam.wallet.core.ui.goalTileKey
import com.rudnam.wallet.core.ui.percent
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.sharedPicture
import com.rudnam.wallet.core.ui.whenReady
import java.time.Instant
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong
@Composable
internal fun GoalDestination(id: Long, navigation: GoalsNavigation, snackbar: SnackbarHostState, viewModel: GoalsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    KeepUpToDate(viewModel)
    Messages(viewModel, snackbar)
    GoalScreen(id, state, viewModel, navigation)
}

/** One goal: how far along it is, when it's ready, and what it takes each month (docs/design, "goals"). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalScreen(id: Long, state: GoalsUiState, actions: GoalsActions, navigation: GoalsNavigation, now: Instant = Instant.now()) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val ready = state as? GoalsUiState.Ready
    val plan = ready?.plan
    // Being deleted, the page still shows it as it leaves.
    var last by remember { mutableStateOf<Goal?>(null) }
    var deleted by remember { mutableStateOf(false) }
    plan?.goals?.firstOrNull { it.id == id }?.let { last = it }
    val goal = last?.takeIf { deleted || plan?.goals?.any { g -> g.id == id } == true }
    var open by rememberSaveable { mutableStateOf<GoalSheets?>(null) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = TopAppBarDefaults.windowInsets,
        topBar = {
            WalletTopBar(
                title = { Text(goal?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                onBack = navigation::back,
                actions = { if (goal != null) TopBarIconButton(WalletIcons.edit, stringResource(R.string.feature_goals_edit_named, goal.name), { open = GoalSheets.Edit }) },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                goal != null && plan != null -> OneGoal(goal, plan, ready, actions, now) { open = it }
                plan != null -> EmptyState(stringResource(R.string.feature_goals_gone))
                ready?.problem != null -> Problem(ready.problem, actions::refresh)
                else -> PageLoading(Modifier.fillMaxSize())
            }
        }
    }
    if (goal != null && ready != null && plan != null) {
        val close = { open = null }
        when (open) {
            GoalSheets.Edit -> GoalSheet(goal, ready.wallet, actions, close, onDeleting = { deleted = true }, onDeleted = navigation::back)
            GoalSheets.AddMoney -> AddMoneySheet(goal, ready.wallet.settings, actions, close)
            GoalSheets.Plan -> PlanSheet(plan.settings, ready.wallet.settings, ready.now, actions, close)
            null -> Unit
        }
    }
}

internal enum class GoalSheets { Edit, AddMoney, Plan }

@Composable
private fun OneGoal(goal: Goal, plan: Plan, state: GoalsUiState.Ready, actions: GoalsActions, now: Instant, onOpen: (GoalSheets) -> Unit) {
    val format = rememberMoneyFormat(state.wallet.settings)
    val type = MaterialTheme.typography
    val colors = WalletTheme.colors
    var monthly by remember(goal.id, goal.monthly) { mutableLongStateOf(goal.monthly) }
    // While the slider moves, the answer moves with it; let go, the server's own takes over.
    val ready = if (monthly == goal.monthly) goal.ready else goal.readyAt(monthly, state.now)
    val onItsWay = !goal.done && !goal.reached
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PageMargin).padding(top = 14.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The same ring as in Home's tile, and in place of the goal's icon in the list.
        Box(Modifier.padding(bottom = 10.dp).sharedPicture(goalTileKey(goal.id))) {
            Ring("goal-${goal.id}", goal.share, 208.dp, 20.dp, Modifier.sharedPicture(goalKey(goal.id))) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(percent(goal), style = type.displayMedium.copy(fontSize = 46.sp, lineHeight = 52.sp).bigFigures())
                    Text(
                        when {
                            goal.done -> stringResource(DesignSystemR.string.designsystem_done)
                            goal.reached -> stringResource(R.string.feature_goals_ready)
                            else -> stringResource(R.string.feature_goals_to_go, format.money(goal.amount - goal.saved))
                        },
                        style = type.bodyMedium.figures(),
                        color = colors.muted,
                    )
                }
            }
        }
        WalletPanel(Modifier.fillMaxWidth()) {
            Fact(stringResource(R.string.feature_goals_saved), format.money(goal.saved))
            RowDivider()
            Fact(stringResource(R.string.feature_goals_target), format.money(goal.amount))
            if (onItsWay) {
                RowDivider()
                Fact(
                    stringResource(R.string.feature_goals_ready),
                    if (ready != null) whenReady(ready, plan.settings, format, state.now) else stringResource(R.string.feature_goals_no_date),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (goal.follows == GoalFollows.Worth) {
                    RowDivider()
                    Fact(stringResource(R.string.feature_goals_each_month), format.money(plan.settings.saving), Modifier.clickable(role = Role.Button) { onOpen(GoalSheets.Plan) }, opens = true)
                }
            }
        }
        if (goal.follows != GoalFollows.Worth && onItsWay) {
            Monthly(goal, monthly, format, onMove = { monthly = it }) { if (monthly != goal.monthly) actions.setMonthly(goal, monthly) }
        }
        if (goal.reached && !goal.done) {
            Button({ actions.markDone(goal) }, Modifier.fillMaxWidth().height(50.dp)) { Text(stringResource(R.string.feature_goals_mark_done)) }
        }
        if (goal.follows == GoalFollows.SetAside) {
            if (onItsWay) Button({ onOpen(GoalSheets.AddMoney) }, Modifier.fillMaxWidth().height(50.dp)) { Text(stringResource(R.string.feature_goals_add_money)) }
            if (goal.deposits.isNotEmpty()) Deposits(goal, format, now, actions)
        }
    }
}

/** One thing about the goal: its name on the left and what it is on the right. */
@Composable
private fun Fact(name: String, value: String, modifier: Modifier = Modifier, opens: Boolean = false) {
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 54.dp).padding(horizontal = PageMargin),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.titleSmall.figures())
        if (opens) LineIcon(WalletIcons.chevron, contentDescription = null, tint = WalletTheme.colors.muted, size = 16.dp)
    }
}

/** What goes towards it each month, on a slider: the month it's ready follows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Monthly(goal: Goal, monthly: Long, format: MoneyFormat, onMove: (Long) -> Unit, onDone: () -> Unit) {
    val colors = WalletTheme.colors
    val haptics = rememberHaptics()
    // The scale stays put while it's moved, and after.
    val scale = remember(goal.id) { MonthlyScale.of(goal) }
    val max = scale.upTo(goal.monthly)
    val name = stringResource(R.string.feature_goals_each_month)
    val shown = format.money(monthly)
    val slider = remember(goal.id, max) { SliderState(monthly.toFloat(), (max / scale.step - 1).toInt().coerceAtLeast(0), 0f..max.toFloat()) }
    LaunchedEffect(slider, monthly) { slider.value = monthly.toFloat() }
    WalletPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = PageMargin, top = 15.dp, end = PageMargin, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(shown, style = MaterialTheme.typography.titleSmall.figures())
            }
            Slider(
                state = slider,
                onValueChange = {
                    val to = (it / scale.step).roundToLong() * scale.step
                    slider.value = to.toFloat()
                    if (to != monthly) {
                        haptics.select()
                        onMove(to)
                    }
                },
                onValueChangeFinished = onDone,
                modifier = Modifier.semantics {
                    contentDescription = name
                    stateDescription = shown
                },
                thumb = { Box(Modifier.size(28.dp).shadow(3.dp, CircleShape).background(Color.White, CircleShape)) },
                track = { s ->
                    // Material leaves half a thumb at each end; the line runs to the card's margins all the same.
                    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                        val out = 14.dp.toPx()
                        val round = CornerRadius(size.height / 2)
                        drawRoundRect(colors.fill, Offset(-out, 0f), Size(size.width + out * 2, size.height), round)
                        drawRoundRect(colors.goalFill, Offset(-out, 0f), Size(out + size.width * s.coercedValueAsFraction, size.height), round)
                    }
                },
            )
        }
    }
}

/** The slider's: up to twice what's put in now, or enough to be ready in half a year, in round steps. */
internal data class MonthlyScale(val max: Long, val step: Long) {
    /** Far enough for [monthly], should it have been set past the end. */
    fun upTo(monthly: Long): Long = maxOf(max, (monthly + step - 1) / step * step)

    companion object {
        fun of(goal: Goal): MonthlyScale {
            val reach = maxOf(goal.monthly * 2.0, (goal.amount - goal.saved) / 6.0, 40.0)
            val tenth = 10.0.pow(floor(log10(reach / 40))).toLong()
            val step = listOf(1, 2, 5, 10).map { it * tenth }.first { it * 50 >= reach }
            return MonthlyScale(ceil(reach / step).toLong() * step, step)
        }
    }
}

/** What was put aside for it, newest first. */
@Composable
private fun Deposits(goal: Goal, format: MoneyFormat, now: Instant, actions: GoalsActions) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        SectionHeader(stringResource(R.string.feature_goals_added))
        WalletPanel(Modifier.fillMaxWidth().animateContentSize(WalletMotion.piece())) {
            goal.deposits.forEachIndexed { i, d ->
                key(d.id) {
                    if (i > 0) RowDivider()
                    val day = format.day(d.at, stringResource(R.string.feature_goals_today), stringResource(R.string.feature_goals_yesterday), now)
                    val amount = format.money(d.amount)
                    val delete = stringResource(R.string.feature_goals_delete_named, "$day, $amount")
                    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = PageMargin, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(day, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(format.money(d.amount, signed = true), style = MaterialTheme.typography.titleSmall.figures())
                        IconButton({ actions.deleteMoney(goal, d) }) { LineIcon(WalletIcons.close, contentDescription = delete, tint = WalletTheme.colors.muted, size = 16.dp) }
                    }
                }
            }
        }
    }
}
