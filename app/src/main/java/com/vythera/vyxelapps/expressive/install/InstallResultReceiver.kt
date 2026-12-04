package com.vythera.vyxelapps.expressive.install

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.app.NotificationCompat
import com.vythera.vyxelapps.PreferencesManager
import com.vythera.vyxelapps.R
import com.vythera.vyxelapps.i18n.translatorFor
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Outcome of a PackageInstaller session, forwarded to the UI. */
sealed interface InstallOutcome {
    val appId: String
    data class Success(override val appId: String) : InstallOutcome
    data class Failure(override val appId: String, val message: String) : InstallOutcome
}

/**
 * Receives PackageInstaller session callbacks.
 *
 * The first callback is normally [PackageInstaller.STATUS_PENDING_USER_ACTION],
 * which carries the system confirmation dialog that the app must launch itself.
 */
class InstallResultReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_INSTALL_RESULT = "com.vythera.vyxelapps.expressive.INSTALL_RESULT"
        const val EXTRA_APP_ID = "app_id"
        internal const val EXTRA_AUTO_PACKAGE = "auto_package"
        internal const val EXTRA_AUTO_LABEL = "auto_label"
        internal const val EXTRA_AUTO_SESSION = "auto_session"
        private const val ACTION_DISMISS_AUTO_UPDATE = "com.vythera.vyxelapps.DISMISS_AUTO_UPDATE"
        private const val AUTO_UPDATE_NOTIFICATION = 2027
        private const val UPDATES_CHANNEL = "vyxel_updates"

        private val _outcomes = MutableSharedFlow<InstallOutcome>(extraBufferCapacity = 8)
        val outcomes: SharedFlow<InstallOutcome> = _outcomes

        fun emit(outcome: InstallOutcome) { _outcomes.tryEmit(outcome) }

        private const val APPROVAL_NOTIFICATION = 2029

        /**
         * Android prompts still waiting to be shown, by app id.
         *
         * Android only lets an app open the prompt while it is on screen. When an
         * install reaches that point with Vyxel in the background, the prompt is kept
         * here, offered as a notification, and opened when Vyxel comes back.
         */
        private val waiting = java.util.concurrent.ConcurrentHashMap<String, Intent>()
        private val names = java.util.concurrent.ConcurrentHashMap<String, String>()

        /** The name to show if this install's prompt has to wait for a notification tap. */
        fun nameInstall(appId: String, name: String) { names[appId] = name }

        @Volatile private var onScreen = false

        /** Vyxel came to the front: open the oldest prompt that couldn't be shown earlier. */
        fun onAppResumed(context: Context) {
            onScreen = true
            val appId = waiting.keys.firstOrNull() ?: return
            val confirm = waiting.remove(appId) ?: return
            context.getSystemService(NotificationManager::class.java)?.cancel(appId, APPROVAL_NOTIFICATION)
            runCatching { context.startActivity(confirm) }
        }

        /** Vyxel left the front, so a new prompt must wait for it to come back. */
        fun onAppPaused() { onScreen = false }

        /** Drops a prompt that is no longer wanted. */
        fun forget(context: Context, appId: String) {
            waiting.remove(appId)
            names.remove(appId)
            context.getSystemService(NotificationManager::class.java)?.cancel(appId, APPROVAL_NOTIFICATION)
        }

        private fun offerApproval(context: Context, appId: String, confirm: Intent) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (!manager.areNotificationsEnabled()) return
            val tr = translatorFor(PreferencesManager(context).loadSettings().language)
            val label = names[appId] ?: appId.substringAfterLast(':').substringAfterLast('/')
            // Opens Vyxel rather than the prompt itself: Vyxel shows the prompt once it is
            // back, and keeping one path means a prompt is never opened twice.
            val approve = PendingIntent.getActivity(context, appId.hashCode(),
                Intent(context, com.vythera.vyxelapps.MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(context, UPDATES_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_vyxel)
                .setContentTitle(tr("Ready to install"))
                .setContentText(tr("Tap to approve {app} in Android.").replace("{app}", label))
                .setContentIntent(approve)
                .setAutoCancel(true)
                .build()
            runCatching { manager.notify(appId, APPROVAL_NOTIFICATION, notification) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val autoPackage = intent.getStringExtra(EXTRA_AUTO_PACKAGE)
        if (autoPackage != null) {
            receiveAutomaticUpdate(context, intent, autoPackage)
            return
        }
        val appId = intent.getStringExtra(EXTRA_APP_ID).orEmpty()
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) forget(context, appId)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                // Android silently blocks the prompt when Vyxel isn't on screen, so it
                // waits for Vyxel to come back, with a notification to bring it there.
                val shown = onScreen && runCatching { context.startActivity(confirm) }.isSuccess
                if (!shown) {
                    waiting[appId] = confirm
                    offerApproval(context, appId, confirm)
                }
            }

            PackageInstaller.STATUS_SUCCESS -> emit(InstallOutcome.Success(appId))

            // Declining Android's prompt is a choice, not an error; the raw
            // "INSTALL_FAILED_ABORTED: User rejected permissions" read like one.
            PackageInstaller.STATUS_FAILURE_ABORTED -> emit(InstallOutcome.Failure(appId, "Install cancelled"))

            // The usual cause when reinstalling an app that came from another store.
            PackageInstaller.STATUS_FAILURE_CONFLICT -> emit(InstallOutcome.Failure(appId,
                "Signed by a different developer than the installed copy. Uninstall it first to switch sources."))

            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?: "Install failed"
                emit(InstallOutcome.Failure(appId, message))
            }
        }
    }

    private fun receiveAutomaticUpdate(context: Context, intent: Intent, packageName: String) {
        val sessionId = intent.getIntExtra(EXTRA_AUTO_SESSION, -1)
        if (sessionId < 0) return
        val manager = context.getSystemService(NotificationManager::class.java)
        fun abandon() = runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }

        if (intent.action == ACTION_DISMISS_AUTO_UPDATE) {
            abandon()
            return
        }
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            manager.cancel(packageName, AUTO_UPDATE_NOTIFICATION)
            return
        }

        @Suppress("DEPRECATION")
        val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        if (confirm == null || !manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(UPDATES_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        ) {
            abandon()
            return
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val approve = PendingIntent.getActivity(context, sessionId, confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
        val dismiss = PendingIntent.getBroadcast(context, sessionId,
            Intent(context, InstallResultReceiver::class.java).apply {
                action = ACTION_DISMISS_AUTO_UPDATE
                putExtra(EXTRA_AUTO_PACKAGE, packageName)
                putExtra(EXTRA_AUTO_SESSION, sessionId)
            }, flags)
        val tr = translatorFor(PreferencesManager(context).loadSettings().language)
        val label = intent.getStringExtra(EXTRA_AUTO_LABEL) ?: packageName
        val notification = NotificationCompat.Builder(context, UPDATES_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_vyxel)
            .setContentTitle(tr("Update ready for {app}").replace("{app}", label))
            .setContentText(tr("Tap to approve this update in Android."))
            .setContentIntent(approve)
            .setDeleteIntent(dismiss)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(packageName, AUTO_UPDATE_NOTIFICATION, notification) }
            .onFailure { abandon() }
    }
}
