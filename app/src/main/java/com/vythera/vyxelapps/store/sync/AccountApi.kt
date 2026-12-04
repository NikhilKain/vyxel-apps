package com.vythera.vyxelapps.store.sync

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.vythera.vyxelapps.R
import com.vythera.vyxelapps.store.LocalProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.contentOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Endpoint and Web client ID from res/values/account.xml; the feature is off while either is blank. */
class AccountConfig(context: Context) {
    val endpoint: String = context.getString(R.string.account_endpoint).trim().trimEnd('/')
    val webClientId: String = context.getString(R.string.google_web_client_id).trim()
    val enabled: Boolean get() = endpoint.startsWith("https://") && webClientId.isNotEmpty()
}

/** Why a call to the account service failed, phrased for a snackbar. */
sealed class AccountFailure(message: String) : Exception(message) {
    class Offline : AccountFailure("You're offline. Your data will sync when you're back online.")
    class Expired : AccountFailure("Your session expired. Sign in again to keep syncing.")
    class Conflict(val version: Int) : AccountFailure("Your account changed on another phone.")
    class NoBackup : AccountFailure("There's no backup in your account yet.")
    class Server(code: Int) : AccountFailure("Vyxel's account service isn't available right now ($code). Try again later.")
    class Rejected : AccountFailure("Google sign-in couldn't be verified. Try again.")
}

class AccountApi(private val endpoint: String) {
    data class Session(val token: String, val expiresAt: Long, val email: String, val name: String, val picture: String)
    data class RemoteBackup(val version: Int, val updatedAt: Long, val payload: SyncPayload)

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun signIn(idToken: String): Session {
        val body = call("POST", "/v1/auth/google", null, buildJsonObject { put("idToken", idToken) }.toString())
        val o = json.parseToJsonElement(body).jsonObject
        return Session(o.str("token"), o["expiresAt"]?.jsonPrimitive?.long ?: 0L, o.str("email"), o.str("name"), o.str("picture"))
    }

    suspend fun getBackup(token: String): RemoteBackup? = try {
        val o = json.parseToJsonElement(call("GET", "/v1/backup", token, null)).jsonObject
        RemoteBackup(o["version"]!!.jsonPrimitive.int, o["updatedAt"]!!.jsonPrimitive.long, SyncCodec.fromElement(o["payload"]!!))
    } catch (_: AccountFailure.NoBackup) { null }

    /** Returns the new version and its server time. Throws [AccountFailure.Conflict] if [baseVersion] is stale. */
    suspend fun putBackup(token: String, baseVersion: Int, payload: SyncPayload): Pair<Int, Long> {
        val body = buildJsonObject {
            put("baseVersion", baseVersion)
            put("payload", SyncCodec.toElement(payload))
        }.toString()
        val o = json.parseToJsonElement(call("PUT", "/v1/backup", token, body)).jsonObject
        return o["version"]!!.jsonPrimitive.int to o["updatedAt"]!!.jsonPrimitive.long
    }

    suspend fun deleteAccount(token: String) { call("DELETE", "/v1/account", token, null) }

    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()

    /**
     * Retries a request that couldn't connect. Recent Android cuts an app's network while
     * it is in the background and restores it a few seconds after the app returns. Google's
     * account picker puts Vyxel in the background, so the sign-in that follows it started
     * before the network was back and failed as "offline" every time.
     */
    private suspend fun call(method: String, path: String, token: String?, body: String?): String {
        var attempt = 0
        while (true) {
            try { return callOnce(method, path, token, body) }
            catch (offline: AccountFailure.Offline) {
                if (++attempt >= 4) throw offline
                kotlinx.coroutines.delay(1_500L * attempt)
            }
        }
    }

    private suspend fun callOnce(method: String, path: String, token: String?, body: String?): String = withContext(Dispatchers.IO) {
        val connection = try { URL(endpoint + path).openConnection() as HttpURLConnection } catch (e: IOException) { throw AccountFailure.Offline() }
        try {
            connection.requestMethod = method
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            when {
                code in 200..299 -> text
                code == 401 && path == "/v1/auth/google" -> throw AccountFailure.Rejected()
                code == 401 -> throw AccountFailure.Expired()
                code == 404 && path == "/v1/backup" -> throw AccountFailure.NoBackup()
                code == 409 -> throw AccountFailure.Conflict(
                    runCatching { json.parseToJsonElement(text).jsonObject["version"]!!.jsonPrimitive.int }.getOrDefault(-1))
                else -> throw AccountFailure.Server(code)
            }
        } catch (e: AccountFailure) { throw e }
        catch (e: IOException) { throw AccountFailure.Offline() }
        finally { connection.disconnect() }
    }
}

/** The signed-in Google account as the app keeps it. Never holds a password or the Google ID token. */
@Serializable
data class CloudAccount(
    val token: String,
    val expiresAt: Long,
    val email: String,
    val picture: String = "",
    val profile: LocalProfile,
)

/**
 * Session, profile and sync bookkeeping, in the Keystore-encrypted store that is already
 * excluded from Android backup.
 */
class CloudStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val prefs by lazy {
        val app = context.applicationContext
        val master = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(app, "vyxel_secure", master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }

    fun account(): CloudAccount? = prefs.getString("cloud_account", null)?.let { runCatching { json.decodeFromString<CloudAccount>(it) }.getOrNull() }
    fun saveAccount(account: CloudAccount?) = check(prefs.edit().apply {
        if (account == null) remove("cloud_account") else putString("cloud_account", json.encodeToString(CloudAccount.serializer(), account))
    }.commit()) { "Couldn't save your account on this phone." }

    /** What was last uploaded (or restored), used to stamp section times and to skip no-op uploads. */
    fun snapshot(): SyncPayload? = prefs.getString("cloud_snapshot", null)?.let { runCatching { SyncCodec.decode(it) }.getOrNull() }
    var version: Int
        get() = prefs.getInt("cloud_version", 0)
        set(value) { prefs.edit().putInt("cloud_version", value).apply() }
    var lastBackup: Long
        get() = prefs.getLong("cloud_last_backup", 0L)
        set(value) { prefs.edit().putLong("cloud_last_backup", value).apply() }

    fun saveSnapshot(payload: SyncPayload?, version: Int, at: Long) {
        prefs.edit().apply {
            if (payload == null) remove("cloud_snapshot") else putString("cloud_snapshot", SyncCodec.encodeCloud(payload))
            putInt("cloud_version", version)
            putLong("cloud_last_backup", at)
        }.apply()
    }

    fun clear() { prefs.edit().remove("cloud_account").remove("cloud_snapshot").remove("cloud_version").remove("cloud_last_backup").commit() }
}
