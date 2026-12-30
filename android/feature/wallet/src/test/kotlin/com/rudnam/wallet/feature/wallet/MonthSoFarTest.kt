package com.rudnam.wallet.feature.wallet

import com.rudnam.wallet.core.model.DayTotal
import com.rudnam.wallet.core.model.Stats
import com.rudnam.wallet.core.testing.SampleWallet
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MonthSoFarTest {
    private val november = YearMonth.of(2026, 11)

    @Test
    fun `with an overall budget, what it still leaves`() {
        val month = monthSoFar(SampleWallet.records, SampleWallet.budgets, november)
        assertEquals(19_570, month.spent)
        assertEquals(40_430L, month.left)
    }

    @Test
    fun `over it, it says by how much`() {
        val tight = SampleWallet.budgets.map { if (it.categoryId == null) it.copy(amount = 10_000) else it }
        assertEquals(-9_570L, monthSoFar(SampleWallet.records, tight, november).left)
    }

    @Test
    fun `without one, only what's been spent`() {
        val month = monthSoFar(SampleWallet.records, SampleWallet.budgets.filter { it.categoryId != null }, november)
        assertEquals(19_570, month.spent)
        assertNull(month.left)
    }

    @Test
    fun `beside it, the five months before, this one from the records on the phone`() {
        val stats = Stats(0, 0, emptyList(), listOf(day("2026-07-03", 500), day("2026-07-20", 700), day("2026-10-31", 900), day("2026-11-02", 1)))
        assertEquals(listOf(0L, 1_200L, 0L, 0L, 900L, 19_570L), monthSoFar(SampleWallet.records, emptyList(), november, stats).lastMonths)
    }

    private fun day(day: String, spent: Long) = DayTotal(LocalDate.parse(day), spent, 0)
}
