// Design language adapted from Yomi (https://github.com/NikhilKain/yomi), by the same author.

package com.vythera.vyxelapps.store

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import com.vythera.vyxelapps.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Horizontal page gutter shared by every top-level screen. */
val YomiGutter = 20.dp

// ---- Type ----------------------------------------------------------------------------------------

// Google Sans Flex, one variable file. Text runs with a little roundness; display sizes go fully
// round and slightly wide, which is where the expressive character comes from.
private fun flex(weight: FontWeight, round: Float, width: Float = 100f) = Font(
    resId = R.font.vyxel_google_sans_flex,
    weight = weight,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight.weight),
        FontVariation.width(width),
        FontVariation.Setting("ROND", round),
    ),
)

private val YomiTextFamily by lazy {
    FontFamily(
        flex(FontWeight.Light, 40f),
        flex(FontWeight.Normal, 40f),
        flex(FontWeight.Medium, 40f),
        flex(FontWeight.SemiBold, 50f),
        flex(FontWeight.Bold, 60f),
        flex(FontWeight.ExtraBold, 70f),
        flex(FontWeight.Black, 80f),
    )
}

private val YomiDisplayFamily by lazy {
    FontFamily(
        flex(FontWeight.Normal, 100f, 106f),
        flex(FontWeight.Medium, 100f, 108f),
        flex(FontWeight.SemiBold, 100f, 110f),
        flex(FontWeight.Bold, 100f, 112f),
        flex(FontWeight.ExtraBold, 100f, 115f),
        flex(FontWeight.Black, 100f, 115f),
    )
}

/** Condensed and heavy, for numbers that should read at a glance (update counts, storage). */
val YomiNumeralFamily by lazy {
    FontFamily(flex(FontWeight.Bold, 100f, 85f), flex(FontWeight.Black, 100f, 80f))
}

private fun display(size: Int, line: Int, weight: FontWeight = FontWeight.SemiBold, tracking: Double = -0.01) =
    TextStyle(fontFamily = YomiDisplayFamily, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0) =
    TextStyle(fontFamily = YomiTextFamily, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)

/**
 * The Yomi type scale. Used by the Material skin with the default font; a chosen font or a
 * skin with a typeface of its own keeps the older scale.
 */
val YomiTypography: Typography by lazy {
    Typography(
        displayLarge = display(56, 60, FontWeight.Bold, -0.02),
        displayMedium = display(44, 50, FontWeight.Bold, -0.02),
        displaySmall = display(36, 42, FontWeight.SemiBold),
        headlineLarge = display(32, 38, FontWeight.SemiBold),
        headlineMedium = display(28, 34, FontWeight.SemiBold),
        headlineSmall = display(24, 30, FontWeight.SemiBold),
        titleLarge = display(21, 27, FontWeight.Medium, 0.0),
        titleMedium = text(16, 22, FontWeight.SemiBold, 0.005),
        titleSmall = text(14, 20, FontWeight.SemiBold, 0.006),
        bodyLarge = text(16, 24),
        bodyMedium = text(14, 20, tracking = 0.01),
        bodySmall = text(12, 16, tracking = 0.02),
        labelLarge = text(14, 20, FontWeight.SemiBold, 0.005),
        labelMedium = text(12, 16, FontWeight.SemiBold, 0.03),
        labelSmall = text(11, 16, FontWeight.Medium, 0.04),
    )
}

/** True when the Yomi look is active: the Material skin with the default font. */
val yomiActive: Boolean
    @Composable get() = LocalStoreStyle.current.id == "material"

// ---- Motion --------------------------------------------------------------------------------------

/** Fast compression followed by a short spring release, drawn without relaying out the content. */
@Composable
fun Modifier.yomiPress(interaction: InteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = if (pressed) 1f else 0.55f, stiffness = 650f),
        label = "press-bounce",
    )
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** Rise-and-fade entrance, played once per screen visit. [order] staggers neighbouring sections. */
@Composable
fun Modifier.yomiReveal(order: Int = 0): Modifier {
    var revealed by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (revealed) 1f else 0f) }
    val distance = with(LocalDensity.current) { 20.dp.toPx() }
    LaunchedEffect(Unit) {
        revealed = true
        if (progress.value < 1f) {
            delay(order.coerceIn(0, 6) * 25L)
            progress.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 900f))
        }
    }
    return graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = distance * (1f - progress.value)
    }
}

// ---- Shapes and badges ---------------------------------------------------------------------------

/** The handful of shapes rows cycle through, so neighbouring rows do not all look alike. */
val YomiRowShapes: List<RoundedPolygon>
    get() = listOf(
        MaterialShapes.Cookie9Sided,
        MaterialShapes.Clover4Leaf,
        MaterialShapes.Cookie6Sided,
        MaterialShapes.Flower,
        MaterialShapes.Sunny,
        MaterialShapes.Cookie12Sided,
        MaterialShapes.Clover8Leaf,
        MaterialShapes.Cookie7Sided,
    )

