package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onSizeChanged
import com.vythera.vyxelapps.expressive.ui.theme.glassControl
import com.vythera.vyxelapps.expressive.ui.theme.glassButtonColors
import com.vythera.vyxelapps.expressive.ui.theme.navGlassSettings

import com.vythera.vyxelapps.i18n.t
import com.vythera.vyxelapps.expressive.ui.theme.StridePage
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.layer.drawLayer
import android.os.Environment
import android.os.StatFs
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.*
import com.vythera.vyxelapps.expressive.data.*
import com.vythera.vyxelapps.expressive.data.model.*
import com.vythera.vyxelapps.expressive.install.DownloadState
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.VyxelAppDetail
import com.vythera.vyxelapps.expressive.ui.components.*
import com.vythera.vyxelapps.expressive.ui.formatSize
import com.vythera.vyxelapps.expressive.ui.openUrl
import androidx.compose.material.icons.automirrored.rounded.Send
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop

@Composable
fun VyxelStore(accounts: LocalAccountViewModel, engine: StoreViewModel, app: AppViewModel,
    widgetRequest: WidgetRequest?, onWidgetHandled: () -> Unit) {
    val account by accounts.state.collectAsStateWithLifecycle()
    val themeSettings by engine.settings.collectAsStateWithLifecycle()
    val accent by remember(app) {derivedStateOf {app.state.accentColor}}
    val classicSettings by remember(app) {derivedStateOf {app.state.settings}}
    val activeProfile = remember(account.profile,themeSettings.skin) {account.profile?.let {
        it.copy(theme=storeThemeId(themeSettings.skin))
    }}
    val fontName by remember(app) {derivedStateOf {app.state.settings.fontName}}
    StoreTheme(activeProfile,themeSettings,accent,fontName) {
        val context=LocalContext.current
        val dark=LocalStoreStyle.current.dark
        SideEffect {
            (context as? android.app.Activity)?.let {activity ->
                androidx.core.view.WindowCompat.getInsetsController(activity.window,activity.window.decorView).apply {
                    isAppearanceLightStatusBars=!dark
                    isAppearanceLightNavigationBars=!dark
                }
            }
        }
        CompositionLocalProvider(LocalGlassBgBackdrop provides null) {
        Box(Modifier.fillMaxSize()) {
            if(account.loading || account.profile?.onboarded!=true) StoreWallpaper()
            if(account.loading) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {LoadingIndicator()}
            else if(account.profile==null) LoginScreen(account,accounts)
            else if(account.profile?.onboarded!=true) WelcomeScreen(account.profile!!,setup={QuickSetup(engine,app)}) {interests -> accounts.edit {it.copy(onboarded=true,interests=interests)}}
            else key(account.profile!!.email) {
                StoreShell(activeProfile!!,account.busy,accounts,engine,app,widgetRequest,onWidgetHandled)
            }
        }
        RestoreChoiceDialog(accounts)
    }
    }
}

