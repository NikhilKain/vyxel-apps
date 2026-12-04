package com.vythera.vyxelapps.expressive.data.feed

import android.content.Context
import com.vythera.vyxelapps.expressive.data.SettingsStore
import com.vythera.vyxelapps.updater.updatePolicy
import kotlinx.coroutines.flow.first
import com.vythera.vyxelapps.expressive.core.net.Net
import com.vythera.vyxelapps.expressive.data.CatalogRepository
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File

/**
 * An app the reader follows. Enough to draw its row and to ask its source what is new,
 * and nothing else: the full entry is fetched when its page opens.
 */
@Serializable
data class Subscription(
    val id: String,
    val source: SourceId,
    val name: String,
    val iconUrl: String? = null,
    val packageName: String? = null,
    val sourceCodeUrl: String? = null,
    val website: String? = null,
    val subscribedAt: Long = System.currentTimeMillis(),
) {
    fun toAppItem(): AppItem = AppItem(
        id = id,
        source = source,
        name = name,
        iconUrl = iconUrl,
        packageName = packageName,
        sourceCodeUrl = sourceCodeUrl,
        website = website,
        needsReleaseLookup = source.isRepoHost,
    )

    companion object {
        fun of(item: AppItem) = Subscription(
            id = item.id,
            source = item.source,
            name = item.displayName,
            iconUrl = item.iconUrl,
            packageName = item.packageName,
            sourceCodeUrl = item.sourceCodeUrl,
            website = item.website,
        )
    }
}

/** One release of a followed app, as the feed shows it. */
@Serializable
data class FeedEntry(
    val appId: String,
    val appName: String,
    val iconUrl: String? = null,
    val source: SourceId,
    val version: String,
    val publishedAt: Long = 0L,
    val notes: String = "",
    val prerelease: Boolean = false,
    /** When Vyxel first saw this release, for "new since you last looked". */
    val seenAt: Long = System.currentTimeMillis(),
) {
    val key: String get() = "$appId@$version"
}

/**
 * Followed apps and their release history, kept on the device.
 *
 * Followed apps used to be reachable only by opening each page in turn. This keeps the
 * list, asks each app's own source what it has released, and merges the answers into
 * one timeline the Activity tab reads.
 *
 * Cheap by construction, because it runs unattended:
 *  - The repo hosts are asked for their release list through the shared HTTP cache, so
 *    an app that has not released since last time is a 304 — which GitHub does not
 *    count against the hourly budget.
 *  - GitHub is skipped outright when the last reading says the budget is nearly spent,
 *    rather than spending the requests the reader needs for browsing.
 *  - Index sources answer from the index already on the device.
 *  - Everything else is one lookup per app, at most four at a time.
 */
