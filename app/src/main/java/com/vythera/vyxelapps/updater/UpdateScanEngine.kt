package com.vythera.vyxelapps.updater

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class UpdateScanEngine(
    private val context: Context,
    private val githubToken: String = "",
    private val additionalGitHubApps: List<GHApp> = emptyList(),
    /**
     * Packages the reader locked to one source. Only that source's answer counts for
     * them: a newer build elsewhere is not an update to an app pinned to this store.
     */
    private val locks: Map<String, com.vythera.vyxelapps.expressive.data.model.SourceId> = emptyMap(),
    private val policy: UpdatePolicy = UpdatePolicy(sourceLocks = locks),
    /** Package to app id, for apps tracked from one of the reader's own repositories. */
    private val customTracked: Map<String, String> = emptyMap(),
    private val customRepos: List<com.vythera.vyxelapps.CustomRepo> = emptyList(),
    /** Offer GitHub pre-releases as updates; the reader opts in under "Show pre-releases". */
    private val includePrereleases: Boolean = false,
) {
    private val gson = Gson()
    private companion object { const val CUSTOM_REPO_TTL = 3 * 60 * 60 * 1000L }

    // ── HTTP clients ──────────────────────────────────────────────────────────

    /**
     * Client for the F-Droid-protocol repos.
     *
     * `callTimeout` bounds the *whole* call, body download included. At 30s the
     * F-Droid and IzzyOnDroid index downloads (tens of MB) were cancelled mid-body on
     * every single scan — surfacing as `StreamResetException: stream was reset:
     * CANCEL` — which is why "Scan all sources" never returned anything from the two
     * most important sources. Connect/read timeouts still catch a dead server; only
     * the total-duration cap needed to grow.
     */
    private fun baseClient() = OkHttpClient.Builder()
        // Follows the F-Droid mirror chosen in Settings, like every other client.
        .addInterceptor(com.vythera.vyxelapps.expressive.core.net.NetRoutes.interceptor)
        .connectTimeout(20, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES)
        .readTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun githubClient() = OkHttpClient.Builder()
        // ETags: an unchanged release list comes back 304 and costs no quota.
        .cache(com.vythera.vyxelapps.expressive.core.net.Net.httpCache)
        .connectTimeout(20, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        // A scan spends the same GitHub budget the search screen does, so its
        // responses have to feed the quota meter too — otherwise the number in
        // Settings would read "full" right after a scan had emptied it.
        .addNetworkInterceptor(com.vythera.vyxelapps.api.GitHubRateLimit.interceptor)
        .apply {
            if (githubToken.isNotEmpty()) {
                addInterceptor { chain ->
                    chain.proceed(
                        chain.request().newBuilder()
                            .header("Authorization", "token $githubToken")
                            .build()
                    )
                }
            }
        }
        .build()

    private fun aptoideClient() = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", AptoideScanRepository.UserAgent)
                    .build()
            )
        }
        .build()

    // ── Retrofit instances ────────────────────────────────────────────────────

    private fun <T> retrofit(baseUrl: String, client: OkHttpClient, cls: Class<T>): T =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(cls)

    private val fdroidMainSvc  by lazy {
        retrofit("https://f-droid.org/repo/",            baseClient(), FdroidScanService::class.java)
    }
    private val fdroidIzzySvc  by lazy {
        retrofit("https://apt.izzysoft.de/fdroid/repo/", baseClient(), FdroidScanService::class.java)
    }
    private val githubSvc by lazy {
        retrofit("https://api.github.com",               githubClient(), GitHubScanService::class.java)
    }
    private val gitlabSvc by lazy {
        retrofit("https://gitlab.com/",                  baseClient(), GitLabScanService::class.java)
    }
    private val aptoideSvc by lazy {
        retrofit("https://ws75.aptoide.com/api/7/",      aptoideClient(), AptoideScanService::class.java)
    }
    private val apkPureSvc by lazy {
        retrofit("https://tapi.pureapk.com/",            baseClient(), ApkPureScanService::class.java)
    }

    // ── Repositories ──────────────────────────────────────────────────────────

    private val appRepo       by lazy { AppScanRepository(context) }
    private val fdroidMain    by lazy { FdroidScanRepository(fdroidMainSvc,  "https://f-droid.org/repo/",            FdroidUpdaterSource) }
    private val fdroidIzzy    by lazy { FdroidScanRepository(fdroidIzzySvc,  "https://apt.izzysoft.de/fdroid/repo/", IzzyUpdaterSource) }
    private val githubRepo    by lazy { GitHubScanRepository(githubSvc, includePrereleases) }
    private val gitlabRepo    by lazy { GitLabScanRepository(gitlabSvc) }
    private val aptoideRepo   by lazy { AptoideScanRepository(context, aptoideSvc) }

    /**
     * APKPure — the update path for apps that only exist on Google Play.
     *
     * Every other source here is open-source-only by construction: F-Droid and
     * IzzyOnDroid build from source, and the repo hosts have what their authors
     * pushed. So a scan found updates for the FOSS half of a phone and reported
     * nothing at all for the half that came from Play, which reads as the scan being
     * broken rather than the sources being narrow.
     *
     * It was written, tested against, and then never wired in — this repository has
     * been dead code. Its signature check is what makes it safe to use: an update is
     * only reported when the candidate's signing certificate matches the one already
     * installed, so a repackaged build under a real package name is dropped rather
     * than offered as an upgrade.
     */
    private val apkPureRepo   by lazy { ApkPureScanRepository(apkPureSvc, gson) }

    /**
     * Updates for apps tracked from the reader's own F-Droid repositories.
     *
     * Read through the same catalog the repository's page uses, so a repository
     * pinned to a signing fingerprint is verified here too. Android itself refuses
     * an update signed by someone else, so no file is offered on trust alone.
     */
    private suspend fun customRepoUpdates(apps: List<ScannedApp>): List<AppScanResult> {
        val api = android.os.Build.VERSION.SDK_INT
        return apps.groupBy { customTracked.getValue(it.packageName).substringBefore(':') }.flatMap { (_, group) ->
            val source = com.vythera.vyxelapps.expressive.data.customCatalogFor(customRepos,
                customTracked.getValue(group.first().packageName), context.cacheDir, CUSTOM_REPO_TTL) ?: return@flatMap emptyList()
            val catalog = runCatching { source.catalog() }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                Log.w("UpdateScanEngine", "Custom repository unavailable (${it.javaClass.simpleName})")
            }.getOrNull() ?: return@flatMap emptyList()
            val byPackage = catalog.associateBy { it.packageName }
            group.mapNotNull { installed ->
                val entry = byPackage[installed.packageName] ?: return@mapNotNull null
                val link = entry.downloadUrl ?: return@mapNotNull null
                if (entry.minSdk > api) return@mapNotNull null
                val newer = entry.versionCode > installed.versionCode &&
                    !com.vythera.vyxelapps.isNotNewerVersion(entry.version, installed.version)
                AppScanResult(entry.displayName, installed.packageName, installed.version, entry.version.orEmpty(),
                    CustomRepoUpdaterSource, entry.iconUrl.orEmpty(), ScanLink.Url(link, entry.sizeBytes),
                    entry.changelog.orEmpty(), hasUpdate = newer)
            }
        }
    }

    // ── Main scan function ────────────────────────────────────────────────────

    fun scan(): Flow<List<AppScanResult>> = flow {
        appRepo.getApps().collect { result ->
            result.onSuccess { apps ->
                val eligible = apps.filter { policy.allowsPackage(it.packageName, it.installerPackage) }
                if (eligible.isEmpty()) { emit(emptyList()); return@onSuccess }
                // Disabled sources must not start requests, even if their old results are cached.
                val sources = buildList<Flow<List<AppScanResult>>> {
                    suspend fun addSource(source: UpdaterSource, updates: suspend (List<ScannedApp>) -> Flow<List<AppScanResult>>) {
                        val id = source.catalogSource()
                        val candidates = eligible.filter { policy.sourceLocks[it.packageName]?.let { locked -> locked == id } != false }
                        if (id in policy.enabledSources && candidates.isNotEmpty())
                            add(updates(candidates).onStart { emit(emptyList()) }.catch {
                                if (it is kotlinx.coroutines.CancellationException) throw it
                                emit(emptyList())
                            })
                    }
                    addSource(FdroidUpdaterSource) { fdroidMain.updates(it) }
                    addSource(IzzyUpdaterSource) { fdroidIzzy.updates(it) }
                    addSource(GitHubUpdaterSource) { githubRepo.updates(it, additionalGitHubApps) }
                    addSource(GitLabUpdaterSource) { gitlabRepo.updates(it) }
                    addSource(AptoideUpdaterSource) { aptoideRepo.updates(it) }
                    addSource(ApkPureUpdaterSource) { apkPureRepo.updates(it) }
                    val fromCustom = eligible.filter { it.packageName in customTracked &&
                        policy.sourceLocks[it.packageName]?.let { locked -> locked == com.vythera.vyxelapps.expressive.data.model.SourceId.Repos } != false }
                    if (fromCustom.isNotEmpty()) add(flow { emit(customRepoUpdates(fromCustom)) }.onStart { emit(emptyList()) }.catch {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        emit(emptyList())
                    })
                }
                if (sources.isEmpty()) { emit(emptyList()); return@onSuccess }
                sources.combineFlows { all ->
                    emit(selectScanResults(all.flatMap { it }, policy))
                }.collect()
            }.onFailure {
                Log.e("UpdateScanEngine", "Error getting installed apps", it)
                emit(emptyList())
            }
        }
    }.catch {
        if (it is kotlinx.coroutines.CancellationException) throw it
        Log.e("UpdateScanEngine", "Scan failed", it)
        emit(emptyList())
    }.flowOn(Dispatchers.IO)

}
