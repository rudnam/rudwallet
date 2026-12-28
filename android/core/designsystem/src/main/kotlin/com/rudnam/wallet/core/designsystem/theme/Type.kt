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
 * Hanken Grotesk, as on the website (web/src/fonts, converted by
 * android/fonts.py). It has Latin only: Japanese falls back to the phone's
 * own font, as the design decided.
 */
val HankenGrotesk = FontFamily(
    Font(R.font.hanken_regular, FontWeight.Normal),
    Font(R.font.hanken_medium, FontWeight.Medium),
    Font(R.font.hanken_semibold, FontWeight.SemiBold),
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

/** Material 3's type scale in Hanken Grotesk: semibold headings and figures, a little tighter as they grow, and text at 16sp. */
internal fun walletTypography(locales: LocaleList): Typography {
    val base = TextStyle(fontFamily = HankenGrotesk, letterSpacing = 0.sp, localeList = locales)
    return Typography(
        displayLarge = base.copy(fontSize = 52.sp, lineHeight = 56.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em),
        displayMedium = base.copy(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.015).em),
        displaySmall = base.copy(fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.015).em),
        headlineLarge = base.copy(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.012).em),
        headlineMedium = base.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.012).em),
        headlineSmall = base.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.012).em),
        titleLarge = base.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
        titleMedium = base.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.005).em),
        titleSmall = base.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = base.copy(fontSize = 17.sp, lineHeight = 24.sp),
        bodyMedium = base.copy(fontSize = 16.sp, lineHeight = 22.sp),
        bodySmall = base.copy(fontSize = 14.sp, lineHeight = 19.sp),
        labelLarge = base.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
        labelMedium = base.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
        labelSmall = base.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    )
}

/** Figures that line up: tabular, lining numerals (the website's font-variant-numeric). */
fun TextStyle.figures(): TextStyle =
    copy(fontFeatureSettings = listOfNotNull(fontFeatureSettings, "lnum", "tnum").joinToString(", "))
