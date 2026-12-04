package com.vythera.vyxelapps.expressive.install

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Build
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.isChannelMismatch
import com.vythera.vyxelapps.isNotNewerVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    /**
     * Shipped in the system image and never updated since.
     *
     * An updated system app — Chrome, YouTube, Gmail on most phones — is left out of
     * this on purpose: the user got it from a store like anything else, and treating
     * it as part of the firmware hid it from the Installed list.
     */
    val isSystem: Boolean,
    /** When the package was last installed or updated, for "recent first" ordering. */
    val lastUpdated: Long = 0L,
    val installerPackage: String? = null,
)

/** An update available for something already on the device. */
data class UpdateCandidate(
    val installed: InstalledApp,
    val available: AppItem,
    /**
     * A backup entry rather than an update: an app the user had and no longer has.
     *
     * It is shown in the Updates list because that is where the catalogue matching
     * already lives, but it is the one kind of row that is allowed to name a package
     * that is not on the device — so the "drop anything uninstalled" sweep has to
     * know to leave it alone.
     */
    val restorable: Boolean = false,
)

/**
 * Reads the device's package list and matches it against the catalog.
 *
 * Only F-Droid-protocol sources are matched, because they're the only ones that
 * publish a real `versionCode` — comparing a git tag against an installed build
 * would produce false positives.
 */
class InstalledApps(private val context: Context) {

    suspend fun installed(): Map<String, InstalledApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val packages = runCatching { pm.getInstalledPackages(0) }
            // The full list is one binder transaction, and on a phone with a few
            // hundred apps it can overflow the transaction buffer and throw — which
            // used to come back as an empty map and an empty Installed tab. Every app
            // the user can open has a launcher entry, and those can be asked for one
            // package at a time.
            .getOrElse { launcherPackages() }
        packages.associate { info -> info.packageName to info.toInstalledApp() }
    }

    private fun launcherPackages(): List<PackageInfo> = runCatching {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .mapNotNull { pkg -> runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull() }
    }.getOrDefault(emptyList())

    suspend fun isInstalled(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getPackageInfo(packageName, 0)
                true
            }.getOrDefault(false)
        }
    }

    /** Catalog entries that are newer than what's installed. */
    suspend fun findUpdates(catalog: List<AppItem>): List<UpdateCandidate> {
        val onDevice = installed()
        if (onDevice.isEmpty()) return emptyList()

        return catalog.asSequence()
            .filter { it.versionCode > 0 && it.downloadUrl != null }
            .mapNotNull { candidate ->
                val pkg = candidate.packageName ?: return@mapNotNull null
                val current = onDevice[pkg] ?: return@mapNotNull null
                if (current.isSystem) return@mapNotNull null
                if (candidate.isUpdateFor(current)) UpdateCandidate(current, candidate) else null
            }
            // The same package can appear in several repos; keep the highest version.
            .groupBy { it.installed.packageName }
            .map { (_, dupes) -> dupes.maxBy { it.available.versionCode } }
            .sortedBy { it.available.name.lowercase() }
    }

    private fun PackageInfo.toInstalledApp(): InstalledApp {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            longVersionCode
        } else {
            @Suppress("DEPRECATION")
            versionCode.toLong()
        }
        val flags = applicationInfo?.flags ?: 0
        val system = flags and ApplicationInfo.FLAG_SYSTEM != 0 &&
            flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0
        return InstalledApp(
            packageName = packageName,
            versionName = versionName.orEmpty(),
            versionCode = code,
            isSystem = system,
            lastUpdated = lastUpdateTime,
            installerPackage = installerOf(packageName),
        )
    }

    /**
     * The store that installed [packageName], or null when unknown.
     *
     * Needed to pick which source an installed app's page should offer a file from:
     * an update has to carry the same signature as the installed build, and which
     * store put the app there is the best available hint for which one does.
     */
    fun installerOf(packageName: String): String? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pm.getInstallSourceInfo(packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(packageName)
        }
    }.getOrNull()

    /** Launches an installed app, if it exposes a launcher activity. */
    fun launch(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}

/**
 * Whether this catalogue entry is a real update for [current].
 *
 * A bigger version code is necessary but not sufficient. The F-Droid build of an app
 * installed from Play carries the same release under a different numbering, so the
 * code alone reported 5.2.0 → 5.2.0 as an update: the version name has to agree.
 * And the release channel has to agree too — a mirror filing a beta build under the
 * stable package id would otherwise replace stable Chrome with Chrome Beta.
 */
fun AppItem.isUpdateFor(current: InstalledApp): Boolean =
    versionCode > current.versionCode &&
        !isNotNewerVersion(version, current.versionName) &&
        !isChannelMismatch(current.packageName, name, version, current.versionName)
