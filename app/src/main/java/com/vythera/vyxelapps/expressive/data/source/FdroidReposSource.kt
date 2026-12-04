package com.vythera.vyxelapps.expressive.data.source

import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import java.io.File

/**
 * The developers' own F-Droid repositories, read as one source.
 *
 * This is the list Droid-ify and Neo Store switch on by default, minus the ones that
 * no longer answer (Bromite, Cromite, DivestOS, Briar and NetHunter all returned
 * nothing when this list was last checked). Every entry here is run by the project
 * that makes the app, so the APK is signed by the developer — the reason people add
 * these repos rather than waiting for f-droid.org to rebuild.
 *
 * Each repo keeps its own cached index and syncs on its own, so one repo being down
 * costs its apps and nothing else. A package listed in more than one keeps the entry
 * from the repo listed first below, which is always the maintainer's.
 */
class FdroidReposSource(cacheDir: File) : AppSource {

    override val id: SourceId = SourceId.Repos

    private val repos: List<FdroidRepoSource> = REPOS.map { (label, url) ->
        FdroidRepoSource(
            id = SourceId.Repos,
            repoUrl = url,
            cacheDir = cacheDir,
            // Developer repos publish a few times a week at most.
            ttlMillis = 24 * 60 * 60 * 1000L,
            cacheKey = "repo-" + label.lowercase().replace(Regex("[^a-z0-9]+"), "-"),
            label = label,
        )
    }

    /** Coarse sync progress, as whole repos completed out of all of them. */
    var onProgress: ((Float, String) -> Unit)? = null

    /** Every repo's apps, merged. Throws only when not a single repo answered. */
    suspend fun catalog(forceRefresh: Boolean = false): List<AppItem> = supervisorScope {
        var done = 0
        val results = repos.mapIndexed { index, repo ->
            async {
                val result = runCatching { repo.catalog(forceRefresh) }
                synchronized(this@FdroidReposSource) {
                    done++
                    onProgress?.invoke(done.toFloat() / repos.size, REPOS[index].first)
                }
                result
            }
        }.awaitAll()
        val merged = results.flatMap { it.getOrDefault(emptyList()) }.distinctBy { it.dedupeKey }
        if (merged.isEmpty()) {
            results.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
        }
        merged
    }

    override suspend fun featured(): List<AppItem> =
        catalog().filter { it.iconUrl != null && it.summary.isNotBlank() }
            .sortedByDescending { it.updatedAt }

    override suspend fun search(query: String): List<AppItem> {
        if (query.isBlank()) return emptyList()
        return catalog().asSequence()
            .mapNotNull { item ->
                val score = relevanceScore(
                    name = item.name,
                    packageName = item.packageName,
                    summary = item.summary,
                    description = item.description,
                    categories = item.categories,
                    query = query,
                )
                if (score > 0) item to score else null
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .toList()
    }

    override suspend fun listing(order: Listing): List<AppItem> {
        val pool = featured()
        return when (order) {
            Listing.Featured -> pool.sortedByDescending { it.screenshots.size }
            Listing.Trending -> pool.sortedByDescending { it.addedAt }
            // Was the raw pool, so "Recently updated" showed the repos in index order.
            Listing.Recent -> recentOrder(pool)
        }
    }

    companion object {
        /** Label to repo URL. Order is precedence when two repos carry one package. */
        val REPOS: List<Pair<String, String>> = listOf(
            "Bitwarden" to "https://mobileapp.bitwarden.com/fdroid/repo",
            "NewPipe" to "https://archive.newpipe.net/fdroid/repo",
            "microG" to "https://microg.org/fdroid/repo",
            "Guardian Project" to "https://guardianproject.info/fdroid/repo",
            "Molly" to "https://molly.im/fdroid/foss/fdroid/repo",
            "Session" to "https://fdroid.getsession.org/fdroid/repo",
            "Threema" to "https://releases.threema.ch/fdroid/repo",
            "SchildiChat" to "https://s2.spiritcroc.de/fdroid/repo",
            "Fedilab" to "https://fdroid.fedilab.app/repo",
            "KDE" to "https://cdn.kde.org/android/stable-releases/fdroid/repo",
            "CalyxOS" to "https://calyxos.gitlab.io/calyx-fdroid-repo/fdroid/repo",
            "Collabora Office" to "https://www.collaboraoffice.com/downloads/fdroid/repo",
            "RetroArch" to "https://fdroid.libretro.com/repo",
            "Cake Wallet" to "https://fdroid.cakelabs.com/repo",
        )
    }
}
