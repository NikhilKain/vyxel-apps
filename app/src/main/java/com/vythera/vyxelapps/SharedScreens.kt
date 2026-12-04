package com.vythera.vyxelapps

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.ui.res.painterResource
import java.io.File
import kotlin.math.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size

private fun saveBitmapLocally(context: Context, bmp: android.graphics.Bitmap, filename: String): String? = try {
    val file = File(context.filesDir, "$filename.jpg")
    file.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
    file.absolutePath
} catch (_: Exception) { null }

private fun cropBitmapFromLayer(
    source   : android.graphics.Bitmap,
    screenW  : Int,  screenH  : Int,
    userScale: Float, offsetX: Float, offsetY: Float,
    cropLeft : Float, cropTop: Float, cropW: Float, cropH: Float,
    circular : Boolean
): android.graphics.Bitmap {
    val bW = source.width.toFloat()
    val bH = source.height.toFloat()
    val fitScale = minOf(screenW / bW, screenH / bH)
    val totalScale = userScale * fitScale
    // graphicsLayer pivot = composable center → inverse mapping:
    // bitmapX = (screenX - screenW/2 - offsetX) / totalScale + bitmapW/2
    val bLeft = ((cropLeft  - screenW / 2f - offsetX) / totalScale + bW / 2f)
    val bTop  = ((cropTop   - screenH / 2f - offsetY) / totalScale + bH / 2f)
    val bCropW = cropW / totalScale
    val bCropH = cropH / totalScale
    val clL = bLeft.toInt().coerceIn(0, source.width - 1)
    val clT = bTop.toInt().coerceIn(0,  source.height - 1)
    val clW = bCropW.toInt().coerceIn(1, source.width  - clL)
    val clH = bCropH.toInt().coerceIn(1, source.height - clT)
    val extracted = android.graphics.Bitmap.createBitmap(source, clL, clT, clW, clH)
    val outW = if (circular) 512 else 1024; val outH = if (circular) 512 else 512
    val scaled = android.graphics.Bitmap.createScaledBitmap(extracted, outW, outH, true)
    return if (!circular) scaled else {
        val result = android.graphics.Bitmap.createBitmap(outW, outH, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(result)
        val paint  = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        canvas.drawCircle(outW / 2f, outH / 2f, outW / 2f, paint)
        paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(scaled, 0f, 0f, paint)
        result
    }
}

@Composable
fun ImageCropDialog(
    uri      : android.net.Uri,
    circular : Boolean = true,
    onSave   : (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(uri) {
        bmp = try {
            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
            context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, opts)
            }
        } catch (_: Exception) { null }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val loadedBmp = bmp
        if (loadedBmp == null) {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
            }
            return@Dialog
        }

        var scale   by remember { mutableFloatStateOf(1f) }
        var offsetX by remember { mutableFloatStateOf(0f) }
        var offsetY by remember { mutableFloatStateOf(0f) }

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().background(Color.Black)
        ) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val cropR    = minOf(w, h) * 0.42f
            val rectW    = w * 0.88f
            val rectH    = rectW * (9f / 16f)
            val cropLeft = if (circular) (w - cropR * 2) / 2f else (w - rectW) / 2f
            val cropTop  = if (circular) (h - cropR * 2) / 2f else (h - rectH) / 2f
            val cropW    = if (circular) cropR * 2 else rectW
            val cropH    = if (circular) cropR * 2 else rectH

            // Image with pan + pinch-zoom
            Image(
                bitmap             = loadedBmp.asImageBitmap(),
                contentDescription = null,
                contentScale       = ContentScale.Fit,
                modifier           = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale   = (scale * zoom).coerceIn(0.3f, 10f)
                            offsetX += pan.x
                            offsetY += pan.y
                        }
                    }
                    .graphicsLayer {
                        scaleX       = scale;  scaleY       = scale
                        translationX = offsetX; translationY = offsetY
                    }
            )

            // Dimmed overlay with transparent crop cutout
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            ) {
                drawRect(Color.Black.copy(alpha = 0.58f))
                if (circular) {
                    drawCircle(Color.Transparent, cropR, blendMode = BlendMode.Clear)
                    drawCircle(Color.White.copy(0.65f), cropR, style = Stroke(2.dp.toPx()))
                } else {
                    drawRect(Color.Transparent,
                        topLeft = androidx.compose.ui.geometry.Offset(cropLeft, cropTop),
                        size    = Size(cropW, cropH),
                        blendMode = BlendMode.Clear)
                    drawRect(Color.White.copy(0.65f),
                        topLeft = androidx.compose.ui.geometry.Offset(cropLeft, cropTop),
                        size    = Size(cropW, cropH),
                        style   = Stroke(2.dp.toPx()))
                }
            }

            // Hint text
            Text(
                "Drag and pinch to position",
                color    = Color.White.copy(0.75f),
                style    = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarSpace()
                    .padding(top = 18.dp)
            )

            // Action buttons
            Row(
                modifier              = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 28.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedButton(
                    onClick  = onDismiss,
                    modifier = Modifier.weight(1f).height(48.dp),
                    border   = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(0.45f)),
                    colors   = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) { Text(com.vythera.vyxelapps.i18n.t("Cancel")) }
                Button(
                    onClick  = {
                        val cropped = cropBitmapFromLayer(
                            source    = loadedBmp,
                            screenW   = w.toInt(), screenH = h.toInt(),
                            userScale = scale, offsetX = offsetX, offsetY = offsetY,
                            cropLeft  = cropLeft, cropTop = cropTop,
                            cropW     = cropW,    cropH   = cropH,
                            circular  = circular
                        )
                        val filename = if (circular) "profile_avatar" else "profile_cover"
                        val path = saveBitmapLocally(context, cropped, filename)
                        if (path != null) onSave(path)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text(com.vythera.vyxelapps.i18n.t("Crop & Save")) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreenHeader(title: String, onBack: () -> Unit) {
    TopAppBar(
        title          = {
            Text(
                title,
                style      = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
        },
        colors   = TopAppBarDefaults.topAppBarColors(
            containerColor             = Color.Transparent,
            titleContentColor          = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier.statusBarSpace()
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// CUSTOM THEME EDITOR
// ─────────────────────────────────────────────────────────────────────────────
private class ColorSlot(
    val key        : String,
    val label      : String,
    val desc       : String,
    val getHex     : (CustomThemeData) -> String,
    val getFallback: (AppThemeColors)  -> Color,
    val setHex     : (CustomThemeData, String) -> CustomThemeData,
    val required   : Boolean = false
)

private val themeColorSlots = listOf(
    ColorSlot("accent",    "Accent / Primary", "Main brand & button color",
        { it.accentHex },    { it.accent },         { d, h -> d.copy(accentHex    = h) }, required = true),
    ColorSlot("bg",        "Background",        "App background color",
        { it.bgHex },        { it.bgPrimary },      { d, h -> d.copy(bgHex        = h) }),
    ColorSlot("surface",   "Surface",           "Cards and container color",
        { it.surfaceHex },   { it.bgSurface },      { d, h -> d.copy(surfaceHex   = h) }),
    ColorSlot("text",      "Text",              "Primary text color",
        { it.onSurfaceHex }, { it.textPrimary },    { d, h -> d.copy(onSurfaceHex = h) }),
    ColorSlot("secondary", "Secondary",         "Secondary accent color",
        { it.secondaryHex }, { it.accentAlt },      { d, h -> d.copy(secondaryHex = h) }),
    ColorSlot("tertiary",  "Tertiary",          "Tertiary accent color",
        { it.tertiaryHex },  { it.accentTertiary }, { d, h -> d.copy(tertiaryHex  = h) })
)

// ─────────────────────────────────────────────────────────────────────────────
// HSV COLOR WHEEL  — full circular picker (hue=angle, saturation=radius)
// ─────────────────────────────────────────────────────────────────────────────

private const val WHEEL_BMP_SIZE = 256

@Composable
fun HsvColorWheel(
    color        : Color,
    onColorChange: (Color) -> Unit,
    modifier     : Modifier = Modifier
) {
    val initHsv = remember(color) {
        FloatArray(3).also { arr ->
            android.graphics.Color.colorToHSV(
                android.graphics.Color.rgb(
                    (color.red   * 255).toInt(),
                    (color.green * 255).toInt(),
                    (color.blue  * 255).toInt()
                ), arr
            )
        }
    }
    var hue        by remember(color) { mutableFloatStateOf(initHsv[0]) }
    var saturation by remember(color) { mutableFloatStateOf(initHsv[1]) }
    var brightness by remember(color) { mutableFloatStateOf(initHsv[2]) }

    fun emit() = onColorChange(
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
    )

    // Pre-built wheel bitmap: hue = angle, saturation = radius, brightness = 1
    val wheelBmp = remember {
        val bmp  = android.graphics.Bitmap.createBitmap(WHEEL_BMP_SIZE, WHEEL_BMP_SIZE, android.graphics.Bitmap.Config.ARGB_8888)
        val hsv  = FloatArray(3).also { it[2] = 1f }
        val cx   = WHEEL_BMP_SIZE / 2f; val cy = WHEEL_BMP_SIZE / 2f; val r = WHEEL_BMP_SIZE / 2f
        for (y in 0 until WHEEL_BMP_SIZE) {
            for (x in 0 until WHEEL_BMP_SIZE) {
                val dx   = x - cx; val dy = y - cy
                val dist = sqrt(dx * dx + dy * dy)
                if (dist > r) { bmp.setPixel(x, y, android.graphics.Color.TRANSPARENT); continue }
                hsv[0] = (atan2(dy.toDouble(), dx.toDouble()).toFloat() * 180f / PI.toFloat() + 360f) % 360f
                hsv[1] = dist / r
                bmp.setPixel(x, y, android.graphics.Color.HSVToColor(hsv))
            }
        }
        bmp
    }
    val wheelImage = remember(wheelBmp) { wheelBmp.asImageBitmap() }

    val t = LocalTheme.current

    Column(
        modifier            = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // ── Wheel ─────────────────────────────────────────────────────────────
        Canvas(
            modifier = Modifier
                .size(260.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            val cx = size.width / 2f; val cy = size.height / 2f
                            val dx = offset.x - cx;   val dy = offset.y - cy
                            val maxR = minOf(size.width, size.height) / 2f
                            hue = (atan2(dy.toDouble(), dx.toDouble()).toFloat() * 180f / PI.toFloat() + 360f) % 360f
                            saturation = (sqrt(dx * dx + dy * dy) / maxR).coerceIn(0f, 1f)
                            emit()
                        },
                        onDrag = { change, _ ->
                            val cx = size.width / 2f; val cy = size.height / 2f
                            val dx = change.position.x - cx; val dy = change.position.y - cy
                            val maxR = minOf(size.width, size.height) / 2f
                            hue = (atan2(dy.toDouble(), dx.toDouble()).toFloat() * 180f / PI.toFloat() + 360f) % 360f
                            saturation = (sqrt(dx * dx + dy * dy) / maxR).coerceIn(0f, 1f)
                            emit()
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val cx = size.width / 2f; val cy = size.height / 2f
                        val dx = offset.x - cx;   val dy = offset.y - cy
                        val maxR = minOf(size.width, size.height) / 2f
                        if (sqrt(dx * dx + dy * dy) <= maxR) {
                            hue = (atan2(dy.toDouble(), dx.toDouble()).toFloat() * 180f / PI.toFloat() + 360f) % 360f
                            saturation = (sqrt(dx * dx + dy * dy) / maxR).coerceIn(0f, 1f)
                            emit()
                        }
                    }
                }
        ) {
            val wSize = IntSize(size.width.toInt(), size.height.toInt())
            // Draw the hue+saturation wheel
            drawImage(image = wheelImage, dstSize = wSize)
            // Darken overlay to simulate brightness < 1
            if (brightness < 1f) drawCircle(
                color  = Color.Black.copy(alpha = 1f - brightness),
                radius = size.minDimension / 2f
            )
            // White rim
            drawCircle(
                color  = Color.White.copy(alpha = 0.12f),
                radius = size.minDimension / 2f,
                style  = Stroke(width = 2.dp.toPx())
            )
            // Selector dot
            val maxR   = size.minDimension / 2f
            val ang    = hue * PI.toFloat() / 180f
            val sx     = size.width  / 2f + saturation * maxR * cos(ang)
            val sy     = size.height / 2f + saturation * maxR * sin(ang)
            val selPos = Offset(sx, sy)
            val selClr = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
            drawCircle(color = Color.White,              radius = 14.dp.toPx(), center = selPos)
            drawCircle(color = selClr,                   radius = 11.dp.toPx(), center = selPos)
            drawCircle(color = Color.White.copy(0.6f),   radius = 14.dp.toPx(), center = selPos, style = Stroke(2.dp.toPx()))
        }

        // ── Brightness slider ─────────────────────────────────────────────────
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(com.vythera.vyxelapps.i18n.t("Brightness"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val fullClr = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, 1f)))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Brush.horizontalGradient(listOf(Color.Black, fullClr)))
                )
                Slider(
                    value         = brightness,
                    onValueChange = { brightness = it; emit() },
                    valueRange    = 0f..1f,
                    modifier      = Modifier.fillMaxWidth(),
                    colors        = SliderDefaults.colors(
                        thumbColor           = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness))),
                        activeTrackColor     = Color.Transparent,
                        inactiveTrackColor   = Color.Transparent,
                        activeTickColor      = Color.Transparent,
                        inactiveTickColor    = Color.Transparent
                    )
                )
            }
        }
    }
}


