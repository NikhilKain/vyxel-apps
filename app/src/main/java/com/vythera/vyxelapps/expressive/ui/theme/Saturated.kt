package com.vythera.vyxelapps.expressive.ui.theme

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext

/**
 * "Saturated colours": containers filled with a vivid primary instead of Material's
 * pale tonal ones.
 *
 * Material 3 deliberately keeps its containers low in chroma — a primaryContainer
 * is the accent washed almost to grey. With this on, the selected pill, the hero
 * card, the dock's active tab and the settings cards carry the accent at full
 * strength, and every surface tier leans toward it, so the whole shell reads in the
 * accent's colour rather than beside it.
 *
 * One setting for both shells, for the stock look.
 */
object SaturatedColours {
    private const val PREFS = "vyxel_prefs"
    private const val KEY = "saturated_colours"

    @Volatile
    private var state: MutableState<Boolean>? = null

    fun state(context: Context): MutableState<Boolean> {
        state?.let { return it }
        return synchronized(this) {
            state ?: mutableStateOf(
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
            ).also { state = it }
        }
    }

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        state(context).value = on
    }
}

@Composable
fun saturatedColoursOn(): Boolean =
    SaturatedColours.state(LocalContext.current.applicationContext).value

/**
 * "AMOLED black": true black behind any dark theme, so OLED pixels switch off.
 *
 * A switch, not a theme — it goes on top of the dark look, and has nothing to do
 * under a light one (the settings hide it there). One setting for both shells.
 */
object AmoledBlack {
    private const val PREFS = "vyxel_prefs"
    private const val KEY = "amoled_black"

    @Volatile
    private var state: MutableState<Boolean>? = null

    fun state(context: Context): MutableState<Boolean> {
        state?.let { return it }
        return synchronized(this) {
            state ?: mutableStateOf(
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
            ).also { state = it }
        }
    }

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        state(context).value = on
    }
}

@Composable
fun amoledBlackOn(): Boolean = AmoledBlack.state(LocalContext.current.applicationContext).value

/**
 * The scheme with its ground blacked out. Glass skins keep their translucent
 * containers — an opaque black card over the wallpaper would stop being glass — and
 * lose only the ground; every other scheme collapses its surfaces to true black.
 */
fun ColorScheme.blackedOut(glass: Boolean): ColorScheme =
    if (glass) copy(background = Color.Black, surface = Color.Black) else toAmoled()

/**
 * The scheme with its containers saturated.
 *
 * The accent is pushed to a strong chroma first — a dynamic dark scheme's primary is
 * a tone-80 pastel, which as a container fill would only trade grey for lilac — and
 * each "on" colour is chosen by the fill's own luminance, so text stays legible
 * whatever hue the wallpaper or the accent wheel produced.
 */
fun ColorScheme.saturated(dark: Boolean): ColorScheme {
    val vivid = primary.vivid(dark)
    val onVivid = vivid.readableInk()
    val second = lerp(background, vivid, if (dark) 0.62f else 0.5f)
    val third = tertiary.vivid(dark)
    fun tier(amount: Float) = lerp(background, vivid, amount)
    return copy(
        primaryContainer = vivid,
        onPrimaryContainer = onVivid,
        secondaryContainer = second,
        onSecondaryContainer = second.readableInk(),
        tertiaryContainer = third,
        onTertiaryContainer = third.readableInk(),
        surfaceContainerLowest = tier(0.05f),
        surfaceContainerLow = tier(0.09f),
        surfaceContainer = tier(if (dark) 0.16f else 0.13f),
        surfaceContainerHigh = tier(if (dark) 0.22f else 0.18f),
        surfaceContainerHighest = tier(if (dark) 0.28f else 0.23f),
        surfaceVariant = tier(if (dark) 0.22f else 0.18f),
    )
}

/** The same hue at a strong chroma, at a value that holds text in either mode. */
private fun Color.vivid(dark: Boolean): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    hsv[1] = hsv[1].coerceAtLeast(0.72f)
    hsv[2] = if (dark) hsv[2].coerceIn(0.62f, 0.82f) else hsv[2].coerceIn(0.46f, 0.64f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private fun Color.readableInk(): Color =
    if (luminance() > 0.45f) Color(0xFF14121A) else Color.White
