package com.rudnam.wallet.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * What's pressed gives a little under the finger, and comes back as it's let go. A tap too quick
 * to see still shows: it goes all the way down before it comes back. The press itself never waits
 * for it. [to]: the smaller the thing, the more it gives, for the same few pixels ([Give]).
 */
@Composable
fun Modifier.gives(press: InteractionSource, to: Float = Give.Button): Modifier {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(press, to) {
        var moving: Job? = null
        press.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    moving?.cancel()
                    moving = launch { scale.animateTo(to, WalletMotion.pressDown()) }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    val down = moving
                    moving = launch {
                        down?.join()
                        scale.animateTo(1f, WalletMotion.pressUp())
                    }
                }
            }
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** How much of its size something keeps while it's pressed. */
object Give {
    /** Half the page's width or more. */
    const val Tile = 0.985f

    /** A button, a pill. */
    const val Button = 0.97f

    /** A round button, a key, a category. */
    const val Small = 0.93f

    /** An icon by itself. */
    const val Icon = 0.88f
}
