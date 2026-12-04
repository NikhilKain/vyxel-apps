package com.vythera.vyxelapps.store.features
import com.vythera.vyxelapps.expressive.ui.theme.Sym

import com.vythera.vyxelapps.expressive.ui.theme.glassActionFill
import com.vythera.vyxelapps.expressive.ui.theme.glassActionInk

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.data.ScanRow
import com.vythera.vyxelapps.expressive.data.toAppItem
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.install.DownloadState
import androidx.compose.foundation.lazy.items
import com.vythera.vyxelapps.expressive.ui.components.AppListRow
import com.vythera.vyxelapps.expressive.ui.theme.VyxelTextStyles
import com.vythera.vyxelapps.expressive.ui.components.EmptyState
import com.vythera.vyxelapps.expressive.ui.components.InstallAction
import com.vythera.vyxelapps.expressive.ui.components.InstallButton
import com.vythera.vyxelapps.expressive.ui.components.staggeredEntrance
import androidx.compose.foundation.layout.width
import com.vythera.vyxelapps.expressive.ui.theme.VyxelShapeTokens
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface
import com.vythera.vyxelapps.i18n.t

/**
 * Updates for apps already on the device.
 *
 * Only F-Droid-protocol sources participate: they publish a real `versionCode`,
 * which is the only reliable way to tell "newer" from "different". Matching a git
 * tag against an installed build would flag half the device as out of date.
 */
