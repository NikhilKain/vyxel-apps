package com.vythera.vyxelapps.expressive.ui.theme

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.dp

/** Page motion copied from Stride 1.0.11's MainActivity and StridePage. */
object StrideMotion {
    private val page = tween<Float>(360, easing = FastOutSlowInEasing)

    fun tabDurationMillis(): Int = MotionProfile.pick(120,180,220)
    fun tabTiming() = tween<Float>(tabDurationMillis(),easing=FastOutSlowInEasing)

    /** Small lateral movement and a dissolve; rapid taps interrupt rather than queue. */
    fun tabs(direction: Int): ContentTransform {
        val slide=tween<androidx.compose.ui.unit.IntOffset>(tabDurationMillis(),easing=FastOutSlowInEasing)
        return (slideInHorizontally(slide) {direction*it/24} + fadeIn(tabTiming()))
            .togetherWith(slideOutHorizontally(slide) {-direction*it/24} + fadeOut(tabTiming()))
    }

    fun forward(): ContentTransform =
        scaleIn(initialScale = 0.92f, animationSpec = page)
            .togetherWith(scaleOut(targetScale = 0.9f, animationSpec = page))

    fun back(): ContentTransform =
        scaleIn(initialScale = 0.94f, animationSpec = page)
            .togetherWith(scaleOut(targetScale = 0.84f, animationSpec = page))

    fun <T> press() = spring<T>(
        dampingRatio = MotionProfile.pick(1f, Spring.DampingRatioMediumBouncy, 0.38f),
        stiffness = MotionProfile.pick(Spring.StiffnessMediumLow * 2, Spring.StiffnessMedium, Spring.StiffnessMediumLow),
    )
}

/**
 * Stride's opaque page frame. Each page paints the shared sharp wallpaper behind
 * its controls, hiding the other page while both animate. Cache the page into a
 * texture only while it moves; normal scrolling does not use an offscreen layer.
 */
@Composable
fun AnimatedVisibilityScope.StridePage(
    wallpaper: GraphicsLayer?,
    topPaddingPx: Float,
    background: Color,
    animatePage: Boolean = true,
    content: @Composable () -> Unit,
) {
    // Keep the content at one composition site when the animation toggles.
    // Switching between two Boxes would dispose and recreate the active tab.
    val motionLayer = if (animatePage) {
        val corner by transition.animateDp(
            transitionSpec = { tween(360, easing = FastOutSlowInEasing) }, label = "pageCorner",
        ) { state -> if (state == EnterExitState.Visible) 0.dp else 32.dp }
        val fade by transition.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.PostExit) {
                    keyframes { durationMillis = 360; 1f at 240; 0f at 360 }
                } else tween(140)
            }, label = "pageFade",
        ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
        Modifier.graphicsLayer {
            shape = RoundedCornerShape(corner)
            clip = corner > 0.dp
            alpha = fade
            val moving = transition.isRunning || corner > 0.dp || fade < 1f
            compositingStrategy = if (moving) CompositingStrategy.Offscreen else CompositingStrategy.ModulateAlpha
        }
    } else Modifier
    Box(
        Modifier.fillMaxSize().then(motionLayer).background(background).drawBehind {
            // Shell content begins below the status bar; its wallpaper begins at the window origin.
            if(wallpaper!=null) translate(0f, -topPaddingPx) { drawLayer(wallpaper) }
        },
    ) { content() }
}
