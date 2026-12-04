package com.vythera.vyxelapps.expressive.install

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.vythera.vyxelapps.installer.ApkVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipException
import java.util.zip.ZipFile

/**
 * Installs a downloaded APK through [PackageInstaller].
 *
 * The session API is used rather than `ACTION_VIEW` on a content:// URI because it
 * reports a real result back to the app (via [InstallResultReceiver]) instead of
 * leaving the store guessing whether the user completed the system prompt.
 */
class ApkInstaller(private val context: Context) {

    private companion object {
        /**
         * Copy buffer for moving an APK into an install session.
         *
         * Kotlin's `copyTo` defaults to 8 KB, which is roughly eight thousand
         * round-trips through the session's stream for a 64 MB app — all of it after
         * the download has finished, so it lands as dead time on a progress bar that
         * already says 100%. A megabyte at a time makes that a few dozen.
         */
        const val COPY_BUFFER = 1024 * 1024
    }

    /**
     * Streams [apk] into a new install session and commits it. The system then shows
     * its own confirmation UI; the outcome arrives at [InstallResultReceiver].
     */
    /**
     * Installs silently through Shizuku when it is running and permitted.
     *
     * Classic has offered this since Shizuku support landed; Expressive went straight
     * to [PackageInstaller] and so always showed the system confirmation dialog, even
     * for users who had set Shizuku up precisely to avoid tapping through it on every
     * update. Falls through to the normal session install whenever Shizuku isn't
     * usable — not running, permission not granted, or the shell command failing —
     * so this can never make an install fail that would otherwise have worked.
     */
    private suspend fun installViaShizuku(apk: File): Boolean =
        withContext(Dispatchers.IO) {
            if (!com.vythera.vyxelapps.ShizukuInstaller.isAvailable()) return@withContext false
            if (!com.vythera.vyxelapps.ShizukuInstaller.hasPermission()) return@withContext false
            kotlin.coroutines.suspendCoroutine { cont ->
                var resumed = false
                com.vythera.vyxelapps.ShizukuInstaller.install(
                    context = context,
                    apkFile = apk,
                    onSuccess = { if (!resumed) { resumed = true; cont.resumeWith(Result.success(true)) } },
                    onFailure = { if (!resumed) { resumed = true; cont.resumeWith(Result.success(false)) } },
                )
            }
        }

    /**
     * Installs an app that arrived as a base APK plus its splits.
     *
     * Play delivers most modern apps this way, as separate downloads rather than as
     * one archive, so they reach the session installer here instead of through the
     * XAPK unpacking in [install]. A single file is handed to the ordinary path —
     * that keeps the Shizuku route available for the common case, which the bundle
     * session cannot use.
     */
    suspend fun installAll(apks: List<File>, appId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            when {
                apks.isEmpty() -> Result.failure(IllegalArgumentException("Nothing to install"))
                apks.size == 1 -> install(apks.first(), appId)
                else -> runCatching { installBundle(apks, appId); Unit }
            }
        }

    suspend fun install(apk: File, appId: String): Result<Unit> = withContext(Dispatchers.IO) {
        // An XAPK is a zip of split APKs, not an APK.
        //
        // Most large Play-store apps ship this way now — a base APK plus per-ABI and
        // per-density splits. Handing the zip to PackageInstaller fails with a parse
        // error that reads like a corrupt download, so bundles take a session that
        // writes every split instead. Detected by content rather than by file name,
        // because mirrors are inconsistent about the extension.
        val bundleEntries = try {
            inspectPackageArchive(apk)
        } catch (error: java.io.IOException) {
            return@withContext Result.failure(error)
        }
        if (bundleEntries.isNotEmpty()) {
            return@withContext runCatching { withPackageFiles(apk, bundleEntries) { installBundle(it, appId) } }
        }

        if (installViaShizuku(apk)) {
            // Report the same outcome the session API would have broadcast.
            //
            // The Shizuku path returns straight from `pm install` and never creates a
            // PackageInstaller session, so nothing was ever delivered to
            // [InstallResultReceiver]. Everything downstream keys off that flow: the
            // button stayed on "Installing" forever, the installed-app list was never
            // re-read, and no install history was written. Silent installs looked like
            // hung ones for anyone who had set Shizuku up.
            InstallResultReceiver.emit(InstallOutcome.Success(appId))
            return@withContext Result.success(Unit)
        }
        runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                setSize(apk.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_UNSPECIFIED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setInstallReason(android.content.pm.PackageManager.INSTALL_REASON_USER)
                }
            }

            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("vyxel", 0, apk.length()).use { output ->
                    apk.inputStream().use { input -> input.copyTo(output, COPY_BUFFER) }
                    session.fsync(output)
                }

                val intent = Intent(context, InstallResultReceiver::class.java).apply {
                    action = InstallResultReceiver.ACTION_INSTALL_RESULT
                    putExtra(InstallResultReceiver.EXTRA_APP_ID, appId)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_MUTABLE
                    } else 0

