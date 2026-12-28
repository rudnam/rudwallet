package com.rudnam.wallet.feature.insights

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletMotion

// Small charts. Values are written out in text, so nothing is told by colour
// alone (docs/design).

/** Spending split by category, one part each in the category's colour, the list's order; it opens out from the left. */
@Composable
internal fun ShareBar(parts: List<Pair<Long, Color>>, modifier: Modifier = Modifier) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(520, easing = WalletMotion.EmphasizedDecelerate)) }
    Canvas(modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(5.dp))) {
        val gap = 2.dp.toPx()
        val total = parts.sumOf { it.first }.toFloat()
        val room = size.width - gap * (parts.size - 1)
        var x = 0f
        clipRect(right = size.width * shown.value) {
            for ((amount, color) in parts) {
                val w = (room * amount / total).coerceAtLeast(1f)
                drawRect(color, Offset(x, 0f), Size(w, size.height))
                x += w + gap
            }
        }
    }
}

