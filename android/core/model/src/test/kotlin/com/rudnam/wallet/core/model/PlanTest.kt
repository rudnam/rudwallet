package com.rudnam.wallet.core.model

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class PlanTest {
    private val now = YearMonth.of(2026, 11)

    private fun goal(id: Long, amount: Long, follows: GoalFollows, saved: Long = 0, ready: YearMonth? = null, spends: Boolean = false) =
        Goal(id, "Goal $id", "home", amount, follows, null, 0, null, null, spends, null, saved, ready, null, emptyList())

    private fun plan(have: Long, vararg goals: Goal) =
        Plan(PlanSettings(null, 0, 0, null), goals.toList(), listOf(WorthPoint(LocalDate.of(2026, 11, 14), have)), emptyList())

    @Test
    fun `a goal that follows net worth is ready the month there's enough`() {
        val outlook = plan(100, goal(1, 1_000, GoalFollows.Worth)).outlook(monthly = 90, growth = 0, now)
        assertEquals(mapOf(1L to now.plusMonths(10)), outlook.ready)
        assertEquals(100L + 120 * 90, outlook.inTenYears)
        // Nothing saved, nothing grows: never.
        assertEquals(mapOf(1L to null), plan(100, goal(1, 1_000, GoalFollows.Worth)).outlook(0, 0, now).ready)
    }

    @Test
    fun `it grows by the year, but not what's owed`() {
        assertEquals(1_629L, plan(1_000).outlook(0, 500, now).inTenYears) // 1.05 to the tenth
        assertEquals(-1_000L, plan(-1_000).outlook(0, 500, now).inTenYears)
    }

    @Test
    fun `what another goal spends when it's reached is gone from then on`() {
        val car = goal(2, 300, GoalFollows.SetAside, ready = now.plusMonths(5), spends = true)
        val home = goal(1, 1_000, GoalFollows.Worth)
        assertEquals(now.plusMonths(13), plan(0, home, car).outlook(100, 0, now).ready[1L])
        // One that's already there isn't among what's to come.
        assertEquals(emptyMap<Long, YearMonth?>(), plan(5_000, goal(1, 1_000, GoalFollows.Worth, saved = 1_000)).outlook(0, 0, now).ready)
    }
}
