package com.rudnam.wallet.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.component.rememberHaptics
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.designsystem.theme.figures
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * An amount day by day, a solid line up to the last day of [now], against
 * another, a dashed one over all [days]: spending added up against the usual
 * pace, or a value against what was put in. What [tell] says of the day
 * tapped (or dragged across) takes the legend's place under it.
 */
@Composable
fun PaceChart(
    days: Int,
    now: List<Long>,
    against: List<Long>?,
    labelFor: (Int) -> String,
    tick: (index: Int, dayDp: Float) -> String?,
    tell: (Int) -> String,
    compact: (Long) -> String,
    nowKey: String,
    againstKey: String,
    description: String,
    hint: String,
    /** The last day is today: a dot marks where it stands. */
    endsToday: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var selected by rememberSaveable(days) { mutableStateOf<Int?>(null) }
    val haptics = rememberHaptics()
    val measurer = rememberTextMeasurer()
    val colors = WalletTheme.colors
    val tickStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, color = colors.muted).figures()
    val max = niceMax(maxOf(now.maxOrNull() ?: 0, against?.maxOrNull() ?: 0))
    val axis = remember(max, compact) { listOf(0L, max / 2, max).map { it to compact(it) } }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(now, against) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(620, easing = WalletMotion.EmphasizedDecelerate))
    }

    Column(modifier) {
        Canvas(
            Modifier.fillMaxWidth().height(200.dp)
                .semantics { contentDescription = "$description. $hint" }
                .pointerInput(days) {
                    val plot = Plot(size.width.toFloat(), days, this)
                    detectTapGestures { offset ->
                        val i = plot.at(offset.x)
                        selected = if (i == selected) null else i
                        if (i != null) haptics.select()
                    }
                }
                .pointerInput(days) {
                    val plot = Plot(size.width.toFloat(), days, this)
                    detectHorizontalDragGestures { change, _ ->
                        val i = plot.at(change.position.x) ?: return@detectHorizontalDragGestures
                        change.consume()
                        if (i != selected) {
                            selected = i
                            haptics.select()
                        }
                    }
                },
        ) {
            drawPace(days, now, against, max, axis, selected, reveal.value, endsToday, tick, measurer, tickStyle, ChartColors(colors.chart, colors.muted, colors.ground, colors.border))
        }
        AnimatedContent(
            targetState = selected?.takeIf { it < days },
            contentKey = { it != null },
            transitionSpec = { fadeIn(WalletMotion.fadeIn()) togetherWith fadeOut(WalletMotion.fadeOut()) },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
            label = "pace-readout",
        ) { day ->
            if (day != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(labelFor(day), style = MaterialTheme.typography.bodySmall, color = colors.muted, maxLines = 1)
                    Text(tell(day), style = MaterialTheme.typography.bodySmall.figures(), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Key(nowKey, colors.chart, dashed = false)
                    if (against != null) Key(againstKey, colors.muted, dashed = true)
                }
            }
        }
    }
}

