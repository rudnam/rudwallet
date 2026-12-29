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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures

/** How big a row's leading circle is, on every list, and the space after it. */
val ListLeadingSize = 38.dp
val ListLeadingGap = 13.dp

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
    minHeight: Dp = 62.dp,
) {
    val colors = WalletTheme.colors
    val type = MaterialTheme.typography
    val containerColor by animateColorAsState(if (selected) colors.actionSoft else Color.Transparent, label = "listitem-bg")
    Row(
        Modifier.fillMaxWidth().drawBehind { drawRect(containerColor) }.then(modifier)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = minHeight)
            .padding(horizontal = PageMargin, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(ListLeadingGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            CompositionLocalProvider(LocalContentColor provides colors.text) { ProvideTextStyle(type.bodyMedium, headline) }
            supporting?.let { CompositionLocalProvider(LocalContentColor provides colors.muted) { ProvideTextStyle(type.bodySmall, it) } }
        }
        trailing?.let { CompositionLocalProvider(LocalContentColor provides colors.text) { ProvideTextStyle(type.bodyMedium.figures(), it) } }
    }
}

/** A line icon, a row's leading picture when it has no category. */
@Composable
fun IconTile(glyph: String, modifier: Modifier = Modifier, tint: Color = WalletTheme.colors.muted) {
    LineIcon(glyph, contentDescription = null, modifier, tint = tint, size = 23.dp)
}

/** A white line icon on a solid circle: a category's, in its colour, or a transfer's. */
@Composable
fun IconCircle(glyph: String, color: Color, modifier: Modifier = Modifier, tint: Color = Color.White) {
    Box(modifier.size(ListLeadingSize).background(color, CircleShape), contentAlignment = Alignment.Center) {
        LineIcon(glyph, contentDescription = null, Modifier.fillMaxSize(0.53f), tint = tint, stroke = 2f)
    }
}
