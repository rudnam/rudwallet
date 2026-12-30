package com.rudnam.wallet.feature.check

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rudnam.wallet.core.designsystem.R as DesignSystemR
import com.rudnam.wallet.core.designsystem.component.Cta
import com.rudnam.wallet.core.designsystem.component.FactRow
import com.rudnam.wallet.core.designsystem.component.FlowLayout
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.QuietCta
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.SectionHeader
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.Wallet
import com.rudnam.wallet.core.ui.CategoryIcon
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.rememberMoneyFormat
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.launch

// Payments waiting for a check, one card at a time: a tap files it (or a swipe right; left
// doesn't record it), and the next one comes up from under it. Once they're all through, what
// they went to.

@Composable
internal fun CheckDestination(onEdit: (Transaction) -> Unit, onClose: () -> Unit, viewModel: CheckViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.refresh() }
    CheckScreen(state, viewModel, onEdit, onClose)
}

@Composable
internal fun CheckScreen(state: CheckUiState, actions: CheckActions, onEdit: (Transaction) -> Unit, onClose: () -> Unit, now: Instant = Instant.now()) {
    val title = stringResource(R.string.feature_check_title)
    val pane = Modifier.semantics { paneTitle = title }
    when (state) {
        CheckUiState.Loading -> FlowLayout(pane, onClose = onClose) {}
        is CheckUiState.Ready -> {
            val top = state.waiting.firstOrNull()
            if (top == null) AllChecked(state, onClose, now, pane) else Stack(state, top, actions, onEdit, onClose, now, pane)
        }
    }
}

/** How a card flies off, and the next one comes up. */
private const val OFF = 240
private const val UP = 300

@Composable
private fun Stack(state: CheckUiState.Ready, top: Waiting, actions: CheckActions, onEdit: (Transaction) -> Unit, onClose: () -> Unit, now: Instant, modifier: Modifier) {
    val r = top.record
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val card = remember(r.id) { CardMotion() }
    // It goes to its side first, and then it's answered.
    val answer = { side: Int, what: () -> Unit ->
        if (!card.leaving) {
            card.leaving = true
            haptics.success()
            scope.launch {
                card.off(side)
                what()
            }
        }
    }
    val drop = { answer(-1) { actions.drop(r) } }
    val best = top.guesses(state.wallet).firstOrNull()
    FlowLayout(
        modifier,
        onClose = onClose,
        head = { Text(stringResource(R.string.feature_check_left, state.waiting.size)) },
        action = { TopBarIconButton(WalletIcons.edit, stringResource(R.string.feature_check_edit, nameOf(r)), { onEdit(r) }) },
        foot = {
            Row {
                if (!top.twin) QuietCta(stringResource(R.string.feature_check_dont_record), { drop() }, Modifier.weight(1f))
                val ready = state.ready.size
                if (ready > 1) {
                    QuietCta(
                        stringResource(if (ready == state.waiting.size) R.string.feature_check_confirm_all else R.string.feature_check_confirm_some, ready),
                        { actions.fileAll() }, Modifier.weight(1.4f),
                    )
                }
            }
        },
        centered = true,
    ) {
        Box(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            if (state.waiting.size > 2) Under(top = 8.dp, inset = 26.dp, alpha = 0.55f)
            if (state.waiting.size > 1) Under(top = 19.dp, inset = 13.dp, alpha = 0.8f)
            key(r.id, top.twin) {
                val rise = remember { Animatable(1f) }
                LaunchedEffect(Unit) { rise.animateTo(0f, tween(UP, easing = WalletMotion.EmphasizedDecelerate)) }
                PaymentCard(
                    top, state, card, now,
                    Modifier.padding(top = 30.dp).graphicsLayer {
                        translationY = -11.dp.toPx() * rise.value
                        scaleX = 1 - 0.035f * rise.value
                        scaleY = scaleX
                    },
                    onRight = when {
                        top.twin || r.amount <= 0 -> null
                        r.kind == TransactionKind.Transfer -> ({ answer(1) { actions.file(r, null) } })
                        best != null -> ({ answer(1) { actions.file(r, best.id) } })
                        else -> null
                    },
                    onLeft = if (top.twin) null else drop,
                    onFile = { category, remember -> answer(1) { actions.file(r, category, remember) } },
                    onSame = drop,
                    onKeep = { actions.keep(r) },
                    onEdit = { onEdit(r) },
                )
            }
        }
    }
}

