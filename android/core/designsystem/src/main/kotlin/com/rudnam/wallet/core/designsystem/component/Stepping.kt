package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rudnam.wallet.core.designsystem.icon.LineIcon
import com.rudnam.wallet.core.designsystem.icon.WalletIcons
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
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
    // Unclipped: a title sliding in from the side would lose its first letter to its own edge.
    return ContentTransform(enter, exit, sizeTransform = SizeTransform(clip = false))
}

/** The arrows at the end of a period's title, to the one before and the one after. Their icons end at the page's margin. */
@Composable
fun PeriodArrows(previous: String, next: String, onPrevious: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier, nextEnabled: Boolean = true) {
    Row(modifier.offset(x = 10.dp)) {
        IconButton(onClick = onPrevious, Modifier.size(40.dp)) { LineIcon(WalletIcons.back, contentDescription = previous, size = 20.dp, stroke = 2.2f) }
        IconButton(onClick = onNext, Modifier.size(40.dp), enabled = nextEnabled) { LineIcon(WalletIcons.chevron, contentDescription = next, size = 20.dp, stroke = 2.2f) }
    }
}
