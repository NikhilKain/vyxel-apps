package com.vythera.vyxelapps.updater

import android.content.Context
import com.vythera.vyxelapps.expressive.data.toAppItem
import com.google.gson.*
import com.google.gson.reflect.TypeToken
import com.vythera.vyxelapps.PreferencesManager
import com.vythera.vyxelapps.expressive.data.SettingsStore
import com.vythera.vyxelapps.expressive.data.feed.ActivityFeed
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

/** One installed-package scan used by the foreground, worker and persisted results. */
object InstalledUpdateScanner {
    private val json = GsonBuilder().registerTypeAdapter(ScanLink::class.java,
        JsonDeserializer<ScanLink> { value, _, _ ->
            val obj=value.asJsonObject
            val url=obj.get("link")?.asString
            when {url==null -> ScanLink.Empty;obj.has("size") -> ScanLink.Url(url,obj.get("size").asLong);else -> ScanLink.Xapk(url)}
        }).create()

    fun cached(context: Context): List<AppScanResult> = runCatching {
        json.fromJson<List<AppScanResult>>(context.getSharedPreferences("vyxel_prefs",0).getString("installed_update_scan", "[]"),
            object: TypeToken<List<AppScanResult>>() {}.type) ?: emptyList()
    }.getOrDefault(emptyList())

    fun save(context: Context, results: List<AppScanResult>) {
        context.getSharedPreferences("vyxel_prefs",0).edit().putString("installed_update_scan",json.toJson(results))
            .putLong("installed_update_scan_at",System.currentTimeMillis()).remove("widget_checking_until").apply()
        runCatching { com.vythera.vyxelapps.TodayWidgetProvider.refreshAll(context) }
    }

    /** Re-read preferences before posting a worker digest; a scan may run for minutes. */
    suspend fun allowedNow(context: Context, results: List<AppScanResult>): List<AppScanResult> {
        val policy = SettingsStore(context).settings.first().updatePolicy()
        val installed = com.vythera.vyxelapps.expressive.install.InstalledApps(context).installed()
        return results.filter { result -> result.packageName in installed &&
            policy.allows(result, installed[result.packageName]?.installerPackage) }
    }

    fun scan(context: Context): Flow<List<AppScanResult>> = flow {
        val connectivity=context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network=connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        if(network?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)!=true)
            throw java.io.IOException("No network available for update checks")
        val prefs=PreferencesManager(context)
        val settings=prefs.loadSettings()
        val store=SettingsStore(context).settings.first()
        val tracked=settings.trackedApps.mapNotNull { item ->
            if (item.toAppItem().source != SourceId.GitHub || item.packageName.isBlank()) return@mapNotNull null
            val parts=item.repoFullName.trim('/').split('/')
            if(parts.size==2) GHApp(item.packageName,parts[0],parts[1]) else null
        }
        val history=prefs.loadInstallHistory().sortedByDescending {it.installedAt}
            .filter {it.source.isNullOrBlank() || it.source=="github"}
            .filter {'.' in it.packageName && it.ownerLogin.isNotBlank() && it.repoName.isNotBlank()}
            .map {GHApp(it.packageName,it.ownerLogin,it.repoName)}
        val follows=ActivityFeed.get(context).subscriptions.value.filter {it.source==SourceId.GitHub}.mapNotNull {sub ->
            val pkg=sub.packageName ?: return@mapNotNull null
            val parts=sub.sourceCodeUrl.orEmpty().substringAfter("github.com/", "").trim('/').split('/')
            if(parts.size==2) GHApp(pkg,parts[0],parts[1].removeSuffix(".git")) else null
        }
        val customTracked=settings.trackedApps.filter {'.' in it.packageName && com.vythera.vyxelapps.expressive.data.isCustomCatalogApp(it.sourceAppId)}
            .associate {it.packageName to it.sourceAppId!!}
        emitAll(UpdateScanEngine(context,com.vythera.vyxelapps.api.GitHubToken.effective(settings.githubToken),
            (tracked+history+follows).distinctBy {it.packageName},store.sourceLocks,store.updatePolicy(),
            customTracked,if(customTracked.isEmpty()) emptyList() else prefs.loadCustomRepos(),
            includePrereleases=settings.showPreReleases).scan())
    }.flowOn(Dispatchers.IO)
}
