package com.rudnam.wallet.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.PlanSettings
import java.text.NumberFormat
import java.time.YearMonth

/** A goal's icon; a piggy bank for one the app doesn't know. */
fun goalGlyph(icon: String): String = WalletIcons.glyph(icon) ?: WalletIcons.glyphs.getValue("savings")

/** "Aug 2027", and for years away just the year, with the user's age then. */
@Composable
fun whenReady(month: YearMonth, settings: PlanSettings, format: MoneyFormat, now: YearMonth = YearMonth.now()): String {
    if (month < now.plusMonths(36)) return format.date(month.atDay(1), "yMMM")
    val year = format.date(month.atDay(1), "y")
    val age = settings.ageIn(month) ?: return year
    return stringResource(R.string.core_ui_year_age, year, age)
}

/** "43%"; never 100% before it's all there. */
@Composable
fun percent(goal: Goal): String {
    val share = if (goal.done || goal.reached) 1f else goal.share.coerceAtMost(0.99f)
    return NumberFormat.getPercentInstance(LocalLocale.current.platformLocale).format((share * 100).toInt() / 100.0)
}
