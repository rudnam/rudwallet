package com.rudnam.wallet.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountTest {
    private fun type(vararg keys: PadKey, exponent: Int = 0) = keys.fold("") { a, k -> pressKey(a, k, exponent) }

    private fun d(s: String) = PadKey.Digits(s)

    @Test
    fun `the pad writes amounts as they're tapped, thousands marked`() {
        assertEquals("1,200", type(d("1"), d("2"), d("0"), d("0")))
        assertEquals("120", type(d("1"), d("2"), d("0"), d("0"), PadKey.Back))
        assertEquals("12,000", type(d("12"), d("000")))
        // No leading zeros, no point for yen, and at most 12 digits.
        assertEquals("0", type(d("0"), d("000")))
        assertEquals("5", type(d("0"), d("5")))
        assertEquals("5", type(PadKey.Point, d("5")))
        assertEquals("999,999,999,999", type(*Array(13) { d("9") }))
    }

    @Test
    fun `cents take a point and two places at most`() {
        assertEquals("12.50", type(d("1"), d("2"), PadKey.Point, d("5"), d("0"), d("7"), exponent = 2))
        assertEquals("0.5", type(PadKey.Point, d("5"), exponent = 2))
        assertEquals(1250L, typedMinor("12.50", 2))
        assertEquals(1200L, typedMinor("1,200", 0))
        assertNull(typedMinor("", 0))
        assertEquals("12.50", typedAmount(1250, 2))
    }
}
