package com.rudnam.wallet.core.ui

import com.rudnam.wallet.core.model.Account
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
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
 * Records as the app lists them: a heading per day with its net (none when
 * nothing that day is confirmed, rather than ¥0; or, without [totals], ever), and its rows.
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
    for (day in records.byDay()) {
        item(key = "day-${day.first().id}", contentType = "day") {
            DayGroup(day, wallet, format, onOpen, now, selected, onToggle, detail, totals, Modifier.animateItem().then(modifier))
        }
    }
}

@Composable
private fun DayGroup(
    day: List<Transaction>,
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
    Column(modifier) {
        DayHeading(day, format, now, totals)
        WalletPanel(Modifier.fillMaxWidth()) {
            day.forEachIndexed { i, t ->
                if (i > 0) RowDivider()
                RecordRow(t, wallet, format, chosen = selected?.let { t.id in it }, detail = detail) { if (selected != null) onToggle(t) else onOpen(t) }
            }
        }
    }
}

@Composable
private fun DayHeading(day: List<Transaction>, format: MoneyFormat, now: Instant, totals: Boolean) {
    val net = day.sumOf { it.signedAmount }
    val style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth().padding(bottom = 2.dp).semantics(mergeDescendants = true) {}) {
        Text(
            format.day(day.first().occurredAt, stringResource(R.string.core_ui_today), stringResource(R.string.core_ui_yesterday), now),
            Modifier.weight(1f),
            style = style,
            color = WalletTheme.colors.muted,
        )
        if (totals && net != 0L) Text(format.money(net, signed = true), style = style.figures(), color = WalletTheme.colors.muted)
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
        t.kind == TransactionKind.Transfer -> stringResource(R.string.core_ui_transfer_from, account?.name ?: "?")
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
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                // Added on this phone and not on the server yet (or refused by it).
                when (t.pending) {
                    is Pending.Refused -> Badge(stringResource(R.string.core_ui_refused), colors.attentionSoft, colors.attention)
                    Pending.Waiting -> Badge(stringResource(R.string.core_ui_not_sent), colors.sunken, colors.muted)
                    null -> Unit
                }
            }
        },
        supporting = if (subtitle == null && t.tags.isEmpty()) null else ({
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = if (waiting) colors.attention else colors.muted)
                if (t.tags.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (tag in t.tags) {
                            Surface(shape = CircleShape, color = colors.sunken) {
                                Text("#$tag", Modifier.padding(horizontal = 7.dp), style = MaterialTheme.typography.labelSmall, color = colors.muted)
                            }
                        }
                    }
                }
            }
        }),
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    amount,
                    style = MaterialTheme.typography.titleSmall.figures(),
                    color = when (t.kind) {
                        TransactionKind.Income -> colors.positive
                        TransactionKind.Transfer -> colors.muted
                        TransactionKind.Expense -> colors.text
                    },
                    maxLines = 1,
                )
                when (detail) {
                    RecordDetail.Time -> Text(format.time(t.occurredAt), style = MaterialTheme.typography.bodySmall.figures(), color = colors.muted, maxLines = 1)
                    RecordDetail.Account -> account?.let { AccountName(it) }
                    RecordDetail.Fund -> Unit
                }
            }
        },
    )
}

/** An account beside a record: its card, tiny, and its name. */
@Composable
fun AccountName(account: Account, modifier: Modifier = Modifier, name: String = account.name) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        MiniCard(account)
        Text(name, style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Badge(text: String, background: Color, ink: Color) {
    Surface(shape = CircleShape, color = background) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
    }
}

/** What a record's row shows under its amount; [Fund], an investment account's own page, nothing: its rows name the fund. */
enum class RecordDetail { Account, Time, Fund }