@Composable
private fun StoreShell(profile: LocalProfile, busy: Boolean, accounts: LocalAccountViewModel, engine: StoreViewModel,
    app: AppViewModel, widgetRequest: WidgetRequest?, onWidgetHandled: () -> Unit) {
    if(!engine.homeBrowse.ready) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {LoadingCatalog("Restoring your session…")}
        return
    }
    val tabState = rememberSaveableStateHolder()
    val quickActionItem=remember {mutableStateOf<AppItem?>(null)}
    val explorePreparation = remember {ExplorePreparation()}
    val searchPreparation = remember { PreparationCache<SearchPreparationKey, List<AppItem>>() }
    // Keep root scroll state outside the animated destination subtree.
    val homeListState = rememberLazyListState(engine.homeBrowse.firstIndex,engine.homeBrowse.firstOffset)
    val searchListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()
    var librarySection by rememberSaveable {mutableStateOf("Updates")}
    var tab by rememberSaveable {mutableStateOf(engine.homeBrowse.rootTab)}
    val tabFocus=androidx.compose.ui.platform.LocalFocusManager.current
    val tabKeyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val showAppActions=remember(tabFocus,tabKeyboard) {{item:AppItem ->
        tabFocus.clearFocus();tabKeyboard?.hide();quickActionItem.value=item
    }}
    LaunchedEffect(tab) {tabFocus.clearFocus();tabKeyboard?.hide()}
    var page by rememberSaveable {mutableStateOf("")}
    var pagePath by rememberSaveable {mutableStateOf(emptyList<String>())}
    val lifecycleOwner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    val sessionTab by rememberUpdatedState(tab)
    DisposableEffect(lifecycleOwner,engine) {
        val observer=androidx.lifecycle.LifecycleEventObserver {_,event ->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP)
                engine.saveHomeSession(sessionTab,homeListState.firstVisibleItemIndex,homeListState.firstVisibleItemScrollOffset)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            engine.saveHomeSession(sessionTab,homeListState.firstVisibleItemIndex,homeListState.firstVisibleItemScrollOffset)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    fun backPage() {
        val previous=PageTrail(page,pagePath).back()
        page=previous.current;pagePath=previous.ancestors
    }
    fun openPage(target: String) {
        val next=PageTrail(page,pagePath).open(target)
        page=next.current;pagePath=next.ancestors
    }
    val home by engine.home.collectAsStateWithLifecycle()
    val search by engine.search.collectAsStateWithLifecycle()
    val settings by engine.settings.collectAsStateWithLifecycle()
    val platform by engine.platformFilter.collectAsStateWithLifecycle()
    val shizuku by engine.shizukuOnly.collectAsStateWithLifecycle()
    val detail by engine.detail.collectAsStateWithLifecycle()
    val installed by engine.installedItems.collectAsStateWithLifecycle()
    val explorePool by produceState(emptyList<AppItem>(),home.hero,home.rails,settings.enabledSources,settings.showDesktopSources,settings.hiddenPackages) {
        kotlinx.coroutines.delay(75)
        value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {engine.explorePool()}
    }
    val newApps by engine.newApps.collectAsStateWithLifecycle()
    // Held as State and read only inside each row's action, so download progress and
    // package reconciliation recompose the buttons, not the whole shell.
    val downloads=engine.downloads.states.collectAsStateWithLifecycle()
    val installedSnapshot=engine.installed.collectAsStateWithLifecycle()
    val snackbar by engine.snackbar.collectAsStateWithLifecycle()
    val accountState by accounts.state.collectAsStateWithLifecycle()
    val snackHost=remember {SnackbarHostState()}
    // AppViewModel keeps one big state object; derive just what the shell needs so an
    // unrelated field change (catalog pages, quota, history...) doesn't recompose everything.
    val updates by remember(app) {derivedStateOf {
        val classic=app.state
        (classic.multiSourceUpdates.filter {it.hasUpdate}.map {it.toAppItem()} + classic.updates.map {it.toAppItem(classic.installHistory)})
            .distinctBy {it.packageName ?: it.id}
    }}
    val scanning by remember(app) {derivedStateOf {app.state.isCheckingUpdates || app.state.isMultiSourceScanning}}
    val pins by remember(app) {derivedStateOf {app.state.featuredPins}}
    val customRepos by remember(app) { derivedStateOf { app.state.customRepos } }
    val dockGlass by remember(app) {derivedStateOf {app.state.settings.navGlassSettings()}}
    val navEffects=remember(dockGlass) {dockGlass.effects(android.os.Build.VERSION.SDK_INT)}
    val dockGlassEnabled by remember(app) {derivedStateOf {app.state.settings.liquidGlassNavEnabled != false}}
    // Messages from the view models are English; shown through the translator like everything else.
    val tr=com.vythera.vyxelapps.i18n.LocalTr.current
    LaunchedEffect(snackbar) {snackbar?.let {snackHost.showSnackbar(tr(it));engine.dismissSnackbar()}}
    LaunchedEffect(accountState.error) {accountState.error?.let {snackHost.showSnackbar(tr(it));accounts.clearError()}}
    LaunchedEffect(accountState.notice) {accountState.notice?.let {snackHost.showSnackbar(tr(it));accounts.clearNotice()}}
    LaunchedEffect(widgetRequest) {widgetRequest?.let {
        engine.clearDetail();page="";pagePath=emptyList()
        when(it.destination) {
            "search" -> tab="Search"
            "releases" -> tab="Activity"
            "updates" -> {librarySection="Updates";tab="Library"}
            "library" -> {librarySection="Installed";tab="Library"}
            "tracked" -> {tab="Library";page="Tracked apps"}
            "today" -> tab="Today"
            else -> tab="Library"
        }
        onWidgetHandled()
    }}
    val screen=ShellScreen(if(detail.item!=null) 2 else if(page.isNotEmpty()) 1 else 0,tab,page,detail.item,pagePath)
    val latestScreen by rememberUpdatedState(screen)
    LaunchedEffect(screen.key) {quickActionItem.value=null}
    val pageState=remember { SeekableTransitionState(screen) }
    val pageTransition=rememberTransition(pageState,label="screen")
    var backPreview by remember { mutableStateOf<ShellScreen?>(null) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    // Keep navigation unchanged until the gesture commits. A cancelled gesture
    // reverses the same Stride animation and never clears the selected app/page.
    PredictiveBackHandler(screen.previous()!=null) { events ->
        val from=screen
        val destination=from.previous()
        try {
            events.collect { event ->
                if(destination!=null && latestScreen.key==from.key) {
                    backPreview=destination
                    backProgress=event.progress.coerceIn(0f,1f)
                }
            }
            if(destination!=null && latestScreen.key==from.key) {
                when {from.item!=null -> engine.clearDetail();from.page.isNotEmpty() -> backPage();else -> tab="Today"}
            }
        } finally {
            backPreview=null
        }
    }
    val preview=backPreview
    if(preview!=null) {
        LaunchedEffect(preview,backProgress) { pageState.seekTo(backProgress,preview) }
    } else {
        LaunchedEffect(screen) {
            if(screen.depth==0 && pageState.currentState.depth==0) {
                pageState.animateTo(screen)
            } else if(pageState.currentState!=screen) {
                pageState.animateTo(screen)
            } else if(pageState.fraction>0f) {
                // Seek backwards on cancellation instead of starting a new forward
                // transition. The timing follows the fraction the finger traversed.
                val duration=(pageState.fraction*pageTransition.totalDurationNanos/1_000_000).toInt().coerceAtLeast(1)
                animate(pageState.fraction,0f,animationSpec=tween(duration)) { fraction,_ ->
                    this@LaunchedEffect.launch {
                        if(fraction>0f) pageState.seekTo(fraction) else pageState.snapTo(screen)
                    }
                }
            } else {
                pageState.snapTo(screen)
            }
        }
    }
    val context=LocalContext.current
    // CDN-pinned promos lead the Today carousel, as in the original shells; store-only
    // pins have no APK, so tapping one opens its listing instead of a detail page.
    // Pins are GitHub releases; switching GitHub off removes them with everything else from it.
    val githubOn=SourceId.GitHub in settings.enabledSources
    val pinnedHome=remember(home,pins,githubOn) {if(githubOn) home.withPinnedHero(pins) else home}
    val externalPins=remember(pins) {pins.filter {it.isExternal}.associate {it.packageName to it.storeUrl}}
    val open: (AppItem) -> Unit = remember(engine,externalPins) {{item ->
        val directStride = item.packageName=="com.vythera.stride" && item.source==SourceId.GitHub &&
            item.sourceCodeUrl?.trimEnd('/')=="https://github.com/NikhilKain/stride"
        val store=if(directStride) null else externalPins[item.packageName]
        if(store!=null) context.openUrl(store) else engine.select(item)
    }}
    val action: @Composable (AppItem) -> Unit = remember(engine,open) {{item -> RowAction(item,engine,downloads,installedSnapshot,open)}}
    val dockBackdrop=rememberLayerBackdrop {drawContent()}
    val showDock=page.isEmpty() && detail.item==null
    var dockHeightPx by remember { mutableIntStateOf(0) }
    val dockHeight = with(androidx.compose.ui.platform.LocalDensity.current) { dockHeightPx.toDp() }
    val pageTopPx=WindowInsets.statusBars.getTop(androidx.compose.ui.platform.LocalDensity.current).toFloat()
    Box(Modifier.fillMaxSize()) {
    Box(Modifier.matchParentSize().then(if(showDock && navEffects.needsBackdrop) Modifier.layerBackdrop(dockBackdrop) else Modifier)) {
    Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.background))
    CompositionLocalProvider(com.vythera.vyxelapps.expressive.ui.theme.LocalGlassPreBlurred provides null) {
    Scaffold(modifier=Modifier.fillMaxSize().statusBarsPadding().imePadding(),containerColor=Color.Transparent,
        contentWindowInsets=WindowInsets(0,0,0,0),snackbarHost={}) {padding ->
        Box(Modifier.fillMaxSize().padding(padding).navigationBarsPadding()) {
            // Stride 1.0.11's card transition includes an opaque wallpaper per page.
            // The old page may animate behind it, but its controls cannot show through.
            // The shared layout lets a tapped app icon fly into the detail header and back.
            androidx.compose.animation.SharedTransitionLayout(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalSharedScope provides this,LocalAppActions provides showAppActions) {
            pageTransition.AnimatedContent(
                contentKey={if(it.depth==0) "root-tabs" else it.key},
                transitionSpec={
                    val goingBack=targetState.level<initialState.level ||
                        (targetState.level==0 && initialState.level==0 && targetState.tab=="Today" && initialState.tab!="Today")
                    (if(initialState.depth==0 && targetState.depth==0) com.vythera.vyxelapps.expressive.ui.theme.StrideMotion.tabs(
                        if(listOf("Today","Explore","Search","Activity","Library","Settings").indexOf(targetState.tab)>=listOf("Today","Explore","Search","Activity","Library","Settings").indexOf(initialState.tab)) 1 else -1)
                    else if(goingBack) com.vythera.vyxelapps.expressive.ui.theme.StrideMotion.back()
                    else com.vythera.vyxelapps.expressive.ui.theme.StrideMotion.forward()).apply {
                        targetContentZIndex=if(goingBack && targetState.level==initialState.level) -1f else targetState.level.toFloat()
                    }
                }) {s ->
            CompositionLocalProvider(LocalPageScope provides if(s.depth==0 && screen.depth==0) null else this) {
    StridePage(null,pageTopPx,MaterialTheme.colorScheme.background,animatePage=s.depth!=0 || screen.depth!=0) {
            if(s.depth==2 && s.item!=null) {
                // The existing adapter keeps release selection, package verification and installer semantics intact.
                VyxelAppDetail(s.item,engine,app,PaddingValues(bottom=20.dp),engine::clearDetail)
            } else if(s.depth==1) {
                tabState.SaveableStateProvider(s.key) {
                val customRepo = if (s.page.startsWith(CUSTOM_REPO_PAGE_PREFIX)) {
                    customRepos.firstOrNull { it.id == s.page.removePrefix(CUSTOM_REPO_PAGE_PREFIX) }
                } else null
                Column(Modifier.fillMaxSize()) {
                    if(s.page != "Root modules") Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
                        IconButton(onClick={backPage()}) {Icon(Sym.ArrowBack,t("Back"))}
                        val title = t(when {
                            s.page == "Add repository" -> "Custom repos"
                            s.page == "Custom repos" || s.page.startsWith(CUSTOM_REPO_PAGE_PREFIX) -> "App sources"
                            s.page == "Account" -> "Profile"
                            else -> s.page
                        })
                        Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,
                            maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    when(s.page) {
                        "Update preferences" -> UpdatePreferencesPanel(engine, ::openPage)
                        "Updates and installed", "Track an installed app", "Root modules", "Favourites", "Activity" -> StoreFeaturePage(s.page,engine,app,::openPage)
                        "Random discovery" -> RandomStorePanel(engine,open)
                        "Account" -> AccountPanel(profile,busy,accounts,engine,app,::openPage)
                        "Settings" -> StoreOptions(accounts,engine,app,::openPage)
                        "App sources" -> SourcesPanel(engine, open, customRepos.size,
                            { openPage("Custom repos") }, { openPage("GitWorkshop") })
                        "GitWorkshop" -> GitWorkshopCatalog(
                            com.vythera.vyxelapps.expressive.data.source.GITWORKSHOP_URL,
                            settings.hiddenPackages, engine::select,
                        )
                        "Custom repos" -> {
                            CustomReposPanel(customRepos, { openPage("Add repository") }, onDelete = { app.removeCustomRepo(it.id) }, onBrowse = { repo ->
                                repo.toAppItem()?.let(engine::select) ?: openPage(CUSTOM_REPO_PAGE_PREFIX + repo.id)
                            })
                        }
                        "Add repository" -> AddCustomRepoPanel(customRepos) { app.addCustomRepo(it); backPage() }
                        "Recently viewed" -> SimpleAppList(remember(app.state.history) {app.state.history.map {it.repo.toAppItem()}.distinctBy {it.id}},open,action,"Apps you open will appear here.")
                        "Tracked apps" -> TrackedPanel(app,engine,open,::openPage)
                        "Install history" -> InstallHistoryPanel(app,open,::openPage)
                        "Offline catalog" -> Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp)) {OfflineCatalogPanel(engine)}
                        "Network routes" -> Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp)) {NetworkRoutesPanel()}
                        "Quick setup" -> Column(Modifier.verticalScroll(rememberScrollState()).padding(22.dp)) {QuickSetup(engine,app)}
                        "Help" -> HelpChatPanel()
                        "Downloads" -> DownloadsCenter(engine,open)
                        else -> if (s.page.startsWith(CUSTOM_REPO_PAGE_PREFIX)) {
                            if (customRepo != null) {
                                CustomRepoCatalog(customRepo, settings.hiddenPackages, engine::select)
                            } else EmptyStore("Repository unavailable", "This repository is no longer saved.")
                        } else Unit
                    }
                }
                }
            } else RetainedTabs(screen.tab,backPreview?.takeIf {it.depth==0 && screen.depth==0}?.tab,backProgress) {rootTab ->
              tabState.SaveableStateProvider(rootTab) {
                when(rootTab) {
                    "Today" -> {
                        val active=LocalStoreTabActive.current
                        LaunchedEffect(active) {if(active) engine.loadNewApps()}
                        KomiHome(pinnedHome,profile,{openPage("Account")},open,{tab="Explore"},{engine.loadHome(true);engine.loadNewApps(force=true)},{librarySection="Updates";tab="Library"},
                        updateCount=updates.size,installedCount=installed.size,onSearch={tab="Search"},
                        onInstalled={librarySection="Installed";tab="Library"},onPro={tab="Settings"},
                        newApps=newApps,onTelegram={context.openUrl(VYXEL_TELEGRAM_URL)},
                        savedIds=app.state.favourites.mapTo(HashSet()) {it.id},
                        onToggleSaved={app.toggleFavourite(it.toGitHubRepo())},onSaved={openPage("Favourites")},
                        profilePicture=profilePictureFor(profile,accountState.cloud?.picture,app.state.profile),
                        onDownloads={openPage("Downloads")},
                        browseState=engine.homeBrowse,listState=homeListState)
                    }
                    "Explore" -> ExploreScreen(home,explorePool,open,{openPage("App sources")},{openPage("Root modules")},{engine.loadHome(true)},action,onSearch={tab="Search"},preparation=explorePreparation)
                    "Search" -> {
                        val deviceApps by engine.installed.collectAsStateWithLifecycle()
                        val installedPackages=remember(deviceApps) {deviceApps.keys}
                        SearchScreen(search,app.state.recentSearches,platform,shizuku,engine::onQueryChange,app::clearRecentSearches,engine::setPlatformFilter,engine::setShizukuOnly,open,explorePool,settings.enabledSources,action,
                            listState=searchListState,preparation=searchPreparation,onRetry=engine::retrySearch,
                            installedPackages=installedPackages,showTopShortcut=settings.searchTopShortcut,
                            shortcutBottomPadding=dockHeight+12.dp)
                    }
                    "Activity" -> StoreFeaturePage("Activity",engine,app,::openPage)
                    "Settings" -> StoreOptions(accounts,engine,app,::openPage,PaddingValues(bottom=112.dp),listState=settingsListState)
                    else -> LibraryPanel(installed,updates,scanning,engine,app,open,::openPage,librarySection,{librarySection=it},
                        profile,profilePictureFor(profile,accountState.cloud?.picture,app.state.profile))
                }
              }
            }
            }
            }
            }
            }
            }
        }
    }
    }
    }
    if(showDock) {
        // Opting out removes backdrop capture and glass effects on every theme.
        CompositionLocalProvider(
            LocalGlassBgBackdrop provides if(navEffects.needsBackdrop) dockBackdrop else null,
            com.vythera.vyxelapps.expressive.ui.theme.LocalGlassPreBlurred provides null,
            LocalGlassBlur provides navEffects.blur,
            LocalGlassEdgeIntensity provides navEffects.edge,
            LocalGlassRefraction provides navEffects.refraction,
        ) {
            StoreNavigation(tab,updates.isNotEmpty(),{tab=it},Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().onSizeChanged { dockHeightPx = it.height },
                glassEnabled=dockGlassEnabled,edgeIntensity=navEffects.edge)
        }
    }
    // Above the dock and outside its captured backdrop: messages must never refract through it.
    SnackbarHost(snackHost, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
        .padding(bottom = if (showDock) dockHeight.coerceAtLeast(88.dp) + 8.dp else 8.dp)) { data ->
        Snackbar(data, containerColor = dialogContainerColor(), contentColor = MaterialTheme.colorScheme.onSurface,
            actionColor = MaterialTheme.colorScheme.primary, dismissActionContentColor = MaterialTheme.colorScheme.onSurface)
    }
    }
    val module by engine.moduleInstall.collectAsStateWithLifecycle()
    if(module.item!=null) ModuleInstallSheet(state=module,onDismiss=engine::dismissModuleInstall,onReboot=engine::rebootDevice)
    ShellNotices(app, engine)
    QuickActionsHost(quickActionItem,app,engine,open)
}

