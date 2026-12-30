package com.rudnam.wallet.core.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * The app's motion, by the same rules as the website's (web/src/motion.ts):
 *
 * 1. It answers someone, or shows what changed. Nothing moves by itself, and nothing loops but loading.
 * 2. What's pressed gives a little (component/Press.kt), whatever comes of it.
 * 3. It's short: under 300 ms, and quicker going than coming. What came from below goes back down.
 * 4. The more often something's done, the less it moves: a digit typed takes 120 ms, a page 300.
 * 5. It carries on from where things stood: an amount turns from the one before, a chart's line
 *    bends into the next one, rows close up. Nothing on a page plays again because it's come back to.
 * 6. The long ones (up to 700 ms) are kept for what's rare: the first plan, all checked, a goal reached.
 * 7. Nobody waits for it: a tap counts at once, and what's on its way turns round if asked to.
 * 8. It moves and fades what's there, and never the layout under a finger.
 *
 * All of it is off with Android's "Remove animations" (Compose's own duration scale).
 *
 * Pages and the tab bar move on springs, so they feel like they have weight: they set off at once
 * and settle into place. Things that only change (a fade) use short, eased tweens.
 */
object WalletMotion {
    /** Coming in: fast at first, a long gentle stop. */
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Going away: a soft start, then quickly gone. */
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /**
     * A whole page moving across the screen. No bounce: a page that overshot would open a
     * gap at its edge.
     */
    fun <T> pageSpring(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, PAGE_STIFFNESS)

    /**
     * A piece moving on its own (an account's card growing into its page, and back into Wallet).
     * A set time, not a spring: a spring goes on settling by fractions of a pixel well after it
     * looks done, and the pages' transition only ends when it stops.
     */
    fun <T> piece(): FiniteAnimationSpec<T> = tween(PIECE, easing = EmphasizedDecelerate)

    /** A page fading in over another (an account's page around its card). */
    fun <T> fadeIn(): FiniteAnimationSpec<T> = tween(FADE_IN, delayMillis = FADE_DELAY, easing = EmphasizedDecelerate)

    /** A page fading away above another. */
    fun <T> fadeOut(): FiniteAnimationSpec<T> = tween(FADE_OUT, easing = EmphasizedDecelerate)

    /** Under the finger, at once. */
    fun <T> pressDown(): FiniteAnimationSpec<T> = tween(PRESS, easing = EmphasizedDecelerate)

    /** Let go: back, with a touch of weight. */
    fun <T> pressUp(): FiniteAnimationSpec<T> = spring(0.7f, Spring.StiffnessMediumLow * 2)

    /** Something small and often done: a digit typed, a label that changes. */
    fun <T> quick(): FiniteAnimationSpec<T> = tween(QUICK, easing = EmphasizedDecelerate)

    /** What rose from the bottom, fading as it's nearly back down. */
    fun <T> sinkAway(): FiniteAnimationSpec<T> = tween(SINK_FADE, delayMillis = SINK_DELAY, easing = LinearEasing)

    /** A step of a flow taking the last one's place. */
    fun <T> step(): FiniteAnimationSpec<T> = tween(STEP, easing = EmphasizedDecelerate)

    private const val STEP = 300
    private const val PAGE_STIFFNESS = 450f
    /**
     * Under the back gesture, which follows the finger: how far it's dragged is how far along
     * the transition is. So there things run evenly; a spring or an easing would play most of
     * it in the first part of the drag.
     */
    fun <T> dragged(): FiniteAnimationSpec<T> = tween(DRAGGED, easing = LinearEasing)

    private const val PIECE = 400
    private const val DRAGGED = 300
    private const val FADE_IN = 250
    private const val FADE_DELAY = 50
    private const val FADE_OUT = 220
    private const val PRESS = 90
    private const val QUICK = 160
    private const val SINK_DELAY = 140
    private const val SINK_FADE = 120
}
