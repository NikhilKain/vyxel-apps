package com.vythera.vyxelapps.expressive.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * The motion setting (Settings › Look › Motion), readable from anywhere.
 *
 * The specs below are plain functions called from all over the UI, so they can't
 * read a composition local; they read this instead. It is snapshot state, so a
 * composable that built an animation from it picks up a new setting on its next
 * recomposition. The store theme keeps it in step with the saved setting.
 */
object MotionProfile {
    var intensity by mutableStateOf(MotionIntensity.Balanced)

    val calm get() = intensity == MotionIntensity.Calm
    val lively get() = intensity == MotionIntensity.Expressive

    /** Picks the value for the current setting. */
    fun <T> pick(calm: T, balanced: T, expressive: T): T = when (intensity) {
        MotionIntensity.Calm -> calm
        MotionIntensity.Balanced -> balanced
        MotionIntensity.Expressive -> expressive
    }

    /** Scales a duration: Calm is quicker, Expressive lingers a little. */
    fun duration(millis: Int): Int = (millis * pick(0.6f, 1f, 1.15f)).toInt()
}

/**
 * Motion tokens for the store.
 *
 * Everything the user can touch animates on a spring — springs stay interruptible,
 * so a card that is mid-expand can be flung back without the snap you get from a
 * duration-based tween. Tweens are kept only for non-interactive decoration
 * (shimmer, ambient gradients) where a fixed cadence is actually what you want.
 *
 * Each spec follows [MotionProfile]: Calm drops every bounce and settles faster,
 * Expressive overshoots more.
 */
object VyxelMotion {

    // --- Easing (decorative / non-interruptible only) ---
    val EmphasizedEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val StandardEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    // --- Durations ---
    const val DurationFast = 180
    const val DurationMedium = 320
    const val DurationSlow = 520
    const val DurationExtraSlow = 900

    // --- Spring specs ---

    /** Snappy, minimal overshoot — chips, icons, small toggles. */
    fun <T> snappy(): FiniteAnimationSpec<T> = spring(
        dampingRatio = MotionProfile.pick(1f, 0.7f, 0.55f),
        stiffness = MotionProfile.pick(1400f, 1000f, 800f),
    )

    /** The default for cards and containers: a visible bounce that settles quickly. */
    fun <T> expressive(): FiniteAnimationSpec<T> = spring(
        dampingRatio = MotionProfile.pick(1f, 0.6f, 0.48f),
        stiffness = MotionProfile.pick(700f, 460f, 380f),
    )

    /** Playful overshoot for hero moments — FAB expansion, celebratory states. */
    fun <T> bouncy(): FiniteAnimationSpec<T> = spring(
        dampingRatio = MotionProfile.pick(1f, 0.45f, 0.36f),
        stiffness = MotionProfile.pick(700f, 380f, 320f),
    )

    /** Heavy, smooth glide for large surfaces (sheets, full-screen containers). */
    fun <T> smooth(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = MotionProfile.pick(500f, 260f, 220f),
    )

    /** Spatial spring tuned for offsets — avoids visible overshoot on long travel. */
    val OffsetSpring: FiniteAnimationSpec<IntOffset>
        get() = spring(
            dampingRatio = MotionProfile.pick(1f, 0.82f, 0.72f),
            stiffness = MotionProfile.pick(700f, 420f, 380f),
            visibilityThreshold = IntOffset(1, 1),
        )

    /** Spring for size changes; pairs with `animateContentSize`. */
    val SizeSpring: FiniteAnimationSpec<IntSize>
        get() = spring(
            dampingRatio = MotionProfile.pick(1f, 0.8f, 0.7f),
            stiffness = MotionProfile.pick(700f, 420f, 380f),
            visibilityThreshold = IntSize(1, 1),
        )

    /** Alpha fades ride a tween — fades read as cleaner without bounce. */
    fun <T> fade(duration: Int = DurationMedium): FiniteAnimationSpec<T> =
        tween(durationMillis = MotionProfile.duration(duration), easing = StandardEasing)
}