/** Announcements and the self-update banner, in their own scope so their reads stay local. */
@Composable
private fun ShellNotices(app: AppViewModel, engine: StoreViewModel) {
    val classic=app.state
    AnnouncementHost(announcement=classic.announcement,onDismiss=app::dismissAnnouncement)
    classic.selfUpdateInfo?.takeUnless {classic.selfUpdateDismissed}?.let {info -> VyxelUpdateNotice(info,engine,app::dismissSelfUpdate)}
}

@Composable
private fun RowAction(item: AppItem, engine: StoreViewModel, downloads: State<Map<String, DownloadState>>,
    installedSnapshot: State<*>, open: (AppItem) -> Unit) {
    val download=downloads.value[item.id] ?: DownloadState.Idle
    val snapshot=installedSnapshot.value
    val canOpen=remember(item,snapshot) {engine.installAction(item)==InstallAction.Open}
    if(download is DownloadState.Downloading || download==DownloadState.Connecting || download==DownloadState.Installing) {
        com.vythera.vyxelapps.store.ExpressiveTonalButton(modifier=Modifier.glassControl(),colors=glassButtonColors(ButtonDefaults.filledTonalButtonColors()),onClick={engine.cancelDownload(item)},contentPadding=PaddingValues(horizontal=12.dp)) {Text(if(download is DownloadState.Downloading) "${(download.progress*100).toInt()}%" else "Cancel")}
    } else com.vythera.vyxelapps.store.ExpressiveTonalButton(modifier=Modifier.glassControl(),colors=glassButtonColors(ButtonDefaults.filledTonalButtonColors()),onClick={if(canOpen) engine.open(item) else open(item)},contentPadding=PaddingValues(horizontal=16.dp)) {Text(if(canOpen) t("Open") else t("Get"))}
}

