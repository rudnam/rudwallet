package com.rudnam.wallet.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import com.rudnam.wallet.core.designsystem.theme.WalletMotion
import com.rudnam.wallet.feature.account.navigation.AccountRoute
import com.rudnam.wallet.feature.activity.navigation.ActivityRoute
import com.rudnam.wallet.feature.check.navigation.CheckRoute
import com.rudnam.wallet.feature.insights.navigation.InsightsRoute
import com.rudnam.wallet.feature.moments.navigation.MonthEndRoute
import com.rudnam.wallet.feature.moments.navigation.PaydayRoute
import com.rudnam.wallet.feature.record.navigation.AddRoute
import com.rudnam.wallet.feature.signin.navigation.SignInRoute
import com.rudnam.wallet.feature.start.navigation.PayAppsRoute
import com.rudnam.wallet.feature.start.navigation.StartRoute
import com.rudnam.wallet.feature.wallet.navigation.WalletRoute
import kotlinx.coroutines.flow.Flow

// How pages change. One thing moves at a time, and not far, so going around the app is calm:
//
// - A page opened on top of another comes in over it: it slides a short way in from the right
//   as it fades in, and the page underneath stays where it is. Closing it, it slides the same
//   short way back and fades, uncovering the page underneath, still where it was. The back
//   gesture plays the closing under your finger (predictive back), only that short way.
//   It goes the way the finger does: swiped from the right edge, it slides to the left.
// - Between the tabs, the new one comes from the side its tab is on: it slides in a short way
//   as it fades in, and the old one drifts a little the other way as it fades. A nudge, so the
//   tabs have a direction without the whole screen swinging round.
// - An account's page opens around its card, which grows out of Wallet (core/ui's
//   SharedElements.kt): the page only fades, so the card is what moves.
// - What's done one thing at a time and then put away (adding a record, the check cards, payday,
//   a month's end: what closes with a cross) rises from the bottom, and goes back down the way it came.
//
// Every page draws its own ground (core/ui's Page), so a page fading in over another covers it.

/** How far a page slides, as a share of the screen's width. */
private const val SLIDE_SHARE = 6

/** How far a flow goes down under the back gesture, as a share of the screen's height. */
private const val SINK_SHARE = 5

/** How quickly the old tab fades, and then the new one comes in. */
private const val TAB_OUT = 90
private const val TAB_IN = 210

/** How far a new tab slides in, and the old one drifts, as shares of the screen's width. */
private const val TAB_NUDGE = 10
private const val TAB_DRIFT = 20

/** The entry's place in the tab bar, or -1 for a page that isn't a tab (including filtered Activity/Insights). */
private fun NavBackStackEntry.tab(): Int {
    if (destination.hasRoute(ActivityRoute::class)) {
        val r = toRoute<ActivityRoute>()
        if (r.month != null || r.account != null || r.category != null || r.query != null || r.tag != null || r.search) return -1
    }
    if (destination.hasRoute(InsightsRoute::class)) {
        val r = toRoute<InsightsRoute>()
        if (r.span != null || r.start != null || r.end != null || r.account != null) return -1
    }
    return TopLevelDestination.entries.indexOfFirst { destination.hasRoute(it.route::class) }
}

private fun NavBackStackEntry.isTab() = tab() >= 0

private fun NavBackStackEntry.isAccount() = destination.hasRoute(AccountRoute::class)

private fun NavBackStackEntry.isWallet() = destination.hasRoute(WalletRoute::class)

private fun NavBackStackEntry.isAuthGate() = destination.hasRoute(SignInRoute::class) || destination.hasRoute(StartRoute::class) || destination.hasRoute(PayAppsRoute::class)

private fun NavBackStackEntry.isFlow() = destination.isFlow()

/** Whether it's one of those that rise from the bottom. */
internal fun NavDestination.isFlow() = hasRoute(AddRoute::class) || hasRoute(CheckRoute::class) || hasRoute(PaydayRoute::class) || hasRoute(MonthEndRoute::class)

