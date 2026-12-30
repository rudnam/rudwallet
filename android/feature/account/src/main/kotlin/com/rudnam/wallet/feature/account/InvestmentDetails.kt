package com.rudnam.wallet.feature.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.LineChart
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.Rows
import com.rudnam.wallet.core.designsystem.component.Tick
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.ValuePoint
import com.rudnam.wallet.core.ui.AmountFigure
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.R as UiR
import java.time.LocalDate

/** What was put into an investment account and what it gained; on the day pointed at in the chart ([point]), what they were then. */
@Composable
internal fun PutInAndGain(state: AccountUiState.Ready, point: ValuePoint?, format: MoneyFormat) {
    val worth = state.investments
    val colors = WalletTheme.colors
    val gain = if (point != null) point.value - point.putIn else worth?.gain
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Figures {
            AmountFigure(stringResource(UiR.string.core_ui_put_in), point?.putIn ?: worth?.putIn, format)
            AmountFigure(stringResource(R.string.feature_account_gain), gain, format, signed = true, color = if (gain != null && gain > 0) colors.positive else colors.text)
        }
        if (state.investmentsOffline) Text(stringResource(R.string.feature_account_unreachable), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.muted)
    }
}

/** An investment account's value, day by day, against what had been put in. */
@Composable
internal fun ValueOverTime(history: List<ValuePoint>, format: MoneyFormat, onPoint: (Int?) -> Unit) {
    LineChart(
        values = remember(history) { history.map { it.value } },
        ticks = remember(history, format) { ticksFor(history.map { it.day }, format) },
        onPoint = onPoint,
        description = stringResource(R.string.feature_account_value_chart),
        against = remember(history) { history.map { it.putIn } },
    )
}

/** Where the months start under the line, or the first and last day within one; years once there are many. At most five. */
internal fun ticksFor(days: List<LocalDate>, format: MoneyFormat): List<Tick> {
    val starts = days.indices.filter { it > 0 && days[it].month != days[it - 1].month }
    if (starts.isEmpty()) return if (days.size < 2) emptyList() else listOf(0, days.lastIndex).map { Tick(it, format.date(days[it], "MMMd")) }
    val long = starts.size > 24
    val shown = if (long) starts.filter { days[it].monthValue == 1 } else starts
    val every = (shown.size + 4) / 5
    return shown.filterIndexed { n, _ -> n % every == 0 }.map { Tick(it, format.date(days[it], if (long) "y" else "MMM")) }
}

/** What the account holds, a row each, and Add fund. */
@Composable
internal fun Funds(state: AccountUiState.Ready, format: MoneyFormat, onOpen: (Fund) -> Unit, onAdd: () -> Unit) {
    WalletPanel(Modifier.fillMaxWidth()) {
        val funds = state.wallet.fundsIn(state.account.id)
        Rows(funds, { it.id }) { fund ->
            WalletListItem(
                headline = { Text(fund.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.clickable { onOpen(fund) },
                trailing = { Text(format.money(fund.value), style = MaterialTheme.typography.titleSmall.figures(), maxLines = 1) },
            )
        }
        if (funds.isNotEmpty()) RowDivider()
        WalletListItem(
            headline = { Text(stringResource(UiR.string.core_ui_add_fund), style = MaterialTheme.typography.bodyMedium, color = WalletTheme.colors.muted) },
            modifier = Modifier.clickable(onClick = onAdd),
        )
    }
}
