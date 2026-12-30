package com.rudnam.wallet.feature.start

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.ui.goalGlyph
import kotlin.math.exp
import kotlinx.coroutines.launch

/**
 * The road from now to the goal. Putting more in each month, or having more already, brings it
 * closer. [share]: how long it takes against what's usual, where 1 is as long as most.
 * It's drawn once, from now to there; after that the goal only moves.
 */
@Composable
internal fun Road(icon: String, share: Float, label: String, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val text = rememberTextMeasurer()
    val small = MaterialTheme.typography.bodySmall
    val now = stringResource(R.string.feature_start_now)
    val glyph = remember(icon) { PathParser().parsePathString(goalGlyph(icon)).toPath() }
    // As long as most, and it's nearly across; longer than that goes on to the edge ever more slowly.
    val far by animateFloatAsState(1 - exp(-2.2f * share), WalletMotion.dragged(), label = "road")
    val line = remember { Animatable(0f) }
    val end = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { line.animateTo(1f, tween(700, easing = WalletMotion.EmphasizedDecelerate)) }
        end.animateTo(1f, tween(400, delayMillis = 240, easing = WalletMotion.EmphasizedDecelerate))
    }
    Canvas(modifier.fillMaxWidth().height(226.dp).clearAndSetSemantics {}) {
        val start = Offset(8.dp.toPx(), size.height - 58.dp.toPx())
        val top = 46.dp.toPx()
        val goal = Offset(
            start.x + (size.width - top - start.x) * maxOf(0.12f, far),
            start.y - (start.y - top) * maxOf(0.3f, far),
        )
        val ground = size.height - 25.5.dp.toPx()
        drawLine(colors.border, Offset(0f, ground), Offset(size.width, ground), 1.dp.toPx())
        drawLine(
            colors.goalFill, start, start + (goal - start) * line.value, 3.dp.toPx(), StrokeCap.Round,
            PathEffect.dashPathEffect(floatArrayOf(0.1.dp.toPx(), 8.dp.toPx())),
        )
        drawCircle(colors.positive, 7.dp.toPx(), start)
        if (end.value > 0f) {
            // It grows out of nearly its size: from nothing, it would look thrown at the page.
            val grown = 0.6f + 0.4f * end.value
            withTransform({
                scale(grown, grown, goal)
            }) {
                drawCircle(colors.goalFill, 23.dp.toPx(), goal, alpha = end.value)
                val half = 11.dp.toPx()
                val px = half / 12f
                withTransform({
                    translate(goal.x - half, goal.y - half)
                    scale(px, px, Offset.Zero)
                }) { drawPath(glyph, Color.White, alpha = end.value, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            }
        }
        val baseline = size.height - 20.dp.toPx()
        drawText(text, now, Offset(0f, baseline), small.copy(color = colors.muted))
        if (label.isNotEmpty()) {
            val said = text.measure(label, small.copy(color = colors.text, fontWeight = FontWeight.SemiBold), maxLines = 1)
            val x = (maxOf(goal.x, 84.dp.toPx()) - said.size.width / 2).coerceAtMost(size.width - said.size.width)
            drawText(said, topLeft = Offset(x, baseline))
        }
    }
}
