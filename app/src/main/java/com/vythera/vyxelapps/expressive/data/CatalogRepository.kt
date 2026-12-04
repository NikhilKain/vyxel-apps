package com.vythera.vyxelapps.expressive.data

import android.content.Context
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.AppRail
import com.vythera.vyxelapps.expressive.data.model.Platform
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.model.SourceState
import com.vythera.vyxelapps.expressive.data.source.AppSource
import com.vythera.vyxelapps.expressive.data.source.FdroidReposSource
import com.vythera.vyxelapps.expressive.data.source.TapTapSource
import com.vythera.vyxelapps.expressive.data.source.CdnSource
import com.vythera.vyxelapps.expressive.data.source.CodebergSource
import com.vythera.vyxelapps.expressive.data.source.FdroidRepoSource
import com.vythera.vyxelapps.expressive.data.source.FlathubSource
import com.vythera.vyxelapps.expressive.data.source.GitHubSource
import com.vythera.vyxelapps.expressive.data.source.GitLabSource
import com.vythera.vyxelapps.expressive.data.source.AptoideSource
import com.vythera.vyxelapps.expressive.data.source.ApkMirrorSource
import com.vythera.vyxelapps.expressive.data.source.ApkPureSource
import com.vythera.vyxelapps.expressive.data.source.UptodownSource
import com.vythera.vyxelapps.expressive.data.source.AuroraSource
import com.vythera.vyxelapps.expressive.data.source.ModuleRepoFormat
import com.vythera.vyxelapps.expressive.data.source.ModuleRepoSource
import com.vythera.vyxelapps.expressive.data.source.WingetSource
import com.vythera.vyxelapps.expressive.data.source.SearchDoc
import com.vythera.vyxelapps.expressive.data.source.normalizeText
import com.vythera.vyxelapps.expressive.data.source.relevanceScore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.vythera.vyxelapps.expressive.core.net.Net
import com.vythera.vyxelapps.expressive.data.offline.OfflineCatalog
import java.io.File

/**
 * Fans requests out to every enabled source and merges the results.
 *
 * Sources are always awaited independently: a rate-limited GitHub or an unreachable
 * mirror degrades to a single empty rail with an error chip rather than failing the
 * whole screen.
 */
