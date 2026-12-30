package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.mixedWith
import kotlin.math.roundToInt

// Small charts, the website's (web/src/components/charts.tsx). Every value they show is also
// written out in words beside them.

/** The text under a chart. */
@Composable
fun chartLabelStyle(): TextStyle = MaterialTheme.typography.labelSmall.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize * 1.08f, color = WalletTheme.colors.muted)

/** How much of a chart is drawn: it draws itself once, from the left. */
@Composable
fun rememberDrawnIn(vararg keys: Any?): () -> Float {
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(*keys) {
        drawn.snapTo(0f)
        drawn.animateTo(1f, tween(700, easing = WalletMotion.EmphasizedDecelerate))
    }
    return { drawn.value }
}

/**
 * A line that becomes another one (a year of days, then a month of them) bends into it. What's
 * returned is asked where a point stands now, given where it's going to, both from 0 (the lowest) to 1.
 */
@Composable
private fun rememberBend(values: List<Long>, against: List<Long>): (to: Float, i: Int, last: Int) -> Float {
    val heights = remember(values, against) {
        val low = minOf(values.minOrNull() ?: 0, against.minOrNull() ?: Long.MAX_VALUE)
        val high = maxOf(values.maxOrNull() ?: 0, against.maxOrNull() ?: Long.MIN_VALUE)
        values.map { if (high == low) 0.5f else ((it - low).toDouble() / (high - low)).toFloat() }
    }
    val state = remember { object { var before: List<Float> = heights; var now: List<Float> = heights; val progress = Animatable(1f) } }
    var move by remember { mutableIntStateOf(0) }
    LaunchedEffect(heights) {
        if (state.now == heights) return@LaunchedEffect
        // On from where it is, if it's still bending.
        val p = state.progress.value
        state.before = if (p >= 1f) state.now else state.now.indices.map { i -> state.before.alongAt(i, state.now.lastIndex).let { it + (state.now[i] - it) * p } }
        state.now = heights
        state.progress.snapTo(0f)
        move++
        state.progress.animateTo(1f, tween(BEND, easing = WalletMotion.EmphasizedDecelerate))
    }
    return { to, i, last ->
        move
        // Just changed: still the line before, till the bend sets off.
        val from = if (state.now === heights) state.before else state.now
        val p = if (state.now === heights) state.progress.value else 0f
        from.alongAt(i, last).let { if (from.isEmpty()) to else it + (to - it) * p }
    }
}

/** How high a line stands as far along as point [i] is of [last], between two of its points where it falls there. */
private fun List<Float>.alongAt(i: Int, last: Int): Float {
    if (isEmpty()) return 0f
    val at = if (last > 0) i.toFloat() / last * lastIndex else lastIndex.toFloat()
    val a = at.toInt().coerceIn(0, lastIndex)
    val b = (a + 1).coerceAtMost(lastIndex)
    return this[a] + (this[b] - this[a]) * (at - a)
}

private const val BEND = 450

/** A smooth line through the points that never rises above or dips below them (a monotone cubic). */
fun smoothLine(points: List<Offset>): Path = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points[0].x, points[0].y)
    if (points.size == 1) return@apply
    val slope = points.zipWithNext { a, b -> (b.y - a.y) / (b.x - a.x) }
    val tangent = points.indices.map { i ->
        when (i) {
            0 -> slope.first()
            points.lastIndex -> slope.last()
            else -> {
                val (a, b) = slope[i - 1] to slope[i]
                if (a * b <= 0) 0f else 2 * a * b / (a + b)
            }
        }
    }
    points.zipWithNext().forEachIndexed { i, (a, b) ->
        val third = (b.x - a.x) / 3
        cubicTo(a.x + third, a.y + tangent[i] * third, b.x - third, b.y - tangent[i + 1] * third, b.x, b.y)
    }
}

/** What's written under a [LineChart], and under which point. */
data class Tick(val at: Int, val label: String)

