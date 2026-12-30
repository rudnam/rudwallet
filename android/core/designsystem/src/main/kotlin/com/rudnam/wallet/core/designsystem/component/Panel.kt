package com.rudnam.wallet.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/** The space at a page's sides, and between a group's edge and what's in it. */
val PageMargin = 16.dp

/** Where a hairline starts in a group whose rows open with an icon: at their text. */
val IconRowInset = PageMargin + ListLeadingSize + ListLeadingGap

/** Whether this is on a white group (or a sheet, which is one) rather than on the ground: a quiet button is tinted there, and white on the ground. */
internal val LocalOnGroup = compositionLocalOf { false }

/**
 * A group on a page (rows, a summary): white, with round corners, over the ground, and with
 * [RowDivider]s between rows. What isn't a row is padded by [PageMargin].
 */
@Composable
fun WalletPanel(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    /** Other than all round where it goes on in the next one (a list's days). */
    shape: Shape = MaterialTheme.shapes.medium,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = WalletTheme.colors
    CompositionLocalProvider(LocalOnGroup provides true) {
        if (onClick != null) {
            Surface(onClick, modifier, shape = shape, color = colors.surface, contentColor = colors.text) { Column(content = content) }
        } else {
            Surface(modifier, shape = shape, color = colors.surface, contentColor = colors.text) { Column(content = content) }
        }
    }
}

/** The hairline between two rows, from where their text starts ([IconRowInset] where they open with an icon) to the group's edge. */
@Composable
fun RowDivider(modifier: Modifier = Modifier, start: Dp = PageMargin, end: Dp = 0.dp) {
    HorizontalDivider(modifier.padding(start = start, end = end), color = WalletTheme.colors.border)
}

/** The first of something, where its list would be: a group that's one button. */
@Composable
fun AddFirst(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    WalletPanel(modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            LineIcon(WalletIcons.plus, contentDescription = null, size = 20.dp, bold = true)
            Text(text, style = MaterialTheme.typography.titleSmall)
        }
    }
}