class ActivityFeed private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val dir = File(context.filesDir, "feed").apply { mkdirs() }
    private val subsFile = File(dir, "subscriptions.json")
    private val entriesFile = File(dir, "entries.json")
    private val stateFile = File(dir, "state.json")

    private val _subscriptions = MutableStateFlow(readList<Subscription>(subsFile))
    val subscriptions: StateFlow<List<Subscription>> = _subscriptions.asStateFlow()

    private val _entries = MutableStateFlow(readList<FeedEntry>(entriesFile))
    val entries: StateFlow<List<FeedEntry>> = _entries.asStateFlow()

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<FeedState> = _state.asStateFlow()

    @Serializable
    data class FeedState(
        @SerialName("refreshed_at") val refreshedAt: Long = 0L,
        @SerialName("last_viewed_at") val lastViewedAt: Long = 0L,
        val note: String? = null,
    )

    fun isSubscribed(id: String): Boolean = _subscriptions.value.any { it.id == id }

    @Synchronized
    fun subscribe(item: AppItem) {
        if (isSubscribed(item.id)) return
        _subscriptions.value = _subscriptions.value + Subscription.of(item)
        writeList(subsFile, _subscriptions.value)
    }

    @Synchronized
    fun linkPackage(id: String, packageName: String) {
        if ('.' !in packageName) return
        val updated = _subscriptions.value.map { if(it.id==id && it.packageName.isNullOrBlank()) it.copy(packageName=packageName) else it }
        if(updated!=_subscriptions.value) { _subscriptions.value=updated;writeList(subsFile,updated) }
    }

    @Synchronized
    fun unsubscribe(id: String) {
        _subscriptions.value = _subscriptions.value.filterNot { it.id == id }
        writeList(subsFile, _subscriptions.value)
        _entries.value = _entries.value.filterNot { it.appId == id }
        writeList(entriesFile, _entries.value)
    }

    /** Replaces the followed apps, e.g. from an account backup; entries for dropped apps go with them. */
    @Synchronized
    fun replaceSubscriptions(subscriptions: List<Subscription>) {
        _subscriptions.value = subscriptions.distinctBy { it.id }
        writeList(subsFile, _subscriptions.value)
        val ids = _subscriptions.value.mapTo(HashSet()) { it.id }
        _entries.value = _entries.value.filter { it.appId in ids }
        writeList(entriesFile, _entries.value)
    }

    /** Marks everything currently in the feed as seen. */
    fun markViewed() {
        _state.value = _state.value.copy(lastViewedAt = System.currentTimeMillis())
        writeState()
    }

    /** Releases that arrived since the reader last opened the feed. */
    fun unseenCount(): Int {
        val since = _state.value.lastViewedAt
        return _entries.value.count { it.seenAt > since }
    }

    /**
     * Asks every followed app's source what it has released, and merges the answers.
     *
     * Unforced runs skip anything refreshed in the last [MIN_INTERVAL_MS], so opening
     * the tab repeatedly costs nothing.
     */
    suspend fun refresh(repository: CatalogRepository, force: Boolean): Int = supervisorScope {
        val now = System.currentTimeMillis()
        if (!force && now - _state.value.refreshedAt < MIN_INTERVAL_MS) return@supervisorScope 0
        val policy = SettingsStore(appContext).settings.first().updatePolicy()
        val subs = _subscriptions.value.filter { policy.allowsRelease(it.packageName,it.source,null) }
        if (subs.isEmpty()) {
            _state.value = _state.value.copy(refreshedAt = now, note = null)
            writeState()
            return@supervisorScope 0
        }

        val githubBudget = com.vythera.vyxelapps.api.GitHubRateLimit.buckets.value[
            com.vythera.vyxelapps.api.GitHubRateLimit.CORE
        ]?.takeUnless { it.isExpired() }?.remaining
        val githubAllowed = githubBudget == null || githubBudget >= GITHUB_RESERVE
        var skipped = false

        val gate = Semaphore(4)
        val fetched = subs.map { sub ->
            async {
                gate.withPermit {
                    if (sub.source == SourceId.GitHub && !githubAllowed) {
                        skipped = true
                        return@withPermit emptyList()
                    }
                    runCatching { releasesFor(sub, repository) }
                        .onFailure { android.util.Log.w(TAG, "${sub.name}: ${it.message}") }
                        .getOrDefault(emptyList())
                }
            }
        }.awaitAll().flatten()

        // Preferences or subscriptions may have changed during the network requests.
        val currentPolicy = SettingsStore(appContext).settings.first().updatePolicy()
        val currentSubs = _subscriptions.value.associateBy { it.id }
        val known = _entries.value.associateBy { it.key }
        // A release already in the feed keeps the moment it was first seen, so a
        // refresh does not mark old news as new again.
        val merged = (fetched.map { fresh -> known[fresh.key]?.let { fresh.copy(seenAt = it.seenAt) } ?: fresh } +
            _entries.value)
            .distinctBy { it.key }
            .filter { entry -> currentSubs[entry.appId]?.let { sub ->
                currentPolicy.allowsRelease(sub.packageName,entry.source,entry.version)
            } == true }
            .sortedByDescending { it.publishedAt.takeIf { t -> t > 0 } ?: it.seenAt }
            .take(MAX_ENTRIES)
        val added = merged.count { it.key !in known }
        _entries.value = merged
        writeList(entriesFile, merged)
        _state.value = _state.value.copy(
            refreshedAt = now,
            note = if (skipped) "GitHub quota low — those apps are checked next time" else null,
        )
        writeState()
        added
    }

    /** The most recent releases of one followed app, newest first. */
    private suspend fun releasesFor(sub: Subscription, repository: CatalogRepository): List<FeedEntry> {
        val repo = repoPath(sub.sourceCodeUrl) ?: repoPath(sub.website)
        return when {
            sub.source == SourceId.GitHub && repo?.first == "github.com" ->
                githubReleases(sub, repo.second)
            sub.source == SourceId.GitLab && repo?.first == "gitlab.com" ->
                gitlabReleases(sub, repo.second)
            sub.source == SourceId.Codeberg && repo?.first == "codeberg.org" ->
                codebergReleases(sub, repo.second)
            else -> latestOnly(sub, repository)
        }
    }

    private suspend fun githubReleases(sub: Subscription, path: String): List<FeedEntry> {
        val body = Net.getString(
            "https://api.github.com/repos/$path/releases?per_page=$PER_APP",
            githubHeaders(),
            retries = 1,
        )
        return Net.decodeOrNull<List<GhRelease>>(body).orEmpty()
            .filterNot { it.draft }
            .map {
                FeedEntry(
                    appId = sub.id,
                    appName = sub.name,
                    iconUrl = sub.iconUrl,
                    source = sub.source,
                    version = it.tagName ?: it.name.orEmpty(),
                    publishedAt = parseIso(it.publishedAt),
                    notes = it.body.orEmpty().take(NOTES_LIMIT),
                    prerelease = it.prerelease,
                )
            }
            .filter { it.version.isNotBlank() }
    }

    private suspend fun gitlabReleases(sub: Subscription, path: String): List<FeedEntry> {
        val encoded = java.net.URLEncoder.encode(path, "UTF-8")
        val body = Net.getString(
            "https://gitlab.com/api/v4/projects/$encoded/releases?per_page=$PER_APP",
            retries = 1,
        )
        return Net.decodeOrNull<List<GlRelease>>(body).orEmpty().map {
            FeedEntry(
                appId = sub.id,
                appName = sub.name,
                iconUrl = sub.iconUrl,
                source = sub.source,
                version = it.tagName ?: it.name.orEmpty(),
                publishedAt = parseIso(it.releasedAt),
                notes = it.description.orEmpty().take(NOTES_LIMIT),
            )
        }.filter { it.version.isNotBlank() }
    }

    private suspend fun codebergReleases(sub: Subscription, path: String): List<FeedEntry> {
        val body = Net.getString(
            "https://codeberg.org/api/v1/repos/$path/releases?limit=$PER_APP",
            retries = 1,
        )
        return Net.decodeOrNull<List<GhRelease>>(body).orEmpty()
            .filterNot { it.draft }
            .map {
                FeedEntry(
                    appId = sub.id,
                    appName = sub.name,
                    iconUrl = sub.iconUrl,
                    source = sub.source,
                    version = it.tagName ?: it.name.orEmpty(),
                    publishedAt = parseIso(it.publishedAt),
                    notes = it.body.orEmpty().take(NOTES_LIMIT),
                    prerelease = it.prerelease,
                )
            }
            .filter { it.version.isNotBlank() }
    }

    /**
     * For sources with no release list — the stores and the F-Droid indexes — the
     * current version is the release: one entry, from the app's own page.
     */
    private suspend fun latestOnly(sub: Subscription, repository: CatalogRepository): List<FeedEntry> {
        val base = sub.toAppItem()
        val pkg = sub.packageName?.takeIf { '.' in it }
        val resolved = when {
            // The built-in developer repos don't list an app from the reader's own repository.
            pkg != null && com.vythera.vyxelapps.expressive.data.isCustomCatalogApp(sub.id) ->
                com.vythera.vyxelapps.expressive.data.customCatalogFor(
                    com.vythera.vyxelapps.PreferencesManager(appContext).loadCustomRepos(), sub.id, appContext.cacheDir)
                    ?.catalog()?.firstOrNull { it.packageName == pkg } ?: return emptyList()
            pkg != null && !sub.source.isRepoHost ->
                repository.fromSource(sub.source, pkg)?.let { repository.hydrate(it) }
            else -> null
        } ?: runCatching { repository.resolve(base) }.getOrNull()
        val version = resolved?.version?.takeIf { it.isNotBlank() } ?: return emptyList()
        return listOf(
            FeedEntry(
                appId = sub.id,
                appName = sub.name,
                iconUrl = sub.iconUrl ?: resolved.iconUrl,
                source = sub.source,
                version = version,
                publishedAt = resolved.updatedAt,
                notes = resolved.changelog.orEmpty().take(NOTES_LIMIT),
            )
        )
    }

    private fun githubHeaders(): Map<String, String> = buildMap {
        put("Accept", "application/vnd.github+json")
        val token = com.vythera.vyxelapps.api.GitHubToken.effective("")
        if (token.isNotBlank()) put("Authorization", "Bearer $token")
    }

    /** ("github.com", "owner/repo") from a repository URL, or null. */
    private fun repoPath(url: String?): Pair<String, String>? {
        val match = REPO_URL.find(url?.trim().orEmpty()) ?: return null
        val host = match.groupValues[1].lowercase().removePrefix("www.")
        return host to "${match.groupValues[2]}/${match.groupValues[3].removeSuffix(".git")}"
    }

    private fun parseIso(value: String?): Long = runCatching {
        java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli()
    }.getOrDefault(0L)

    // -------------------------------------------------------------- persistence

    private inline fun <reified T> readList(file: File): List<T> = runCatching {
        if (!file.exists()) emptyList()
        else Net.json.decodeFromString<List<T>>(file.readText())
    }.getOrDefault(emptyList())

    private inline fun <reified T> writeList(file: File, value: List<T>) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(Net.json.encodeToString(kotlinx.serialization.builtins.ListSerializer(
                kotlinx.serialization.serializer<T>()
            ), value))
            tmp.renameTo(file)
        }
    }

    private fun readState(): FeedState = runCatching {
        if (!stateFile.exists()) FeedState()
        else Net.json.decodeFromString<FeedState>(stateFile.readText())
    }.getOrDefault(FeedState())

    private fun writeState() {
        runCatching { stateFile.writeText(Net.json.encodeToString(FeedState.serializer(), _state.value)) }
    }

    @Serializable
    private data class GhRelease(
        @SerialName("tag_name") val tagName: String? = null,
        val name: String? = null,
        val body: String? = null,
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        @SerialName("published_at") val publishedAt: String? = null,
    )

    @Serializable
    private data class GlRelease(
        @SerialName("tag_name") val tagName: String? = null,
        val name: String? = null,
        val description: String? = null,
        @SerialName("released_at") val releasedAt: String? = null,
    )

    companion object {
        private const val TAG = "VyxelFeed"
        private const val MIN_INTERVAL_MS = 30L * 60 * 1000
        private const val PER_APP = 5
        private const val NOTES_LIMIT = 2_000
        private const val MAX_ENTRIES = 400

        /** GitHub requests a feed refresh must leave for browsing. */
        private const val GITHUB_RESERVE = 15

        private val REPO_URL =
            Regex("""^https?://((?:www\.)?(?:github\.com|gitlab\.com|codeberg\.org))/([^/\s?#]+)/([^/\s?#]+)""", RegexOption.IGNORE_CASE)

        @Volatile
        private var instance: ActivityFeed? = null

        fun get(context: Context): ActivityFeed = instance ?: synchronized(this) {
            instance ?: ActivityFeed(context.applicationContext).also { instance = it }
        }
    }
}

