package com.vythera.vyxelapps.expressive.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.ui.theme.MotionIntensity
import com.vythera.vyxelapps.expressive.ui.theme.ThemeMode
import com.vythera.vyxelapps.expressive.ui.theme.VyxelSkin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

private val Context.dataStore by preferencesDataStore(name = "vyxel_settings")

/** How the "installed via Vyxel" list is ordered. */
enum class InstalledSort { Recent, Name }

data class Settings(
    /** The app's look. [VyxelSkin.Default] leaves [themeMode] and dynamic colour in charge. */
    val skin: VyxelSkin = VyxelSkin.Default,
    val themeMode: ThemeMode = ThemeMode.System,
    // Off by default: wallpaper-derived palettes frequently land on muddy
    // low-chroma browns that bury the source brand colours. Opt-in from Settings.
    val dynamicColor: Boolean = false,
    val motionIntensity: MotionIntensity = MotionIntensity.Balanced,
    val enabledSources: Set<SourceId> = SourceId.entries.toSet(),
    /**
     * Sources the reader has followed, which float to the top of Classic's home.
     *
     * Stored as an inclusion, unlike [enabledSources], because following is an
     * explicit act: a source added in a later release should not arrive already
     * followed.
     */
    val followedSources: Set<SourceId> = emptySet(),
    val githubToken: String = "",
    val showDesktopSources: Boolean = true,
    /** Whether cards carry a line of description under the name. */
    val showDescriptions: Boolean = true,
    /**
     * Whether a search reaches every source or only the Android ones.
     *
     * Off is meaningfully faster: the desktop catalogues and the module repos are
     * the slowest to answer and the least likely to hold what a phone user typed.
     */
    val fetchAllSources: Boolean = true,
    /** Drops entries flagged by their own source as adult content. */
    val safeSearch: Boolean = true,
    val searchTopShortcut: Boolean = true,
    /**
     * Packages the user has hidden, suppressed everywhere at once.
     *
     * Keyed by package name rather than by catalog id on purpose: the same app is
     * usually carried by three or four sources, and hiding it in search only for it to
     * reappear under a different badge on the home screen is not "hidden" in any sense
     * the user means. One entry here removes it from every source's results.
     */
    val hiddenPackages: Set<String> = emptySet(),
    val installedSort: InstalledSort = InstalledSort.Recent,
    val excludedUpdatePackages: Set<String> = emptySet(),
    /** Keys contain package + newline + the exact version (optional numeric v-prefix removed). */
    val skippedUpdateVersions: Set<String> = emptySet(),
    val excludePlayUpdates: Boolean = false,
    val autoUpdateEnabled: Boolean = false,
    val autoUpdateWifiOnly: Boolean = true,
    val autoUpdateExcludedPackages: Set<String> = emptySet(),
    val preferredUpdateSource: SourceId? = null,
    val softLight: Boolean = true,
    /**
     * Whether a copy of every source's listing is kept on the device.
     *
     * Browsing and search then work with no connection at all, and answer from disk
     * before the network on every keystroke. Only list-level fields are stored; a
     * release, its files and the long description are still fetched when a page opens.
     */
    val offlineCatalog: Boolean = true,
    /** Scheduled syncs wait for an unmetered network. Manual syncs never do. */
    val offlineWifiOnly: Boolean = true,
    /** Ceiling for the offline database, in megabytes. Oldest rows go first. */
    val offlineLimitMb: Int = 50,
    /**
     * Apps the reader has pinned to one source, by package name.
     *
     * Most apps are carried by several stores, and the builds differ — F-Droid
     * re-signs what it builds, a mirror may lag a week behind GitHub. A lock says
     * "this app comes from here": update checks and page lookups for it ask only
     * that source, so it is never quietly switched to another store's build.
     */
    val sourceLocks: Map<String, SourceId> = emptyMap(),
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val SKIN = stringPreferencesKey("skin")
        val THEME = stringPreferencesKey("theme_mode")
        val DYNAMIC = booleanPreferencesKey("dynamic_color")
        val MOTION = stringPreferencesKey("motion_intensity")
        val SOURCES = stringSetPreferencesKey("enabled_sources")

        /**
         * Every source that existed when the enabled set was last written.
         *
         * The enabled set is stored as a whitelist, so a source added in an update
         * would arrive switched off for anyone who had ever touched a toggle. A
         * source missing from here is new since then, and starts enabled.
         */
        val KNOWN_SOURCES = stringSetPreferencesKey("known_sources")
        val FOLLOWED = stringSetPreferencesKey("followed_sources")
        val GH_TOKEN = stringPreferencesKey("github_token")
        val DESKTOP = booleanPreferencesKey("show_desktop_sources")
        val DESCRIPTIONS = booleanPreferencesKey("show_descriptions")
        val FETCH_ALL = booleanPreferencesKey("fetch_all_sources")
        val SAFE_SEARCH = booleanPreferencesKey("safe_search")
        val SEARCH_TOP_SHORTCUT = booleanPreferencesKey("search_top_shortcut")
        val HIDDEN = stringSetPreferencesKey("hidden_packages")
        val INSTALLED_SORT = stringPreferencesKey("installed_sort")
        val UPDATE_EXCLUDED = stringSetPreferencesKey("update_excluded_packages")
        val UPDATE_SKIPPED = stringSetPreferencesKey("update_skipped_versions")
        val UPDATE_EXCLUDE_PLAY = booleanPreferencesKey("update_exclude_play")
        val AUTO_UPDATE_ENABLED = booleanPreferencesKey("auto_update_enabled")
        val AUTO_UPDATE_WIFI_ONLY = booleanPreferencesKey("auto_update_wifi_only")
        val AUTO_UPDATE_EXCLUDED = stringSetPreferencesKey("auto_update_excluded")
        val UPDATE_PREFERRED_SOURCE = stringPreferencesKey("update_preferred_source")
        val SOFT_LIGHT = booleanPreferencesKey("soft_light")
        val OFFLINE = booleanPreferencesKey("offline_catalog")
        val OFFLINE_WIFI = booleanPreferencesKey("offline_wifi_only")
        val OFFLINE_LIMIT = intPreferencesKey("offline_limit_mb")

        /** "package=SourceName" pairs; see [Settings.sourceLocks]. */
        val SOURCE_LOCKS = stringSetPreferencesKey("source_locks")
    }

    val settings: Flow<Settings> = context.dataStore.data.onStart {
        // Keep disabled choices intact; discard only the retired names, including
        // followed/known sets restored from an old backup.
        context.dataStore.edit { prefs ->
            for (key in listOf(Keys.SOURCES, Keys.KNOWN_SOURCES, Keys.FOLLOWED)) {
                prefs[key]?.let { prefs[key] = com.vythera.vyxelapps.retainedSourceNames(it) }
            }
        }
    }.map { prefs ->
        Settings(
            skin = prefs[Keys.SKIN]?.let { runCatching { VyxelSkin.valueOf(it) }.getOrNull() }
                ?: VyxelSkin.Default,
            themeMode = prefs[Keys.THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.System,
            dynamicColor = prefs[Keys.DYNAMIC] ?: false,
            motionIntensity = prefs[Keys.MOTION]
                ?.let { runCatching { MotionIntensity.valueOf(it) }.getOrNull() }
                ?: MotionIntensity.Balanced,
            enabledSources = prefs[Keys.SOURCES]
                ?.mapNotNull { name -> runCatching { SourceId.valueOf(name) }.getOrNull() }
                ?.toSet()
                ?.let { saved ->
                    val known = prefs[Keys.KNOWN_SOURCES]
                        ?.mapNotNull { name -> runCatching { SourceId.valueOf(name) }.getOrNull() }
                        ?.toSet()
                        // Written before this key existed: everything but the
                        // sources introduced alongside it had been seen.
                        ?: (SourceId.entries.toSet() - INTRODUCED_WITH_KNOWN_SOURCES)
                    saved + (SourceId.entries.toSet() - known)
                }
                ?: SourceId.entries.toSet(),
            followedSources = prefs[Keys.FOLLOWED]
                ?.mapNotNull { name -> runCatching { SourceId.valueOf(name) }.getOrNull() }
                ?.toSet()
                .orEmpty(),
            githubToken = prefs[Keys.GH_TOKEN].orEmpty(),
            showDesktopSources = prefs[Keys.DESKTOP] ?: true,
            showDescriptions = prefs[Keys.DESCRIPTIONS] ?: true,
            fetchAllSources = prefs[Keys.FETCH_ALL] ?: true,
            safeSearch = prefs[Keys.SAFE_SEARCH] ?: true,
            searchTopShortcut = prefs[Keys.SEARCH_TOP_SHORTCUT] ?: true,
            hiddenPackages = prefs[Keys.HIDDEN].orEmpty(),
            excludedUpdatePackages = prefs[Keys.UPDATE_EXCLUDED].orEmpty(),
            skippedUpdateVersions = prefs[Keys.UPDATE_SKIPPED].orEmpty(),
            excludePlayUpdates = prefs[Keys.UPDATE_EXCLUDE_PLAY] ?: false,
            autoUpdateEnabled = prefs[Keys.AUTO_UPDATE_ENABLED] ?: false,
            autoUpdateWifiOnly = prefs[Keys.AUTO_UPDATE_WIFI_ONLY] ?: true,
            autoUpdateExcludedPackages = prefs[Keys.AUTO_UPDATE_EXCLUDED].orEmpty(),
            preferredUpdateSource = prefs[Keys.UPDATE_PREFERRED_SOURCE]?.let { runCatching { SourceId.valueOf(it) }.getOrNull() },
            softLight = prefs[Keys.SOFT_LIGHT] ?: true,
            installedSort = prefs[Keys.INSTALLED_SORT]
                ?.let { runCatching { InstalledSort.valueOf(it) }.getOrNull() }
                ?: InstalledSort.Recent,
            offlineCatalog = prefs[Keys.OFFLINE] ?: true,
            offlineWifiOnly = prefs[Keys.OFFLINE_WIFI] ?: true,
            offlineLimitMb = prefs[Keys.OFFLINE_LIMIT] ?: 50,
            sourceLocks = prefs[Keys.SOURCE_LOCKS].orEmpty().mapNotNull { pair ->
                val pkg = pair.substringBefore('=', "")
                // A lock to a source that no longer exists is simply forgotten.
                val source = runCatching { SourceId.valueOf(pair.substringAfter('=')) }.getOrNull()
                if (pkg.isBlank() || source == null) null else pkg to source
            }.toMap(),
        )
    }

    suspend fun setOfflineCatalog(enabled: Boolean) =
        context.dataStore.edit { it[Keys.OFFLINE] = enabled }.let { }

    suspend fun setOfflineWifiOnly(wifiOnly: Boolean) =
        context.dataStore.edit { it[Keys.OFFLINE_WIFI] = wifiOnly }.let { }

    suspend fun setOfflineLimitMb(megabytes: Int) =
        context.dataStore.edit { it[Keys.OFFLINE_LIMIT] = megabytes }.let { }

    /** Locks [packageName] to [source], or unlocks it when [source] is null. */
    suspend fun setSourceLock(packageName: String, source: SourceId?) {
        if (packageName.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SOURCE_LOCKS].orEmpty()
                .filterNot { it.substringBefore('=') == packageName }
                .toMutableSet()
            if (source != null) current += "$packageName=${source.name}"
            prefs[Keys.SOURCE_LOCKS] = current
        }
    }

    suspend fun setPreferredUpdateSource(source: SourceId?) =
        context.dataStore.edit { prefs ->
            if (source == null) prefs.remove(Keys.UPDATE_PREFERRED_SOURCE)
            else prefs[Keys.UPDATE_PREFERRED_SOURCE] = source.name
        }.let { }

    suspend fun setSoftLight(enabled: Boolean) =
        context.dataStore.edit { it[Keys.SOFT_LIGHT] = enabled }.let { }

    /** Null fields in older backups leave these choices intact; empty preference clears it. */
    suspend fun restoreSourcePreferences(preferred: String?, locks: Map<String, String>?) {
        context.dataStore.edit { prefs ->
            preferred?.let { name ->
                val source = runCatching { SourceId.valueOf(name) }.getOrNull()
                if (name.isEmpty()) prefs.remove(Keys.UPDATE_PREFERRED_SOURCE)
                else if (source != null) prefs[Keys.UPDATE_PREFERRED_SOURCE] = source.name
            }
            locks?.let { map -> prefs[Keys.SOURCE_LOCKS] = map.mapNotNull { (pkg, name) ->
                val source = runCatching { SourceId.valueOf(name) }.getOrNull()
                if (pkg.isBlank() || source == null) null else "$pkg=${source.name}"
            }.toSet() }
        }
    }

    suspend fun setInstalledSort(sort: InstalledSort) =
        context.dataStore.edit { it[Keys.INSTALLED_SORT] = sort.name }.let { }

    suspend fun setUpdateExcluded(packageName: String, excluded: Boolean) {
        if (packageName.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.UPDATE_EXCLUDED].orEmpty()
            prefs[Keys.UPDATE_EXCLUDED] = if (excluded) current + packageName else current - packageName
        }
    }

    suspend fun setVersionSkipped(packageName: String, version: String, skipped: Boolean) {
        if (packageName.isBlank() || version.isBlank() || '\n' in version || '\n' in packageName) return
        val key = com.vythera.vyxelapps.updater.skippedVersionKey(packageName, version)
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.UPDATE_SKIPPED].orEmpty()
            prefs[Keys.UPDATE_SKIPPED] = if (skipped) current + key else current - key
        }
    }

    suspend fun setExcludePlayUpdates(excluded: Boolean) =
        context.dataStore.edit { it[Keys.UPDATE_EXCLUDE_PLAY] = excluded }.let { }

    suspend fun setAutoUpdateEnabled(enabled: Boolean) =
        context.dataStore.edit { it[Keys.AUTO_UPDATE_ENABLED] = enabled }.let { }

    suspend fun setAutoUpdateWifiOnly(enabled: Boolean) =
        context.dataStore.edit { it[Keys.AUTO_UPDATE_WIFI_ONLY] = enabled }.let { }

    suspend fun setAutoUpdateExcluded(packageName: String, excluded: Boolean) {
        context.dataStore.edit { prefs ->
            val packages = prefs[Keys.AUTO_UPDATE_EXCLUDED].orEmpty()
            prefs[Keys.AUTO_UPDATE_EXCLUDED] = if (excluded) packages + packageName else packages - packageName
        }
    }

    /** Nullable fields let older backups leave newer update choices intact. */
    suspend fun restoreUpdatePreferences(excluded: Set<String>?, skipped: Set<String>?, play: Boolean?) {
        context.dataStore.edit { prefs ->
            excluded?.let { prefs[Keys.UPDATE_EXCLUDED] = it.filter { key -> key.isNotBlank() && '\n' !in key }.toSet() }
            skipped?.let { prefs[Keys.UPDATE_SKIPPED] = it.filter { key ->
                com.vythera.vyxelapps.updater.parseSkippedVersion(key) != null }.toSet() }
            play?.let { prefs[Keys.UPDATE_EXCLUDE_PLAY] = it }
        }
    }

    /** Hides or restores one package across every source. */
    suspend fun setHidden(packageName: String, hidden: Boolean) {
        if (packageName.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.HIDDEN]?.toMutableSet() ?: mutableSetOf()
            if (hidden) current.add(packageName) else current.remove(packageName)
            prefs[Keys.HIDDEN] = current
        }
    }

    suspend fun clearHidden() =
        context.dataStore.edit { it[Keys.HIDDEN] = emptySet() }.let { }

    suspend fun setSkin(skin: VyxelSkin) =
        context.dataStore.edit { it[Keys.SKIN] = skin.name }.let { }

    suspend fun setThemeMode(mode: ThemeMode) =
        context.dataStore.edit { it[Keys.THEME] = mode.name }.let { }

    suspend fun setDynamicColor(enabled: Boolean) =
        context.dataStore.edit { it[Keys.DYNAMIC] = enabled }.let { }

    suspend fun setMotionIntensity(intensity: MotionIntensity) =
        context.dataStore.edit { it[Keys.MOTION] = intensity.name }.let { }

    suspend fun setGithubToken(token: String) =
        context.dataStore.edit { it[Keys.GH_TOKEN] = token }.let { }

    suspend fun setShowDescriptions(enabled: Boolean) =
        context.dataStore.edit { it[Keys.DESCRIPTIONS] = enabled }.let { }

    suspend fun setFetchAllSources(enabled: Boolean) =
        context.dataStore.edit { it[Keys.FETCH_ALL] = enabled }.let { }

    suspend fun setSafeSearch(enabled: Boolean) =
        context.dataStore.edit { it[Keys.SAFE_SEARCH] = enabled }.let { }

    suspend fun setSearchTopShortcut(enabled: Boolean) =
        context.dataStore.edit { it[Keys.SEARCH_TOP_SHORTCUT] = enabled }.let { }

    suspend fun setShowDesktopSources(enabled: Boolean) =
        context.dataStore.edit { it[Keys.DESKTOP] = enabled }.let { }

    suspend fun toggleFollow(source: SourceId, followed: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.FOLLOWED]?.toMutableSet() ?: mutableSetOf()
            if (followed) current.add(source.name) else current.remove(source.name)
            prefs[Keys.FOLLOWED] = current
        }
    }

    suspend fun toggleSource(source: SourceId, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SOURCES]?.toMutableSet()
                ?: SourceId.entries.map { it.name }.toMutableSet()
            // Written before the toggle so a source new since the last write is
            // carried into the saved set as enabled, not silently dropped by it.
            val known = prefs[Keys.KNOWN_SOURCES]
                ?: (SourceId.entries.map { it.name }.toSet() -
                    INTRODUCED_WITH_KNOWN_SOURCES.map { it.name }.toSet())
            SourceId.entries.filter { it.name !in known }.forEach { current.add(it.name) }
            if (enabled) current.add(source.name) else current.remove(source.name)
            prefs[Keys.SOURCES] = current
            prefs[Keys.KNOWN_SOURCES] = SourceId.entries.map { it.name }.toSet()
        }
    }

    /**
     * Restores the source choices from an account backup in one write. Names this
     * version doesn't know are dropped; sources newer than the backup stay enabled.
     */
    suspend fun applySyncedSources(enabled: Set<String>, followed: Set<String>, hidden: Set<String>) {
        val known = SourceId.entries.map { it.name }.toSet()
        context.dataStore.edit { prefs ->
            val previouslyKnown = prefs[Keys.KNOWN_SOURCES] ?: known
            prefs[Keys.SOURCES] = (enabled intersect known) + (known - previouslyKnown - enabled)
            prefs[Keys.KNOWN_SOURCES] = known
            prefs[Keys.FOLLOWED] = followed intersect known
            prefs[Keys.HIDDEN] = hidden
        }
    }
}

/** Sources added in the same release that started tracking [SettingsStore] known sources. */
private val INTRODUCED_WITH_KNOWN_SOURCES = setOf(SourceId.Repos, SourceId.TapTap)
