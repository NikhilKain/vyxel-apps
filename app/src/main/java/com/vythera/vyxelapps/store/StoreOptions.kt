package com.vythera.vyxelapps.store

import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.*
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.theme.*
import com.vythera.vyxelapps.store.features.*

fun storeThemeId(@Suppress("UNUSED_PARAMETER") skin: VyxelSkin) = "material"

@Composable
fun StoreOptions(accounts: LocalAccountViewModel, engine: StoreViewModel, app: AppViewModel, navigate: (String)->Unit,
    contentPadding: PaddingValues=PaddingValues(0.dp), listState: LazyListState = rememberLazyListState()) {
    val settings by engine.settings.collectAsStateWithLifecycle()
    val cacheScope=rememberCoroutineScope()
    var cacheRevision by remember {mutableIntStateOf(0)}
    val cacheBytes by produceState(0L,engine,cacheRevision) {
        value=withContext(Dispatchers.IO) {engine.downloadCacheSize()}
    }
    val clearCache: () -> Unit = {cacheScope.launch {
        withContext(Dispatchers.IO) {engine.clearDownloadCache()}
        cacheRevision++
    };Unit}
    val tokenRejected by engine.githubTokenRejected.collectAsStateWithLifecycle()
    val rootManager by engine.rootManager.collectAsStateWithLifecycle()
    val rootChecking by engine.rootChecking.collectAsStateWithLifecycle()
    val classicSettings by remember(app) {derivedStateOf {app.state.settings}}
    val accent by remember(app) {derivedStateOf {app.state.accentColor}}
    val repoCount by remember(app) {derivedStateOf {app.state.customRepos.size}}
    val favouriteCount by remember(app) {derivedStateOf {app.state.favourites.size}}
    val context=LocalContext.current
    val exportLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {uri -> uri?.let {engine.exportBackup(context,it)}}
    val notifications=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val importLauncher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {uri -> uri?.let {engine.importBackup(context,it)}}
                StoreOptionsContent(
                    settings = settings,
                    cacheSize = cacheBytes,
                    tokenRejected = tokenRejected,
                    onExport = { exportLauncher.launch("vyxel-apps-backup.json") },
                    onImport = { importLauncher.launch(arrayOf("application/json", "text/*")) },
                    onThemeMode = engine::setThemeMode,
                    onDynamicColor = engine::setDynamicColor,
                    onSoftLight = engine::setSoftLight,
                    accent = accent,
                    onAccent = app::setAccentColor,
                    onMotionIntensity = engine::setMotionIntensity,
                    onShowDesktopSources = engine::setShowDesktopSources,
                    onGithubToken = engine::setGithubToken,
                    apkMirrorKeyPresent = engine.apkMirrorKeyPresent.collectAsStateWithLifecycle().value,
                    onApkMirrorKey = engine::setApkMirrorKey,
                    onApkMirrorOpen = engine::openApkMirror,
                    onClearCache = clearCache,
                    offlineSummary = com.vythera.vyxelapps.expressive.ui.components.offlineCatalogSummary(
                        engine.offlineStats.collectAsStateWithLifecycle().value,
                        settings.offlineCatalog,
                    ),
                    syncCard = { CloudSyncCard(accounts) },
                    updateCheck = { SelfUpdateCheckButton(app) },
                    offlinePanel = {
                        com.vythera.vyxelapps.expressive.ui.components.OfflineCatalogPanel(engine)
                    },
                    contentPadding = contentPadding,
                    listState = listState,
                    onSkin = { skin -> engine.setSkin(skin);accounts.edit {it.copy(theme=storeThemeId(skin))} },
                    // Language is Classic's setting; writing it there is what makes
                    // the choice stick across both shells.
                    language = classicSettings.language,
                    onLanguage = { picked ->
                        app.updateSettings(
                            classicSettings.copy(language = picked)
                        )
                    },
                    // Entry points to Classic's own screens, hosted as overlays.
                    onManageRepos = {navigate("Custom repos")},
                    customRepoCount = repoCount,
                    onOpenLibrary = {navigate("Favourites")},
                    onOpenProfile = {navigate("Account")},
                    fontName = classicSettings.fontName,
                    onFont = {picked -> app.updateSettings(app.state.settings.copy(fontName=picked))},
                    onOpenSources = {navigate("App sources")},
                    onOpenUpdatePreferences = { navigate("Update preferences") },
                    onAutoUpdateEnabled = engine::setAutoUpdateEnabled,
                    onOpenHelp = if (assistantAvailable(context)) ({ navigate("Help") }) else null,
                    favouriteCount = favouriteCount,
                    showPreReleases = classicSettings.showPreReleases,
                    onShowPreReleases = { on ->
                        app.updateSettings(
                            classicSettings.copy(showPreReleases = on)
                        )
                    },
                    onClearHidden = { engine.clearHidden() },
                    rootManager = rootManager,
                    rootChecking = rootChecking,
                    onCheckRoot = engine::checkRoot,
                    glassNavBlur = classicSettings.liquidGlassNavBlur,
                    glassNavEdge = classicSettings.liquidGlassNavEdge,
                    glassNavRefraction = classicSettings.liquidGlassNavRefraction,
                    glassNavEnabled = classicSettings.liquidGlassNavEnabled != false,
                    glassNavBlurEnabled = classicSettings.liquidGlassNavBlurEnabled != false,
                    glassNavEdgeEnabled = classicSettings.liquidGlassNavEdgeEnabled != false,
                    glassNavRefractionEnabled = classicSettings.liquidGlassNavRefractionEnabled != false,
                    onGlassNavEnabled = { on ->
                        app.updateNavGlass { it.copy(enabled=on) }
                    },
                    onGlassNavBlurEnabled = {on -> app.updateNavGlass {it.copy(blurEnabled=on)}},
                    onGlassNavEdgeEnabled = {on -> app.updateNavGlass {it.copy(edgeEnabled=on)}},
                    onGlassNavRefractionEnabled = {on -> app.updateNavGlass {it.copy(refractionEnabled=on)}},
                    onGlassNavBlur = { v ->
                        app.updateNavGlass {it.copy(blur=v)}
                    },
                    onGlassNavEdge = { v ->
                        app.updateNavGlass {it.copy(edge=v)}
                    },
                    onGlassNavRefraction = { v ->
                        app.updateNavGlass {it.copy(refraction=v)}
                    },
                    onSafeSearch = engine::setSafeSearch,
                    onSearchTopShortcut = engine::setSearchTopShortcut,
                    onFetchAllSources = engine::setFetchAllSources,
                    onShowDescriptions = engine::setShowDescriptions,
                    onUpdateAlerts = {
                        if(android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        else context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,context.packageName))
                    },
                )
}
