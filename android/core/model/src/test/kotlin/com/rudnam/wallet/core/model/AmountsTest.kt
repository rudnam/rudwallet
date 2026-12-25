package com.rudnam.wallet.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountsTest {
    @Test
    fun `a comma is the decimal mark before one or two digits, and marks thousands before three`() {
        for ((text, minor) in listOf(
            "12.50" to 1250L, "12,50" to 1250L, "12,5" to 1250L, "€ 0,99" to 99L, "1.234,56" to 123_456L,
            "1,250" to 125_000L, "1,234.56" to 123_456L, "1,234,567" to 123_456_700L, "１２，５０" to 1250L,
        )) assertEquals(text, minor, parseAmount(text, 2))
    }

    @Test
    fun `yen has no decimals, so its commas only mark thousands`() {
        assertEquals(26_450L, parseAmount("２６，４５０円", 0))
        assertEquals(1250L, parseAmount("12,50", 0))
        assertNull(parseAmount("12.50", 0))
    }

    @Test
    fun `what isn't an amount, or has too many decimals, is refused`() {
        for (text in listOf("", "lots", "12.505", "1.23,45", "1,2.3.4")) assertNull(text, parseAmount(text, 2))
    }
}
