package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import kotlinx.coroutines.delay

/**
 * What just happened, said at the bottom of the screen: it comes up a short way, and goes back
 * down as it leaves. The next one takes the last one's place at once.
 */
@Composable
fun WalletSnackbar(state: SnackbarHostState, modifier: Modifier = Modifier) {
    val now = state.currentSnackbarData
    // How long one stays, and longer for someone who needs it.
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(now) {
        val data = now ?: return@LaunchedEffect
        val action = data.visuals.actionLabel != null
        val stays = when (data.visuals.duration) {
            SnackbarDuration.Indefinite -> return@LaunchedEffect
            SnackbarDuration.Long -> 10_000L
            SnackbarDuration.Short -> 4_000L
        }
        delay(accessibility?.calculateRecommendedTimeoutMillis(stays, containsIcons = true, containsText = true, containsControls = action) ?: stays)
        data.dismiss()
    }
    AnimatedContent(
        now,
        modifier,
        transitionSpec = {
            ContentTransform(
                slideInVertically(WalletMotion.step()) { it / 2 } + fadeIn(WalletMotion.quick()),
                if (targetState == null) slideOutVertically(WalletMotion.quick()) { it / 3 } + fadeOut(WalletMotion.quick()) else fadeOut(WalletMotion.pressDown()),
                sizeTransform = null,
            )
        },
        contentAlignment = Alignment.BottomCenter,
        label = "snackbar",
    ) { data -> if (data != null) Snackbar(data, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) else Spacer(Modifier.fillMaxWidth()) }
}
