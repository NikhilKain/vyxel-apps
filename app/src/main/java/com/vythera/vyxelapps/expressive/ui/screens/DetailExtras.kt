package com.vythera.vyxelapps.expressive.ui.screens

import com.vythera.vyxelapps.expressive.ui.theme.glassActionFill
import com.vythera.vyxelapps.expressive.ui.theme.glassActionInk

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.Release
import com.vythera.vyxelapps.ReleaseAsset
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.ui.components.SourceBadge
import com.vythera.vyxelapps.expressive.ui.formatSize
import com.vythera.vyxelapps.expressive.ui.theme.VyxelShapeTokens
import com.vythera.vyxelapps.expressive.ui.theme.VyxelTextStyles
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface
import com.vythera.vyxelapps.i18n.t
import com.vythera.vyxelapps.isApk

/** The installable files in a release, in the order the release lists them. */
internal fun Release.apkAssets(): List<ReleaseAsset> = assets.filter { it.isApk() }

/**
 * One APK of a release, with its own Install and Save.
 *
 * Releases often carry more than one APK, and they are not always builds of the same
 * thing: per-ABI builds, a "foss" and a "play" flavour, or two different apps — the
 * Shizuku fork ships its drop-in replacement and its "Plus" edition, under different
 * package names, in one release. Picking one automatically is right most of the time
 * and wrong exactly when it matters, so every file can be chosen by hand. The one the
 * store would pick on its own is marked.
 */
@Composable
internal fun AssetRow(
    asset: ReleaseAsset,
    isAutoPick: Boolean,
    onInstall: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = asset.name.ifBlank { asset.browser_download_url.substringAfterLast('/') },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                if (asset.size > 0) add(formatSize(asset.size))
                if (isAutoPick) add(t("Best match for this phone"))
            }.joinToString("  ·  ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isAutoPick) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onSave),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Download,
                contentDescription = t("Save to Downloads"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = com.vythera.vyxelapps.LocalStrings.current.install,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(VyxelShapeTokens.Pill)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, VyxelShapeTokens.Pill)
                .clickable(onClick = onInstall)
                .padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

/**
 * Asks which file to install when a release has more than one.
 *
 * Shown from a version row, where there is no room to list the files inline.
 */
@Composable
internal fun AssetChooserDialog(
    release: Release,
    autoPickUrl: String?,
    onInstall: (ReleaseAsset) -> Unit,
    onSave: (ReleaseAsset) -> Unit,
    onDismiss: () -> Unit,
) {
    val assets=release.apkAssets()
    AlertDialog(
        // Opaque on purpose: glass skins make surfaces translucent, and the page
        // behind a dialog then reads through its text.
        containerColor = com.vythera.vyxelapps.store.dialogContainerColor(),
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = t("Choose a file"),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = if(assets.size==1) String.format(
                        t("%1\$s has 1 file. Install it or save it to Downloads."),
                        release.tag_name.ifBlank {release.name.orEmpty()},
                    ) else String.format(
                        t("%1\$s has %2\$d files. Pick the one you want — editions of an app can have different package names."),
                        release.tag_name.ifBlank { release.name.orEmpty() },
                        assets.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                if(assets.isEmpty()) Text(t("No APK files are available for this release."),style=MaterialTheme.typography.bodyMedium)
                assets.forEach { asset ->
                    AssetRow(
                        asset = asset,
                        isAutoPick = asset.browser_download_url == autoPickUrl,
                        onInstall = { onInstall(asset); onDismiss() },
                        onSave = { onSave(asset); onDismiss() },
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(com.vythera.vyxelapps.LocalStrings.current.cancel)
            }
        },
    )
}

/**
 * Every store carrying this app, and the lock that pins it to one of them.
 *
 * The same package is usually in three or four places, and they are not
 * interchangeable: F-Droid signs its own builds, a mirror can trail the developer by a
 * week, and Android refuses an update signed by a different key. Listing them puts the
 * choice with the reader; the lock makes it stick for update checks too.
 */
@Composable
internal fun AvailableFromSection(
    current: AppItem,
    alternatives: List<AppItem>,
    lockedSource: SourceId?,
    onOpen: (AppItem) -> Unit,
    onLock: (SourceId?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            text = t("Available from"),
            style = VyxelTextStyles.RailHeader,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (lockedSource != null) {
                String.format(t("Locked to %s — updates only come from there."), lockedSource.displayName)
            } else {
                t("Lock a source and updates for this app only come from there.")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            alternatives.forEach { alt ->
                val isCurrent = alt.source == current.source
                val isLocked = alt.source == lockedSource
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glassSurface(
                            if (isLocked) glassActionFill(MaterialTheme.colorScheme.primaryContainer)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            VyxelShapeTokens.Card,
                        )
                        .clickable(enabled = !isCurrent) { onOpen(alt) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SourceBadge(alt.source)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = alt.version?.takeIf { it.isNotBlank() } ?: "—",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isLocked) glassActionInk(MaterialTheme.colorScheme.onPrimaryContainer)
                            else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                isCurrent -> t("Showing this one")
                                alt.downloadUrl != null || alt.needsReleaseLookup -> t("Tap to view")
                                else -> t("Listing only")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isCurrent) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .glassSurface(
                                if (isLocked) glassActionFill(MaterialTheme.colorScheme.primary)
                                else MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape
                            )
                            .clickable { onLock(if (isLocked) null else alt.source) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (isLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                            contentDescription = if (isLocked) t("Unlock source") else t("Lock to this source"),
                            tint = if (isLocked) glassActionInk(MaterialTheme.colorScheme.onPrimary)
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

