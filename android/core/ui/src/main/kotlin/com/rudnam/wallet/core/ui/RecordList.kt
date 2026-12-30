package com.rudnam.wallet.core.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.IconRowInset
import com.rudnam.wallet.core.designsystem.component.PageMargin
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Pending
import com.rudnam.wallet.core.model.Transaction
import com.rudnam.wallet.core.model.TransactionKind
import com.rudnam.wallet.core.model.Wallet
import java.time.Instant
import java.time.ZoneId

/** Records grouped by local day, newest first, keeping the order they came in. */
fun List<Transaction>.byDay(zone: ZoneId = ZoneId.systemDefault()): List<List<Transaction>> {
    val days = mutableListOf<MutableList<Transaction>>()
    for (t in this) {
        val day = t.occurredAt.atZone(zone).toLocalDate()
        val last = days.lastOrNull()
        if (last != null && last.first().occurredAt.atZone(zone).toLocalDate() == day) last.add(t) else days.add(mutableListOf(t))
    }
    return days
}

/**
 * Records as the app lists them, in one group: a heading per day with its net (none when
 * nothing that day is confirmed, rather than ¥0; or, without [totals], ever), and its rows.
 * Each day is an item of its own, so the list they're in puts no space between its items.
 */
fun LazyListScope.recordDays(
    records: List<Transaction>,
    wallet: Wallet,
    format: MoneyFormat,
    onOpen: (Transaction) -> Unit,
    now: Instant = Instant.now(),
    /** While choosing records: the chosen ids. Rows then choose rather than open. */
    selected: Set<Long>? = null,
    onToggle: (Transaction) -> Unit = {},
    /** Under each amount: the account it was paid from, or (on an account's own page) the time. */
    detail: RecordDetail = RecordDetail.Account,
    /** Beside each day, what it came to. */
    totals: Boolean = true,
    /** On each day, after its own animation: e.g. how the records move as the month changes. */
    modifier: Modifier = Modifier,
) {
    val days = records.byDay()
    days.forEachIndexed { i, day ->
        item(key = "day-${day.first().id}", contentType = "day") {
            DayGroup(day, i == 0, i == days.lastIndex, wallet, format, onOpen, now, selected, onToggle, detail, totals, Modifier.animateItem().then(modifier))
        }
    }
}

@Composable
private fun DayGroup(
    day: List<Transaction>,
    first: Boolean,
    last: Boolean,
    wallet: Wallet,
    format: MoneyFormat,
    onOpen: (Transaction) -> Unit,
    now: Instant,
    selected: Set<Long>?,
    onToggle: (Transaction) -> Unit,
    detail: RecordDetail,
    totals: Boolean,
    modifier: Modifier = Modifier,
) {
    val group = MaterialTheme.shapes.medium
    val square = CornerSize(0.dp)
    val shape = group.copy(
        topStart = if (first) group.topStart else square,
        topEnd = if (first) group.topEnd else square,
        bottomStart = if (last) group.bottomStart else square,
        bottomEnd = if (last) group.bottomEnd else square,
    )
    WalletPanel(modifier.fillMaxWidth(), shape = shape) {
        if (!first) RowDivider(Modifier.padding(top = 4.dp), end = PageMargin)
        DayHeading(day, format, now, totals)
        RecordRows(day, wallet, format, selected, detail) { if (selected != null) onToggle(it) else onOpen(it) }
        Spacer(Modifier.height(4.dp))
    }
}

