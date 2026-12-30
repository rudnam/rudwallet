package com.rudnam.wallet.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/**
 * The app's colours (docs/design; the website's are the tokens at the top of
 * web/src/styles.css, the same ones). White groups on a soft ground. What's
 * pressed is black; colour says what a figure is about, in the same three
 * colours everywhere: orange is spending, purple is a goal, green is what grows
 * or comes in. The rest belongs to accounts and categories. Material 3's roles
 * are filled from these, so its components look like the app.
 */
@Immutable
data class WalletColors(
    val isDark: Boolean,
    /** The page. */
    val ground: Color,
    /** A group on it, and what floats over it: rows, tiles, the tab bar, sheets, dialogs, menus. */
    val surface: Color,
    /** A field or a quiet button on a group, and a chosen row. */
    val sunken: Color,
    /** What a bar isn't filled with, and the pill behind the chosen period. */
    val fill: Color,
    val text: Color,
    val muted: Color,
    /** Hairlines between rows. */
    val border: Color,
    /** The outline of a field. */
    val edge: Color,
    /** The main action (the plus, Save), and what's chosen. */
    val action: Color,
    val onAction: Color,
    val actionSoft: Color,
    // Each colour twice: for words, and for what's drawn.
    val spend: Color,
    val spendFill: Color,
    val goal: Color,
    val goalFill: Color,
    /** What grows or comes in. */
    val positive: Color,
    val growFill: Color,
    /** Something that needs a look: to check, an account that will run short. */
    val attention: Color,
    val attentionSoft: Color,
    val danger: Color,
    /** The chosen part of a switch between two or three. */
    val raised: Color,
    /** How much of an account's colour its mark keeps, mixed with black. */
    val cardMix: Float,
    /** The same for a category's colour in a bar. */
    val categoryMix: Float,
    /** A category's tile: how much of its colour the ground takes, and how light and strong the icon on it is. */
    val tint: Float,
    val inkLightness: Float,
    val inkChroma: Float,
)

val LightWalletColors = WalletColors(
    isDark = false,
    ground = Color(0xFFF4F3F1),
    surface = Color(0xFFFFFFFF),
    sunken = Color(0xFFF1EFEC),
    fill = Color(0xFFE5E3DF),
    text = Color(0xFF171614),
    muted = Color(0xFF6D6A66),
    border = Color(0xFFE9E7E3),
    edge = Color(0xFFD9D6D1),
    action = Color(0xFF171614),
    onAction = Color(0xFFFFFFFF),
    actionSoft = Color(0xFFECEAE6),
    spend = Color(0xFFBF5A00),
    spendFill = Color(0xFFF0861F),
    goal = Color(0xFF5A4FD0),
    goalFill = Color(0xFF6A5FE0),
    positive = Color(0xFF1A7F43),
    growFill = Color(0xFF23A862),
    attention = Color(0xFFBF5A00),
    attentionSoft = Color(0xFFFBEEE0),
    danger = Color(0xFFC0362C),
    raised = Color(0xFFFFFFFF),
    cardMix = 1f,
    categoryMix = 1f,
    tint = 0.14f,
    inkLightness = 0.54f,
    inkChroma = 1f,
)

val DarkWalletColors = WalletColors(
    isDark = true,
    ground = Color(0xFF0F0F0E),
    surface = Color(0xFF1C1B1A),
    sunken = Color(0xFF282725),
    fill = Color(0xFF3A3835),
    text = Color(0xFFF6F4F1),
    muted = Color(0xFFA5A19B),
    border = Color(0xFF2E2C2A),
    edge = Color(0xFF45423E),
    action = Color(0xFFF6F4F1),
    onAction = Color(0xFF171614),
    actionSoft = Color(0xFF33312E),
    spend = Color(0xFFFFA04A),
    spendFill = Color(0xFFFF9A3C),
    goal = Color(0xFFA49CFF),
    goalFill = Color(0xFF8D83FF),
    positive = Color(0xFF4FD083),
    growFill = Color(0xFF43C878),
    attention = Color(0xFFFFA04A),
    attentionSoft = Color(0xFF3A2A1A),
    danger = Color(0xFFF2867C),
    raised = Color(0xFF45423E),
    cardMix = 0.92f,
    categoryMix = 0.92f,
    tint = 0.24f,
    inkLightness = 0.78f,
    inkChroma = 0.85f,
)

private val LocalWalletColors = staticCompositionLocalOf { LightWalletColors }

private fun WalletColors.asColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = action,
        onPrimary = onAction,
        primaryContainer = actionSoft,
        onPrimaryContainer = text,
        secondary = muted,
        onSecondary = surface,
        secondaryContainer = sunken,
        onSecondaryContainer = text,
        tertiary = attention,
        onTertiary = ground,
        tertiaryContainer = attentionSoft,
        onTertiaryContainer = attention,
        background = ground,
        onBackground = text,
        surface = ground,
        onSurface = text,
        surfaceVariant = sunken,
        onSurfaceVariant = muted,
        surfaceTint = Color.Transparent,
        surfaceBright = surface,
        surfaceDim = ground,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = sunken,
        inverseSurface = text,
        inverseOnSurface = ground,
        outline = edge,
        outlineVariant = border,
        error = danger,
        onError = surface,
        scrim = Color.Black.copy(alpha = 0.5f),
    )
}

/** The design's radii: 20 for groups, 12 for fields and what's inside a group, 28 for sheets. Buttons are pills (Buttons.kt). */
private val WalletShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * The app's theme. [darkTheme] follows Settings › Appearance; by default,
 * the phone. Dynamic colour is left out on purpose: the app has its own.
 */
@Composable
fun WalletTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkWalletColors else LightWalletColors
    val phoneLocales = LocalConfiguration.current.locales
    val typography = remember(phoneLocales) { walletTypography(textLocales(phoneLocales)) }
    CompositionLocalProvider(LocalWalletColors provides colors) {
        MaterialTheme(
            colorScheme = colors.asColorScheme(),
            typography = typography,
            shapes = WalletShapes,
            content = content,
        )
    }
}

/** The app's own colours, for what Material's roles don't name (spending, goals, growth, hairlines). */
object WalletTheme {
    val colors: WalletColors
        @Composable @ReadOnlyComposable
        get() = LocalWalletColors.current
}
