package com.vythera.vyxelapps.expressive.ui

import com.vythera.vyxelapps.isLikelyApp
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vythera.vyxelapps.expressive.data.CatalogRepository
import com.vythera.vyxelapps.expressive.data.homeRailSnapshots
import com.vythera.vyxelapps.expressive.data.Settings
import com.vythera.vyxelapps.expressive.data.SettingsStore
import com.vythera.vyxelapps.expressive.data.model.isDeviceOnly
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.AppRail
import com.vythera.vyxelapps.expressive.data.model.Platform
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.model.SourceState
import com.vythera.vyxelapps.expressive.install.ApkInstaller
import com.vythera.vyxelapps.expressive.install.DownloadManager
import com.vythera.vyxelapps.expressive.install.DownloadState
import com.vythera.vyxelapps.expressive.install.InstallOutcome
import com.vythera.vyxelapps.expressive.install.InstallResultReceiver
import com.vythera.vyxelapps.expressive.install.InstalledApp
import com.vythera.vyxelapps.expressive.install.InstalledApps
import com.vythera.vyxelapps.expressive.install.UpdateCandidate
import com.vythera.vyxelapps.expressive.ui.components.InstallAction
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import com.vythera.vyxelapps.expressive.install.isUpdateFor
import com.vythera.vyxelapps.expressive.ui.components.deviceAppLabel

data class HomeUiState(
    val loading: Boolean = true,
    val rails: List<AppRail> = emptyList(),
    val hero: List<AppItem> = emptyList(),
    val error: String? = null,
)

data class SearchUiState(
    val query: String = "",
    val searching: Boolean = false,
    val results: List<AppItem> = emptyList(),
    val submitted: Boolean = false,
    val error: String? = null,
)

data class DetailUiState(
    val playStorePackage: String? = null,
    val resolutionError: String? = null,
    val item: AppItem? = null,
    val resolving: Boolean = false,
    /** Non-null once the description has been translated into the chosen language. */
    val translatedDescription: String? = null,
    /**
     * The changelog in the chosen language.
     *
     * Translating only the description left the page half-translated: "What's New" is
     * often the longest prose on the screen and stayed in the author's language, which
     * reads like the translate button didn't work.
     */
    val translatedChangelog: String? = null,
    val translating: Boolean = false,
)


@OptIn(FlowPreview::class)
class StoreViewModel(app: Application, savedStateHandle: androidx.lifecycle.SavedStateHandle) : AndroidViewModel(app) {

    private val apkMirrorKeyStore = com.vythera.vyxelapps.expressive.data.ApkMirrorKeyStore(app)
    private val _apkMirrorKeyPresent = MutableStateFlow(false)
    val apkMirrorKeyPresent = _apkMirrorKeyPresent.asStateFlow()
    init { viewModelScope.launch(Dispatchers.IO) { _apkMirrorKeyPresent.value = runCatching { apkMirrorKeyStore.read().isNotBlank() }.getOrDefault(false) } }

    private val settingsStore = SettingsStore(app)
    private val repository = CatalogRepository(app, settingsStore)
    val downloads = DownloadManager(app)

    // A foreground service for exactly as long as anything is downloading or waiting
    // to install, so Android's install prompt taking the screen no longer cuts the
    // network to every other download in "Update all".
    init {
        downloads.states
            .map { states -> states.values.count { it == DownloadState.Connecting || it is DownloadState.Downloading ||
                it == DownloadState.Installing } }
            .distinctUntilChanged()
            .onEach { active -> com.vythera.vyxelapps.expressive.install.TransferService.sync(app, active) }
            .launchIn(viewModelScope)
    }

    private val installer = ApkInstaller(app)
    private val installedApps = InstalledApps(app)

    /** Settings straight from disk: never the placeholder defaults [settings] starts with. */
    val storedSettings: kotlinx.coroutines.flow.Flow<Settings> = settingsStore.settings

    val settings: StateFlow<Settings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    val sourceStates: StateFlow<Map<SourceId, SourceState>> = repository.states

    /** Surfaced in Settings so a bad PAT is visible rather than just "no results". */
    val githubTokenRejected: StateFlow<Boolean> = repository.githubTokenRejected

    private val _home = MutableStateFlow(HomeUiState())
    val home: StateFlow<HomeUiState> = _home.asStateFlow()
    val homeBrowse = HomeBrowseState()
    private val homeSessionStore = HomeSessionStore(app)
    private val homeSessionMutex = kotlinx.coroutines.sync.Mutex()
    init {
        // SavedStateHandle belongs to the Android task. Disk cache outlives it, so
        // it cannot tell a task restored after process death from a fresh launch.
        val resumeTask = savedStateHandle.get<Boolean>("home_task_started") == true
        savedStateHandle["home_task_started"] = true
        viewModelScope.launch {
            val snapshot=withContext(Dispatchers.IO) {homeSessionStore.read()}
            runCatching {homeBrowse.restore(snapshot, restoreNavigation=resumeTask)}.onFailure {homeBrowse.restore(null)}
        }
    }

    fun saveHomeSession(tab: String, index: Int, offset: Int) {
        homeBrowse.rootTab=tab
        homeBrowse.firstIndex=index
        homeBrowse.firstOffset=offset
        val snapshot=homeBrowse.snapshot(tab,index,offset)
        viewModelScope.launch(Dispatchers.IO) {
            homeSessionMutex.lock()
            try {runCatching {homeSessionStore.write(snapshot)}} finally {homeSessionMutex.unlock()}
        }
    }

    private val _search = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = _search.asStateFlow()

    private val _detail = MutableStateFlow(DetailUiState())
    val detail: StateFlow<DetailUiState> = _detail.asStateFlow()

    private val _installed = MutableStateFlow<Map<String, InstalledApp>>(emptyMap())
    val installed: StateFlow<Map<String, InstalledApp>> = _installed.asStateFlow()
    private val _installedSnapshot = MutableStateFlow<Map<String, InstalledApp>?>(null)
    val installedSnapshot: StateFlow<Map<String, InstalledApp>?> = _installedSnapshot.asStateFlow()
    private var installedRefreshJob: Job? = null

