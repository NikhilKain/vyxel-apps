package com.vythera.vyxelapps.store

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface
import com.vythera.vyxelapps.expressive.ui.theme.glassControl

// ─────────────────────────────────────────────────────────────────────────────
//  Vyxel's Material 3 Expressive controls.
//
//  Settings used generic M3 widgets with borders and no motion — a radio list, a
//  plain switch, a thin slider — which read as templated. These follow the patterns
//  Stride established (pill slider with a rolling cookie thumb, switches that carry
//  their feature's icon) and the Expressive containment model: rows in a group are
//  separate surfaces with tight inner corners and round outer ones, and every press
//  squashes a little on a spring.
// ─────────────────────────────────────────────────────────────────────────────

/** Where a row sits in its group, which decides which corners round. */
enum class GroupPosition { Single, Top, Middle, Bottom }

fun groupPosition(index: Int, count: Int) = when {
    count <= 1 -> GroupPosition.Single
    index == 0 -> GroupPosition.Top
    index == count - 1 -> GroupPosition.Bottom
    else -> GroupPosition.Middle
}

fun groupShape(position: GroupPosition): Shape = when (position) {
    GroupPosition.Single -> RoundedCornerShape(28.dp)
    GroupPosition.Top -> RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    GroupPosition.Middle -> RoundedCornerShape(6.dp)
    GroupPosition.Bottom -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 28.dp, bottomEnd = 28.dp)
}

/** A spring squash while pressed, the Expressive "this is touchable" cue. */
@Composable
fun pressScale(source: MutableInteractionSource, pressed: Float = .97f): Float {
    val down by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) pressed else 1f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "pressScale")
    return scale
}

/** Rows stacked as one group: 3 dp apart, each its own surface. */
@Composable
fun RowGroup(count: Int, modifier: Modifier = Modifier, row: @Composable (index: Int, position: GroupPosition) -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(count) { row(it, groupPosition(it, count)) }
    }
}

/** The surface of one grouped row: glass under glass skins, a tonal container otherwise. */
@Composable
fun Modifier.groupRowSurface(position: GroupPosition): Modifier {
    val shape = groupShape(position)
    if (yomiActive) return this.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
    return this.glassSurface(chromeFill(MaterialTheme.colorScheme.surfaceContainerHigh).let {
        if (it == Color.Transparent) MaterialTheme.colorScheme.surfaceContainer else it
    }, shape).clip(shape)
}

/** Tonal icon badge. The tone rotates through the scheme's three accents by icon, not rainbow hues. */
@Composable
fun IconBadge(icon: ImageVector, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (container, ink) = when ((icon.name.hashCode() and 0x7fffffff) % 3) {
        0 -> scheme.primaryContainer to scheme.onPrimaryContainer
        1 -> scheme.secondaryContainer to scheme.onSecondaryContainer
        else -> scheme.tertiaryContainer to scheme.onTertiaryContainer
    }
    if (yomiActive) {
        // Yomi sets each icon in an expressive shape; the shape follows the icon, so a row
        // keeps its shape wherever it appears and neighbours rarely match.
        val shapes = YomiRowShapes
        ShapeBadge(icon, modifier, shapes[(icon.name.hashCode() and 0x7fffffff) % shapes.size], 44.dp, container, ink)
        return
    }
    Box(modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(21.dp), tint = ink)
    }
}

/** One grouped row: badge, title, optional subtitle, and a trailing slot (chevron by default). */
@Composable
fun GroupRow(
    icon: ImageVector?,
    title: String,
    position: GroupPosition,
    subtitle: String? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    role: Role? = null,
    trailing: (@Composable () -> Unit)? = { Icon(Sym.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
) {
    val source = remember { MutableInteractionSource() }
    val scale = pressScale(source)
    val haptics = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale }.groupRowSurface(position)
            .then(if (onClick != null) Modifier.clickable(source, ripple(), role = role) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick()
            } else Modifier)
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) IconBadge(icon)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/** A grouped row whose trailing control is a [VyxelSwitch]; the whole row toggles. */
@Composable
fun GroupToggleRow(icon: ImageVector, title: String, checked: Boolean, position: GroupPosition,
    subtitle: String? = null, onChange: (Boolean) -> Unit) {
    GroupRow(icon, title, position, subtitle, onClick = { onChange(!checked) }, role = Role.Switch) {
        VyxelSwitch(checked, onChange, icon)
    }
}

/**
 * Stride's switch: the feature's own icon rides in the thumb whether it is on or off,
 * so the setting stays recognisable; a switch without one shows a check when on.
 */