/** Puts the CDN's featured pins ahead of the catalog's own hero picks. */
private fun com.vythera.vyxelapps.expressive.ui.HomeUiState.withPinnedHero(pins: List<FeaturedPin>): com.vythera.vyxelapps.expressive.ui.HomeUiState {
    if(pins.isEmpty()) return this
    val pinned=pins.map {pin ->
        pin.toGitHubRepo().toAppItem().copy(
            promoLabel=pin.label.takeIf {it.isNotBlank()},
            summary=pin.summary,
            iconUrl=pin.iconUrl.takeIf {it.isNotBlank()},
            version=pin.version.takeIf {it.isNotBlank()},
            license=pin.license.takeIf {it.isNotBlank()},
            downloadUrl=pin.apkUrl.takeIf {it.isNotBlank()},
            bannerUrl=pin.bannerUrl.takeIf {it.startsWith("https://")},
            needsReleaseLookup=false,
        )
    }
    return copy(hero=pinned+hero.filterNot {existing -> pinned.any {it.packageName!=null && it.packageName==existing.packageName}})
}

@Composable
private fun SimpleAppList(items: List<AppItem>, open: (AppItem) -> Unit, action: @Composable (AppItem) -> Unit, empty: String) {
    LazyColumn(contentPadding=PaddingValues(22.dp)) {
        if(items.isEmpty()) item {EmptyStore("Your space to collect",empty,Sym.BookmarkBorder)}
        items(items,key={it.id}) {item -> AppRow(item,{open(item)}) {action(item)}}
    }
}

