package com.vythera.vyxelapps.store.sync

import com.vythera.vyxelapps.AppSettings
import com.vythera.vyxelapps.CustomRepo
import com.vythera.vyxelapps.InstallHistoryEntry
import com.vythera.vyxelapps.TrackedApp
import com.vythera.vyxelapps.expressive.data.Settings
import com.vythera.vyxelapps.expressive.data.feed.Subscription
import com.vythera.vyxelapps.store.LocalProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/**
 * Everything a Vyxel account carries between phones, version 2.
 *
 * Built only from the fields listed here — never from a whole settings object — so a
 * GitHub token or APKMirror/Parse key can't end up in
 * a backup by accident. Each section carries its own `updatedAt`, so a conflict
 * between two phones is settled section by section, newest wins.
 *
 * Version 1 files (the old export: `{version, exportedAt, packages}`) still read:
 * their package list becomes [AppsSection.installed].
 */
@Serializable
data class SyncPayload(
    val version: Int = 2,
    val exportedAt: Long = 0L,
    val profile: ProfileSection? = null,
    val appearance: AppearanceSection? = null,
    val library: LibrarySection? = null,
    val sources: SourcesSection? = null,
    val preferences: PreferencesSection? = null,
    val apps: AppsSection? = null,
    /** Version 1's only field. Read, never written. */
    val packages: List<String>? = null,
)

@Serializable
data class ProfileSection(
    val updatedAt: Long = 0L,
    val name: String = "",
    val theme: String = "material",
    val dark: Boolean = false,
    val hue: Int = 290,
    val interests: Set<String> = emptySet(),
    /** A photo picked in Vyxel, as a small base64 JPEG. Null uses the account's own photo. */
    val photo: String? = null,
)

@Serializable
data class AppearanceSection(
    val updatedAt: Long = 0L,
    /** Compose colour value as an unsigned decimal; null follows the theme. */
    val accent: String? = null,
    val themeMode: String? = null,
    val motion: String? = null,
    val dynamicColor: Boolean = false,
    val skin: String? = null,
    val fontName: String? = null,
    val dockGlass: Boolean? = null,
    val dockBlurEnabled: Boolean? = null,
    val dockEdgeEnabled: Boolean? = null,
    val dockRefractionEnabled: Boolean? = null,
    val dockBlur: Float? = null,
    val dockEdge: Float? = null,
    val dockRefraction: Float? = null,
    val softLight: Boolean? = null,
)

@Serializable
data class LibrarySection(
    val updatedAt: Long = 0L,
    /** Favourites as the app stores them (Gson JSON of its repo model). */
    val favourites: JsonElement = JsonArray(emptyList()),
    val customRepos: List<SyncRepo> = emptyList(),
    val trackedApps: List<SyncTracked> = emptyList(),
    val follows: List<Subscription> = emptyList(),
)

@Serializable
data class SourcesSection(
    val updatedAt: Long = 0L,
    val enabled: Set<String> = emptySet(),
    val followed: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
)

@Serializable
data class PreferencesSection(
    val updatedAt: Long = 0L,
    val showDescriptions: Boolean = true,
    val safeSearch: Boolean = true,
    val desktopSources: Boolean = true,
    val fetchAllSources: Boolean = true,
    val preReleases: Boolean = false,
    val language: String = "English",
    val excludedUpdatePackages: Set<String>? = null,
    val skippedUpdateVersions: Set<String>? = null,
    val excludePlayUpdates: Boolean? = null,
    val preferredUpdateSource: String? = null,
    val sourceLocks: Map<String, String>? = null,
    val searchTopShortcut: Boolean? = null,
)

@Serializable
data class AppsSection(
    val updatedAt: Long = 0L,
    val installed: List<String> = emptyList(),
    val history: List<SyncInstall> = emptyList(),
)

@Serializable data class SyncRepo(val id: String = "", val name: String = "", val url: String = "")

@Serializable
data class SyncTracked(
    val id: String = "",
    val packageName: String = "",
    val appName: String = "",
    val repoFullName: String = "",
    val repoUrl: String = "",
    val sourceName: String? = null,
    val sourceAppId: String? = null,
    val iconUrl: String? = null,
    val latestVersion: String? = null,
    val releaseTime: Long? = null,
    val feedManaged: Boolean? = null,
)

