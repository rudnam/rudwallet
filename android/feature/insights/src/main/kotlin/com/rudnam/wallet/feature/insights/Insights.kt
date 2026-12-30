package com.rudnam.wallet.feature.insights

import com.rudnam.wallet.core.model.Budget
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.RecurringOverview
import com.rudnam.wallet.core.model.Stats
import com.rudnam.wallet.core.model.Wallet
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToLong

// What Insights works out from the stats, as the website does (web/src/features/stats): the
// trend against the periods before, and where the month is heading.

/** How this period's spending compares with usual. */
enum class Verdict { Usual, More, Less }

/** How far this period is from usual: [away] more or less of the average of the periods before. */
data class Trend(val verdict: Verdict, val away: Long)

/** Within this share of usual, it's about the same. */
private const val USUAL_BAND = 0.02

/**
 * Is this period's spending high? Compared with the average of the periods before that have any
 * records (up to three), each up to the same point; null when none has.
 */
fun trend(now: Stats, past: List<Stats>): Trend? {
    val active = past.filter { it.days.isNotEmpty() }
    if (active.isEmpty()) return null
    val usual = (active.sumOf { it.spent }.toDouble() / active.size).roundToLong()
    val more = now.spent - usual
    return Trend(if (abs(more) <= usual * USUAL_BAND) Verdict.Usual else if (more > 0) Verdict.More else Verdict.Less, abs(more))
}

/** A main category's total; [categoryId] null is what has none. */
data class TallyItem(val categoryId: Long?, val amount: Long)

/** Each main category, its subcategories counted in, the largest first. */
fun tally(now: Stats, kind: CategoryKind): List<TallyItem> =
    now.categories.filter { it.kind == kind && it.amount > 0 }.map { TallyItem(it.categoryId, it.amount) }.sortedByDescending { it.amount }

/** What each of [periods] spent, out of the stats that cover them all. */
fun spentIn(stats: Stats, periods: List<Period>): List<Long> = periods.map { p -> stats.days.filter { it.day >= p.from && it.day < p.to }.sumOf { it.spent } }

/** One budget in a month: what's spent of it and, while the month goes on, the most a day that keeps within it. */
data class BudgetPace(val budget: Budget, val spent: Long, val perDay: Long?) {
    val over: Boolean get() = spent > budget.amount
}

/** Each budget in the month [period]. A main category's budget counts its subcategories. */
fun budgetPaces(now: Stats, budgets: List<Budget>, period: Period, today: LocalDate, wallet: Wallet): List<BudgetPace> {
    val left = period.lengthInDays - period.elapsedDays(today) + 1 // today included
    return budgets.map { b ->
        val spent = now.spentOn(b.categoryId, wallet)
        BudgetPace(b, spent, if (period.ongoing(today) && spent <= b.amount) (b.amount - spent) / left else null)
    }
}

/**
 * Where the month still going is heading. Subscriptions and bills
 * ([recurring], this month's) come once, not every day: the rest of the
 * spending goes on at its rate so far, and they add what they still take.
 * Without them, all of it goes on at the rate so far.
 */
fun heading(now: Stats, period: Period, today: LocalDate, recurring: RecurringOverview? = null): Long {
    val days = period.elapsedDays(today)
    val len = period.lengthInDays
    val month = recurring?.month?.takeIf { it.start == period.from } ?: return (now.spent.toDouble() / days * len).roundToLong()
    return ((now.spent - month.paid).coerceAtLeast(0).toDouble() / days * len).roundToLong() + month.paid + month.upcoming
}