    /** Launcher names, which cost a package-manager call each and never change. */
    private val labels = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * Everything on the device the user installed, as rows both shells can draw.
     *
     * One list for both Installed tabs. Classic built its own on the main thread —
     * a package-manager call per app, a few hundred of them, on every tab switch —
     * and counted the raw package map in its chip while listing only the user's
     * apps, so the chip said 297 and the list showed a fraction of that. Expressive
     * showed only what Vyxel itself had installed. Each app is matched back to a
     * catalogue entry where there is one; the rest carry the launcher's name.
     */
    val installedItems: StateFlow<List<AppItem>> = combine(
        _installed,
        _home.map { it.rails to it.hero }.distinctUntilChanged(),
    ) { apps, (rails, hero) ->
        val catalog = (rails.flatMap { it.items } + hero)
            .filter { it.packageName != null }
            .associateBy { it.packageName }
        val pm = getApplication<Application>().packageManager
        apps.values
            .filterNot { it.isSystem }
            .map { app ->
                val row = catalog[app.packageName] ?: AppItem(
                    id = "installed:${app.packageName}",
                    source = SourceId.GitHub,
                    name = labels.getOrPut(app.packageName) {
                        deviceAppLabel(pm, app.packageName) ?: app.packageName
                    },
                    summary = app.versionName,
                    packageName = app.packageName,
                    version = app.versionName,
                    versionCode = app.versionCode,
                )
                // The device's own install time, so "recent first" means recently
                // installed here rather than recently published somewhere.
                row.copy(version = app.versionName, versionCode = app.versionCode, updatedAt = app.lastUpdated)
            }
            .sortedBy { it.name.lowercase() }
    }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Keeps [installed] true while the app is open.
     *
     * The list was read once at start-up, so anything installed from Play, removed
     * from the launcher or updated elsewhere stayed wrong until Vyxel was restarted.
     */
    private val packageReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
            // Replacement briefly removes the old APK; wait for ADDED/REPLACED.
            if (intent.action == android.content.Intent.ACTION_PACKAGE_REMOVED &&
                intent.getBooleanExtra(android.content.Intent.EXTRA_REPLACING, false)) return
            refreshInstalled(force=true)
        }
    }

    private val _updates = MutableStateFlow<List<UpdateCandidate>>(emptyList())
    val updates: StateFlow<List<UpdateCandidate>> = _updates.asStateFlow()

    private val _scanningUpdates = MutableStateFlow(false)
    val scanningUpdates: StateFlow<Boolean> = _scanningUpdates.asStateFlow()

    private val _snackbar = MutableStateFlow<String?>(null)
    val snackbar: StateFlow<String?> = _snackbar.asStateFlow()

    /**
     * Localized copy for messages raised outside composition.
     *
     * Snackbars are produced here, where there is no `CompositionLocal` to read, so
     * the shell pushes the active table down whenever the language changes rather
     * than the view model reaching for a context.
     */
    var strings: ExpressiveStrings = ExpressiveStrings()
        private set

    fun setStrings(value: ExpressiveStrings) { strings = value }

    /** Platform filter for search, mirroring the Classic UI's filter row. */
    private val _platformFilter = MutableStateFlow<Platform?>(null)
    val platformFilter: StateFlow<Platform?> = _platformFilter.asStateFlow()

    /** Narrows search to apps that drive Shizuku. */
    private val _shizukuOnly = MutableStateFlow(false)
    val shizukuOnly: StateFlow<Boolean> = _shizukuOnly.asStateFlow()

    fun setPlatformFilter(platform: Platform?) {
        _platformFilter.value = platform
        rerunQuery()
    }

    fun setShizukuOnly(enabled: Boolean) {
        _shizukuOnly.value = enabled
        rerunQuery()
    }

    /** Replays the current query so a filter change applies without retyping. */
    private fun rerunQuery() {
        val current = queryFlow.value
        if (current.isNotBlank()) {
            searchRevision.value += 1
        }
    }

    /**
     * Everything the user hasn't hidden.
     *
     * Matching is on package name, so hiding an app in one source hides the copies
     * every other source carries too — which is what "hide" has to mean in a store
     * that aggregates four indexes of the same apps.
     */
    private fun visible(items: List<AppItem>): List<AppItem> {
        val hidden = settings.value.hiddenPackages
        if (hidden.isEmpty()) return items
        return items.filter { it.packageName !in hidden }
    }

    /**
     * The search filter row plus the hidden list, in one place.
     *
     * Public because the Expressive search tab renders Classic's engine output rather
     * than this view model's own — so this is the only place the filter row can be
     * applied to what the user actually sees. Before this the platform chips were
     * inert: they set state here, and the screen was drawing a list that had never
     * been through it.
     */
    fun applyFilters(items: List<AppItem>): List<AppItem> {
        val platform = _platformFilter.value
        return visible(items)
            .filter { platform == null || it.platform == platform }
            .filter { !_shizukuOnly.value || it.usesShizuku }
    }

    /**
     * Orders a merged result list by relevance to [query].
     *
     * Needed because the search tab stitches two engines together. Appending the
     * Expressive-only sources after Classic's list left them ranked by nothing at
     * all: searching "instagram" put the real Instagram somewhere past position
     * forty, under a pile of GitHub repos that merely mention it. Running the whole
     * merged list back through the same scorer the repository uses puts an exact
     * name match from a real store where it belongs.
     */
    fun rankResults(items: List<AppItem>, query: String): List<AppItem> =
        if (query.isBlank()) items else repository.rank(items, query)

    private val queryFlow = MutableStateFlow("")
    private val searchRevision = MutableStateFlow(0L)

    /**
     * The per-source page's search, kept apart from the global one.
     *
     * A separate state rather than a mode on [search], because the two are on screen
     * at once: a source page opens over the Search tab, and sharing one state would
     * mean walking back to Search and finding its query replaced by whatever was
     * typed on top of it.
     */
    private val sourceQueryFlow = MutableStateFlow<Pair<SourceId?, String>>(null to "")

    private val _sourceSearch = MutableStateFlow(SearchUiState())
    val sourceSearch: StateFlow<SearchUiState> = _sourceSearch.asStateFlow()

    fun onSourceQueryChange(source: SourceId, query: String) {
        sourceQueryFlow.value = source to query
    }

    /** Called when a source page opens or its field is cleared. */
    fun clearSourceSearch() {
        sourceQueryFlow.value = null to ""
        _sourceSearch.value = SearchUiState()
    }

    private var searchJob: Job? = null
    private var homeJob: Job? = null

    /**
     * Installs started here but not yet reported on, keyed by [AppItem.id].
     *
     * The install outcome comes back through a broadcast that carries only that id,
     * so the item it belongs to has to be held somewhere until it lands.
     */
    private val pendingInstalls =
        java.util.concurrent.ConcurrentHashMap<String, Pair<AppItem, String>>()

    /**
     * Called once an install has actually succeeded, with the APK still on disk.
     *
     * The shell points this at Classic's `recordInstall`, which is what backs the
     * "Installed" list both shells read. Left as a hook rather than a direct
     * dependency so this view model keeps knowing nothing about Classic's own.
     *
     * The file path is part of the contract because Classic's history entries double
     * as its rollback source — an entry recorded without one lists fine and then fails
     * the moment the user tries to reinstall that version.
     */
    var onInstalled: ((AppItem, String, String) -> Unit)? = null

    /**
     * The Android package inside the file that was just installed.
     *
     * A catalogue entry's package field is not always one: the CDN puts GitHub's
     * numeric repo id there, and a repo found by search has none at all. Recording
     * that as the install's package is what broke GitHub updates — every check asked
     * the device for package "111583593", was told it is not installed, and skipped
     * the app as uninstalled. The file itself is the authority.
     */
    private fun packageOf(apkPath: String, item: AppItem): String {
        val fromFile = runCatching {
            getApplication<Application>().packageManager
                .getPackageArchiveInfo(apkPath, 0)?.packageName
        }.getOrNull()
        return fromFile?.takeIf { it.isNotBlank() }
            ?: item.packageName?.takeIf { '.' in it }.orEmpty()
    }

    init {
        // Keep the GitHub token in sync so rate limits lift as soon as it's entered.
        settings
            .onEach { repository.updateToken(it.githubToken) }
            .launchIn(viewModelScope)

        // The offline copy follows its settings: reads and writes stop when it is
        // off, and the daily job is rescheduled whenever the network rule changes.
        settings
            .map { it.offlineCatalog to it.offlineWifiOnly }
            .distinctUntilChanged()
            .onEach { (enabled, wifiOnly) ->
                repository.offlineEnabled = enabled
                com.vythera.vyxelapps.expressive.data.offline.CatalogSyncWorker
                    .schedule(getApplication(), enabled, wifiOnly)
            }
            .launchIn(viewModelScope)

        // Debounced live search. Results are re-published as each source answers, so
        // the fast sources are on screen while the slow ones are still working.
        combine(queryFlow, searchRevision) { query, _ -> query }
            // Cancel the previous query immediately; debounce inside the new flow.
            .flatMapLatest { query ->
                flow {
                    if (query.isBlank()) {
                        emit(SearchUiState(query = query))
                        return@flow
                    }
                    kotlinx.coroutines.delay(150)
                    emit(SearchUiState(query = query, searching = true))

                    var latest = emptyList<AppItem>()
                    repository.searchStreaming(query, enabledSources()).collect { raw ->
                        val results = applyFilters(raw)
                        latest = results
                        emit(
                            SearchUiState(
                                query = query,
                                searching = true,
                                results = results,
                                submitted = true,
                            )
                        )
                    }
                    emit(
                        SearchUiState(
                            query = query,
                            searching = false,
                            results = latest,
                            submitted = true,
                        )
                    )
                }.catch {error ->
                    if(error is kotlinx.coroutines.CancellationException) throw error
                    val current=_search.value.takeIf {it.query==query}
                    emit(SearchUiState(query=query,results=current?.results.orEmpty(),submitted=true,
                        error=if(error is java.io.IOException) "Couldn't reach your sources. Check your connection and try again."
                            else "Search couldn't finish. Please try again."))
                }
            }
            // The field shows `query`, and every state this pipeline builds carries the
            // *debounced* query — which is always a few keystrokes behind. Publishing
            // it as-is snapped the field back to "ins" while the user was typing
            // "instagram", then jumped it forward when the search for the full word
            // landed. Results follow the pipeline; the text follows the keyboard.
            .flowOn(Dispatchers.Default)
            .onEach { if (it.query == queryFlow.value) _search.value = it }
            .launchIn(viewModelScope)

        // The same engine again, narrowed to one source, for the per-source pages.
        //
        // Those pages used to filter the catalogue they had already downloaded, which
        // is a listing, not an index: F-Droid's page held whatever the home rail and
        // `catalogFor` had fetched, so searching it for "termux" matched nothing while
        // the global search found Termux immediately. This asks the source itself,
        // through the same `searchStreaming` the global search uses, with the source
        // set narrowed to one — so a page can only ever answer with its own apps, and
        // there is still exactly one search implementation in the app.
        sourceQueryFlow
            .flatMapLatest { (source, query) ->
                flow {
                    if (source == null || query.isBlank()) {
                        emit(SearchUiState(query = query))
                        return@flow
                    }
                    kotlinx.coroutines.delay(150)
                    emit(SearchUiState(query = query, searching = true))

                    var latest = emptyList<AppItem>()
                    repository.searchStreaming(query, setOf(source)).collect { raw ->
                        // Narrowed twice on purpose. The set is a request; this is the
                        // guarantee. The enriched-terms path can widen a query into
                        // neighbouring catalogues, and a page titled "F-Droid" that
                        // returned a Play result would be lying about where it looked.
                        latest = applyFilters(raw).filter { it.source == source }
                        emit(
                            SearchUiState(
                                query = query,
                                searching = true,
                                results = latest,
                                submitted = true,
                            )
                        )
                    }
                    emit(
                        SearchUiState(
                            query = query,
                            searching = false,
                            results = latest,
                            submitted = true,
                        )
                    )
                }
            }
            .flowOn(Dispatchers.Default)
            .onEach { if (it.query == sourceQueryFlow.value.second) _sourceSearch.value = it }
            .launchIn(viewModelScope)

        // Tell the user when GitHub refuses their token instead of failing silently.
        repository.githubTokenRejected
            .onEach { rejected ->
                if (rejected) {
                    _snackbar.value = strings.snackTokenRejected
                }
            }
            .launchIn(viewModelScope)

        // Reflect install outcomes on the button that started them.
        InstallResultReceiver.outcomes
            .onEach { outcome ->
                when (outcome) {
                    is InstallOutcome.Success -> {
                        downloads.setState(outcome.appId, DownloadState.Installed)
                        _snackbar.value = strings.installedLabel
                        // Hand the finished install back to Classic's history.
                        //
                        // Classic's "Installed" list *is* that history, and this shell
                        // never wrote to it — so anything installed from Expressive was
                        // missing from the list in both shells, and only Classic's own
                        // installs ever showed up. The item is looked up by the id the
                        // session was started with, since the outcome arrives long
                        // after the call that began it.
                        pendingInstalls.remove(outcome.appId)?.let { (item, apkPath) ->
                            onInstalled?.invoke(item, apkPath, packageOf(apkPath, item))
                        }
                        refreshInstalled()
                    }
                    is InstallOutcome.Failure -> {
                        pendingInstalls.remove(outcome.appId)
                        downloads.setState(
                            outcome.appId,
                            DownloadState.Failed(outcome.message),
                        )
                        _snackbar.value = outcome.message
                    }
                }
            }
            .launchIn(viewModelScope)

        loadHome()
        refreshInstalled()

        androidx.core.content.ContextCompat.registerReceiver(
            app,
            packageReceiver,
            android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_PACKAGE_ADDED)
                addAction(android.content.Intent.ACTION_PACKAGE_REMOVED)
                addAction(android.content.Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            },
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun enabledSources(): Set<SourceId> {
        val current = settings.value
        // Only the genuinely un-installable platforms are gated. Root modules are
        // for this device, so they stay on whatever the desktop setting says.
        return current.enabledSources.filter { source ->
            current.showDesktopSources || !source.platform.isDesktop
        }.toSet()
    }

    // ------------------------------------------------------------------ home

    /**
     * Rails are appended as each source returns rather than replaced at the end, so
     * the fast sources are on screen while the F-Droid index is still downloading.
     */
    fun loadHome(force: Boolean = false) {
        homeJob?.cancel()
        // Ranking, deduplication and category matching run for every source response.
        // None of that work should share the UI thread with a navigation gesture.
        homeJob = viewModelScope.launch(Dispatchers.Default) {
            // Keep the current feed visible during refresh; disabled sources disappear immediately.
            val enabled = enabledSources()
            _home.value = _home.value.let { current -> current.copy(
                loading = true,
                error = null,
                rails = current.rails.filter { it.source in enabled },
                hero = current.hero.filter { it.source in enabled },
            ) }

            // One seed per load, so the hero stays put while rails stream in and while
            // the user comes back from a detail page — and re-rolls on a real refresh.
            val heroSeed = kotlin.random.Random.nextInt()

            if (force) runCatching { repository.refreshIndexes() }

            // Search synonyms load alongside the catalogue, never in front of it —
            // search works without them, just less cleverly. The open-core build has
            // no synonyms service, so only a previously cached list is used.
            launch { repository.primeSearchTerms("") }

            // Keyed by source so a live rail replaces its CDN placeholder in place
            // instead of the screen growing a second copy of the same source.
            val collected = LinkedHashMap<SourceId, AppRail>()
            runCatching {
                repository.loadHomeStreaming(enabledSources()).homeRailSnapshots().collect { snapshot ->
                    ensureActive()
                    collected.clear()
                    collected.putAll(snapshot)
                    val ranked = collected.values
                        .sortedBy { repository.railRank(it.source ?: SourceId.WinGet) }
                        // Hidden apps are dropped here, before anything downstream
                        // sees them, so one filter covers the hero, the category
                        // rails and the source rails alike.
                        .map { r -> r.copy(items = com.vythera.vyxelapps.expressive.data.source.discoveryCandidates(visible(r.items))) }
                        // Modules get one doorway under the hero and a screen of
                        // their own. Leaving their source rails in the long tail as
                        // well would say the same thing twice, and put rows nobody
                        // can install between the reader and the apps.
                        .filterNot { it.source?.platform == Platform.Module }
                    val hero = repository.heroPicks(ranked, seed = heroSeed)

                    // Order: what's new, then what apps are FOR, then the
                    // source-shaped rails as a long tail. Categories carry the
                    // page — nobody arrives wanting a Codeberg app, they arrive
                    // wanting a podcast player — but the source rails still earn
                    // their place further down for people browsing by provenance.
                    val withNew = listOfNotNull(repository.newlyLaunched(ranked)) +
                        repository.categoryRails(ranked) +
                        listOfNotNull(repository.shizukuRail(ranked)) +
                        ranked

                    ensureActive()
                    _home.value = HomeUiState(
                        loading = true,
                        // Each app appears once across the whole page, and never
                        // directly under its own hero card.
                        rails = repository.dedupeRails(
                            withNew,
                            hero.mapTo(HashSet()) { it.dedupeKey },
                        ),
                        hero = hero,
                    )
                }
            }.onFailure { error ->
                if(error is kotlinx.coroutines.CancellationException) throw error
                _home.value = _home.value.copy(
                    loading = false,
                    error = error.message ?: "Couldn't load the catalog",
                )
                return@launch
            }

            _home.value = _home.value.copy(
                loading = false,
                error = if (collected.isEmpty()) "No sources returned anything" else null,
            )
        }
    }

    // ---------------------------------------------------------------- search

    fun onQueryChange(query: String) {
        queryFlow.value = query
        _search.value = SearchUiState(query = query, searching = query.isNotBlank())
    }

    fun clearSearch() {
        searchJob?.cancel()
        queryFlow.value = ""
        _search.value = SearchUiState()
    }

    fun retrySearch() {
        if(queryFlow.value.isBlank()) return
        _search.update {it.copy(searching=true,error=null)}
        searchRevision.value++
    }

    // ---------------------------------------------------------------- detail

    fun select(item: AppItem) {
        // Resolve on the fact, not just on the flag.
        //
        // Trusting needsReleaseLookup alone meant one bad producer could leave an
        // Android entry permanently uninstallable — which is exactly what
        // happened when the CDN index dropped apk_url. If it is installable in
        // principle and has no download URL, it is worth one lookup.
        val mustResolve = item.source == SourceId.ApkMirror || item.needsReleaseLookup ||
            (item.platform == Platform.Android && item.downloadUrl == null)
        // An entry from the offline copy arrives without its description.
        val needsHydrate = item.customCatalogUrl == null && item.description.isBlank() && item.source in INDEX_SOURCES
        _detail.value = DetailUiState(item = item, resolving = mustResolve)
        loadAlternatives(item)
        if (mustResolve || needsHydrate) {
            viewModelScope.launch {
                var resolved = if (needsHydrate) {
                    runCatching { repository.hydrate(item) }.getOrDefault(item)
                } else item
                if (mustResolve && !resolved.isDeviceOnly) {
                    try { resolved = repository.resolve(resolved) }
                    catch(e: kotlinx.coroutines.CancellationException) { throw e }
                    catch(e: Exception) {
                        if(item.source == SourceId.ApkMirror) {
                            if(_detail.value.item?.id == item.id) _detail.value = _detail.value.copy(resolving=false,resolutionError=e.message ?: "APKMirror lookup failed")
                            return@launch
                        }
                    }
                }
                // Rows built from the device, the update scan or a tracked repo know
                // the app by its package and nothing else, so its own source has no
                // file to give. Find the package in a store that has one — without
                // this, every installed app and most update rows opened on "No APK".
                var playStorePackage: String? = null
                val pkg = resolved.packageName?.takeIf { it.isNotBlank() && '.' in it }
                if (resolved.downloadUrl == null && resolved.platform == Platform.Android && pkg != null) {
                    val installer = withContext(Dispatchers.IO) { installedApps.installerOf(pkg) }
                    val found = runCatching {
                        repository.findByPackage(
                            pkg, enabledSources(), installer,
                            locked = settings.value.sourceLocks[pkg],
                        )
                    }.getOrNull()
                    if (found != null) resolved = found.adoptedBy(resolved)
                    if (com.vythera.vyxelapps.needsPlayStoreLink(installer, resolved.downloadUrl)) {
                        playStorePackage = pkg
                    }
                }
                // Guard against a newer selection landing while this was in flight.
                if (_detail.value.item?.id == item.id) {
                    // Keep any translation already produced for this same app; the
                    // release lookup only changes version and download fields.
                    _detail.value = _detail.value.copy(item = resolved, resolving = false, playStorePackage = playStorePackage)
                }
            }
        }
    }

    fun clearDetail() {
        _detail.value = DetailUiState()
        _alternatives.value = emptyList()
    }

    // ------------------------------------------------------ sources of one app

    private val _alternatives = MutableStateFlow<List<AppItem>>(emptyList())

    /** Every source carrying the open app, for its "Available from" list. */
    val alternatives: StateFlow<List<AppItem>> = _alternatives.asStateFlow()

    private var alternativesJob: Job? = null

    private fun loadAlternatives(item: AppItem) {
        alternativesJob?.cancel()
        _alternatives.value = emptyList()
        if (item.platform != Platform.Android) return
        alternativesJob = viewModelScope.launch {
            // The package may only be known once the page has resolved — a search hit
            // from a web store learns it from its own page — so wait for that rather
            // than racing it with a lookup by an id that is not a package.
            var state = _detail.value
            while (state.resolving && state.item?.id == item.id) {
                kotlinx.coroutines.delay(150)
                state = _detail.value
            }
            val current = state.item?.takeIf { it.id == item.id } ?: return@launch
            val found = runCatching { repository.alternatives(current, enabledSources()) }
                .getOrDefault(emptyList())
            if (_detail.value.item?.id == item.id) _alternatives.value = found
        }
    }

    /** Locks [packageName] to [source], or unlocks it when [source] is null. */
    fun setSourceLock(packageName: String, source: SourceId?) {
        viewModelScope.launch {
            settingsStore.setSourceLock(packageName, source)
            val tr = com.vythera.vyxelapps.i18n.translatorFor(currentLanguage)
            _snackbar.value = if (source == null) tr("Source lock removed")
            else String.format(tr("Locked to %s"), source.displayName)
        }
    }

    /**
     * The language chosen in settings, for messages built outside composition that
     * have no field in a string holder. Pushed down by the shell, like [strings].
     */
    @Volatile
    var currentLanguage: String = "English"

    // -------------------------------------------------------------- activity

    val feed = com.vythera.vyxelapps.expressive.data.feed.ActivityFeed.get(app)

    private val _feedRefreshing = MutableStateFlow(false)
    val feedRefreshing: StateFlow<Boolean> = _feedRefreshing.asStateFlow()

    fun toggleSubscription(item: AppItem) {
        val tr = com.vythera.vyxelapps.i18n.translatorFor(currentLanguage)
        if (feed.isSubscribed(item.id)) {
            feed.unsubscribe(item.id)
            _snackbar.value = String.format(tr("Stopped following %s"), item.displayName)
        } else {
            feed.subscribe(item)
            _snackbar.value = String.format(tr("Following %s — new releases appear in Activity"), item.displayName)
            refreshFeed(force = true)
        }
    }

    fun refreshFeed(force: Boolean = false) {
        if (_feedRefreshing.value) return
        viewModelScope.launch {
            _feedRefreshing.value = true
            runCatching { feed.refresh(repository, force) }
            _feedRefreshing.value = false
        }
    }

    private val _newApps = MutableStateFlow<List<AppItem>>(emptyList())

    /** Apps first published recently, across the sources that record it. */
    val newApps: StateFlow<List<AppItem>> = _newApps.asStateFlow()
    private val _newAppsLoading = MutableStateFlow(false)
    val newAppsLoading = _newAppsLoading.asStateFlow()
    private val _newAppsError = MutableStateFlow<String?>(null)
    val newAppsError = _newAppsError.asStateFlow()
    private var newAppsJob: Job? = null
    @Volatile private var newAppsLoaded = false

    // A batch added the same day usually also shares its first release date, and the index
    // lists it alphabetically; a per-day shuffle lets a different app of the batch lead.
    private val newestFirst = compareByDescending<AppItem> { it.addedAt }.thenByDescending { it.updatedAt }
        .thenBy { (it.id + java.time.LocalDate.now()).hashCode() }

    /**
     * The "new arrivals" half of the Activity tab.
     *
     * Only the F-Droid-protocol indexes record when an app was first published, and
     * they are already on the device, so this costs nothing. GitHub's "created in the
     * last four months" listing joins them, once per session.
     */
    fun loadNewApps(force: Boolean = false) {
        if (newAppsJob?.isActive == true || (newAppsLoaded && !force)) return
        _newAppsLoading.value=true
        _newAppsError.value=null
        newAppsJob=viewModelScope.launch(Dispatchers.Default) {
          try {
            val cutoff = System.currentTimeMillis() - 60L * 24 * 60 * 60 * 1000
            val indexResult=runCatching { repository.androidCatalog() }
            val fromIndexes = indexResult.getOrElse {
                if(it is kotlinx.coroutines.CancellationException) throw it
                emptyList()
            }
                .filter { it.addedAt > cutoff && it.summary.isNotBlank() }
            val fromRails = _home.value.rails.flatMap { it.items }
                .filter { it.addedAt > cutoff && it.summary.isNotBlank() }
            val dated = visible(fromIndexes + fromRails)
                .distinctBy { it.dedupeKey }
                .sortedWith(newestFirst)
                .take(80)
            if(dated.isNotEmpty()) _newApps.value = dated
            val trendingResult = runCatching {
                repository.listingFor(
                    SourceId.GitHub,
                    com.vythera.vyxelapps.expressive.data.source.Listing.Trending,
                )
            }
            val trending=trendingResult.getOrElse {
                if(it is kotlinx.coroutines.CancellationException) throw it
                emptyList()
            }
            if (trending.isNotEmpty()) {
                // Merged by publish date: appended, they sat unsorted under the dated ones.
                _newApps.value = (dated + visible(trending).take(20)).distinctBy { it.dedupeKey }
                    .sortedWith(newestFirst)
            }
            newAppsLoaded=indexResult.isSuccess || trendingResult.isSuccess || fromRails.isNotEmpty()
            if(indexResult.isSuccess && trendingResult.isSuccess && dated.isEmpty() && trending.isEmpty())
                _newApps.value=emptyList()
            if(!newAppsLoaded) _newAppsError.value="Couldn't check for new apps. Check your connection and try again."
          } catch(error: kotlinx.coroutines.CancellationException) {
            throw error
          } catch(_: Exception) {
            _newAppsError.value="Couldn't check for new apps. Please try again."
          } finally {
            _newAppsLoading.value=false
          }
        }
    }

    /**
     * A store's entry for this package, keeping what the row already knew.
     *
     * The found entry supplies the file, the version and the page's content; the id
     * stays the row's own so the download progress the row is drawing and the page's
     * button are watching the same key. A scan's "what's new" survives when the store
     * has none.
     */
    private fun AppItem.adoptedBy(row: AppItem): AppItem {
        // A row from a catalogue that has no files — TapTap — still wrote the better
        // page, so its prose, screenshots and banner stay. A placeholder row built
        // from the device has nothing worth keeping over the store entry.
        val placeholder = row.id.substringBefore(':') in PLACEHOLDER_ROWS
        return copy(
            id = row.id,
            changelog = changelog ?: row.changelog,
            iconUrl = iconUrl ?: row.iconUrl,
            description = if (!placeholder && row.description.length > description.length) {
                row.description
            } else description,
            screenshots = if (!placeholder && row.screenshots.size > screenshots.size) {
                row.screenshots
            } else screenshots,
            bannerUrl = bannerUrl ?: row.bannerUrl,
        )
    }

    /**
     * Translates the open app's description into the language chosen in settings.
     *
     * Uses the same endpoint and language mapping as Classic, so both shells produce
     * identical text. The result is held on the detail state rather than cached
     * globally: descriptions are short, and a stale cache after a language change was
     * the bug that made Classic clear its translations on every settings write.
     */
    fun translateDetailDescription(language: String) {
        val current = _detail.value
        val item = current.item ?: return
        val source = item.description.ifBlank { item.summary }
        if (source.isBlank() || current.translating) return

        viewModelScope.launch {
            _detail.value = _detail.value.copy(translating = true)
            val target = com.vythera.vyxelapps.translationCodeFor(language)

            suspend fun translate(text: String?): String? =
                text?.takeIf { it.isNotBlank() }?.let {
                    runCatching {
                        com.vythera.vyxelapps.translateText(it.take(4000), target)
                    }.getOrNull()?.takeIf { out -> out.isNotBlank() }
                }

            val body = translate(source)
            // Sequential rather than parallel: the endpoint is a free public one and
            // firing both at once is what gets a client throttled.
            val notes = translate(item.changelog)

            // A different app may have been opened while the request was in flight.
            if (_detail.value.item?.id == item.id) {
                _detail.value = _detail.value.copy(
                    translating = false,
                    translatedDescription = body,
                    translatedChangelog = notes,
                )
            }
            if (body == null) _snackbar.value = strings.snackTranslationFailed
        }
    }

    /** Drops the translation so the author's own wording shows again. */
    fun clearTranslation() {
        _detail.value = _detail.value.copy(
            translatedDescription = null,
            translatedChangelog = null,
        )
    }

    // --------------------------------------------------------------- install

    fun installAction(item: AppItem): InstallAction {
        val pkg = item.packageName
        val onDevice = pkg?.let { _installed.value[it] }
        return when {
            item.platform != com.vythera.vyxelapps.expressive.data.model.Platform.Android ->
                InstallAction.Unavailable
            onDevice != null && item.versionCode > onDevice.versionCode -> InstallAction.Update
            // Update-scan hits carry a version name and no code — APKPure and the
            // repo hosts publish none — so without this the page for an update the
            // list was offering showed "Open" instead.
            onDevice != null && item.versionCode == 0L && item.downloadUrl != null &&
                !item.version.isNullOrBlank() &&
                com.vythera.vyxelapps.isVersionNewerThan(item.version, onDevice.versionName) ->
                InstallAction.Update
            onDevice != null -> InstallAction.Open
            item.downloadUrl == null -> InstallAction.Unavailable
            else -> InstallAction.Install
        }
    }

    private val installJobs = mutableMapOf<String, Job>()
    private val installGate = kotlinx.coroutines.sync.Mutex()
    private companion object { const val INSTALL_APPROVAL_TIMEOUT = 10 * 60_000L }
    private val _reinstalling = MutableStateFlow(false)
    val reinstalling = _reinstalling.asStateFlow()

    fun reinstallBatch(items: List<AppItem>) {
        if (_reinstalling.value || items.isEmpty()) return
        if (!installer.canRequestInstalls()) { install(items.first()); return }
        _reinstalling.value = true
        viewModelScope.launch {
            var completed = 0
            try {
                for (item in items.distinctBy { it.packageName ?: it.id }) {
                    downloads.clear(item.id)
                    install(item.copy(downloadUrl=null,needsReleaseLookup=true))
                    val result = kotlinx.coroutines.withTimeoutOrNull(5 * 60_000L) {
                        downloads.states.first { states ->
                            states[item.id] is DownloadState.Installed || states[item.id] is DownloadState.Failed
                        }[item.id]
                    }
                    if (result == DownloadState.Installed) completed++
                    if (result == null) break // Don't stack system approval dialogs.
                }
                _snackbar.value = "Reinstalled $completed of ${items.size} apps. Check failed rows before retrying."
            } finally { _reinstalling.value = false }
        }
    }

    fun install(requested: AppItem) {
        // Update checks report "no direct file" as an empty link, and every Update all
        // path passed that straight through as the download URL. Those apps failed
        // instantly while the rest updated. A link that is not a web address now
        // counts as no link, so the item is resolved like any other.
        val item = requested.downloadUrl?.trim()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
            .let { url -> if (url == requested.downloadUrl) requested else requested.copy(downloadUrl = url) }
        downloads.track(item)
        val active = downloads.states.value[item.id]
        if (active is DownloadState.Downloading || active == DownloadState.Connecting || active == DownloadState.Installing) return
        if (!installer.canRequestInstalls()) {
            _snackbar.value = strings.snackEnableUnknownSources
            runCatching {
                val intent = installer.unknownSourcesIntent()
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                getApplication<Application>().startActivity(intent)
            }
            return
        }

        installJobs[item.id] = viewModelScope.launch {
            downloads.setState(item.id, DownloadState.Connecting)
            // Anything without a URL gets one resolved, not just repo entries waiting
            // on a release. Play has no release to look up — its APK comes from a
            // delivery call that only happens on demand — so gating this on
            // needsReleaseLookup left every Play app reporting "no APK published".
            val target = try {
                val refreshLink = item.source == SourceId.ApkMirror || item.source == SourceId.ApkPure
                (if (refreshLink || item.downloadUrl == null) repository.resolve(item) else item).copy(id = item.id)
            } catch(e: kotlinx.coroutines.CancellationException) { throw e }
            catch(e: Exception) {
                if(item.source == SourceId.ApkMirror) {
                    downloads.setState(item.id, DownloadState.Failed(e.message ?: "APK lookup failed"))
                    _snackbar.value = e.message ?: "APKMirror lookup failed"
                    return@launch
                }
                item
            }

            if (target.downloadUrl == null) {
                downloads.setState(item.id, DownloadState.Failed("No APK in latest release"))
                _snackbar.value = strings.snackNoApkPublished
                return@launch
            }

            val ctx = getApplication<Application>()
            val fetched = downloads.downloadAll(target)
            fetched.onFailure { error ->
                if (error !is kotlinx.coroutines.CancellationException) _snackbar.value = "${item.displayName}: ${error.message ?: "Download failed"}"
            }
            fetched.onSuccess { files ->
                // Manual release/file choices retain the same package and signer gate as Classic.
                if (target.source.isRepoHost || target.customCatalogUrl != null || target.downloadSha256 != null) {
                    val check=withContext(Dispatchers.IO) {
                        com.vythera.vyxelapps.installer.ApkVerifier.verify(getApplication(),files.first(),
                            target.packageName?.takeIf { '.' in it }, target.downloadSignerSha256)
                    }
                    val failure = when {
                        target.downloadSha256?.equals(check.fileSha256, ignoreCase = true) == false ->
                            "The downloaded APK does not match the publisher’s SHA-256 hash."
                        !check.isSafeToInstall -> check.message()
                        else -> null
                    }
                    if (failure != null) {
                        if (target.downloadSha256 != null) withContext(Dispatchers.IO) { files.first().delete() }
                        downloads.setState(item.id, DownloadState.Failed(failure))
                        _snackbar.value = failure
                        return@launch
                    }
                }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                downloads.setState(item.id, DownloadState.Installing)
                // One install at a time. Android shows a single approval prompt, and
                // while it is up Vyxel is in the background and may not open another,
                // so "Update all" used to leave every app after the first waiting on a
                // prompt that never appeared. Downloads still run side by side.
                installGate.lock()
                try {
                    // Remembered against the resolved item, so the history entry records
                    // the version that was actually installed rather than the stale one
                    // the card was showing. The base APK stands for the set.
                    pendingInstalls[item.id] = target to files.first().absolutePath
                    InstallResultReceiver.nameInstall(item.id, item.displayName)
                    installer.installAll(files, item.id).onFailure { error ->
                        pendingInstalls.remove(item.id)
                        // A file that is not a valid archive will not become one; keeping it
                        // only lets the next attempt pick the same broken copy up again.
                        if (error is java.util.zip.ZipException) withContext(Dispatchers.IO) { files.forEach { it.delete() } }
                        _snackbar.value = "${item.displayName}: ${error.message ?: "Install failed"}"
                        downloads.setState(
                            item.id,
                            DownloadState.Failed(error.message ?: "Install failed"),
                        )
                    }
                    val settled = kotlinx.coroutines.withTimeoutOrNull(INSTALL_APPROVAL_TIMEOUT) {
                        downloads.states.first { states -> states[item.id] != DownloadState.Installing }
                    }
                    if (settled == null) {
                        pendingInstalls.remove(item.id)
                        InstallResultReceiver.forget(ctx, item.id)
                        downloads.setState(item.id, DownloadState.Failed("Not approved in time. Tap to try again."))
                    }
                } finally { installGate.unlock() }
            }
        }
    }

    /**
     * Removes an installed app.
     *
     * Expressive could install but not uninstall, so undoing anything meant leaving
     * for Settings or for the Classic shell. Shizuku users get a silent removal; for
     * everyone else the system uninstaller appears and the package list is polled
     * until it confirms, because the system prompt reports nothing back.
     */
    fun uninstall(item: AppItem) {
        // Older history entries were written before package names were recorded, so
        // there is genuinely nothing to uninstall by. Saying so beats a dead button.
        val pkg = item.packageName?.takeIf { it.isNotBlank() } ?: run {
            _snackbar.value = strings.snackNoPackageToRemove
            return
        }
        viewModelScope.launch {
            val removedSilently = runCatching { installer.uninstall(pkg) }.getOrDefault(false)
            if (removedSilently) {
                downloads.clear(item.id)
                refreshInstalled()
                onUninstalled?.invoke(pkg)
                _snackbar.value = strings.snackUninstalled
                return@launch
            }

            // The system dialog gives no callback, so watch for the package going
            // away. Two minutes is long enough to read the prompt and decide.
            repeat(40) {
                kotlinx.coroutines.delay(3_000)
                if (!installedApps.isInstalled(pkg)) {
                    downloads.clear(item.id)
                    refreshInstalled()
                    onUninstalled?.invoke(pkg)
                    _snackbar.value = strings.snackUninstalled
                    return@launch
                }
            }
        }
    }

    /** Lets the shell prune Classic's install history when an app is removed. */
    var onUninstalled: ((String) -> Unit)? = null

    /** Hides an app across every source, or restores it. */
    fun setHidden(item: AppItem, hidden: Boolean) {
        val pkg = item.packageName?.takeIf { it.isNotBlank() } ?: run {
            _snackbar.value = strings.snackCannotHide
            return
        }
        viewModelScope.launch {
            settingsStore.setHidden(pkg, hidden)
            _snackbar.value = if (hidden) {
                String.format(strings.snackHidden, item.displayName)
            } else {
                String.format(strings.snackUnhidden, item.displayName)
            }
            // The home screen holds an already-filtered snapshot, so it has to be
            // rebuilt for the change to be visible there.
            loadHome()
            rerunQuery()
        }
    }

    fun clearHidden() =
        viewModelScope.launch {
            settingsStore.clearHidden()
            _snackbar.value = strings.snackHiddenCleared
            loadHome()
            rerunQuery()
        }

    fun setInstalledSort(sort: com.vythera.vyxelapps.expressive.data.InstalledSort) =
        viewModelScope.launch { settingsStore.setInstalledSort(sort) }

    fun setUpdateExcluded(packageName: String, excluded: Boolean) =
        viewModelScope.launch { settingsStore.setUpdateExcluded(packageName, excluded) }

    fun setAutoUpdateEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoUpdateEnabled(enabled) }
    }

    fun setAutoUpdateWifiOnly(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoUpdateWifiOnly(enabled) }
    }

    fun setAutoUpdateExcluded(packageName: String, excluded: Boolean) {
        viewModelScope.launch { settingsStore.setAutoUpdateExcluded(packageName, excluded) }
    }

    fun setVersionSkipped(packageName: String, version: String, skipped: Boolean) =
        viewModelScope.launch { settingsStore.setVersionSkipped(packageName, version, skipped) }

    fun setPreferredUpdateSource(source: SourceId?) =
        viewModelScope.launch { settingsStore.setPreferredUpdateSource(source) }

    fun setSoftLight(enabled: Boolean) =
        viewModelScope.launch { settingsStore.setSoftLight(enabled) }

    fun setExcludePlayUpdates(excluded: Boolean) =
        viewModelScope.launch { settingsStore.setExcludePlayUpdates(excluded) }

    // ------------------------------------------------------ offline catalogue

    /** What the offline copy holds, for the settings card. Null until first read. */
    private val _offlineStats = MutableStateFlow<com.vythera.vyxelapps.expressive.data.offline.OfflineCatalog.Stats?>(null)
    val offlineStats: StateFlow<com.vythera.vyxelapps.expressive.data.offline.OfflineCatalog.Stats?> =
        _offlineStats.asStateFlow()

    /** The step a manual sync is on, or null when none is running. */
    private val _offlineSyncing = MutableStateFlow<String?>(null)
    val offlineSyncing: StateFlow<String?> = _offlineSyncing.asStateFlow()

    fun refreshOfflineStats() {
        viewModelScope.launch(Dispatchers.IO) {
            _offlineStats.value = runCatching { repository.offline.stats() }.getOrNull()
        }
    }

    /**
     * A sync started from the settings card.
     *
     * Forced — every source is asked again however recently it synced — and not held
     * to the Wi-Fi rule: someone tapping "Sync now" on mobile data means it.
     */
    fun syncOfflineNow() {
        if (_offlineSyncing.value != null) return
        viewModelScope.launch {
            _offlineSyncing.value = strings.offlineSyncStarting
            val current = settings.value
            val report = runCatching {
                repository.syncOffline(
                    enabled = enabledSources(),
                    force = true,
                    limitMb = current.offlineLimitMb,
                    onProgress = { step -> _offlineSyncing.value = step },
                )
            }.getOrNull()
            _offlineSyncing.value = null
            refreshOfflineStats()
            _snackbar.value = when {
                report == null -> strings.offlineSyncFailed
                report.synced.isEmpty() -> strings.offlineSyncFailed
                else -> String.format(
                    strings.offlineSyncDone,
                    report.synced.size,
                    report.changedRows,
                )
            }
        }
    }

    fun setOfflineCatalog(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setOfflineCatalog(enabled) }
    }

    fun setOfflineWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch { settingsStore.setOfflineWifiOnly(wifiOnly) }
    }

    fun setOfflineLimitMb(megabytes: Int) {
        viewModelScope.launch {
            settingsStore.setOfflineLimitMb(megabytes)
            // A lower ceiling applies now, not at the next scheduled sync.
            withContext(Dispatchers.IO) {
                runCatching { repository.offline.trimTo(megabytes * 1024L * 1024L) }
            }
            refreshOfflineStats()
        }
    }

    fun clearOfflineCatalog() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.offline.clear() }
            refreshOfflineStats()
        }
    }

    // ---------------------------------------------------------- root modules

    private val _modules = MutableStateFlow<List<AppItem>>(emptyList())
    val modules: StateFlow<List<AppItem>> = _modules.asStateFlow()

    private val _modulesLoading = MutableStateFlow(false)
    val modulesLoading: StateFlow<Boolean> = _modulesLoading.asStateFlow()

    /**
     * Loads the module catalogue for the Modules screen.
     *
     * Called when that screen opens rather than at startup: the Alt Repo's second
     * phase is a hundred-odd small requests, and paying for it on every launch to
     * populate a screen most sessions never open would be a poor trade. Once loaded
     * it is kept, so reopening the screen is instant.
     */
    fun loadModules(force: Boolean = false) {
        if (!force && _modules.value.isNotEmpty()) return
        if (_modulesLoading.value) return
        viewModelScope.launch {
            _modulesLoading.value = true
            runCatching { repository.modules() }
                .onSuccess { _modules.value = visible(it) }
                .onFailure { _snackbar.value = it.message ?: strings.snackCatalogFailed }
            _modulesLoading.value = false
        }
    }

    /**
     * Saves a module zip into the public Downloads folder.
     *
     * Deliberately the *system* download manager rather than Vyxel's own: a module
     * has to end up somewhere a root manager's file picker can reach it, and Vyxel's
     * cache directory is private storage that Magisk cannot open. This also gets the
     * notification and the Downloads entry the user expects for a file they will go
     * looking for later.
     */
    fun downloadModuleZip(item: AppItem) {
        val url = item.downloadUrl ?: run {
            _snackbar.value = strings.snackModuleFailed
            return
        }
        val app = getApplication<Application>()
        val fileName = buildString {
            append(item.displayName.replace(Regex("[^A-Za-z0-9._-]"), "_"))
            item.version?.let { append('-').append(it) }
            append(".zip")
        }

        val ok = runCatching {
            val request = android.app.DownloadManager.Request(
                android.net.Uri.parse(com.vythera.vyxelapps.expressive.core.net.NetRoutes.rewrite(url))
            )
                .setTitle(item.displayName)
                .setDescription("Root module · Vyxel Apps")
                .setNotificationVisibility(
                    android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                .setDestinationInExternalPublicDir(
                    android.os.Environment.DIRECTORY_DOWNLOADS,
                    fileName,
                )
            val manager = app.getSystemService(android.content.Context.DOWNLOAD_SERVICE)
                as android.app.DownloadManager
            manager.enqueue(request)
        }.isSuccess

        _snackbar.value = if (ok) {
            String.format(strings.snackModuleDownloading, item.displayName)
        } else {
            strings.snackModuleFailed
        }
    }

    /**
     * Saves an app's APK to Downloads/Vyxel instead of installing it.
     *
     * Handed to the system download manager, like a module zip, so it survives Vyxel
     * being closed and ends in a notification that opens the installer. A split
     * install is saved as its whole set in one folder — the base alone does not run,
     * and a copy that cannot be installed is not a copy worth keeping.
     */
    fun saveApk(item: AppItem) {
        viewModelScope.launch {
            val target = try {
                if(item.source == SourceId.ApkMirror || item.downloadUrl == null) repository.resolve(item) else item
            } catch(e: kotlinx.coroutines.CancellationException) { throw e }
            catch(e: Exception) {
                if(item.source == SourceId.ApkMirror) {
                    _snackbar.value = e.message ?: "APKMirror lookup failed"
                    return@launch
                }
                item
            }
            val base = target.downloadUrl ?: run {
                _snackbar.value = strings.snackNoApkPublished
                return@launch
            }
            val safe = Regex("[^A-Za-z0-9._-]")
            val stem = buildString {
                append(target.displayName.replace(safe, "_").trim('_').ifBlank { "app" })
                target.version?.takeIf { it.isNotBlank() }
                    ?.let { append('-').append(it.replace(safe, "_")) }
            }
            val bundleFile = base.substringBefore('?').endsWith(".xapk", ignoreCase = true)
            val extension = if(target.downloadFormat == "APKM") "apkm" else if(bundleFile) "xapk" else "apk"
            val urls = listOf(base) + target.splitUrls
            val names = if (urls.size == 1) {
                listOf("Vyxel/$stem.$extension")
            } else {
                urls.indices.map { i ->
                    if (i == 0) "Vyxel/$stem/base.apk" else "Vyxel/$stem/split_$i.apk"
                }
            }

            val app = getApplication<Application>()
            val ok = runCatching {
                val manager = app.getSystemService(android.content.Context.DOWNLOAD_SERVICE)
                    as android.app.DownloadManager
                urls.zip(names).forEach { (url, name) ->
                    val request = android.app.DownloadManager.Request(
                android.net.Uri.parse(com.vythera.vyxelapps.expressive.core.net.NetRoutes.rewrite(url))
            )
                        .setTitle(target.displayName)
                        .setDescription(name.substringAfterLast('/'))
                        .setMimeType(if(target.downloadFormat == "APKM") "application/vnd.apkm" else "application/vnd.android.package-archive")
                        .setNotificationVisibility(
                            android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                        )
                        .setDestinationInExternalPublicDir(
                            android.os.Environment.DIRECTORY_DOWNLOADS,
                            name,
                        )
                    manager.enqueue(request)
                }
            }.isSuccess

            _snackbar.value = if (ok) strings.snackApkSaving else strings.snackApkSaveFailed
        }
    }

    // ------------------------------------------------------- root module install

    /** Live state of a module flash, driving the console sheet. */
    data class ModuleInstallState(
        val item: AppItem? = null,
        val lines: List<String> = emptyList(),
        val running: Boolean = false,
        val success: Boolean? = null,
    )

    private val _moduleInstall = MutableStateFlow(ModuleInstallState())
    val moduleInstall: StateFlow<ModuleInstallState> = _moduleInstall.asStateFlow()

    private val _rootManager = MutableStateFlow<com.vythera.vyxelapps.root.RootManager>(
        com.vythera.vyxelapps.root.RootManager.None
    )
    val rootManager: StateFlow<com.vythera.vyxelapps.root.RootManager> = _rootManager.asStateFlow()

    private val _rootChecking = MutableStateFlow(false)
    val rootChecking: StateFlow<Boolean> = _rootChecking.asStateFlow()

    /**
     * Asks for root and identifies the manager.
     *
     * Only ever called from a deliberate tap — the Settings card's Check button, or
     * an Install on a module. Probing on launch would put an su prompt in front of
     * every user the first time they open the app, most of whom have no root at all.
     */
    fun checkRoot() {
        if (_rootChecking.value) return
        viewModelScope.launch {
            _rootChecking.value = true
            _rootManager.value = runCatching { com.vythera.vyxelapps.root.RootAccess.detectManager() }
                .getOrDefault(com.vythera.vyxelapps.root.RootManager.None)
            _rootChecking.value = false
        }
    }

    /**
     * Downloads a module and flashes it through the device's root manager.
     *
     * The manager's own stdout is streamed into [moduleInstall] rather than reduced
     * to a spinner and a verdict: module installers print their compatibility checks
     * and their reasons for refusing, and throwing that away turns "your kernel is
     * too old" into a silent no-op the user cannot debug.
     *
     * Rebooting afterwards is offered, never automatic.
     */
    fun installModule(item: AppItem) {
        if (_moduleInstall.value.running) return
        viewModelScope.launch {
            _moduleInstall.value = ModuleInstallState(item = item, running = true)

            fun log(line: String) {
                _moduleInstall.value = _moduleInstall.value.let {
                    it.copy(lines = it.lines + line)
                }
            }

            val manager = _rootManager.value.takeIf { it.available }
                ?: runCatching { com.vythera.vyxelapps.root.RootAccess.detectManager() }
                    .getOrDefault(com.vythera.vyxelapps.root.RootManager.None)
                    .also { _rootManager.value = it }

            if (!manager.available) {
                log("No root manager found on this device.")
                log("Magisk, KernelSU or APatch is needed to flash a module.")
                _moduleInstall.value = _moduleInstall.value.copy(running = false, success = false)
                return@launch
            }

            // A repo-listed module has no download until its release is looked up.
            val target = if (item.downloadUrl == null) {
                log("Looking up the latest release…")
                runCatching { repository.resolve(item) }.getOrDefault(item)
            } else item

            if (target.downloadUrl == null) {
                log("This module has no downloadable zip.")
                _moduleInstall.value = _moduleInstall.value.copy(running = false, success = false)
                return@launch
            }

            log("Downloading ${target.displayName}…")
            val file = downloads.download(target).getOrElse { error ->
                log("Download failed: ${error.message}")
                _moduleInstall.value = _moduleInstall.value.copy(running = false, success = false)
                return@launch
            }

            log("Installing with ${manager.label}…")
            val ok = com.vythera.vyxelapps.root.RootAccess.installModule(file, manager) { line ->
                log(line)
            }
            log(if (ok) "Done. Reboot to activate." else "Install failed.")
            _moduleInstall.value = _moduleInstall.value.copy(running = false, success = ok)
        }
    }

    fun dismissModuleInstall() {
        if (_moduleInstall.value.running) return
        _moduleInstall.value = ModuleInstallState()
    }

    /** Reboots, only ever from an explicit confirmation in the console sheet. */
    fun rebootDevice() {
        viewModelScope.launch { runCatching { com.vythera.vyxelapps.root.RootAccess.reboot() } }
    }

    fun open(item: AppItem) {
        val pkg = item.packageName ?: return
        if (!installedApps.launch(pkg)) {
            _snackbar.value = strings.snackNoLauncher
        }
    }

    fun cancelDownload(item: AppItem) {
        installJobs.remove(item.id)?.cancel()
        downloads.setState(item.id, DownloadState.Failed("Cancelled"))
    }

    // --------------------------------------------------------------- updates

    /** Re-reads the device's package list; cheap, and safe to call on every visit. */
    private var lastInstalledRefresh = 0L
    fun refreshInstalled(force: Boolean = false) {
        if(installedRefreshJob?.isActive==true) return
        val now=android.os.SystemClock.elapsedRealtime()
        if(!force && now-lastInstalledRefresh<30_000L && _installedSnapshot.value!=null) return
        installedRefreshJob = viewModelScope.launch {
            val onDevice = installedApps.installed()
            lastInstalledRefresh=android.os.SystemClock.elapsedRealtime()
            val previous = _installed.value
            com.vythera.vyxelapps.expressive.ui.components.invalidateDeviceIcons(
                (previous.keys + onDevice.keys).filter { previous[it] != onDevice[it] }
            )
            _installed.value = onDevice
            _installedSnapshot.value = onDevice
            // An update the user has since applied — here, in another store, or by
            // hand — leaves the list as soon as the device says so, rather than
            // sitting there offering the version already installed. An app that has
            // been *uninstalled* goes the same way: there is nothing left to update,
            // and the row used to sit there offering a build for an app the user had
            // deliberately removed. Restore rows from a backup are the exception.
            _updates.value = _updates.value.filterNot { candidate ->
                if (candidate.restorable) return@filterNot false
                val current = onDevice[candidate.installed.packageName]
                current == null || !candidate.available.isUpdateFor(current)
            }
        }
    }

    override fun onCleared() {
        runCatching { getApplication<Application>().unregisterReceiver(packageReceiver) }
        com.vythera.vyxelapps.expressive.install.TransferService.sync(getApplication(), 0)
        super.onCleared()
    }

    fun scanUpdates() {
        if (_scanningUpdates.value) return
        _scanningUpdates.value = true
        viewModelScope.launch {
            try {
                val catalog = repository.androidCatalog()
                _updates.value = installedApps.findUpdates(catalog)
                refreshInstalled()
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                _snackbar.value = error.message ?: strings.snackUpdateScanFailed
            } finally {
                _scanningUpdates.value = false
            }
        }
    }

    // -------------------------------------------------------------- settings

    fun setSkin(skin: com.vythera.vyxelapps.expressive.ui.theme.VyxelSkin) =
        viewModelScope.launch { settingsStore.setSkin(skin) }

    fun setThemeMode(mode: com.vythera.vyxelapps.expressive.ui.theme.ThemeMode) =
        viewModelScope.launch { settingsStore.setThemeMode(mode) }

    fun setDynamicColor(enabled: Boolean) =
        viewModelScope.launch { settingsStore.setDynamicColor(enabled) }

    fun setMotionIntensity(intensity: com.vythera.vyxelapps.expressive.ui.theme.MotionIntensity) =
        viewModelScope.launch { settingsStore.setMotionIntensity(intensity) }

    fun setApkMirrorKey(key: String) = viewModelScope.launch {
        try {
            withContext(Dispatchers.IO) { apkMirrorKeyStore.save(key) }
            _apkMirrorKeyPresent.value = key.isNotBlank()
            _snackbar.value = if(key.isBlank()) "Parse API key removed" else "Parse API key saved on this device"
        } catch(e: Exception) { _snackbar.value = "Could not securely save the Parse API key" }
    }

    fun openApkMirror(link: String) {
        val item=com.vythera.vyxelapps.expressive.data.source.ApkMirrorApi.app(link)
        if(item == null) _snackbar.value = "Enter an APKMirror app URL or developer/app slug"
        else select(item)
    }

    fun setGithubToken(token: String) =
        viewModelScope.launch {
            // Pasted tokens routinely carry whitespace or a trailing newline, which
            // GitHub rejects as malformed credentials.
            settingsStore.setGithubToken(token.trim())
            _snackbar.value = if (token.isBlank()) strings.snackTokenCleared else strings.snackTokenSaved
        }

    fun setShowDescriptions(enabled: Boolean) =
        viewModelScope.launch { settingsStore.setShowDescriptions(enabled) }

    fun setFetchAllSources(enabled: Boolean) =
        viewModelScope.launch {
            settingsStore.setFetchAllSources(enabled)
            loadHome()
        }

    fun setSafeSearch(enabled: Boolean) =
        viewModelScope.launch { settingsStore.setSafeSearch(enabled) }

    fun setSearchTopShortcut(enabled: Boolean) =
        viewModelScope.launch { settingsStore.setSearchTopShortcut(enabled) }

    fun setShowDesktopSources(enabled: Boolean) =
        viewModelScope.launch {
            settingsStore.setShowDesktopSources(enabled)
            loadHome()
        }

    fun toggleSource(source: SourceId, enabled: Boolean) =
        viewModelScope.launch {
            settingsStore.toggleSource(source, enabled)
            loadHome()
        }

    // ------------------------------------------------------------ Classic shell

    private val _sourceCatalogs = MutableStateFlow<Map<SourceId, List<AppItem>>>(emptyMap())

    /**
     * Per-source catalogues, for Classic's source pages.
     *
     * Seeded from the home rails, which are already in memory, then refreshed from
     * the source itself — the rail is capped at what the home screen needed, and a
     * page dedicated to one source should show more than a home rail's worth.
     */
    val sourceCatalogs: StateFlow<Map<SourceId, List<AppItem>>> = _sourceCatalogs.asStateFlow()

    private val loadingSources = mutableSetOf<SourceId>()

    fun loadSourceCatalog(id: SourceId) {
        val fromRail = _home.value.rails.firstOrNull { it.source == id }?.items.orEmpty()
        if (fromRail.isNotEmpty() && _sourceCatalogs.value[id].isNullOrEmpty()) {
            _sourceCatalogs.update { it + (id to fromRail) }
        }
        // One fetch per source per session. These pages are re-entered constantly —
        // every back press from a detail page lands on one — and a source that is
        // slow to answer would be re-asked each time.
        if (!loadingSources.add(id)) return
        viewModelScope.launch {
            val items = runCatching { repository.catalogFor(id) }.getOrDefault(emptyList())
            if (items.isNotEmpty()) _sourceCatalogs.update { it + (id to items) }
        }
    }

    private val _sourceListings = MutableStateFlow<
        Map<Pair<SourceId, com.vythera.vyxelapps.expressive.data.source.Listing>, List<AppItem>>
        >(emptyMap())

    /**
     * A source page's tabs, each from the source's own ordering where it has one.
     *
     * Absent until it arrives — the page shows its local reordering meanwhile — and
     * absent for good when the source has nothing of its own to offer for that tab.
     */
    val sourceListings: StateFlow<
        Map<Pair<SourceId, com.vythera.vyxelapps.expressive.data.source.Listing>, List<AppItem>>
        > = _sourceListings.asStateFlow()

    private val loadingListings =
        mutableSetOf<Pair<SourceId, com.vythera.vyxelapps.expressive.data.source.Listing>>()

    fun loadSourceListing(
        id: SourceId,
        listing: com.vythera.vyxelapps.expressive.data.source.Listing,
    ) {
        val key = id to listing
        if (!loadingListings.add(key)) return
        viewModelScope.launch {
            val items = runCatching { repository.listingFor(id, listing) }
                .getOrDefault(emptyList())
            // Nothing back is either "no ordering of its own" (free to ask again) or a
            // failed request (worth asking again next visit), so it is not remembered.
            if (items.isNotEmpty()) _sourceListings.update { it + (key to items) }
            else loadingListings.remove(key)
        }
    }

    fun isFollowed(id: SourceId): Boolean = settings.value.followedSources.contains(id)

    fun toggleFollow(id: SourceId) = viewModelScope.launch {
        settingsStore.toggleFollow(id, !isFollowed(id))
    }

    /**
     * A shuffled handful drawn from everything currently loaded.
     *
     * Seeded per call so "shuffle again" actually produces a different set, and
     * drawn from the rails rather than from a fresh fetch: the point of the screen
     * is to surface something already in the catalogue that the reader would never
     * have searched for.
     */
    /**
     * Everything browsable right now for Explore: the home rails plus the CDN index
     * already held for search, limited to enabled sources and without hidden apps or
     * root modules (those have their own page).
     */
    fun explorePool(): List<AppItem> {
        val enabled = enabledSources()
        val home = _home.value
        return visible(home.hero + home.rails.flatMap { it.items } + repository.loadedCatalog(enabled))
            .filter { it.source in enabled && it.platform != com.vythera.vyxelapps.expressive.data.model.Platform.Module && it.isLikelyApp() }
            .distinctBy { Triple(it.source, it.sourceCodeUrl ?: it.author, it.packageName ?: it.id) }
    }

    fun randomPicks(count: Int = 30, seed: Long = System.currentTimeMillis()): List<AppItem> {
        val pool = (_home.value.rails.flatMap { it.items } + _home.value.hero)
            .filter { it.platform == com.vythera.vyxelapps.expressive.data.model.Platform.Android }
            .distinctBy { it.packageName ?: it.id }
        return pool.shuffled(java.util.Random(seed)).take(count)
    }

    // ------------------------------------------------------- backup / restore

    /**
     * Connects file backups to the whole app's data (favourites, settings, follows …).
     * Set by the activity; without it the export falls back to the installed list only.
     */
    var syncBridge: com.vythera.vyxelapps.store.SyncBridge? = null

    /** Writes a version 2 backup (see SyncPayload) to a user-chosen document. */
    fun exportBackup(context: android.content.Context, uri: android.net.Uri) {
        viewModelScope.launch {
            val ok = runCatching {
                val payload = syncBridge?.current()
                    ?: com.vythera.vyxelapps.store.sync.SyncPayload(
                        exportedAt = System.currentTimeMillis(),
                        apps = com.vythera.vyxelapps.store.sync.AppsSection(installed = installedApps.installed().filterValues { !it.isSystem }.keys.sorted()),
                    )
                val text = com.vythera.vyxelapps.store.sync.SyncCodec.encode(payload.copy(exportedAt = System.currentTimeMillis()))
                withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out -> out.write(text.toByteArray()) }
                        ?: error("Could not open destination")
                }
            }.isSuccess
            _snackbar.value = if (ok) strings.snackBackupExported else strings.snackExportFailed
        }
    }

    /** Reads a version 1 or 2 backup, restores its settings and lists missing apps as restorable. */
    fun importBackup(context: android.content.Context, uri: android.net.Uri) {
        viewModelScope.launch {
            val result = runCatching {
                val text = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not read file")
                }
                val payload = com.vythera.vyxelapps.store.sync.SyncCodec.decode(text)
                // A v2 file carries settings too; a v1 file only has its app list.
                syncBridge?.apply(payload.copy(apps = null))
                markRestorable(payload.apps?.installed.orEmpty())
            }
            result.onSuccess { (missing, found) ->
                _snackbar.value = when {
                    missing == 0 -> "All backed-up apps are already installed"
                    found == 0 -> "$missing missing, none available in your sources"
                    else -> "$found of $missing restorable — see Updates"
                }
            }.onFailure { _snackbar.value = String.format(strings.snackImportFailed, it.message?.take(60).orEmpty()) }
        }
    }

    /**
     * Offers the backed-up apps that aren't on this phone as restorable rows in
     * Updates, matched against the catalogue. Returns (missing, found in sources).
     */
    suspend fun markRestorable(packages: List<String>): Pair<Int, Int> {
        val onDevice = installedApps.installed().keys
        val missing = packages.filterNot { it in onDevice }
        if (missing.isEmpty()) return 0 to 0
        val catalog = repository.androidCatalog()
        _updates.value = catalog
            .filter { it.packageName in missing && it.downloadUrl != null }
            .distinctBy { it.dedupeKey }
            .map {
                UpdateCandidate(
                    installed = InstalledApp(it.packageName.orEmpty(), "", 0L, false),
                    available = it,
                    restorable = true,
                )
            }
        return missing.size to _updates.value.size
    }

    /** Store-side settings from an account backup; absent sections are left as they are. */
    suspend fun applySynced(payload: com.vythera.vyxelapps.store.sync.SyncPayload) {
        payload.appearance?.let { a ->
            a.themeMode?.let { runCatching { settingsStore.setThemeMode(com.vythera.vyxelapps.expressive.ui.theme.ThemeMode.valueOf(it)) } }
            a.motion?.let { runCatching { settingsStore.setMotionIntensity(com.vythera.vyxelapps.expressive.ui.theme.MotionIntensity.valueOf(it)) } }
            settingsStore.setDynamicColor(a.dynamicColor)
            a.softLight?.let { settingsStore.setSoftLight(it) }
            a.skin?.let { name -> runCatching { com.vythera.vyxelapps.expressive.ui.theme.VyxelSkin.valueOf(name) }.getOrNull() }
                ?.let { settingsStore.setSkin(it) }
        }
        payload.sources?.let { settingsStore.applySyncedSources(it.enabled, it.followed, it.hidden) }
        payload.preferences?.let { p ->
            settingsStore.setShowDescriptions(p.showDescriptions)
            settingsStore.setSafeSearch(p.safeSearch)
            settingsStore.setShowDesktopSources(p.desktopSources)
            settingsStore.setFetchAllSources(p.fetchAllSources)
            settingsStore.restoreUpdatePreferences(p.excludedUpdatePackages, p.skippedUpdateVersions, p.excludePlayUpdates)
            settingsStore.restoreSourcePreferences(p.preferredUpdateSource, p.sourceLocks)
            p.searchTopShortcut?.let { settingsStore.setSearchTopShortcut(it) }
        }
        payload.library?.let { feed.replaceSubscriptions(it.follows) }
        if (payload.sources != null || payload.preferences != null) loadHome()
    }

    fun clearDownloadCache() {
        val freed = downloads.clearCache()
        _snackbar.value = String.format(strings.snackFreed, formatSize(freed))
    }

    fun downloadCacheSize(): Long = downloads.cacheSize()

    fun dismissSnackbar() { _snackbar.value = null }
}

/** Id prefixes of rows synthesised from the device or the update engines. */
private val PLACEHOLDER_ROWS = setOf("installed", "update", "scan", "tracked")

/** Sources whose full entries live in a local index file. */
private val INDEX_SOURCES = setOf(SourceId.FDroid, SourceId.IzzyOnDroid, SourceId.Repos)

