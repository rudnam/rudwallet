package com.rudnam.wallet.core.designsystem

import android.os.LocaleList
import com.rudnam.wallet.core.designsystem.theme.textLocales
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TextLocalesTest {
    private fun of(tags: String) = textLocales(LocaleList.forLanguageTags(tags)).map { it.toLanguageTag() }

    @Test
    fun `Japanese comes after the phone's languages, so its characters aren't drawn as Chinese ones`() {
        assertEquals(listOf("en-US", "ja"), of("en-US"))
        assertEquals(listOf("ja"), of("ja"))
        // Someone who reads Chinese keeps its forms.
        assertEquals(listOf("en-US", "zh-CN", "ja"), of("en-US,zh-CN"))
    }
}