/** Install history, package and release only: no file paths. */
@Serializable
data class SyncInstall(
    val packageName: String = "",
    val tag: String = "",
    val repoId: Long = 0L,
    val repoName: String = "",
    val owner: String = "",
    val source: String? = null,
    val installedAt: Long = 0L,
)

object SyncCodec {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true; explicitNulls = false }

    fun encode(payload: SyncPayload): String = json.encodeToString(SyncPayload.serializer(), payload.copy(packages = null))

    /** Used only for the encrypted on-device account snapshot. File exports use [encode]. */
    fun encodeCloud(payload: SyncPayload): String = json.encodeToString(SyncPayload.serializer(), payload.copy(packages = null))

    fun toElement(payload: SyncPayload): JsonElement = json.encodeToJsonElement(SyncPayload.serializer(), payload.copy(packages = null))

    /** Reads version 1 or 2; unknown fields from newer versions are ignored. */
    fun decode(text: String): SyncPayload = upgrade(json.decodeFromString(SyncPayload.serializer(), text))

    fun fromElement(element: JsonElement): SyncPayload = upgrade(json.decodeFromJsonElement(SyncPayload.serializer(), element))

    private fun upgrade(p: SyncPayload): SyncPayload =
        if (p.apps == null && p.packages != null) p.copy(version = 2, apps = AppsSection(installed = p.packages), packages = null)
        else p.copy(packages = null)

    /**
     * Builds the payload from the app's state. Only the named fields are copied.
     * [favourites] is the favourites list already rendered as JSON.
     */
    fun build(
        profile: LocalProfile?,
        accent: ULong?,
        store: Settings,
        app: AppSettings,
        favourites: JsonElement,
        customRepos: List<CustomRepo>,
        follows: List<Subscription>,
        installed: Collection<String>,
        history: List<InstallHistoryEntry>,
        now: Long,
        photo: String? = null,
    ): SyncPayload = SyncPayload(
        exportedAt = now,
        profile = profile?.let { ProfileSection(0L, it.name, it.theme, it.dark, it.hue, it.interests, photo) },
        appearance = AppearanceSection(0L, accent?.toString(), store.themeMode.name, store.motionIntensity.name, store.dynamicColor, store.skin.name, app.fontName,
            app.liquidGlassNavEnabled != false,
            app.liquidGlassNavBlurEnabled != false,app.liquidGlassNavEdgeEnabled != false,app.liquidGlassNavRefractionEnabled != false,
            app.liquidGlassNavBlur,app.liquidGlassNavEdge,app.liquidGlassNavRefraction,store.softLight),
        library = LibrarySection(
            0L, favourites,
            customRepos.map { SyncRepo(it.id, it.name, it.url) },
            app.trackedApps.map { SyncTracked(it.id, it.packageName, it.appName, it.repoFullName, it.repoUrl,
                it.sourceName,it.sourceAppId,it.iconUrl,it.latestVersion,it.releaseTime,it.feedManaged) },
            follows,
        ),
        sources = SourcesSection(0L, store.enabledSources.map { it.name }.toSet(),
            store.followedSources.map { it.name }.toSet(), store.hiddenPackages),
        preferences = PreferencesSection(0L, store.showDescriptions, store.safeSearch, store.showDesktopSources,
            store.fetchAllSources, app.showPreReleases, app.language,
            store.excludedUpdatePackages, store.skippedUpdateVersions, store.excludePlayUpdates,
            store.preferredUpdateSource?.name ?: "",store.sourceLocks.mapValues { it.value.name },
            searchTopShortcut = store.searchTopShortcut),
        apps = AppsSection(0L, installed.sorted(),
            history.filter { it.packageName.isNotBlank() }.distinctBy { it.packageName }.map {
                SyncInstall(it.packageName, it.tagName, it.repoId, it.repoName, it.ownerLogin, it.source, it.installedAt)
            }),
    )

    /**
     * Gives each section the time it last really changed: unchanged since [previous]
     * keeps the old stamp, anything different is stamped [now].
     */
    fun stamp(current: SyncPayload, previous: SyncPayload?, now: Long): SyncPayload {
        fun <T> pick(cur: T?, prev: T?, strip: (T) -> T, time: (T) -> Long, set: (T, Long) -> T): T? {
            cur ?: return null
            return if (prev != null && strip(prev) == strip(cur)) set(cur, time(prev)) else set(cur, now)
        }
        return current.copy(
            profile = pick(current.profile, previous?.profile, { it.copy(updatedAt = 0) }, { it.updatedAt }) { s, t -> s.copy(updatedAt = t) },
            appearance = pick(current.appearance, previous?.appearance, { it.copy(updatedAt = 0) }, { it.updatedAt }) { s, t -> s.copy(updatedAt = t) },
            library = pick(current.library, previous?.library, { it.copy(updatedAt = 0) }, { it.updatedAt }) { s, t -> s.copy(updatedAt = t) },
            sources = pick(current.sources, previous?.sources, { it.copy(updatedAt = 0) }, { it.updatedAt }) { s, t -> s.copy(updatedAt = t) },
            preferences = pick(current.preferences, previous?.preferences, { it.copy(updatedAt = 0) }, { it.updatedAt }) { s, t -> s.copy(updatedAt = t) },
            apps = pick(current.apps, previous?.apps, { it.copy(updatedAt = 0) }, { it.updatedAt }) { s, t -> s.copy(updatedAt = t) },
        )
    }

    /** Last write wins per section; a section only one side has is kept. Ties go to [remote]. */
    fun merge(local: SyncPayload, remote: SyncPayload): SyncPayload {
        fun <T> newest(l: T?, r: T?, time: (T) -> Long): T? = when {
            l == null -> r
            r == null -> l
            time(l) > time(r) -> l
            else -> r
        }
        return SyncPayload(
            exportedAt = maxOf(local.exportedAt, remote.exportedAt),
            profile = newest(local.profile, remote.profile) { it.updatedAt },
            appearance = newest(local.appearance, remote.appearance) { it.updatedAt },
            library = newest(local.library, remote.library) { it.updatedAt },
            sources = newest(local.sources, remote.sources) { it.updatedAt },
            preferences = newest(local.preferences, remote.preferences) { it.updatedAt },
            apps = newest(local.apps, remote.apps) { it.updatedAt },
        )
    }

    /**
     * The installed-apps list to upload from this phone.
     *
     * A new phone has almost nothing installed; uploading only its own list would wipe
     * the restore list the old phone left. So the account keeps everything it already
     * knew, plus this phone's apps, minus apps that were on *this* phone last time
     * ([previousHere]) and have been removed since. History is kept per package, newest wins.
     */
    fun carryInstalled(current: SyncPayload, account: SyncPayload?, previousHere: Set<String>): SyncPayload {
        val apps = current.apps ?: return current
        val here = apps.installed.toSet()
        val removedHere = previousHere - here
        val known = account?.apps?.installed.orEmpty().toSet()
        val installed = ((known + here) - removedHere).sorted()
        val history = (apps.history + account?.apps?.history.orEmpty())
            .filter { it.packageName !in removedHere }
            .groupBy { it.packageName }
            .map { (_, entries) -> entries.maxBy { it.installedAt } }
            .sortedBy { it.packageName }
        return current.copy(apps = apps.copy(installed = installed, history = history))
    }

    /** True when the payload holds anything worth asking about before overwriting it. */
    fun hasUserData(p: SyncPayload): Boolean {
        val lib = p.library
        val favourites = (lib?.favourites as? JsonArray)?.isNotEmpty() == true
        return favourites || lib?.customRepos?.isNotEmpty() == true || lib?.trackedApps?.isNotEmpty() == true ||
            lib?.follows?.isNotEmpty() == true || p.sources?.hidden?.isNotEmpty() == true ||
            p.apps?.history?.isNotEmpty() == true
    }
}

/** Restores [TrackedApp]s from the payload form. */
fun SyncTracked.toTrackedApp() = TrackedApp(id = id, packageName = packageName, appName = appName, repoFullName = repoFullName, repoUrl = repoUrl,
    sourceName=sourceName,sourceAppId=sourceAppId,iconUrl=iconUrl,latestVersion=latestVersion,releaseTime=releaseTime,feedManaged=feedManaged)
fun SyncRepo.toCustomRepo() = CustomRepo(id = id, name = name, url = url)
fun SyncInstall.toHistory() = InstallHistoryEntry(
    repoId = repoId, repoName = repoName, ownerLogin = owner, tagName = tag, apkPath = "",
    installedAt = installedAt, packageName = packageName, source = source,
)
