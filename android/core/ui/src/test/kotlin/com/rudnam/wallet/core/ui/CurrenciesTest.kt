package com.rudnam.wallet.core.ui

import androidx.core.os.LocaleListCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** LocaleListCompat needs Android's LocaleList: Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CurrenciesTest {
    @Test
    fun `the phone's regions give their currencies, most preferred first`() {
        assertEquals(listOf("PHP", "JPY"), Currencies.phone(LocaleListCompat.forLanguageTags("en-PH,fil-PH,ja-JP")))
        assertEquals(listOf("EUR"), Currencies.phone(LocaleListCompat.forLanguageTags("de-DE,fr-FR")))
        // A language alone names no region.
        assertEquals(emptyList<String>(), Currencies.phone(LocaleListCompat.forLanguageTags("en")))
    }

    @Test
    fun `a region's currency is one a wallet can be in`() {
        assertEquals("INR", Currencies.ofRegion(Locale.forLanguageTag("hi-IN")))
        assertNull(Currencies.ofRegion(Locale.forLanguageTag("en-001"))) // the world, no currency
        assertNull(Currencies.ofRegion(Locale.forLanguageTag("ja")))
    }

    @Test
    fun `search finds by code, name in either language, or sign`() {
        assertTrue(Currencies.matches("PHP", "php", Locale.ENGLISH))
        assertTrue(Currencies.matches("PHP", "peso", Locale.ENGLISH))
        assertTrue(Currencies.matches("JPY", "yen", Locale.JAPANESE)) // the English name, on a Japanese phone
        assertTrue(Currencies.matches("EUR", "€", Locale.GERMANY))
        assertFalse(Currencies.matches("USD", "peso", Locale.ENGLISH))
    }

    @Test
    fun `every code is a currency the phone can name`() {
        assertEquals(Currencies.codes.size, Currencies.codes.toSet().size)
        assertTrue(Currencies.codes.all { it.length == 3 && it == it.uppercase() })
        assertTrue(Currencies.common.all { it in Currencies.codes })
        assertEquals("Japanese Yen", Currencies.name("JPY", Locale.ENGLISH))
    }
}
