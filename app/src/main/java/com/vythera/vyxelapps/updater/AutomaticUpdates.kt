package com.vythera.vyxelapps.updater

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.vythera.vyxelapps.expressive.data.Settings
import com.vythera.vyxelapps.expressive.data.SettingsStore
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.toAppItem
import com.vythera.vyxelapps.expressive.install.ApkInstaller
import com.vythera.vyxelapps.expressive.install.FastDownloader
import com.vythera.vyxelapps.expressive.install.InstalledApps
import com.vythera.vyxelapps.expressive.install.InstallResultReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/** Runs on the same scheduled scan that supplies manual update offers. */
internal object AutomaticUpdates {
    suspend fun apply(
        context: Context,
        store: SettingsStore,
        offers: List<AppScanResult>,
        scanPreference: SourceId?,
    ) = withContext(Dispatchers.IO) {
        if (offers.isEmpty() || !store.settings.first().autoUpdateEnabled) return@withContext
        val installer = ApkInstaller(context)
        if (!installer.canRequestInstalls()) return@withContext

        val packages = InstalledApps(context)
        val network = context.getSystemService(ConnectivityManager::class.java)
        fun onWifi() = network.getNetworkCapabilities(network.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        for (offer in offers.distinctBy { it.packageName }) {
            val settings = store.settings.first()
            if (!settings.autoUpdateEnabled || (settings.autoUpdateWifiOnly && !onWifi())) break
            val pkg = offer.packageName
            // Vyxel's own releases are checked separately by the worker.
            if (pkg == context.packageName ||
                !settings.permitsAutomaticUpdate(offer, scanPreference, packages.installerOf(pkg)) ||
                installer.hasPendingUpdate(pkg)
            ) continue
            val item = offer.toAppItem()
            val url = item.downloadUrl ?: continue

            // Manual downloads have their own cache paths and may run at the same time.
            val file = File.createTempFile("vyxel-update-", ".apk", context.cacheDir)
            try {
                FastDownloader.download(url, file, item.sizeBytes) { _, _ ->
                    if (settings.autoUpdateWifiOnly && !onWifi()) throw WifiDisconnected()
                }
                installer.installAutomaticUpdate(file, pkg, item.displayName) { apkVersion ->
                    val current = store.settings.first()
                    installer.canRequestInstalls() &&
                        (!current.autoUpdateWifiOnly || onWifi()) &&
                        current.permitsAutomaticUpdate(offer, scanPreference, packages.installerOf(pkg), apkVersion)
                }
            } catch (_: WifiDisconnected) {
                break
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("VyxelAutoUpdate", "Could not stage $pkg (${error.javaClass.simpleName})")
            } finally {
                file.delete()
            }
        }
    }

    private class WifiDisconnected : CancellationException()
}

internal fun Settings.permitsAutomaticUpdate(
    offer: AppScanResult,
    scanPreference: SourceId?,
    installer: String?,
    downloadedVersion: String? = null,
): Boolean {
    val source = offer.source.catalogSource() ?: return false
    val policy = updatePolicy()
    return autoUpdateEnabled && offer.hasUpdate && offer.link != ScanLink.Empty &&
        offer.packageName !in autoUpdateExcludedPackages && preferredUpdateSource == scanPreference &&
        policy.allows(offer, installer) &&
        policy.allows(offer.packageName, source, downloadedVersion, installer)
}
