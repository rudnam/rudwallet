package com.rudnam.wallet.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.pow
import kotlin.math.roundToLong

/** What fills a goal: everything the user has, one account's balance, or what they put aside for it. */
enum class GoalFollows(val apiName: String) {
    SetAside("set_aside"),
    Account("account"),
    Worth("worth"),
    ;

    companion object {
        fun from(apiName: String) = entries.firstOrNull { it.apiName == apiName } ?: SetAside
    }
}

/** A goal as it's saved (POST and PUT /api/goals). */
data class GoalInput(
    val name: String,
    val icon: String,
    val amount: Long,
    val follows: GoalFollows,
    /** The account it follows, for [GoalFollows.Account]. */
    val accountId: Long?,
    /** Put towards it each month (not for [GoalFollows.Worth], which grows by the plan's saving). */
    val monthly: Long,
    /** The day of the month it's put aside by itself; null: by hand. */
    val addDay: Int?,
    /** The money is gone once it's reached (a car), rather than kept. */
    val spends: Boolean,
    val done: Boolean = false,
)

data class Goal(
    val id: Long,
    val name: String,
    val icon: String,
    val amount: Long,
    val follows: GoalFollows,
    val accountId: Long?,
    val monthly: Long,
    val addDay: Int?,
    val nextAdd: LocalDate?,
    val spends: Boolean,
    val doneAt: Instant?,
    val saved: Long,
    /** The month it's all there at this rate; null if it never is, or already is. */
    val ready: YearMonth?,
    /** Net worth that month. */
    val worthThen: Long?,
    /** What was put aside, newest first. */
    val deposits: List<Deposit>,
) {
    data class Deposit(val id: Long, val amount: Long, val at: Instant)

    val done: Boolean get() = doneAt != null

    /** All of it is there. */
    val reached: Boolean get() = saved >= amount

    /** How much of it is there, 0 to 1. */
    val share: Float get() = if (done) 1f else (saved.toDouble() / amount.coerceAtLeast(1)).coerceIn(0.0, 1.0).toFloat()

    val input: GoalInput get() = GoalInput(name, icon, amount, follows, accountId, monthly, addDay, spends, done)

    /** The month it's ready putting [monthly] towards it each month; null if it never is (or in more than 80 years). */
    fun readyAt(monthly: Long, now: YearMonth): YearMonth? {
        val left = amount - saved
        if (left <= 0) return now
        if (monthly <= 0) return null
        // This month's share is still to come, or the first is next month's.
        val soon = if (nextAdd != null && YearMonth.from(nextAdd) == now) 1 else 0
        val months = (left + monthly - 1) / monthly - soon
        return if (months > MAX_MONTHS) null else now.plusMonths(months)
    }

    internal companion object {
        /** Later than this it isn't counted as reached; the server stops there too. */
        const val MAX_MONTHS = 80 * 12
    }
}

/** What the years ahead are worked out from. */
data class PlanSettings(
    /** Saved each month in all; null: [usual]. */
    val monthly: Long?,
    /** What the last months kept on average. */
    val usual: Long,
    /** Yearly growth in hundredths of a percent (300 is 3%). */
    val growth: Int,
    val birthYear: Int?,
) {
    val saving: Long get() = monthly ?: usual

    /** The user's age in [month]'s year, once they've said when they were born. */
    fun ageIn(month: YearMonth): Int? = birthYear?.let { month.year - it }
}

data class Plan(
    val settings: PlanSettings,
    /** The next to be ready first, then those that never are, then the done ones. */
    val goals: List<Goal>,
    /** What the user had, a point a month; the last is now. */
    val past: List<WorthPoint>,
    /** What they'll have, from this month on; further apart as the years go by. */
    val ahead: List<Ahead>,
) {
    data class Ahead(val month: YearMonth, val value: Long)

    /** What saving [monthly] and growing by [growth] a year (as in [PlanSettings]) would come to: when each goal that follows net worth is ready (null: never), and what there is in ten years. */
    data class Outlook(val ready: Map<Long, YearMonth?>, val inTenYears: Long)

    /** The server's own reckoning (internal/goals/plan.go, ahead), done here so it follows a slider. */
    fun outlook(monthly: Long, growth: Int, now: YearMonth): Outlook {
        val rate = (1 + growth / 10_000.0).pow(1.0 / 12)
        val open = goals.filter { !it.done && !it.reached }
        val ready = open.filter { it.follows == GoalFollows.Worth }.associateTo(LinkedHashMap<Long, YearMonth?>()) { it.id to null }
        // What the other goals take when they're reached; their dates don't depend on the plan.
        val spent = HashMap<YearMonth, Long>()
        for (g in open) if (g.spends && g.id !in ready && g.ready != null) spent.merge(g.ready, g.amount, Long::plus)
        var value = (past.lastOrNull()?.value ?: 0).toDouble()
        var inTenYears = value
        for (n in 0..Goal.MAX_MONTHS) {
            // Money owed doesn't shrink by itself.
            if (n > 0) value = minOf((if (value > 0) value * rate else value) + monthly, 1e15)
            if (n == 120) inTenYears = value
            val month = now.plusMonths(n.toLong())
            for (g in open) if (g.id in ready && ready[g.id] == null && value >= g.amount) ready[g.id] = month
            value -= spent[month] ?: 0
        }
        return Outlook(ready, inTenYears.roundToLong())
    }
}

data class WorthPoint(val day: LocalDate, val value: Long)

/** Net worth over time: the last 30 days, and a point a month since the first record. The last of both is now. */
data class Worth(val days: List<WorthPoint>, val months: List<WorthPoint>)

/** How many years from now a month is. */
fun YearMonth.yearsFrom(now: YearMonth): Float = ChronoUnit.MONTHS.between(now, this).coerceAtLeast(0) / 12f
