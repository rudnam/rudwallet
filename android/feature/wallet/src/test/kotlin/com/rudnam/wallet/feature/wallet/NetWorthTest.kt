package com.rudnam.wallet.feature.wallet

import com.rudnam.wallet.core.model.Worth
import com.rudnam.wallet.core.model.WorthPoint
import com.rudnam.wallet.core.testing.SampleWallet
import com.rudnam.wallet.core.ui.MoneyFormat
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NetWorthTest {
    private val today = LocalDate.of(2026, 11, 14)
    private val format = MoneyFormat(Locale.US, SampleWallet.wallet.settings)

    private fun months(n: Int) = List(n) { i -> WorthPoint(if (i == n - 1) today else today.withDayOfMonth(1).minusMonths(n - 2L - i), i * 100L) }
    private val days = List(30) { WorthPoint(today.minusDays(29L - it), 5) }

    @Test
    fun `a period's points end with what's there now`() {
        val worth = Worth(days, months(20))
        assertEquals(13, worth.pointsIn(WorthRange.Year, 777).size)
        assertEquals(777, worth.pointsIn(WorthRange.Year, 777).last().value)
        assertEquals(20, worth.pointsIn(WorthRange.All, 777).size)
        assertEquals(30, worth.pointsIn(WorthRange.Month, 777).size)
    }

    @Test
    fun `a new wallet shows its days, whatever the period, and says since when`() {
        val worth = Worth(days.takeLast(4), months(2))
        val points = worth.pointsIn(WorthRange.Year, 777)
        assertEquals(4, points.size)
        assertFalse(WorthRange.Year.whole(points.size))
        assertTrue(WorthRange.Month.whole(30))
    }

    @Test
    fun `at most five labels, none said twice in a row`() {
        val year = ticksFor(Worth(days, months(13)).pointsIn(WorthRange.Year, 0), WorthRange.Year, format)
        assertTrue(year.size <= 5)
        assertEquals(year.map { it.label }.distinct(), year.map { it.label })
        val all = ticksFor(Worth(days, months(150)).pointsIn(WorthRange.All, 0), WorthRange.All, format)
        assertTrue(all.size <= 5)
        assertTrue(all.all { it.label.matches(Regex("\\d{4}")) })
        assertEquals("Nov 14", ticksFor(days, WorthRange.Month, format).last().label)
    }
}