/**
 * A value over time, up to now, with a quieter one ([against]) over the same days. A finger drawn
 * along it points at one moment, and [onPoint] hears which (null once it lifts), for the page to
 * write its day and value where the current ones stand.
 */
@Composable
fun LineChart(
    values: List<Long>,
    ticks: List<Tick>,
    onPoint: (Int?) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    against: List<Long>? = null,
    /** What it's drawn on, which the dot is ringed with. */
    ground: Color = WalletTheme.colors.ground,
) {
    val colors = WalletTheme.colors
    val style = chartLabelStyle()
    val measurer = rememberTextMeasurer()
    val haptics = rememberHaptics()
    val drawn = rememberDrawnIn()
    val bend = rememberBend(values, against.orEmpty())
    val onPointNow by rememberUpdatedState(onPoint)
    var at by remember(values.size) { mutableStateOf<Int?>(null) }
    val last = values.lastIndex
    Canvas(
        modifier.fillMaxWidth().height(ChartHeight)
            .semantics { contentDescription = description }
            .pointerInput(last) {
                fun point(x: Float) {
                    val i = ((x - 2.dp.toPx()) / (size.width - 12.dp.toPx()) * last).roundToInt().coerceIn(0, last)
                    if (i == at) return
                    at = i
                    haptics.select()
                    onPointNow(i)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Sideways it's the chart's; up or down, the page scrolls.
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (start != null) {
                        point(start.position.x)
                        horizontalDrag(start.id) {
                            it.consume()
                            point(it.position.x)
                        }
                        at = null
                        onPointNow(null)
                    }
                }
            },
    ) {
        val top = 16.dp.toPx()
        val floor = size.height - 25.dp.toPx()
        val all = values + against.orEmpty()
        val low = all.minOrNull() ?: 0
        val high = all.maxOrNull() ?: 0
        fun x(i: Int) = if (last > 0) 2.dp.toPx() + i * (size.width - 12.dp.toPx()) / last else size.width / 2
        val room = 12.dp.toPx()
        // How high it stands, on its way from the line before; a value that never changes runs along the middle.
        fun y(v: Long, i: Int) = floor - room - bend(if (high == low) 0.5f else ((v - low).toDouble() / (high - low)).toFloat(), i, last) * (floor - room - top)
        for (v in listOf(top, (top + floor) / 2, floor)) drawLine(colors.fill, Offset(0f, v), Offset(size.width, v), 1.dp.toPx())
        if (values.isEmpty()) return@Canvas
        fun line(list: List<Long>) = smoothLine(list.mapIndexed { i, v -> Offset(x(i), y(v, i)) })
        val edge = 20.dp.toPx()
        clipRect(left = -edge, top = -edge, right = -edge + (size.width + edge * 2) * drawn(), bottom = size.height + edge) {
            against?.let { drawPath(line(it), colors.muted.copy(alpha = 0.55f), style = dots(2.dp.toPx(), 5.5.dp.toPx())) }
            drawPath(line(values), colors.growFill, style = Stroke(2.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val marked = (at ?: last).coerceIn(0, last)
        if (at != null) drawLine(colors.muted.copy(alpha = 0.5f), Offset(x(marked), top), Offset(x(marked), floor), 1.dp.toPx())
        val dot = Offset(x(marked), y(values[marked], marked))
        drawCircle(ground, 8.dp.toPx(), dot)
        drawCircle(colors.growFill, 5.dp.toPx(), dot)
        for (tick in ticks) {
            val text = measurer.measure(tick.label, style)
            // Kept inside the chart at both ends.
            val left = (x(tick.at) - text.size.width / 2f).coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f))
            drawText(text, topLeft = Offset(left, size.height - text.size.height))
        }
    }
}

private val ChartHeight = 170.dp

/** A line of round dots [width] across, [apart] from one to the next. */
fun dots(width: Float, apart: Float): Stroke =
    Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, apart)))

/** One of [PeriodBars]: its [label] under it, and what it is in words. */
data class PeriodBar(val key: String, val label: String, val amount: Long, val told: String)

