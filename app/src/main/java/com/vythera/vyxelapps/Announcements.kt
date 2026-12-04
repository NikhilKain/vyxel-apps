package com.vythera.vyxelapps

import android.graphics.Color as AndroidColor
import androidx.compose.animation.slideInHorizontally
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay

/**
 * "A newer Vyxel is available" banner.
 *
 * Shared with the Expressive shell for the same reason as [AnnouncementHost]: an
 * Expressive user was never being offered the update at all, which is the one banner
 * that must reach everybody.
 */
@Composable
fun SelfUpdateBanner(
    info      : SelfUpdateInfo,
    onDismiss : () -> Unit,
    modifier  : Modifier = Modifier
) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarSpace()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        ElevatedCard(
            shape     = MaterialTheme.shapes.large,
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 6.dp),
            colors    = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            ),
            modifier  = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier          = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Update available: ${info.latestVersion}",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (info.changelog.isNotBlank()) {
                        Text(
                            info.changelog.lines().firstOrNull()?.take(60) ?: "",
                            color    = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                            style    = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = {
                    val intent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(info.apkUrl)
                    )
                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }) {
                    Text(com.vythera.vyxelapps.i18n.t("Update"))
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

/**
 * Renders the CDN announcement, in whichever form it was published.
 *
 * Extracted from the Classic home so the Expressive shell can show the same thing —
 * announcements are how the app talks to its users, and an Expressive user was simply
 * never being told. Both shells call this; there is one implementation.
 *
 * The expiry re-check matters for a session that was already open when the deadline
 * passed: the fetch only runs at launch, so without it the banner would linger until
 * the app was restarted.
 */
@Composable
fun AnnouncementHost(
    announcement : Announcement?,
    onDismiss    : () -> Unit
) {
    val ann     = announcement?.takeIf { !it.isExpired } ?: return
    val context = LocalContext.current
    val accent  = if (ann.accentHex.isNotBlank())
        hexToColor(ann.accentHex, MaterialTheme.colorScheme.primary)
    else MaterialTheme.colorScheme.primary

    val openAction: () -> Unit = {
        if (ann.actionUrl.isNotBlank()) {
            runCatching {
                context.startActivity(
                    android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(ann.actionUrl)
                    )
                )
            }
        }
        onDismiss()
    }

    if (ann.hasImage) {
        // Artwork banner: the image IS the button — tapping anywhere on it follows
        // actionUrl (the Telegram channel).
        AnnouncementImageBanner(
            announcement = ann,
            accent       = accent,
            onOpen       = openAction,
            onDismiss    = onDismiss
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                ann.title,
                style      = MaterialTheme.typography.titleLarge,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
        },
        text = { Text(ann.message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            if (ann.actionUrl.isNotBlank()) {
                Button(
                    onClick = openAction,
                    colors  = ButtonDefaults.buttonColors(containerColor = accent)
                ) {
                    Text(ann.actionLabel.ifBlank { "Open" })
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(LocalStrings.current.cancel) }
        }
    )
}

/**
 * Startup announcement rendered as artwork rather than text. The whole image is
 * the tap target (it opens `actionUrl`), with a close affordance in the corner
 * and an optional caption underneath for anyone who can't read the image.
 */
@Composable
private fun AnnouncementImageBanner(
    announcement : Announcement,
    accent       : Color,
    onOpen       : () -> Unit,
    onDismiss    : () -> Unit
) {
    val aspect = announcement.imageAspect.takeIf { it > 0.1f } ?: (16f / 9f)
    // Posters carry fine print, so the artwork is never cropped — and the card is
    // capped at 92% of the screen and scrolls, so a tall poster can't overflow
    // (and take its close button off-screen) on a short device.
    val maxCardHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.92f

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            // Non-dismissible announcements still need a way out, so the close
            // button stays; this only stops an accidental tap-outside.
            dismissOnBackPress    = announcement.dismissible,
            dismissOnClickOutside = announcement.dismissible,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Surface(
                shape       = RoundedCornerShape(24.dp),
                color       = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier    = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxCardHeight)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    AppImage(
                        url                = announcement.imageUrl,
                        contentDescription = announcement.title.ifBlank { "Announcement" },
                        contentScale       = androidx.compose.ui.layout.ContentScale.Fit,
                        modifier           = Modifier
                            .fillMaxWidth()
                            .aspectRatio(aspect)
                            .clickable(enabled = announcement.actionUrl.isNotBlank()) { onOpen() }
                    )

                    // title/message are deliberately NOT drawn here: the artwork
                    // already carries the wording, and duplicating it just makes
                    // the card taller. They stay in announcement.json purely as
                    // the fallback for older app versions, which predate
                    // imageUrl and can only render the text dialog.

                    if (announcement.actionUrl.isNotBlank()) {
                        Button(
                            onClick = onOpen,
                            colors  = ButtonDefaults.buttonColors(containerColor = accent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .padding(bottom = 14.dp)
                                .height(46.dp)
                        ) {
                            Text(announcement.actionLabel.ifBlank { "Open" })
                        }
                    } else {
                        Spacer(Modifier.height(14.dp))
                    }
                }
            }

            // Close affordance — sits over the artwork's top-right corner.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable { onDismiss() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Dismiss announcement",
                    tint     = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
