package com.rudnam.wallet.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.model.Goal
import com.rudnam.wallet.core.model.PlanSettings
import java.text.NumberFormat
import java.time.YearMonth
import java.util.Locale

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
fun percent(goal: Goal): String = percentText(goal.percent, LocalLocale.current.platformLocale)

/** How far it's come, in whole percent: 100 only once it's there. */
val Goal.percent: Int
    get() = if (done || reached) 100 else (share * 100 + 0.0001f).toInt().coerceAtMost(99)

fun percentText(percent: Int, locale: Locale): String = NumberFormat.getPercentInstance(locale).format(percent / 100.0)