/** One of the cards under the top one. */
@Composable
private fun BoxScope.Under(top: Dp, inset: Dp, alpha: Float) {
    val colors = WalletTheme.colors
    Box(
        Modifier.padding(start = inset, end = inset, top = top).fillMaxWidth().height(80.dp).align(Alignment.TopCenter).alpha(alpha)
            .background(colors.surface, CardShape).border(1.dp, colors.border, CardShape),
    )
}

private val CardShape = RoundedCornerShape(26.dp)

/** Where the top card is, sideways, in pixels. */
@Stable
private class CardMotion {
    val dx = Animatable(0f)
    var leaving = false
    var width = 0

    suspend fun off(side: Int) {
        dx.animateTo(side * width * 1.15f, tween(OFF, easing = WalletMotion.EmphasizedAccelerate))
    }
}

/** The card on top. A finger can take it either way; let go short of it, it settles back. */
@Composable
private fun PaymentCard(
    item: Waiting,
    state: CheckUiState.Ready,
    motion: CardMotion,
    now: Instant,
    modifier: Modifier,
    onRight: (() -> Unit)?,
    onLeft: (() -> Unit)?,
    onFile: (Long, Boolean?) -> Unit,
    onSame: () -> Unit,
    onKeep: () -> Unit,
    onEdit: () -> Unit,
) {
    val r = item.record
    val colors = WalletTheme.colors
    val format = rememberMoneyFormat(state.wallet.settings)
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val far = with(LocalDensity.current) { 96.dp.toPx() }
    val right by rememberUpdatedState(onRight)
    val left by rememberUpdatedState(onLeft)
    var past by remember { mutableStateOf(false) }
    val drag = rememberDraggableState { by ->
        // The way it can't go, it only gives a little.
        val dx = motion.dx.value
        val free = (dx + by > 0 && right != null) || (dx + by < 0 && left != null)
        scope.launch { motion.dx.snapTo(dx + if (free) by else by / 6) }
        val over = free && abs(dx + by) >= far
        if (over && !past) haptics.threshold()
        past = over
    }
    Column(
        modifier.fillMaxWidth()
            .onSizeChanged { motion.width = it.width }
            .graphicsLayer {
                val dx = motion.dx.value
                translationX = dx
                rotationZ = if (motion.leaving) 5f * (dx / size.width).coerceIn(-1f, 1f) else dx.toDp().value / 40f
                alpha = if (motion.leaving) 1f - 0.6f * (abs(dx) / (size.width * 1.15f)).coerceAtMost(1f) else 1f
            }
            .draggable(
                drag, Orientation.Horizontal, enabled = !motion.leaving,
                onDragStopped = {
                    val go = if (past) (if (motion.dx.value > 0) right else left) else null
                    past = false
                    if (go != null) go() else motion.dx.animateTo(0f, WalletMotion.piece())
                },
            )
            .background(colors.surface, CardShape).border(1.dp, colors.border, CardShape)
            .padding(start = 22.dp, end = 22.dp, top = 28.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(nameOf(r), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            if (r.amount > 0) format.money(r.amount, signed = r.kind == TransactionKind.Income) else stringResource(R.string.feature_check_amount_unknown),
            Modifier.padding(vertical = 5.dp),
            style = MaterialTheme.typography.displayMedium.copy(fontSize = 46.sp, lineHeight = 52.sp).bigFigures(),
            color = if (r.kind == TransactionKind.Income) colors.positive else colors.text,
            maxLines = 1,
        )
        Text(whenAndWith(r, state.wallet, format, now), style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center)
        if (r.note.isNotEmpty()) Text(r.note, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = colors.muted, textAlign = TextAlign.Center)
        if (item.twin) Twin(item, state.wallet, format, Modifier.padding(top = 18.dp))
        Spacer(Modifier.height(26.dp))
        when {
            item.twin -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Cta(stringResource(R.string.feature_check_same_payment), onSame)
                Guess(stringResource(R.string.feature_check_keep_both), onKeep, 48.dp, Modifier.fillMaxWidth(), spoken = stringResource(R.string.feature_check_keep_too, nameOf(r)))
            }
            r.amount <= 0 -> Cta(stringResource(R.string.feature_check_enter_amount), onEdit)
            r.kind == TransactionKind.Transfer -> Cta(stringResource(R.string.feature_check_confirm), { onRight?.invoke() })
            else -> Guesses(item, state.wallet, more = 2, large = true, onFile)
        }
    }
}

