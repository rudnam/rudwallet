package com.rudnam.wallet.feature.insights

import com.rudnam.wallet.core.model.Budget
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.RecurringOverview
import com.rudnam.wallet.core.model.Stats
import com.rudnam.wallet.core.model.Wallet
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// What Insights works out from the stats: the trend against the periods
// before, where the month is heading, and the chart's running totals. Plain
// functions; the first two as the website works them out (web/src/features/stats).

/** How this period's spending compares with usual. */
enum class Verdict { Usual, More, Less }

sealed interface Trend {
    /** None of the periods before has records yet. */
    data object NotEnough : Trend

    data class Compared(
        val verdict: Verdict,
        /** How far from usual, in percent (always positive). */
        val percent: Int,
        val spent: Long,
        /** The average of [periods] periods before, each up to the same point. */
        val usual: Long,
        val periods: Int,
    ) : Trend
}

/** Within this share of usual counts as "about usual". */
private const val USUAL_BAND = 0.1

/**
 * Is this period's spending high? Compared with the average of the periods
 * before that have any records (up to three), each up to the same point.
 */
fun trend(now: Stats, past: List<Stats>): Trend {
    val active = past.filter { it.days.isNotEmpty() }
    if (active.isEmpty()) return Trend.NotEnough
    val usual = (active.sumOf { it.spent }.toDouble() / active.size).roundToLong()
    val ratio = when {
        usual > 0 -> now.spent.toDouble() / usual - 1
        now.spent > 0 -> 1.0
        else -> 0.0
    }
    val verdict = when {
        abs(ratio) <= USUAL_BAND -> Verdict.Usual
        ratio > 0 -> Verdict.More
        else -> Verdict.Less
    }

    return Trend.Compared(
        verdict = verdict,
        percent = (abs(ratio) * 100).roundToInt(),
        spent = now.spent,
        usual = usual,
        periods = active.size,
    )
}

/** A main category's total, and what it [usual]ly comes to by this point (0 with nothing to compare with). */
data class TallyItem(val categoryId: Long?, val amount: Long, val usual: Long)

/**
 * Each main category, its subcategories counted in, the largest first; then
 * the ones that usually have something by now and don't yet.
 */
fun tally(now: Stats, kind: CategoryKind, past: List<Stats>): List<TallyItem> {
    val active = past.filter { it.days.isNotEmpty() }
    val usualBy = HashMap<Long?, Double>()
    for (s in active) for (c in s.categories) {
        if (c.kind == kind) usualBy.merge(c.categoryId, c.amount.toDouble() / active.size, Double::plus)
    }
    val nowBy = now.categories.filter { it.kind == kind }.associate { it.categoryId to it.amount }
    val all = (usualBy.keys + nowBy.keys).map { TallyItem(it, nowBy[it] ?: 0, (usualBy[it] ?: 0.0).roundToLong()) }
    // Something bought once in a while isn't missed.
    val enough = all.sumOf { it.usual } * 0.02
    return all.filter { it.amount > 0 || it.usual > enough }.sortedWith(compareByDescending(TallyItem::amount).thenByDescending(TallyItem::usual))
}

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

/**
 * The chart: spending added up day by day, against the usual pace.
 * [usual] is the average of the periods before, each added up the same way,
 * of those with records by this point (as [trend] counts them), so on the
 * last day so far it's the trend's usual; null when none has.
 */
data class Pace(val days: List<LocalDate>, val spent: List<Long>, val usual: List<Long>?, val periods: Int) {
    /** One point per day so far: all of them once the period is over. */
    val sofar: Int get() = spent.size
}

/**
 * The running totals of [now], the period up to [today], and of [earlier],
 * the periods just before it, newest first, each up to as many days as this
 * one has (a shorter one stays at its total).
 */
fun pace(period: Period, today: LocalDate, now: Stats, earlier: List<Stats>): Pace {
    val len = period.lengthInDays
    val elapsed = period.elapsedDays(today)
    fun totals(from: LocalDate, stats: Stats): LongArray {
        val t = LongArray(len)
        for (d in stats.days) {
            val i = ChronoUnit.DAYS.between(from, d.day).toInt()
            if (i in 0 until len) t[i] += d.spent
        }
        for (i in 1 until len) t[i] += t[i - 1]
        return t
    }
    val before = earlier.mapIndexedNotNull { n, s ->
        val from = period.shift(-(n + 1)).from
        if (s.days.any { ChronoUnit.DAYS.between(from, it.day) in 0 until elapsed }) totals(from, s) else null
    }
    return Pace(
        days = (0 until len).map { period.from.plusDays(it.toLong()) },
        spent = totals(period.from, now).take(elapsed),
        usual = if (before.isEmpty()) null else (0 until len).map { i -> (before.sumOf { it[i] }.toDouble() / before.size).roundToLong() },
        periods = before.size,
    )
}
