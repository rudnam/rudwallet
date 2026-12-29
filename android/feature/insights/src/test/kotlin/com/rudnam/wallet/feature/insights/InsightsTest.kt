package com.rudnam.wallet.feature.insights

import com.rudnam.wallet.core.ui.niceMax
import com.rudnam.wallet.core.model.Budget
import com.rudnam.wallet.core.model.Category
import com.rudnam.wallet.core.model.CategoryKind
import com.rudnam.wallet.core.model.CategoryTotal
import com.rudnam.wallet.core.model.DayTotal
import com.rudnam.wallet.core.model.Recurring
import com.rudnam.wallet.core.model.RecurringInput
import com.rudnam.wallet.core.model.RecurringKind
import com.rudnam.wallet.core.model.RecurringMonth
import com.rudnam.wallet.core.model.RecurringOverview
import com.rudnam.wallet.core.model.Stats
import com.rudnam.wallet.core.testing.SampleWallet
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The periods, trends, month ahead and the chart's running totals. */
class InsightsTest {
    private val today = LocalDate.of(2026, 11, 14) // a Saturday

    private fun stats(spent: Long, vararg categories: Pair<Long?, Long>, income: Long = 0, days: List<DayTotal> = listOf(DayTotal(today, spent, 0))) =
        Stats(spent, income, categories.map { (id, amount) -> CategoryTotal(id, CategoryKind.Expense, amount, 1) }, days)

