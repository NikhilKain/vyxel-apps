package com.vythera.vyxelapps

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Device check-in with the Vyxel admin panel (Cloudflare Worker, see `admin/`), ported
 * from Rivora. Reports a hashed device ID, model, OS, app version and foreground
 * session time, and learns whether this device — or the whole app — has been switched
 * off. Does nothing while `admin_endpoint` is empty.
 */
object AdminCheckIn {
    /** Non-null while the app is locked: the message and whether the cause is being offline. */
    data class Lock(val message: String, val offline: Boolean)

    var lock by mutableStateOf<Lock?>(null)
        private set

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    // Every saved check-in is several rows against D1's 100,000-a-day free allowance, shared by
    // the whole account; once a minute from every open phone used most of it. Five minutes
    // still shows who is using the app, and the closing check-in carries the exact duration.
    private const val HEARTBEAT_MS = 5 * 60_000L
    // Coming back within this long continues the visit. Every resume used to start a new
    // session, so a trip to the installer or a permission dialog counted as another visit:
    // three in four sessions lasted under a minute, and they wrote most of D1's rows.
    private const val SESSION_GAP_MS = 30 * 60_000L
    private var sessionId = ""
    /** Foreground time of the current session before the latest resume. */
    private var foregroundBefore = 0L
    private var resumedAt = 0L
    private var pausedAt = 0L
    private var foreground = false
    private val heartbeat = object : Runnable {
        override fun run() {
            if (foreground) { send("heartbeat"); handler.postDelayed(this, HEARTBEAT_MS) }
        }
    }

    private fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("vyxel_admin", Context.MODE_PRIVATE)
    private fun endpoint(c: Context) = c.getString(R.string.admin_endpoint).trim().trimEnd('/')
    private fun enabled(c: Context) = endpoint(c).startsWith("https://")

    /** Call from onCreate: a device that was switched off stays locked from the first frame, even offline. */
    fun start(context: Context) {
        val c = context.applicationContext
        appContext = c
        if (!enabled(c)) return
        val p = prefs(c)
        if (!p.contains("first_launch")) p.edit().putLong("first_launch", System.currentTimeMillis()).apply()
        if (p.getBoolean("disabled", false)) lock = Lock(p.getString("message", "").orEmpty(), false)
    }

    fun onResume() {
        foreground = true
        val now = SystemClock.elapsedRealtime()
        resumedAt = now
        if (sessionId.isEmpty() || now - pausedAt >= SESSION_GAP_MS) {
            sessionId = UUID.randomUUID().toString()
            foregroundBefore = 0L
            send("start")
        }
        handler.removeCallbacks(heartbeat)
        handler.postDelayed(heartbeat, HEARTBEAT_MS)
    }

    fun onPause() {
        foreground = false
        val now = SystemClock.elapsedRealtime()
        foregroundBefore += now - resumedAt
        pausedAt = now
        handler.removeCallbacks(heartbeat)
        send("pause")
    }

    fun retry() = send("heartbeat")

    /** First eight characters of the hashed ID, shown on the lock screen so an admin can find the row. */
    fun deviceCode(): String = appContext?.let(::deviceId)?.take(8)?.uppercase()?.ifEmpty { null } ?: "—"

    private fun installationId(c: Context): String {
        val p = prefs(c)
        return p.getString("installation_id", null) ?: UUID.randomUUID().toString().also {
            p.edit().putString("installation_id", it).commit()
        }
    }

    @SuppressLint("HardwareIds")
    internal fun deviceId(c: Context): String = runCatching {
        val raw = Settings.Secure.getString(c.contentResolver, Settings.Secure.ANDROID_ID) + ":" + c.packageName
        MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    private fun send(event: String) {
        val c = appContext ?: return
        if (!enabled(c) || sessionId.isEmpty()) return
        val session = sessionId
        // Time in the foreground only: a continued session leaves out the time it was away.
        val open = if (foreground) SystemClock.elapsedRealtime() - resumedAt else 0L
        val seconds = ((foregroundBefore + open) / 1000).coerceIn(0, 604_800)
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                val tv = (c.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
                val body = JSONObject()
                    .put("id", deviceId(c))
                    .put("installationId", installationId(c))
                    .put("sessionId", session)
                    .put("event", event)
                    .put("durationSeconds", seconds)
                    .put("manufacturer", Build.MANUFACTURER)
                    .put("model", Build.MODEL)
                    .put("os", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    .put("appVersion", BuildConfig.VERSION_NAME)
                    .put("kind", if (tv) "tv" else "phone")
                connection = (URL(endpoint(c) + "/api/checkin").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 10_000; doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
                if (connection.responseCode != 200) error("HTTP ${connection.responseCode}")
                val reply = JSONObject(connection.inputStream.bufferedReader().use { it.readText().take(65_536) })
                val disabled = reply.optString("status") == "disabled"
                val message = reply.optString("message", "")
                prefs(c).edit().putBoolean("disabled", disabled).putString("message", message)
                    .putLong("last_ok", System.currentTimeMillis())
                    .putInt("grace_hours", reply.optInt("graceHours", c.resources.getInteger(R.integer.admin_grace_hours))).apply()
                handler.post { lock = if (disabled) Lock(message, false) else null }
            } catch (_: Exception) {
                // A check-in outage is not a device revocation. Preserve only an explicit disable.
                val p = prefs(c)
                handler.post {
                    lock = if (p.getBoolean("disabled", false)) Lock(p.getString("message", "").orEmpty(), false) else null
                }
            } finally {
                connection?.disconnect()
            }
        }
    }
}

/** Full-screen lock drawn over the store while the admin panel has this device switched off. */
@Composable
fun AdminLockScreen(lock: AdminCheckIn.Lock) {
    Surface(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) {},
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            Box(
                Modifier.size(88.dp).background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.extraLarge),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (lock.offline) Icons.Rounded.CloudOff else Icons.Rounded.Block, null,
                    Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
            }
            Text(
                if (lock.offline) "Can't reach Vyxel" else "Vyxel Apps isn't available on this device",
                style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
            )
            Text(
                lock.message.ifBlank {
                    if (lock.offline) "Connect to the internet to keep using Vyxel Apps."
                    else "This device has been disabled by the administrator."
                },
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Device code: ${AdminCheckIn.deviceCode()}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilledTonalButton(onClick = AdminCheckIn::retry) { Text("Try again") }
        }
    }
}
