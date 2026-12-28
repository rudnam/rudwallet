package com.rudnam.wallet.feature.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import com.rudnam.wallet.core.designsystem.component.RowDivider
import com.rudnam.wallet.core.designsystem.component.WalletListItem
import com.rudnam.wallet.core.designsystem.component.WalletPanel
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Fund
import com.rudnam.wallet.core.model.ValuePoint
import com.rudnam.wallet.core.ui.AmountFigure
import com.rudnam.wallet.core.ui.MoneyFormat
import com.rudnam.wallet.core.ui.PaceChart
import java.time.LocalDate
import com.rudnam.wallet.core.ui.R as UiR

/** What an investment account gained, and what was put into it. */
@Composable
internal fun GainAndPutIn(state: AccountUiState.Ready, format: MoneyFormat) {
    val worth = state.investments
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            val up = worth != null && worth.gain > 0
            AmountFigure(stringResource(R.string.feature_account_gain), worth?.gain, format, signed = true, color = if (up) WalletTheme.colors.positive else WalletTheme.colors.text)
            AmountFigure(stringResource(UiR.string.core_ui_put_in), worth?.putIn, format)
        }
        if (state.investmentsOffline) Text(stringResource(R.string.feature_account_unreachable), style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted)
    }
}

/** An investment account's value, day by day, against what had been put in. */
@Composable
internal fun ValueOverTime(history: List<ValuePoint>, format: MoneyFormat) {
    val days = remember(history) { history.map { it.day } }
    PaceChart(
        days = days.size,
        now = remember(history) { history.map { it.value } },
        against = remember(history) { history.map { it.putIn } },
        labelFor = { format.date(days[it], if (days[it].year == days.last().year) "EEEMMMd" else "EEEyMMMd") },
        tick = { i, dayDp -> tickAt(days, i, dayDp)?.let { format.date(days[i], it) } },
        tell = { format.money(history[it].value) + " (" + format.money(history[it].value - history[it].putIn, signed = true) + ")" },
        compact = format::compact,
        nowKey = stringResource(R.string.feature_account_value),
        againstKey = stringResource(UiR.string.core_ui_put_in),
        description = stringResource(R.string.feature_account_value_chart),
        hint = stringResource(R.string.feature_account_value_hint),
        endsToday = true,
    )
}

/**
 * How day [i] is written under the chart, or null for none: each month's name
 * where it starts (every second, third... where they don't all fit, and only
 * years once those are a year apart), or, within one month, its first and
 * last day.
 */
internal fun tickAt(days: List<LocalDate>, i: Int, dayDp: Float): String? {
    fun starts(j: Int) = j > 0 && days[j].month != days[j - 1].month
    if (days.indices.none(::starts)) return if (i == 0 || i == days.lastIndex) "MMMd" else null
    if (!starts(i)) return null
    val every = listOf(1, 2, 3, 6, 12, 24).find { it * 30 * dayDp >= MONTH_DP } ?: 60
    if ((days[i].year * 12 + days[i].monthValue - 1) % every != 0) return null
    return if (every < 12) "MMM" else "y"
}

/** The room a month's name takes under the chart. */
private const val MONTH_DP = 44

/** What the account holds, a row each, and Add fund. */
@Composable
internal fun Funds(state: AccountUiState.Ready, format: MoneyFormat, onOpen: (Fund) -> Unit, onAdd: () -> Unit) {
    WalletPanel(Modifier.fillMaxWidth()) {
        for (fund in state.wallet.fundsIn(state.account.id)) {
            WalletListItem(
                headline = { Text(fund.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.clickable { onOpen(fund) },
                trailing = { Text(format.money(fund.value), style = MaterialTheme.typography.titleSmall.figures(), maxLines = 1) },
            )
            RowDivider()
        }
        WalletListItem(
            headline = { Text(stringResource(UiR.string.core_ui_add_fund), style = MaterialTheme.typography.bodyMedium, color = WalletTheme.colors.muted) },
            modifier = Modifier.clickable(onClick = onAdd),
        )
    }
}
