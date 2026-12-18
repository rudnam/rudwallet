package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import kotlin.math.roundToLong
import kotlin.math.sign

// Moving through periods (a month, a week, a year) on a page that stays put, as Activity's and
// Insights' arrows do. Uses the same calm directional nudge and fade as switching bottom-bar tabs:
// the old period drifts slightly away as it fades out, and the new one slides in from the arrow's
// side on a spring as it fades in. Changing what's shown another way (a filter, another span)
// crossfades in place.

private const val STEP_OUT = 90
private const val STEP_IN = 210
private const val STEP_NUDGE = 10
private const val STEP_DRIFT = 20
private const val COUNT = 450

/**
 * Transition for stepping between periods, matching the bottom-bar tab transition.
 * [side]: 1 when stepping forward (new content enters from the right), -1 when stepping
 * back (new content enters from the left), 0 to crossfade in place.
 */
fun stepTransform(side: Int): ContentTransform {
    val dir = side.sign
    val enter = if (dir == 0) {
        fadeIn(tween(STEP_IN, delayMillis = STEP_OUT, easing = WalletMotion.EmphasizedDecelerate))
    } else {
        slideInHorizontally(WalletMotion.pageSpring()) { dir * it / STEP_NUDGE } +
            fadeIn(tween(STEP_IN, delayMillis = STEP_OUT, easing = WalletMotion.EmphasizedDecelerate))
    }
    val exit = if (dir == 0) {
        fadeOut(tween(STEP_OUT, easing = WalletMotion.EmphasizedAccelerate))
    } else {
        slideOutHorizontally(WalletMotion.pageSpring()) { -dir * it / STEP_DRIFT } +
            fadeOut(tween(STEP_OUT, easing = WalletMotion.EmphasizedAccelerate))
    }
    return enter togetherWith exit
}

/**
 * [target], counting to it from [initial] (or from what was shown when it changes).
 * When [initial] == [target], the first value shows at once; after that it eases
 * from the old amount to the new one.
 */
@Composable
fun countedAmount(target: Long, initial: Long = target): Long {
    var from by remember { mutableLongStateOf(initial) }
    var to by remember { mutableLongStateOf(initial) }
    val progress = remember { Animatable(if (initial == target) 1f else 0f) }
    fun now() = from + ((to - from) * progress.value.toDouble()).roundToLong()
    LaunchedEffect(target) {
        if (target == to && progress.value >= 1f) return@LaunchedEffect
        from = now()
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(COUNT, easing = WalletMotion.EmphasizedDecelerate))
    }
    return if (progress.value >= 1f) to else now()
}