/** One manually tracked app: which repo it is pinned to, and the untrack action. */
@Composable
private fun TrackedRow(
    tracked: com.vythera.vyxelapps.TrackedApp,
    onRemove: () -> Unit,
    onOpen: () -> Unit,
) {
    val s = com.vythera.vyxelapps.LocalStrings.current
    Row(
        Modifier
            .fillMaxWidth()
            .glassSurface(
                MaterialTheme.colorScheme.surfaceContainerLow,
                VyxelShapeTokens.Card,
            )
            .clip(VyxelShapeTokens.Card)
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.vythera.vyxelapps.expressive.ui.components.InstalledPackageIcon(tracked.packageName, tracked.appName, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = tracked.appName.ifBlank { tracked.packageName },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                text = tracked.repoFullName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = s.removeTracking,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .clip(VyxelShapeTokens.Pill)
                .clickable(onClick = onRemove)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/** Pill action used for the two scan buttons. */
@Composable
private fun UpdateAction(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(VyxelShapeTokens.Pill)
            .glassSurface(
                if (primary) glassActionFill(MaterialTheme.colorScheme.primaryContainer)
                else MaterialTheme.colorScheme.surfaceContainerHigh, VyxelShapeTokens.Pill
            )
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (primary) glassActionInk(MaterialTheme.colorScheme.onPrimaryContainer)
            else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
fun StoreUpdatesContent(
    updates: List<AppItem>,
    /**
     * Everything the multi-source scan matched, current entries included.
     *
     * Mirrors Classic's "updates from all sources" section: a scan that matches an
     * app and finds it current is a result worth showing, not nothing.
     */
    scanResults: List<ScanRow> = emptyList(),
    /** Everything installed on the device — the same list Classic's Library shows. */
    installed: List<AppItem> = emptyList(),
    scanning: Boolean,
    downloadStates: Map<String, DownloadState>,
    onScan: () -> Unit,
    onScanAllSources: () -> Unit,
    onUpdatePreferences: () -> Unit,
    onItemClick: (AppItem) -> Unit,
    onInstall: (AppItem) -> Unit,
    onCancel: (AppItem) -> Unit,
    contentPadding: PaddingValues,
    /**
     * Apps the user pinned to a repo by hand.
     *
     * The update scan can only match what a source index knows about; anything
     * side-loaded, renamed or published somewhere unindexed is invisible to it.
     * Tracking is the manual escape hatch, and Expressive had no route to it — the
     * feature existed but only Classic could reach it.
     */
    trackedApps: List<com.vythera.vyxelapps.TrackedApp> = emptyList(),
    onTrackApp: () -> Unit = {},
    onRemoveTracked: (String) -> Unit = {},
    /** Downloads and installs every pending update in one go. */
    onUpdateAll: () -> Unit = {},
    /**
     * Ordering for the installed list.
     *
     * Newest-first is the default because the common reason to open this list is to
     * find something just installed, but a long list is only navigable alphabetically
     * — which is why both are offered rather than one being chosen for the user.
     */
    installedSort: com.vythera.vyxelapps.expressive.data.InstalledSort =
        com.vythera.vyxelapps.expressive.data.InstalledSort.Recent,
    onInstalledSort: (com.vythera.vyxelapps.expressive.data.InstalledSort) -> Unit = {},
    onUninstall: (AppItem) -> Unit = {},
    updateOptions: @Composable (AppItem, Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    // Scan once when the tab is first opened rather than on every app launch —
    // it walks the whole package list plus both indexes.
    LaunchedEffect(Unit) {
        if (updates.isEmpty() && !scanning) onScan()
    }

    val s = com.vythera.vyxelapps.LocalStrings.current
    val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current
    val outOfDate = updates.size + scanResults.count { it.hasUpdate }
    val nothingFound = updates.isEmpty() && scanResults.isEmpty()

    val sortedInstalled = remember(installed, installedSort) {
        when (installedSort) {
            com.vythera.vyxelapps.expressive.data.InstalledSort.Name ->
                installed.sortedBy { it.displayName.lowercase() }
            com.vythera.vyxelapps.expressive.data.InstalledSort.Recent ->
                installed.sortedByDescending { it.updatedAt }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "updatePreferences") {
            TextButton(onClick = onUpdatePreferences) { Text(t("Update preferences")) }
        }

        item(key = "updateStatus") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = xs.tabUpdates,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            scanning -> xs.scanningYourApps
                            outOfDate == 0 -> xs.everythingCurrent
                            else -> String.format(xs.countAvailable, outOfDate)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(visible = scanning) {
                    ContainedLoadingIndicator()
                }
            }
        }

        item(key = "scanActions") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                UpdateAction(xs.searchForUpdates, Modifier.weight(1f), primary = true, onClick = onScan)
                UpdateAction(s.scanAllSources, Modifier.weight(1f), primary = false, onClick = onScanAllSources)
            }
        }

        item(key = "manageActions") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (outOfDate > 0) {
                    UpdateAction(s.updateAll, Modifier.weight(1f), primary = true, onClick = onUpdateAll)
                }
                UpdateAction(s.trackAppTitle, Modifier.weight(1f), primary = false, onClick = onTrackApp)
            }
        }

        if (trackedApps.isNotEmpty()) {
            item(key = "trackedHeader") {
                Text(
                    text = "${s.trackedAppsSection}  ·  ${trackedApps.size}",
                    style = VyxelTextStyles.Overline,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
            items(trackedApps, key = { "tracked:${it.id}" }) { tracked ->
                TrackedRow(
                    tracked,
                    onRemove = { onRemoveTracked(tracked.id) },
                    onOpen = { onItemClick(tracked.toAppItem()) },
                )
            }
        }

        itemsIndexed(updates, key = { _, u -> u.id }) { index, item ->
            AppListRow(
                item = item,
                onClick = { onItemClick(item) },
                modifier = Modifier.staggeredEntrance(index, key = "updates"),
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                    InstallButton(
                        action = InstallAction.Update,
                        state = downloadStates[item.id] ?: DownloadState.Idle,
                        onInstall = { onInstall(item) },
                        onOpen = {},
                        onCancel = { onCancel(item) },
                        compact = true,
                    )
                    updateOptions(item, true)
                    }
                },
            )
        }

        // Everything the cross-source scan matched. Current entries are shown
        // with a check rather than hidden, so the scan visibly reports back.
        if (scanResults.isNotEmpty()) {
            item(key = "scanHeader") {
                Text(
                    text = "${xs.fromAllSources}  ·  ${scanResults.size}",
                    style = VyxelTextStyles.Overline,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                )
            }
            itemsIndexed(scanResults, key = { _, r -> "scanRow:" + r.item.id }) { index, row ->
                val item = row.item
                AppListRow(
                    item = item,
                    onClick = { onItemClick(item) },
                    modifier = Modifier.staggeredEntrance(index, key = "scan"),
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                        if (row.hasUpdate) {
                            InstallButton(
                                action = InstallAction.Update,
                                state = downloadStates[item.id] ?: DownloadState.Idle,
                                onInstall = { onInstall(item) },
                                onOpen = {},
                                onCancel = { onCancel(item) },
                                compact = true,
                            )
                        } else {
                            Icon(
                                Sym.CheckCircle,
                                contentDescription = xs.upToDate,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        updateOptions(item, row.hasUpdate)
                        }
                    },
                )
            }
        }

        // Installed-via-Vyxel list, so both shells describe the same device.
        if (sortedInstalled.isNotEmpty()) {
            item(key = "installedHeader") {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Read off the device, so there is nothing stale to prune.
                        Text(
                            text = "${s.installedTitle.uppercase()}  ·  ${sortedInstalled.size}",
                            style = VyxelTextStyles.Overline,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = xs.sortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SortChip(
                            label = xs.sortByRecent,
                            selected = installedSort ==
                                com.vythera.vyxelapps.expressive.data.InstalledSort.Recent,
                            onClick = {
                                onInstalledSort(
                                    com.vythera.vyxelapps.expressive.data.InstalledSort.Recent
                                )
                            },
                        )
                        SortChip(
                            label = xs.sortByName,
                            selected = installedSort ==
                                com.vythera.vyxelapps.expressive.data.InstalledSort.Name,
                            onClick = {
                                onInstalledSort(
                                    com.vythera.vyxelapps.expressive.data.InstalledSort.Name
                                )
                            },
                        )
                    }
                }
            }
            items(sortedInstalled, key = { "installed:" + it.id }) { item ->
                AppListRow(
                    item = item,
                    onClick = { onItemClick(item) },
                    modifier = Modifier.animateItem(),
                    trailing = {
                        Text(
                            text = s.uninstall,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(VyxelShapeTokens.Pill)
                                .clickable { onUninstall(item) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    },
                )
            }
        }

        if (nothingFound && sortedInstalled.isEmpty() && !scanning) {
            item(key = "empty") {
                Column {
                    EmptyState(
                        title = xs.allUpToDate,
                        subtitle = xs.allUpToDateDesc,
                        icon = Sym.CheckCircle,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .fillMaxWidth()
                            .glassSurface(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                VyxelShapeTokens.Pill,
                            )
                            .clickable(onClick = onScan)
                            .padding(vertical = 15.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = xs.scanAgain,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

/** Small selectable pill used by the installed list's sort row. */
@Composable
private fun SortChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) glassActionInk(MaterialTheme.colorScheme.onSecondaryContainer)
        else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier
            .clip(VyxelShapeTokens.Pill)
            .glassSurface(
                if (selected) glassActionFill(MaterialTheme.colorScheme.secondaryContainer)
                else MaterialTheme.colorScheme.surfaceContainerHigh, VyxelShapeTokens.Pill
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

