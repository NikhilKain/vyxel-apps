package com.vythera.vyxelapps.expressive.ui.theme

import com.google.gson.Gson
import com.vythera.vyxelapps.AppSettings
import org.junit.Assert.*
import org.junit.Test

class NavGlassEffectsTest {
    @Test fun individualSwitchesRemoveOnlyTheirEffectAndPreserveTheSavedStrength() {
        val saved=NavGlassSettings(blur=18f,edge=1.5f,refraction=1.8f)
        assertEquals(NavGlassEffects(0f,1.5f,1.8f),saved.copy(blurEnabled=false).effects(33))
        assertEquals(NavGlassEffects(18f,0f,1.8f),saved.copy(edgeEnabled=false).effects(33))
        assertEquals(NavGlassEffects(18f,1.5f,0f),saved.copy(refractionEnabled=false).effects(33))
        val toggled=saved.copy(blurEnabled=false).copy(blurEnabled=true)
        assertEquals(saved.effects(33),toggled.effects(33))
    }

    @Test fun solidDockDisablesCaptureAndEveryEffectWithoutDiscardingValues() {
        val config=NavGlassSettings(enabled=false,blur=20f,edge=2f,refraction=1.5f)
        assertEquals(NavGlassEffects(0f,0f,0f),config.effects(33))
        assertFalse(config.effects(33).needsBackdrop)
        assertEquals(20f,config.copy(enabled=true).effects(33).blur,0f)
    }

    @Test fun edgeOnlyAndAllOffDocksDoNotNeedAnOffscreenBackdrop() {
        assertFalse(NavGlassSettings(blurEnabled=false,refractionEnabled=false).effects(33).needsBackdrop)
        assertFalse(NavGlassSettings(blur=0f,refraction=0f).effects(33).needsBackdrop)
        assertTrue(NavGlassSettings(edgeEnabled=false,refractionEnabled=false).effects(33).needsBackdrop)
    }

    @Test fun unsupportedEffectsAreDisabledWithoutChangingTheStoredChoice() {
        val config=NavGlassSettings()
        assertEquals(NavGlassEffects(0f,1f,0f),config.effects(30))
        assertEquals(NavGlassEffects(7f,1f,0f),config.effects(31))
        assertEquals(NavGlassEffects(7f,1f,1f),config.effects(33))
    }

    @Test fun oldGsonSettingsDefaultNewSwitchesToOn() {
        val legacy=Gson().fromJson("""{"liquidGlassNavBlur":12,"liquidGlassNavEdge":0.7,"liquidGlassNavRefraction":1.3}""",AppSettings::class.java)
        assertEquals(NavGlassEffects(12f,.7f,1.3f),legacy.navGlassSettings().effects(33))
    }

    @Test fun applyingDockChangesClampsInputsAndPreservesUnrelatedPreferences() {
        val settings=AppSettings(language="Deutsch",fontName="Inter")
        val updated=NavGlassSettings(blurEnabled=false,blur=Float.NaN,edge=-20f,refraction=99f).applyTo(settings)
        assertEquals("Deutsch",updated.language)
        assertEquals("Inter",updated.fontName)
        assertEquals(false,updated.liquidGlassNavBlurEnabled)
        assertEquals(7f,updated.liquidGlassNavBlur,0f)
        assertEquals(0f,updated.liquidGlassNavEdge,0f)
        assertEquals(2f,updated.liquidGlassNavRefraction,0f)
    }
}
