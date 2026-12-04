package com.vythera.vyxelapps.expressive.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.Stable
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vythera.vyxelapps.expressive.ui.theme.VyxelShapeTokens
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface
import com.vythera.vyxelapps.expressive.ui.theme.contrastingContentColor
import kotlinx.coroutines.flow.collectLatest

/** One destination of the bar. */
data class FloatingNavEntry(
    val key: String,
    val icon: ImageVector,
    val label: String,
    /** Draws a dot on the icon; for Updates and Activity. */
    val badge: Boolean = false,
)

/**
 * Existing Vyxel dock. Selection sinks, transfers while hidden, then rolls up at
 * its destination. Geometry and styling at rest stay unchanged.
 */
@Composable
fun VyxelFloatingNav(
    entries: List<FloatingNavEntry>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * The bar's fill. It must stay translucent on the glass skins: the dock's blur,
     * edge and refraction settings draw underneath it, and an opaque fill — the first
     * version of this bar used the theme's opaque lowest surface — covered all three,
     * so the sliders in Settings visibly did nothing.
     */
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    /** Drawn over the blur when the dock is glass; clear on the glass skins, a light veil elsewhere. */
    glassTint: Color = Color.Transparent,
    glassEnabled: Boolean? = null,
    edgeIntensity: Float? = null,
) {
    val scheme = MaterialTheme.colorScheme
    // Over glass, no fill at all: the dock is the page behind it, blurred and bent,
    // with only the lit top edge drawn on. Any tint — even a 14% one — sat over the
    // content as a white film.
    val glassOn = glassEnabled ?: (com.vythera.vyxelapps.LocalGlassBgBackdrop.current != null)
    val edge=(edgeIntensity ?: com.vythera.vyxelapps.LocalGlassEdgeIntensity.current).coerceIn(0f,2f)
    val solidAccent=scheme.primary.copy(alpha=1f)
    val solidInk=contrastingContentColor(solidAccent)
    val selectedInk=scheme.primary
    val fill = if (glassOn) glassTint else containerColor
    val itemBounds = remember { mutableStateMapOf<String, Rect>() }
    val emphasis = com.vythera.vyxelapps.expressive.ui.theme.MotionProfile.pick(0f, .85f, 1f)
    val motion = rememberDockMotion(selectedKey, itemBounds, entries.map { it.key }, emphasis)
    val currentTab by rememberUpdatedState(selectedKey)
    val selectTab by rememberUpdatedState(onSelect)
    val draggedKey by remember(motion) { derivedStateOf { motion.drag?.key } }
    val highlightedKey = draggedKey ?: selectedKey
    Box(
        modifier = modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            // Protect the whole floating area, including the outgoing circle on fast taps.
            // Child controls consume their gestures first; gaps cannot reach the feed.
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
            .pointerInput(motion) {
                var dragging = false
                detectHorizontalDragGestures(
                    onDragStart = { dragging = it.y >= 16.dp.toPx() && itemBounds.isNotEmpty() },
                    onDragEnd = {
                        if (dragging) motion.finishDrag()
                        dragging = false
                    },
                    onDragCancel = {
                        if (dragging) motion.finishDrag()
                        dragging = false
                    },
                ) { change, _ ->
                    if (dragging) {
                        val previous = if (motion.dragging) motion.drag?.key ?: currentTab else currentTab
                        val next = dockDragSelection(previous, change.position.x - 8.dp.toPx(), itemBounds)
                        if (next != null) {
                            val switched = next.key != previous
                            motion.moveDrag(next, switched)
                            if (switched) selectTab(next.key)
                        }
                    }
                }
            }
            .padding(top = 32.dp)
    ) {
        val track = { key: String ->
            Modifier.onGloballyPositioned { itemBounds[key] = it.boundsInParent() }
        }
        val painters = entries.associate { it.key to rememberVectorPainter(it.icon) }
        // Clip only the glass/background. Clipping the whole dock concealed the rise
        // above its rim, which made the earlier animation almost imperceptible.
        Box(Modifier.matchParentSize()
            // Catch gaps in the bar; animated glyphs must never expose cards underneath.
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
            .drawWithCache {
                // Reuse the two tiny paths; only this drawing layer reads animation progress.
                val cutout=Path()
                val contour=Path()
                val body=Path().apply { addRoundRect(RoundRect(0f,0f,size.width,size.height,
                    CornerRadius(size.minDimension/2f))) }
                val side=8.dp.toPx()
                val top=(-64).dp.toPx()
                val stroke=1.dp.toPx()
                val rim=Brush.verticalGradient(listOf(Color.White.copy(alpha=(.30f*edge).coerceIn(0f,1f)),
                    Color.White.copy(alpha=(.05f*edge).coerceIn(0f,1f))))
                onDrawWithContent {
                    val geometry=motion.notch(emphasis)?.let { it.copy(centerX=it.centerX+side) }
                    if(geometry==null || geometry.depth<=.01f) drawContent()
                    else {
                        cutout.reset();contour.reset()
                        cutout.moveTo(geometry.centerX-geometry.halfWidth,top)
                        cutout.lineTo(geometry.centerX-geometry.halfWidth,0f)
                        cutout.notchCurve(geometry)
                        cutout.lineTo(geometry.centerX+geometry.halfWidth,top)
                        cutout.close()
                        contour.moveTo(geometry.centerX-geometry.halfWidth,0f)
                        contour.notchCurve(geometry)
                        // Leave the cavity clear, including the background's shadow.
                        // The raised circle is a sibling and is never clipped by it.
                        clipPath(cutout,ClipOp.Difference) { this@onDrawWithContent.drawContent() }
                        if(glassOn && edge>0f) clipPath(body) { drawPath(contour,rim,style=Stroke(stroke)) }
                    }
                }
            }
            .shadow(10.dp, CircleShape, clip = false)
            .glassSurface(fill, CircleShape, chromatic = true)
            .drawWithCache {
                val rim=Brush.verticalGradient(listOf(Color.White.copy(alpha=(.30f*edge).coerceIn(0f,1f)),
                    Color.White.copy(alpha=(.05f*edge).coerceIn(0f,1f))))
                val stroke=1.dp.toPx()
                onDrawWithContent {
                    drawContent()
                    if(glassOn && edge>0f) drawRoundRect(rim,Offset(stroke/2f,stroke/2f),
                        Size((size.width-stroke).coerceAtLeast(0f),(size.height-stroke).coerceAtLeast(0f)),
                        CornerRadius((size.minDimension-stroke).coerceAtLeast(0f)/2f),style=Stroke(stroke))
                }
            })


        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .heightIn(min = 52.dp)
                // Only draw/layer properties animate; the dock never remeasures per frame.
                .drawWithCache {
                    val exposed=Path()
                    val barTop=(-8).dp.toPx()
                    val above=(-64).dp.toPx()
                    val side=8.dp.toPx()
                    val diameter=48.dp.toPx()
                    val iconBase=25.dp.toPx()
                    onDrawBehind {
                        val pose=motion.tile(emphasis) ?: return@onDrawBehind
                        val notch=motion.notch(emphasis) ?: return@onDrawBehind
                        val r=pose.bounds
                        if(pose.alpha<=0f || r.width<=0f) return@onDrawBehind
                        // Paint only the opening and the space above the bar. The
                        // outgoing circle is physically occluded as it dips, rather
                        // than fading in front of the dock's surface.
                        exposed.reset()
                        exposed.moveTo(-side,above)
                        exposed.lineTo(size.width+side,above)
                        exposed.lineTo(size.width+side,barTop)
                        exposed.lineTo(notch.centerX+notch.halfWidth,barTop)
                        exposed.notchCurve(notch,barTop,reverse=true)
                        exposed.lineTo(-side,barTop)
                        exposed.close()
                        clipPath(exposed) {
                            val radius=r.width/2f
                            drawCircle(Color.Black.copy(alpha=.14f*pose.alpha),radius+2.dp.toPx(),r.center+Offset(0f,3.dp.toPx()))
                            drawCircle(solidAccent,radius,r.center,alpha=pose.alpha)
                            val painter=painters[motion.visibleKey()] ?: return@clipPath
                            val iconSize=iconBase*(r.width/diameter)
                            withTransform({
                                rotate(motion.rotation(emphasis),r.center)
                                translate(r.center.x-iconSize/2f,r.center.y-iconSize/2f)
                            }) {
                                with(painter) {draw(Size(iconSize,iconSize),alpha=pose.alpha,colorFilter=ColorFilter.tint(solidInk))}
                            }
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            entries.forEach { entry ->
                NavItem(
                    entry = entry,
                    selected = entry.key == highlightedKey,
                    selectedContentColor = selectedInk,
                    iconAlpha = { if (entry.key == highlightedKey) 0f else motion.bodyAlpha(entry.key) },
                    modifier = Modifier.weight(1f).then(track(entry.key)),
                ) { onSelect(entry.key) }
            }
        }
        Box(Modifier.offset {
            val x = motion.drag?.centerX ?: itemBounds[highlightedKey]?.center?.x ?: 0f
            IntOffset((x + 8.dp.toPx() - 24.dp.toPx()).roundToInt(), (-12).dp.roundToPx())
        }.size(48.dp).semantics {
            contentDescription=entries.firstOrNull { it.key==highlightedKey }?.label ?: highlightedKey
            this.selected=true
            role=Role.Tab
        }.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
            onSelect(highlightedKey)
        })
    }
}

@Composable
private fun NavItem(
    entry: FloatingNavEntry,
    selected: Boolean,
    selectedContentColor: Color,
    iconAlpha: () -> Float,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        color = if (selected) selectedContentColor else scheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    // Magnified while the glass tile sits on it.
    val magnify by animateFloatAsState(
        targetValue = if (selected) slabMagnify() else 1f,
        animationSpec = selectionTiming(),
        label = "navMagnify",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .bouncyClickable(scaleDown = 0.9f, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .graphicsLayer { scaleX = magnify; scaleY = magnify },
    ) {
        Box(Modifier.graphicsLayer {
            alpha = iconAlpha()
        }, contentAlignment = Alignment.TopEnd) {
            Icon(
                entry.icon,
                contentDescription = entry.label,
                tint = if (selected) selectedContentColor else scheme.onSurfaceVariant,
                modifier = Modifier.size(21.dp),
            )
            if (entry.badge) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(VyxelShapeTokens.Pill)
                        .background(scheme.error),
                )
            }
        }
        // Always one line: shrinks to fit its share of the bar instead of wrapping.
        BasicText(
            text = entry.label,
            style = labelStyle,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(
                minFontSize = 8.sp,
                maxFontSize = labelStyle.fontSize,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** How much the tile magnifies the destination under it. */
private fun slabMagnify() = com.vythera.vyxelapps.expressive.ui.theme.MotionProfile.pick(1.05f, 1.12f, 1.17f)

/** The zoom on the selected destination: no bounce on Calm, more on Expressive. */
private fun selectionTiming() = com.vythera.vyxelapps.expressive.ui.theme.StrideMotion.tabTiming()

/** One interruptible clock drives both selector and glyphs; navigation never waits for it. */
@Stable
private class DockMotion {
    val progress = Animatable(1f)
    var from by mutableStateOf<DockSelectionPose?>(null)
    var destination by mutableStateOf<Rect?>(null)
    var selected by mutableStateOf("")
    var bodyOrigins by mutableStateOf<Map<String, Float>>(emptyMap())
    var movingKeys by mutableStateOf<Set<String>>(emptySet())
    var depth by mutableStateOf(0f)
    var notchFrom by mutableStateOf<DockNotchGeometry?>(null)
    var notchHalfWidth by mutableStateOf(0f)
    var notchDepth by mutableStateOf(0f)
    var drag by mutableStateOf<DockDragSelection?>(null)
        private set
    var dragging by mutableStateOf(false)
        private set
    var dragRise by mutableStateOf<Animatable<Float, AnimationVector1D>?>(null)
        private set
    var settlingDrag by mutableStateOf(false)

    fun moveDrag(selection: DockDragSelection, switched: Boolean) {
        if (!dragging) dragRise = null
        if (switched) dragRise = Animatable(0f)
        drag = selection
        dragging = true
    }

    fun finishDrag() {
        dragging = false
    }

    fun clearDrag() {
        drag = null
        dragRise = null
    }

    fun notch(emphasis: Float): DockNotchGeometry? {
        val end=destination ?: return null
        val target=DockNotchGeometry(end.center.x,notchHalfWidth,notchDepth)
        drag?.let { return target.copy(centerX = it.centerX) }
        return dockNotchPose(notchFrom ?: target, target, progress.value, if (settlingDrag) 0f else emphasis)
    }
    var departing by mutableStateOf("")
    var fromRotation by mutableStateOf(0f)

    fun tile(emphasis: Float): DockSelectionPose? {
        val start = from ?: return null
        val end = destination ?: return null
        drag?.let {
            val rise = dragRise?.value ?: 1f
            val drop = depth * .28f * emphasis * (1f - rise)
            return DockSelectionPose(end.translate(Offset(it.centerX - end.center.x, drop)))
        }
        return dockSelectionPose(start, end, progress.value, if (settlingDrag) 0f else emphasis, depth)
    }

    fun visibleKey(): String = drag?.key ?: if (progress.value < .50f) departing else selected
    fun rotation(emphasis: Float): Float =
        if (drag != null || settlingDrag) 0f else dockBubbleRotation(progress.value, emphasis, fromRotation)
    fun bodyAlpha(key: String): Float {
        drag?.let { return if (key == it.key) 0f else 1f }
        if (key == selected) return 0f
        if (key !in movingKeys || progress.value >= 1f) return 1f
        val origin = bodyOrigins[key] ?: 1f
        val p = ((progress.value - .28f) / .72f).coerceIn(0f, 1f)
        return origin + (1f - origin) * (p * p * (3f - 2f * p))
    }

}

@Composable
private fun rememberDockMotion(
    selectedKey: String,
    bounds: Map<String, Rect>,
    keys: List<String>,
    emphasis: Float,
): DockMotion {
    val motion = remember { DockMotion() }
    val latestSelected by rememberUpdatedState(selectedKey)
    val latestKeys by rememberUpdatedState(keys)
    val latestEmphasis by rememberUpdatedState(emphasis)
    val duration = com.vythera.vyxelapps.expressive.ui.theme.MotionProfile.pick(100, 320, 380)
    val latestDuration by rememberUpdatedState(duration)
    val depth = with(LocalDensity.current) { 60.dp.toPx() }
    val halfWidth=with(LocalDensity.current) {44.dp.toPx()}
    val notchDepth=with(LocalDensity.current) {40.dp.toPx()}
    val diameter = with(LocalDensity.current) { 48.dp.toPx() }
    val centerY = with(LocalDensity.current) { 4.dp.toPx() }
    LaunchedEffect(motion) {
        snapshotFlow { motion.dragRise }.collectLatest { rise ->
            rise?.animateTo(1f, tween(120, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(motion, depth, diameter, centerY, halfWidth, notchDepth) {
        snapshotFlow {
            Triple(latestSelected, bounds[latestSelected]?.let { dockBubbleBounds(it, diameter, centerY) },
                latestEmphasis to motion.dragging)
        }.collectLatest { (key, to, gesture) ->
            if (to == null || gesture.second) return@collectLatest
            val releasedDrag = motion.drag
            // A very quick release can reach this collector before the last tab recomposes.
            if (releasedDrag != null && releasedDrag.key != key) return@collectLatest
            val amount = gesture.first
            val current = motion.tile(amount)
            if (current == null) {
                motion.from = DockSelectionPose(to); motion.destination = to; motion.selected = key; motion.departing = key
                motion.depth = depth; motion.notchHalfWidth=halfWidth;motion.notchDepth=notchDepth
                motion.notchFrom=DockNotchGeometry(to.center.x,halfWidth,notchDepth)
                motion.progress.snapTo(1f)
                return@collectLatest
            }
            if (key == motion.selected && to == motion.destination && motion.progress.value == 1f && releasedDrag == null) return@collectLatest
            // Capture actual drawn poses before retargeting, including partially faded glyphs.
            val bodyPoses = latestKeys.associateWith { motion.bodyAlpha(it) }
            val currentNotch=motion.notch(amount)
            val oldKey = motion.selected
            val visibleKey = motion.visibleKey()
            val visibleRotation = motion.rotation(amount)
            motion.clearDrag()
            motion.settlingDrag = releasedDrag?.key == key
            motion.departing = visibleKey; motion.fromRotation = visibleRotation
            motion.from = current; motion.notchFrom=currentNotch;motion.notchHalfWidth=halfWidth;motion.notchDepth=notchDepth
            motion.destination = to; motion.selected = key
            motion.bodyOrigins = bodyPoses
            motion.movingKeys = bodyPoses.filterValues { it < 1f }.keys + oldKey + key
            motion.depth = depth
            motion.progress.snapTo(0f)
            val animationDuration = if (motion.settlingDrag) latestDuration.coerceAtMost(130) else latestDuration
            motion.progress.animateTo(1f, tween(animationDuration, easing = LinearEasing))
        }
    }
    return motion
}

/** Squashes on press and springs back on release, in place of a ripple. */
@Composable
private fun Modifier.bouncyClickable(scaleDown: Float, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 1f - (1f - scaleDown) * com.vythera.vyxelapps.expressive.ui.theme.MotionProfile.pick(0.5f, 1f, 1.3f) else 1f,
        animationSpec = com.vythera.vyxelapps.expressive.ui.theme.StrideMotion.press(),
        label = "navPress",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.clickable(interactionSource = interaction, indication = null, onClick = onClick)
}

/** Smooth shoulders and a rounded bowl, matching the reference's concave dock. */
private fun Path.notchCurve(notch: DockNotchGeometry,top: Float=0f,reverse: Boolean=false) {
    val x=notch.centerX;val w=notch.halfWidth;val bottom=top+notch.depth
    if(reverse) {
        cubicTo(x+w*.62f,top,x+w*.65f,bottom,x,bottom)
        cubicTo(x-w*.65f,bottom,x-w*.62f,top,x-w,top)
    } else {
        cubicTo(x-w*.62f,top,x-w*.65f,bottom,x,bottom)
        cubicTo(x+w*.65f,bottom,x+w*.62f,top,x+w,top)
    }
}
