package com.rudnam.wallet.core.model

import java.math.BigDecimal
import java.text.Normalizer

/**
 * What the user typed ("26,450", "12.50", full-width "２６４５０円") in
 * minor units of a currency with [exponent] decimal places, or null if it
 * isn't an amount (or has more decimals than the currency). In a currency
 * with decimals, a comma before the last one or two digits is the decimal
 * mark, as much of the world types it ("12,50", "1.234,5"); before three, it
 * marks thousands ("1,250"). As parseAmount in the website's money.ts.
 */
fun parseAmount(text: String, exponent: Int): Long? {
    var cleaned = Normalizer.normalize(text, Normalizer.Form.NFKC).replace(Regex("[\\s¥$€£円]"), "")
    if (exponent > 0 && Regex("^(\\d+|\\d{1,3}(\\.\\d{3})+),\\d{1,2}$").matches(cleaned)) cleaned = cleaned.replace(".", "").replace(',', '.')
    cleaned = cleaned.replace(",", "")
    if (!Regex("^\\d+(\\.\\d+)?$").matches(cleaned)) return null
    val value = cleaned.toBigDecimal()
    if (value.scale() > exponent) return null
    return value.movePointRight(exponent).toLong()
}

/** An amount as it's typed back into a field: 1250 with 2 decimals is "12.50", with none "1250". */
fun amountInput(minor: Long, exponent: Int): String = BigDecimal.valueOf(minor, exponent).toPlainString()

/** "12000.5" → "12,000.5": thousands marked. */
fun grouped(plain: String): String {
    val whole = plain.substringBefore('.')
    val marked = whole.reversed().chunked(3).joinToString(",").reversed()
    return if ('.' in plain) marked + "." + plain.substringAfter('.') else marked
}
