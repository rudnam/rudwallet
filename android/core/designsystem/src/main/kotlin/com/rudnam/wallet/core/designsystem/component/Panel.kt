package com.rudnam.wallet.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/** The space at a page's sides, which every page's list keeps, and what a row in it is padded by. */
val PageMargin = 16.dp

/** Reaches past the page's margins to the edges of the screen, so what's inside, padded by [margin], lines up with the page. */
fun Modifier.bleed(margin: Dp = PageMargin): Modifier = layout { measurable, constraints ->
    val extra = margin.roundToPx() * 2
    val placeable = measurable.measure(if (constraints.hasBoundedWidth) constraints.offset(horizontal = extra) else constraints)
    layout(constraints.constrainWidth(placeable.width - extra), placeable.height) { placeable.place(-extra / 2, 0) }
}

/**
 * A group on a page (rows, a summary), lying open on the page itself: no box, just its content
 * from edge to edge, with [RowDivider]s between rows. Its content is padded by [PageMargin].
 */
@Composable
fun WalletPanel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val contentColor = WalletTheme.colors.text
    if (onClick != null) {
        Surface(onClick, modifier.bleed(), color = Color.Transparent, contentColor = contentColor) { Column(content = content) }
    } else {
        Surface(modifier.bleed(), color = Color.Transparent, contentColor = contentColor) { Column(content = content) }
    }
}

/** A filled panel, for what stands out from the page: something to do (to check), or a message. */
@Composable
fun FilledPanel(modifier: Modifier = Modifier, color: Color = WalletTheme.colors.sunken, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = color, contentColor = WalletTheme.colors.text) { Column(content = content) }
}

/** The hairline between two rows, in line with their text. */
@Composable
fun RowDivider(modifier: Modifier = Modifier, start: Dp = PageMargin, end: Dp = PageMargin) {
    HorizontalDivider(modifier.padding(start = start, end = end), color = WalletTheme.colors.border)
}
