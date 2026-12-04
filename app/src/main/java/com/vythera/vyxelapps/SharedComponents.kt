package com.vythera.vyxelapps

import android.content.Intent
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import com.vythera.vyxelapps.installer.ApkVerifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.vythera.vyxelapps.updater.AppScanResult
import com.vythera.vyxelapps.updater.ScanLink
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.atan2

// ─────────────────────────────────────────────────────────────────────────────
// AppImage  — async image with shimmer loading + error fallback
// Drop-in replacement for all AsyncImage calls across the app.
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun AppImage(
    url                : String?,
    contentDescription : String?      = null,
    modifier           : Modifier     = Modifier,
    contentScale       : ContentScale = ContentScale.Fit
) {
    val context = LocalContext.current
    SubcomposeAsyncImage(
        model = remember(url) {
            ImageRequest.Builder(context)
                .data(url)
                .crossfade(300)
                .build()
        },
        contentDescription = contentDescription,
        contentScale       = contentScale,
        modifier           = modifier,
        loading            = {
            Box(modifier = Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier  = Modifier.size(20.dp),
                    color     = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                    strokeWidth = 2.dp
                )
            }
        },
        error = {
            Box(modifier = Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                Icon(
                    painter            = painterResource(R.drawable.ic_android_logo),
                    contentDescription = null,
                    tint               = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier           = Modifier.fillMaxSize().padding(6.dp)
                )
            }
        }
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// SCREEN BACKGROUNDS  —  M3 Expressive mesh-blob system
// Each screen gets a distinct radial-gradient layout that reacts to the current
// AppThemeColors (Monet / manual accent included automatically).
// ─────────────────────────────────────────────────────────────────────────────

enum class ScreenBg { HOME, SEARCH, INSTALLED, PROFILE, SETTINGS }

@Composable
fun ScreenBackground(screen: ScreenBg, modifier: Modifier = Modifier) {
    val t = LocalTheme.current
    Box(modifier = modifier.fillMaxSize()) {
        Image(
            painter            = painterResource(R.drawable.saturn),
            contentDescription = null,
            alpha              = 0.07f,
            colorFilter        = ColorFilter.tint(t.accent, BlendMode.SrcAtop),
            contentScale       = ContentScale.Fit,
            modifier           = Modifier
                .fillMaxWidth(0.85f)
                .align(Alignment.BottomCenter)
                .offset(y = 40.dp)
        )
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                val w = size.width
                val h = size.height
                when (screen) {

                    ScreenBg.HOME -> {
                        // Primary blob — top-right (accent1 from wallpaper)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accent.copy(alpha = 0.16f), Color.Transparent),
                                center = Offset(w * 0.88f, h * 0.10f),
                                radius = w * 0.72f
                            )
                        )
                        // Secondary blob — bottom-left (accent2 from wallpaper)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentAlt.copy(alpha = 0.12f), Color.Transparent),
                                center = Offset(w * 0.10f, h * 0.78f),
                                radius = w * 0.58f
                            )
                        )
                        // Tertiary blob — mid-center (accent3 from wallpaper)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentTertiary.copy(alpha = 0.09f), Color.Transparent),
                                center = Offset(w * 0.50f, h * 0.46f),
                                radius = w * 0.50f
                            )
                        )
                        // Container highlight — top-left
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentContainer.copy(alpha = 0.06f), Color.Transparent),
                                center = Offset(w * 0.08f, h * 0.18f),
                                radius = w * 0.38f
                            )
                        )
                    }

                    ScreenBg.SEARCH -> {
                        // Primary spotlight — top-center (accent1)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accent.copy(alpha = 0.15f), Color.Transparent),
                                center = Offset(w * 0.50f, 0f),
                                radius = w * 0.75f
                            )
                        )
                        // Tertiary blob — bottom-right (accent3)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentTertiary.copy(alpha = 0.10f), Color.Transparent),
                                center = Offset(w * 0.88f, h * 0.85f),
                                radius = w * 0.46f
                            )
                        )
                        // Secondary blob — mid-left (accent2)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentAlt.copy(alpha = 0.07f), Color.Transparent),
                                center = Offset(w * 0.08f, h * 0.52f),
                                radius = w * 0.38f
                            )
                        )
                    }

                    ScreenBg.INSTALLED -> {
                        // Diagonal sweep — upper-left corner (accent)
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(t.accent.copy(0.22f), Color.Transparent),
                                start  = Offset(0f, 0f),
                                end    = Offset(w * 0.65f, h * 0.35f)
                            )
                        )
                        // Bold blob — top-right (accentAlt)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentAlt.copy(0.24f), Color.Transparent),
                                center = Offset(w * 0.92f, h * 0.04f),
                                radius = w * 0.55f
                            )
                        )
                        // Mid-left blob (accentTertiary)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentTertiary.copy(0.20f), Color.Transparent),
                                center = Offset(w * 0.08f, h * 0.48f),
                                radius = w * 0.44f
                            )
                        )
                        // Mid-right blob (accent)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accent.copy(0.15f), Color.Transparent),
                                center = Offset(w * 0.88f, h * 0.52f),
                                radius = w * 0.36f
                            )
                        )
                        // Bottom-left sweep (accentContainer)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentContainer.copy(0.26f), Color.Transparent),
                                center = Offset(w * 0.10f, h * 0.88f),
                                radius = w * 0.52f
                            )
                        )
                        // Bottom-right blob (accentAlt)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentAlt.copy(0.18f), Color.Transparent),
                                center = Offset(w * 0.85f, h * 0.90f),
                                radius = w * 0.42f
                            )
                        )
                        // Center accent dot
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentTertiary.copy(0.12f), Color.Transparent),
                                center = Offset(w * 0.50f, h * 0.55f),
                                radius = w * 0.30f
                            )
                        )
                    }

                    ScreenBg.PROFILE -> {
                        // Primary blob — top-center avatar zone (accent1)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accent.copy(alpha = 0.16f), Color.Transparent),
                                center = Offset(w * 0.50f, h * 0.14f),
                                radius = w * 0.65f
                            )
                        )
                        // Tertiary blob — bottom-right (accent3)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentTertiary.copy(alpha = 0.11f), Color.Transparent),
                                center = Offset(w * 0.88f, h * 0.80f),
                                radius = w * 0.50f
                            )
                        )
                        // Secondary blob — bottom-left (accent2)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentAlt.copy(alpha = 0.08f), Color.Transparent),
                                center = Offset(w * 0.10f, h * 0.76f),
                                radius = w * 0.42f
                            )
                        )
                    }

                    ScreenBg.SETTINGS -> {
                        // Primary blob — top-right (accent1)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accent.copy(alpha = 0.11f), Color.Transparent),
                                center = Offset(w * 0.88f, h * 0.07f),
                                radius = w * 0.50f
                            )
                        )
                        // Tertiary blob — mid-screen (accent3)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentTertiary.copy(alpha = 0.09f), Color.Transparent),
                                center = Offset(w * 0.50f, h * 0.45f),
                                radius = w * 0.44f
                            )
                        )
                        // Secondary blob — mid-left (accent2)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentAlt.copy(alpha = 0.07f), Color.Transparent),
                                center = Offset(w * 0.08f, h * 0.48f),
                                radius = w * 0.38f
                            )
                        )
                        // Container blob — bottom-center
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(t.accentContainer.copy(alpha = 0.06f), Color.Transparent),
                                center = Offset(w * 0.50f, h * 0.88f),
                                radius = w * 0.42f
                            )
                        )
                    }
                }
            }
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// APP LIST TILE  — M3 Card + ListItem
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun AppListTile(
    repo          : GitHubRepo,
    isInstalled   : Boolean = false,
    tileIndex     : Int     = 0,
    useTileColors : Boolean = false,
    onClick       : () -> Unit
) {
    val context   = LocalContext.current
    val isGlass   = LocalIsLiquidGlass.current
    // Tile accent colors are disabled in Liquid Glass mode (uniform glass look)
    val tileColor = if (isGlass || !useTileColors) null else tileColors[tileIndex % tileColors.size]
    val glowColor = tileColor?.vivid()

    val tileContent: @Composable () -> Unit = {
        ListItem(
            headlineContent = {
                Text(
                    repo.displayName,
                    style      = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis
                )
            },
            overlineContent = {
                Text(
                    "@${repo.owner.login}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            },
            supportingContent = if (!repo.description.isNullOrEmpty() || repo.stargazers_count > 0 || isInstalled) ({
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!repo.description.isNullOrEmpty()) {
                        Text(
                            repo.description,
                            style    = MaterialTheme.typography.bodySmall,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment     = Alignment.CenterVertically
                    ) {
                        if (repo.stargazers_count > 0) {
                            Icon(Icons.Rounded.Star, null, tint = StarGold, modifier = Modifier.size(11.dp))
                            Text(formatStars(repo.stargazers_count), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!repo.language.isNullOrEmpty()) {
                            Text("·", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(repo.language, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isInstalled) {
                            SuggestionChip(
                                onClick = {},
                                label   = { Text(com.vythera.vyxelapps.i18n.t("Installed"), style = MaterialTheme.typography.labelSmall) },
                                colors  = SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = GreenOk.copy(alpha = 0.12f),
                                    labelColor     = GreenOk
                                )
                            )
                        }
                        if (repo.source != null && repo.source != AppSource.GITHUB) {
                            SourceBadge(source = repo.source)
                        }
                    }
                }
            }) else null,
            leadingContent = {
                AsyncImage(
                    model              = remember(repo.iconUrlOrNull) {
                        ImageRequest.Builder(context)
                            .data(repo.iconUrlOrNull)
                            .crossfade(200)
                            .build()
                    },
                    contentDescription = null,
                    modifier           = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(tileColor?.copy(0.22f) ?: MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentScale       = ContentScale.Crop,
                    error              = painterResource(R.drawable.ic_android_logo),
                    placeholder        = painterResource(R.drawable.ic_android_logo)
                )
            },
            trailingContent = {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = tileColor ?: MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }

    run {
        Card(
            onClick  = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    when {
                        glowColor != null -> Modifier.glowBorder(glowColor, cornerRadius = 12.dp)
                        else              -> Modifier
                    }
                ),
            shape    = MaterialTheme.shapes.large,
            colors   = CardDefaults.cardColors(
                containerColor = tileColor?.copy(alpha = 0.16f) ?: MaterialTheme.colorScheme.surfaceContainer
            ),
            border   = if (glowColor == null) null else BorderStroke(1.dp, glowColor.copy(alpha = 0.55f))
        ) { tileContent() }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// SEE ALL SCREEN
// ─────────────────────────────────────────────────────────────────────────────
private fun Color.vivid(): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(
        android.graphics.Color.rgb(
            (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt()
        ), hsv
    )
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)))
}

private fun Modifier.glowBorder(color: Color, cornerRadius: Dp, glowRadius: Dp = 7.dp): Modifier =
    drawBehind {
        drawIntoCanvas { canvas ->
            val paint = Paint()
            @Suppress("DEPRECATION")
            paint.asFrameworkPaint().apply {
                isAntiAlias = true
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 2.dp.toPx()
                this.color = color.copy(alpha = 0.55f).toArgb()
                maskFilter = android.graphics.BlurMaskFilter(
                    glowRadius.toPx(), android.graphics.BlurMaskFilter.Blur.NORMAL
                )
            }
            val r = cornerRadius.toPx()
            canvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
        }
    }

private val tileColors = listOf(
    Color(0xFF0891B2), Color(0xFF6D28D9), Color(0xFF065F46), Color(0xFFB45309),
    Color(0xFF1D4ED8), Color(0xFF9333EA), Color(0xFFDB2777), Color(0xFFDC2626),
    Color(0xFF0D9488), Color(0xFF7C3AED), Color(0xFF059669), Color(0xFF0EA5E9),
    Color(0xFFEA580C), Color(0xFF16A34A), Color(0xFF7C3AED), Color(0xFFC026D3)
)

// ─────────────────────────────────────────────────────────────────────────────
// SOURCE BADGE
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun SourceBadge(source: AppSource?, modifier: Modifier = Modifier) {
    val s = source ?: return
    if (s == AppSource.GITHUB) return
    Surface(
        modifier = modifier,
        shape    = RoundedCornerShape(4.dp),
        color    = Color(s.colorHex)
    ) {
        Text(
            s.label,
            fontSize   = 8.sp,
            color      = Color.White,
            fontWeight = FontWeight.Bold,
            modifier   = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// FULL-SCREEN IMAGE VIEWER
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FullScreenImageViewer(
    urls         : List<String>,
    initialIndex : Int,
    onDismiss    : () -> Unit
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties       = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows  = false
        )
    ) {
        val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { urls.size })
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
        ) {
            HorizontalPager(
                state    = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                AsyncImage(
                    model              = urls[page],
                    contentDescription = null,
                    modifier           = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    contentScale       = ContentScale.Fit
                )
            }

            // Page indicator
            Row(
                modifier              = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(urls.size) { i ->
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .height(4.dp)
                            .width(if (i == pagerState.currentPage) 20.dp else 6.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (i == pagerState.currentPage) Color.White else Color.White.copy(
                                    0.4f
                                )
                            )
                    )
                }
            }

            // Close button
            Surface(
                modifier  = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarSpace()
                    .padding(12.dp)
                    .clip(CircleShape)
                    .clickable { onDismiss() },
                shape = CircleShape,
                color = Color.White.copy(0.15f)
            ) {
                Icon(
                    Icons.Rounded.Close,
                    "Close",
                    tint     = Color.White,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp)
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// HELPERS
// ─────────────────────────────────────────────────────────────────────────────


fun formatStars(count: Int): String =
    if (count >= 1000) "${count / 1000}.${(count % 1000) / 100}k" else count.toString()

fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"
    bytes >= 1_000     -> "${bytes / 1_000} KB"
    else               -> "$bytes B"
}

// ─────────────────────────────────────────────────────────────────────────────
// TrackAppScreen  — list of all device-installed apps to pick one to track
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun TrackAppScreen(
    onAppSelected : (packageName: String, appName: String) -> Unit,
    onDismiss     : () -> Unit
) {
    val s       = LocalStrings.current
    val context = LocalContext.current
    val isGlass = LocalIsLiquidGlass.current

    // Load all installed apps (non-system) sorted by name
    var installedApps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var searchQuery   by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val pm = context.packageManager
        installedApps = withContext(Dispatchers.IO) {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
                .filter { it.applicationInfo != null && (it.applicationInfo!!.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 }
                .map { pkg ->
                    val label = try { pkg.applicationInfo!!.loadLabel(pm).toString() } catch (_: Exception) { pkg.packageName }
                    Pair(pkg.packageName, label)
                }
                .sortedBy { it.second.lowercase() }
        }
    }

    val filtered = remember(installedApps, searchQuery) {
        if (searchQuery.isBlank()) installedApps
        else installedApps.filter {
            it.second.contains(searchQuery, ignoreCase = true) ||
            it.first.contains(searchQuery, ignoreCase = true)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isGlass) Color.Transparent else MaterialTheme.colorScheme.background)
    ) {
        ScreenBackground(ScreenBg.SEARCH)
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .statusBarSpace()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.back)
                }
                Text(
                    s.selectInstalledApp,
                    style      = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier   = Modifier.weight(1f).padding(start = 4.dp)
                )
            }
            OutlinedTextField(
                value         = searchQuery,
                onValueChange = { searchQuery = it },
                modifier      = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                placeholder   = { Text(s.searchHint) },
                shape         = CircleShape,
                singleLine    = true,
                leadingIcon   = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(20.dp)) }
            )
            LazyColumn(
                contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (installedApps.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(32.dp))
                        }
                    }
                } else {
                    items(filtered, key = { it.first }) { (pkg, name) ->
                        val t            = LocalTheme.current
                        val textColor    = if (isGlass) t.textPrimary   else MaterialTheme.colorScheme.onSurface
                        val subTextColor = if (isGlass) t.textSecondary else MaterialTheme.colorScheme.onSurfaceVariant

                        var icon by remember(pkg) { mutableStateOf<ImageBitmap?>(null) }
                        LaunchedEffect(pkg) {
                            icon = withContext(Dispatchers.IO) {
                                runCatching {
                                    val drawable = context.packageManager.getApplicationIcon(pkg)
                                    val bmp = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
                                    android.graphics.Canvas(bmp).also { canvas ->
                                        drawable.setBounds(0, 0, 96, 96)
                                        drawable.draw(canvas)
                                    }
                                    bmp.asImageBitmap()
                                }.getOrNull()
                            }
                        }

                        ElevatedCard(
                            onClick  = { onAppSelected(pkg, name) },
                            modifier = Modifier.fillMaxWidth(),
                            shape    = MaterialTheme.shapes.large,
                            colors   = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                        ) {
                            Row(
                                modifier          = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val loadedIcon = icon
                                if (loadedIcon != null) {
                                    Image(
                                        bitmap             = loadedIcon,
                                        contentDescription = null,
                                        modifier           = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                                    )
                                } else {
                                    Icon(Icons.Rounded.Apps, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(pkg, style = MaterialTheme.typography.labelSmall, color = subTextColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = subTextColor, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// TrackRepoSearchScreen  — repo search results for tracking a specific app
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun TrackRepoSearchScreen(
    appName        : String,
    packageName    : String,
    results        : List<GitHubRepo>,
    isSearching    : Boolean,
    onQueryChange  : (String) -> Unit,
    onRepoSelected : (GitHubRepo) -> Unit,
    onEnterManually: () -> Unit,
    onDismiss      : () -> Unit
) {
    val s       = LocalStrings.current
    val isGlass = LocalIsLiquidGlass.current
    var query   by remember(appName) { mutableStateOf(appName) }
    val focusReq = remember { FocusRequester() }

    LaunchedEffect(Unit) { focusReq.requestFocus() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isGlass) Color.Transparent else MaterialTheme.colorScheme.background)
    ) {
        ScreenBackground(ScreenBg.SEARCH)
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .statusBarSpace()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.back)
                }
                Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(s.trackAppTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        packageName,
                        style    = MaterialTheme.typography.labelSmall,
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isSearching) CircularProgressIndicator(modifier = Modifier.size(20.dp).padding(end = 8.dp), strokeWidth = 2.dp)
            }

            // Search field
            OutlinedTextField(
                value         = query,
                onValueChange = { query = it; onQueryChange(it) },
                modifier      = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    .focusRequester(focusReq),
                placeholder   = { Text(s.searchHint) },
                shape         = CircleShape,
                singleLine    = true,
                leadingIcon   = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(20.dp)) },
                trailingIcon  = if (query.isNotEmpty()) ({
                    IconButton(onClick = { query = ""; onQueryChange("") }) {
                        Icon(Icons.Rounded.Clear, null, modifier = Modifier.size(18.dp))
                    }
                }) else null
            )

            // "Enter Manually" at the very top above results
            run {
                OutlinedButton(
                    onClick  = onEnterManually,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .padding(horizontal = 16.dp),
                    shape    = MaterialTheme.shapes.large
                ) {
                    Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.enterManually, style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(Modifier.height(8.dp))

            // Results list
            LazyColumn(
                contentPadding      = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier            = Modifier.weight(1f)
            ) {
                if (results.isEmpty() && isSearching) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(36.dp))
                                Text(s.searching, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else if (results.isEmpty() && !isSearching) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.SearchOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
                                Text(s.noResultsFound, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    items(results, key = { it.id }) { repo ->
                        ElevatedCard(
                            onClick  = { onRepoSelected(repo) },
                            modifier = Modifier.fillMaxWidth(),
                            shape    = MaterialTheme.shapes.large,
                            colors   = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                        ) {
                            Row(
                                modifier          = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AppImage(
                                    url      = repo.iconUrlOrNull.orEmpty(),
                                    modifier = Modifier.size(40.dp).clip(CircleShape)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(repo.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (repo.source != null && repo.source != AppSource.GITHUB) {
                                            Text(
                                                repo.source.name,
                                                style   = MaterialTheme.typography.labelSmall,
                                                color   = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        repo.full_name,
                                        style    = MaterialTheme.typography.labelSmall,
                                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!repo.description.isNullOrEmpty()) {
                                        Text(
                                            repo.description,
                                            style    = MaterialTheme.typography.labelSmall,
                                            color    = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// EnterRepoSheet  — bottom sheet to enter repo URL (optionally pre-filled pkg)
// ─────────────────────────────────────────────────────────────────────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnterRepoSheet(
    prefilledPackage : String = "",
    prefilledAppName : String = "",
    onConfirm        : (TrackedApp) -> Unit,
    onDismiss        : () -> Unit
) {
    val s           = LocalStrings.current
    var repoUrl     by remember { mutableStateOf("") }
    var pkgName     by remember { mutableStateOf(prefilledPackage) }
    var appName     by remember { mutableStateOf(prefilledAppName) }
    val focusReq    = remember { FocusRequester() }

    val parseRepoFullName: (String) -> String = { url ->
        val trimmed = url.trim().trimEnd('/')
        val githubPattern = Regex("(?:https?://)?(?:www\\.)?github\\.com/([\\w.-]+/[\\w.-]+)")
        val gitlabPattern = Regex("(?:https?://)?(?:www\\.)?gitlab\\.com/([\\w.-]+/[\\w.-]+)")
        githubPattern.find(trimmed)?.groupValues?.get(1)
            ?: gitlabPattern.find(trimmed)?.groupValues?.get(1)
            ?: trimmed.substringAfter("github.com/").substringAfter("gitlab.com/").let { if (it.contains("/")) it else "" }
    }

    val canConfirm = repoUrl.isNotBlank() && pkgName.isNotBlank()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier            = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(s.trackAppTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            OutlinedTextField(
                value         = appName,
                onValueChange = { appName = it },
                modifier      = Modifier.fillMaxWidth(),
                label         = { Text(com.vythera.vyxelapps.i18n.t("App Name")) },
                singleLine    = true
            )
            OutlinedTextField(
                value         = pkgName,
                onValueChange = { pkgName = it },
                modifier      = Modifier.fillMaxWidth(),
                label         = { Text(s.packageNameLabel) },
                singleLine    = true,
                placeholder   = { Text("com.example.app") }
            )
            OutlinedTextField(
                value         = repoUrl,
                onValueChange = { repoUrl = it },
                modifier      = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusReq),
                label         = { Text(s.repoUrlLabel) },
                placeholder   = { Text(s.repoUrlPlaceholder) },
                singleLine    = true
            )

            LaunchedEffect(Unit) {
                if (prefilledPackage.isEmpty()) focusReq.requestFocus()
            }

            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(s.cancel)
                }
                Button(
                    onClick  = {
                        val fullName = parseRepoFullName(repoUrl)
                        onConfirm(TrackedApp(
                            packageName  = pkgName.trim(),
                            appName      = appName.trim().ifBlank { pkgName.trim() },
                            repoFullName = fullName,
                            repoUrl      = repoUrl.trim()
                        ))
                    },
                    enabled  = canConfirm,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(s.trackLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}