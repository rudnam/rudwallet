package com.rudnam.wallet.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InvestmentsTest {
    private val listed = MarketFund("253266", "S&P500")
    private val own = MarketFund("", "Company shares")

    @Test
    fun `units are whole numbers, as typed or as a report writes them`() {
        assertEquals(2_251L, parseUnits("2,251"))
        assertEquals(2_251L, parseUnits(" 2251口"))
        assertNull(parseUnits("2.5"))
        assertNull(parseUnits("some"))
        assertEquals("23,410", unitsInput(23_410))
    }

    @Test
    fun `a new fund can start empty, and what's held needs what was paid for it`() {
        assertEquals(FundDraft.Ready(FundInput("S&P500", "253266", 0, 0)), newFund(listed, "", "", "", 0))
        assertEquals(FundDraft.Ready(FundInput("S&P500", "253266", 2_251, 10_000)), newFund(listed, "2,251", "", "10,000", 0))
        assertEquals(FundDraft.Wrong(FundProblem.NoCost), newFund(listed, "2,251", "", "", 0))
        assertEquals(FundDraft.Wrong(FundProblem.NoUnits), newFund(listed, "", "", "10,000", 0))
        assertEquals(FundDraft.Wrong(FundProblem.BadUnits), newFund(listed, "2.5", "", "10,000", 0))
        assertEquals(FundDraft.Wrong(FundProblem.NoAmount), newFund(own, "", "lots", "", 0))
        // Without a price to look up: what it's worth, in the wallet's minor units.
        assertEquals(FundDraft.Ready(FundInput("Company shares", "", 0, 200_000, 268_050)), newFund(own, "", "2,680.50", "2,000", 2))
    }

    @Test
    fun `changing what's held moves what the records started from`() {
        // 23,410 units for ¥90,000, of which records bought 7,020 for ¥30,000.
        val fund = Fund(61, 6, "S&P500", "253266", 101_250, 90_000, 23_410, openingUnits = 16_390, openingCost = 60_000)
        val shown = fund.fields(0)
        assertEquals(FundFields("S&P500", "101,250", "23,410", "90,000"), shown)
        assertEquals(FundInput("S&P500", "253266", 16_390, 60_000), (fund.changed(shown, 0) as FundDraft.Ready).input)
        assertEquals(FundInput("S&P500", "253266", 16_490, 55_000), (fund.changed(shown.copy(units = "23,510", putIn = "85,000"), 0) as FundDraft.Ready).input)
        assertEquals(FundDraft.Wrong(FundProblem.NoName), fund.changed(shown.copy(name = " "), 0))
    }

    @Test
    fun `what a fund is worth is sent only when it's changed`() {
        val fund = Fund(62, 6, "Company shares", "", 30_000, 30_000, null, openingCost = 30_000)
        val shown = fund.fields(0)
        assertNull((fund.changed(shown.copy(name = "Shares"), 0) as FundDraft.Ready).value)
        assertEquals(35_000L, (fund.changed(shown.copy(worth = "35,000"), 0) as FundDraft.Ready).value)
        assertEquals(FundDraft.Wrong(FundProblem.NoAmount), fund.changed(shown.copy(worth = ""), 0))
        // Sold for more than it cost: nothing of it left to show, and leaving it so changes nothing.
        val sold = fund.copy(putIn = -5_000)
        assertEquals("", sold.fields(0).putIn)
        assertEquals(30_000L, (sold.changed(sold.fields(0), 0) as FundDraft.Ready).input.openingCost)
    }
}
