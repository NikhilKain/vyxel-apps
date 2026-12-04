package com.vythera.vyxelapps.expressive.ui.theme

import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import com.vythera.vyxelapps.LocalGlassBgBackdrop

/** Adds the shared wallpaper to controls whose Material container is transparent. */
@Composable
fun Modifier.glassControl(shape: Shape = VyxelShapeTokens.Pill): Modifier =
    if (LocalGlassBgBackdrop.current != null)
        glassSurface(MaterialTheme.colorScheme.surfaceContainer, shape)
    else this

/** Preserve each skin's normal action colour, with a readable tint on glass. */
@Composable
fun glassActionFill(color: Color): Color =
    if (LocalGlassBgBackdrop.current != null) color.copy(alpha = .18f) else color

@Composable
fun glassActionInk(color: Color): Color =
    if (LocalGlassBgBackdrop.current != null) MaterialTheme.colorScheme.onSurface else color

@Composable
fun glassButtonColors(fallback: ButtonColors = ButtonDefaults.buttonColors()): ButtonColors =
    if (LocalGlassBgBackdrop.current != null) ButtonDefaults.buttonColors(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        disabledContainerColor = Color.Transparent,
        disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .38f),
    ) else fallback
