package com.rudnam.wallet.core.ui

import androidx.core.os.LocaleListCompat
import java.util.Currency
import java.util.Locale

/**
 * The currencies a wallet can be in: the ISO 4217 currencies in use, the
 * server's list (internal/wallet/currencies.go; web/src/money.ts keeps the
 * same), with names from the phone.
 */
object Currencies {
    val codes: List<String> = listOf(
        "AED", "AFN", "ALL", "AMD", "AOA", "ARS", "AUD", "AWG", "AZN", "BAM", "BBD", "BDT", "BHD", "BIF", "BMD", "BND",
        "BOB", "BRL", "BSD", "BTN", "BWP", "BYN", "BZD", "CAD", "CDF", "CHF", "CLP", "CNY", "COP", "CRC", "CUP", "CVE",
        "CZK", "DJF", "DKK", "DOP", "DZD", "EGP", "ERN", "ETB", "EUR", "FJD", "FKP", "GBP", "GEL", "GHS", "GIP", "GMD",
        "GNF", "GTQ", "GYD", "HKD", "HNL", "HTG", "HUF", "IDR", "ILS", "INR", "IQD", "IRR", "ISK", "JMD", "JOD", "JPY",
        "KES", "KGS", "KHR", "KMF", "KPW", "KRW", "KWD", "KYD", "KZT", "LAK", "LBP", "LKR", "LRD", "LSL", "LYD", "MAD",
        "MDL", "MGA", "MKD", "MMK", "MNT", "MOP", "MRU", "MUR", "MVR", "MWK", "MXN", "MYR", "MZN", "NAD", "NGN", "NIO",
        "NOK", "NPR", "NZD", "OMR", "PAB", "PEN", "PGK", "PHP", "PKR", "PLN", "PYG", "QAR", "RON", "RSD", "RUB", "RWF",
        "SAR", "SBD", "SCR", "SDG", "SEK", "SGD", "SHP", "SLE", "SOS", "SRD", "SSP", "STN", "SYP", "SZL", "THB", "TJS",
        "TMT", "TND", "TOP", "TRY", "TTD", "TWD", "TZS", "UAH", "UGX", "USD", "UYU", "UZS", "VES", "VND", "VUV", "WST",
        "XAF", "XCD", "XCG", "XOF", "XPF", "YER", "ZAR", "ZMW", "ZWG",
    )

    /** The most used worldwide, offered first after the phone's own. */
    val common: List<String> = listOf("USD", "EUR", "GBP", "JPY", "CNY", "INR", "CAD", "AUD")

    /** A currency's name in [locale] ("Philippine Peso"), or its code if the phone doesn't know it. */
    fun name(code: String, locale: Locale): String =
        runCatching { Currency.getInstance(code).getDisplayName(locale) }.getOrNull()?.takeUnless { it == code } ?: code

    /** Its sign in [locale] ("₱"), or null where that is only the code. */
    fun symbol(code: String, locale: Locale): String? =
        runCatching { Currency.getInstance(code).getSymbol(locale) }.getOrNull()?.takeUnless { it == code }

    /**
     * The currencies of the regions the phone's languages name, most preferred first
     * (en-PH, then ja-JP: PHP, JPY): what someone here most likely pays in.
     */
    fun phone(locales: LocaleListCompat = LocaleListCompat.getAdjustedDefault()): List<String> =
        (0 until locales.size()).mapNotNull { i -> locales[i]?.let(::ofRegion) }.distinct()

    /** A region's currency, if it is one a wallet can be in. */
    fun ofRegion(locale: Locale): String? {
        if (locale.country.length != 2) return null
        return runCatching { Currency.getInstance(locale).currencyCode }.getOrNull()?.takeIf { it in codes }
    }

    /** Whether [code] or its name in [locale] has [query] in it. */
    fun matches(code: String, query: String, locale: Locale): Boolean {
        val q = query.trim()
        return q.isEmpty() || code.contains(q, ignoreCase = true) || name(code, locale).contains(q, ignoreCase = true) ||
            name(code, Locale.ENGLISH).contains(q, ignoreCase = true) || symbol(code, locale) == q
    }
}
