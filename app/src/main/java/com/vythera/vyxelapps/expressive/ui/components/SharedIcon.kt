package com.vythera.vyxelapps.expressive.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale

/**
 * The app-icon hand-off between a list and the app's page: the icon that was tapped
 * flies to the page header while the page arrives, and flies back to its slot on the
 * way out — following the finger during a predictive back swipe, since the shell's
 * page transition is seekable and the shared bounds ride on it.
 *
 * The shell provides both scopes around its page [androidx.compose.animation.AnimatedContent];
 * anywhere else (dialogs, widgets) they are null and icons simply draw in place.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** The page's own visibility scope, so a shared icon knows which side of the transition it is on. */
val LocalPageScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

// The page transition's timing (StrideMotion: 360 ms, fast-out-slow-in), so the icon
// lands as the page settles rather than before or after it.
@OptIn(ExperimentalSharedTransitionApi::class)
private val IconBounds = BoundsTransform { _, _ -> tween(360, easing = FastOutSlowInEasing) }

// Each side keeps its own size and is scaled to the flying bounds: re-measuring the
// icon every frame relaid out its image and stuttered on 120 Hz phones.
@OptIn(ExperimentalSharedTransitionApi::class)
private val IconResize = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillBounds, Alignment.Center)

/** Marks an icon as the same element across pages, keyed by app; a no-op outside the shell. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedAppIcon(appId: String?): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val page = LocalPageScope.current ?: return this
    if (appId == null) return this
    // No cross-fade: both sides are the same picture, and fading one into the other
    // dims it halfway through.
    return with(shared) {
        this@sharedAppIcon.sharedBounds(rememberSharedContentState("appIcon:$appId"), page,
            enter = EnterTransition.None, exit = ExitTransition.None,
            boundsTransform = IconBounds, resizeMode = IconResize)
    }
}
