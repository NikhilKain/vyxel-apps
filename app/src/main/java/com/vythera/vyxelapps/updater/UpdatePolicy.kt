package com.vythera.vyxelapps.updater

import com.vythera.vyxelapps.expressive.data.Settings
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId

/** Package identity, rather than display name, makes exclusions work across stores. */
data class UpdatePolicy(
    val enabledSources: Set<SourceId> = SourceId.entries.toSet(),
    val excludedPackages: Set<String> = emptySet(),
    val skippedVersions: Set<String> = emptySet(),
    val excludePlayApps: Boolean = false,
    val sourceLocks: Map<String, SourceId> = emptyMap(),
    val preferredSource: SourceId? = null,
) {
    fun allowsPackage(packageName: String, installer: String? = null): Boolean =
        packageName !in excludedPackages && !(excludePlayApps && installer in PLAY_INSTALLERS)

    fun allows(packageName: String?, source: SourceId, version: String?, installer: String? = null): Boolean {
        if (source !in enabledSources) return false
        if (packageName.isNullOrBlank()) return false
        return allowsPackage(packageName, installer) &&
            (sourceLocks[packageName]?.let { it == source } != false) &&
            (version.isNullOrBlank() || skippedVersionKey(packageName, version) !in skippedVersions)
    }

    /** Uninstalled tracked repositories may not have a package identifier yet. */
    fun allowsRelease(packageName: String?, source: SourceId, version: String?): Boolean =
        if (packageName.isNullOrBlank()) source in enabledSources
        else allows(packageName,source,version)

    fun allows(result: AppScanResult, installer: String? = null): Boolean {
        val source = result.source.catalogSource() ?: return false
        // A repository the reader added and tracked an app from is not switched off
        // along with the built-in developer repos.
        val policy = if (result.source == CustomRepoUpdaterSource) copy(enabledSources = enabledSources + source) else this
        return policy.allows(result.packageName, source, result.newVersion, installer)
    }

    fun allows(item: AppItem, installer: String? = null): Boolean =
        allows(item.packageName, item.source, item.version, installer)

    companion object {
        val PLAY_INSTALLERS = setOf("com.android.vending", "com.google.android.feedback")
    }
}

fun Settings.updatePolicy() = UpdatePolicy(enabledSources, excludedUpdatePackages, skippedUpdateVersions,
    excludePlayUpdates, sourceLocks, preferredUpdateSource)

/** Only an optional numeric v-prefix is interchangeable; release channels stay distinct. */
fun skippedVersionKey(packageName: String, version: String): String {
    val value = version.trim().let { if (it.length > 1 && it[0] in "vV" && it[1].isDigit()) it.drop(1) else it }
    return "$packageName\n$value"
}

fun parseSkippedVersion(key: String): Pair<String, String>? {
    val parts = key.split('\n')
    return if (parts.size == 2 && parts.all { it.isNotBlank() }) parts[0] to parts[1] else null
}

fun UpdaterSource.catalogSource(): SourceId? = when (this) {
    FdroidUpdaterSource -> SourceId.FDroid
    IzzyUpdaterSource -> SourceId.IzzyOnDroid
    GitHubUpdaterSource -> SourceId.GitHub
    GitLabUpdaterSource -> SourceId.GitLab
    AptoideUpdaterSource -> SourceId.Aptoide
    ApkPureUpdaterSource -> SourceId.ApkPure
    CustomRepoUpdaterSource -> SourceId.Repos
    else -> null
}

/** Select the newest eligible source first; skipping it must not surface an older mirror. */
internal fun selectScanResults(results: List<AppScanResult>, policy: UpdatePolicy): List<AppScanResult> = results
    .filter { result ->
        val source = result.source.catalogSource()
        (source in policy.enabledSources || result.source == CustomRepoUpdaterSource) && policy.allowsPackage(result.packageName) &&
            (policy.sourceLocks[result.packageName]?.let { it == source } != false)
    }
    .groupBy { it.packageName }.values.map { entries ->
        // An explicit per-package lock already filtered the pool. A global preference
        // wins when present, otherwise another enabled store may provide the match.
        val preferred = entries.filter { it.source.catalogSource() == policy.preferredSource }
        val candidates = preferred.ifEmpty { entries }
        candidates.maxWithOrNull(Comparator { a, b ->
            when {
                a.hasUpdate && !b.hasUpdate -> 1
                !a.hasUpdate && b.hasUpdate -> -1
                isVersionNewer(filterVersionTag(a.newVersion), filterVersionTag(b.newVersion)) -> 1
                isVersionNewer(filterVersionTag(b.newVersion), filterVersionTag(a.newVersion)) -> -1
                else -> 0
            }
        }) ?: entries.first()
    }.filter { policy.allows(it) }
