package com.rudnam.wallet.feature.goals

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rudnam.wallet.core.designsystem.component.chartLabelStyle
import com.rudnam.wallet.core.designsystem.component.rememberDrawnIn
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import com.rudnam.wallet.core.model.Plan
import com.rudnam.wallet.core.model.yearsFrom
import com.rudnam.wallet.core.ui.MoneyFormat
import java.time.YearMonth
import kotlin.math.asinh
import kotlin.math.pow

/** A goal on the chart: when it's reached, and what the user has then. */
internal data class LifeMark(
    val name: String,
    /** Years from now. */
    val years: Float,
    val value: Long,
    /** Under the line: a year, or an age. */
    val whenText: String,
)

/** The goals the chart marks: the ones on their way that will be reached. */
@Composable
internal fun Plan.marks(now: YearMonth, format: MoneyFormat): List<LifeMark> = goals.mapNotNull { g ->
    val ready = g.ready ?: return@mapNotNull null
    val worth = g.worthThen ?: return@mapNotNull null
    if (g.done) return@mapNotNull null
    val age = settings.ageIn(ready)
    LifeMark(g.name, ready.yearsFrom(now), worth, if (age != null) stringResource(R.string.feature_goals_age, age) else format.date(ready.atDay(1), "y"))
}

/**
 * What the user had, then what they'll have as the years go by, with each goal where it's
 * reached. The near years take more room than the far ones, and small sums more than large, so
 * next year's goal and one 40 years away are both plain to see. The website's LifeChart
 * (web/src/components/charts.tsx).
 */
@Composable
internal fun LifeChart(plan: Plan, marks: List<LifeMark>, now: YearMonth, format: MoneyFormat, modifier: Modifier = Modifier) {
    val colors = WalletTheme.colors
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val under = chartLabelStyle()
    val yStyle = under.copy(fontSize = 11.sp)
    val today = stringResource(R.string.feature_goals_today)
    val todayStyle = under.copy(color = colors.text, fontWeight = FontWeight.SemiBold)
    val nameStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp, lineHeight = 18.sp, color = colors.text, fontWeight = FontWeight.SemiBold)
    val description = stringResource(R.string.feature_goals_chart)
    val drawn = rememberDrawnIn()
    val past = plan.past.map { it.value }
    Canvas(modifier.fillMaxWidth().height(276.dp).semantics { contentDescription = description }) {
        val scale = LifeScale(
            width = size.width / density, height = size.height / density,
            past = past, ahead = plan.ahead.map { it.month.yearsFrom(now) to it.value }, marks = marks,
        )
        fun at(p: Pair<Float, Float>) = Offset(p.first.dp.toPx(), p.second.dp.toPx())
        fun line(points: List<Pair<Float, Float>>) = Path().apply {
            points.forEachIndexed { i, p -> at(p).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
        }
        val names = marks.map { measurer.measure(it.name, nameStyle, maxLines = 1) }
        val unders = marks.map { measurer.measure(it.whenText, under, maxLines = 1) }
        val todayText = measurer.measure(today, todayStyle)
        fun TextLayoutResult.wide() = this.size.width / density
        val placed = scale.place(names.map { it.wide() }, todayText.wide(), unders.map { it.wide() })
        for ((v, ty) in scale.yTicks) {
            val yp = ty.dp.toPx()
            drawLine(colors.border, Offset(scale.axis.dp.toPx(), yp), Offset(scale.right.dp.toPx(), yp), strokeWidth = 1.dp.toPx())
            val labelText = measurer.measure(format.compact(v), yStyle, maxLines = 1)
            drawText(labelText, topLeft = Offset((scale.axis - 6f).dp.toPx() - labelText.size.width, yp - labelText.size.height / 2f))
        }
        clipRect(right = size.width * drawn()) {
            if (past.size > 1) drawPath(line(scale.pastLine), colors.growFill, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(
                line(scale.aheadLine), colors.goalFill,
                style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1.dp.toPx(), 6.5.dp.toPx()))),
            )
            for (m in marks) {
                val c = at(scale.point(m.years, m.value))
                drawCircle(colors.surface, 5.5.dp.toPx(), c)
                drawCircle(colors.goalFill, 5.5.dp.toPx(), c, style = Stroke(2.6.dp.toPx()))
            }
            for ((i, spot) in placed.names) drawText(names[i], topLeft = Offset(spot.first.dp.toPx(), spot.second.dp.toPx() - names[i].firstBaseline))
        }
        drawCircle(colors.growFill, 6.dp.toPx(), at(scale.nowPoint))
        val base = (size.height - 4.dp.toPx())
        for ((i, left) in placed.unders) {
            val text = if (i < 0) todayText else unders[i]
            drawText(text, topLeft = Offset(left.dp.toPx(), base - text.firstBaseline))
        }
    }
}

