package com.rudnam.wallet.core.data

import com.rudnam.wallet.core.data.notify.mayBePayment
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What leaves the phone from an app the user picked: notifications with an amount in a currency. */
class MayBePaymentTest {
    @Test
    fun `an amount with a sign or a currency's code may be a payment`() {
        assertTrue(mayBePayment("GCash", "You have paid PHP 250.00 to JOLLIBEE"))
        assertTrue(mayBePayment("£4.50 at Pret A Manger", ""))
        assertTrue(mayBePayment("Zahlung", "Zahlung von 12,50 € an REWE"))
        assertTrue(mayBePayment("AX-HDFCBK", "Rs.500.00 debited from a/c **1234"))
        assertTrue(mayBePayment("Nubank", "Compra de R$ 45,90 aprovada"))
        assertTrue(mayBePayment("楽天銀行", "ご利用金額 1,280円"))
    }

    @Test
    fun `numbers without a currency stay on the phone`() {
        assertFalse(mayBePayment("Sam", "See you at 7, table for 4"))
        assertFalse(mayBePayment("Mom", "Call me back"))
        assertFalse(mayBePayment("Bank", "Your code is 123456"))
        assertFalse(mayBePayment("Delivery", "Order ABC 12345 is on its way")) // ABC isn't a currency
    }
}
