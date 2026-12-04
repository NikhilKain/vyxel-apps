package com.vythera.vyxelapps.expressive.ui.theme

import com.vythera.vyxelapps.AppSettings

/** Saved strengths survive turning an individual effect or the whole dock off. */
data class NavGlassSettings(
    val enabled: Boolean = true,
    val blurEnabled: Boolean = true,
    val edgeEnabled: Boolean = true,
    val refractionEnabled: Boolean = true,
    val blur: Float = 7f,
    val edge: Float = 1f,
    val refraction: Float = 1f,
) {
    fun normalized() = copy(blur=blur.bounded(7f,28f),edge=edge.bounded(1f,2f),refraction=refraction.bounded(1f,2f))

    fun effects(sdk: Int): NavGlassEffects {
        val safe=normalized()
        return NavGlassEffects(
            if(safe.enabled && safe.blurEnabled && sdk>=31) safe.blur else 0f,
            if(safe.enabled && safe.edgeEnabled) safe.edge else 0f,
            if(safe.enabled && safe.refractionEnabled && sdk>=33) safe.refraction else 0f,
        )
    }

    fun applyTo(settings: AppSettings): AppSettings = normalized().let { safe -> settings.copy(
        liquidGlassNavEnabled=safe.enabled,
        liquidGlassNavBlurEnabled=safe.blurEnabled,liquidGlassNavEdgeEnabled=safe.edgeEnabled,
        liquidGlassNavRefractionEnabled=safe.refractionEnabled,
        liquidGlassNavBlur=safe.blur,liquidGlassNavEdge=safe.edge,liquidGlassNavRefraction=safe.refraction,
    ) }
}

data class NavGlassEffects(val blur: Float,val edge: Float,val refraction: Float) {
    /** Edge-only and fully flat docks need no captured page or offscreen effects. */
    val needsBackdrop: Boolean get() = blur>0f || refraction>0f
}

fun AppSettings.navGlassSettings() = NavGlassSettings(
    enabled=liquidGlassNavEnabled!=false,blurEnabled=liquidGlassNavBlurEnabled!=false,
    edgeEnabled=liquidGlassNavEdgeEnabled!=false,refractionEnabled=liquidGlassNavRefractionEnabled!=false,
    blur=liquidGlassNavBlur,edge=liquidGlassNavEdge,refraction=liquidGlassNavRefraction,
).normalized()

private fun Float.bounded(fallback: Float,max: Float) = if(isFinite()) coerceIn(0f,max) else fallback