private enum class Kind { Tabs, Stack, OverCard, Fade, Flow }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.kind(above: NavBackStackEntry, below: NavBackStackEntry): Kind = when {
    // From the first screens on to signing up is a step like any other.
    initialState.isAuthGate() && targetState.isAuthGate() -> Kind.Stack
    (initialState.isWallet() && targetState.isAccount()) || (initialState.isAccount() && targetState.isWallet()) -> Kind.OverCard
    initialState.isAuthGate() || targetState.isAuthGate() -> Kind.Fade
    above.isFlow() && !below.isFlow() -> Kind.Flow
    initialState.isTab() && targetState.isTab() -> Kind.Tabs
    else -> Kind.Stack
}

// A page on top, coming in over the one underneath and going away from it.
private val coverIn =
    slideInHorizontally(WalletMotion.pageSpring()) { it / SLIDE_SHARE } + fadeIn(WalletMotion.pageSpring())
private val coverOut =
    slideOutHorizontally(WalletMotion.pageSpring()) { it / SLIDE_SHARE } + fadeOut(WalletMotion.pageSpring())

// A flow, from the bottom and back down.
private val rise = slideInVertically(WalletMotion.pageSpring()) { it }
private val sink = slideOutVertically(WalletMotion.pageSpring()) { it }
private val sinkDragged = slideOutVertically(WalletMotion.dragged()) { it / SINK_SHARE } + fadeOut(WalletMotion.dragged())

// Under the back gesture, the transition follows the finger, so it runs evenly
// (WalletMotion.dragged), and the page goes the way the finger does.
private fun coverDragged(toLeft: Boolean) =
    slideOutHorizontally(WalletMotion.dragged()) { (if (toLeft) -it else it) / SLIDE_SHARE } + fadeOut(WalletMotion.dragged())

private val fadeDragged = fadeOut(WalletMotion.dragged())

// An account's page, around its card.
private val fadeOver = fadeIn(WalletMotion.fadeIn())
private val fadeAway = fadeOut(WalletMotion.fadeOut())

/** Between tabs: whether the new one is to the right of the old one in the tab bar. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.toTheRight() = targetState.tab() > initialState.tab()

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabIn(): EnterTransition {
    val side = if (toTheRight()) 1 else -1
    return slideInHorizontally(WalletMotion.pageSpring()) { side * it / TAB_NUDGE } +
        fadeIn(tween(TAB_IN, delayMillis = TAB_OUT, easing = WalletMotion.EmphasizedDecelerate))
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabOut(): ExitTransition {
    val side = if (toTheRight()) -1 else 1
    return slideOutHorizontally(WalletMotion.pageSpring()) { side * it / TAB_DRIFT } +
        fadeOut(tween(TAB_OUT, easing = WalletMotion.EmphasizedAccelerate))
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(): EnterTransition = when (kind(above = targetState, below = initialState)) {
    Kind.Tabs -> tabIn()
    Kind.Stack -> coverIn
    Kind.Flow -> rise
    Kind.OverCard, Kind.Fade -> fadeOver
}

// The page underneath stays as it is, under the one coming in, till that one has covered it.
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(): ExitTransition = when (kind(above = targetState, below = initialState)) {
    Kind.Tabs -> tabOut()
    Kind.Stack, Kind.OverCard, Kind.Fade, Kind.Flow -> ExitTransition.KeepUntilTransitionsFinished
}

// The page underneath is already in place as the one above goes.
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(): EnterTransition = when (kind(above = initialState, below = targetState)) {
    Kind.Tabs -> tabIn()
    Kind.Stack, Kind.OverCard, Kind.Fade, Kind.Flow -> EnterTransition.None
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(): ExitTransition = when (kind(above = initialState, below = targetState)) {
    Kind.Tabs -> tabOut()
    Kind.Stack -> coverOut
    Kind.Flow -> sink
    Kind.OverCard, Kind.Fade -> fadeAway
}

/** Navigation's swipe edge for a back gesture from the right edge of the screen. */
private const val EDGE_RIGHT = 1

/** [popExit] under the back gesture, [swipeEdge] the edge it started from. */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.predictivePopExit(swipeEdge: Int): ExitTransition = when (kind(above = initialState, below = targetState)) {
    Kind.Tabs -> tabOut()
    Kind.Stack -> coverDragged(toLeft = swipeEdge == EDGE_RIGHT)
    Kind.Flow -> sinkDragged
    Kind.OverCard, Kind.Fade -> fadeDragged
}