@Composable
private fun LibraryPanel(installed: List<AppItem>, updates: List<AppItem>, scanning: Boolean, engine: StoreViewModel, app: AppViewModel,
    open: (AppItem) -> Unit, navigate: (String) -> Unit, section: String, onSectionChange: (String)->Unit,
    profile: LocalProfile, picture: String?) {
    var scanned by rememberSaveable {mutableStateOf(false)}
    var showReinstall by remember { mutableStateOf(false) }
    var selectedReinstalls by remember { mutableStateOf(setOf<String>()) }
    var vyxelOnly by rememberSaveable { mutableStateOf(false) }
    val onDevice by engine.installed.collectAsStateWithLifecycle()
    val librarySettings by engine.settings.collectAsStateWithLifecycle()
    val viaVyxel = remember(app.state.installHistory, onDevice) {
        vyxelInstalledPackages(app.state.installHistory, onDevice, "com.vythera.vyxelapps")
    }
    val shownInstalled = remember(installed, viaVyxel, vyxelOnly, librarySettings.installedSort) {
        val rows = if (vyxelOnly) installed.filter { it.packageName in viaVyxel } else installed
        when (librarySettings.installedSort) {
            InstalledSort.Name -> rows.sortedBy { it.displayName.lowercase() }
            InstalledSort.Recent -> rows.sortedByDescending { it.updatedAt }
        }
    }
    val reinstalling by engine.reinstalling.collectAsStateWithLifecycle()
    val reinstallCandidates = remember(app.state.installHistory,app.state.settings.trackedApps,installed) {
        val packages=installed.mapNotNull { it.packageName }.toSet()
        val history=app.state.installHistory.filter { it.packageName in packages && !isRemovedSource(it.source) }
            .groupBy { it.packageName }.values.map { entries -> entries.maxBy { it.installedAt }.toAppItem() }
        val known = (app.state.settings.trackedApps.filter { it.packageName in packages }.map { it.toAppItem() } + history)
            .filter { it.source.isRepoHost && it.sourceCodeUrl != null }
        // Apps installed elsewhere that the catalogue lists under the same package. This is
        // what the request was for: reinstalling them through Vyxel records where they
        // came from, so their updates are tracked from then on. Rows the catalogue does
        // not know carry an "installed:" id and are left out.
        val catalogued = installed.filter { !it.id.startsWith("installed:") && it.packageName != null && it.source.isRepoHost && it.sourceCodeUrl != null }
        (known + catalogued).distinctBy { it.packageName }
    }
    val downloadStates by engine.downloads.states.collectAsStateWithLifecycle()
    val disk=remember {runCatching {StatFs(Environment.getDataDirectory().absolutePath)}.getOrNull()}
    val total=disk?.totalBytes ?: 0L; val used=total-(disk?.availableBytes ?: 0L)
    fun scan() {scanned=true;engine.refreshInstalled();app.checkForUpdatesNow()}
    fun installUpdate(item: AppItem) = installScannedUpdate(item, engine, app)
    val active=LocalStoreTabActive.current
    LaunchedEffect(active) {if(active) engine.refreshInstalled()}
    LazyColumn(contentPadding=PaddingValues(start=22.dp,end=22.dp,top=22.dp,bottom=144.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        item {ReferencePageHeader("Library","${installed.size} ${t("installed")} · ${updates.size} ${t(if(updates.size==1) "update" else "updates")}",Sym.Apps) {
            val transferStates=engine.downloads.states.collectAsStateWithLifecycle()
            DownloadsShortcut(transferStates) {navigate("Downloads")}
            // The same photo as Home's header, not a generic glyph standing in for it.
            val label=t("Profile")
            Surface(onClick={navigate("Account")},shape=CircleShape,modifier=Modifier.size(48.dp).semantics {contentDescription=label},
                border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant.copy(alpha=.6f))) {
                AccountAvatar(profile,picture,48.dp)
            }
        }}
        item {LibraryBento(used,total,updates.size,installed.size,app.state.settings.trackedApps.size,
            onUpdates={onSectionChange("Updates")},onInstalled={onSectionChange("Installed")},onTracked={navigate("Tracked apps")},
            onManage={navigate("Updates and installed")},onTrack={navigate("Track an installed app")})}
        item {GlassSegmented(listOf(t("Updates") to Sym.SystemUpdate,t("Installed") to Sym.Apps),
            if(section=="Updates") 0 else 1) {onSectionChange(if(it==0) "Updates" else "Installed")}}
        item {SettingsRow("Update preferences", "Excluded apps, skipped versions and Google Play", Sym.Tune,
            {navigate("Update preferences")})}
        if(section=="Updates") {
            item {Row(verticalAlignment=Alignment.CenterVertically) {
                Text(if(updates.size==1) t("1 update") else t("{n} updates").replace("{n}","${updates.size}"),Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                SectionAction(if(scanning) t("Checking…") else t("Check now"),{scan()},Sym.Refresh,enabled=!scanning)
            }}
            if(scanning) item {LinearWavyProgressIndicator(Modifier.fillMaxWidth())}
            app.state.updateScanError?.let {error -> item {Text(error,color=MaterialTheme.colorScheme.error)}}
            if(updates.isEmpty() && !scanning && app.state.updateScanError==null) item {EmptyStore(if(scanned || app.state.lastScanDone) "Scan complete" else "Ready when you are",
                if(scanned || app.state.lastScanDone) "No updates found in supported sources." else "Check your installed apps for the latest versions.",Sym.CheckCircle,if(scanned || app.state.lastScanDone) null else "Check for updates",{scan()})}
            if(updates.isNotEmpty()) item {
                // Installs run one at a time behind Android's prompt, so say how many are left.
                val left=updates.count {downloadStates[it.id].isUpdateInFlight()}
                com.vythera.vyxelapps.store.ExpressiveTonalButton(colors=glassButtonColors(ButtonDefaults.filledTonalButtonColors()),
                    onClick={updates.filter {!downloadStates[it.id].isUpdateInFlight()}.forEach(::installUpdate)},enabled=left==0,
                    modifier=Modifier.fillMaxWidth().glassControl()) {
                    Icon(Sym.SystemUpdate,null);Spacer(Modifier.width(8.dp))
                    Text(if(left>0) t("Updating · {n} left").replace("{n}","$left") else t("Update all"))
                }
            }
            // AppRow already shows the "old → new" summary; a second line repeated it.
            items(updates,key={it.id}) {item ->
                AppRow(item,{open(item)}) {Row(verticalAlignment=Alignment.CenterVertically) {
                    InstallButton(InstallAction.Update,downloadStates[item.id] ?: DownloadState.Idle,{installUpdate(item)},{engine.open(item)},{engine.cancelDownload(item)},compact=true)
                    UpdateOptionsMenu(item,engine)
                }}
            }
            if(app.state.multiSourceUpdates.isNotEmpty()) item {Text(t("{n} apps matched across sources").replace("{n}","${app.state.multiSourceUpdates.size}"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
            item {SettingsRow("Tracked apps","Manage repository update tracking",Sym.TrackChanges,{navigate("Tracked apps")})}
        } else {
            item {Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(!vyxelOnly,{vyxelOnly=false},label={Text(t("All apps"))})
                FilterChip(vyxelOnly,{vyxelOnly=true},label={Text(t("Installed through Vyxel"))})
            }}
            item {Row(verticalAlignment=Alignment.CenterVertically) {
                Text(t("{n} apps").replace("{n}","${shownInstalled.size}"),Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                TextButton(onClick={engine.setInstalledSort(if(librarySettings.installedSort==InstalledSort.Recent) InstalledSort.Name else InstalledSort.Recent)}) {
                    Text(t(if(librarySettings.installedSort==InstalledSort.Recent) "Recent first" else "Name A–Z"))
                }
            }}
            item { com.vythera.vyxelapps.store.ExpressiveTonalButton(enabled=!reinstalling && reinstallCandidates.isNotEmpty(),onClick={
                selectedReinstalls=reinstallCandidates.map { it.id }.toSet();showReinstall=true
            },modifier=Modifier.fillMaxWidth()) { Text(if(reinstalling) "Reinstalling…" else "Batch reinstall tracked apps") } }
            item {Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                SuggestionChip(onClick={navigate("Favourites")},label={Text(t("Favourites"))});SuggestionChip(onClick={navigate("Install history")},label={Text(t("History & rollback"))})
                SuggestionChip(onClick={navigate("App lists")},label={Text(t("App lists"))})
            }}
            items(shownInstalled,key={it.id}) {item ->
                val tracked=reinstallCandidates.firstOrNull { it.packageName==item.packageName }
                val progress=tracked?.let { downloadStates[it.id] } ?: DownloadState.Idle
                // Where the app actually came from wins over whichever listing shares its
                // package: HC Webhook, installed from GitHub, opened as an APKPure page
                // with a red "No releases found." The device's own version stays.
                val row=tracked?.copy(version=item.version,versionCode=item.versionCode,updatedAt=item.updatedAt) ?: item
                ReferenceAppRow(row,{open(row)}) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                    InstallButton(InstallAction.Open,progress,{tracked?.let(engine::install)},
                        {engine.open(item)},{tracked?.let(engine::cancelDownload)},compact=true)
                    UpdateOptionsMenu(row,engine,canSkip=false)
                    }
                }
                if(progress is DownloadState.Failed) Text(progress.message,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
            }
            if(installed.isEmpty()) item {EmptyStore("Your apps live here","Installed apps will appear after your device has been scanned.",Sym.Apps)}
            else if(vyxelOnly && shownInstalled.isEmpty()) item {EmptyStore("No Vyxel installs yet",
                "Apps with a successful Vyxel install record or Vyxel as their Android installer appear here. Uninstalled apps stay in History & rollback.",Sym.Apps)}
        }
    }
    if(showReinstall) AlertDialog(containerColor=dialogContainerColor(),onDismissRequest={showReinstall=false},
        title={Text("Reinstall tracked apps")},text={Column {
            Text("Download the latest release from each recorded repository and reinstall in sequence. Android may ask for approval. App data stays; signature checks still apply.")
            LazyColumn(Modifier.heightIn(max=300.dp)) { items(reinstallCandidates,key={it.id}) { item ->
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(item.id in selectedReinstalls,{checked -> selectedReinstalls=if(checked) selectedReinstalls+item.id else selectedReinstalls-item.id})
                    Text("${item.displayName} · ${item.author.orEmpty()}")
                }
            } }
        }},confirmButton={TextButton(enabled=selectedReinstalls.isNotEmpty(),onClick={
            showReinstall=false;engine.reinstallBatch(reinstallCandidates.filter { it.id in selectedReinstalls })
        }) {Text("Reinstall selected")}},dismissButton={TextButton(onClick={showReinstall=false}) {Text("Cancel")}})
}

@Composable
private fun AccountPanel(profile: LocalProfile, busy: Boolean, accounts: LocalAccountViewModel, engine: StoreViewModel, app: AppViewModel, navigate: (String) -> Unit) {
    val context=LocalContext.current
    val photoPicker=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) {uri ->
        uri?.let {
            runCatching {context.contentResolver.takePersistableUriPermission(it,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)}
            app.updateProfile(app.state.profile.copy(name=profile.name,email=profile.email,photoUri=it.toString()))
        }
    }
    var logout by remember {mutableStateOf(false)}
    var deleting by remember {mutableStateOf(false)}
    val accountState by accounts.state.collectAsStateWithLifecycle()
    val cloud=accountState.cloud
    var editName by remember {mutableStateOf(false)}
    var name by remember {mutableStateOf(profile.name)}
    LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,top=12.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item {StoreCard(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.CenterVertically) {
                AccountAvatar(profile,profilePictureFor(profile,cloud?.picture,app.state.profile),58.dp)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text(profile.name,Modifier.weight(1f,fill=false),style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    Text(if(profile.email==DeviceAccountRepository.GUEST) t("On this phone only") else profile.email,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick={editName=true}) {Text(t("Edit"))}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                TextButton(onClick={photoPicker.launch(arrayOf("image/*"))}) {Icon(Sym.AddAPhoto,null,Modifier.size(18.dp));Spacer(Modifier.width(7.dp));Text(t("Change photo"))}
                if(app.state.profile.photoUri.isNotBlank()) TextButton(onClick={app.updateProfile(app.state.profile.copy(photoUri=""))}) {Text(t("Use account photo"))}
            }
        }}
        item {Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            ReferenceActionTile("Settings","Appearance and preferences",Sym.Tune,{navigate("Settings")},Modifier.weight(1f))
            ReferenceActionTile("Quick setup","Installation and network",Sym.Bolt,{navigate("Quick setup")},Modifier.weight(1f))
        }}
        item {CloudSyncCard(accounts)}
        item {SectionTitle("Your library")}
        item {StoreCard {
            SettingsRow("Favourites","Apps you've saved",Sym.BookmarkBorder,{navigate("Favourites")})
            SettingsRow("Recently viewed","Pick up where you left off",Sym.History,{navigate("Recently viewed")})
            SettingsRow("Install history","Reinstall or roll back",Sym.Restore,{navigate("Install history")})
            SettingsRow("Activity","Releases from apps you follow",Sym.DynamicFeed,{navigate("Activity")})
        }}
        item {SectionTitle("Sources & discovery")}
        item {StoreCard {
            SettingsRow("App sources","Browse and configure your stores",Sym.Public,{navigate("App sources")})
            SettingsRow("Custom repos","Your custom app repositories",Sym.Code,{navigate("Custom repos")})
            SettingsRow("Tracked apps","Repository update tracking",Sym.TrackChanges,{navigate("Tracked apps")})
            SettingsRow("Track an installed app","Link an app to its repository",Sym.Add,{navigate("Track an installed app")})
            SettingsRow("Random discovery","Find something different",Sym.Casino,{navigate("Random discovery")})
        }}
        item {SectionTitle("Community & support")}
        item {StoreCard {
            SettingsRow("Telegram channel","News, changelogs and announcements",Sym.Send,{context.openUrl(VYXEL_TELEGRAM_URL)})
            SettingsRow("Support group","Join the Vythera community",Sym.Forum,{context.openUrl(VYXEL_COMMUNITY_URL)})
            if(assistantAvailable(context)) SettingsRow("Help & support","Ask the Vyxel assistant",Sym.SupportAgent,{navigate("Help")})
            SettingsRow("Replay welcome tour","Review your interests and setup",Sym.Replay,{accounts.edit {it.copy(onboarded=false)}})
        }}
        item {com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick={logout=true},modifier=Modifier.fillMaxWidth().height(48.dp),enabled=!busy) {Text(t("Sign out"))}}
        if(cloud!=null) item {TextButton(onClick={deleting=true},modifier=Modifier.fillMaxWidth(),enabled=!busy) {Text(t("Delete account"),color=MaterialTheme.colorScheme.error)}}
    }
    if(deleting) AlertDialog(containerColor=dialogContainerColor(),onDismissRequest={deleting=false},icon={Icon(Sym.DeleteForever,null)},title={Text(t("Delete your Vyxel account?"))},
        text={Text(t("Your account and its cloud backup will be deleted for good, and you'll be signed out. Apps and data on this phone stay."))},
        confirmButton={TextButton(onClick={deleting=false;accounts.deleteAccount(context)}) {Text(t("Delete"),color=MaterialTheme.colorScheme.error)}},
        dismissButton={TextButton(onClick={deleting=false}) {Text(t("Cancel"))}})
    if(editName) AlertDialog(containerColor=dialogContainerColor(),onDismissRequest={editName=false},title={Text(t("Edit profile"))},text={OutlinedTextField(name,{name=it},label={Text(t("Name"))},singleLine=true)},
        confirmButton={TextButton(onClick={accounts.edit {it.copy(name=name.trim())};editName=false},enabled=name.trim().length in 2..80) {Text(t("Save"))}},dismissButton={TextButton(onClick={editName=false}) {Text(t("Cancel"))}})
    if(logout) AlertDialog(containerColor=dialogContainerColor(),onDismissRequest={logout=false},title={Text(t("Sign out of Vyxel?"))},text={Text(if(cloud!=null) t("Your data is backed up first. Sign in with Google again any time to get it back.") else t("Your profile stays on this phone. You can continue again any time."))},
        confirmButton={TextButton(onClick={engine.clearDetail();engine.clearSearch();accounts.signOut(context);logout=false}) {Text(t("Sign out"))}},dismissButton={TextButton(onClick={logout=false}) {Text(t("Stay signed in"))}})
}