/** Records in one group, whatever their day. One that's new comes in as the others make room for it. */
@Composable
fun RecordGroup(
    records: List<Transaction>,
    wallet: Wallet,
    format: MoneyFormat,
    selected: Set<Long>? = null,
    detail: RecordDetail = RecordDetail.Account,
    onClick: (Transaction) -> Unit,
) {
    WalletPanel(Modifier.fillMaxWidth()) { RecordRows(records, wallet, format, selected, detail, onClick) }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun RecordRows(records: List<Transaction>, wallet: Wallet, format: MoneyFormat, selected: Set<Long>?, detail: RecordDetail, onClick: (Transaction) -> Unit) {
    // The ones here when it was first drawn are just there.
    val first = remember { records.mapTo(mutableSetOf()) { it.id } }
    LookaheadScope {
        Column {
            records.forEachIndexed { i, t ->
                key(t.id) {
                    val shown = remember { Animatable(if (t.id in first) 1f else 0f) }
                    LaunchedEffect(Unit) { shown.animateTo(1f, WalletMotion.fadeIn()) }
                    Column(Modifier.animateBounds(this@LookaheadScope).graphicsLayer { alpha = shown.value }) {
                        if (i > 0) RowDivider(start = IconRowInset)
                        RecordRow(t, wallet, format, chosen = selected?.let { t.id in it }, detail = detail) { onClick(t) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeading(day: List<Transaction>, format: MoneyFormat, now: Instant, totals: Boolean) {
    val net = day.sumOf { it.signedAmount }
    val style = MaterialTheme.typography.bodySmall.copy(color = WalletTheme.colors.muted)
    Row(Modifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 16.dp, bottom = 2.dp).semantics(mergeDescendants = true) {}) {
        Text(
            format.day(day.first().occurredAt, stringResource(R.string.core_ui_today), stringResource(R.string.core_ui_yesterday), now),
            Modifier.weight(1f).alignByBaseline(),
            style = style.copy(fontWeight = FontWeight.Medium),
        )
        if (totals && net != 0L) Text(format.money(net, signed = true), Modifier.alignByBaseline(), style = style)
    }
}

/** One record: its category, what it was, and the amount with the account it was paid from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordRow(
    t: Transaction,
    wallet: Wallet,
    format: MoneyFormat,
    chosen: Boolean? = null,
    detail: RecordDetail = RecordDetail.Account,
    onClick: () -> Unit,
) {
    val colors = WalletTheme.colors
    val category = wallet.category(t.categoryId)
    val account = wallet.account(t.accountId)
    // A transfer into or out of an investment account buys or sells one of its funds.
    val fund = wallet.fund(t.fundId)
    val sold = fund != null && fund.accountId == t.accountId
    val title = when {
        fund != null -> fund.name
        t.kind == TransactionKind.Transfer -> stringResource(R.string.core_ui_transfer_to, wallet.account(t.toAccountId)?.name ?: "?")
        t.payee.isNotEmpty() -> t.payee
        category != null -> category.name
        t.kind == TransactionKind.Income -> stringResource(R.string.core_ui_income)
        else -> stringResource(R.string.core_ui_expense)
    }
    // Waiting for a check and for a category: it says so, in the colour for "needs a look".
    val waiting = !t.confirmed && t.kind != TransactionKind.Transfer && category == null
    val subtitle = when {
        sold -> stringResource(R.string.core_ui_sold)
        fund != null && detail == RecordDetail.Fund -> null
        t.kind == TransactionKind.Transfer && detail == RecordDetail.Time -> stringResource(R.string.core_ui_transfer_from, account?.name ?: "?")
        t.kind == TransactionKind.Transfer -> stringResource(R.string.core_ui_transfer)
        waiting -> stringResource(R.string.core_ui_choose_category)
        else -> category?.name ?: stringResource(R.string.core_ui_no_category)
    }
    val amount = when {
        t.amount == 0L && !t.confirmed -> stringResource(R.string.core_ui_amount_unknown)
        t.kind == TransactionKind.Transfer -> format.money(t.amount)
        t.kind == TransactionKind.Income -> format.money(t.amount, signed = true)
        else -> format.money(-t.amount, signed = true)
    }
    val status = when (t.pending) {
        is Pending.Refused -> stringResource(R.string.core_ui_refused)
        Pending.Waiting -> stringResource(R.string.core_ui_not_sent)
        null -> null
    }
    val spoken = listOfNotNull(title, status, subtitle, amount, account?.name).joinToString(", ")
    WalletListItem(
        modifier = if (chosen != null) {
            Modifier.toggleable(chosen, role = Role.Checkbox) { onClick() }.clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Checkbox
                toggleableState = ToggleableState(chosen)
            }
        } else {
            Modifier.clickable(onClick = onClick).clearAndSetSemantics { contentDescription = spoken }
        },
        selected = chosen == true,
        leading = {
            Crossfade(targetState = chosen, label = "record-leading") { isChosen ->
                if (isChosen != null) {
                    Checkbox(checked = isChosen, onCheckedChange = null)
                } else if (t.kind == TransactionKind.Transfer) {
                    TransferIcon()
                } else {
                    CategoryIcon(category, waiting = waiting)
                }
            }
        },
        headline = {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        supporting = if (subtitle == null && status == null && t.tags.isEmpty()) null else ({
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                // Added on this phone and not on the server yet (or refused by it): said in place of the category.
                (status ?: subtitle)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = if (t.pending is Pending.Refused || status == null && waiting) colors.attention else colors.muted)
                }
                if (t.tags.isNotEmpty()) {
                    Text(t.tags.joinToString(" ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
            }
        }),
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    amount,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (t.kind == TransactionKind.Income) colors.positive else colors.text,
                    maxLines = 1,
                )
                when (detail) {
                    RecordDetail.Time -> Text(format.time(t.occurredAt), style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1)
                    RecordDetail.Account -> account?.let { Text(it.name, Modifier.widthIn(max = 132.dp), style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    RecordDetail.Fund -> Unit
                }
            }
        },
    )
}

/** What a record's row shows under its amount; [Fund], an investment account's own page, nothing: its rows name the fund. */
enum class RecordDetail { Account, Time, Fund }
