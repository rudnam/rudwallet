package com.rudnam.wallet.feature.wallet

import com.rudnam.wallet.core.testing.SampleWallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MonthSoFarTest {
    private val november = YearMonth.of(2026, 11)
    private val today = LocalDate.of(2026, 11, 14)

    @Test
    fun `with an overall budget, what's left is shared over the days left, today included`() {
        // ¥60,000 − ¥19,570 spent = ¥40,430 over the 17 days from the 14th to the 30th.
        val month = monthSoFar(SampleWallet.records, SampleWallet.budgets, november, today)
        assertEquals(19_570, month.spent)
        assertEquals(17, month.daysLeft)
        assertEquals(2_378, month.perDay)
        assertEquals(0, month.over)
        assertEquals(14 / 30f, month.gone, 0.001f)
    }

    @Test
    fun `over it, it says by how much`() {
        val tight = SampleWallet.budgets.map { if (it.categoryId == null) it.copy(amount = 10_000) else it }
        assertEquals(9_570, monthSoFar(SampleWallet.records, tight, november, today).over)
    }

    @Test
    fun `without one, only what's been spent`() {
        val month = monthSoFar(SampleWallet.records, SampleWallet.budgets.filter { it.categoryId != null }, november, today)
        assertEquals(19_570, month.spent)
        assertNull(month.budget)
        assertEquals(0, month.over)
    }
}
