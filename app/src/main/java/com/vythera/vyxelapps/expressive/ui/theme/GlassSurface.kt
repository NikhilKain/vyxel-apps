package com.vythera.vyxelapps.expressive.ui.theme

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.vythera.vyxelapps.LocalGlassBgBackdrop
import com.vythera.vyxelapps.LocalGlassBlur
import com.vythera.vyxelapps.LocalGlassEdgeIntensity
import com.vythera.vyxelapps.LocalGlassRefraction
import com.vythera.vyxelapps.LocalTheme

/**
 * The wallpaper blurred once by the shell, at the current blur setting.
 *
 * The backdrop library draws every glass surface through its own offscreen buffer, even
 * with no effects, and on mid-range GPUs those buffer switches were the scroll cost:
 * a dozen chart rows and chips gave 36–48 ms frames on Today against 11 ms on a flat
 * skin. The wallpaper never scrolls, so the shell blurs it once into [layer] and repeated
 * list surfaces reuse their slice. Refraction adds only a surface-sized distortion
 * pass; at zero refraction the slice draws directly without an offscreen buffer.
 * [origin] is where the wallpaper sits in the root, to line the slice up.
 */
class PreBlurredWallpaper(
    val layer: androidx.compose.ui.graphics.layer.GraphicsLayer,
    val origin: androidx.compose.runtime.State<androidx.compose.ui.geometry.Offset>,
)

/** Null wherever the backdrop under a surface is not the plain wallpaper, such as the dock. */
val LocalGlassPreBlurred = androidx.compose.runtime.staticCompositionLocalOf<PreBlurredWallpaper?> { null }

/**
 * Fills a surface, blurring the skin's wallpaper behind it when one is present.
 *
 * Under a glass skin this is what makes a card actually read as glass: the wallpaper
 * layer is captured once by the shell and each surface samples it through a blur and a
 * lens distortion, rather than being a flat translucent tint over a photo. Without the
 * captured backdrop — any non-glass skin, or a device where the capture is
 * unavailable — it degrades to the plain colour fill it replaces, so callers can use
 * it unconditionally.
 *
 * Children are clipped to [shape] either way, so this is a drop-in replacement for
 * `clip(shape).background(color)` — including for surfaces that ripple.
 *
 * @param color the fill drawn over the blur; supply the surface colour you would
 *   otherwise have passed to `background`.
 * @param chromatic the rainbow fringe on dark skins. On by default — it is part of
 *   the theme's look, and measured off it made no difference to frame times.
 */
