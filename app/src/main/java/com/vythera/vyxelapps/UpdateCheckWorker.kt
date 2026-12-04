package com.vythera.vyxelapps

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import com.vythera.vyxelapps.updater.catalogSource
import com.vythera.vyxelapps.updater.AutomaticUpdates

class UpdateCheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val store = com.vythera.vyxelapps.expressive.data.SettingsStore(applicationContext)
        val scanPreference = store.settings.first().preferredUpdateSource
        val prefs=PreferencesManager(applicationContext)
        var results=emptyList<com.vythera.vyxelapps.updater.AppScanResult>()
        try {
            com.vythera.vyxelapps.updater.InstalledUpdateScanner.scan(applicationContext).collect {results=it}
        } catch(error: Exception) {
            if(error is kotlinx.coroutines.CancellationException) throw error
            return Result.retry()
        }
        // A preference changed while sources were answering: don't publish a stale winner.
        if (store.settings.first().preferredUpdateSource != scanPreference) return Result.retry()
        results = com.vythera.vyxelapps.updater.InstalledUpdateScanner.allowedNow(applicationContext, results)
        com.vythera.vyxelapps.updater.InstalledUpdateScanner.save(applicationContext,results)
        val history=prefs.loadInstallHistory().sortedByDescending {it.installedAt}.distinctBy {it.packageName}
        prefs.saveUpdates(results.filter {it.hasUpdate}.mapNotNull {result ->
            val entry=history.firstOrNull {it.packageName==result.packageName} ?: return@mapNotNull null
            UpdateInfo(entry.repoId,entry.repoName,result.currentVersion,result.newVersion,result.whatsNew,ownerLogin=entry.ownerLogin,
                sourceName=result.source.catalogSource()?.name,packageName=result.packageName)
        })
        val available=results.filter {it.hasUpdate}
        if(available.isNotEmpty()) showAppsUpdateNotification(available.map {it.appName to it.newVersion})
        TodayWidgetProvider.refreshAll(applicationContext)
        // ── Releases from followed apps, for the Activity tab ─────────────────
        refreshFollowedApps()

        // ── Check for a new Vyxel release itself ─────────────────────────────
        checkVyxelUpdate()

        if (store.settings.first().autoUpdateEnabled && available.isNotEmpty())
            AutomaticUpdates.apply(applicationContext, store, available, scanPreference)
        return Result.success()
    }

    /**
     * Brings the Activity feed up to date, and says so when something new arrived.
     *
     * The feed throttles itself and spends no GitHub quota on a release list that has
     * not changed, so running it on this schedule costs next to nothing.
     */
    private suspend fun refreshFollowedApps() {
        runCatching {
            val feed = com.vythera.vyxelapps.expressive.data.feed.ActivityFeed.get(applicationContext)
            if (feed.subscriptions.value.isEmpty()) return
            val store = com.vythera.vyxelapps.expressive.data.SettingsStore(applicationContext)
            val repository = com.vythera.vyxelapps.expressive.data.CatalogRepository(applicationContext, store)
            val added = feed.refresh(repository, force = false)
            if (added > 0) {
                val names = feed.entries.value.take(added).map { it.appName }.distinct()
                showFollowedNotification(added, names)
            }
        }
    }

    private fun showFollowedNotification(count: Int, names: List<String>) {
        val intent = Intent(applicationContext, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            applicationContext, 2, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val tr = com.vythera.vyxelapps.i18n.translatorFor(
            PreferencesManager(applicationContext).loadSettings().language
        )
        val notif = NotificationCompat.Builder(applicationContext, "vyxel_updates")
            .setSmallIcon(R.drawable.ic_stat_vyxel)
            .setContentTitle(String.format(tr("%d new releases from apps you follow"), count))
            .setContentText(names.take(4).joinToString(", "))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        val mgr = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(2026, notif)
    }

    private suspend fun checkVyxelUpdate() {
        val rawPrefs  = applicationContext.getSharedPreferences("vyxel_prefs", Context.MODE_PRIVATE)
        // Notify at most once per 24 hours
        val lastCheck = rawPrefs.getLong("last_self_update_notif", 0L)
        if (System.currentTimeMillis() - lastCheck < 24 * 60 * 60 * 1000L) return

        try {
            val release = RetrofitClient.service.getLatestRelease("NikhilKain", "vyxel-apps")
            val latest  = release.tag_name.trimStart('v', 'V')
            val current = BuildConfig.VERSION_NAME
            if (isNewerVersion(latest, current)) {
                showVyxelUpdateNotification(release.tag_name)
            }
            rawPrefs.edit().putLong("last_self_update_notif", System.currentTimeMillis()).apply()
        } catch (_: Exception) {}
    }

    private fun isNewerVersion(latest: String, current: String): Boolean =
        isVersionNewerThan(latest, current)

    private fun showAppsUpdateNotification(updates: List<Pair<String, String>>) {
        val intent = Intent(applicationContext, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            applicationContext, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = "${updates.size} app update${if (updates.size > 1) "s" else ""} available"
        val text  = updates.take(3).joinToString(", ") { "${it.first} → ${it.second}" }
        // Expanded view lists every app, one per line — a digest worth tapping
        val bigText = updates.joinToString("\n") { "• ${it.first}  ${it.second}" } +
            "\n\nOpen Vyxel and tap Update All."

        val notif = NotificationCompat.Builder(applicationContext, "vyxel_updates")
            .setSmallIcon(R.drawable.ic_stat_vyxel)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        val mgr = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(2024, notif)
    }

    private fun showVyxelUpdateNotification(latestVersion: String) {
        val intent = Intent(applicationContext, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            applicationContext, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(applicationContext, "vyxel_updates")
            .setSmallIcon(R.drawable.ic_stat_vyxel)
            .setContentTitle("Vyxel Apps update available")
            .setContentText("Version $latestVersion is ready — tap to open and update")
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("A new version of Vyxel Apps ($latestVersion) is available. Open the app to download and install it."))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        val mgr = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(2025, notif)
    }
}
