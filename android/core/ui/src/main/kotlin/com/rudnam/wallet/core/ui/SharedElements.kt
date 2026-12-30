package com.rudnam.wallet.core.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.core.designsystem.theme.WalletTheme

/**
 * Shared elements between pages: a piece of one page that becomes a piece of the next, like an
 * account's card on Wallet growing into the card at the top of its page. The app wraps its
 * pages in a SharedTransitionLayout and provides it here; each page provides its own
 * AnimatedVisibilityScope ([Page]). Without them (previews, tests), nothing is shared.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** The page's own scope in the navigation's animation; [Page] provides it. */
val LocalPageAnimationScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Whether a page (its entry in the navigation, its LifecycleOwner) is still open, in the back
 * stack, so a page can tell it's being closed: it's left the stack. The app provides it.
 */
val LocalPageIsOpen = compositionLocalOf<((LifecycleOwner) -> Boolean)?> { null }

/**
 * Whether a page (its LifecycleOwner) is the one on top of the navigation now, the page being
 * shown or coming back into view. The app provides it.
 */
val LocalPageIsOnTop = compositionLocalOf<((LifecycleOwner) -> Boolean)?> { null }

/**
 * A destination's content, as a page: an opaque sheet on its own ground, so a page coming in
 * over another covers it (the app's Motion.kt), and able to share elements with the page it
 * came from or goes to. Every destination's content goes in one.
 *
 * A page being closed (back) also fades itself out, whatever the navigation's own transition
 * does with it: on a phone, going back with Android's back, an account's page was seen staying
 * on screen untouched until its card had landed back in Wallet, then vanishing at once. A page
 * that's only covered by another stays in the back stack, and stays as it is. One that [rises]
 * from the bottom fades late, so it's seen going back down.
 */
@Composable
fun AnimatedVisibilityScope.Page(rises: Boolean = false, content: @Composable () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val closing = LocalPageIsOpen.current?.invoke(owner) == false
    val shown = transition.animateFloat(transitionSpec = { if (rises) WalletMotion.sinkAway() else WalletMotion.fadeOut() }, label = "closing") { state ->
        if (state == EnterExitState.PostExit && closing) 0f else 1f
    }
    CompositionLocalProvider(LocalPageAnimationScope provides this) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }.background(WalletTheme.colors.ground)) { content() }
    }
}

/** The key an account's card shares between Home and the account's page. */
fun accountCardKey(id: Long): Any = "account-card-$id"

/** The same for the balance on it, which travels with the card, growing. */
fun accountBalanceKey(id: Long): Any = "account-balance-$id"

/** A goal's ring on its own page and the one in Home's tile. */
fun goalTileKey(id: Long): Any = "goal-tile-$id"

/** The same ring and the goal's icon in Goals' list; a key of its own, so nothing flies between the two tabs. */
fun goalKey(id: Long): Any = "goal-$id"

@OptIn(ExperimentalSharedTransitionApi::class)
private val PageBounds = BoundsTransform { _, _ -> WalletMotion.piece() }

/**
 * This piece moves and resizes into the piece with the same [key] on the next page (their
 * content cross-fades if it differs), drawn above both pages while it does.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedBounds(key: Any, shape: Shape, zIndexInOverlay: Float = 0f): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val page = LocalPageAnimationScope.current ?: return this
    return with(shared) {
        this@sharedBounds.sharedBounds(
            rememberSharedContentState(key),
            page,
            boundsTransform = PageBounds,
            // Laid out at each size it passes through, so its text is never stretched.
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
            clipInOverlayDuringTransition = OverlayClip(shape),
            zIndexInOverlay = zIndexInOverlay,
        )
    }
}

/**
 * [sharedBounds] for a piece in a stack (Wallet's cards), [zIndex] its place in it, the front
 * one highest. A shared piece is drawn above both pages while it moves, so one coming back
 * into the stack would cover the pieces in front of it until it landed, then drop behind
 * them. So while its page comes back, the stack's other pieces are drawn above the pages
 * too, each at its place, solid from the start (as the one coming back is), so it goes in
 * behind those in front of it all the way, also when it turns back while still opening.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedBoundsInStack(key: Any, shape: Shape, zIndex: Float): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val page = LocalPageAnimationScope.current ?: return this
    val state = shared.rememberSharedContentState(key)
    // Its page is coming back into view: it's the one on top again. (Going back while the card
    // is still opening, the opening plays backwards, so the transition still heads away.)
    val owner = LocalLifecycleOwner.current
    val onTop = LocalPageIsOnTop.current
    val comingBack = { onTop?.invoke(owner) ?: (page.transition.targetState == EnterExitState.Visible) }
    val above = { shared.isTransitionActive && !state.isMatchFound && comingBack() }
    return with(shared) {
        this@sharedBoundsInStack
            .renderInSharedTransitionScopeOverlay(zIndexInOverlay = zIndex, renderInOverlay = above)
            .sharedBounds(
                state,
                page,
                boundsTransform = PageBounds,
                resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                clipInOverlayDuringTransition = OverlayClip(shape),
                zIndexInOverlay = zIndex,
            )
    }
}

/** Text inside a shared piece, here and there in different sizes: it grows or shrinks from one to the other on the way, above its piece ([zIndex]). */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedText(key: Any, zIndex: Float = 0f): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val page = LocalPageAnimationScope.current ?: return this
    return with(shared) {
        this@sharedText.sharedBounds(
            rememberSharedContentState(key),
            page,
            boundsTransform = PageBounds,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillHeight, Alignment.CenterStart),
            zIndexInOverlay = zIndex + 0.5f,
        )
    }
}

/** A picture (a goal's ring): it grows or shrinks as a whole into the one with the same [key] on the next page. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedPicture(key: Any): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val page = LocalPageAnimationScope.current ?: return this
    return with(shared) {
        this@sharedPicture.sharedBounds(
            rememberSharedContentState(key),
            page,
            boundsTransform = PageBounds,
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.Fit, Alignment.Center),
        )
    }
}