@Composable
fun Modifier.glassSurface(color: Color, shape: Shape, chromatic: Boolean = true): Modifier {
    val backdrop = LocalGlassBgBackdrop.current ?: return this.clip(shape).background(color)
    if (LocalInsideGlass.current) return this.clip(shape).background(color)
    val preBlurred = LocalGlassPreBlurred.current
    val blurDp = LocalGlassBlur.current
    val refraction = LocalGlassRefraction.current
    val edge = LocalGlassEdgeIntensity.current
    val density = LocalDensity.current
    val dark = LocalTheme.current.isDark

    // The specular strip along the top inside edge is what reads as a lit pane of
    // glass, and it is the only thing the edge slider drives — without it the control
    // would move a value nothing rendered.
    val specular = Color.White.copy(alpha = (0.22f * edge).coerceIn(0f, 0.6f))
    val specBrush = remember(specular, density) {
        with(density) {
            Brush.verticalGradient(listOf(specular, Color.Transparent), 0f, 3.dp.toPx())
        }
    }

    // Blur is shared across the whole theme; refraction is local to each pane's edges.
    // Previously the fast wallpaper path omitted refraction completely, so its slider
    // did nothing on most cards. Distort only the reused wallpaper, never text/icons.
    if (preBlurred != null) {
        val position = remember { mutableStateOf(Offset.Zero) }
        val refractedLayer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && refraction > 0f)
            rememberGraphicsLayer() else null
        // Drawn inside clip(shape): the layer's outline clip is a cheap rounded-rect clip
        // on the GPU, where a path clip in the draw itself cost about as much as the blur.
        return this.onGloballyPositioned { position.value = it.positionInRoot() }
            .clip(shape)
            .drawWithCache {
                // Cache the effect by size/settings. Scrolling updates the wallpaper
                // offset in the draw phase, without recompiling shaders or effects.
                // Only the blurred wallpaper needs refraction. Half-size buffers cut
                // its GPU fill by four; outlines, tint and all content stay full-size.
                val lensScale = 0.5f
                val lensSize = IntSize(
                    kotlin.math.ceil(size.width * lensScale).toInt().coerceAtLeast(1),
                    kotlin.math.ceil(size.height * lensScale).toInt().coerceAtLeast(1),
                )
                val radii = cornerRadii(shape, size, layoutDirection, this)
                    ?.map { it * lensScale }?.toFloatArray()
                val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && refractedLayer != null && radii != null) {
                    createLensEffect(size * lensScale, Offset.Zero, radii, 8.dp.toPx() * refraction * lensScale,
                        14.dp.toPx() * refraction * lensScale, dark && chromatic).asComposeRenderEffect()
                } else null
                refractedLayer?.renderEffect = effect
                onDrawBehind {
                    val offset = position.value - preBlurred.origin.value
                    if (refractedLayer != null && effect != null) {
                        refractedLayer.record(size = lensSize) {
                            scale(lensScale, pivot = Offset.Zero) {
                                translate(-offset.x, -offset.y) { drawLayer(preBlurred.layer) }
                            }
                        }
                        scale(1f / lensScale, pivot = Offset.Zero) { drawLayer(refractedLayer) }
                    } else {
                        translate(-offset.x, -offset.y) { drawLayer(preBlurred.layer) }
                    }
                    drawRect(color)
                    if (edge > 0f) drawRect(brush = specBrush, size = Size(size.width, 3.dp.toPx()))
                }
            }
    }

    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        highlight = null,
        shadow = null,
        effects = {
            if (blurDp > 0f) blur(with(density) { blurDp.dp.toPx() })
            if (refraction > 0f) {
                sharedLens(
                    shape = shape,
                    refractionHeight = with(density) { 8.dp.toPx() } * refraction,
                    refractionAmount = with(density) { 14.dp.toPx() } * refraction,
                    chromaticAberration = dark && chromatic,
                )
            }
        },
        onDrawSurface = {
            drawRect(color)
            if (edge > 0f) {
                drawRect(brush = specBrush, size = Size(size.width, 3.dp.toPx()))
            }
        },
    ).clip(shape)
}

/**
 * The backdrop library's `lens`, drawn with one shader for the whole app.
 *
 * The library keeps its compiled shaders on each surface's own node, so every card
 * that scrolled into view compiled the lens shader again — on the UI thread, a few
 * milliseconds each. That is where Liquid Glass lost its frames in any scrolling
 * list: 11% janky against 2% on a flat skin, with 150 ms spikes as new rows arrived.
 * The cache the library uses is internal and its effect scope is sealed, so the only
 * way to share the shader is to apply it here.
 *
 * Same shaders, same uniforms and the same chaining as the library's version, so
 * the glass looks exactly as it did. Sharing one shader is safe: effects are only
 * ever built on the UI thread, one surface after another, and each render effect
 * takes its own copy of the uniforms at the moment it is created.
 */
