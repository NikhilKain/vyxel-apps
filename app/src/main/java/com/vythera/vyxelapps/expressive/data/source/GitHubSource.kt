package com.vythera.vyxelapps.expressive.data.source

import com.vythera.vyxelapps.expressive.core.net.HttpException
import com.vythera.vyxelapps.expressive.core.net.Net
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GitHub releases as an app source.
 *
 * Resolving every repo's latest release up-front would burn the (60 req/hour)
 * unauthenticated rate limit within a single screen, so the list view shows repos
 * and [resolve] fetches the actual APK only when the user opens one. Supplying a
 * personal access token in Settings raises the ceiling to 5000 req/hour.
 */
class GitHubSource(
    private val tokenProvider: () -> String? = { null },
    /** Invoked when GitHub rejects the configured token, so the UI can say so. */
    private val onTokenRejected: () -> Unit = {},
) : AppSource {

    override val id = SourceId.GitHub

    private data class CachedQuery(val savedAt: Long, val items: List<AppItem>)
    private val queryCache = LinkedHashMap<String, CachedQuery>()

    private val releaseCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, AppItem>>()

    /** Set once a token has been rejected, so we stop resending a known-bad one. */
    @Volatile
    private var tokenIsBad = false

    private fun headers(token: String?): Map<String, String> = buildMap {
        put("Accept", "application/vnd.github+json")
        put("X-GitHub-Api-Version", "2022-11-28")
        token?.let { put("Authorization", "Bearer $it") }
    }

    private fun activeToken(): String? {
        if (tokenIsBad) return null
        // The shared copy covers the case where the token was typed into Classic
        // Settings instead — one token, whichever shell the user entered it in.
        val own = tokenProvider().orEmpty()
        return com.vythera.vyxelapps.api.GitHubToken.effective(own).takeIf { it.isNotBlank() }
    }

    /**
     * GET that survives a bad token.
     *
     * An expired or mistyped PAT makes GitHub return 401 for every request, which
     * would otherwise take the whole source offline even though anonymous access
     * still works fine. On a 401 the request is retried without credentials and the
     * token is flagged so the user can fix it.
     */
    private suspend fun get(url: String, retries: Int = 3): String {
        val token = activeToken()
        if (token == null) return Net.getString(url, headers(null), retries)
        return try {
            Net.getString(url, headers(token), retries)
        } catch (e: HttpException) {
            if (e.code != 401) throw e
            tokenIsBad = true
            onTokenRejected()
            Net.getString(url, headers(null), retries)
        }
    }

    /** Called when the user saves a new token, so a previous rejection is forgotten. */
    fun onTokenChanged() {
        tokenIsBad = false
        synchronized(queryCache) { queryCache.clear() }
    }

    override suspend fun featured(): List<AppItem> = query(
        "topic:android-app+stars:%3E200&sort=stars&order=desc&per_page=40",
        filterNoise = true,
    )

    /**
     * Trending is what this season made popular — Android app repos created in the
     * last four months, by stars. Recently updated is what was pushed in the last
     * three weeks among repos with a following, newest push first. Both are GitHub's
     * own searches rather than a reshuffle of the featured page.
     */
    override suspend fun listing(order: Listing): List<AppItem> = when (order) {
        Listing.Featured -> emptyList()
        Listing.Trending -> query(
            "topic:android-app+created:%3E${daysAgo(120)}&sort=stars&order=desc&per_page=40",
            filterNoise = true,
        )
        Listing.Recent -> query(
            "topic:android-app+stars:%3E50+pushed:%3E${daysAgo(21)}" +
                "&sort=updated&order=desc&per_page=40",
            filterNoise = true,
        )
    }

    override suspend fun search(query: String): List<AppItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        // A pasted link or a bare owner/repo names one repository, so it is fetched
        // directly. Search alone never returned a fork, and took a link as words, so
        // a link to an app with releases found nothing at all.
        val link = REPO_LINK.find(q)?.let { "${it.groupValues[1]}/${it.groupValues[2].removeSuffix(".git")}" }
        val named = link ?: q.trimEnd('/').takeIf { BARE_REPO.matches(it) }
        val direct = named?.let { lookup(it) }
        // Everything else is searched by the repo's name rather than by the link.
        val text = if (named != null && (direct != null || link != null)) named.substringAfter('/') else q
        val encoded = java.net.URLEncoder.encode(text, "UTF-8")
        // One request, not two: the previous topic-constrained query plus fallback
        // burned two of the ten searches a minute that anonymous callers get.
        // Ranking happens locally, so a broad query costs nothing in quality.
        // Forks are included: a maintained fork is often the app people want, and
        // [query] drops the copies nobody uses by their star count.
        val found = try {
            query(
                "$encoded+fork:true&sort=stars&order=desc&per_page=30",
                filterNoise = false,
                retries = 1,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (direct == null) throw e
            emptyList()
        }
        return listOfNotNull(direct) + found.filterNot { it.id == direct?.id }
    }

    private val repoCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, AppItem?>>()

    /** One repository by "owner/repo", or null when it does not exist or cannot be reached. */
    private suspend fun lookup(repo: String): AppItem? {
        val key = repo.lowercase()
        repoCache[key]?.takeIf { System.currentTimeMillis() - it.first < 10 * 60_000L }?.let { return it.second }
        val item = try {
            Net.decodeOrNull<GhRepo>(get("https://api.github.com/repos/$repo", retries = 1))?.toAppItem()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: HttpException) {
            // Only a 404 is remembered: a rate limit or an outage says nothing about the repo.
            if (e.code != 404) return null
            null
        } catch (_: Exception) {
            return null
        }
        if (repoCache.size >= 64) repoCache.clear()
        repoCache[key] = System.currentTimeMillis() to item
        return item
    }

    private suspend fun query(
        rawQuery: String,
        filterNoise: Boolean,
        retries: Int = 3,
    ): List<AppItem> {
        val key = "$filterNoise:$rawQuery"
        synchronized(queryCache) {
            queryCache[key]?.takeIf {
                System.nanoTime() - it.savedAt < 60_000_000_000L
            }?.let { return it.items }
        }
        val bucket = com.vythera.vyxelapps.api.GitHubRateLimit.buckets.value["search"]
        if (bucket != null && bucket.remaining == 0 && !bucket.isExpired()) {
            throw HttpException(429, "https://api.github.com/search/repositories")
        }
        val body = get("https://api.github.com/search/repositories?q=$rawQuery", retries)
        val parsed = Net.decodeOrNull<GhSearch>(body) ?: return emptyList()
        val items = parsed.items
            .filter { !filterNoise || looksLikeAndroidApp(it.name, it.description, it.topics) }
            .filter { !it.fork || it.stars >= MIN_FORK_STARS }
            .map { it.toAppItem() }
        synchronized(queryCache) {
            queryCache[key] = CachedQuery(System.nanoTime(), items)
            while (queryCache.size > 32) queryCache.remove(queryCache.keys.first())
        }
        return items
    }

    override suspend fun resolve(item: AppItem): AppItem {
        // Either URL may be the repo, in any of the spellings people paste — the CDN
        // index puts it in `homepage` and leaves the source-code field empty.
        val repo = repoPath(item.sourceCodeUrl) ?: repoPath(item.website) ?: return item
        releaseCache[repo]?.takeIf {
            System.currentTimeMillis() - it.first < 60_000L &&
                (item.version.isNullOrBlank() || item.version.removePrefix("v") == it.second.version?.removePrefix("v"))
        }?.second?.let { cached ->
            return item.copy(version = cached.version, downloadUrl = cached.downloadUrl,
                sizeBytes = cached.sizeBytes, changelog = cached.changelog,
                updatedAt = cached.updatedAt, needsReleaseLookup = false)
        }

        val body = runCatching {
            get("https://api.github.com/repos/$repo/releases/latest")
        }.getOrElse { return item }

        val release = Net.decodeOrNull<GhRelease>(body) ?: return item
        val asset = pickBestApk(release.assets.map { ReleaseAsset(it.name, it.url, it.size) })

        val resolved = item.copy(
            version = release.tagName?.removePrefix("v") ?: item.version,
            downloadUrl = asset?.url,
            sizeBytes = asset?.size ?: 0L,
            changelog = release.body?.take(4000) ?: item.changelog,
            updatedAt = release.publishedAt.isoToEpochMillis().takeIf { it > 0 } ?: item.updatedAt,
            sourceCodeUrl = item.sourceCodeUrl ?: "https://github.com/$repo",
            needsReleaseLookup = false,
        )
        if (releaseCache.size >= 128) releaseCache.clear()
        releaseCache[repo] = System.currentTimeMillis() to resolved
        return resolved
    }

    /** "owner/repo" from a GitHub URL, or null if it is not one. */
    private fun repoPath(url: String?): String? {
        val trimmed = url?.trim()?.removeSuffix("/")?.removeSuffix(".git") ?: return null
        val match = REPO_URL.find(trimmed) ?: return null
        return "${match.groupValues[1]}/${match.groupValues[2]}"
    }

    private fun GhRepo.toAppItem(): AppItem = AppItem(
        id = "${SourceId.GitHub.name}:$fullName",
        source = SourceId.GitHub,
        name = name,
        summary = description.orEmpty().take(240),
        description = description.orEmpty(),
        iconUrl = owner?.iconUrl,
        author = owner?.login,
        license = license?.spdxId,
        categories = topics.take(6),
        stars = stars,
        forks = forks,
        updatedAt = pushedAt.isoToEpochMillis(),
        // When the repo was created: what "new apps" sorts by. Codeberg and GitLab already set it.
        addedAt = createdAt.isoToEpochMillis(),
        website = homepage?.takeIf { it.isNotBlank() },
        sourceCodeUrl = htmlUrl,
        needsReleaseLookup = true,
    )

    /** http or https, with or without www — the owner and repo are the first two segments. */
    private val REPO_URL = Regex("""^https?://(?:www\.)?github\.com/([^/\s?#]+)/([^/\s?#]+)""", RegexOption.IGNORE_CASE)

    /** A repo link as people paste it into search, with or without the scheme. */
    private val REPO_LINK = Regex("""^(?:https?://)?(?:www\.)?github\.com/([^/\s?#]+)/([^/\s?#]+)""", RegexOption.IGNORE_CASE)

    /** "owner/repo" typed on its own. */
    private val BARE_REPO = Regex("""[A-Za-z0-9-]+/[A-Za-z0-9._-]+""")

    /** A fork with fewer stars than this is a personal copy rather than an app people use. */
    private val MIN_FORK_STARS = 10

    // ------------------------------------------------------------------ dtos

    @Serializable
    private data class GhSearch(val items: List<GhRepo> = emptyList())

    @Serializable
    private data class GhRepo(
        val name: String = "",
        @SerialName("full_name") val fullName: String = "",
        val description: String? = null,
        @SerialName("stargazers_count") val stars: Int = 0,
        // Feeds the trust score via AppItem.forks; see the note there.
        @SerialName("forks_count") val forks: Int = 0,
        val fork: Boolean = false,
        @SerialName("html_url") val htmlUrl: String = "",
        @SerialName("pushed_at") val pushedAt: String? = null,
        @SerialName("created_at") val createdAt: String? = null,
        val homepage: String? = null,
        val owner: GhOwner? = null,
        val license: GhLicense? = null,
        val topics: List<String> = emptyList(),
    )

    @Serializable
    private data class GhOwner(
        val login: String = "",
        @SerialName("avatar_url") val avatarUrl: String? = null,
        /** "User" or "Organization" — see [iconUrl]. */
        val type: String = "",
    ) {
        /**
         * An organisation's avatar is a brand mark and passes for an app icon.
         * A user's avatar is a photograph of a person, and a grid mixing app
         * icons with contributors' selfies reads as a scraper, not a catalogue.
         * Returning null lets AppIcon draw its generated monogram instead.
         */
        /**
         * Shown as-is, owner or organisation alike.
         *
         * Filtering personal avatars left the grid almost entirely monograms —
         * most Android projects are published by individuals, not orgs — which
         * was consistent but duller and less recognisable. The monogram remains
         * the fallback for entries that genuinely carry no artwork.
         */
        val iconUrl: String?
            get() = avatarUrl?.takeIf { it.isNotBlank() }
    }

    @Serializable
    private data class GhLicense(@SerialName("spdx_id") val spdxId: String? = null)

    @Serializable
    private data class GhRelease(
        @SerialName("tag_name") val tagName: String? = null,
        val body: String? = null,
        @SerialName("published_at") val publishedAt: String? = null,
        val assets: List<GhAsset> = emptyList(),
    )

    @Serializable
    private data class GhAsset(
        val name: String = "",
        @SerialName("browser_download_url") val url: String = "",
        val size: Long = 0L,
    )
}