/** What the shell is showing: a tab (0), a page over it (1) or an app's details (2). */
private data class ShellScreen(val depth: Int, val tab: String, val page: String, val item: AppItem?, val pagePath: List<String> = emptyList()) {
    val key: String get() = when(depth) {2 -> "detail:${item?.id}";1 -> "page:$page";else -> "tab:$tab"}
    fun previous(): ShellScreen? = when {
        item!=null -> copy(depth=if(page.isEmpty()) 0 else 1,item=null)
        page.isNotEmpty() -> PageTrail(page,pagePath).back().let {
            copy(depth=if(it.current.isEmpty()) 0 else 1,page=it.current,pagePath=it.ancestors)
        }
        tab!="Today" -> copy(tab="Today")
        else -> null
    }
    val level: Int get() {
        val pageLevel=when(page) {"" -> 0;"Add repository","Track an installed app" -> pagePath.size+2;else -> pagePath.size+1}
        return pageLevel+if(item!=null) 1 else 0
    }
}

/**
 * Installs an update the scan found, through the one gated install path.
 *
 * The scan’s own file is used when it is a real web address. Otherwise the app is
 * resolved like any other. This used to hand link-less results to Classic’s
 * downloader, which returns without doing anything when there is no link — so in
 * "Update all" those apps stayed on "Update" while the rest went through.
 */
internal fun installScannedUpdate(item: AppItem, engine: StoreViewModel, app: AppViewModel) {
    val hit = app.state.multiSourceUpdates.firstOrNull { it.packageName == item.packageName && it.hasUpdate }
    val link = when (val found = hit?.link) {
        is com.vythera.vyxelapps.updater.ScanLink.Url -> found.link
        is com.vythera.vyxelapps.updater.ScanLink.Xapk -> found.link
        else -> null
    }?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
    engine.install(if (link != null) item.copy(downloadUrl = link, needsReleaseLookup = false) else item)
}
