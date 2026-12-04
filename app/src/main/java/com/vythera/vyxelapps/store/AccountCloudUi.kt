package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import androidx.compose.material.icons.automirrored.rounded.Login
import com.vythera.vyxelapps.expressive.ui.theme.glassControl
import com.vythera.vyxelapps.expressive.ui.theme.glassButtonColors

import com.vythera.vyxelapps.i18n.t
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** "2 min ago", "yesterday" — for the last backup. */
fun backupAge(at: Long, now: Long = System.currentTimeMillis()): String {
    if (at <= 0L) return "not backed up yet"
    val minutes = ((now - at) / 60_000L).coerceAtLeast(0)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 60 * 24 -> "${minutes / 60} h ago"
        minutes < 60 * 48 -> "yesterday"
        else -> "${minutes / (60 * 24)} days ago"
    }
}

fun profilePictureFor(profile: LocalProfile, cloudPicture: String?, saved: com.vythera.vyxelapps.UserProfile): String? =
    saved.photoUri.takeIf {it.isNotBlank() && (saved.email.isBlank() || saved.email.equals(profile.email,true))}
        ?: cloudPicture?.takeIf {it.isNotBlank()}

/** Saved or Google photo, with initials visible while loading or if the image fails. */
@Composable
fun AccountAvatar(profile: LocalProfile, picture: String?, size: Dp) {
    Surface(Modifier.size(size), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            // Shown until the photo loads; the headline size overflowed the 40 dp Home button.
            Text(profile.initials, style = if (size < 64.dp) MaterialTheme.typography.titleSmall else MaterialTheme.typography.headlineLarge)
            if (!picture.isNullOrBlank()) coil3.compose.AsyncImage(
                model = picture, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        }
    }
}

/**
 * Sync status with its actions. Signed in with Google: last backup, Back up now,
 * Restore from cloud. Device-only: what an account would add, and the way to link one.
 */
@Composable
fun CloudSyncCard(accounts: LocalAccountViewModel) {
    val state by accounts.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val cloud = state.cloud
    var confirmRestore by remember { mutableStateOf(false) }
    StoreCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(Modifier.size(44.dp), shape = RoundedCornerShape(15.dp),
                color = if (cloud?.expired == true) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(when {
                        cloud == null -> Sym.CloudOff
                        cloud.expired -> Sym.SyncProblem
                        cloud.syncing -> Sym.CloudSync
                        else -> Sym.CloudDone
                    }, null)
                }
            }
            Column(Modifier.weight(1f)) {
                Eyebrow(if (cloud != null) "CLOUD BACKUP" else "ON THIS PHONE ONLY")
                Text(when {
                    cloud == null -> t("Not synced")
                    cloud.expired -> t("Sign in again to keep syncing")
                    cloud.syncing -> t("Backing up…")
                    else -> t("Synced · last backup {age}").replace("{age}", backupAgeText(cloud.lastBackup))
                }, style = MaterialTheme.typography.titleMedium)
                if (cloud != null) Text(cloud.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // Asked about as a sync bug: the token can reach private repositories, so it is never uploaded.
        if (cloud != null) Text(t("Your GitHub token stays on this phone and is never backed up. Add it again on a new phone."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            cloud == null && state.googleAvailable -> {
                Text(t("Sign in with Google to keep your favourites, sources, follows and settings, and get them back on a new or reset phone."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                com.vythera.vyxelapps.store.ExpressiveButton(onClick = { accounts.signInWithGoogle(context) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(Sym.AccountCircle, null); Spacer(Modifier.width(8.dp)); Text(t("Continue with Google"))
                }
            }
            cloud == null -> Text(t("Your data stays on this phone. Export a backup file in Settings › Data to move it."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            cloud.expired -> com.vythera.vyxelapps.store.ExpressiveButton(onClick = { accounts.signInWithGoogle(context) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Icon(Sym.Login, null); Spacer(Modifier.width(8.dp)); Text(t("Sign in again"))
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.vythera.vyxelapps.store.ExpressiveTonalButton(colors = glassButtonColors(ButtonDefaults.filledTonalButtonColors()), onClick = accounts::backUpNow, enabled = !state.busy && !cloud.syncing, modifier = Modifier.weight(1f).glassControl()) {
                    Icon(Sym.CloudUpload, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(t("Back up now"), maxLines = 1)
                }
                com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick = { confirmRestore = true }, enabled = !state.busy && !cloud.syncing, modifier = Modifier.weight(1f).glassControl()) {
                    Icon(Sym.CloudDownload, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(t("Restore"), maxLines = 1)
                }
            }
        }
    }
    if (confirmRestore) AlertDialog(
        containerColor = dialogContainerColor(),
        onDismissRequest = { confirmRestore = false },
        icon = { Icon(Sym.CloudDownload, null) },
        title = { Text(t("Restore from your account?")) },
        text = { Text(t("Your favourites, sources, follows and settings on this phone will be replaced by your last backup. Apps that aren't installed here will be listed in Updates to reinstall.")) },
        confirmButton = { TextButton(onClick = { confirmRestore = false; accounts.restoreFromCloud() }) { Text(t("Restore")) } },
        dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text(t("Cancel")) } },
    )
}

/** First sign-in on a phone that already has data, with a backup in the account too. */
@Composable
fun RestoreChoiceDialog(accounts: LocalAccountViewModel) {
    val state by accounts.state.collectAsStateWithLifecycle()
    val remote = state.pendingRestore ?: return
    AlertDialog(
        containerColor = dialogContainerColor(),
        onDismissRequest = {},
        icon = { Icon(Sym.CloudSync, null) },
        title = { Text(t("You have data in two places")) },
        text = {
            Text(t("Your Google account has a backup from {age}, and this phone has its own favourites and settings. Which should Vyxel keep?").replace("{age}", backupAgeText(remote.updatedAt)))
        },
        confirmButton = { com.vythera.vyxelapps.store.ExpressiveButton(onClick = accounts::restoreFromAccount, enabled = !state.busy) { Text(t("Restore from your account")) } },
        dismissButton = { TextButton(onClick = accounts::keepThisPhone, enabled = !state.busy) { Text(t("Keep this phone's data")) } },
    )
}

/** [backupAge] in the app's language. */
@Composable
fun backupAgeText(at: Long): String {
    val now = System.currentTimeMillis()
    if (at <= 0L) return t("not backed up yet")
    val minutes = ((now - at) / 60_000L).coerceAtLeast(0)
    return when {
        minutes < 1 -> t("just now")
        minutes < 60 -> t("{n} min ago").replace("{n}", "$minutes")
        minutes < 60 * 24 -> t("{n} h ago").replace("{n}", "${minutes / 60}")
        minutes < 60 * 48 -> t("yesterday")
        else -> t("{n} days ago").replace("{n}", "${minutes / (60 * 24)}")
    }
}