class CatalogRepository(
    context: Context,
    private val settingsStore: SettingsStore,
) {

    private val cacheDir = File(context.cacheDir, "catalog").apply { mkdirs() }

    private companion object {
        const val TAG = "VyxelCatalog"

        /** Below this a rail looks broken rather than curated, so it is dropped. */
        const val MIN_RAIL_ITEMS = 4

        /**
         * Below this the published module catalogue is treated as missing.
         *
         * A handful of entries means the build partially failed or the file is a
         * placeholder, and scraping live is better than showing a stub.
         */
        const val MIN_CDN_MODULES = 50

        val REPO_URL_HOSTS = setOf("github.com", "gitlab.com", "codeberg.org")

        /** "owner/repo" typed into search on its own. */
        val BARE_REPO = Regex("""[a-z0-9-]+/[a-z0-9._-]+""")

        /**
         * Purpose-based sections, matched against each source's own category
         * vocabulary. Deliberately few: six sections a reader can hold in their
         * head beats sixteen they scroll past.
         */
        val CATEGORY_RAILS: List<Triple<String, String, (List<String>) -> Boolean>> = listOf(
            Triple("Privacy & security", "Keep your data yours") { c: List<String> ->
                c.any { it.contains("security") || it.contains("privacy") }
            },
            Triple("Media & players", "Music, video and podcasts") { c: List<String> ->
                c.any {
                    it.contains("multimedia") || it.contains("music") ||
                        it.contains("video") || it.contains("audio")
                }
            },
            Triple("Reading & writing", "Notes, readers and documents") { c: List<String> ->
                c.any {
                    it.contains("writing") || it.contains("reading") ||
                        it.contains("book") || it.contains("note")
                }
            },
            Triple("Internet & messaging", "Browsers, chat and feeds") { c: List<String> ->
                c.any {
                    it.contains("internet") || it.contains("browser") ||
                        it.contains("messaging") || it.contains("social")
                }
            },
            Triple("Getting things done", "Calendars, tasks and money") { c: List<String> ->
                c.any {
                    it.contains("time") || it.contains("money") ||
                        it.contains("productivity") || it.contains("finance")
                }
            },
            Triple("Games", "Something to play") { c: List<String> ->
                c.any { it.contains("game") || it.contains("emulator") }
            },
        )

        /** Hard ceiling per source per search, so one hung endpoint can't stall it. */
        const val SEARCH_TIMEOUT_MS = 5_000L

        /** A source synced more recently than this is skipped by an unforced sync. */
        const val SYNC_FRESH_MS = 20L * 60 * 60 * 1000

        /** Sources whose listing is read from the GitHub API and spends its quota. */
        val GITHUB_BOUND = setOf(SourceId.GitHub)

        /**
         * Requests a background sync must leave untouched. The anonymous budget is
         * 60 an hour; this keeps half of it for the user opening the app.
         */
        const val GITHUB_RESERVE = 30

        /**
         * The ceiling for a source that timed out on the previous query.
         *
         * Twelve seconds was the same budget for every source on every keystroke, and
         * the spinner ran until the slowest one spent it — so a search that had its
         * answer on screen in 300ms still read as "searching" for another eleven
         * seconds. A source that has just proved it is slow gets a much shorter rope
         * on the next query rather than holding the whole search open again.
         */
        const val SEARCH_RETRY_TIMEOUT_MS = 1_500L

        /** How many recent queries to keep answers for, for instant re-search. */
        const val SEARCH_MEMO_SIZE = 24

        /**
         * Sources with no counterpart in Classic's `AppSource` enum.
         *
         * Classic's engine covers the original seven; these are Expressive's own, and
         * so are the ones its search tab would otherwise never show. Keep in step with
         * [SourceId] — a new source that Classic does not know about belongs here or
         * it will be unsearchable.
         */
        val EXPRESSIVE_ONLY = listOf(
            SourceId.Aptoide,
            SourceId.ApkPure,
            SourceId.Uptodown,
            SourceId.ApkMirror,
            SourceId.Aurora,

            SourceId.MagiskAlt,
            SourceId.Googlers,
            SourceId.XposedRepo,
            SourceId.MagiskLegacy,
        )

        val ANDROID_HINTS = listOf(
            "android", "apk", "kotlin", "jetpack", "compose", "material you",
            "fdroid", "f-droid", "mobile app", "phone",
        )
    }

    /** True once GitHub has rejected the configured token. */
    private val _githubTokenRejected = MutableStateFlow(false)
    val githubTokenRejected: StateFlow<Boolean> = _githubTokenRejected.asStateFlow()

    @Volatile
    private var githubToken: String = ""

    val fdroid = FdroidRepoSource(
        id = SourceId.FDroid,
        repoUrl = "https://f-droid.org/repo",
        cacheDir = cacheDir,
    )

    val izzy = FdroidRepoSource(
        id = SourceId.IzzyOnDroid,
        repoUrl = "https://apt.izzysoft.de/fdroid/repo",
        cacheDir = cacheDir,
    )

    private val flathub = FlathubSource()

    /** The developers' own repos — the Droid-ify / Neo Store default set. */
    val devRepos = FdroidReposSource(cacheDir)

    /** Tier 1 in front of every live source. See [CdnSource]. */
    private val cdn = CdnSource(context)

    private val github = GitHubSource(
        tokenProvider = { com.vythera.vyxelapps.api.GitHubToken.effective(githubToken) },
        onTokenRejected = { _githubTokenRejected.value = true },
    )



    private val aptoide = AptoideSource()

    /** Also asked by package when a page needs a file; see [findByPackage]. */
    private val apkPure = ApkPureSource()

    private val sources: Map<SourceId, AppSource> = mapOf(
        SourceId.FDroid to fdroid,
        SourceId.IzzyOnDroid to izzy,
        SourceId.Repos to devRepos,
        SourceId.TapTap to TapTapSource(),
        SourceId.GitHub to github,
        SourceId.GitLab to GitLabSource(),
        SourceId.Codeberg to CodebergSource(),
        SourceId.Flathub to flathub,
        SourceId.WinGet to WingetSource(),
        SourceId.Aurora to AuroraSource(),
        SourceId.Aptoide to aptoide,
        SourceId.ApkPure to apkPure,
        SourceId.Uptodown to UptodownSource(),
        SourceId.ApkMirror to ApkMirrorSource(com.vythera.vyxelapps.expressive.data.source.ApkMirrorApi(
            key = { ApkMirrorKeyStore(context).read() }, sdk = android.os.Build.VERSION.SDK_INT,
            abi = android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a")),
        // Root modules, from the two indexes that publish real metadata. Same
        // sources Modex reads, so the two apps describe a module identically.
        SourceId.MagiskAlt to ModuleRepoSource(
            id = SourceId.MagiskAlt,
            indexUrl = "https://raw.githubusercontent.com/Magisk-Modules-Alt-Repo/json/main/modules.json",
            format = ModuleRepoFormat.ALT_REPO,
        ),
        SourceId.Googlers to ModuleRepoSource(
            id = SourceId.Googlers,
            indexUrl = "https://raw.githubusercontent.com/Googlers-Repo/gmr/master/json/modules.json",
            format = ModuleRepoFormat.MMRL,
        ),
        // The orgs. These carry the thousand-plus modules the curated indexes
        // don't, and share the GitHub token so a user who set one gets the
        // higher rate limit here too.
        SourceId.XposedRepo to ModuleRepoSource(
            id = SourceId.XposedRepo,
            indexUrl = "",
            format = ModuleRepoFormat.GITHUB_ORG,
            org = "Xposed-Modules-Repo",
            familyHint = "LSPosed",
            tokenProvider = { com.vythera.vyxelapps.api.GitHubToken.effective(githubToken) },
        ),
        SourceId.MagiskLegacy to ModuleRepoSource(
            id = SourceId.MagiskLegacy,
            indexUrl = "",
            format = ModuleRepoFormat.GITHUB_ORG,
            org = "Magisk-Modules-Repo",
            familyHint = "Magisk",
            tokenProvider = { com.vythera.vyxelapps.api.GitHubToken.effective(githubToken) },
        ),
    )

    private val _states = MutableStateFlow<Map<SourceId, SourceState>>(
        SourceId.entries.associateWith { SourceState.Idle }
    )
    val states: StateFlow<Map<SourceId, SourceState>> = _states.asStateFlow()

    init {
        // Surface index sync progress on the Sources screen.
        fdroid.onProgress = { p, note -> setState(SourceId.FDroid, SourceState.Loading(p, note)) }
        izzy.onProgress = { p, note -> setState(SourceId.IzzyOnDroid, SourceState.Loading(p, note)) }
        devRepos.onProgress = { p, note -> setState(SourceId.Repos, SourceState.Loading(p, note)) }
    }

    fun updateToken(token: String) {
        if (token == githubToken) return
        val previous = githubToken
        githubToken = token
        // Published so Classic's client authenticates with it too. The two shells store
        // their settings separately, and a token entered in only one of them used to
        // leave half the app's GitHub calls anonymous.
        if (token.isNotBlank()) {
            com.vythera.vyxelapps.api.GitHubToken.publish(token)
        } else {
            com.vythera.vyxelapps.api.GitHubToken.withdraw(previous)
        }
        // A newly entered token deserves a fresh attempt even if the last one failed.
        _githubTokenRejected.value = false
        github.onTokenChanged()
        // The quota meter's readings belong to the token that earned them; a different
        // token has a different ceiling entirely.
        com.vythera.vyxelapps.api.GitHubRateLimit.reset()
    }

    fun source(id: SourceId): AppSource? = sources[id]

    /**
     * Records one source's state.
     *
     * `update` rather than an assignment: every enabled source reports from its own
     * coroutine, and a read-modify-write on `value` lets two of them interleave —
     * both copy the map, both write, and the slower write silently drops the faster
     * one's entry. That is why the search-only and heavy-crawl sources, which set
     * their state once and synchronously before the live sources are launched, sat
     * on "Waiting to sync" forever: their entry was overwritten by a copy taken
     * before it landed. `update` retries on conflict, so no report is lost.
     */
    private fun setState(id: SourceId, state: SourceState) {
        _states.update { current -> current + (id to state) }
    }

    /** Order rails appear in once they've loaded, regardless of who finishes first. */
    private val railOrder = listOf(
        SourceId.FDroid, SourceId.IzzyOnDroid, SourceId.Repos, SourceId.GitHub,
        SourceId.Aptoide, SourceId.TapTap, SourceId.Codeberg, SourceId.GitLab,
        SourceId.Aurora, SourceId.Flathub, SourceId.WinGet,
    )

    fun railRank(id: SourceId): Int =
        railOrder.indexOf(id).takeIf { it >= 0 } ?: railOrder.size

    /**
     * Emits each source's rail the moment that source finishes.
     *
     * Awaiting all of them before showing anything meant the F-Droid index — a
     * ~12 MB download plus a full parse — held up the five sources that had already
     * returned in under a second. Now the screen fills in progressively.
     */
    fun loadHomeStreaming(enabled: Set<SourceId>): Flow<AppRail> = channelFlow {
        // Which sources the CDN already covered.
        //
        // Codeberg and GitLab hand out sporadic 502/503/504s under load, and when the
        // live call finally gave up the source was marked Failed — painting a red
        // "Server returned 503 · Try Again" chip directly above a rail the CDN had
        // already populated. The rail worked; only the banner said otherwise. A live
        // failure is only worth reporting when it actually left the user with nothing.
        val cdnCovered = java.util.Collections.synchronizedSet(mutableSetOf<SourceId>())

        // Tier 1: one request to the CDN fills every rail at once. Rails are keyed by
        // source downstream, so when a live source answers it replaces its own CDN
        // rail in place rather than appending a duplicate.
        launch {
            val started = System.currentTimeMillis()
            val grouped: Map<SourceId, List<AppItem>> =
                runCatching { cdn.byOriginalSource() }.getOrElse { error ->
                    android.util.Log.w(TAG, "CDN failed: ${error.message}")
                    emptyMap()
                }
            if (grouped.isNotEmpty()) {
                android.util.Log.i(
                    TAG,
                    "CDN: ${grouped.values.sumOf { it.size }} items across " +
                        "${grouped.size} sources in ${System.currentTimeMillis() - started}ms"
                )
            }
            // Keep the parsed index for the search path — it is already in memory
            // here, and re-reading it from disk per keystroke is what made search
            // feel slow.
            if (grouped.isNotEmpty()) warmIndex = grouped.values.flatten()

            grouped.forEach { (id, items) ->
                if (id in enabled && items.isNotEmpty()) {
                    cdnCovered += id
                    send(railFor(id, items.sortedByDescending { it.stars }.take(120)))
                }
            }
        }

        // Tier 2: the live sources, which carry what the index build can't.
        enabled.forEach { id ->
            // Neither search-only nor heavy-crawl sources are asked for a rail.
            // Calling them here would spend requests every launch on a list that is
            // then discarded — and for the module orgs that is a dozen of them.
            if (id.scanOnly) {
                setState(id, SourceState.ScanOnly)
                return@forEach
            }
            if (id.searchOnly || id.heavyCrawl) {
                setState(id, SourceState.SearchOnly)
                return@forEach
            }
            launch {
                setState(id, SourceState.Loading())
                val started = System.currentTimeMillis()
                runCatching { sources[id]?.featured().orEmpty() }
                    .onSuccess { items ->
                        android.util.Log.i(
                            TAG,
                            "${id.name}: ${items.size} items in ${System.currentTimeMillis() - started}ms"
                        )
                        setState(id, SourceState.Ready(items.size, System.currentTimeMillis()))
                        if (items.isNotEmpty()) send(railFor(id, items))
                        // Every rail the home screen loads is also kept, at no extra
                        // request: a partial write, which adds and refreshes rows but
                        // never prunes — only a full sync knows what has gone.
                        if (offlineEnabled && items.isNotEmpty()) {
                            withContext(Dispatchers.IO) {
                                runCatching { offline.write(id, items, complete = false) }
                            }
                        }
                    }
                    .onFailure {
                        android.util.Log.w(TAG, "${id.name} failed: ${it.javaClass.simpleName}: ${it.message}")
                        // Report the failure only if it left the rail empty. When the
                        // CDN already covered this source the user has working content
                        // and does not need to be told an upstream we also asked was
                        // briefly unavailable.
                        // Offline, or the source is down: the saved copy stands in, so
                        // the rail is still there and still opens.
                        val saved = if (offlineEnabled && id !in cdnCovered) {
                            withContext(Dispatchers.IO) { offline.bySource(id) }
                        } else emptyList()
                        if (saved.isNotEmpty()) {
                            send(railFor(id, saved))
                            setState(id, SourceState.Ready(saved.size, offline.syncedAt(id)))
                        } else if (id in cdnCovered) {
                            setState(id, SourceState.Ready(0, System.currentTimeMillis()))
                        } else {
                            setState(id, SourceState.Failed(it.friendlyMessage()))
                        }
                    }
            }
        }
    }
        // Same trap as the search path: `channelFlow` children inherit the
        // collector's context, so mapping and grouping the CDN's 5000 entries ran on
        // the main thread and froze the first frames of every launch.
        .flowOn(Dispatchers.Default)

    private fun railFor(id: SourceId, items: List<AppItem>): AppRail = when (id) {
        SourceId.FDroid ->
            AppRail("Fresh on F-Droid", "Just updated in the main repo", id, items)
        SourceId.IzzyOnDroid ->
            AppRail("IzzyOnDroid picks", "Built straight from upstream", id, items)
        SourceId.Repos ->
            AppRail("From the developers' repos", "Signed by the people who make them", id, items)
        SourceId.TapTap ->
            AppRail("Hot on TapTap", "The games people are playing now", id, items)
        SourceId.GitHub ->
            AppRail("Starred on GitHub", "Open-source apps by star count", id, items)
        SourceId.Codeberg ->
            AppRail("Made on Codeberg", "Community-run, no tracking", id, items)
        SourceId.GitLab ->
            AppRail("Over on GitLab", "Projects shipping release builds", id, items)
        SourceId.Flathub ->
            AppRail("Popular on Flathub", "For your Linux desktop", id, items)
        SourceId.WinGet ->
            AppRail("WinGet catalog", "For your Windows machine", id, items)
        SourceId.Aurora ->
            AppRail("From Aurora OSS", "The Play client and its siblings", id, items)
        SourceId.Aptoide ->
            AppRail("Popular on Aptoide", "Mainstream apps, TRUSTED only", id, items)
        // Never reach here — search-only, so they produce no rail — but the
        // compiler is right to insist every source has an answer.
        SourceId.ApkPure ->
            AppRail("APKPure", "Mainstream apps, signed by their makers", id, items)
        SourceId.Uptodown ->
            AppRail("Uptodown", "Found on Uptodown", id, items)
        SourceId.ApkMirror ->
            AppRail("APKMirror", "Found on APKMirror", id, items)
        // Both module repos also feed one merged "Root modules" section higher up
        // the page; these rails are the by-provenance view in the long tail.
        SourceId.MagiskAlt ->
            AppRail("Magisk Alt Repo", "Reviewed community modules", id, items)
        SourceId.Googlers ->
            AppRail("Googlers Repo", "Modules with full version history", id, items)
        SourceId.XposedRepo ->
            AppRail("Xposed Modules Repository", "Over a thousand LSPosed modules", id, items)
        SourceId.MagiskLegacy ->
            AppRail("Magisk Modules Repo", "The original, archived but installable", id, items)
    }

    /** Items for the hero carousel — the most presentable entries across all rails. */
    /**
     * Apps for the home hero carousel.
     *
     * Ranking alone made this a fixed list: the highest-starred entries in the
     * catalog barely move, so every launch showed the same handful of apps forever
     * and the carousel stopped being discovery. Classic solved this years ago by
     * shuffling a seeded pool, so the same approach applies here — rank down to a
     * pool of genuinely good candidates, then pick from it at random.
     *
     * [seed] is fixed for a given load so returning from an app detail doesn't
     * reshuffle the card the user was aiming for; only an actual refresh re-rolls.
     */
    fun heroPicks(rails: List<AppRail>, count: Int = 8, seed: Int = 0): List<AppItem> {
        val pool = rails.asSequence()
            .flatMap { it.items.asSequence() }
            .filter { it.iconUrl != null && it.summary.length > 20 }
            // Play stays out of the banner — and is left out of the pool here, not
            // filtered afterwards, so the carousel still fills from everything else
            // instead of shrinking to whatever survived.
            .distinctBy { it.dedupeKey }
            .sortedByDescending { it.stars.toLong() + it.installs / 1000L }
            // Wide enough that the picks visibly change between refreshes, tight
            // enough that everything in it still deserves the front page.
            .take(count * 8)
            .toList()
        return pool.shuffled(kotlin.random.Random(seed.toLong())).take(count)
    }

    /**
     * A rail of apps that are genuinely new, not merely freshly updated.
     *
     * Every source rail is ordered by *last updated*, which on a repo index is
     * dominated by routine version bumps — so the same well-established apps
     * surface again and again and nothing ever looks new. `added` is the first
     * publication date, which is a different question and a much better one for
     * discovery.
     *
     * Only the F-Droid-protocol sources report it; everything else leaves it at 0
     * and is skipped rather than being treated as ancient.
     */
    fun newlyLaunched(
        rails: List<AppRail>,
        count: Int = 24,
        withinDays: Long = 120,
        now: Long = System.currentTimeMillis(),
    ): AppRail? {
        val cutoff = now - withinDays * 24 * 60 * 60 * 1000L
        val items = rails.asSequence()
            .flatMap { it.items.asSequence() }
            .filter { it.addedAt in (cutoff + 1)..now }
            .filter { it.iconUrl != null && it.summary.isNotBlank() }
            .distinctBy { it.dedupeKey }
            .sortedByDescending { it.addedAt }
            .take(count)
            .toList()
        // A rail of two cards reads as a glitch rather than a section.
        if (items.size < MIN_RAIL_ITEMS) return null
        return AppRail(
            title = "Newly launched",
            subtitle = "First published in the last ${withinDays / 30} months",
            source = null,
            items = items,
        )
    }

    /**
     * Rails grouped by what an app is *for*, not where its file came from.
     *
     * "Fresh on F-Droid" / "Made on Codeberg" / "WinGet catalog" organise the page
     * by plumbing — which repository happened to serve the bytes. Nobody arrives
     * wanting a Codeberg app; they arrive wanting a podcast player. Source stays
     * useful as a filter and as the badge on each card, but it is a poor spine for
     * a storefront.
     *
     * Categories come from the sources' own metadata (F-Droid categories, GitHub
     * topics), so this needs no curation to stay current.
     */
    fun categoryRails(rails: List<AppRail>, minItems: Int = MIN_RAIL_ITEMS): List<AppRail> {
        val pool = rails.asSequence()
            .flatMap { it.items.asSequence() }
            .filter { it.platform == Platform.Android }
            .distinctBy { it.dedupeKey }
            .toList()

        return CATEGORY_RAILS.mapNotNull { (title, subtitle, match) ->
            val items = pool.asSequence()
                .filter { item -> match(item.categories.map { it.lowercase() }) }
                .sortedByDescending { it.stars.toLong() + it.installs / 1000L }
                .take(24)
                .toList()
            if (items.size < minItems) null
            else AppRail(title = title, subtitle = subtitle, source = null, items = items)
        }
    }

    /**
     * Apps that drive Shizuku, gathered into one rail.
     *
     * These are genuinely hard to find: they are scattered across every source, none
     * of the upstream indexes has a field for "needs Shizuku", and searching for the
     * word turns up Shizuku itself plus a pile of unrelated results. The detection is
     * text-based ([AppItem.usesShizuku]) rather than a curated list, which means it
     * stays current on its own — a new Shizuku app is in the rail the day its
     * description lands in an index, with no app update and nothing to maintain.
     *
     * A curated list — awesome-shizuku and the like — would raise precision further,
     * but that belongs in the CDN index as an extra field rather than baked into the
     * APK, so that corrections ship without a release.
     */
    fun shizukuRail(rails: List<AppRail>, minItems: Int = MIN_RAIL_ITEMS): AppRail? {
        val items = rails.asSequence()
            .flatMap { it.items.asSequence() }
            .filter { it.platform == Platform.Android }
            .filter { it.usesShizuku }
            .distinctBy { it.dedupeKey }
            .sortedByDescending { it.stars.toLong() + it.installs / 1000L }
            .take(24)
            .toList()
        if (items.size < minItems) return null
        return AppRail(
            title = "Works with Shizuku",
            subtitle = "Extra powers, no root",
            source = null,
            items = items,
        )
    }

    /**
     * Drops repeats so the same app is not shown over and over down the page.
     *
     * Rails come from independent sources that overlap heavily — a popular app is
     * typically on F-Droid *and* IzzyOnDroid *and* GitHub — and nothing previously
     * reconciled them, so scrolling the home screen meant meeting the same handful
     * of apps in rail after rail. Each app now appears once, in the highest-ranked
     * rail that carries it, which also gives the lower rails a reason to exist.
     *
     * [alreadyShown] lets the caller suppress what the hero carousel is already
     * displaying above the fold.
     */
    fun dedupeRails(rails: List<AppRail>, alreadyShown: Set<String> = emptySet()): List<AppRail> {
        val seen = HashSet(alreadyShown)
        return rails.mapNotNull { rail ->
            val kept = rail.items.filter { seen.add(it.dedupeKey) }
            // Deduping can gut a rail whose whole catalogue is covered upstream.
            // Showing a near-empty section is worse than omitting it.
            if (kept.size < MIN_RAIL_ITEMS) null else rail.copy(items = kept)
        }
    }

    /**
     * Cross-source search that publishes a re-ranked list every time a source
     * answers.
     *
     * Awaiting all sources meant every search ran at the speed of the slowest one —
     * Codeberg's repo search alone regularly takes 30-70s, so results the user could
     * have had in under a second sat behind it. Each source also gets a hard timeout
     * so a hung endpoint can never pin the query open.
     */
    /**
     * Answers to the last few queries, newest last.
     *
     * Two things get faster. Re-running a query — backspacing to it, coming back to
     * the search screen, tapping a recent term — is answered from RAM on the first
     * frame. And typing forward is too: "insta" is a prefix of "instagram", so the
     * results already gathered for "insta" are a legitimate first draft of the answer
     * for "instagram" and go on screen while the network is still being asked.
     */
    private val searchMemo = LinkedHashMap<String, List<AppItem>>()

    /** Sources that ran out of time on the previous query. */
    @Volatile
    private var slowSources: Set<SourceId> = emptySet()

    private fun memoFor(query: String): List<AppItem>? {
        val key = query.trim().lowercase()
        if (key.isEmpty()) return null
        synchronized(searchMemo) {
            searchMemo[key]?.let { return it }
            // Longest prefix of this query that has already been answered: its results
            // are a superset of the ones this query wants, so they are worth showing
            // while the real search runs.
            return searchMemo.entries
                .filter { key.startsWith(it.key) && it.value.isNotEmpty() }
                .maxByOrNull { it.key.length }
                ?.value
        }
    }

    private fun remember(query: String, results: List<AppItem>) {
        val key = query.trim().lowercase()
        if (key.isEmpty() || results.isEmpty()) return
        synchronized(searchMemo) {
            searchMemo.remove(key)
            searchMemo[key] = results
            while (searchMemo.size > SEARCH_MEMO_SIZE) {
                searchMemo.remove(searchMemo.keys.first())
            }
        }
    }

    fun searchStreaming(query: String, enabled: Set<SourceId>): Flow<List<AppItem>> = channelFlow {
        val gathered = mutableListOf<AppItem>()
        // A pasted repo link is matched by the repo's name everywhere but GitHub, which
        // needs the link itself to fetch that repository directly.
        val text = searchText(query)
        val lock = Mutex()
        docCache.clear()

        // Whatever a recent query already turned up, on the first frame.
        memoFor(query)?.let { remembered ->
            val hits = remembered.filter { it.source in enabled && it.matchesLoosely(text) }
            if (hits.isNotEmpty()) {
                lock.withLock {
                    gathered += hits
                    send(rank(gathered, query))
                }
            }
        }

        // The offline copy: an indexed lookup on disk, so it answers within a frame or
        // two, and it is the only answer at all without a connection.
        if (offlineEnabled) {
            launch(Dispatchers.IO) {
                val hits = offline.search(text, enabled)
                if (hits.isNotEmpty()) {
                    lock.withLock {
                        gathered += hits
                        send(rank(gathered, query))
                    }
                }
            }
        }

        // Answer from memory before touching disk or network.
        //
        // The home screen has already parsed the whole CDN index, so the answer to
        // most queries is sitting in RAM — waiting on file I/O and then on HTTP to
        // show it is what made typing feel laggy. This emits on the first frame
        // after a keystroke; everything below refines it.
        val warm = warmIndex
        if (warm.isNotEmpty()) {
            val hits = warm.asSequence()
                .filter { it.source in enabled }
                .filter { it.matchesLoosely(text) }
                .take(60)
                .toList()
            if (hits.isNotEmpty()) {
                lock.withLock {
                    gathered += hits
                    send(rank(gathered, query))
                }
            }
        }

        // The CDN index is already on disk, so it answers in milliseconds and gives
        // the user something to look at while the live APIs are still connecting.
        launch {
            val hits = runCatching { cdn.search(text) }.getOrDefault(emptyList())
                .filter { it.source in enabled }
            if (hits.isNotEmpty()) {
                lock.withLock {
                    gathered += hits
                    send(rank(gathered, query))
                }
            }
        }

        enabled.forEach { id ->
            // The module organisations sit out the main search box: enumerating a
            // thousand repos to answer one query would spend the whole GitHub budget
            // and bury the apps under LSPosed modules. They are reachable in full
            // from the Modules screen, which has its own search over the same data.
            if (id.heavyCrawl) return@forEach
            launch {
                // A source that overran on the last query is on a short leash for this
                // one. It is not dropped — it still gets asked, and if it has grown
                // quick again it answers inside the small budget and earns the full one
                // back.
                val onShortLeash = id in slowSources
                val budget =
                    if (onShortLeash) SEARCH_RETRY_TIMEOUT_MS else SEARCH_TIMEOUT_MS
                // The leash is for one query only, and is let out again whether or not
                // the source made it this time. Left latched, a source that can never
                // answer inside the short budget would be held to it for the rest of
                // the session and would drop out of search entirely — which is a far
                // worse outcome than the occasional slow query it was meant to avoid.
                if (onShortLeash) slowSources = slowSources - id
                var overran = false
                val items = runCatching {
                    withTimeout(budget) { sources[id]?.search(if (id == SourceId.GitHub) query else text).orEmpty() }
                }.getOrElse { error ->
                    if (error is kotlinx.coroutines.TimeoutCancellationException) {
                        overran = true
                    } else if (error is CancellationException) {
                        throw error
                    } else {
                        android.util.Log.w(TAG, "${id.name} search failed: ${error.message}")
                    }
                    emptyList()
                }
                if (overran && !onShortLeash) slowSources = slowSources + id
                if (items.isEmpty()) return@launch
                lock.withLock {
                    gathered += items
                    send(rank(gathered, query))
                    remember(query, gathered.toList())
                }
            }
        }
    }
        // Dedupe + scoring + sorting of several hundred items used to run on
        // whatever thread collected the flow — the main thread — and re-ran on every
        // source arrival. That, not the network, is what made typing feel glitchy.
        .flowOn(Dispatchers.Default)
        // The UI cannot render faster than it recomposes; when four sources land in
        // the same frame only the newest list matters.
        .conflate()

    /**
     * Every CDN entry the home load already parsed, kept for instant search.
     *
     * ~5000 items, populated once per home load and read on the search path. It
     * costs a few MB of heap and buys a search that answers before the keystroke
     * has finished animating.
     */
    @Volatile
    private var warmIndex: List<AppItem> = emptyList()

    /** The CDN index already in memory, limited to [enabled] sources; empty until the first home load. */
    fun loadedCatalog(enabled: Set<SourceId>): List<AppItem> = warmIndex.filter { it.source in enabled }

    /**
     * Cheap prefilter — any token is enough to be a candidate.
     *
     * Deliberately generous: [rank] applies the real coverage and spelling rules,
     * so anything this lets through that should not survive is dropped there. A
     * strict prefilter here would hide the very partial and misspelled queries the
     * scorer was rewritten to handle.
     */
    private fun AppItem.matchesLoosely(query: String): Boolean {
        val hay = "${name.lowercase()} ${packageName.orEmpty().lowercase()} " +
            summary.lowercase() + " " + categories.joinToString(" ").lowercase()
        return query.trim().lowercase()
            .split(' ')
            .filter { it.isNotBlank() }
            .any { hay.contains(it) }
    }

    /**
     * Normalised text per item, reused across every re-rank within a query.
     * Cleared when the query changes.
     */
    private val docCache = java.util.concurrent.ConcurrentHashMap<AppItem, SearchDoc>()

    private fun docFor(item: AppItem): SearchDoc = docCache.getOrPut(item) {
        SearchDoc.of(
            name = item.name,
            packageName = item.packageName,
            summary = item.summary,
            description = item.description,
            categories = item.categories,
            // Model-generated synonyms from the index build — the vocabulary an
            // app's own description never uses. See server/enrich.js.
            searchTerms = searchTerms[item.packageName ?: item.name].orEmpty(),
        )
    }

    /**
     * packageName -> search synonyms, generated once at index time.
     *
     * Fetched and cached on disk; absent simply means search behaves exactly as
     * it did before, so a failed fetch or a fresh install degrades to the plain
     * lexical scorer rather than to nothing.
     */
    @Volatile
    private var searchTerms: Map<String, List<String>> = emptyMap()

    private val termsFile = File(cacheDir, "search-terms.json")

    /**
     * Loads synonyms from disk, then refreshes them in the background.
     *
     * Deliberately not blocking: search must work on the first keystroke of a
     * cold start, with or without this.
     */
    suspend fun primeSearchTerms(baseUrl: String) = withContext(Dispatchers.IO) {
        if (searchTerms.isEmpty() && termsFile.exists()) {
            runCatching { searchTerms = parseTerms(termsFile.readText()) }
        }
        if (baseUrl.isEmpty()) return@withContext
        runCatching {
            val fresh = com.vythera.vyxelapps.expressive.core.net.Net
                .getString("${baseUrl.trimEnd('/')}/v1/search/terms")
            val parsed = parseTerms(fresh)
            if (parsed.isNotEmpty()) {
                searchTerms = parsed
                termsFile.writeText(fresh)
                android.util.Log.i(TAG, "search terms: ${parsed.size} apps enriched")
            }
        }.onFailure {
            android.util.Log.w(TAG, "search terms unavailable: ${it.message}")
        }
    }

    private fun parseTerms(raw: String): Map<String, List<String>> = buildMap {
        val root = org.json.JSONObject(raw)
        root.keys().forEach { key ->
            val arr = root.optJSONArray(key) ?: return@forEach
            val terms = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            if (terms.isNotEmpty()) put(key, terms)
        }
    }

    /** Deduplicates across sources, scores against the query, and orders the result. */
    /** "github.com/owner/repo" from any spelling of a repository URL; null for anything else. */
    private fun repoKey(url: String?): String? {
        val path = url?.trim()?.lowercase()?.substringAfter("://")?.removePrefix("www.")
            ?.substringBefore('#')?.substringBefore('?')?.trimEnd('/')?.removeSuffix(".git") ?: return null
        val parts = path.split('/')
        if (parts.size < 3 || parts[0] !in REPO_URL_HOSTS) return null
        return parts.take(3).joinToString("/")
    }

    /** "owner/repo" from a repo link typed into search, with or without the scheme. */
    private fun linkedRepo(query: String): String? {
        val q = query.trim()
        if (q.isEmpty() || q.any { it.isWhitespace() }) return null
        return repoKey(if ("://" in q) q else "https://$q")?.substringAfter('/')
    }

    /** The repository a query names: a link, or "owner/repo" typed on its own. */
    private fun queryRepo(query: String): String? =
        linkedRepo(query) ?: query.trim().trimEnd('/').lowercase().takeIf { BARE_REPO.matches(it) }

    /**
     * The words to match entries against. A link is searched by its repo's name:
     * as text, "https://github.com/…" matched every app mentioning GitHub.
     */
    private fun searchText(query: String): String = linkedRepo(query)?.substringAfterLast('/') ?: query

    /** Whether this entry is, or ships from, the repository [repo] ("owner/repo"). */
    private fun AppItem.isRepo(repo: String): Boolean =
        repoKey(sourceCodeUrl)?.substringAfter('/') == repo || repoKey(website)?.substringAfter('/') == repo

    fun rank(items: List<AppItem>, query: String): List<AppItem> {
        val target = queryRepo(query)
        val text = searchText(query)
        val seenPackages = HashSet<String>()
        val seenStorePackages = HashSet<String>()
        val seenRepoPackages = HashSet<String>()
        val seenNames = HashSet<String>()
        // Repositories a store listing already names as its source code. A bare
        // GitHub repo often has no package id (only its numeric repo id), so the
        // package check alone let AdAway show once from F-Droid and again from GitHub.
        val seenStoreRepos = HashSet<String>()
        val unique = ArrayList<AppItem>(items.size)

        // Walking in source-trust order means the copy that survives deduplication is
        // the curated one (F-Droid) rather than whichever git mirror answered first.
        // Within one source, a full entry beats the offline copy of it: the saved row
        // has no description, and whichever copy survives is the one a tap opens.
        items.sortedWith(
            compareBy<AppItem>({ sourceRank(it.source) }, { if (it.description.isEmpty()) 1 else 0 })
        ).forEach { item ->
            val packageKey = item.packageName?.lowercase()
            val nameKey = normalizeText(item.name)

            // A package id is an identity; a title is a coincidence.
            //
            // Same package, any source: the same app, so collapse it. Different
            // packages that merely share a title are *different apps* and must both
            // survive — the store is full of near-collisions. Searching "instagram"
            // returned neither Instagram nor the GitHub tool called "Instagram-",
            // because the repo sorts first on source trust, claimed the shared
            // normalised name, and silently ate the real app.
            //
            // Name matching still earns its keep for an entry with no package at all
            // — a bare GitHub repo alongside the F-Droid build of the same project —
            // which is exactly the case it was written for.
            // Two repositories shipping the same package are forks and both stay; a
            // repository and a store listing of the same package are one app.
            val duplicate = when {
                item.source.isRepoHost && !item.sourceCodeUrl.isNullOrBlank() ->
                    (packageKey != null && packageKey in seenStorePackages) ||
                        repoKey(item.sourceCodeUrl) in seenStoreRepos || !seenPackages.add(item.dedupeKey)
                packageKey != null -> packageKey in seenRepoPackages || !seenStorePackages.add(packageKey)
                else -> nameKey in seenNames
            }
            if (!duplicate && packageKey != null && item.source.isRepoHost) seenRepoPackages += packageKey
            if (!duplicate && !item.source.isRepoHost) repoKey(item.sourceCodeUrl)?.let { seenStoreRepos += it }
            if (duplicate) return@forEach

            seenNames += nameKey
            unique += item
        }

        // The repository a link or owner/repo names comes first, whatever its words.
        return unique.asSequence()
            .map { it to if (target != null && it.isRepo(target)) Int.MAX_VALUE else totalScore(it, text) }
            .filter { it.second > 0 }
            .sortedWith(
                compareByDescending<Pair<AppItem, Int>> { it.second }
                    .thenByDescending { it.first.updatedAt }
            )
            .map { it.first }
            .take(200)
            .toList()
    }

    /**
     * Text relevance scaled by how likely the entry is to be a real, usable app.
     *
     * Additive popularity doesn't work here. Searching "podcast" surfaced a 2-star
     * GitLab repo literally named `podcast` above AntennaPod, because an exact name
     * match scores ~1000 and no realistic additive bonus closes that gap. Quality is
     * therefore a multiplier: a near-abandoned repo keeps a quarter of its text
     * score, while a curated store entry keeps nearly double.
     */
    private fun totalScore(item: AppItem, query: String): Int {
        val base = relevanceScore(docFor(item), query)
        if (base == 0) return 0
        return (base * qualityMultiplier(item)).toInt()
    }

    /**
     * How much to trust an entry, independent of the query.
     *
     * Repo hosts index every hobby project ever pushed, so star count is the only
     * available proxy for "someone other than the author uses this". Curated stores
     * have already done that filtering, so they skip the penalty entirely.
     */
    private fun qualityMultiplier(item: AppItem): Float = when (item.source) {
        // Reviewed, packaged, installable, real metadata.
        SourceId.FDroid -> 1.9f
        SourceId.IzzyOnDroid -> 1.75f
        // The same packaging as F-Droid, published by the project itself.
        SourceId.Repos -> 1.8f
        // A chart-driven games catalogue: popular by construction, but nothing
        // reviewed and nothing installable from TapTap itself.
        SourceId.TapTap -> 1.2f

        SourceId.Flathub -> when {
            item.installs >= 100_000 -> 1.7f
            item.installs >= 10_000 -> 1.4f
            item.verified -> 1.3f
            else -> 1.1f
        }

        // Curated manifests but no popularity signal at all.
        SourceId.WinGet -> 1.0f

        // Three hand-maintained apps. If one of them matches the query it is
        // almost certainly the thing being searched for.
        SourceId.Aurora -> 1.9f

        // Modified builds. Below the real listing on purpose: a search for "YouTube"
        // should answer with YouTube and offer the patched one beside it.

        // A general store: broad, but user-uploaded and only TRUSTED entries get
        // this far. Ranked below the reviewed FOSS repos and above the raw repo
        // hosts, which is where it belongs on how vetted an entry is.
        SourceId.Aptoide -> 1.6f

        // The publisher's own listing, reviewed by Google before it appears. On
        // provenance that is the strongest signal any source here offers — an
        // Instagram from Play is Instagram — so it ranks with the reviewed repos
        // rather than with the re-upload stores.

        // A general mirror with a file and a signing hash on every result: the same
        // standing as Aptoide.
        SourceId.ApkPure -> 1.55f

        // Found here but installed from elsewhere. Kept just under the stores that
        // can install directly, so the copy a tap opens is the one with a file.
        SourceId.Uptodown -> 1.45f
        SourceId.ApkMirror -> 1.5f

        // Reviewed module repositories. Ranked below app sources on purpose: a
        // plain query like "adblock" should answer with apps first and offer the
        // module as an alternative, not lead with something that needs root.
        SourceId.MagiskAlt, SourceId.Googlers,
        SourceId.XposedRepo, SourceId.MagiskLegacy -> when {
            item.stars >= 500 -> 1.3f
            item.stars >= 50 -> 1.1f
            else -> 0.9f
        }

        SourceId.GitHub, SourceId.GitLab, SourceId.Codeberg -> {
            val popularity = when {
                item.stars >= 5_000 -> 1.7f
                item.stars >= 1_000 -> 1.35f
                item.stars >= 200 -> 1.05f
                item.stars >= 50 -> 0.7f
                item.stars >= 10 -> 0.45f
                else -> 0.25f
            }
            // This is an app store. A popular repo with no sign it produces an
            // Android app (a Python library, a docs site) is still the wrong answer,
            // so it's discounted rather than allowed to win on stars alone.
            popularity * if (looksAndroidish(item)) 1f else 0.45f
        }
    }

    /** Cheap check for an Android signal, without paying for a release lookup. */
    private fun looksAndroidish(item: AppItem): Boolean {
        val haystack = (
            item.categories.joinToString(" ") + " " +
                item.summary + " " + item.name
            ).lowercase()
        return ANDROID_HINTS.any { haystack.contains(it) }
    }

    private fun sourceRank(id: SourceId): Int = when (id) {
        SourceId.FDroid -> 0
        SourceId.IzzyOnDroid -> 1
        SourceId.Repos -> 1
        SourceId.TapTap -> 5
        SourceId.GitHub -> 2
        SourceId.Codeberg -> 3
        SourceId.GitLab -> 4
        // Curated and small: when one of these matches a query it is almost always
        // the thing being looked for, so it outranks the desktop catalogues.
        // Ahead of the other general stores: when a query matches a Play listing
        // it is nearly always the app being looked for by name.
        SourceId.Aptoide -> 5
        SourceId.ApkPure -> 5
        SourceId.ApkMirror -> 6
        SourceId.Uptodown -> 6
        SourceId.Aurora -> 6
        SourceId.Googlers -> 7
        SourceId.MagiskAlt -> 8
        SourceId.XposedRepo -> 11
        SourceId.MagiskLegacy -> 12
        SourceId.Flathub -> 9
        SourceId.WinGet -> 10
    }

    /**
     * Fills in an entry for the detail screen, CDN first then the live source.
     *
     * The CDN pass is cheap (usually a cached file) and often supplies everything
     * needed; the live lookup still runs because only it can resolve a repo's newest
     * release into a concrete APK URL.
     */
    suspend fun resolve(item: AppItem): AppItem {
        // Release/update actions must not be replaced by an older CDN snapshot.
        if (item.source.isRepoHost) return sources[item.source]?.resolve(item) ?: item
        // Signed links expire; bypass CDN and resolve through the in-memory API cache.
        if(item.source == SourceId.ApkMirror) return sources.getValue(SourceId.ApkMirror).resolve(item)
        if(item.source == SourceId.ApkPure) return apkPure.resolve(item)
        val enriched = runCatching { cdn.detail(item) }.getOrNull() ?: item
        if (!enriched.needsReleaseLookup && enriched.downloadUrl != null) return enriched
        return runCatching { sources[item.source]?.resolve(enriched) }.getOrNull() ?: enriched
    }

    /**
     * One source's own catalogue, for a page dedicated to it.
     *
     * Search-only and scan-only sources have none to give and say so by returning
     * nothing, rather than by throwing at a screen that would then show an error for
     * a source that is working exactly as intended.
     */
    suspend fun catalogFor(id: SourceId): List<AppItem> {
        if (id.searchOnly || id.scanOnly) return emptyList()
        return runCatching { sources[id]?.featured().orEmpty() }.getOrDefault(emptyList())
    }

    /** One source's catalogue in a tab's order, or empty when it has no order of its own. */
    suspend fun listingFor(
        id: SourceId,
        listing: com.vythera.vyxelapps.expressive.data.source.Listing,
    ): List<AppItem> {
        if (id.searchOnly || id.scanOnly) return emptyList()
        return runCatching { sources[id]?.listing(listing).orEmpty() }.getOrDefault(emptyList())
    }

    /**
     * The best entry for one package, from whichever source carries it.
     *
     * Installed apps, tracked apps and update rows are known only by their package
     * name, and their pages used to open on a placeholder with no source behind it —
     * so the install button read "No APK" for an app with a file sitting in three
     * stores. This finds the real entry.
     *
     * Order matters because Android refuses an update signed by a different key. An
     * app Play installed is almost always the developer's own signature, which Play
     * and Aptoide both serve; F-Droid re-signs most of what it builds. So the store
     * that installed the app goes first, and the open indexes lead only when F-Droid
     * or an unknown installer put the app there. Disabled sources are never asked.
     */
    suspend fun findByPackage(
        packageName: String,
        enabled: Set<SourceId>,
        installer: String? = null,
        /**
         * The source the reader locked this app to, if any.
         *
         * A locked app is only ever looked up in that one source, so neither an
         * update nor a page ever quietly switches it to another store's build.
         */
        locked: SourceId? = null,
    ): AppItem? {
        if (packageName.isBlank()) return null
        if (locked != null) {
            return runCatching { fromSource(locked, packageName) }
                .onFailure { android.util.Log.w(TAG, "findByPackage $packageName locked to $locked: ${it.message}") }
                .getOrNull()
        }
        val fromPlay = installer == "com.android.vending" ||
            installer == "com.aurora.store" ||
            installer == "com.google.android.feedback"

        suspend fun openIndexes(): AppItem? {
            if (SourceId.FDroid !in enabled && SourceId.IzzyOnDroid !in enabled &&
                SourceId.Repos !in enabled
            ) return null
            return runCatching { androidCatalog() }.getOrDefault(emptyList())
                .firstOrNull {
                    it.packageName.equals(packageName, ignoreCase = true) &&
                        it.source in enabled
                }
        }
        suspend fun aptoideBuild(): AppItem? =
            if (SourceId.Aptoide in enabled) aptoide.byPackage(packageName) else null
        suspend fun apkPureBuild(): AppItem? =
            if (SourceId.ApkPure in enabled) apkPure.byPackage(packageName) else null
        // 0 = the open indexes, 1 = Aptoide, 2 = APKPure. The two general mirrors
        // carry the developer's own signature, so they lead for an app Play or Aurora
        // installed and follow the open indexes for anything else.
        val order = if (fromPlay) listOf(1, 2, 0) else listOf(0, 1, 2)
        var readable: AppItem? = null
        for (step in order) {
            val found = runCatching {
                when (step) {
                    0 -> openIndexes()
                    1 -> aptoideBuild()
                    else -> apkPureBuild()
                }
            }.onFailure { android.util.Log.w(TAG, "findByPackage $packageName step $step: ${it.message}") }
                .getOrNull()
            android.util.Log.i(
                TAG,
                "findByPackage $packageName step $step -> " +
                    (found?.let { "${it.source} file=${it.downloadUrl != null}" } ?: "none"),
            )
            if (found == null) continue
            if (found.downloadUrl != null) return found
            if (readable == null) readable = found
        }
        return readable
    }

    /**
     * One package as one particular source carries it, or null.
     *
     * Asked only of sources that can be queried by package cheaply — a local index,
     * one API call — never of a whole search.
     */
    suspend fun fromSource(id: SourceId, packageName: String): AppItem? = when (id) {
        SourceId.FDroid, SourceId.IzzyOnDroid, SourceId.Repos ->
            runCatching { cachedIndex(id) }.getOrDefault(emptyList())
                .firstOrNull { it.packageName.equals(packageName, ignoreCase = true) }
        SourceId.Aptoide -> aptoide.byPackage(packageName)
        SourceId.ApkPure -> apkPure.byPackage(packageName)
        else -> withContext(Dispatchers.IO) {
            offline.byPackage(packageName, setOf(id)).firstOrNull()
        }?.let { runCatching { resolve(it) }.getOrDefault(it) }
    }

    /** One F-Droid-protocol source's own index, unmerged. */
    private suspend fun cachedIndex(id: SourceId): List<AppItem> = when (id) {
        SourceId.FDroid -> fdroid.catalog()
        SourceId.IzzyOnDroid -> izzy.catalog()
        SourceId.Repos -> devRepos.catalog()
        else -> emptyList()
    }

    /**
     * Every source that carries this package, one entry each.
     *
     * Backs the "Available from" list on an app page, and with it the source lock.
     * Only cheap lookups are made: the three local indexes, the offline copy and the
     * in-memory CDN index cost nothing, and Aptoide and APKPure are one request each.
     */
    suspend fun alternatives(item: AppItem, enabled: Set<SourceId>): List<AppItem> = supervisorScope {
        val pkg = item.packageName?.takeIf { it.isNotBlank() && '.' in it }
            ?: return@supervisorScope listOf(item)
        val local = async(Dispatchers.IO) {
            val indexes = listOf(SourceId.FDroid, SourceId.IzzyOnDroid, SourceId.Repos)
                .filter { it in enabled }
                .flatMap { id ->
                    runCatching { cachedIndex(id) }.getOrDefault(emptyList())
                        .filter { it.packageName.equals(pkg, ignoreCase = true) }
                }
            val saved = runCatching { offline.byPackage(pkg, enabled) }.getOrDefault(emptyList())
            val warm = warmIndex.filter { it.source in enabled && it.packageName.equals(pkg, ignoreCase = true) }
            indexes + saved + warm
        }
        val fromAptoide = async {
            if (SourceId.Aptoide in enabled) runCatching { aptoide.byPackage(pkg) }.getOrNull() else null
        }
        val fromApkPure = async {
            if (SourceId.ApkPure in enabled) runCatching { apkPure.byPackage(pkg) }.getOrNull() else null
        }
        (listOf(item) + local.await() + listOfNotNull(fromAptoide.await(), fromApkPure.await()))
            .filter { it.platform == Platform.Android }
            // One row per source. Within a source the entry with a file wins.
            .groupBy { it.source }
            .map { (_, copies) ->
                copies.maxBy { (if (it.downloadUrl != null) 2 else 0) + (if (it.version != null) 1 else 0) }
            }
            .sortedBy { sourceRank(it.source) }
    }

    // ---------------------------------------------------------- offline catalogue

    /** The on-device copy of every source's listing. See [OfflineCatalog]. */
    val offline: OfflineCatalog = OfflineCatalog.get(context)

    /** Whether the offline copy is read and written at all; mirrors the setting. */
    @Volatile
    var offlineEnabled: Boolean = true

    /** How one sync went, source by source. */
    data class SyncReport(
        val synced: Map<SourceId, OfflineCatalog.Delta>,
        val skipped: Map<SourceId, String>,
        val trimmed: Int,
        val bytes: Long,
    ) {
        val changedRows: Int get() = synced.values.sumOf { it.touched }
    }

    /**
     * Refreshes the offline copy.
     *
     * Light by design, because it runs unattended:
     *  - A source synced within [SYNC_FRESH_MS] is skipped unless [force] is set, so a
     *    daily job that runs twice, or a manual sync after a scheduled one, costs
     *    nothing.
     *  - Rows are diffed by hash, so an unchanged catalogue writes nothing.
     *  - The F-Droid-style indexes are read through their own cached copies, which
     *    re-download only once stale, and the CDN index is one request for the
     *    GitHub, GitLab, Codeberg, Flathub and WinGet rows together.
     *  - Sources that spend GitHub API quota are asked only when the quota can take
     *    it. `/rate_limit` is free to call, so this is checked before anything is
     *    spent, and a low quota defers those sources to the next run rather than
     *    leaving the user rate-limited when they next open the app.
     *  - Sources that crawl dozens of pages (the module orgs) and those with no
     *    listing (search-only, scan-only) are never synced.
     */
    suspend fun syncOffline(
        enabled: Set<SourceId>,
        force: Boolean,
        limitMb: Int,
        onProgress: (String) -> Unit = {},
    ): SyncReport = supervisorScope {
        val synced = java.util.concurrent.ConcurrentHashMap<SourceId, OfflineCatalog.Delta>()
        val skipped = java.util.concurrent.ConcurrentHashMap<SourceId, String>()
        val now = System.currentTimeMillis()

        val targets = enabled.filterNot { it.searchOnly || it.scanOnly || it.heavyCrawl }
            .filter { force || now - offline.syncedAt(it) > SYNC_FRESH_MS }
        enabled.filter { it.searchOnly || it.scanOnly || it.heavyCrawl }
            .forEach { skipped[it] = "No listing to keep" }
        enabled.filterNot { it in targets || skipped.containsKey(it) }
            .forEach { skipped[it] = "Already up to date" }
        if (targets.isEmpty()) {
            return@supervisorScope SyncReport(synced, skipped, 0, offline.sizeBytes())
        }

        onProgress("Reading the CDN index")
        val cdnRows: Map<SourceId, List<AppItem>> =
            runCatching { cdn.byOriginalSource() }.getOrDefault(emptyMap())

        val githubBound = targets.filter { it in GITHUB_BOUND }
        val quotaLeft = if (githubBound.isNotEmpty()) githubQuotaLeft() else null
        val githubAllowed = quotaLeft == null || quotaLeft >= GITHUB_RESERVE

        val gate = kotlinx.coroutines.sync.Semaphore(3)
        targets.map { id ->
            async {
                gate.withPermit {
                    onProgress(id.fullName)
                    val fromCdn = cdnRows[id].orEmpty()
                    val live: Result<List<AppItem>> = when {
                        id in GITHUB_BOUND && !githubAllowed ->
                            Result.failure(IllegalStateException("GitHub quota low"))
                        id == SourceId.FDroid -> runCatching { fdroid.catalog() }
                        id == SourceId.IzzyOnDroid -> runCatching { izzy.catalog() }
                        id == SourceId.Repos -> runCatching { devRepos.catalog() }
                        else -> runCatching { sources[id]?.featured().orEmpty() }
                    }
                    val rows = (live.getOrDefault(emptyList()) + fromCdn).distinctBy { it.id }
                    when {
                        live.isSuccess || fromCdn.isNotEmpty() -> {
                            // Only a successful live answer is the whole listing; the
                            // CDN alone is a snapshot, so it adds without pruning.
                            val delta = runCatching {
                                offline.write(id, rows, complete = live.isSuccess)
                            }.getOrNull()
                            if (delta != null) synced[id] = delta
                            if (live.isFailure) {
                                offline.note(id, live.exceptionOrNull().offlineNote())
                            }
                        }
                        else -> {
                            val why = live.exceptionOrNull().offlineNote()
                            skipped[id] = why
                            runCatching { offline.note(id, why) }
                        }
                    }
                }
            }
        }.awaitAll()

        onProgress("Tidying up")
        val trimmed = runCatching { offline.trimTo(limitMb * 1024L * 1024L) }.getOrDefault(0)
        SyncReport(synced, skipped, trimmed, offline.sizeBytes())
    }

    /**
     * Core requests left this hour, or null when it could not be read.
     *
     * Null proceeds: a failed check is far more often no network than an exhausted
     * quota, and the sources themselves fail cleanly either way.
     */
    private suspend fun githubQuotaLeft(): Int? = withContext(Dispatchers.IO) {
        runCatching {
            val token = com.vythera.vyxelapps.api.GitHubToken.effective(githubToken)
            val headers = if (token.isNotBlank()) mapOf("Authorization" to "Bearer $token") else emptyMap()
            val body = Net.getString("https://api.github.com/rate_limit", headers, retries = 1)
            Net.json.parseToJsonElement(body).jsonObject["resources"]?.jsonObject
                ?.get("core")?.jsonObject?.get("remaining")?.jsonPrimitive?.intOrNull
        }.getOrNull()
    }

    private fun Throwable?.offlineNote(): String = when {
        this?.message == "GitHub quota low" -> "Waiting for GitHub quota"
        this == null -> "Nothing returned"
        else -> friendlyMessage()
    }

    /**
     * The full entry behind an offline row.
     *
     * Saved rows carry no description or screenshots. For the index-backed sources
     * the full entry is in the local index file already, so the page gets it back
     * without a request; everything else fills in through [resolve] as usual.
     */
    suspend fun hydrate(item: AppItem): AppItem {
        if (item.description.isNotBlank()) return item
        val index: List<AppItem> = when (item.source) {
            SourceId.FDroid -> runCatching { fdroid.catalog() }.getOrDefault(emptyList())
            SourceId.IzzyOnDroid -> runCatching { izzy.catalog() }.getOrDefault(emptyList())
            SourceId.Repos -> runCatching { devRepos.catalog() }.getOrDefault(emptyList())
            else -> return item
        }
        return index.firstOrNull { it.id == item.id } ?: item
    }

    /** Forces a re-sync of the F-Droid-protocol indexes. */
    suspend fun refreshIndexes() = supervisorScope {
        listOf(
            async { runCatching { fdroid.catalog(forceRefresh = true) } },
            async { runCatching { izzy.catalog(forceRefresh = true) } },
            async { runCatching { devRepos.catalog(forceRefresh = true) } },
        ).forEach { it.await() }
    }

    /**
     * Every root module both repositories carry, merged.
     *
     * Backs the dedicated Modules screen, which browses modules on their own terms
     * rather than as stray rows among apps. Deduplicated on module id because the
     * same module is often in both indexes — keeping the copy with the higher star
     * count, since that is the one whose repo page people actually landed on.
     */
    suspend fun modules(): List<AppItem> = supervisorScope {
        // The CDN's pre-built catalogue first: one conditional GET, usually a 304.
        //
        // Building this on the device means two index downloads, a fan-out over a
        // hundred-odd individual module.prop files and up to twelve paged GitHub org
        // listings — around fifteen seconds cold, and a real bite out of the hourly
        // GitHub budget. The build server does it once a day instead.
        val cached = runCatching { cdn.modules() }.getOrDefault(emptyList())
        if (cached.size >= MIN_CDN_MODULES) {
            android.util.Log.i(TAG, "modules: ${cached.size} from CDN")
            return@supervisorScope cached
        }

        // No modules.json published yet, or it came back suspiciously thin. Scrape
        // the repositories live — slower, but the screen still works.
        android.util.Log.i(TAG, "modules: CDN empty, scraping live")
        listOf(
            SourceId.MagiskAlt, SourceId.Googlers,
            SourceId.XposedRepo, SourceId.MagiskLegacy,
        )
            .map { id -> async { runCatching { sources[id]?.featured() }.getOrNull().orEmpty() } }
            .flatMap { it.await() }
            .groupBy { it.packageName?.lowercase() ?: it.id }
            .map { (_, dupes) -> dupes.maxBy { it.stars } }
            .sortedByDescending { it.stars }
    }

    /** Every Android-installable entry, for update scanning. */
    suspend fun androidCatalog(): List<AppItem> = supervisorScope {
        val a = async { runCatching { fdroid.catalog() }.getOrDefault(emptyList()) }
        val b = async { runCatching { izzy.catalog() }.getOrDefault(emptyList()) }
        val c = async { runCatching { devRepos.catalog() }.getOrDefault(emptyList()) }
        (a.await() + b.await() + c.await()).distinctBy { it.dedupeKey }
    }
}

/**
 * What to tell the reader, in their terms.
 *
 * "Server returned 503" and a raw exception message describe our problem, not
 * theirs, and neither suggests what to do next. Each case here names something
 * the reader can either act on or safely ignore.
 */
private fun Throwable.friendlyMessage(): String = when {
    this is com.vythera.vyxelapps.expressive.core.net.HttpException && code == 403 ->
        "GitHub is rate limiting us — add a token in Settings to lift the limit"
    this is com.vythera.vyxelapps.expressive.core.net.HttpException && code >= 500 ->
        "This source is having trouble — everything else still works"
    this is com.vythera.vyxelapps.expressive.core.net.HttpException ->
        "This source turned us away — everything else still works"
    this is java.net.UnknownHostException ->
        "You appear to be offline — showing what was saved"
    this is java.net.SocketTimeoutException ->
        "This source is slow to answer right now"
    else -> "This source is unavailable — everything else still works"
}
