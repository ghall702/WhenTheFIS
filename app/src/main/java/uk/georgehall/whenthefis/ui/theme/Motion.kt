package uk.georgehall.whenthefis.ui.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset

/**
 * One set of motion rules for the whole app, after Material 3's: emphasised easing for things that move across
 * the screen, short fades for things that swap in place, and gentle springs for anything you touch.
 */
object Motion {
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    const val Long = 450
    const val Medium = 320
    const val Short = 180

    fun <T> enter(ms: Int = Medium): FiniteAnimationSpec<T> = tween(ms, easing = EmphasizedDecelerate)
    fun <T> exit(ms: Int = Short): FiniteAnimationSpec<T> = tween(ms, easing = EmphasizedAccelerate)
    /** For anything that follows a finger or settles after a tap: soft, no wobble. */
    fun <T> settle(): FiniteAnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    fun itemPlacement() = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset(1, 1))

    // ---- Navigation ----
    /** Pushing a screen: it slides in a little from the right while the old one fades back. */
    val push: AnimatedContentTransitionScope<*>.() -> EnterTransition = {
        slideInHorizontally(enter(Long)) { it / 6 } + fadeIn(enter(Long))
    }
    val pushExit: AnimatedContentTransitionScope<*>.() -> ExitTransition = {
        slideOutHorizontally(exit(Medium)) { -it / 12 } + fadeOut(exit(Short))
    }
    val pop: AnimatedContentTransitionScope<*>.() -> EnterTransition = {
        slideInHorizontally(enter(Long)) { -it / 12 } + fadeIn(enter(Medium))
    }
    val popExit: AnimatedContentTransitionScope<*>.() -> ExitTransition = {
        slideOutHorizontally(exit(Medium)) { it / 6 } + fadeOut(exit(Short))
    }

    /** Switching tabs: fade through, with the new tab growing in very slightly. */
    val tabEnter: EnterTransition = fadeIn(tween(Medium, delayMillis = 60, easing = EmphasizedDecelerate)) + scaleIn(tween(Medium, delayMillis = 60, easing = EmphasizedDecelerate), initialScale = 0.97f)
    val tabExit: ExitTransition = fadeOut(tween(Short - 40, easing = EmphasizedAccelerate))

    /** Swapping content in place (tabs inside a screen, counters). */
    fun fadeThrough(): ContentTransform = (fadeIn(tween(Medium, delayMillis = 60, easing = EmphasizedDecelerate)) + scaleIn(tween(Medium, delayMillis = 60), initialScale = 0.98f)) togetherWith
        (fadeOut(tween(Short - 60, easing = EmphasizedAccelerate)) + scaleOut(tween(Short), targetScale = 1.01f))
}

/** List rows glide to their new place and fade in and out, instead of jumping when something is ticked or added. */
fun androidx.compose.foundation.lazy.LazyItemScope.motionItem(): androidx.compose.ui.Modifier =
    androidx.compose.ui.Modifier.animateItem(
        fadeInSpec = tween(Motion.Medium, easing = Motion.EmphasizedDecelerate),
        placementSpec = Motion.itemPlacement(),
        fadeOutSpec = tween(Motion.Short, easing = Motion.EmphasizedAccelerate),
    )