@Composable
fun VyxelSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, icon: ImageVector? = null) {
    val shown = icon ?: Sym.Check.takeIf { checked }
    Switch(checked, onCheckedChange, thumbContent = shown?.let { {
        Icon(it, null, Modifier.size(SwitchDefaults.IconSize))
    } })
}

private val SliderTrack = 44.dp
private val SliderThumb = 28.dp
private val SliderInset = 8.dp

/**
 * Stride's slider: a chunky pill track with a filled section, and a scalloped cookie
 * thumb riding inside the pill that rolls like a wheel as the value changes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VyxelSlider(value: Float, onValueChange: (Float) -> Unit, valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier) {
    Slider(value, onValueChange, modifier.height(SliderTrack), valueRange = valueRange, thumb = {}, track = { state ->
        val target = ((state.value - state.valueRange.start) / (state.valueRange.endInclusive - state.valueRange.start)).coerceIn(0f, 1f)
        val fraction by animateFloatAsState(target, spring(Spring.DampingRatioNoBouncy, 900f), label = "sliderFraction")
        BoxWithConstraints(Modifier.fillMaxWidth().height(SliderTrack).clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f))) {
            val travel = maxWidth - SliderThumb - SliderInset * 2
            val thumbStart = SliderInset + travel * fraction
            val roll = (travel.value * fraction / (SliderThumb.value * Math.PI.toFloat())) * 360f
            Box(Modifier.fillMaxHeight().width(thumbStart + SliderThumb + SliderInset).clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primaryContainer))
            Box(Modifier.align(Alignment.CenterStart).offset(x = thumbStart).size(SliderThumb)
                .graphicsLayer { rotationZ = roll }.clip(MaterialShapes.Cookie12Sided.toShape())
                .background(MaterialTheme.colorScheme.primary))
        }
    })
}

/** A labelled [VyxelSlider] with its value read out on the right. */
@Composable
fun LabeledSlider(label: String, readout: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(readout, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        VyxelSlider(value, onChange, range, Modifier.fillMaxWidth())
    }
}

/**
 * Expressive connected button group: toggle buttons joined edge to edge, outer corners
 * round, and the pressed one morphs its shape — the M3 Expressive segmented control.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConnectedChoice(options: List<Pair<String, ImageVector?>>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { index, (label, icon) ->
            ToggleButton(
                checked = index == selected,
                onCheckedChange = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSelect(index) },
                modifier = Modifier.weight(1f).semantics { this.role = Role.RadioButton },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                // Tonal when off: the default near-surface fill vanished on AMOLED black.
                colors = if (yomiActive) ToggleButtonDefaults.toggleButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface)
                else ToggleButtonDefaults.toggleButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
            ) {
                if (icon != null) {
                    Icon(if (index == selected) Sym.Check else icon, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** A section label in the Expressive style: small, bold, primary, no ornament. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.fillMaxWidth().padding(start = 6.dp, top = 12.dp, bottom = 2.dp),
        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
}

/**
 * The store's buttons, Expressive: the shape squeezes from round to squarer while
 * pressed, a light haptic ticks, and under glass skins the fill turns to glass. Same
 * parameters as the M3 buttons they replace, so call sites read unchanged; [shape] and
 * [border] are accepted and ignored, since the morphing shape and tonal fill replace them.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") shape: Shape? = null,
    @Suppress("UNUSED_PARAMETER") border: androidx.compose.foundation.BorderStroke? = null,
    colors: ButtonColors? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    FilledTonalButton(
        onClick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.glassControlIfGlass(),
        enabled = enabled,
        colors = colors ?: com.vythera.vyxelapps.expressive.ui.theme.glassButtonColors(ButtonDefaults.filledTonalButtonColors()),
        contentPadding = contentPadding,
        content = content,
    )
}

/** The filled primary action, with the same press morph. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") shape: Shape? = null,
    colors: ButtonColors? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Button(
        onClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onClick() },
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.glassControlIfGlass(),
        enabled = enabled,
        colors = colors ?: com.vythera.vyxelapps.expressive.ui.theme.glassButtonColors(),
        contentPadding = contentPadding,
        content = content,
    )
}

/** Glass under glass skins; [glassControl] is a no-op otherwise. */
@Composable
private fun Modifier.glassControlIfGlass(): Modifier = this.glassControl()

/** A choice in a wrapping set: an Expressive toggle button that morphs to square when on. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChoiceToggle(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, leadingIcon: (@Composable () -> Unit)? = null) {
    val haptics = LocalHapticFeedback.current
    ToggleButton(selected, { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        shapes = ToggleButtonDefaults.shapes(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        colors = ToggleButtonDefaults.toggleButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer)) {
        if (leadingIcon != null) { leadingIcon(); Spacer(Modifier.width(6.dp)) }
        label()
    }
}