internal fun BackdropEffectScope.sharedLens(
    shape: Shape,
    refractionHeight: Float,
    refractionAmount: Float,
    chromaticAberration: Boolean,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    if (refractionHeight <= 0f || refractionAmount <= 0f) return
    val radii = cornerRadii(shape, size, layoutDirection, this) ?: return
    applyLens(radii, refractionHeight, refractionAmount, chromaticAberration)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun BackdropEffectScope.applyLens(
    radii: FloatArray,
    refractionHeight: Float,
    refractionAmount: Float,
    chromaticAberration: Boolean,
) {
    // The refraction bends samples inward from the edge, so the blur needs that much
    // less margin outside the shape.
    if (padding > 0f) padding = (padding - refractionHeight).coerceAtLeast(0f)

    val lens = createLensEffect(size, Offset(-padding, -padding), radii,
        refractionHeight, refractionAmount, chromaticAberration)
    // After whatever came before it — the blur — exactly as the library chains it.
    val before = renderEffect
    renderEffect = (
        if (before == null) lens
        else android.graphics.RenderEffect.createChainEffect(lens, before.asAndroidRenderEffect())
        ).asComposeRenderEffect()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createLensEffect(
    size: Size,
    offset: Offset,
    radii: FloatArray,
    refractionHeight: Float,
    refractionAmount: Float,
    chromaticAberration: Boolean,
): android.graphics.RenderEffect {
    val shader = if (chromaticAberration) LensShaders.dispersive else LensShaders.plain
    shader.setFloatUniform("size", size.width, size.height)
    shader.setFloatUniform("offset", offset.x, offset.y)
    shader.setFloatUniform("cornerRadii", radii)
    shader.setFloatUniform("refractionHeight", refractionHeight)
    shader.setFloatUniform("refractionAmount", -refractionAmount)
    shader.setFloatUniform("depthEffect", 0f)
    if (chromaticAberration) shader.setFloatUniform("chromaticAberration", 1f)

    return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")
}

/** Corner radii in the shader's order — top-left, top-right, bottom-right, bottom-left. */
private fun cornerRadii(shape: Shape, size: Size, layoutDirection: LayoutDirection, density: Density): FloatArray? {
    if (shape !is CornerBasedShape) return null
    val ltr = layoutDirection == LayoutDirection.Ltr
    val topStart = shape.topStart.toPx(size, density)
    val topEnd = shape.topEnd.toPx(size, density)
    val bottomEnd = shape.bottomEnd.toPx(size, density)
    val bottomStart = shape.bottomStart.toPx(size, density)
    val limit = size.minDimension / 2f
    return floatArrayOf(
        if (ltr) topStart else topEnd,
        if (ltr) topEnd else topStart,
        if (ltr) bottomEnd else bottomStart,
        if (ltr) bottomStart else bottomEnd,
    ).also { radii -> for (i in radii.indices) radii[i] = radii[i].coerceIn(0f, limit) }
}

/** The two lens shaders, compiled once each, the first time a glass surface draws. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object LensShaders {
    val plain by lazy { android.graphics.RuntimeShader(REFRACTION) }
    val dispersive by lazy { android.graphics.RuntimeShader(REFRACTION_WITH_DISPERSION) }
}

private const val ROUNDED_RECT_SDF = """
float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}
"""

private const val REFRACTION = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
""" + ROUNDED_RECT_SDF + """
half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

    float2 refractedCoord = coord + d * grad;
    return content.eval(refractedCoord);
}
"""

private const val REFRACTION_WITH_DISPERSION = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;
""" + ROUNDED_RECT_SDF + """
half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

    float2 refractedCoord = coord + d * grad;
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 color = half4(0.0);

    half4 red = content.eval(refractedCoord + dispersedCoord);
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;

    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;

    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;

    half4 green = content.eval(refractedCoord);
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;

    half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;

    half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;

    half4 purple = content.eval(refractedCoord - dispersedCoord);
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;

    return color;
}
"""

/**
 * True inside a glass card, panel or tile. A glass surface nested in another draws its
 * tint only: the wallpaper is already blurred behind the outer pane, and sampling it a
 * second time in the same spot doubled the GPU fill on screens like Settings.
 */
val LocalInsideGlass = androidx.compose.runtime.staticCompositionLocalOf { false }

