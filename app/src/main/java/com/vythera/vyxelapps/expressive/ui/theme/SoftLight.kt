package com.vythera.vyxelapps.expressive.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** Matte, warm neutrals reduce large bright areas without dimming text or accents. */
internal fun ColorScheme.softenedLight(): ColorScheme = copy(
    background = Color(0xFFECE9E3),
    surface = Color(0xFFF1EEE8),
    surfaceBright = Color(0xFFF7F4EE),
    surfaceDim = Color(0xFFD9D6D0),
    surfaceContainerLowest = Color(0xFFF7F4EE),
    surfaceContainerLow = Color(0xFFF0EDE7),
    surfaceContainer = Color(0xFFE7E4DE),
    surfaceContainerHigh = Color(0xFFE0DDD7),
    surfaceContainerHighest = Color(0xFFD9D6D0),
    surfaceVariant = Color(0xFFE1DED8),
)
