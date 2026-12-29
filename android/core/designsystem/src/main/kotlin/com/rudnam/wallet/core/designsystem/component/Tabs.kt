package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/**
 * A period to look at (Week, Month, Year): words side by side, on a pill that slides to the
 * one chosen. [description] says what's being chosen, for TalkBack.
 */
@Composable
fun <T> Periods(choices: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, description: String, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val index = choices.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val at by animateFloatAsState(index.toFloat(), WalletMotion.pageSpring(), label = "period")
    Row(
        modifier
            .offset(x = (-6).dp)
            .widthIn(max = 62.dp * choices.size)
            .fillMaxWidth()
            .height(34.dp)
            .drawBehind {
                val w = size.width / choices.size
                drawRoundRect(colors.fill, Offset(w * at, 0f), Size(w, size.height), CornerRadius(size.height / 2))
            }
            .selectableGroup()
            .semantics { contentDescription = description },
    ) {
        choices.forEachIndexed { i, (choice, label) -> Choice(label, i == index, Modifier.weight(1f)) { onSelect(choice) } }
    }
}

/** One of two or three kinds of the same thing (Expense, Income, Transfer), in a tray whose raised part slides to the one chosen. */
@Composable
fun <T> Segmented(choices: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, description: String, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = WalletTheme.colors
    val index = choices.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val at by animateFloatAsState(index.toFloat(), WalletMotion.pageSpring(), label = "segment")
    Row(
        modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(colors.sunken, MaterialTheme.shapes.small)
            .padding(3.dp)
            .drawBehind {
                val w = size.width / choices.size
                val round = CornerRadius(8.dp.toPx())
                drawRoundRect(Color.Black.copy(alpha = 0.09f), Offset(w * at, 1.dp.toPx()), Size(w, size.height), round)
                drawRoundRect(colors.raised, Offset(w * at, 0f), Size(w, size.height), round)
            }
            .selectableGroup()
            .semantics { contentDescription = description },
    ) {
        choices.forEachIndexed { i, (choice, label) -> Choice(label, i == index, Modifier.weight(1f).fillMaxHeight(), enabled, small = choices.size > 3) { onSelect(choice) } }
    }
}

@Composable
private fun Choice(label: String, chosen: Boolean, modifier: Modifier, enabled: Boolean = true, small: Boolean = false, onSelect: () -> Unit) {
    val colors = WalletTheme.colors
    val ink by animateColorAsState(if (chosen) colors.text else colors.muted, label = "choice-ink")
    Box(
        modifier.fillMaxHeight().selectable(chosen, remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.RadioButton, onClick = onSelect),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge.copy(fontSize = if (small) 14.sp else 15.5.sp), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}