    @Test
    fun `weeks start on Monday, and months and years on their first day`() {
        assertEquals(Period(Span.Week, LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 16)), Period.at(Span.Week, today))
        assertEquals(Period(Span.Month, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1)), Period.at(Span.Month, today))
        assertEquals(Period(Span.Year, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)), Period.at(Span.Year, today))
        assertEquals(30, Period.at(Span.Range, today).lengthInDays)
        assertEquals(LocalDate.of(2026, 10, 1), Period.at(Span.Month, today).shift(-1).from)
        // A range steps by its own length.
        val range = Period.range(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 1))
        assertEquals(Period(Span.Range, LocalDate.of(2026, 10, 22), LocalDate.of(2026, 11, 1)), range.shift(-1))
    }

    @Test
    fun `a month still going counts up to today and is compared at the same point`() {
        val month = Period.at(Span.Month, today)
        assertEquals(14, month.elapsedDays(today))
        assertTrue(month.ongoing(today))
        assertTrue(month.reachesToday(today))
        assertFalse(month.shift(-1).reachesToday(today))
        // The first 14 days of October, September and August.
        assertEquals(
            listOf(LocalDate.of(2026, 10, 15), LocalDate.of(2026, 9, 15), LocalDate.of(2026, 8, 15)),
            month.comparedWith(today).map { it.to },
        )
    }

    @Test
    fun `a website path's period, or this month for one that makes no sense`() {
        assertEquals(Period.at(Span.Week, LocalDate.of(2026, 11, 4)), Period.fromParams("week", "2026-11-04", null, today))
        assertEquals(Period.range(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 15)), Period.fromParams("custom", "2026-10-01", "2026-10-15", today))
        assertEquals(Period.lastDays(30, today), Period.fromParams("custom", "2026-10-01", null, today))
        assertEquals(Period.at(Span.Month, today), Period.fromParams("fortnight", "nonsense", null, today))
    }

    @Test
    fun `spending well above the usual average says so`() {
        val now = stats(30_000, 10L to 20_000, 11L to 10_000)
        val past = listOf(stats(20_000, 10L to 8_000, 11L to 12_000), stats(20_000, 10L to 8_000, 11L to 12_000), stats(0, days = emptyList()))
        val t = trend(now, past) as Trend.Compared
        assertEquals(Verdict.More, t.verdict)
        assertEquals(50, t.percent)
        assertEquals(20_000, t.usual)
        // The period without records doesn't count towards usual.
        assertEquals(2, t.periods)
    }

    @Test
    fun `within a tenth of usual is usual, and nothing before is not enough`() {
        assertEquals(Verdict.Usual, (trend(stats(10_500), listOf(stats(10_000))) as Trend.Compared).verdict)
        assertEquals(Verdict.Less, (trend(stats(5_000), listOf(stats(10_000))) as Trend.Compared).verdict)
        assertEquals(Trend.NotEnough, trend(stats(5_000), listOf(stats(0, days = emptyList()))))
    }

    @Test
    fun `each category is set against its usual, the largest first, then those usual by now and not there yet`() {
        val now = stats(30_000, 10L to 20_000, 11L to 10_000)
        // Without records, the third doesn't count towards usual.
        val past = listOf(stats(26_000, 11L to 12_000, 12L to 14_000), stats(12_200, 11L to 8_000, 12L to 4_000, 13L to 200), stats(0, days = emptyList()))
        assertEquals(
            listOf(TallyItem(10, 20_000, 0), TallyItem(11, 10_000, 10_000), TallyItem(12, 0, 9_000)), // 13's 100 is too little to miss
            tally(now, CategoryKind.Expense, past),
        )
        assertEquals(listOf(TallyItem(10, 20_000, 0), TallyItem(11, 10_000, 0)), tally(now, CategoryKind.Expense, emptyList()))
    }

    @Test
    fun `the month says where it's heading and what each budget allows a day`() {
        val month = Period.at(Span.Month, today)
        val budgets = listOf(Budget(1, "Everything", null, 60_000), Budget(2, "Eating out", 10, 8_000), Budget(3, "Groceries", 11, 5_000))
        val now = stats(28_000, 10L to 9_000, 11L to 5_000)
        assertEquals(60_000, heading(now, month, today)) // 28,000 over 14 days, for 30
        val (everything, eating, groceries) = budgetPaces(now, budgets, month, today, SampleWallet.wallet)
        assertEquals(1_882L, everything.perDay) // 32,000 over the 17 days left, today included, rounded down
        assertTrue(eating.over)
        assertNull(eating.perDay)
        // All of it spent isn't over.
        assertFalse(groceries.over)
        assertEquals(0L, groceries.perDay)

        // A month that's over allows nothing more.
        val october = Period.at(Span.Month, LocalDate.of(2026, 10, 1))
        assertNull(budgetPaces(now, budgets, october, today, SampleWallet.wallet).first().perDay)
    }

    @Test
    fun `subscriptions and bills count once, not as a daily rate`() {
        val month = Period.at(Span.Month, today)
        // ¥28,000 in 14 days, ¥14,000 of it the rent and phone bill; ¥8,000 of bills still to come.
        val recurring = RecurringOverview(
            recurring = listOf(
                Recurring(1, RecurringInput("Rent", RecurringKind.Bill, listOf("rent"), 10_000, 1, today, null, null, true), 10_000, emptyList(), null, false),
                Recurring(2, RecurringInput("Gym", RecurringKind.Subscription, listOf("gym"), 7_000, 1, today, null, null, false), 7_000, emptyList(), null, false),
            ),
            suggestions = emptyList(),
            month = RecurringMonth(LocalDate.of(2026, 11, 1), paid = 14_000, upcoming = 8_000, due = emptyList()),
        )
        // The other 14,000 over 14 days, for 30.
        assertEquals(14_000L + 30_000 + 8_000, heading(stats(28_000), month, today, recurring))

        // Another month's answer (the app was left open over midnight) isn't used.
        val stale = recurring.copy(month = recurring.month.copy(start = LocalDate.of(2026, 10, 1)))
        assertEquals(60_000L, heading(stats(28_000), month, today, stale))
    }

    @Test
    fun `the chart adds spending up day by day, to today, against the months before to the end`() {
        val month = Period.at(Span.Month, today) // November, 30 days
        val now = stats(1_000, days = listOf(DayTotal(LocalDate.of(2026, 11, 1), 600, 0), DayTotal(LocalDate.of(2026, 11, 14), 400, 0)))
        val october = stats(3_000, days = listOf(DayTotal(LocalDate.of(2026, 10, 2), 1_000, 0), DayTotal(LocalDate.of(2026, 10, 31), 2_000, 0)))
        val september = stats(2_000, days = listOf(DayTotal(LocalDate.of(2026, 9, 10), 500, 0), DayTotal(LocalDate.of(2026, 9, 20), 1_500, 0)))
        val pace = pace(month, today, now, listOf(october, september))

        assertEquals(30, pace.days.size)
        assertEquals(14, pace.sofar)
        assertEquals(600L, pace.spent[0])
        assertEquals(600L, pace.spent[12])
        assertEquals(1_000L, pace.spent[13])
        assertEquals(2, pace.periods)
        assertEquals(500L, pace.usual!![1]) // October's 1,000 by the 2nd, September's nothing
        assertEquals(750L, pace.usual!![9]) // and September's 500 by the 10th
        // October's 31st is past November's end, so it's left out: (1,000 + 2,000) / 2.
        assertEquals(1_500L, pace.usual!![29])
    }

    @Test
    fun `the usual pace counts only months with records by this point, as the trend does`() {
        val month = Period.at(Span.Month, today)
        val now = stats(1_000)
        val october = stats(800, 10L to 800L, days = listOf(DayTotal(LocalDate.of(2026, 10, 5), 800, 0)))
        // Only after the 14th: not "by this point".
        val september = stats(5_000, days = listOf(DayTotal(LocalDate.of(2026, 9, 20), 5_000, 0)))
        val pace = pace(month, today, now, listOf(october, september))
        assertEquals(1, pace.periods)
        assertEquals(800L, pace.usual!![29])
        // On the last day so far it's the trend's usual.
        val trend = trend(now, listOf(october, stats(0, days = emptyList()))) as Trend.Compared
        assertEquals(trend.usual, pace.usual!![pace.sofar - 1])

        assertNull(pace(month, today, now, listOf(september)).usual)
    }

    @Test
    fun `a month that's over is added up to its last day`() {
        val october = Period.at(Span.Month, LocalDate.of(2026, 10, 1))
        val pace = pace(october, today, stats(900, days = listOf(DayTotal(LocalDate.of(2026, 10, 31), 900, 0))), emptyList())
        assertEquals(31, pace.sofar)
        assertEquals(900L, pace.spent.last())
        assertNull(pace.usual)
    }

    @Test
    fun `the scale's top is a round number`() {
        assertEquals(1L, niceMax(0))
        assertEquals(5_000L, niceMax(4_210))
        assertEquals(25_000L, niceMax(21_000))
        assertEquals(100_000L, niceMax(100_000))
    }

    @Test
    fun `a main category takes in its subcategories, in budgets and in the totals`() {
        val nested = SampleWallet.wallet.copy(
            categories = SampleWallet.wallet.categories + Category(20, "Cafés", CategoryKind.Expense, "coffee", "#8a5a3c", parentId = 10),
        )
        val now = stats(12_000, 10L to 5_000, 20L to 3_000, 12L to 4_000)
        val budgets = budgetPaces(now, listOf(Budget(2, "Eating out", 10, 9_000), Budget(3, "Cafés", 20, 2_000)), Period.at(Span.Month, today), today, nested)
        assertEquals(listOf(8_000L, 3_000L), budgets.map { it.spent })
        val byMain = now.byMainCategory(nested).categories
        assertEquals(listOf(10L to 8_000L, 12L to 4_000L), byMain.map { it.categoryId to it.amount })
        assertEquals(2, byMain.first().count)
    }
}
