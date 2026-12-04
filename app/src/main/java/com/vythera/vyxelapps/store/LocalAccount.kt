package com.vythera.vyxelapps.store

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Local authentication boundary. Replace this repository when remote auth is connected. */
interface AccountRepository {
    suspend fun restore(): LocalProfile?
    suspend fun register(name: String, email: String, password: String): LocalProfile
    suspend fun signIn(email: String, password: String): LocalProfile
    suspend fun save(profile: LocalProfile)
    suspend fun signOut()
}

@Serializable
data class LocalProfile(
    val email: String,
    val name: String,
    val theme: String = "material",
    val dark: Boolean = false,
    val hue: Int = 290,
    val onboarded: Boolean = false,
    val interests: Set<String> = emptySet(),
) {
    val initials: String get() = name.trim().split(Regex("\\s+")).take(2)
        .joinToString("") { it.take(1).uppercase(Locale.ROOT) }
}

@Serializable
private data class Credential(val salt: String, val hash: String, val profile: LocalProfile)

object LocalPasswords {
    fun normalize(email: String) = email.trim().lowercase(Locale.ROOT)
    fun validate(name: String, email: String, password: String) {
        require(name.trim().length in 2..80) { "Enter your name (2–80 characters)." }
        require(email.length <= 254 && Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(normalize(email))) {
            "Enter a valid email address."
        }
        require(password.length in 8..128) { "Use a password with 8–128 characters." }
    }
    fun salt(): String = Base64.getEncoder().encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) })
    fun hash(password: String, salt: String): String {
        val spec = PBEKeySpec(password.toCharArray(), Base64.getDecoder().decode(salt), 210_000, 256)
        return try { Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded) }
        finally { spec.clearPassword() }
    }
    fun matches(password: String, salt: String, expected: String): Boolean =
        MessageDigest.isEqual(Base64.getDecoder().decode(hash(password, salt)), Base64.getDecoder().decode(expected))
}

/** All keys/values encrypted with an Android Keystore-backed key. Never stores a raw password. */
class DeviceAccountRepository(context: Context) : AccountRepository {
    private val app = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }
    private val prefs by lazy {
        val key = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(app, "vyxel_local_accounts", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }
    private fun read(email: String): Credential? = prefs.getString("account:$email", null)?.let { json.decodeFromString<Credential>(it) }
    override suspend fun restore(): LocalProfile? = withContext(Dispatchers.IO) {
        prefs.getString("session", null)?.let { read(it)?.profile }
    }
    override suspend fun register(name: String, email: String, password: String): LocalProfile = withContext(Dispatchers.IO) {
        LocalPasswords.validate(name, email, password)
        val normalized = LocalPasswords.normalize(email)
        require(read(normalized) == null) { "An account with this email already exists on this device. Sign in instead." }
        val profile = LocalProfile(normalized, name.trim())
        val salt = LocalPasswords.salt()
        val credential = Credential(salt, LocalPasswords.hash(password, salt), profile)
        check(prefs.edit().putString("account:$normalized", json.encodeToString(credential)).putString("session", normalized).commit()) {
            "Couldn't save your account. Please try again."
        }
        profile
    }
    override suspend fun signIn(email: String, password: String): LocalProfile = withContext(Dispatchers.IO) {
        require(password.length in 1..128) { "Enter your password." }
        val account = read(LocalPasswords.normalize(email))
        require(account != null && LocalPasswords.matches(password, account.salt, account.hash)) {
            "Email or password is incorrect. Accounts are available only on the device where you created them."
        }
        check(prefs.edit().putString("session", account.profile.email).commit()) { "Couldn't save your session." }
        account.profile
    }
    override suspend fun save(profile: LocalProfile) = withContext(Dispatchers.IO) {
        val account = checkNotNull(read(profile.email))
        check(prefs.edit().putString("account:${profile.email}", json.encodeToString(account.copy(profile = profile))).commit())
    }
    override suspend fun signOut() = withContext(Dispatchers.IO) {
        check(prefs.edit().remove("session").commit()) { "Couldn't sign out. Please try again." }
    }

    /** Whether any email/password accounts exist on this phone (they can still sign in until linked). */
    suspend fun hasPasswordAccounts(): Boolean = withContext(Dispatchers.IO) {
        prefs.all.keys.any { it.startsWith("account:") && it != "account:$GUEST" }
    }

    /**
     * "Continue without an account": a profile that lives only on this phone, with no
     * password at all. The stored hash is of random bytes nobody knows, so it can only
     * be resumed from this session, never signed into.
     */
    suspend fun continueOnDevice(): LocalProfile = withContext(Dispatchers.IO) {
        val existing = read(GUEST)
        val profile = existing?.profile ?: LocalProfile(GUEST, "You")
        if (existing == null) {
            val salt = LocalPasswords.salt()
            val credential = Credential(salt, LocalPasswords.hash(LocalPasswords.salt(), salt), profile)
            check(prefs.edit().putString("account:$GUEST", json.encodeToString(credential)).commit()) { "Couldn't set up this phone." }
        }
        check(prefs.edit().putString("session", GUEST).commit()) { "Couldn't save your session." }
        profile
    }

    companion object { const val GUEST = "on-this-device@vyxel.local" }
}

