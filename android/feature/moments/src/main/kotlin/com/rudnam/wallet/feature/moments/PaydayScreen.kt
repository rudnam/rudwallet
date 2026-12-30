package com.rudnam.wallet.feature.moments

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.data.repository.ChangeResult
import com.rudnam.wallet.core.designsystem.component.Cta
import com.rudnam.wallet.core.designsystem.component.FlowLayout
import com.rudnam.wallet.core.designsystem.component.IconCircle
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.designsystem.theme.mixedWith
import com.rudnam.wallet.core.ui.AmountSheet
import com.rudnam.wallet.core.ui.R as UiR
import com.rudnam.wallet.core.ui.goalGlyph
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import com.rudnam.wallet.core.ui.serverText
import com.rudnam.wallet.core.ui.whenReady
import java.time.YearMonth
import kotlin.math.abs

@Composable
internal fun PaydayDestination(onBills: () -> Unit, onClose: () -> Unit, viewModel: PaydayViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val finished by viewModel.finished.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    LaunchedEffect(finished, state == PaydayUiState.Gone) {
        if (finished) haptics.success()
        if (finished || state == PaydayUiState.Gone) onClose()
    }
    PaydayScreen(state, viewModel::set, viewModel::save, onBills, onClose)
}

@Composable
internal fun PaydayScreen(state: PaydayUiState, onSet: (goalId: Long, amount: Long) -> Unit, onSave: () -> Unit, onBills: () -> Unit, onClose: () -> Unit, now: YearMonth = YearMonth.now()) {
    val title = stringResource(R.string.feature_moments_payday)
    val pane = Modifier.semantics { paneTitle = title }
    if (state !is PaydayUiState.Ready) {
        FlowLayout(pane, onClose = onClose, head = { Text(title) }) {}
        return
    }
    val payday = state.payday
    val colors = WalletTheme.colors
    val format = rememberMoneyFormat(state.wallet.settings)
    val until = format.date(payday.until, "MMMd")
    var typing by rememberSaveable { mutableStateOf<Long?>(null) }
    FlowLayout(
        pane,
        onClose = onClose,
        head = { Text(title) },
        foot = {
            Failed(state.failed)
            Cta(
                if (state.aside > 0) stringResource(R.string.feature_moments_set_aside, format.money(state.aside)) else stringResource(R.string.feature_moments_set_nothing),
                onSave, enabled = !state.busy,
            )
        },
    ) {
        val left = state.left
        Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(if (left < 0) R.string.feature_moments_short_until else R.string.feature_moments_left_until, until), style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center)
            RollingAmount(abs(left), { format.money(it) }, FlowFigure, name = "payday-left", color = if (left < 0) colors.danger else colors.text)
        }
        ShareBar(payday.billTotal, state.parts.map { it.amount }, left.coerceAtLeast(0), Modifier.padding(top = 10.dp, bottom = 8.dp))
        WalletPanel(Modifier.fillMaxWidth()) {
            if (payday.billCount > 0) {
                WalletListItem(
                    headline = { Text(stringResource(R.string.feature_moments_bills), style = MaterialTheme.typography.titleSmall) },
                    Modifier.clickable(role = Role.Button, onClick = onBills),
                    leading = { IconCircle(WalletIcons.glyphs.getValue("receipt"), colors.sunken, tint = colors.text) },
                    supporting = { Text(pluralStringResource(R.plurals.feature_moments_bills_before, payday.billCount, payday.billCount, until), style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1) },
                    trailing = { Text(format.money(payday.billTotal), style = MaterialTheme.typography.titleSmall.figures()) },
                    minHeight = 70.dp,
                )
            }
            state.parts.forEachIndexed { i, part ->
                if (i > 0 || payday.billCount > 0) RowDivider(start = IconRowInset)
                WalletListItem(
                    headline = { Text(part.goal.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leading = { IconCircle(goalGlyph(part.goal.icon), colors.goalFill) },
                    supporting = part.goal.ready?.let { { Text(whenReady(it, state.plan, format, now), style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1) } },
                    trailing = { Stepper(part, state.step, format.money(part.amount), onSet = { onSet(part.goal.id, it) }, onType = { typing = part.goal.id }) },
                    minHeight = 70.dp,
                )
            }
        }
    }
    state.parts.firstOrNull { it.goal.id == typing }?.let { part ->
        AmountSheet(part.goal.name, part.amount.takeIf { it > 0 }, state.wallet.settings, onDone = { onSet(part.goal.id, it ?: 0) }, onDismiss = { typing = null }, max = part.needs)
    }
}

