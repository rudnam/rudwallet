package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.theme.WalletColors
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/** How big a row's leading tile is, on every list, and the space after it. */
val ListLeadingSize = 40.dp
val ListLeadingGap = 12.dp

/** A tile's corners, in keeping with its size: 12 at 40. */
val TileShape = RoundedCornerShape(30)

/**
 * A row in a group, the same on every list: the headline in the regular text style (17sp),
 * what's under it small and muted, and what's at its end (usually an amount) in figures that
 * line up. Make it tappable with [modifier].
 */
@Composable
fun WalletListItem(
    headline: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** Chosen (while choosing several): tinted. */
    selected: Boolean = false,
    minHeight: Dp = 64.dp,
) {
    val colors = WalletTheme.colors
    val type = MaterialTheme.typography
    val containerColor by animateColorAsState(if (selected) colors.actionSoft else Color.Transparent, label = "listitem-bg")
    Row(
        Modifier.fillMaxWidth().drawBehind { drawRect(containerColor) }.then(modifier)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = minHeight)
            .padding(horizontal = PageMargin, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(ListLeadingGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CompositionLocalProvider(LocalContentColor provides colors.text) { ProvideTextStyle(type.bodyMedium, headline) }
            supporting?.let { CompositionLocalProvider(LocalContentColor provides colors.muted) { ProvideTextStyle(type.bodySmall, it) } }
        }
        trailing?.let { CompositionLocalProvider(LocalContentColor provides colors.text) { ProvideTextStyle(type.bodyMedium, it) } }
    }
}

/** An icon alone, a row's leading picture when it has no category. */
@Composable
fun PlainIcon(glyph: String, modifier: Modifier = Modifier, tint: Color = WalletTheme.colors.muted) {
    LineIcon(glyph, contentDescription = null, modifier, tint = tint, size = 24.dp)
}

/** A solid icon in [hue] on a pale tile of it: a category's, a goal's, a transfer's. */
@Composable
fun IconTile(glyph: String, hue: Color, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    IconTile(glyph, colors.tileOf(hue), colors.inkOf(hue), modifier)
}

/** The same with both colours given. */
@Composable
fun IconTile(glyph: String, ground: Color, ink: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(ListLeadingSize).background(ground, TileShape), contentAlignment = Alignment.Center) {
        LineIcon(glyph, contentDescription = null, Modifier.fillMaxSize(0.55f), tint = ink)
    }
}

/** The ground of a tile in [hue]. */
fun WalletColors.tileOf(hue: Color): Color = lerp(surface, hue, tint)

/** What's drawn on it: the same hue, as dark (or, in the dark, as light) as every other's, so a yellow reads as well as a blue. */
fun WalletColors.inkOf(hue: Color): Color {
    val lab = hue.convert(ColorSpaces.Oklab)
    return Color(inkLightness, lab.green * inkChroma, lab.blue * inkChroma, 1f, ColorSpaces.Oklab).convert(ColorSpaces.Srgb)
}