/** The Google side of an account, as the screens show it. */
data class CloudStatus(
    val email: String,
    val picture: String = "",
    val lastBackup: Long = 0L,
    val syncing: Boolean = false,
    /** The Vyxel session ran out; the profile asks to sign in again. */
    val expired: Boolean = false,
)

data class AccountState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val profile: LocalProfile? = null,
    val error: String? = null,
    /** Signed in with Google; null for device-only accounts. */
    val cloud: CloudStatus? = null,
    /** Google sign-in is configured in this build (account.xml). */
    val googleAvailable: Boolean = false,
    /** Email/password accounts exist on this phone. */
    val hasPasswordAccounts: Boolean = false,
    /** Both this phone and the account have data: the person chooses which wins. */
    val pendingRestore: com.vythera.vyxelapps.store.sync.AccountApi.RemoteBackup? = null,
    /** One-off confirmations ("Backed up"), shown as a snackbar. */
    val notice: String? = null,
)

/** How the account layer reads and writes the rest of the app's data; see AppSyncBridge. */
interface SyncBridge {
    /** The app's current data, unstamped (section times 0). Changes whenever the data does. */
    val local: kotlinx.coroutines.flow.Flow<com.vythera.vyxelapps.store.sync.SyncPayload>
    suspend fun current(): com.vythera.vyxelapps.store.sync.SyncPayload
    /** Applies every section present in [payload]; missing sections are left alone. */
    suspend fun apply(payload: com.vythera.vyxelapps.store.sync.SyncPayload)
}

class LocalAccountViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = DeviceAccountRepository(app)
    private val config = com.vythera.vyxelapps.store.sync.AccountConfig(app)
    private val cloudStore = com.vythera.vyxelapps.store.sync.CloudStore(app)
    private val api = com.vythera.vyxelapps.store.sync.AccountApi(config.endpoint)
    private val syncLock = kotlinx.coroutines.sync.Mutex()
    private var bridge: SyncBridge? = null
    private var cloud: com.vythera.vyxelapps.store.sync.CloudAccount? = null
    private val mutable = MutableStateFlow(AccountState(googleAvailable = config.enabled))
    val state = mutable.asStateFlow()

    init { restore() }

    fun restore() { viewModelScope.launch {
        try {
            val account = if (config.enabled) withContext(Dispatchers.IO) { cloudStore.account() } else null
            cloud = account
            val profile = account?.profile ?: repository.restore()
            mutable.value = mutable.value.copy(loading = false, profile = profile, cloud = account?.status(),
                hasPasswordAccounts = repository.hasPasswordAccounts())
        } catch (_: Exception) {
            mutable.value = mutable.value.copy(loading = false, error = "Your account storage couldn't be opened. Try restarting Vyxel.")
        }
    } }

    private fun com.vythera.vyxelapps.store.sync.CloudAccount.status() = CloudStatus(
        email, picture, cloudStore.lastBackup, expired = expiresAt in 1 until System.currentTimeMillis())

    /** Called once by the activity: connects sync to the app's data and starts uploading changes. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    fun attach(bridge: SyncBridge) {
        if (this.bridge != null) return
        this.bridge = bridge
        viewModelScope.launch {
            // Debounced so a burst of toggles is one upload.
            bridge.local.debounce(5_000).collect { if (cloud != null) runCatching { upload(it, userAsked = false) } }
        }
    }

    /** Uploads right away, e.g. when the app goes to the background. */
    fun flush() { if (cloud != null) viewModelScope.launch { runCatching { bridge?.let { upload(it.current(), userAsked = false) } } } }

    // ── Device-only accounts ────────────────────────────────────────────────

    /** Existing email/password accounts can still sign in on this phone. */
    fun submit(register: Boolean, name: String, email: String, password: String) = run("Please try again.") {
        val profile = if (register) repository.register(name, email, password) else repository.signIn(email, password)
        mutable.value = mutable.value.copy(profile = profile, cloud = null)
    }

    /** "Continue without an account". */
    fun continueOnDevice() = run("Couldn't set up this phone. Try again.") {
        mutable.value = mutable.value.copy(profile = repository.continueOnDevice(), cloud = null)
    }

    // ── Google ──────────────────────────────────────────────────────────────

    /** [context] must be the Activity. Also used to sign in again after a session expired. */
    fun signInWithGoogle(context: android.content.Context) = run("Google sign-in failed. Try again.") {
        check(config.enabled) { "Google sign-in isn't set up in this build." }
        val google = try { com.vythera.vyxelapps.store.sync.GoogleSignIn.request(context, config.webClientId) }
        catch (_: com.vythera.vyxelapps.store.sync.GoogleSignIn.Cancelled) { return@run }
        val session = api.signIn(google.idToken)
        val previous = cloud
        val sameAccount = previous != null && previous.email.equals(session.email, ignoreCase = true)
        // A device profile being linked keeps its look; its name becomes the Google name.
        val base = previous?.profile ?: mutable.value.profile
        val profile = (base ?: LocalProfile(session.email, session.name.ifBlank { google.name.ifBlank { "You" } }))
            .copy(email = session.email, name = session.name.ifBlank { base?.name ?: "You" })
        val account = com.vythera.vyxelapps.store.sync.CloudAccount(session.token, session.expiresAt, session.email,
            session.picture.ifBlank { google.picture }, profile)
        withContext(Dispatchers.IO) {
            if (!sameAccount) cloudStore.saveSnapshot(null, 0, 0L)
            cloudStore.saveAccount(account)
            repository.signOut()
        }
        cloud = account
        mutable.value = mutable.value.copy(profile = profile, cloud = account.status())
        // The same account again, after a session expired. Uploading is only safe when this
        // phone has synced before; otherwise it goes through the first-sync choice.
        val syncedHere = withContext(Dispatchers.IO) { cloudStore.snapshot() } != null
        if (sameAccount && syncedHere) { bridge?.let { upload(it.current(), userAsked = false, force = true) }; return@run }
        firstSync()
    }

    /** After a fresh sign-in: upload, restore, or ask, depending on who has data. */
    private suspend fun firstSync() {
        val b = bridge ?: return
        val account = cloud ?: return
        val remote = api.getBackup(account.token)
        val local = b.current()
        when {
            remote == null -> upload(local, userAsked = false, force = true)
            !com.vythera.vyxelapps.store.sync.SyncCodec.hasUserData(local) -> applyRemote(remote)
            else -> mutable.value = mutable.value.copy(pendingRestore = remote)
        }
    }

    /** First sign-in choice: the account's data replaces this phone's. */
    fun restoreFromAccount() = run("Couldn't restore your data.") {
        val remote = mutable.value.pendingRestore ?: return@run
        applyRemote(remote)
        mutable.value = mutable.value.copy(pendingRestore = null)
    }

    /** First sign-in choice: this phone's data replaces the account's. */
    fun keepThisPhone() = run("Couldn't back up this phone.") {
        val remote = mutable.value.pendingRestore ?: return@run
        mutable.value = mutable.value.copy(pendingRestore = null)
        withContext(Dispatchers.IO) { cloudStore.saveSnapshot(null, remote.version, 0L) }
        bridge?.let { upload(it.current(), userAsked = true, force = true) }
    }

    /** Profile → "Restore from cloud". */
    fun restoreFromCloud() = run("Couldn't restore from your account.") {
        val account = cloud ?: return@run
        val remote = api.getBackup(account.token) ?: throw com.vythera.vyxelapps.store.sync.AccountFailure.NoBackup()
        applyRemote(remote)
        mutable.value = mutable.value.copy(notice = "Restored from your account")
    }

    /** Profile / Settings → "Back up now". */
    fun backUpNow() = run("Couldn't back up right now.") {
        bridge?.let { upload(it.current(), userAsked = true, force = true) }
        mutable.value = mutable.value.copy(notice = "Backed up to your account")
    }

    /** Applies backup sections here, profile included. */
    private suspend fun applyIncoming(payload: com.vythera.vyxelapps.store.sync.SyncPayload) {
        bridge?.apply(payload)
        payload.profile?.let { p -> updateProfile { it.copy(name = p.name.ifBlank { it.name }, theme = p.theme, dark = p.dark,
            hue = p.hue, interests = p.interests, onboarded = true) } }
    }

    private suspend fun applyRemote(remote: com.vythera.vyxelapps.store.sync.AccountApi.RemoteBackup) {
        val payload = remote.payload
        applyIncoming(payload)
        withContext(Dispatchers.IO) { cloudStore.saveSnapshot(payload, remote.version, remote.updatedAt) }
        mutable.value = mutable.value.copy(cloud = mutable.value.cloud?.copy(lastBackup = remote.updatedAt))
    }

    /**
     * Stamps, merges with what the account already holds and uploads. On a 409 the
     * server copy is fetched, merged section by section (newest wins), the newer remote
     * sections are applied here, and the merge is uploaded on top of the server version.
     */
    private suspend fun upload(current: com.vythera.vyxelapps.store.sync.SyncPayload, userAsked: Boolean, force: Boolean = false) =
        syncLock.withLock {
            if (mutable.value.pendingRestore != null || (!force && !userAsked && mutable.value.busy)) return@withLock
            val account = cloud ?: return@withLock
            val codec = com.vythera.vyxelapps.store.sync.SyncCodec
            val now = System.currentTimeMillis()
            val previous = withContext(Dispatchers.IO) { cloudStore.snapshot() }
            // Never synced on this phone: a sign-in whose restore failed leaves an almost empty phone signed in.
            // Every section here would count as newer than the backup, and a quiet sync
            // would replace the account's favourites and settings with nothing. Only an
            // explicit backup, or a restore that finishes, may write first.
            if (previous == null && !userAsked && !force) return@withLock
            val here = withContext(Dispatchers.IO) { deviceInstalled() }
            val outgoing = codec.stamp(codec.carryInstalled(current, previous, here), previous, now)
            if (!force && previous != null && outgoing.copy(exportedAt = 0) == previous.copy(exportedAt = 0)) return@withLock
            mutable.value = mutable.value.copy(cloud = mutable.value.cloud?.copy(syncing = true))
            try {
                val sent = try {
                    val (version, at) = api.putBackup(account.token, cloudStore.version, outgoing)
                    Triple(outgoing, version, at)
                } catch (conflict: com.vythera.vyxelapps.store.sync.AccountFailure.Conflict) {
                    val remote = api.getBackup(account.token)
                        ?: com.vythera.vyxelapps.store.sync.AccountApi.RemoteBackup(0, 0L, com.vythera.vyxelapps.store.sync.SyncPayload())
                    val merged = codec.merge(outgoing, remote.payload)
                    // Bring over what the other phone changed more recently.
                    val incoming = com.vythera.vyxelapps.store.sync.SyncPayload(
                        profile = merged.profile.takeIf { it != outgoing.profile },
                        appearance = merged.appearance.takeIf { it != outgoing.appearance },
                        library = merged.library.takeIf { it != outgoing.library },
                        sources = merged.sources.takeIf { it != outgoing.sources },
                        preferences = merged.preferences.takeIf { it != outgoing.preferences },
                        apps = merged.apps.takeIf { it != outgoing.apps },
                    )
                    applyIncoming(incoming)
                    val (version, at) = api.putBackup(account.token, remote.version, merged)
                    Triple(merged, version, at)
                }
                withContext(Dispatchers.IO) {
                    cloudStore.saveSnapshot(sent.first, sent.second, sent.third)
                    saveDeviceInstalled(current.apps?.installed.orEmpty().toSet())
                }
                mutable.value = mutable.value.copy(cloud = mutable.value.cloud?.copy(lastBackup = sent.third, syncing = false, expired = false))
            } catch (e: com.vythera.vyxelapps.store.sync.AccountFailure.Expired) {
                mutable.value = mutable.value.copy(cloud = mutable.value.cloud?.copy(syncing = false, expired = true), error = e.message)
            } catch (e: Exception) {
                mutable.value = mutable.value.copy(cloud = mutable.value.cloud?.copy(syncing = false))
                // Background syncs stay quiet when offline; they retry on the next change or pause.
                if (userAsked || e !is com.vythera.vyxelapps.store.sync.AccountFailure.Offline) throw e
            }
        }

    private fun deviceInstalled(): Set<String> =
        getApplication<Application>().getSharedPreferences("vyxel_prefs", Context.MODE_PRIVATE).getStringSet("cloud_device_installed", emptySet()).orEmpty()

    private fun saveDeviceInstalled(packages: Set<String>) =
        getApplication<Application>().getSharedPreferences("vyxel_prefs", Context.MODE_PRIVATE).edit().putStringSet("cloud_device_installed", packages).apply()

    /** Profile → "Delete account": removes the account and its backup, then signs out. */
    fun deleteAccount(context: android.content.Context) = run("Couldn't delete your account. Check your connection and try again.") {
        val account = cloud ?: return@run
        api.deleteAccount(account.token)
        signOutNow(context)
        mutable.value = mutable.value.copy(notice = "Your Vyxel account and its backup were deleted")
    }

    // ── Shared ──────────────────────────────────────────────────────────────

    fun edit(transform: (LocalProfile) -> LocalProfile) {
        if (mutable.value.busy) return
        val previous = mutable.value.profile ?: return
        mutable.value = mutable.value.copy(profile = transform(previous))
        viewModelScope.launch {
            try { persist(mutable.value.profile!!) }
            catch (_: Exception) { mutable.value = mutable.value.copy(profile = previous, error = "Couldn't save this change. Try again.") }
        }
    }

    private suspend fun updateProfile(transform: (LocalProfile) -> LocalProfile) {
        val next = transform(mutable.value.profile ?: return)
        mutable.value = mutable.value.copy(profile = next)
        persist(next)
    }

    private suspend fun persist(profile: LocalProfile) = withContext(Dispatchers.IO) {
        val account = cloud
        if (account != null) { cloud = account.copy(profile = profile); cloudStore.saveAccount(cloud) }
        else repository.save(profile)
    }

    fun clearError() { mutable.value = mutable.value.copy(error = null) }
    fun clearNotice() { mutable.value = mutable.value.copy(notice = null) }

    fun signOut(context: android.content.Context? = null) = run("Couldn't sign out. Try again.") {
        if (cloud != null) bridge?.let { runCatching { upload(it.current(), userAsked = false) } }
        signOutNow(context)
    }

    private suspend fun signOutNow(context: android.content.Context?) {
        if (cloud != null) {
            context?.let { com.vythera.vyxelapps.store.sync.GoogleSignIn.clear(it) }
            withContext(Dispatchers.IO) { cloudStore.clear() }
            cloud = null
        } else repository.signOut()
        mutable.value = AccountState(loading = false, googleAvailable = config.enabled,
            hasPasswordAccounts = repository.hasPasswordAccounts())
    }

    /** Runs [block] with the busy flag; failures become a friendly error. */
    private fun run(fallback: String, block: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try { block() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { mutable.value = mutable.value.copy(error = e.message ?: fallback) }
            finally { mutable.value = mutable.value.copy(busy = false) }
        }
    }
}