/** The record it looks like. */
@Composable
private fun Twin(item: Waiting, wallet: Wallet, format: MoneyFormat, modifier: Modifier) {
    val colors = WalletTheme.colors
    val m = item.match
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RowDivider(Modifier.padding(bottom = 6.dp), start = 0.dp)
        Text(stringResource(R.string.feature_check_recorded_already), style = MaterialTheme.typography.labelMedium, color = colors.attention)
        if (m != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(nameOf(m), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(format.dateTime(m.occurredAt), style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(format.money(m.amount, signed = m.kind == TransactionKind.Income), style = MaterialTheme.typography.titleSmall.figures(), maxLines = 1)
                    wallet.account(m.accountId)?.let { Text(it.name, Modifier.widthIn(max = 132.dp), style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

/** What this month comes to in the categories just filed under, and what's left. */
@Composable
private fun AllChecked(state: CheckUiState.Ready, onDone: () -> Unit, now: Instant, modifier: Modifier) {
    val colors = WalletTheme.colors
    val format = rememberMoneyFormat(state.wallet.settings)
    FlowLayout(modifier, onClose = onDone, foot = { Cta(stringResource(DesignSystemR.string.designsystem_done), onDone) }) {
        Column(Modifier.fillMaxWidth().padding(top = 70.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
            BigCheck()
            Text(stringResource(R.string.feature_check_all_checked), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
        }
        if (state.filed.isNotEmpty()) {
            Column {
                SectionHeader(format.monthName(YearMonth.from(now.atZone(ZoneId.systemDefault()))))
                WalletPanel(Modifier.fillMaxWidth()) {
                    state.filed.forEachIndexed { i, (category, sum) ->
                        if (i > 0) RowDivider(start = IconRowInset)
                        WalletListItem(
                            headline = { Text(category.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leading = { CategoryIcon(category) },
                            trailing = { RollingAmount(sum, format::money, MaterialTheme.typography.titleSmall.figures(), name = "filed-${category.id}") },
                        )
                    }
                }
            }
        }
        state.payday?.let {
            WalletPanel(Modifier.fillMaxWidth()) {
                FactRow(stringResource(R.string.feature_check_left_until, format.date(it.until, "MMMd")), format.money(it.left), color = if (it.left < 0) colors.danger else colors.text)
            }
        }
    }
}

/** A tick that's drawn as it arrives. */
@Composable
private fun BigCheck() {
    val here = LocalInspectionMode.current
    val pop = remember { Animatable(if (here) 1f else 0f) }
    val tick = remember { Animatable(if (here) 1f else 0f) }
    LaunchedEffect(Unit) {
        launch { pop.animateTo(1f, tween(400, easing = WalletMotion.EmphasizedDecelerate)) }
        tick.animateTo(1f, tween(420, delayMillis = 140, easing = WalletMotion.EmphasizedDecelerate))
    }
    val green = WalletTheme.colors.growFill
    Canvas(
        Modifier.size(84.dp).graphicsLayer {
            val s = 0.6f + 0.4f * pop.value
            scaleX = s
            scaleY = s
            alpha = pop.value
        },
    ) {
        drawCircle(green)
        val unit = size.width / 48f
        val from = Offset(15.5f * unit, 24.5f * unit)
        val low = Offset(21.5f * unit, 30.5f * unit)
        val end = Offset(33f * unit, 18f * unit)
        val short = (low - from).getDistance()
        val long = (end - low).getDistance()
        val drawn = (short + long) * tick.value
        val path = Path().apply {
            moveTo(from.x, from.y)
            val a = (drawn / short).coerceAtMost(1f)
            lineTo(from.x + (low.x - from.x) * a, from.y + (low.y - from.y) * a)
            if (drawn > short) {
                val b = (drawn - short) / long
                lineTo(low.x + (end.x - low.x) * b, low.y + (end.y - low.y) * b)
            }
        }
        if (tick.value > 0f) drawPath(path, Color.White, style = Stroke(3f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
