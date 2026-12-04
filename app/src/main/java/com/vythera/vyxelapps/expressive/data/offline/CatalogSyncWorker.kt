package com.vythera.vyxelapps.expressive.data.offline

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vythera.vyxelapps.expressive.data.CatalogRepository
import com.vythera.vyxelapps.expressive.data.SettingsStore
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * The daily refresh of the offline catalogue.
 *
 * Runs under the user's network rule — unmetered only by default — and only while
 * the battery and storage are not low, so it never competes with the person using
 * the phone. The sync itself skips anything still fresh and diffs what it does
 * fetch, so a day with no upstream changes writes almost nothing.
 */
class CatalogSyncWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val store = SettingsStore(applicationContext)
        val settings = store.settings.first()
        if (!settings.offlineCatalog) return Result.success()

        val enabled = settings.enabledSources.filter { id ->
            settings.showDesktopSources || !id.platform.isDesktop
        }.toSet()

        return runCatching {
            val repository = CatalogRepository(applicationContext, store)
            repository.updateToken(settings.githubToken)
            repository.syncOffline(enabled, force = false, limitMb = settings.offlineLimitMb)
        }.fold(
            onSuccess = { Result.success() },
            // One retry with backoff, then wait for tomorrow: a sync that fails twice
            // is a network or an upstream problem another attempt will not fix.
            onFailure = { if (runAttemptCount < 1) Result.retry() else Result.success() },
        )
    }

    companion object {
        private const val WORK = "vyxel_offline_catalog_sync"

        /** Schedules, reschedules or cancels the daily sync to match the settings. */
        fun schedule(context: Context, enabled: Boolean, wifiOnly: Boolean) {
            val work = WorkManager.getInstance(context)
            if (!enabled) {
                work.cancelUniqueWork(WORK)
                return
            }
            val request = PeriodicWorkRequestBuilder<CatalogSyncWorker>(24, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(
                            if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                        )
                        .setRequiresBatteryNotLow(true)
                        .setRequiresStorageNotLow(true)
                        .build()
                )
                .build()
            // UPDATE keeps the existing schedule's timing and swaps in new
            // constraints, so flipping the Wi-Fi rule does not restart the clock.
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
