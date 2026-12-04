package com.vythera.vyxelapps.expressive.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

/**
 * A complete Material 3 scheme grown from one colour — the user's accent.
 *
 * The old Classic derived its custom theme by nudging HSV values, which filled the
 * handful of slots Classic painted and left everything else at Material's stock
 * purple: pick green and the switches, the selected dock pill and every container
 * stayed violet. This fills every role, so a component anywhere in either shell
 * follows the pick.
 *
 * Tones are HSL lightness rather than Material's HCT tones. HCT would be more exact,
 * but it lives in a library this app does not ship, and lightness steps at M3's
 * standard stops (10/20/30/40/80/90) land close enough that the scheme reads as
 * Material rather than as a tint.
 *
 * The picked colour itself becomes the primary whenever it reads against the ground
 * — a user who dragged the wheel to a particular red expects that red, not a
 * lighter cousin of it. Only when it would vanish (a pale yellow on white, a navy on
 * black) is the tonal stop used instead.
 */
fun seedColorScheme(seed: Color, dark: Boolean): ColorScheme {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(seed.copy(alpha = 1f).toArgb(), hsl)
    val hue = hsl[0]
    // A near-grey pick stays grey; anything with colour keeps enough of it to show.
    val chroma = if (hsl[1] < 0.08f) hsl[1] else hsl[1].coerceIn(0.35f, 0.95f)

    fun tone(h: Float, s: Float, t: Int) =
        Color(ColorUtils.HSLToColor(floatArrayOf(h, s.coerceIn(0f, 1f), t / 100f)))
    fun p(t: Int) = tone(hue, chroma, t)
    fun sec(t: Int) = tone(hue, chroma * 0.32f, t)
    fun ter(t: Int) = tone((hue + 60f) % 360f, chroma * 0.55f, t)
    fun n(t: Int) = tone(hue, (chroma * 0.10f).coerceAtMost(0.08f), t)
    fun nv(t: Int) = tone(hue, (chroma * 0.18f).coerceAtMost(0.16f), t)

    val lum = seed.luminance()
    val primary = when {
        dark && lum >= 0.28f -> seed.copy(alpha = 1f)
        dark -> p(80)
        lum <= 0.30f -> seed.copy(alpha = 1f)
        else -> p(40)
    }
    val onPrimary = if (primary.luminance() > 0.45f) Color(0xFF101014) else Color.White

    return if (dark) darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = p(30),
        onPrimaryContainer = p(90),
        inversePrimary = p(40),
        secondary = sec(80),
        onSecondary = sec(20),
        secondaryContainer = sec(30),
        onSecondaryContainer = sec(90),
        tertiary = ter(80),
        onTertiary = ter(20),
        tertiaryContainer = ter(30),
        onTertiaryContainer = ter(90),
        background = n(6),
        onBackground = n(90),
        surface = n(6),
        onSurface = n(90),
        surfaceVariant = nv(30),
        onSurfaceVariant = nv(80),
        surfaceTint = primary,
        inverseSurface = n(90),
        inverseOnSurface = n(20),
        outline = nv(60),
        outlineVariant = nv(30),
        surfaceBright = n(24),
        surfaceDim = n(6),
        surfaceContainerLowest = n(4),
        surfaceContainerLow = n(10),
        surfaceContainer = n(12),
        surfaceContainerHigh = n(17),
        surfaceContainerHighest = n(22),
    ) else lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = p(90),
        onPrimaryContainer = p(10),
        inversePrimary = p(80),
        secondary = sec(40),
        onSecondary = Color.White,
        secondaryContainer = sec(90),
        onSecondaryContainer = sec(10),
        tertiary = ter(40),
        onTertiary = Color.White,
        tertiaryContainer = ter(90),
        onTertiaryContainer = ter(10),
        background = n(98),
        onBackground = n(10),
        surface = n(98),
        onSurface = n(10),
        surfaceVariant = nv(90),
        onSurfaceVariant = nv(30),
        surfaceTint = primary,
        inverseSurface = n(20),
        inverseOnSurface = n(95),
        outline = nv(50),
        outlineVariant = nv(80),
        surfaceBright = n(98),
        surfaceDim = n(87),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = n(96),
        surfaceContainer = n(94),
        surfaceContainerHigh = n(92),
        surfaceContainerHighest = n(90),
    )
}
