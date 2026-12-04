package com.vythera.vyxelapps.expressive.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.AppThemeColors

/**
 * The app's visual identity.
 *
 * Open-core build: only the stock Material 3 Expressive look is included. The premium
 * skins of the official build (Liquid Glass, Cyberpunk, Neon Punk, Atelier) are not
 * part of this source. The properties below keep the shape the rest of the app reads,
 * so every screen compiles and behaves as it does with the stock look.
 */
enum class VyxelSkin {
    Default;

    val isPremium: Boolean get() = false
    val isGlass: Boolean get() = false
    val isLiquidGlass: Boolean get() = false
    val supportsAccent: Boolean get() = true
    val followsThemeMode: Boolean get() = true
    val ownsPalette: Boolean get() = false
}

/** The stock look uses Material You / the chosen accent, never a fixed palette. */
val VyxelSkin.palette: AppThemeColors? get() = null

fun VyxelSkin.paletteFor(@Suppress("UNUSED_PARAMETER") dark: Boolean): AppThemeColors? = null

/** Null: the scheme comes from theme mode, dynamic colour and the accent. */
fun VyxelSkin.colorSchemeFor(@Suppress("UNUSED_PARAMETER") dark: Boolean,
    @Suppress("UNUSED_PARAMETER") accent: Color? = null): ColorScheme? = null

val LocalVyxelSkin = staticCompositionLocalOf { VyxelSkin.Default }

/** The corner treatment for surfaces that sit outside Material's shape scale. */
data class VyxelShapeSet(
    val Card: Shape,
    val CardPressed: Shape,
    val Hero: Shape,
    val Chip: Shape,
    val Pill: Shape,
    val Icon: Shape,
    val IconSmall: Shape,
    val Sheet: Shape,
    val SearchBar: Shape,
)

/** Stock Expressive: soft and pill-forward. */
val RoundedShapeSet = VyxelShapeSet(
    Card = RoundedCornerShape(26.dp),
    CardPressed = RoundedCornerShape(34.dp),
    Hero = RoundedCornerShape(32.dp),
    Chip = RoundedCornerShape(50),
    Pill = RoundedCornerShape(50),
    Icon = RoundedCornerShape(22.dp),
    IconSmall = RoundedCornerShape(15.dp),
    Sheet = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    SearchBar = RoundedCornerShape(28.dp),
)

val LocalVyxelShapes = staticCompositionLocalOf { RoundedShapeSet }

val VyxelSkin.shapeSet: VyxelShapeSet get() = RoundedShapeSet

val VyxelSkin.ownsSilhouette: Boolean get() = false

val VyxelSkin.materialShapes: Shapes get() = VyxelShapes

fun VyxelSkin.typographyFor(base: Typography): Typography = base

fun VyxelSkin.textStylesFor(@Suppress("UNUSED_PARAMETER") typography: Typography): VyxelTextStyleSet = DefaultTextStyles

/** The stock look has no background layer of its own. */
@Composable
fun SkinBackground(@Suppress("UNUSED_PARAMETER") skin: VyxelSkin, @Suppress("UNUSED_PARAMETER") modifier: Modifier = Modifier) = Unit
