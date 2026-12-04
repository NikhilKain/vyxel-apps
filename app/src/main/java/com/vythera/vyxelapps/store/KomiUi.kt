package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.vythera.vyxelapps.expressive.ui.theme.glassControl
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import com.vythera.vyxelapps.expressive.ui.theme.StrideMotion
import com.vythera.vyxelapps.expressive.ui.theme.MotionProfile
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.vythera.vyxelapps.R
import com.vythera.vyxelapps.expressive.data.model.*
import com.vythera.vyxelapps.expressive.data.source.*
import com.vythera.vyxelapps.expressive.data.toGitHubRepo
import com.vythera.vyxelapps.expressive.ui.HomeUiState
import com.vythera.vyxelapps.expressive.ui.HomeBrowseState
import com.vythera.vyxelapps.expressive.ui.HomeFeedSnapshot
import com.vythera.vyxelapps.expressive.ui.openUrl
import com.vythera.vyxelapps.i18n.t

@Composable
fun KomiHome(home: HomeUiState, profile: LocalProfile, onAccount: () -> Unit, onOpen: (AppItem)->Unit,
    onExplore: ()->Unit, onRefresh: ()->Unit, onLibrary: ()->Unit,
    updateCount: Int, installedCount: Int, onSearch: ()->Unit,
    onInstalled: ()->Unit, onPro: ()->Unit, newApps: List<AppItem>, onTelegram: ()->Unit,
    savedIds: Set<Long> = emptySet(), onToggleSaved: (AppItem)->Unit = {}, onSaved: ()->Unit = onAccount,
    profilePicture: String? = null,
    onDownloads: ()->Unit = {},
    browseState: HomeBrowseState = remember {HomeBrowseState()},
    listState: LazyListState = rememberLazyListState()) {
    var feed by rememberSaveable {mutableStateOf(browseState.selectedFeed)}
    LaunchedEffect(feed) {
        if(feed=="Popular") feed="Trending"
        if(feed=="Latest") feed="Updated"
    }
    var platform by rememberSaveable {mutableStateOf(browseState.platform)}
    var shortcutsOpen by remember {mutableStateOf(false)}
    val pool by produceState(browseState.candidates,home.hero,home.rails) {
        value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            discoveryCandidates((home.hero+home.rails.flatMap {it.items}).distinctBy {it.dedupeKey})
        }
        browseState.candidates=value
    }
    // New on every pull-to-refresh, kept across tab switches. Vythera's own apps stay put.
    var seed by rememberSaveable {mutableLongStateOf(browseState.seed)}
    SideEffect {browseState.selectedFeed=feed;browseState.platform=platform;browseState.seed=seed}
    val pinned=remember(home) {developerFeatured(home.hero+home.rails.flatMap {it.items})}
    val resolvedFeed by produceState(browseState.feed,pool,newApps,feed,platform,profile.interests,seed) {
        value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val sorted=when(feed) {
            "Updated" -> recentOrder(pool)
            "New" -> newApps.ifEmpty {pool.filter {it.addedAt>0}.sortedByDescending {it.addedAt}}
            // The strongest few dozen, in a fresh order each refresh: the ranking decides
            // what qualifies, the seed what leads, so pulling down shows something new.
            "For you" -> pool.sortedByDescending {item -> item.categories.count {c -> profile.interests.any {c.contains(it,true)}}}
                .let {it.take(60).seededOrder(seed)+it.drop(60)}
            else -> trendingOrder(pool).let {it.take(80).seededOrder(seed)+it.drop(80)}
        }
        val filtered=sorted.filter {(platform==null || it.platform.name==platform) && !it.isDeveloperApp()}
        HomeFeedSnapshot(feed,filtered.take(100))
        }
    }
    var shown by remember {mutableStateOf(browseState.feed?.items.orEmpty())}
    var feedReady by remember {mutableStateOf(browseState.feed!=null)}
    var displayedFeed by remember {mutableStateOf(browseState.feed?.tab ?: feed)}
    val feedReveal=remember {Animatable(1f)}
    LaunchedEffect(resolvedFeed,home.loading) {
        val result=resolvedFeed ?: return@LaunchedEffect
        // Keep the durable snapshot while sources stream back after process death.
        if(browseState.restoringSession && home.loading && result.tab==browseState.feed?.tab) return@LaunchedEffect
        if(result.items.isEmpty() && home.loading) return@LaunchedEffect
        browseState.restoringSession=false
        val changed=result.tab!=displayedFeed
        if(changed && shown.isNotEmpty()) feedReveal.animateTo(0f,tween(MotionProfile.pick(45,70,85)))
        shown=result.items
        feedReady=true
        displayedFeed=result.tab
        browseState.feed=result
        if(changed) feedReveal.snapTo(0f)
        feedReveal.animateTo(1f,StrideMotion.tabTiming())
    }
    // Only visible cards get a draw-phase transform; no second catalogue tree.
    val feedMotion=Modifier.graphicsLayer {
        alpha=feedReveal.value
        translationY=(1f-feedReveal.value)*12.dp.toPx()
    }
    val context=androidx.compose.ui.platform.LocalContext.current
    val yomi=yomiActive
    ExpressiveRefreshBox(isRefreshing=home.loading && pool.isNotEmpty(),onRefresh={seed=System.nanoTime();onRefresh()},modifier=Modifier.fillMaxSize()) {
        // An empty first composition would clamp a restored scroll index to zero.
        // Keep the retained list detached until the first resolved feed is ready.
        if(!feedReady) {
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {LoadingCatalog("Loading the catalog…")}
            return@ExpressiveRefreshBox
        }
        LazyColumn(state=listState,contentPadding=PaddingValues(start=16.dp,end=16.dp,top=20.dp,bottom=144.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            if(yomi) item(key="yomi-header") {
                // Yomi's home: a greeting set large, what is waiting under it, then the numbers.
                Column(verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    YomiHeader(t(yomiGreeting()),
                        subtitle=if(updateCount==0) t("Discover apps") else if(updateCount==1) t("1 update ready to install")
                            else t("{n} updates ready to install").replace("{n}","$updateCount"),
                        titleLines=2) {
                        YomiHeaderButton(Sym.Search,t("Search"),onSearch)
                        val telegram=t("Telegram channel")
                        Surface(onClick=onTelegram,shape=CircleShape,color=MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier=Modifier.size(48.dp).semantics {contentDescription=telegram}) {
                            Box(contentAlignment=Alignment.Center) {Image(painterResource(R.drawable.ic_telegram),null,Modifier.size(22.dp))}
                        }
                        val label=t("Profile")
                        Surface(onClick=onAccount,shape=CircleShape,modifier=Modifier.size(48.dp).semantics {contentDescription=label}) {
                            AccountAvatar(profile,profilePicture,48.dp)
                        }
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        YomiStatTile("$installedCount",t("Installed"),Modifier.weight(1f),onInstalled)
                        YomiStatTile("$updateCount",t(if(updateCount==1) "Update" else "Updates"),Modifier.weight(1f),onLibrary)
                        YomiStatTile("${savedIds.size}",t("Favourites"),Modifier.weight(1f),onSaved)
                    }
                }
            }
            if(!yomi) item {
                Row(Modifier.fillMaxWidth().padding(bottom=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Surface(onClick=onAccount,shape=CircleShape,color=com.vythera.vyxelapps.expressive.ui.theme.glassActionFill(MaterialTheme.colorScheme.primary.copy(alpha=.24f)),modifier=Modifier.size(36.dp).glassControl(CircleShape)) {
                        Image(painterResource(R.drawable.vyxel_mark),t("Account"),Modifier.padding(6.dp))
                    }
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                        Text("Vyxel Apps",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(t("Discover apps"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    HomeHeaderAction("Search") {
                        HeaderAction(Sym.Search,"Search",onSearch)
                    }
                    HomeHeaderAction("Telegram") {
                        Surface(onClick=onTelegram,shape=CircleShape,color=tonalFill(),modifier=Modifier.size(48.dp).glassControl(CircleShape)) {
                            Box(contentAlignment=Alignment.Center) {Image(painterResource(R.drawable.ic_telegram),t("Telegram channel"),Modifier.size(22.dp))}
                        }
                    }
                    HomeHeaderAction("Profile") {
                        val label=t("Profile")
                        Surface(onClick=onAccount,shape=CircleShape,modifier=Modifier.size(48.dp).semantics {contentDescription=label}) {
                            AccountAvatar(profile,profilePicture,48.dp)
                        }
                    }
                }
            }
            item {FeedTabs(feed,{feed=it})}
            item {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    PlatformMenu(platform,{platform=it})
                    Box {
                        com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick={shortcutsOpen=true},modifier=Modifier.glassControl(RoundedCornerShape(50)),shape=RoundedCornerShape(50),contentPadding=PaddingValues(horizontal=12.dp,vertical=9.dp),
                            border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)) {
                            Icon(Sym.Tune,null,Modifier.size(17.dp));Spacer(Modifier.width(7.dp))
                            Text(t(if(feed=="For you") "For you" else "Quick actions"),style=MaterialTheme.typography.labelMedium)
                            Icon(if(shortcutsOpen) Sym.ExpandLess else Sym.ExpandMore,null,Modifier.padding(start=6.dp).size(17.dp))
                        }
                        DropdownMenu(expanded=shortcutsOpen,onDismissRequest={shortcutsOpen=false},containerColor=dialogContainerColor()) {
                            DropdownMenuItem(text={Text(if(updateCount==1) t("1 update") else if(updateCount>0) "$updateCount ${t("updates")}" else t("Up to date"))},
                                leadingIcon={Icon(Sym.SystemUpdate,null)},onClick={shortcutsOpen=false;onLibrary()})
                            DropdownMenuItem(text={Text("$installedCount ${t("installed")}")},leadingIcon={Icon(Sym.Apps,null)},onClick={shortcutsOpen=false;onInstalled()})
                            DropdownMenuItem(text={Text(t("Downloads"))},leadingIcon={Icon(Sym.Download,null)},onClick={shortcutsOpen=false;onDownloads()})
                            DropdownMenuItem(text={Text(t("Themes"))},leadingIcon={Icon(Sym.Palette,null)},onClick={shortcutsOpen=false;onPro()})
                            DropdownMenuItem(text={Text(t("Favourites"))},leadingIcon={Icon(Sym.BookmarkBorder,null)},onClick={shortcutsOpen=false;onSaved()})
                            HorizontalDivider()
                            DropdownMenuItem(text={Text(t("For you"))},leadingIcon={Icon(Sym.AutoAwesome,null)},onClick={shortcutsOpen=false;feed="For you"})
                        }
                    }
                }
            }
            // Vythera's own apps: always here, as a compact row of their own rather than
            // full-size cards competing with the feed.
            if(pinned.isNotEmpty()) item(key="by-developer") {DeveloperTiles(pinned,onOpen) {context.openUrl(it)}}
            if(home.loading && shown.isEmpty()) item {Box(feedMotion) {LoadingCatalog("Loading the catalog…")}}
            if(shown.isEmpty() && !home.loading) item {Box(feedMotion) {EmptyStore("More to discover",home.error ?: "Try another platform or explore your sources.",action="Explore",onAction=onExplore)}}
            itemsIndexed(shown,key={_,item->item.id}) {_,item ->
                val savedId=remember(item) {item.toGitHubRepo().id}
                ReferenceRepoCard(item,{onOpen(item)},showView=true,
                    modifier=feedMotion,
                    saved=savedId in savedIds,onToggleSaved={onToggleSaved(item)})
            }
            item {com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick=onExplore,modifier=Modifier.fillMaxWidth().glassControl(RoundedCornerShape(50)),shape=RoundedCornerShape(50)) {Text(t("Explore all sources"))}}
        }
    }
}

@Composable
private fun HomeHeaderAction(label: String, content: @Composable ()->Unit) {
    Column(Modifier.width(52.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)) {
        content()
        Text(t(label),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}
