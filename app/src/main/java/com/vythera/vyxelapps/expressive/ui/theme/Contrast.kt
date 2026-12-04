package com.vythera.vyxelapps.expressive.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.compositeOver

/** Glass fills need their theme's ground beneath them before becoming a solid bar. */
internal fun opaqueSurfaceColor(surface: Color, background: Color): Color =
    surface.compositeOver(background.copy(alpha=1f))

/** Choose the stronger black/white contrast for text drawn on an opaque accent. */
internal fun contrastingContentColor(background: Color): Color {
    val luminance=background.copy(alpha=1f).luminance().toDouble()
    val blackContrast=(luminance+0.05)/0.05
    val whiteContrast=1.05/(luminance+0.05)
    return if(blackContrast>=whiteContrast) Color.Black else Color.White
}
