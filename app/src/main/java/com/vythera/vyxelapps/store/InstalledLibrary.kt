package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.InstallHistoryEntry
import com.vythera.vyxelapps.expressive.install.InstalledApp

/** Successful install records also cover Shizuku/root, whose Android installer may differ. */
internal fun vyxelInstalledPackages(history: List<InstallHistoryEntry>, installed: Map<String, InstalledApp>,
    applicationId: String): Set<String> =
    (history.asSequence().map { it.packageName }.filter { it.isNotBlank() && it in installed } +
        installed.values.asSequence().filter { it.installerPackage == applicationId }.map { it.packageName }).toSet()
