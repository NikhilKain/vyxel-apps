package com.vythera.vyxelapps

import androidx.compose.runtime.compositionLocalOf
import com.kyant.backdrop.backdrops.LayerBackdrop

// Settings read by the shared glass renderer (expressive/ui/theme/GlassSurface.kt).
// In this open-core build only the floating dock uses glass; the Liquid Glass theme of
// the official build is not part of this source.

/** True when a Liquid Glass theme is active. Always false in the open-core build. */
val LocalIsLiquidGlass = compositionLocalOf { false }

/** The captured layer that glass surfaces blur (the page under the dock). */
val LocalGlassBgBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/** Content URI of a user-chosen wallpaper; empty for none. */
val LocalGlassWallpaperUri = compositionLocalOf { "" }

/** Blur radius in dp for glass surfaces. */
val LocalGlassBlur = compositionLocalOf { 7f }

/** Edge highlight intensity (0 = off, 1 = default, 2 = vivid). */
val LocalGlassEdgeIntensity = compositionLocalOf { 1.0f }

/** Lens refraction intensity (0 = off, 1 = default, 2 = max). */
val LocalGlassRefraction = compositionLocalOf { 1.0f }

/** The reader's chosen language, for workers and widgets that run outside Compose. */
fun contextTranslator(context: android.content.Context): com.vythera.vyxelapps.i18n.Translator = runCatching {
    com.vythera.vyxelapps.i18n.translatorFor(PreferencesManager(context).loadSettings().language)
}.getOrElse { com.vythera.vyxelapps.i18n.translatorFor("English") }