/** Where everything goes on the chart, in dp. */
internal class LifeScale(
    private val width: Float,
    private val height: Float,
    past: List<Long>,
    ahead: List<Pair<Float, Long>>,
    private val marks: List<LifeMark>,
) {
    val axis: Float = 48f
    private val start = axis + if (past.size > 1) minOf(56f, (width - axis) * 0.18f) else 10f
    val right = width - 14
    private val floor = height - 28
    private val end = maxOf(1f, ahead.lastOrNull()?.first ?: 1f)
    private val max = maxOf(1L, past.maxOrNull() ?: 0, ahead.maxOfOrNull { it.second } ?: 0, marks.maxOfOrNull { it.value } ?: 0)

    private fun x(years: Float) = start + asinh(years / 2) / asinh(end / 2) * (right - start)

    private fun y(value: Long) = floor - (value.coerceAtLeast(0).toDouble() / max).pow(0.34).toFloat() * (floor - 40)

    fun point(years: Float, value: Long) = x(years) to y(value)

    val yTicks: List<Pair<Long, Float>> = buildList {
        val candidates = mutableListOf<Long>()
        var p = 1L
        while (p <= max) {
            for (m in listOf(1, 2, 5)) {
                val v = m * p
                if (v <= max) candidates += v
            }
            if (p > max / 10) break
            p *= 10
        }
        if (candidates.lastOrNull() != max && max > 1) candidates += max
        var lastY = Float.NEGATIVE_INFINITY
        for (v in candidates.asReversed()) {
            val ty = y(v)
            if (ty - lastY >= 42f && floor - ty >= 36f) {
                add(v to ty)
                lastY = ty
            }
        }
        add(0L to floor)
    }

    val pastLine = past.mapIndexed { i, v -> (if (past.size > 1) axis + 4 + i * (start - (axis + 4)) / (past.size - 1) else start) to y(v) }
    val aheadLine = ahead.map { point(it.first, it.second) }
    val nowPoint = start to y(past.lastOrNull() ?: ahead.firstOrNull()?.second ?: 0)

    /** Each name's left and baseline, by its mark's place in the list, and each label's left under the chart (-1: today). */
    class Placed(val names: Map<Int, Pair<Float, Float>>, val unders: Map<Int, Float>)

    /**
     * Names go over their marks, the furthest first; one that would run into another isn't
     * written (the list under the chart has them all). The same under the line, after today.
     */
    fun place(names: List<Float>, today: Float, unders: List<Float>): Placed {
        val taken = mutableListOf<Rect>()
        fun room(box: Rect): Boolean {
            if (box.left < axis || box.right > width || taken.any { box.left < it.right + 8 && box.right > it.left - 8 && box.top < it.bottom && box.bottom > it.top }) return false
            taken += box
            return true
        }
        val byName = mutableMapOf<Int, Pair<Float, Float>>()
        for (i in marks.indices.reversed()) {
            val (cx, cy) = point(marks[i].years, marks[i].value)
            val w = names[i]
            listOf(cx - 12 - w to cy - 13, cx - w / 2 to cy - 15, cx + 12 to cy + 20)
                .firstOrNull { (left, base) -> room(Rect(left, base - 14, left + w, base + 4)) }
                ?.let { byName[i] = it }
        }
        val byUnder = mutableMapOf<Int, Float>()
        fun under(i: Int, cx: Float, w: Float) {
            val left = maxOf(axis, cx - w / 2).coerceAtMost(maxOf(axis, width - w))
            if (room(Rect(left, height - 18, left + w, height))) byUnder[i] = left
        }
        under(-1, start, today)
        for (i in marks.indices.reversed()) under(i, x(marks[i].years), unders[i])
        return Placed(byName, byUnder)
    }
}
