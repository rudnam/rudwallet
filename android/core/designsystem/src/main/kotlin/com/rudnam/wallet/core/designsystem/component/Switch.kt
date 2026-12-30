package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/**
 * On or off: green when it's on, light or dark. Imported in place of Material's own.
 * [onCheckedChange] is null where the row it's in is what's tapped.
 */
@Composable
fun Switch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = WalletTheme.colors
    val at by animateFloatAsState(if (checked) 1f else 0f, WalletMotion.pageSpring(), label = "switch")
    val track by animateColorAsState(if (checked) colors.growFill else if (colors.isDark) colors.edge else colors.fill, label = "switch-track")
    val touch = if (onCheckedChange != null) Modifier.minimumInteractiveComponentSize().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange) else Modifier
    Canvas(modifier.then(touch).size(46.dp, 28.dp).alpha(if (enabled) 1f else 0.45f)) {
        drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
        val r = 11.dp.toPx()
        val inset = size.height / 2
        val x = inset + (size.width - inset * 2) * at
        drawCircle(Color.Black.copy(alpha = 0.12f), r, Offset(x, inset + 1.dp.toPx()))
        drawCircle(Color.White, r, Offset(x, inset))
    }
}
