package com.vythera.vyxelapps

import com.vythera.vyxelapps.expressive.install.InstalledApp
import com.vythera.vyxelapps.updater.AppScanResult

/** Compare saved offers to the current device, not the version recorded at scan time. */
internal fun currentReleaseUpdates(
    updates: List<UpdateInfo>,
    history: List<InstallHistoryEntry>,
    installed: Map<String, InstalledApp>,
): List<UpdateInfo> {
    val packages = history.filter { it.packageName.isNotBlank() }
        .groupBy { it.repoId }.mapValues { (_, entries) -> entries.maxBy { it.installedAt }.packageName }
    val retiredIds = history.groupBy { it.repoId }.values
        .map { entries -> entries.maxBy { it.installedAt } }
        .filter { isRemovedSource(it.source) }.map { it.repoId }.toSet()
    return updates.filter { update ->
        if (update.repoId in retiredIds) return@filter false
        // No package means no way to tell whether the app is still on the device, and
        // keeping those rows is what left updates for uninstalled apps on screen.
        // Records are given their package by AppViewModel.repairInstallHistory
        // wherever it can be recovered.
        val pkg = packages[update.repoId] ?: return@filter false
        val current = installed[pkg] ?: return@filter false
        !isNotNewerVersion(update.latestTag, current.versionName)
    }
}

internal fun currentScanResults(
    results: List<AppScanResult>,
    installed: Map<String, InstalledApp>,
): List<AppScanResult> = results.mapNotNull { result ->
    val current = installed[result.packageName] ?: return@mapNotNull null
    result.copy(
        currentVersion = current.versionName,
        hasUpdate = result.hasUpdate && !isNotNewerVersion(result.newVersion, current.versionName),
    )
}