package com.rudnam.wallet.feature.goals

import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.ui.MoneyScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalsTest {
    private val laptop = SampleWallet.plan.goals[1]

    @Test
    fun `the slider goes to twice what's put in, or to ready in half a year, in round steps`() {
        // 224,000 to go in half a year is 37,333.
        assertEquals(MoneyScale(max = 38_000, step = 1_000), monthlyScale(laptop.copy(monthly = 0)))
        assertEquals(MoneyScale(max = 80_000, step = 2_000), monthlyScale(laptop.copy(monthly = 40_000)))
        // Next to nothing to go, and it still slides.
        assertEquals(MoneyScale(max = 40, step = 1), monthlyScale(laptop.copy(monthly = 0, saved = laptop.amount - 1)))
        // Set past its end somewhere else, it reaches.
        assertEquals(52_000L, MoneyScale(38_000, 1_000).upTo(51_500))
    }

    private fun scale(vararg marks: LifeMark) = LifeScale(352f, 276f, listOf(1, 2, 3), listOf(0f to 3L, 40f to 100L), marks.toList())

    @Test
    fun `names stay inside the chart and clear of each other, the furthest first`() {
        val near = LifeMark("Laptop", 3f, 10, "2027")
        val soon = LifeMark("Bicycle", 3.05f, 10, "2027")
        val far = LifeMark("Home", 38f, 95, "Age 66")
        val placed = scale(near, soon, far).place(listOf(50f, 50f, 45f), 36f, listOf(30f, 30f, 45f))
        assertTrue(placed.names.keys.containsAll(listOf(1, 2)))
        for ((_, spot) in placed.names) assertTrue(spot.first >= 0f && spot.first + 45f <= 352f)
        // The two at the same time can't both have their year; today always has its word.
        assertEquals(setOf(-1, 1, 2), placed.unders.keys)
    }

    @Test
    fun `the line runs from what there was, through now, to the end`() {
        val s = scale()
        assertEquals(s.nowPoint, s.pastLine.last())
        assertEquals(s.nowPoint.first, s.aheadLine.first().first, 0.01f)
        assertEquals(338f, s.aheadLine.last().first, 0.01f)
    }
}
