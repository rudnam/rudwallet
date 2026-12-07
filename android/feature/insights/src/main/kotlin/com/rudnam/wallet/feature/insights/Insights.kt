package com.rudnam.wallet.feature.insights

import com.rudnam.wallet.core.model.Budget
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.RecurringOverview
import com.rudnam.wallet.core.model.Stats
import com.rudnam.wallet.core.model.Wallet
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// What Insights works out from the stats: the trend against the periods
// before, where the month is heading, and the chart's running totals. Plain
// functions; the first two as the website works them out (web/src/features/stats).

/** How this period's spending compares with usual. */
enum class Verdict { Usual, More, Less }

/** A category that moved against its own usual: [categoryId] null is "no category". */
data class Mover(val categoryId: Long?, val amount: Long, val before: Long) {
    val diff: Long get() = amount - before
}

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
        /** Spending as a share of income, in percent; null without income. */
        val shareOfIncome: Int?,
        val income: Long,
        val higher: List<Mover>,
        val lower: List<Mover>,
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

    // Categories that moved most against their own usual.
    val usualBy = HashMap<Long?, Double>()
    for (s in active) for (c in s.categories) {
        if (c.kind == CategoryKind.Expense) usualBy.merge(c.categoryId, c.amount.toDouble() / active.size, Double::plus)
    }
    val nowBy = now.categories.filter { it.kind == CategoryKind.Expense }.associate { it.categoryId to it.amount }
    // Ignore changes too small to matter: under 5% of usual spending.
    val floor = maxOf(usual * 0.05, 1.0)
    val moves = (usualBy.keys + nowBy.keys).map { k -> Mover(k, nowBy[k] ?: 0, (usualBy[k] ?: 0.0).roundToLong()) }
        .filter { abs(it.diff) >= floor && (it.before == 0L || abs(it.diff).toDouble() / it.before > 0.25) }

    return Trend.Compared(
        verdict = verdict,
        percent = (abs(ratio) * 100).roundToInt(),
        spent = now.spent,
        usual = usual,
        periods = active.size,
        shareOfIncome = if (now.income > 0) (now.spent.toDouble() / now.income * 100).roundToInt() else null,
        income = now.income,
        higher = moves.filter { it.diff > 0 }.sortedByDescending { it.diff }.take(3),
        lower = moves.filter { it.diff < 0 }.sortedBy { it.diff }.take(3),
    )
}

/** One budget in the month still going: the most a day that keeps within it, against the rate so far. */
data class BudgetPace(val budget: Budget, val spent: Long, val allowedPerDay: Long, val perDayNow: Long) {
    val over: Boolean get() = spent >= budget.amount

    /** Spending faster than the budget allows. */
    val tooFast: Boolean get() = !over && perDayNow > allowedPerDay
}

/**
 * The rest of the month still going: where its spending is heading, and each
 * budget's pace. [upcoming] is what subscriptions and bills still take this
 * month, null when none are tracked; [tracked] how many are.
 */
data class MonthAhead(val heading: Long, val daysLeft: Int, val budgets: List<BudgetPace>, val upcoming: Long? = null, val tracked: Int = 0)

/**
 * Where the month is heading, and what each budget allows a day. A main
 * category's budget counts its subcategories. Subscriptions and bills
 * ([recurring], this month's) come once, not every day: the rest of the
 * spending goes on at its rate so far, and they add what they still take.
 * Without them, all of it goes on at the rate so far.
 */
fun monthAhead(
    now: Stats,
    budgets: List<Budget>,
    period: Period,
    today: LocalDate,
    wallet: Wallet,
    recurring: RecurringOverview? = null,
): MonthAhead {
    val days = period.elapsedDays(today)
    val len = period.lengthInDays
    val left = len - days + 1 // today included
    val month = recurring?.month?.takeIf { it.start == period.from }
    val heading = if (month != null) {
        ((now.spent - month.paid).coerceAtLeast(0).toDouble() / days * len).roundToLong() + month.paid + month.upcoming
    } else {
        (now.spent.toDouble() / days * len).roundToLong()
    }
    return MonthAhead(
        heading = heading,
        upcoming = month?.upcoming,
        tracked = recurring?.expensesTracked ?: 0,
        daysLeft = left,
        budgets = budgets.map { b ->
            val spent = now.spentOn(b.categoryId, wallet)
            BudgetPace(b, spent, floor((b.amount - spent).toDouble() / left).toLong(), (spent.toDouble() / days).roundToLong())
        },
    )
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
