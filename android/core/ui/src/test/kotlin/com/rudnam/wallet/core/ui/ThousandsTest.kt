package com.rudnam.wallet.core.ui

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class ThousandsTest {
    private fun shown(text: String) = Thousands.filter(AnnotatedString(text))

    @Test
    fun `thousands are marked, and only in a plain number`() {
        assertEquals(listOf("", "980", "1,200", "120,000", "1,200,000", "1,250.5"), listOf("", "980", "1200", "120000", "1200000", "1250.5").map { shown(it).text.text })
        assertEquals(listOf("12,50", "1,200", "abc"), listOf("12,50", "1,200", "abc").map { shown(it).text.text })
    }

    @Test
    fun `the cursor goes to the same digit and back`() {
        for (text in listOf("", "1", "980", "1200", "120000", "1200000", "1250.75")) {
            val t = shown(text)
            for (i in 0..text.length) {
                val there = t.offsetMapping.originalToTransformed(i)
                assertEquals("$text at $i", text.take(i), t.text.text.take(there).replace(",", ""))
                assertEquals("$text back from $there", i, t.offsetMapping.transformedToOriginal(there))
            }
            assertEquals(t.text.length, t.offsetMapping.originalToTransformed(text.length))
            // Every place in what's shown is somewhere in the text.
            for (i in 0..t.text.length) assert(t.offsetMapping.transformedToOriginal(i) in 0..text.length)
        }
    }
}
