package com.rudnam.wallet.feature.wallet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.rudnam.wallet.core.designsystem.component.ListLeadingGap
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Account
import com.rudnam.wallet.core.ui.AccountMark
import com.rudnam.wallet.core.ui.AccountMarkShape
import com.rudnam.wallet.core.ui.AccountRowInset
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.accountBalanceKey
import com.rudnam.wallet.core.ui.accountCardKey
import com.rudnam.wallet.core.ui.sharedBounds
import com.rudnam.wallet.core.ui.sharedText
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The accounts and what's in each. Tapping one opens it. Holding one lifts it (a detent),
 * dragging moves it through the list (a tick at each place), and letting go keeps the new
 * order ([onReorder]).
 */
@Composable
internal fun AccountList(accounts: List<Account>, format: MoneyFormat, onOpen: (Account) -> Unit, onReorder: (List<Long>) -> Unit) {
    if (accounts.isEmpty()) return
    val byId = accounts.associateBy { it.id }
    val ids = accounts.map { it.id }
    // The gesture reads it directly (it's state), so each move sees the last one even between frames.
    var order by remember(ids) { mutableStateOf(ids) }
    var lifted by remember { mutableStateOf<Long?>(null) }
    var from by remember { mutableIntStateOf(0) }
    var dragged by remember { mutableFloatStateOf(0f) }
    val open by rememberUpdatedState(onOpen)
    val reorder by rememberUpdatedState(onReorder)
    val haptics = rememberHaptics()
    val type = MaterialTheme.typography
    // Taller with a larger font.
    val rowHeight = with(LocalDensity.current) { maxOf(58.dp, type.titleSmall.lineHeight.toDp() + 24.dp) }
    val step = with(LocalDensity.current) { rowHeight.toPx() }
    val label = stringResource(R.string.feature_wallet_accounts)
    val colors = WalletTheme.colors

    WalletPanel(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(rowHeight * order.size).semantics { contentDescription = label }) {
            order.forEachIndexed { i, id ->
                val account = byId[id] ?: return@forEachIndexed
                key(id) {
                    val held = lifted == id
                    val top = remember { Animatable(i * step) }
                    val scope = rememberCoroutineScope()
                    // Under the finger it goes where the finger does; let go, it settles from there.
                    LaunchedEffect(i, held, step) { if (!held) top.animateTo(i * step) }
                    val scale by animateFloatAsState(if (held) 1.02f else 1f, label = "account-scale")
                    val lift by animateDpAsState(if (held) 10.dp else 0.dp, label = "account-lift")
                    val spoken = "${account.name}, ${format.money(account.balance)}"
                    var pressed by remember { mutableStateOf(false) }
                    val press by animateFloatAsState(if (pressed && !held) 1f else 0f, label = "account-press")
                    Box(
                        Modifier
                            .zIndex(if (held) 2f else if (lift > 0.dp) 1f else 0f)
                            .offset { IntOffset(0, top.value.roundToInt()) }
                            .scale(scale)
                            .fillMaxWidth()
                            .height(rowHeight)
                            .then(if (lift > 0.dp) Modifier.shadow(lift, MaterialTheme.shapes.small).background(colors.raised, MaterialTheme.shapes.small) else Modifier)
                            .clearAndSetSemantics {
                                contentDescription = spoken
                                role = Role.Button
                                onClick { open(account); true }
                            }
                            // Tapping and holding are handled here together: a row's own click would claim the
                            // press first, and holding could then never lift it. TalkBack gets the tap as an action.
                            .pointerInput(id) {
                                detectTapGestures(
                                    onPress = {
                                        pressed = true
                                        tryAwaitRelease()
                                        pressed = false
                                    },
                                    onTap = { open(account) },
                                )
                            }
                            .pointerInput(id, ids) {
                                if (ids.size < 2) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        lifted = id
                                        from = order.indexOf(id)
                                        dragged = 0f
                                        haptics.threshold()
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragged += amount.y
                                        val y = from * step + dragged
                                        scope.launch { top.snapTo(y) }
                                        val now = order.indexOf(id)
                                        val slot = (from + dragged / step).roundToInt().coerceIn(0, order.lastIndex)
                                        if (slot != now) {
                                            order = order.toMutableList().apply { add(slot, removeAt(now)) }
                                            haptics.select()
                                        }
                                    },
                                    onDragEnd = {
                                        lifted = null
                                        if (order != ids) reorder(order)
                                    },
                                    onDragCancel = {
                                        lifted = null
                                        order = ids
                                    },
                                )
                            },
                    ) {
                        // Out of the way while a row moves over it.
                        val line by animateFloatAsState(if (i > 0 && lifted == null) 1f else 0f, label = "account-line")
                        if (line > 0f) RowDivider(Modifier.align(Alignment.TopStart).alpha(line), start = AccountRowInset)
                        Row(
                            Modifier.fillMaxSize().background(colors.actionSoft.copy(alpha = colors.actionSoft.alpha * press)).padding(horizontal = PageMargin),
                            horizontalArrangement = Arrangement.spacedBy(ListLeadingGap),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Opening the account, its mark and its balance travel to the top of its page, and back.
                            AccountMark(account, Modifier.sharedBounds(accountCardKey(id), AccountMarkShape))
                            Text(account.name, Modifier.weight(1f), style = type.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            RollingAmount(account.balance, format::money, type.titleSmall.figures(), Modifier.sharedText(accountBalanceKey(id)), name = "account-$id")
                        }
                    }
                }
            }
        }
    }
}
