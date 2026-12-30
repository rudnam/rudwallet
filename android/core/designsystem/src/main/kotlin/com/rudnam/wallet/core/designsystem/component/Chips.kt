package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/**
 * A choice among several as a pill: white on the ground, tinted on a white group or sheet; the one
 * chosen is outlined. Imported in place of Material's own.
 */
@Composable
fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = WalletTheme.colors
    val rest = if (LocalOnGroup.current) colors.sunken else colors.surface
    val ground by animateColorAsState(if (selected) colors.actionSoft else rest, label = "chip-ground")
    val line by animateColorAsState(if (selected) colors.text else rest, label = "chip-line")
    val press = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = press,
        modifier = modifier.gives(press).semantics { this.selected = selected },
        enabled = enabled,
        shape = CircleShape,
        color = ground,
        contentColor = if (enabled) colors.text else colors.muted,
        border = BorderStroke(1.2.dp, line),
    ) {
        Row(Modifier.heightIn(min = 36.dp).padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            leadingIcon?.invoke()
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), label)
            trailingIcon?.invoke()
        }
    }
}

/** A small action among others like it (a suggested name, a subcategory to change), as a pill like [FilterChip]. */
@Composable
fun ActionChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = WalletTheme.colors
    val press = remember { MutableInteractionSource() }
    Surface(onClick, modifier.gives(press), shape = CircleShape, color = if (LocalOnGroup.current) colors.sunken else colors.surface, contentColor = colors.text, interactionSource = press) {
        Row(Modifier.heightIn(min = 36.dp).padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            leadingIcon?.invoke()
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), label)
        }
    }
}
