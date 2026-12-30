package com.rudnam.wallet.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.IconTile
import com.rudnam.wallet.core.designsystem.component.ListLeadingSize
import com.rudnam.wallet.core.designsystem.component.TileShape
import com.rudnam.wallet.core.designsystem.component.inkOf
import com.rudnam.wallet.core.designsystem.component.tileOf
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.mixedWith
import com.rudnam.wallet.core.designsystem.theme.parseHexColor
import com.rudnam.wallet.core.model.Category

/**
 * A category's mark: its solid icon (or initial) in its colour on a pale tile of it, with a line
 * round it when [selected]. Without a category, a question mark, orange for a record [waiting]
 * for one, so it stands out.
 */
@Composable
fun CategoryIcon(category: Category?, modifier: Modifier = Modifier, waiting: Boolean = false, selected: Boolean = false) {
    val colors = WalletTheme.colors
    if (category == null) {
        if (waiting) IconTile(WalletIcons.question, colors.tileOf(colors.attention), colors.attention, modifier) else IconTile(WalletIcons.question, colors.sunken, colors.muted, modifier)
        return
    }
    val hue = parseHexColor(category.color) ?: TransferColor
    val ring by animateFloatAsState(if (selected) 1f else 0f, label = "category-ring")
    val marked = modifier.size(ListLeadingSize).drawBehind {
        if (ring == 0f) return@drawBehind
        val w = 2.dp.toPx()
        val out = w * (1.5f * ring + 0.5f)
        drawRoundRect(
            colors.text.copy(alpha = ring), Offset(-out + w / 2, -out + w / 2), Size(size.width + out * 2 - w, size.height + out * 2 - w),
            CornerRadius(size.minDimension * 0.3f + out - w / 2), style = Stroke(w),
        )
    }
    val glyph = WalletIcons.glyph(category.icon)
    if (glyph != null || category.name.isEmpty()) {
        IconTile(glyph ?: WalletIcons.dot, hue, marked)
    } else {
        Box(marked.background(colors.tileOf(hue), TileShape), contentAlignment = Alignment.Center) {
            Text(category.name.take(1).uppercase(), style = MaterialTheme.typography.titleSmall, color = colors.inkOf(hue))
        }
    }
}

/** A category's colour as its part of a bar is drawn; grey for none. */
@Composable
fun categoryColor(category: Category?): Color {
    val colors = WalletTheme.colors
    return (parseHexColor(category?.color) ?: TransferColor).mixedWith(Color.Black, colors.categoryMix)
}

/** The grey of a transfer's tile, and of what has no category. */
internal val TransferColor = Color(0xFF7C7A85)

/** What stands for a category on a transfer, which has none. */
@Composable
fun TransferIcon(modifier: Modifier = Modifier) = IconTile(WalletIcons.transfer, TransferColor, modifier)