                val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                session.commit(pending.intentSender)
            }
        }
    }

    private suspend fun withPackageFiles(
        apk: File,
        entries: List<String>,
        use: suspend (List<File>) -> Unit,
    ) {
        if (entries.isEmpty()) return use(listOf(apk))
        val splits = mutableListOf<File>()
        try {
            ZipFile(apk).use { zip ->
                for (name in entries) {
                    currentCoroutineContext().ensureActive()
                    val target = File.createTempFile("vyxel-split-", ".apk", context.cacheDir)
                    splits.add(target)
                    zip.getInputStream(zip.getEntry(name)).use { input ->
                        target.outputStream().use { output -> input.copyTo(output, COPY_BUFFER) }
                    }
                    if (inspectPackageArchive(target).isNotEmpty()) throw ZipException("Invalid APK inside the app bundle")
                }
            }
            use(splits)
        } finally {
            splits.forEach { it.delete() }
        }
    }

    internal fun hasPendingUpdate(packageName: String): Boolean =
        context.packageManager.packageInstaller.mySessions.any { it.appPackageName == packageName }

    /** Recheck the installed APK and current preferences after Android has the staged files. */
    internal suspend fun installAutomaticUpdate(
        apk: File,
        packageName: String,
        appName: String,
        stillAllowed: suspend (version: String?) -> Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        var submitted = false
        withPackageFiles(apk, inspectPackageArchive(apk)) { apks ->
            val base = apks.firstOrNull { ApkVerifier.newerSignedArchive(context, it, packageName) != null }
                ?: return@withPackageFiles
            val beforeCommit: suspend () -> Boolean = {
                ApkVerifier.newerSignedArchive(context, base, packageName)?.let { stillAllowed(it.versionName) } == true
            }
            if (!beforeCommit() || hasPendingUpdate(packageName)) return@withPackageFiles
            submitted = installBundle(apks, "auto:$packageName", AutomaticInstall(packageName, appName, beforeCommit))
        }
        submitted
    }

    private data class AutomaticInstall(
        val packageName: String,
        val appName: String,
        val beforeCommit: suspend () -> Boolean,
    )

    /**
     * Installs a set of split APKs as one app, through a single session.
     *
     * Every split has to be written into the *same* session and committed together —
     * that is what makes the package manager treat them as one app rather than
     * rejecting each for being incomplete. Shizuku is skipped for bundles: its
     * `pm install -S` path takes exactly one APK, and the multi-stage
     * create/write/commit dance is not worth carrying a second implementation of.
     */
    private suspend fun installBundle(
        splits: List<File>,
        appId: String,
        automatic: AutomaticInstall? = null,
    ): Boolean {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL
        ).apply {
            setSize(splits.sumOf { it.length() })
            automatic?.let { setAppPackageName(it.packageName) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(if (automatic == null) PackageInstaller.SessionParams.USER_ACTION_UNSPECIFIED
                    else PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setInstallReason(android.content.pm.PackageManager.INSTALL_REASON_USER)
            }
        }

        val sessionId = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(sessionId).use { session ->
                splits.forEachIndexed { index, split ->
                    currentCoroutineContext().ensureActive()
                    session.openWrite("split$index.apk", 0, split.length()).use { output ->
                        split.inputStream().use { input -> input.copyTo(output, COPY_BUFFER) }
                        session.fsync(output)
                    }
                }
                val intent = Intent(context, InstallResultReceiver::class.java).apply {
                    action = InstallResultReceiver.ACTION_INSTALL_RESULT
                    putExtra(InstallResultReceiver.EXTRA_APP_ID, appId)
                    automatic?.let {
                        putExtra(InstallResultReceiver.EXTRA_AUTO_PACKAGE, it.packageName)
                        putExtra(InstallResultReceiver.EXTRA_AUTO_LABEL, it.appName)
                        putExtra(InstallResultReceiver.EXTRA_AUTO_SESSION, sessionId)
                    }
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                if (automatic != null && !automatic.beforeCommit()) return false
                currentCoroutineContext().ensureActive()
                session.commit(pending.intentSender)
                committed = true
            }
        } finally {
            if (!committed) runCatching { installer.abandonSession(sessionId) }
        }
        return true
    }

    /**
     * Removes an installed package.
     *
     * Tries Shizuku first so users who set it up get the same no-dialog experience
     * they get on install, and falls back to the system uninstaller otherwise. Returns
     * true only when the package is actually gone; a false return means the system
     * prompt was launched and the caller should watch the package list instead of
     * assuming success.
     */
    suspend fun uninstall(packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (com.vythera.vyxelapps.ShizukuInstaller.isAvailable() &&
            com.vythera.vyxelapps.ShizukuInstaller.hasPermission()
        ) {
            val removed = kotlin.coroutines.suspendCoroutine { cont ->
                var resumed = false
                com.vythera.vyxelapps.ShizukuInstaller.uninstall(
                    packageName = packageName,
                    onSuccess = { if (!resumed) { resumed = true; cont.resumeWith(Result.success(true)) } },
                    onFailure = { if (!resumed) { resumed = true; cont.resumeWith(Result.success(false)) } },
                )
            }
            if (removed) return@withContext true
        }

        runCatching {
            val intent = Intent(Intent.ACTION_DELETE)
                .setData(android.net.Uri.parse("package:$packageName"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
        false
    }

    /** True when the user has granted "install unknown apps" to this app. */
    fun canRequestInstalls(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true

    /** Intent that takes the user to the permission screen for this app. */
    fun unknownSourcesIntent(): Intent =
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(android.net.Uri.parse("package:${context.packageName}"))
}
