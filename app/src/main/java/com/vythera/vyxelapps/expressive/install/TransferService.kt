package com.vythera.vyxelapps.expressive.install

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Keeps Vyxel's downloads and installs alive while it is off screen.
 *
 * Android cuts an app's network about ten seconds after it leaves the screen unless
 * it runs a foreground service. Android's own install prompt takes the screen, so
 * during "Update all" the first prompt put Vyxel in the background, and every download
 * still in progress died with a network error. A few apps updated and the rest did
 * not. Leaving the app mid-download did the same.
 *
 * Runs only while something is transferring or waiting to install, and shows a quiet
 * notification for that time, as Android requires.
 */
class TransferService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val count = intent?.getIntExtra(EXTRA_COUNT, 1) ?: 1
        val started = runCatching {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification(count),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        }.isSuccess
        if (!started) stopSelf()
        return START_NOT_STICKY
    }

    /** Android 15+ limits data-sync services per day; when the limit hits, step aside cleanly. */
    override fun onTimeout(startId: Int, fgsType: Int) = stop()

    private fun stop() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(count: Int): android.app.Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager?.getNotificationChannel(CHANNEL) == null) {
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL, "Downloads in progress", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Shown while Vyxel downloads or installs apps"; setShowBadge(false) }
            )
        }
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val tr = com.vythera.vyxelapps.i18n.translatorFor(
            com.vythera.vyxelapps.PreferencesManager(this).loadSettings().language)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(com.vythera.vyxelapps.R.drawable.ic_stat_vyxel)
            .setContentTitle(tr(if (count > 1) "Updating apps" else "Updating an app"))
            .setContentText(tr("Vyxel keeps downloading while you're away."))
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(0, 0, true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL = "vyxel_transfers"
        private const val NOTIFICATION_ID = 2032
        private const val EXTRA_COUNT = "count"

        @Volatile private var running = false

        /**
         * Starts or stops the service to match [active], the number of transfers
         * in flight. Starting can be refused when the app is already in the
         * background; the transfer then runs as it did before rather than failing.
         */
        fun sync(context: Context, active: Int) {
            val app = context.applicationContext
            if (active > 0) {
                val intent = Intent(app, TransferService::class.java).putExtra(EXTRA_COUNT, active)
                running = runCatching { ContextCompat.startForegroundService(app, intent) }.isSuccess || running
            } else if (running) {
                running = false
                // stopService rather than a stop intent: starting a service is refused
                // from the background, stopping one never is.
                runCatching { app.stopService(Intent(app, TransferService::class.java)) }
            }
        }
    }
}