/** What each of a few periods came to, the one being looked at in [color]. Each bar opens its period, if there's anything to open ([onChoose]). */
@Composable
fun PeriodBars(
    bars: List<PeriodBar>,
    chosen: Int,
    onChoose: ((Int) -> Unit)?,
    modifier: Modifier = Modifier,
    color: Color = WalletTheme.colors.spendFill,
    height: Dp = 118.dp,
) {
    val colors = WalletTheme.colors
    val max = maxOf(1L, bars.maxOfOrNull { it.amount } ?: 0)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        bars.forEachIndexed { i, bar ->
            Column(
                Modifier.weight(1f)
                    .then(if (onChoose != null) Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { onChoose(i) } else Modifier)
                    .clearAndSetSemantics {
                        contentDescription = bar.told
                        if (onChoose != null) {
                            selected = i == chosen
                            role = Role.Tab
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Bar("period:${bar.key}", bar.amount.toFloat() / max, if (i == chosen) color else colors.fill, 6.dp, Modifier.fillMaxWidth().height(height))
                Text(
                    bar.label,
                    style = chartLabelStyle(),
                    fontWeight = if (i == chosen) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (i == chosen) colors.text else colors.muted,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun Bar(name: String, share: Float, color: Color, round: Dp, modifier: Modifier) {
    val (move, progress) = moving(share.toDouble(), name)
    val ink by animateColorAsState(color, label = "bar")
    Canvas(modifier) {
        val h = maxOf(4.dp.toPx(), size.height * move.at(progress.value))
        val r = minOf(round.toPx(), h / 2)
        drawRoundRect(ink, Offset(0f, size.height - h), Size(size.width, h), CornerRadius(r))
    }
}

/** The same, small: only its shape, the last one in orange. */
@Composable
fun MiniBars(name: String, amounts: List<Long>, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val max = maxOf(1L, amounts.maxOrNull() ?: 0)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        amounts.forEachIndexed { i, a ->
            Bar("$name:${amounts.size - i}", a.toFloat() / max, if (i == amounts.lastIndex) colors.spendFill else colors.fill, 4.dp, Modifier.size(18.dp, 40.dp))
        }
    }
}

/** How full something is, as a ring; [name] lets it move on from where it last stood. [more]: how full it could be, lighter. */
@Composable
fun Ring(name: String, share: Float, size: Dp, stroke: Dp, modifier: Modifier = Modifier, more: Float? = null, content: @Composable BoxScope.() -> Unit = {}) {
    val colors = WalletTheme.colors
    val (move, progress) = moving(share.coerceIn(0f, 1f).toDouble(), "ring:$name")
    val track = colors.goalFill.mixedWith(colors.surface, 0.2f)
    val could = colors.goalFill.mixedWith(colors.surface, 0.5f)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val topLeft = Offset(w / 2, w / 2)
            val box = Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, false, topLeft, box, style = Stroke(w))
            if (more != null && more > share) drawArc(could, -90f, 360f * more.coerceAtMost(1f), false, topLeft, box, style = Stroke(w, cap = StrokeCap.Round))
            // Nothing saved is an empty ring, not a dot.
            val at = move.at(progress.value)
            if (at > 0f) drawArc(colors.goalFill, -90f, 360f * at, false, topLeft, box, style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

/** A share of a whole, 0 to 1, as a bar in [color], from where it last stood ([name]). */
@Composable
fun ShareLine(name: String, share: Float, color: Color, modifier: Modifier = Modifier) {
    val track = WalletTheme.colors.fill
    val (move, progress) = moving(share.coerceIn(0f, 1f).toDouble(), "share:$name")
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        drawBar(track, 1f)
        val at = move.at(progress.value)
        if (at > 0f) drawBar(color, at)
    }
}

private fun DrawScope.drawBar(color: Color, share: Float) =
    drawRoundRect(color, size = Size(maxOf(size.height, size.width * share), size.height), cornerRadius = CornerRadius(size.height / 2))
