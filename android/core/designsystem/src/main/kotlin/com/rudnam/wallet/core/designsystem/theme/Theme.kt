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
 * web/src/styles.css, the same ones): pages in one flat ground, one accent for
 * what's pressed and how far along things are, and orange only for what needs
 * a look. Material 3's roles are filled from these, so its components look
 * like the app.
 */
@Immutable
data class WalletColors(
    val isDark: Boolean,
    /** The page. */
    val ground: Color,
    /** What floats over the page: sheets, dialogs, menus. */
    val surface: Color,
    /** The one filled panel (to check), tracks, chips, chosen rows. */
    val sunken: Color,
    val text: Color,
    val muted: Color,
    /** Hairlines between rows, and a bar's empty part. */
    val border: Color,
    /** The outline of a button or a field. */
    val edge: Color,
    /** The accent: the main action (the plus, Save), and what's chosen. */
    val action: Color,
    val onAction: Color,
    /** The accent's tint, behind a message. */
    val actionSoft: Color,
    /** Something that needs a look: to check, an account that will run short. Never a category's colour. */
    val attention: Color,
    val attentionSoft: Color,
    val danger: Color,
    val positive: Color,
    /** Charts and budget bars: one series each, so one colour, the accent. */
    val chart: Color,
    /** How much of an account's colour its card keeps, mixed with black. */
    val cardMix: Float,
    /** The same for a category's circle. */
    val categoryMix: Float,
)

val LightWalletColors = WalletColors(
    isDark = false,
    ground = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    sunken = Color(0xFFF3F4F6),
    text = Color(0xFF15171A),
    muted = Color(0xFF697079),
    border = Color(0xFFE8EAED),
    edge = Color(0xFFD3D7DC),
    action = Color(0xFF24458F),
    onAction = Color(0xFFFFFFFF),
    actionSoft = Color(0xFFE9EEF9),
    attention = Color(0xFFA8500F),
    attentionSoft = Color(0xFFFAEFE4),
    danger = Color(0xFFC0362C),
    positive = Color(0xFF1C7F4C),
    chart = Color(0xFF24458F),
    cardMix = 1f,
    categoryMix = 1f,
)

val DarkWalletColors = WalletColors(
    isDark = true,
    ground = Color(0xFF0E0F12),
    surface = Color(0xFF17191D),
    sunken = Color(0xFF1A1C21),
    text = Color(0xFFEEF0F3),
    muted = Color(0xFF939AA5),
    border = Color(0xFF24272C),
    edge = Color(0xFF383D45),
    action = Color(0xFF8EABF0),
    onAction = Color(0xFF0F1630),
    actionSoft = Color(0xFF1D2740),
    attention = Color(0xFFEDA263),
    attentionSoft = Color(0xFF2D2218),
    danger = Color(0xFFF2867C),
    positive = Color(0xFF62C48E),
    chart = Color(0xFF8EABF0),
    cardMix = 0.88f,
    categoryMix = 0.82f,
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

/** The design's radii: 13 for panels and cards, 9 for buttons and fields. */
private val WalletShapes = Shapes(
    extraSmall = RoundedCornerShape(7.dp),
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(13.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/**
 * The app's theme. [darkTheme] follows Settings › Appearance; by default,
 * the phone. Dynamic colour is left out on purpose: Wallet has its own.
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

/** The app's own colours, for what Material's roles don't name (attention, positive, hairlines). */
object WalletTheme {
    val colors: WalletColors
        @Composable @ReadOnlyComposable
        get() = LocalWalletColors.current
}
