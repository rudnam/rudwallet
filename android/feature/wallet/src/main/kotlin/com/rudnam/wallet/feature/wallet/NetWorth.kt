package com.rudnam.wallet.feature.wallet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.LineChart
import com.rudnam.wallet.core.designsystem.component.Periods
import com.rudnam.wallet.core.designsystem.component.RollingAmount
import com.rudnam.wallet.core.designsystem.component.Tick
import com.rudnam.wallet.core.designsystem.component.TopBarIconButton
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.bigFigures
import com.rudnam.wallet.core.designsystem.theme.figures
import com.rudnam.wallet.core.model.Worth
import com.rudnam.wallet.core.model.WorthPoint
import com.rudnam.wallet.core.ui.LocalHideAmounts
import com.rudnam.wallet.core.ui.LocalToggleHideAmounts
import com.rudnam.wallet.core.ui.MoneyFormat
import java.time.temporal.ChronoUnit

/** How far back net worth's chart goes. */
internal enum class WorthRange(val label: Int, val over: Int?, val months: Int) {
    Month(R.string.feature_wallet_range_month, R.string.feature_wallet_in_a_month, 1),
    HalfYear(R.string.feature_wallet_range_half_year, R.string.feature_wallet_in_half_a_year, 6),
    Year(R.string.feature_wallet_range_year, R.string.feature_wallet_in_a_year, 12),
    All(R.string.feature_wallet_range_all, null, Int.MAX_VALUE),
}

/** The points of the last months, the last of them what's there now (records not sent yet count already). */
internal fun Worth.pointsIn(range: WorthRange, total: Long): List<WorthPoint> {
    val list = when {
        // Too new for months: its days.
        range == WorthRange.Month || months.size < 3 -> days
        range == WorthRange.All -> months
        else -> months.takeLast(range.months + 1)
    }
    return if (list.isEmpty()) list else list.dropLast(1) + list.last().copy(value = total)
}

/** Whether [points] go all the way back; otherwise they start with the first record. */
internal fun WorthRange.whole(points: Int): Boolean = if (this == WorthRange.Month) points > 28 else points > months

/** At most five labels: days within a month, months within two years, then years. */
internal fun ticksFor(points: List<WorthPoint>, range: WorthRange, format: MoneyFormat): List<Tick> {
    val last = points.lastIndex
    if (range == WorthRange.All && points.size > 24) {
        val years = points.withIndex().filter { it.value.day.monthValue == 1 }.map { Tick(it.index, format.date(it.value.day, "y")) }
        val every = (years.size + 4) / 5
        return years.filterIndexed { i, _ -> i % every == 0 }
    }
    val daily = last > 0 && ChronoUnit.DAYS.between(points[0].day, points[last].day) < 40
    // Evenly apart, counted back from now.
    val step = maxOf(1, (last + 3) / 4)
    val ticks = points.indices.filter { (last - it) % step == 0 }.map { Tick(it, format.date(points[it].day, if (daily) "MMMd" else "MMM")) }
    // The first point can fall in the same month as the next: said once.
    return ticks.filterIndexed { i, tick -> tick.label != ticks.getOrNull(i + 1)?.label }
}

/** What the user has, how it changed over the period chosen, and any day of it under the finger. */
@Composable
internal fun NetWorth(total: Long, worth: Worth?, format: MoneyFormat, onSearch: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val type = MaterialTheme.typography
    var range by rememberSaveable { mutableStateOf(WorthRange.Year) }
    var at by remember { mutableStateOf<Int?>(null) }
    val points = remember(worth, range, total) { worth?.pointsIn(range, total).orEmpty() }
    val point = at?.let(points::getOrNull)
    val home = stringResource(R.string.feature_wallet_title)
    Column(modifier.fillMaxWidth().semantics { paneTitle = home }) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.feature_wallet_net_worth), Modifier.semantics { heading() }, style = type.bodyMedium, color = colors.muted)
            HideAmounts()
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TopBarIconButton(WalletIcons.search, stringResource(R.string.feature_wallet_search), onSearch)
                TopBarIconButton(WalletIcons.settings, stringResource(R.string.feature_wallet_settings), onSettings)
            }
        }
        val big = type.displayMedium.bigFigures()
        if (point != null) {
            Text(format.money(point.value), Modifier.padding(horizontal = 4.dp), style = big, maxLines = 1, softWrap = false)
        } else {
            RollingAmount(total, format::money, big, Modifier.padding(horizontal = 4.dp), name = "total")
        }
        // Nothing over time yet (a new wallet): only what there is. While it's on its way, its room is kept.
        if (worth != null && points.size < 2) return@Column
        Text(changeOver(points, point, range, total, format), Modifier.padding(start = 4.dp, end = 4.dp, top = 3.dp), style = type.bodyMedium.figures(), color = colors.muted, maxLines = 1)
        val chart = Modifier.padding(top = 14.dp).fillMaxWidth()
        if (worth == null) {
            Spacer(chart.height(170.dp))
        } else {
            LineChart(remember(points) { points.map { it.value } }, remember(points, format) { ticksFor(points, range, format) }, { at = it }, stringResource(R.string.feature_wallet_net_worth_over_time), chart)
        }
        Periods(
            WorthRange.entries.map { it to stringResource(it.label) },
            range,
            { range = it; at = null },
            stringResource(R.string.feature_wallet_period),
            Modifier.padding(start = 6.dp, top = 8.dp),
        )
    }
}

/** "+¥570,149 in a year"; under a finger, the day it's on. */
@Composable
private fun changeOver(points: List<WorthPoint>, point: WorthPoint?, range: WorthRange, total: Long, format: MoneyFormat) = buildAnnotatedString {
    val colors = WalletTheme.colors
    if (point != null) {
        append(format.date(point.day, "yMMMd"))
    } else if (points.size > 1) {
        val change = total - points.first().value
        withStyle(SpanStyle(color = if (change > 0) colors.positive else colors.text, fontWeight = FontWeight.SemiBold)) { append(format.money(change, signed = true)) }
        append(" ")
        val over = range.over?.takeIf { range.whole(points.size) }
        append(if (over != null) stringResource(over) else stringResource(R.string.feature_wallet_since, format.date(points.first().day, "yMMMd")))
    }
}

/** The eye beside the total: amounts out of sight, on every page. */
@Composable
private fun HideAmounts() {
    val hidden = LocalHideAmounts.current
    val toggle = LocalToggleHideAmounts.current ?: return
    IconButton(onClick = toggle, Modifier.offset(x = (-4).dp).size(48.dp)) {
        LineIcon(
            if (hidden) WalletIcons.eyeOff else WalletIcons.eye,
            contentDescription = stringResource(if (hidden) R.string.feature_wallet_show_amounts else R.string.feature_wallet_hide_amounts),
            tint = WalletTheme.colors.muted,
            size = 19.dp,
        )
    }
}
