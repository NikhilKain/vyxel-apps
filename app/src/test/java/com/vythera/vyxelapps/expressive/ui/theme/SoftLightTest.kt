package com.vythera.vyxelapps.expressive.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class SoftLightTest {
    private fun contrast(a: Color,b: Color): Float {
        val light=maxOf(a.luminance(),b.luminance())
        val dark=minOf(a.luminance(),b.luminance())
        return (light+.05f)/(dark+.05f)
    }
    @Test fun softerSurfacesReduceLargeBrightAreasAndPreserveAccents() {
        val soft=VyxelLightColors.softenedLight()
        assertTrue(soft.background.luminance()<VyxelLightColors.background.luminance()-.08f)
        assertTrue(soft.surface.luminance()<VyxelLightColors.surface.luminance()-.05f)
        assertEquals(VyxelLightColors.primary,soft.primary)
        assertEquals(VyxelLightColors.onPrimary,soft.onPrimary)
        assertEquals(VyxelLightColors.onSurface,soft.onSurface)
    }
    @Test fun ordinaryTextRemainsReadableAcrossTheFullSurfaceStack() {
        val soft=VyxelLightColors.softenedLight()
        for(surface in listOf(soft.background,soft.surface,soft.surfaceContainerLowest,soft.surfaceContainerLow,
            soft.surfaceContainer,soft.surfaceContainerHigh,soft.surfaceContainerHighest)) {
            assertTrue("Primary text contrast",contrast(soft.onSurface,surface)>=4.5f)
            assertTrue("Secondary text contrast",contrast(soft.onSurfaceVariant,surface)>=4.5f)
        }
    }
}
