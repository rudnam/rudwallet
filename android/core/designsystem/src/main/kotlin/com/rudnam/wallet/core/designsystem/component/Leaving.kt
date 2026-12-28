package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The rows of a [RowsThatLeave]: which way each goes (right by default), and how far what's
 * drawn is from the height they take. In a lazy list that height changes at once, and the list
 * moves what's below on a spring; the rows close up on the same one, so the two move as one.
 */
@Stable
class Leaving {
    private val sides = mutableMapOf<Any, Int>()
    internal var rows by mutableStateOf<List<Row<*>>>(emptyList())

    fun left(key: Any) {
        sides[key] = -1
    }

    /** It fades where it is, as something that isn't a row of the list does. */
    fun still(key: Any) {
        sides[key] = 0
    }

    internal fun side(key: Any) = sides[key] ?: 1

    /** How much taller the rows are drawn than laid out (shorter, below 0, while one opens), in pixels. */
    internal val overhang: Float get() = rows.sumOf { row -> row.height?.let { (it.value - it.targetValue).toDouble() } ?: 0.0 }.toFloat()
}

/** A panel's [color] in its [shape], holding [leaving]'s rows, as tall as they're drawn. */
fun Modifier.closingUp(leaving: Leaving, shape: Shape, color: Color): Modifier = graphicsLayer {
    clip = true
    this.shape = AsTall(shape) { leaving.overhang + it }
}.drawBehind { drawRect(color, size = size.copy(height = size.height + leaving.overhang)) }

/** [shape] at another height than what it's on. */
private class AsTall(private val shape: Shape, private val height: (Float) -> Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        shape.createOutline(size.copy(height = height(size.height).coerceAtLeast(0f)), layoutDirection, density)
}

internal class Row<T>(val key: Any, item: T, val arriving: Boolean) {
    var item by mutableStateOf(item)
    var there by mutableStateOf(true)

    /** How tall it's drawn, on its way to how tall it is; unknown until it's measured. */
    var height by mutableStateOf<Animatable<Float, AnimationVector1D>?>(null)
    val gone = Animatable(0f)
}

/**
 * Rows in a column where one that's dealt with slides off to the side while the rest close up,
 * and one that arrives opens its own space, rather than either happening in one frame. The panel
 * around them needs [closingUp].
 */
@Composable
fun <T> RowsThatLeave(items: List<T>, key: (T) -> Any, leaving: Leaving, content: @Composable (T) -> Unit) {
    var rows by remember { mutableStateOf(items.map { Row(key(it), it, arriving = false) }.also { leaving.rows = it }) }
    val keys = items.map(key)
    // The rows there now, each one that left still in its old place until it's gone.
    LaunchedEffect(items) {
        val next = items.map { item -> rows.firstOrNull { it.key == key(item) }?.also { it.item = item } ?: Row(key(item), item, arriving = true) }.toMutableList()
        rows.forEachIndexed { i, row -> if (row.key !in keys) next.add(i.coerceAtMost(next.size), row) }
        next.forEach { it.there = it.key in keys }
        rows = next
        leaving.rows = next
    }
    val scope = rememberCoroutineScope()
    Layout(
        content = {
            for (row in rows) {
                key(row.key) {
                    Box(
                        Modifier.graphicsLayer {
                            val shown = row.height?.value
                            clip = true
                            shape = AsTall(RectangleShape) { shown ?: it }
                            alpha = 1 - row.gone.value
                            translationX = leaving.side(row.key) * row.gone.value * size.width / 2
                        },
                    ) { content(row.item) }
                    LaunchedEffect(row.there) {
                        if (row.there) row.gone.snapTo(0f) else row.gone.animateTo(1f, WalletMotion.fadeOut())
                    }
                    LaunchedEffect(row.there, row.height?.isRunning) {
                        val height = row.height
                        if (!row.there && height != null && height.targetValue == 0f && height.value == 0f) {
                            rows = rows - row
                            leaving.rows = rows
                        }
                    }
                }
            }
        },
    ) { measurables, constraints ->
        // Read here, so what moves a row is laid out again without composing it.
        val placeables = measurables.map { it.measure(Constraints(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth)) }
        val shown = rows.take(placeables.size)
        shown.forEachIndexed { i, row ->
            val to = if (row.there) placeables[i].height.toFloat() else 0f
            val height = row.height ?: Animatable(if (row.arriving) 0f else to).also { row.height = it }
            if (height.targetValue != to) scope.launch { height.animateTo(to, ClosingUp) }
        }
        layout(constraints.maxWidth, shown.indices.sumOf { i -> if (shown[i].there) placeables[i].height else 0 }) {
            var y = 0f
            shown.forEachIndexed { i, row ->
                placeables[i].place(0, y.roundToInt())
                y += row.height?.value ?: placeables[i].height.toFloat()
            }
        }
    }
}

/** What a lazy list moves its items with (animateItem's own default). */
private val ClosingUp = spring<Float>(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 1f)
