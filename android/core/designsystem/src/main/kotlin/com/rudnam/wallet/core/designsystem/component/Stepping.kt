package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToLong
import kotlin.math.sign

// Moving through periods (a month, a week, a year) on a page that stays put, as Activity's and
// Insights' arrows do. What the period shows comes in from the side the arrow pointed to, a short
// way, as it fades in, so going back and forth has a direction without the page swinging round.
// Changing what's shown another way (a filter, another span) only fades it in.
// Amounts that change count to their new value, so a total going up or down reads as one.

/** How far the new period's content slides in from. */
private val STEP_DISTANCE = 32.dp
private const val STEP_SLIDE = 320
private const val STEP_FADE = 220
private const val COUNT = 450

/** The content of the period shown, arriving from one side when it changes. Apply with [Modifier.stepped]. */
@Stable
class StepShift internal constructor() {
    internal val x = Animatable(0f)
    internal val shown = Animatable(1f)

    internal suspend fun play(fromX: Float) = coroutineScope {
        x.snapTo(fromX)
        shown.snapTo(0f)
        launch { x.animateTo(0f, tween(STEP_SLIDE, easing = WalletMotion.EmphasizedDecelerate)) }
        launch { shown.animateTo(1f, tween(STEP_FADE, easing = WalletMotion.EmphasizedDecelerate)) }
    }
}

/**
 * A [StepShift] that plays whenever [key] changes. [side] says where the new content comes
 * from: 1 from the right (a later period), -1 from the left (an earlier one), 0 in place.
 */
@Composable
fun <T> rememberStepShift(key: T, side: (from: T, to: T) -> Int): StepShift {
    val shift = remember { StepShift() }
    val last = remember { arrayOf<Any?>(key) }
    val distance = with(LocalDensity.current) { STEP_DISTANCE.toPx() }
    LaunchedEffect(key) {
        @Suppress("UNCHECKED_CAST")
        val from = last[0] as T
        last[0] = key
        if (from != key) shift.play(side(from, key).sign * distance)
    }
    return shift
}

/** A [StepShift] for a key that has an order: a later key comes from the right. */
@Composable
fun <T : Comparable<T>> rememberStepShift(key: T): StepShift = rememberStepShift(key) { from, to -> to.compareTo(from) }

/** Draws this as part of the period [shift] moves. */
fun Modifier.stepped(shift: StepShift): Modifier = graphicsLayer {
    translationX = shift.x.value
    alpha = shift.shown.value
}

/**
 * [target], counting to it from what was shown when it changes. The first value shows at
 * once; after that it eases from the old amount to the new one.
 */
@Composable
fun countedAmount(target: Long): Long {
    var from by remember { mutableLongStateOf(target) }
    var to by remember { mutableLongStateOf(target) }
    val progress = remember { Animatable(1f) }
    fun now() = from + ((to - from) * progress.value.toDouble()).roundToLong()
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        from = now()
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(COUNT, easing = WalletMotion.EmphasizedDecelerate))
    }
    return if (progress.value >= 1f) to else now()
}
