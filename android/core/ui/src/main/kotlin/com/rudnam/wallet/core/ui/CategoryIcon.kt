package com.rudnam.wallet.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.component.IconCircle
import com.rudnam.wallet.core.designsystem.component.ListLeadingSize
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.mixedWith
import com.rudnam.wallet.core.designsystem.theme.parseHexColor
import com.rudnam.wallet.core.model.Category

/** How much of a circle its glyph takes, whatever its size. */
private const val GLYPH = 0.53f

/**
 * A category's mark: its line icon (or initial), white on a circle in the category's colour,
 * with a ring round it when [selected]. Without a category, a question mark in an outline,
 * orange for a record [waiting] for one, so it stands out.
 */
@Composable
fun CategoryIcon(category: Category?, modifier: Modifier = Modifier, waiting: Boolean = false, selected: Boolean = false) {
    val colors = WalletTheme.colors
    if (category == null) {
        val line = if (waiting) colors.attention else colors.edge
        Box(
            modifier.size(ListLeadingSize).drawBehind {
                val w = 1.6.dp.toPx()
                drawCircle(line, radius = (size.minDimension - w) / 2, style = Stroke(w))
            },
            contentAlignment = Alignment.Center,
        ) {
            LineIcon(WalletIcons.question, contentDescription = null, Modifier.fillMaxSize(GLYPH), tint = if (waiting) colors.attention else colors.muted)
        }
        return
    }
    val ring by animateFloatAsState(if (selected) 1f else 0f, label = "category-ring")
    Box(
        modifier
            .size(ListLeadingSize)
            .drawBehind {
                if (ring > 0f) {
                    val w = 2.dp.toPx()
                    drawCircle(colors.text.copy(alpha = ring), radius = size.minDimension / 2 + w * (1.5f * ring + 0.5f) - w / 2, style = Stroke(w))
                }
            }
            .background(categoryColor(category), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val glyph = WalletIcons.glyph(category.icon)
        when {
            glyph != null -> LineIcon(glyph, contentDescription = null, Modifier.fillMaxSize(GLYPH), tint = Color.White, stroke = 2f)
            category.name.isNotEmpty() -> Text(category.name.take(1).uppercase(), style = MaterialTheme.typography.titleSmall, color = Color.White)
            else -> LineIcon(WalletIcons.dot, contentDescription = null, Modifier.fillMaxSize(GLYPH), tint = Color.White)
        }
    }
}

/** A category's colour as its circle (and its part of a bar) is drawn; grey for none. */
@Composable
fun categoryColor(category: Category?): Color {
    val colors = WalletTheme.colors
    return (parseHexColor(category?.color) ?: TransferColor).mixedWith(Color.Black, colors.categoryMix)
}

/** The grey of a transfer's circle, and of what has no category. */
internal val TransferColor = Color(0xFF7C7A85)

/** What stands for a category on a transfer, which has none. */
@Composable
fun TransferIcon(modifier: Modifier = Modifier) = IconCircle(WalletIcons.transfer, TransferColor.mixedWith(Color.Black, WalletTheme.colors.categoryMix), modifier)
