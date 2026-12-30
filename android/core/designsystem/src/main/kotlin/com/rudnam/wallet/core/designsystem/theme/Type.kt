package com.rudnam.wallet.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.R

/**
 * Inter, as on the website (web/src/fonts, converted by
 * android/fonts.py). It has Latin only: Japanese falls back to the phone's
 * own font, as the design decided.
 */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

/**
 * The languages text is drawn for: the phone's, then Japanese. Chinese and Japanese share
 * characters that each draws its own way, and Android takes the Chinese forms unless a language
 * says otherwise, so on a phone in English a shop's Japanese name would be in Chinese ones.
 */
internal fun textLocales(phone: android.os.LocaleList): LocaleList {
    val tags = List(phone.size()) { phone[it].toLanguageTag() }
    return LocaleList((tags + "ja").distinct().map(::Locale))
}

/** Material 3's type scale in Inter: heavier headings and figures, and text at 17sp; the website's sizes. */
internal fun walletTypography(locales: LocaleList): Typography {
    val base = TextStyle(fontFamily = Inter, letterSpacing = 0.sp, localeList = locales)
    fun heavy(size: Double, line: Double, spacing: Double) =
        base.copy(fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight.SemiBold, letterSpacing = spacing.em)
    return Typography(
        displayLarge = heavy(52.0, 58.0, -0.02),
        // What a page is about: net worth, an account's balance.
        displayMedium = heavy(40.0, 47.0, -0.005),
        displaySmall = heavy(32.0, 39.0, -0.005),
        // A page's name.
        headlineLarge = heavy(28.0, 34.0, -0.012),
        headlineMedium = heavy(26.0, 32.0, -0.012),
        // A tile's figure.
        headlineSmall = heavy(23.0, 28.0, -0.005),
        titleLarge = heavy(20.0, 26.0, -0.008),
        // A group's name, over it.
        titleMedium = heavy(18.0, 24.0, -0.006),
        // A row's title and amount.
        titleSmall = base.copy(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium),
        bodyLarge = base.copy(fontSize = 17.sp, lineHeight = 23.sp),
        bodyMedium = base.copy(fontSize = 17.sp, lineHeight = 23.sp),
        bodySmall = base.copy(fontSize = 14.5.sp, lineHeight = 19.5.sp),
        labelLarge = base.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
        labelMedium = base.copy(fontSize = 14.5.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium),
        labelSmall = base.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    )
}

/** Figures that change where they stand (what a chart is pointed at, a count) or line up in a table: each as wide as the next. */
fun TextStyle.figures(): TextStyle =
    copy(fontFeatureSettings = listOfNotNull(fontFeatureSettings, "tnum").joinToString(", "))
