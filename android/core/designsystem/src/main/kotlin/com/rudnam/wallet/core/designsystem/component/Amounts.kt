package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme
import kotlin.math.floor

/**
 * Values as last shown, by name. They outlive the page: leave Home, add a record, come back,
 * and the total moves from what it was. The app keeps one for as long as someone is signed in.
 */
class SeenValues {
    private val seen = mutableMapOf<String, Double>()

    operator fun get(name: String): Double? = seen[name]

    operator fun set(name: String, value: Double) {
        seen[name] = value
    }
}

val LocalSeenValues = staticCompositionLocalOf<SeenValues?> { null }

/** A value on its way from what was last shown to what it is now; [progress] goes from 0 to 1. */
internal class Moving(val from: Double, val to: Double) {
    fun at(progress: Float): Float = (from + (to - from) * progress).toFloat()
}

/** Where [value] is drawn: from what was last shown under [name] (without one there, it's there at once), settling at it. */
@Composable
internal fun moving(value: Double, name: String?, first: Double = value): Pair<Moving, Animatable<Float, *>> {
    val seen = LocalSeenValues.current
    var move by remember {
        val start = name?.let { seen?.get(it) } ?: first
        mutableStateOf(Moving(start, start))
    }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(value, name) {
        if (name != null) seen?.set(name, value)
        if (move.to == value) return@LaunchedEffect
        move = Moving(move.from + (move.to - move.from) * progress.value, value)
        progress.snapTo(0f)
        progress.animateTo(1f, tween(ROLL, easing = WalletMotion.EmphasizedDecelerate))
    }
    return move to progress
}

private const val ROLL = 650

/**
 * An amount set large. When it changes, each digit turns to the new one, like a counter's, from
 * the amount last shown under [name]; unchanged, it stays still. TalkBack always reads the amount itself.
 */
@Composable
fun RollingAmount(
    amount: Long,
    text: (Long) -> String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    name: String? = null,
    color: Color = Color.Unspecified,
) {
    val (move, progress) = moving(amount.toDouble(), name)
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val measurer = rememberTextMeasurer(cacheSize = 32)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val shown = text(move.to.toLong())
    val before = text(move.from.toLong())
    Text(
        shown,
        modifier.drawWithContent {
            val at = progress.value
            val laidOut = layout
            if (at >= 1f || laidOut == null || laidOut.layoutInput.text.text != shown) drawContent()
            else drawRolling(shown, before, at, laidOut, measurer, style.copy(color = ink))
        },
        color = ink,
        style = style,
        maxLines = 1,
        softWrap = false,
        onTextLayout = { layout = it },
    )
}

/**
 * [shown] with its digits [at] of the way from those of [before], matched from the right: ones with ones.
 * A 1 is narrower than a 0, so each digit's room goes from the old one's to its own, and none runs into the next.
 */
private fun DrawScope.drawRolling(shown: String, before: String, at: Float, layout: TextLayoutResult, measurer: TextMeasurer, style: TextStyle) {
    val old = before.filter(Char::isDigit)
    var left = shown.count(Char::isDigit)
    // How far what comes next is from its place, while the digits before it take more or less room than theirs.
    var aside = 0f
    shown.forEachIndexed { i, c ->
        val box = layout.getBoundingBox(i)
        if (!c.isDigit()) {
            drawText(measurer.measure(c.toString(), style), topLeft = Offset(box.left + aside, 0f))
            return@forEachIndexed
        }
        left--
        val was = old.getOrNull(old.length - 1 - left)?.digitToInt() ?: 0
        val place = was + (c.digitToInt() - was) * at
        val digit = floor(place).toInt()
        val turn = place - digit
        val width = { d: Int -> measurer.measure(d.toString(), style).size.width.toFloat() }
        val targetRoom = box.width
        val room = width(was) + (targetRoom - width(was)) * at
        fun turning(d: Int, y: Float) = drawText(measurer.measure(d.toString(), style), topLeft = Offset(box.left + aside + (room - width(d)) / 2f, y))
        clipRect(left = -size.width, top = 0f, right = size.width * 2, bottom = size.height) {
            turning(digit, -turn * size.height)
            if (turn > 0f) turning((digit + 1) % 10, (1 - turn) * size.height)
        }
        aside += room - targetRoom
    }
}

/**
 * How much of a budget is used, filling from where it stood last ([name]), with a mark for how far
 * through the month it is ([today]): green while it's behind the mark, orange once past it, and
 * red once it's over.
 */
@Composable
fun BudgetBar(used: Float, over: Boolean, modifier: Modifier = Modifier, today: Float? = null, name: String? = null, height: Dp = 8.dp) {
    val colors = WalletTheme.colors
    val (move, progress) = moving(used.coerceIn(0f, 1f).toDouble(), name)
    val fill = when {
        over -> colors.danger
        today != null && used > today -> colors.spendFill
        else -> colors.growFill
    }
    val overhang = if (today != null) 5.dp else 0.dp
    Canvas(modifier.fillMaxWidth().height(height + overhang * 2)) {
        val top = overhang.toPx()
        val bar = Size(size.width, height.toPx())
        val round = CornerRadius(bar.height / 2)
        drawRoundRect(colors.fill, Offset(0f, top), bar, round)
        val at = move.at(progress.value)
        if (at > 0f) drawRoundRect(fill, Offset(0f, top), bar.copy(width = maxOf(bar.width * at, bar.height)), round)
        today?.let {
            val w = 3.dp.toPx()
            val gap = 2.dp.toPx()
            val x = (size.width * it.coerceIn(0f, 1f) - w).coerceAtLeast(0f)
            drawRect(colors.surface, Offset(x - gap, top), Size(w + gap * 2, bar.height))
            drawRoundRect(colors.text, Offset(x, 0f), Size(w, size.height), CornerRadius(w / 2))
        }
    }
}
