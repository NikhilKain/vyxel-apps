package com.vythera.vyxelapps.store

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.*
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.data.*
import com.vythera.vyxelapps.store.features.*

/** Original feature callbacks; the store shell owns only presentation and routing. */
@Composable
fun StoreFeaturePage(page: String,engine: StoreViewModel,app: AppViewModel,navigate: (String)->Unit) {
    val state=app.state
    val settings by engine.settings.collectAsStateWithLifecycle()
    when(page) {
        "Updates and installed" -> {
            val installed by engine.installedItems.collectAsStateWithLifecycle()
            val downloads by engine.downloads.states.collectAsStateWithLifecycle()
            StoreUpdatesContent(
                updates=state.updates.map {it.toAppItem(state.installHistory)}.distinctBy {it.packageName ?: it.id},
                scanResults=state.multiSourceUpdates.distinctBy {it.packageName}.map {it.toScanRow()},
                installed=installed,scanning=state.isCheckingUpdates||state.isMultiSourceScanning,downloadStates=downloads,
                onScan=app::checkForUpdatesNow,onScanAllSources=app::scanAllApps,onItemClick=engine::select,
                onUpdatePreferences = { navigate("Update preferences") },
                onInstall={item ->
                    val hit=state.multiSourceUpdates.firstOrNull {it.packageName==item.packageName}
                    val link=hit?.link
                    when {
                        link is com.vythera.vyxelapps.updater.ScanLink.Xapk -> engine.install(item.copy(downloadUrl=link.link,needsReleaseLookup=false))
                        link is com.vythera.vyxelapps.updater.ScanLink.Url -> engine.install(item.copy(downloadUrl=link.link,needsReleaseLookup=false))
                        hit!=null -> app.downloadFromScanResult(hit)
                        else -> engine.install(item)
                    }
                },onCancel=engine::cancelDownload,contentPadding=PaddingValues(0.dp),
                trackedApps=state.settings.trackedApps,onTrackApp={navigate("Track an installed app")},onRemoveTracked=app::removeTrackedApp,
                onUpdateAll={(state.updates.map {it.toAppItem(state.installHistory)} + state.multiSourceUpdates.filter {it.hasUpdate}.map {it.toAppItem()}).distinctBy {it.packageName ?: it.id}.forEach(engine::install)},installedSort=settings.installedSort,onInstalledSort=engine::setInstalledSort,onUninstall=engine::uninstall,
                updateOptions={item,canSkip -> UpdateOptionsMenu(item,engine,canSkip)},
            )
        }
        "Activity" -> {
            val entries by engine.feed.entries.collectAsStateWithLifecycle()
            val subs by engine.feed.subscriptions.collectAsStateWithLifecycle()
            val feedState by engine.feed.state.collectAsStateWithLifecycle()
            val refreshing by engine.feedRefreshing.collectAsStateWithLifecycle()
            val newApps by engine.newApps.collectAsStateWithLifecycle()
            val loadingNewApps by engine.newAppsLoading.collectAsStateWithLifecycle()
            val newAppsError by engine.newAppsError.collectAsStateWithLifecycle()
            ReferenceActivityContent(entries,subs,feedState,refreshing,newApps,PaddingValues(bottom=132.dp),
                {engine.refreshFeed(true)},engine::select,{engine.feed.unsubscribe(it)},{engine.feed.markViewed()},engine::loadNewApps,
                loadingNewApps=loadingNewApps,newAppsError=newAppsError,onReloadNewApps={engine.loadNewApps(force=true)})
        }
        "Root modules" -> {
            val modules by engine.modules.collectAsStateWithLifecycle()
            val loading by engine.modulesLoading.collectAsStateWithLifecycle()
            StoreModulesContent(modules,loading,engine::select,{navigate("")},{engine.loadModules(true)},PaddingValues(0.dp))
        }
        "Favourites" -> StoreSavedContent(engine,app,PaddingValues(0.dp),{navigate("")})
        "Track an installed app" -> TrackInstalledApp(app,{app.clearTrackSearch();navigate("Updates and installed")})
    }
}

@Composable
private fun TrackInstalledApp(app: AppViewModel,close: ()->Unit) {
    // Not saved: a saved choice was restored on the next visit, however the page was
    // left, so it reopened on the old search with no way back to the app list.
    var pkg by remember {mutableStateOf("")}
    var name by remember {mutableStateOf("")}
    var manual by remember {mutableStateOf(false)}
    LaunchedEffect(Unit) {app.clearTrackSearch()}
    fun pickAgain() {pkg="";name="";manual=false;app.clearTrackSearch()}
    fun finish() {pickAgain();close()}
    androidx.activity.compose.BackHandler(enabled=pkg.isNotEmpty()) {pickAgain()}
    if(pkg.isEmpty()) TrackAppScreen(onAppSelected={p,n -> pkg=p;name=n;app.searchForTracking(n)},onDismiss={finish()})
    else TrackRepoSearchScreen(appName=name,packageName=pkg,results=app.state.trackSearchResults,isSearching=app.state.isTrackSearching,
        onQueryChange=app::searchForTracking,onRepoSelected={repo ->
            val full=repo.full_name.ifBlank {"${repo.owner.login}/${repo.name}"}
            app.addTrackedApp(TrackedApp(packageName=pkg,appName=name.ifBlank {repo.name},repoFullName=full,repoUrl="https://github.com/$full"));finish()
        },onEnterManually={manual=true},onDismiss={pickAgain()})
    if(manual) EnterRepoSheet(prefilledPackage=pkg,prefilledAppName=name,onConfirm={app.addTrackedApp(it);finish()},onDismiss={manual=false})
}
