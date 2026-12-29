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
 * Figtree, as on the website (web/src/fonts, converted by
 * android/fonts.py). It has Latin only: Japanese falls back to the phone's
 * own font, as the design decided.
 */
val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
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

/** Material 3's type scale in Figtree: heavy headings and figures, tighter as they grow, and text at 17sp. */
internal fun walletTypography(locales: LocaleList): Typography {
    val base = TextStyle(fontFamily = Figtree, letterSpacing = 0.sp, localeList = locales)
    fun heavy(size: Double, line: Double, spacing: Double) =
        base.copy(fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight.SemiBold, letterSpacing = spacing.em)
    return Typography(
        displayLarge = heavy(52.0, 58.0, -0.025),
        // What a page is about: net worth, an account's balance.
        displayMedium = heavy(43.0, 49.0, -0.022),
        displaySmall = heavy(34.0, 41.0, -0.022),
        // A page's name.
        headlineLarge = heavy(32.0, 38.0, -0.018),
        headlineMedium = heavy(28.0, 34.0, -0.018),
        // A tile's figure.
        headlineSmall = heavy(25.0, 30.0, -0.02),
        titleLarge = heavy(22.0, 28.0, -0.012),
        // A group's name, over it.
        titleMedium = heavy(20.0, 26.0, -0.01),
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

/** Figures that line up: tabular, lining numerals (the website's font-variant-numeric). */
fun TextStyle.figures(): TextStyle =
    copy(fontFeatureSettings = listOfNotNull(fontFeatureSettings, "lnum", "tnum").joinToString(", "))

/** A figure on its own, set large: lining numerals as wide as each is, so a 1 leaves no hole. */
fun TextStyle.bigFigures(): TextStyle =
    copy(fontFeatureSettings = listOfNotNull(fontFeatureSettings, "lnum", "pnum").joinToString(", "))