// ─────────────────────────────────────────────────────────────────────────────
// GITHUB TOKEN ONBOARDING  (shown after splash when no token is saved)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun GitHubTokenOnboarding(
    onSave : (String) -> Unit,
    onSkip : () -> Unit
) {
    val t          = LocalTheme.current
    val s          = LocalStrings.current
    var tokenInput by remember { mutableStateOf("") }
    // Pasting a token from another device is the common case here, and a masked field
    // gives no way to check the paste landed intact before committing to it.
    var revealToken by remember { mutableStateOf(false) }

    Box(
        modifier         = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier              = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .statusBarSpace()
                .navigationBarsPadding()
                .padding(horizontal = 32.dp, vertical = 32.dp),
            horizontalAlignment   = Alignment.CenterHorizontally,
            verticalArrangement   = Arrangement.spacedBy(20.dp)
        ) {
            // Icon
            FilledIconButton(
                onClick  = {},
                modifier = Modifier.size(76.dp)
            ) {
                Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(36.dp))
            }

            Text(
                "GitHub Search",
                style      = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color      = MaterialTheme.colorScheme.onSurface,
                textAlign  = TextAlign.Center
            )

            Text(
                "To search apps directly on GitHub, add your Personal Access Token.\n\nYou can skip this and add it later in Settings.",
                style      = MaterialTheme.typography.bodyMedium,
                color      = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign  = TextAlign.Center,
                lineHeight = 21.sp
            )

            // How to generate a token
            ElevatedCard(
                shape     = MaterialTheme.shapes.large,
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                colors    = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier  = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier            = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                        Text(
                            "How to generate a token",
                            style      = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color      = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    val steps = listOf(
                        "Open github.com → Sign in to your account",
                        "Go to Settings → Developer settings → Personal access tokens → Tokens (classic)",
                        "Click \"Generate new token (classic)\"",
                        "Add a note (e.g. \"Vyxel Apps\") and set an expiration",
                        "Under Scopes, check \"public_repo\" (no other scopes needed)",
                        "Click \"Generate token\" and copy it immediately"
                    )
                    steps.forEachIndexed { i, step ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment     = Alignment.Top
                        ) {
                            Box(
                                modifier         = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "${i + 1}",
                                    style      = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color      = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Text(
                                step,
                                style      = MaterialTheme.typography.labelSmall,
                                color      = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 18.sp,
                                modifier   = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            TextField(
                value         = tokenInput,
                onValueChange = { tokenInput = it },
                modifier      = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium),
                placeholder   = { Text("ghp_xxxxxxxxxxxx", style = MaterialTheme.typography.bodyMedium) },
                singleLine    = true,
                visualTransformation = if (tokenInput.length > 4 && !revealToken)
                    PasswordVisualTransformation() else VisualTransformation.None,
                trailingIcon = if (tokenInput.isNotEmpty()) {
                    {
                        IconButton(onClick = { revealToken = !revealToken }) {
                            Icon(
                                if (revealToken) Icons.Rounded.VisibilityOff
                                else Icons.Rounded.Visibility,
                                contentDescription =
                                    if (revealToken) s.hideTokenLabel else s.showTokenLabel,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else null,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor   = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor   = MaterialTheme.colorScheme.primary,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor        = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor      = MaterialTheme.colorScheme.onSurface
                )
            )

            Button(
                onClick  = {
                    if (tokenInput.isNotBlank()) onSave(tokenInput.trim()) else onSkip()
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape    = MaterialTheme.shapes.large
            ) {
                Text(
                    if (tokenInput.isNotBlank()) "Save & Continue" else "Continue",
                    style      = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            TextButton(onClick = onSkip) {
                Text(com.vythera.vyxelapps.i18n.t("Skip for now"), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

fun formatTimeAgo(ts: Long): String {
    val d = System.currentTimeMillis() - ts
    return when {
        d < 60_000     -> "Just now"
        d < 3_600_000  -> "${d / 60_000}m ago"
        d < 86_400_000 -> "${d / 3_600_000}h ago"
        else           -> "${d / 86_400_000}d ago"
    }
}