/** An icon set inside one of the Material expressive shapes (cookie, clover, burst). */
@Composable
fun ShapeBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    polygon: RoundedPolygon = MaterialShapes.Cookie9Sided,
    size: Dp = 48.dp,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Box(modifier.size(size).clip(polygon.toShape()).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.46f))
    }
}

// ---- Headers -------------------------------------------------------------------------------------

/**
 * The header of a top-level destination: a large display title, an optional line under it, and
 * the screen's actions beside it. It replaces a toolbar; there is no bar behind it.
 */
@Composable
fun YomiHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleLines: Int = 1,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.displaySmall,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.size(4.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** A round tonal action beside a [YomiHeader]: refresh, search, filters. */
@Composable
fun YomiHeaderButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, badge: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        interactionSource = interaction,
        modifier = modifier.size(48.dp).yomiPress(interaction).semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (badge) BadgedBox(badge = { Badge() }) { Icon(icon, null, Modifier.size(22.dp)) }
            else Icon(icon, null, Modifier.size(22.dp))
        }
    }
}

/** "Good morning", "Good afternoon" or "Good evening" for the phone's clock. */
fun yomiGreeting(hour: Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
fun YomiSectionHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null, onTrailing: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 2.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailing != null && onTrailing != null) TextButton(onClick = onTrailing) { Text(trailing) }
    }
}

// ---- Stats ---------------------------------------------------------------------------------------

/** A number that should read at a glance, with a quiet caption under it. */
@Composable
fun YomiStatTile(value: String, label: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .then(if (onClick != null) Modifier.yomiPress(interaction) else Modifier)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(if (onClick != null) Modifier.clickable(interaction, LocalIndication.current, onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Text(value, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

/** Small rounded label: "GitLab", "APKPure", "84". */
@Composable
fun YomiTag(text: String, modifier: Modifier = Modifier, container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.clip(CircleShape).background(container).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

// ---- Dock ----------------------------------------------------------------------------------------

/** One destination in the [YomiDock]. */
data class YomiDockEntry(val key: String, val icon: ImageVector, val label: String, val badge: Boolean = false)

private const val DockLensMagnification = 1.06f

/**
 * The floating pill dock: every destination labelled, the selected one wrapped in a soft lens
 * that slides between them on a spring.
 */
@Composable
fun YomiDock(entries: List<YomiDockEntry>, selectedKey: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val motion = spring<Float>(dampingRatio = .72f, stiffness = 420f)
    val index = entries.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val position by animateFloatAsState(index.toFloat(), motion, label = "Dock selection")
    Box(
        modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .shadow(8.dp, CircleShape, clip = false)
            .clip(CircleShape)
            .background(scheme.surfaceContainerLowest.copy(alpha = .94f))
            .border(BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = .55f)), CircleShape)
            .selectableGroup()
            .padding(8.dp),
    ) {
        BoxWithConstraints(Modifier.matchParentSize()) {
            val itemWidth = maxWidth / entries.size.coerceAtLeast(1)
            Box(
                Modifier
                    .offset { IntOffset((itemWidth.toPx() * position).roundToInt(), 0) }
                    .width(itemWidth)
                    .fillMaxHeight()
                    .padding(horizontal = 1.dp)
                    .clip(CircleShape)
                    .background(scheme.primary.copy(alpha = .16f))
                    .border(BorderStroke(1.dp, scheme.primary.copy(alpha = .42f)), CircleShape),
            )
        }
        Row(Modifier.fillMaxWidth()) {
            entries.forEach { entry ->
                val active = entry.key == selectedKey
                val interaction = remember { MutableInteractionSource() }
                val content by animateColorAsState(if (active) scheme.primary else scheme.onSurfaceVariant, label = "Dock tab color")
                val magnification by animateFloatAsState(if (active) DockLensMagnification else 1f, motion, label = "Dock tab magnification")
                val labelStyle = MaterialTheme.typography.labelSmall
                Column(
                    Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .selectable(selected = active, interactionSource = interaction, indication = null, role = Role.Tab,
                            onClick = { onSelect(entry.key) })
                        .heightIn(min = 52.dp)
                        .yomiPress(interaction)
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                        .graphicsLayer { scaleX = magnification; scaleY = magnification },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    if (entry.badge) BadgedBox(badge = { Badge() }) { Icon(entry.icon, null, Modifier.size(24.dp), tint = content) }
                    else Icon(entry.icon, null, Modifier.size(24.dp), tint = content)
                    BasicText(
                        text = entry.label,
                        style = labelStyle.copy(color = content, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center),
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = labelStyle.fontSize),
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
