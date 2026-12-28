package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import kotlinx.coroutines.launch

/**
 * A few choices side by side, one of them chosen (Week, Month, Year): words over a hairline,
 * the chosen one underlined in the accent. The line slides to a new choice, changing its
 * length on the way. [description] says what's being chosen, for TalkBack.
 */
@Composable
fun <T> UnderlineTabs(choices: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, description: String, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val places = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val index = choices.indexOfFirst { it.first == selected }
    val left = remember { Animatable(-1f) }
    val right = remember { Animatable(-1f) }
    val target = places[index]
    LaunchedEffect(target) {
        val (l, r) = target ?: return@LaunchedEffect
        if (left.value < 0f) {
            left.snapTo(l)
            right.snapTo(r)
        } else {
            launch { left.animateTo(l, WalletMotion.pageSpring()) }
            launch { right.animateTo(r, WalletMotion.pageSpring()) }
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind {
                val line = 1.dp.toPx()
                drawRect(colors.border, Offset(0f, size.height - line), Size(size.width, line))
            }
            .horizontalScroll(rememberScrollState())
            .drawBehind {
                // Before it has moved, where it belongs: it doesn't slide in as the page opens.
                val l = if (left.value < 0f) target?.first else left.value
                val r = if (left.value < 0f) target?.second else right.value
                if (l != null && r != null) drawRect(colors.action, Offset(l, size.height - 2.dp.toPx()), Size(r - l, 2.dp.toPx()))
            }
            .selectableGroup()
            .semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        choices.forEachIndexed { i, (choice, label) ->
            val ink by animateColorAsState(if (i == index) colors.text else colors.muted, label = "tab-ink")
            Box(
                Modifier
                    .height(44.dp)
                    .onPlaced { places[i] = it.positionInParent().x to it.positionInParent().x + it.size.width }
                    .selectable(i == index, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.RadioButton) { onSelect(choice) },
                contentAlignment = Alignment.Center,
            ) { Text(label, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1) }
        }
    }
}