/** A line of the legend: a short stroke, solid or dashed, and what it is. */
@Composable
private fun Key(label: String, color: Color, dashed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(width = 16.dp, height = 8.dp)) {
            val dash = if (dashed) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())) else null
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 2.dp.toPx(), pathEffect = dash)
        }
        Text(label, style = MaterialTheme.typography.bodySmall, color = WalletTheme.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Where the days sit across the chart: the first at its left, past the scale, the last at its right. */
private class Plot(width: Float, private val days: Int, density: Density) {
    val left = with(density) { 44.dp.toPx() }
    private val pad = with(density) { 6.dp.toPx() }
    private val step = if (days > 1) (width - left - 2 * pad) / (days - 1) else 0f
    private val mid = (left + width) / 2
    val dayDp = step / density.density

    fun x(i: Int): Float = if (days > 1) left + pad + i * step else mid

    /** The day nearest [x], if it's right of the scale. */
    fun at(x: Float): Int? {
        if (days == 0 || x < left) return null
        if (days == 1) return 0
        return ((x - left - pad) / step).roundToInt().coerceIn(0, days - 1)
    }
}

private fun DrawScope.drawPace(
    days: Int,
    now: List<Long>,
    against: List<Long>?,
    max: Long,
    axis: List<Pair<Long, String>>,
    selected: Int?,
    reveal: Float,
    endsToday: Boolean,
    tick: (Int, Float) -> String?,
    measurer: TextMeasurer,
    tickStyle: TextStyle,
    colors: ChartColors,
) {
    val plot = Plot(size.width, days, this)
    val left = plot.left
    val bottom = 20.dp.toPx()
    val top = 12.dp.toPx()
    val h = size.height
    val w = size.width
    fun y(v: Long) = top + (h - top - bottom) * (1 - v.toFloat() / max)
    for ((v, label) in axis) {
        drawLine(colors.grid, Offset(left, y(v)), Offset(w, y(v)), strokeWidth = 1.dp.toPx())
        val text = measurer.measure(label, tickStyle)
        drawText(text, topLeft = Offset(left - 6.dp.toPx() - text.size.width, y(v) - text.size.height / 2))
    }
    if (days == 0) return

    fun line(values: List<Long>) = Path().apply {
        values.forEachIndexed { i, v -> if (i == 0) moveTo(plot.x(i), y(v)) else lineTo(plot.x(i), y(v)) }
    }
    against?.let { usual ->
        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
        drawPath(line(usual), colors.against, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
    }
    if (now.isNotEmpty()) {
        val spent = line(now)
        val last = now.lastIndex
        val area = Path().apply {
            addPath(spent)
            lineTo(plot.x(last), y(0))
            lineTo(plot.x(0), y(0))
            close()
        }
        val revealRight = left + (w - left) * reveal.coerceIn(0f, 1f)
        clipRect(right = revealRight) {
            drawPath(area, colors.now.copy(alpha = 0.1f))
            drawPath(spent, colors.now, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        // Where it stands today, once the line has got there.
        if ((last < days - 1 || endsToday) && plot.x(last) <= revealRight) {
            val end = Offset(plot.x(last), y(now[last]))
            drawCircle(colors.surface, 6.5.dp.toPx(), end)
            drawCircle(colors.now, 4.5.dp.toPx(), end)
        }
    }

    selected?.takeIf { it in 0..<days }?.let { i ->
        val x = plot.x(i)
        drawLine(colors.grid, Offset(x, top), Offset(x, y(0)), strokeWidth = 1.dp.toPx())
        against?.let { u ->
            drawCircle(colors.surface, 4.dp.toPx(), Offset(x, y(u[i])))
            drawCircle(colors.against, 4.dp.toPx(), Offset(x, y(u[i])), style = Stroke(1.5.dp.toPx()))
        }
        if (i < now.size) {
            drawCircle(colors.surface, 5.5.dp.toPx(), Offset(x, y(now[i])))
            drawCircle(colors.now, 4.dp.toPx(), Offset(x, y(now[i])))
        }
    }

    for (i in 0..<days) {
        val label = tick(i, plot.dayDp) ?: continue
        val text = measurer.measure(label, tickStyle)
        val tx = (plot.x(i) - text.size.width / 2).coerceIn(left, w - text.size.width)
        drawText(text, topLeft = Offset(tx, h - text.size.height))
    }
}

/** The chart's colours: the solid line's, the dashed one's, the [surface] it's drawn on, and the [grid]. */
private data class ChartColors(val now: Color, val against: Color, val surface: Color, val grid: Color)

/** A round top for the scale: 1, 2, 2.5 or 5 of a power of ten at or above [v]. */
fun niceMax(v: Long): Long {
    if (v <= 0) return 1
    val p = 10.0.pow(floor(log10(v.toDouble())))
    for (m in listOf(1.0, 2.0, 2.5, 5.0, 10.0)) if (v <= m * p) return (m * p).toLong()
    return (10 * p).toLong()
}