/** What stands in the way of saving; nothing at all when nothing does. */
@Composable
internal fun Failed(failed: ChangeResult?) {
    val text = when (failed) {
        ChangeResult.Offline -> stringResource(UiR.string.core_ui_needs_connection)
        is ChangeResult.Refused -> serverText(failed.message)
        else -> return
    }
    Text(text, Modifier.fillMaxWidth().padding(bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = WalletTheme.colors.danger, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
}

/** The one figure a moment is about. */
internal val FlowFigure: TextStyle
    @Composable get() = MaterialTheme.typography.displayMedium.copy(fontSize = 52.sp, lineHeight = 60.sp).bigFigures()

/** The pay on a line: the bills, each goal's part, and what's left. Its parts move as they're changed. */
@Composable
private fun ShareBar(bills: Long, parts: List<Long>, left: Long, modifier: Modifier) {
    val colors = WalletTheme.colors
    val other = colors.goalFill.mixedWith(colors.surface, 0.62f)
    val total = (bills + parts.sum() + left).coerceAtLeast(1).toFloat()
    val shares = (listOf(bills) + parts + left).map { animateFloatAsState(it / total, WalletMotion.piece(), label = "share") }
    Canvas(modifier.fillMaxWidth().height(16.dp).clip(CircleShape)) {
        val gap = 3.dp.toPx()
        val shown = shares.count { it.value > 0.001f }
        val room = size.width - gap * (shown - 1).coerceAtLeast(0)
        var x = 0f
        shares.forEachIndexed { i, share ->
            if (share.value <= 0.001f) return@forEachIndexed
            val w = room * share.value
            val color = when (i) {
                0 -> colors.action
                shares.lastIndex -> colors.spendFill
                else -> if (i % 2 == 1) colors.goalFill else other
            }
            drawRect(color, Offset(x, 0f), Size(w, size.height))
            x += w + gap
        }
    }
}

@Composable
private fun Stepper(part: PaydayUiState.Part, step: Long, amount: String, onSet: (Long) -> Unit, onType: () -> Unit) {
    val haptics = rememberHaptics()
    val name = part.goal.name
    val said = stringResource(R.string.feature_moments_amount_for, name, amount)
    val move = { to: Long ->
        haptics.select()
        onSet(to)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepButton(WalletIcons.minus, stringResource(R.string.feature_moments_less_for, name), part.amount > 0) { move(part.less(step)) }
        Box(
            Modifier.clip(MaterialTheme.shapes.extraSmall).clickable(role = Role.Button, onClick = onType).widthIn(min = 78.dp).heightIn(min = 44.dp)
                .semantics { contentDescription = said }.padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) { Text(amount, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleSmall.figures(), maxLines = 1) }
        StepButton(WalletIcons.plus, stringResource(R.string.feature_moments_more_for, name), part.amount < part.needs) { move(part.more(step)) }
    }
}

@Composable
private fun StepButton(icon: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = WalletTheme.colors
    // As big to the finger as any button, however small it looks.
    Box(Modifier.size(width = 40.dp, height = 48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp).background(colors.ground, CircleShape), contentAlignment = Alignment.Center) {
            LineIcon(icon, contentDescription = null, tint = if (enabled) colors.text else colors.muted.copy(alpha = 0.45f), size = 18.dp, stroke = 2.3f)
        }
    }
}
