package com.vythera.vyxelapps.expressive.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import androidx.compose.foundation.Image
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.vythera.vyxelapps.expressive.data.model.AppItem
import kotlin.math.absoluteValue

/** The largest icon the app draws (the detail header is 72 dp), so none is upscaled. */
private val ICON_REQUEST = 72.dp

/** Soft-cornered rather than round, so an icon keeps more of its own art. */
val AppIconShape: Shape = androidx.compose.foundation.shape.RoundedCornerShape(28)

/**
 * App artwork with a generated fallback.
 *
 * Several sources ship no icons at all (WinGet) or have gaps (bare git repos), so
 * rather than a grey box the fallback derives a stable two-tone gradient from the
 * app's name — the same app always gets the same tile.
 */
@Composable
fun AppIcon(
    item: AppItem,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = AppIconShape,
    /** True where tapping opens the app's page: the icon then flies to the page header. */
    shared: Boolean = false,
) {
    val fallback=remember(item.name) {monogramBrush(item.name)}
    Box(
        modifier = modifier
            .sharedAppIcon(if (shared) item.id else null)
            .size(size)
            .clip(shape)
            .background(fallback),
        contentAlignment = Alignment.Center,
    ) {
        val url = item.iconUrl
        val device = rememberDeviceIcon(item.packageName)
        if (device != null) {
            Image(bitmap = device, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize())
        } else if (url.isNullOrBlank()) {
            DeviceOrMonogram(item, size)
        } else {
            // One request size for every icon, so the same app's artwork is one cache
            // entry whether a card or the page header draws it. Sized by the caller,
            // the header missed the cache and shimmered while the icon flew to it.
            val px = with(LocalDensity.current) { ICON_REQUEST.roundToPx() }
            val context=LocalContext.current
            val request=remember(context,url,px) {ImageRequest.Builder(context)
                    .data(url)
                    .size(px)
                    .build()}
            val painter = rememberAsyncImagePainter(model=request)
            val state by painter.state.collectAsState()
            val loaded = state is AsyncImagePainter.State.Success
            // A memory-cache hit lands within a frame or two; only a real download
            // fades in. Fading a cached icon replayed the shimmer on every page open.
            val start = remember { System.nanoTime() }
            val cached = remember(loaded) { loaded && System.nanoTime() - start < 150_000_000L }

            if (cached) Image(
                painter = painter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            ) else Crossfade(
                targetState = loaded,
                label = "iconLoad",
            ) { loaded ->
                if (loaded) {
                    Image(
                        painter = painter,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (state is AsyncImagePainter.State.Error) Modifier
                                else Modifier.shimmer()
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state is AsyncImagePainter.State.Error) DeviceOrMonogram(item, size)
                    }
                }
            }
        }
    }
}

/**
 * The installed app's own launcher icon when it is on the phone, else the monogram.
 *
 * A catalogue entry with no artwork is often an app the user already has — the
 * Installed list is built from exactly those — and its real icon is right there.
 */
@Composable
private fun DeviceOrMonogram(item: AppItem, size: Dp) {
    val device = rememberDeviceIcon(item.packageName)
    if (device != null) {
        Image(
            bitmap = device,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        Monogram(item.monogram, size)
    }
}

@Composable
private fun Monogram(letter: String, size: Dp) {
    Text(
        text = letter,
        color = Color.White.copy(alpha = 0.92f),
        fontWeight = FontWeight.Black,
        fontSize = (size.value * 0.42f).sp,
        style = MaterialTheme.typography.headlineMedium,
    )
}

/** Deterministic gradient derived from the app name. */
private fun monogramBrush(seed: String): Brush {
    val hash = seed.fold(7) { acc, c -> acc * 31 + c.code }.absoluteValue
    val hue = (hash % 360).toFloat()
    val hue2 = (hue + 38f) % 360f
    return Brush.linearGradient(
        listOf(
            Color.hsl(hue, 0.62f, 0.52f),
            Color.hsl(hue2, 0.58f, 0.38f),
        )
    )
}

