package com.vythera.vyxelapps.store

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * How large Vyxel draws itself, independent of the phone's display settings.
 *
 * Samsung phones ship with a larger default font and "Screen zoom", which shrink the
 * width Android reports (often well under 400 dp) and blow every layout up — the
 * dock wrapped onto two lines and cards overflowed. Auto brings narrow, zoomed screens
 * back to the size the layouts were designed for and caps oversized system fonts;
 * Standard leaves the system's scaling untouched.
 */
object UiScale {
    enum class Mode(val label: String) { Auto("Auto"), Compact("Compact"), Standard("Standard"), Large("Large") }

    private const val PREFS = "vyxel_prefs"
    private const val KEY = "ui_scale_mode"
    private var state: MutableState<Mode>? = null

    fun state(context: Context): State<Mode> = state ?: mutableStateOf(
        runCatching {
            Mode.valueOf(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, Mode.Auto.name)!!)
        }.getOrDefault(Mode.Auto)
    ).also { state = it }

    fun set(context: Context, mode: Mode) {
        (state(context) as MutableState).value = mode
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
    }

    /** The width the layouts were designed around. */
    private const val DESIGN_WIDTH_DP = 400f

    fun density(mode: Mode, base: Density, screenWidthDp: Int): Density {
        val width = screenWidthDp.toFloat().coerceAtLeast(1f)
        val factor = when (mode) {
            Mode.Auto -> (width / DESIGN_WIDTH_DP).coerceIn(0.82f, 1f)
            Mode.Compact -> (width / DESIGN_WIDTH_DP).coerceIn(0.82f, 1f) * 0.92f
            Mode.Standard -> 1f
            Mode.Large -> 1.08f
        }
        val font = when (mode) {
            Mode.Auto, Mode.Compact -> base.fontScale.coerceAtMost(1.1f)
            else -> base.fontScale
        }
        return Density(base.density * factor, font)
    }
}

/** Applies [UiScale] to everything inside it. */
@Composable
fun ProvideUiScale(content: @Composable () -> Unit) {
    val mode by UiScale.state(LocalContext.current)
    val base = LocalDensity.current
    val width = LocalConfiguration.current.screenWidthDp
    val scaled = remember(mode, base.density, base.fontScale, width) { UiScale.density(mode, base, width) }
    CompositionLocalProvider(LocalDensity provides scaled, content = content)
}
