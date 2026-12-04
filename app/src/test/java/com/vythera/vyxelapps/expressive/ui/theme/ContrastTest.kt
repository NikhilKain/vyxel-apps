package com.vythera.vyxelapps.expressive.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    @Test fun glassFillsKeepTheUnderlyingLightOrDarkGroundWhenMadeOpaque() {
        val dark=opaqueSurfaceColor(Color.White.copy(alpha=0.08f),Color.Black)
        val light=opaqueSurfaceColor(Color.Black.copy(alpha=0.08f),Color.White)
        assertEquals(1f,dark.alpha,0.001f)
        assertEquals(1f,light.alpha,0.001f)
        assertTrue(dark.luminance()<0.1f)
        assertTrue(light.luminance()>0.7f)
    }
    @Test fun lightAndDarkAccentsGetOppositeInk() {
        assertEquals(Color.Black,contrastingContentColor(Color.White))
        assertEquals(Color.White,contrastingContentColor(Color.Black))
    }

    @Test fun midtonesAndSaturatedAccentsMeetTextContrast() {
        listOf(0xFF777777,0xFF6750A4,0xFF00AA77,0xFFFFC107,0xFF0047FF,0xFFB00020).forEach {argb ->
            val background=Color(argb)
            val ink=contrastingContentColor(background)
            val high=maxOf(background.luminance(),ink.luminance())
            val low=minOf(background.luminance(),ink.luminance())
            assertTrue("Insufficient contrast for $argb",(high+0.05f)/(low+0.05f)>=4.5f)
        }
    }
}
