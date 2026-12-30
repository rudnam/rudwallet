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

/** One subcategory's share of its main category (or direct records on the main category when [general]). */
data class TallySubItem(val categoryId: Long, val amount: Long, val general: Boolean = false)

/** A main category's total; [categoryId] null is what has none. [subs] is non-empty when subcategories have activity. */
data class TallyItem(val categoryId: Long?, val amount: Long, val subs: List<TallySubItem> = emptyList())

/** Each main category, its subcategories counted in, the largest first. */
fun tally(now: Stats, kind: CategoryKind, wallet: Wallet): List<TallyItem> {
    class Bucket {
        var amount: Long = 0
        var direct: Long = 0
        val subs = LinkedHashMap<Long, Long>()
    }
    val byMain = LinkedHashMap<Long?, Bucket>()
    for (c in now.categories) {
        if (c.kind != kind || c.amount <= 0) continue
        val mainId = wallet.mainCategoryId(c.categoryId)
        val bucket = byMain.getOrPut(mainId) { Bucket() }
        bucket.amount += c.amount
        if (c.categoryId != null && c.categoryId != mainId) {
            bucket.subs[c.categoryId] = (bucket.subs[c.categoryId] ?: 0L) + c.amount
        } else if (c.categoryId != null) {
            bucket.direct += c.amount
        }
    }
    return byMain.entries.mapNotNull { (mainId, bucket) ->
        if (bucket.amount <= 0) return@mapNotNull null
        val subs = if (mainId != null && bucket.subs.isNotEmpty()) {
            buildList {
                for ((subId, amount) in bucket.subs) add(TallySubItem(subId, amount))
                if (bucket.direct > 0) add(TallySubItem(mainId, bucket.direct, general = true))
            }.sortedByDescending { it.amount }
        } else {
            emptyList()
        }
        TallyItem(mainId, bucket.amount, subs)
    }.sortedByDescending { it.amount }
}

/** What each of [periods] spent, out of the stats that cover them all. */
fun spentIn(stats: Stats, periods: List<Period>): List<Long> = periods.map { p -> stats.days.filter { it.day >= p.from && it.day < p.to }.sumOf { it.spent } }

/** One budget in a month, and what's spent of it. */
data class BudgetPace(val budget: Budget, val spent: Long) {
    val over: Boolean get() = spent > budget.amount
}

/** Each budget, in the month [now] is of. A main category's budget counts its subcategories. */
fun budgetPaces(now: Stats, budgets: List<Budget>, wallet: Wallet): List<BudgetPace> = budgets.map { BudgetPace(it, now.spentOn(it.categoryId, wallet)) }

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
