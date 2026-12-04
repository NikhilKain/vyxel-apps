package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.data.source.looksLikeApp
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.expressive.data.source.popularity
import com.vythera.vyxelapps.expressive.ui.theme.glassControl
import kotlinx.coroutines.launch

import com.vythera.vyxelapps.i18n.t
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.ImeAction
import com.vythera.vyxelapps.expressive.data.model.*
import com.vythera.vyxelapps.expressive.ui.HomeUiState
import com.vythera.vyxelapps.expressive.ui.SearchUiState
import com.vythera.vyxelapps.expressive.ui.components.AppIcon

@Composable
fun LoadingCatalog(text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical=48.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp)) {
        LoadingIndicator(Modifier.size(60.dp));Text(t(text),color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One of the original Vyxel home categories, matched by the same keywords it used. */
internal data class ExploreCategory(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, private val keys: List<String>) {
    // Word-start matching, so "art" finds "Artist" but not "smart".
    private val pattern = Regex("\\b(" + keys.joinToString("|") { Regex.escape(it) } + ")", RegexOption.IGNORE_CASE)
    fun matches(item: AppItem) = item.categories.any { pattern.containsMatchIn(it) } ||
        pattern.containsMatchIn(item.displayName) || pattern.containsMatchIn(item.summary)
}

@Composable
private fun exploreCategories(): List<ExploreCategory> {
    val s = com.vythera.vyxelapps.LocalStrings.current
    return remember(s) {
        listOf(
            ExploreCategory(s.sectionMedia, Sym.Movie, listOf("media", "player", "video", "stream", "entertainment", "tv")),
            ExploreCategory(s.sectionMusic, Sym.MusicNote, listOf("music", "podcast", "radio", "audio")),
            ExploreCategory(s.sectionGames, Sym.SportsEsports, listOf("game", "emulat")),
            ExploreCategory(s.sectionTools, Sym.Build, listOf("tool", "utilit", "manager")),
            ExploreCategory(s.sectionBrowsers, Sym.Public, listOf("browser")),
            ExploreCategory(s.sectionProductivity, Sym.TaskAlt, listOf("productivity", "note", "office", "task", "calendar")),
            ExploreCategory(s.sectionSecurity, Sym.Shield, listOf("security", "privacy", "encrypt", "password", "vpn")),
            ExploreCategory(s.sectionDevTools, Sym.Terminal, listOf("developer", "dev-tool", "terminal", "ssh", "git")),
            ExploreCategory(s.sectionPhotoVideo, Sym.PhotoCamera, listOf("photo", "camera", "gallery", "image")),
            ExploreCategory(s.sectionSocial, Sym.Forum, listOf("social", "messag", "chat", "network")),
            ExploreCategory(s.sectionNews, Sym.Newspaper, listOf("news", "rss", "feed", "reader")),
            ExploreCategory(s.sectionFinance, Sym.Savings, listOf("finance", "banking", "budget", "money")),
            ExploreCategory(s.sectionEducation, Sym.School, listOf("education", "learn", "study", "language")),
            ExploreCategory(s.sectionFitness, Sym.FitnessCenter, listOf("fitness", "health", "workout", "exercise")),
            ExploreCategory(s.sectionArtDesign, Sym.Brush, listOf("art", "design", "draw", "creative")),
            ExploreCategory(s.sectionCloudStorage, Sym.Cloud, listOf("cloud", "storage", "backup", "sync")),
            ExploreCategory(s.sectionCooking, Sym.Restaurant, listOf("cooking", "food", "recipe")),
        )
    }
}

private const val EXPLORE_ALL = "all"
private const val EXPLORE_TRENDING = "trending"
private const val EXPLORE_DEVELOPER = "developer"

/** The shell owns this, so revisiting Explore reuses its prepared catalogue. */
class ExplorePreparation {
    internal val categories = PreparationCache<Pair<List<AppItem>,List<ExploreCategory>>,Map<String,List<AppItem>>>()
    internal val ordered = PreparationCache<List<Any?>,List<AppItem>>()
    internal val trending = PreparationCache<List<AppItem>,List<AppItem>>()
    internal val newest = PreparationCache<List<AppItem>,List<AppItem>>()
    internal val bento = PreparationCache<Pair<Map<String,List<AppItem>>,List<ExploreCategory>>,List<BentoCategory>>()
}

@Composable
fun ExploreScreen(home: HomeUiState, pool: List<AppItem>, onOpen: (AppItem) -> Unit, onSource: () -> Unit, onModules: () -> Unit,
    onRefresh: () -> Unit, action: @Composable (AppItem) -> Unit, onSearch: ()->Unit = {},
    preparation: ExplorePreparation = remember {ExplorePreparation()}) {
    val s = com.vythera.vyxelapps.LocalStrings.current
    val context = androidx.compose.ui.platform.LocalContext.current
    // Today's hero photo; pull-to-refresh moves to the next one.
    var heroSeed by remember { mutableStateOf(exploreHeroSeed(context)) }
    val categories = exploreCategories()
    var selected by rememberSaveable {mutableStateOf(EXPLORE_ALL)}
    var sourceFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var platformFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val filtered = remember(pool,sourceFilter,platformFilter) { if(sourceFilter==null && platformFilter==null) pool else pool.filter {
        (sourceFilter == null || it.source.name == sourceFilter) &&
            (platformFilter == null || it.platform.name == platformFilter)
    } }
    // Reshuffled on every pull-to-refresh, shuffle tap and launch; kept across tab switches.
    var seed by rememberSaveable {mutableLongStateOf(System.nanoTime())}
    // Sorting 5,000 apps into categories is done off the main thread, once per catalogue.
    val byCategory by preparedState(preparation.categories,pool to categories,emptyMap()) {
            categories.associate {c -> c.label to pool.filter(c::matches)}
    }
    // Ordering a few thousand apps per filter or category tap is off the main thread: done
    // in composition it dropped the frame the tap landed on.
    val orderKey=listOf(filtered,if(selected==EXPLORE_ALL || selected==EXPLORE_TRENDING) null else byCategory,selected,seed)
    val ordered by produceState(preparation.ordered.peek(orderKey),preparation.ordered,orderKey) {
        value=preparation.ordered.prepare(orderKey) {
        when(selected) {
            EXPLORE_ALL -> com.vythera.vyxelapps.expressive.data.source.discoveryCandidates(filtered).seededOrder(seed).take(600)
            EXPLORE_DEVELOPER -> emptyList()
            EXPLORE_TRENDING -> com.vythera.vyxelapps.expressive.data.source.trendingOrder(filtered.filter { it.looksLikeApp() }).take(300)
            else -> {
                // A set: `in` on the list compared every app against every app on the main thread.
                val allowed = if (sourceFilter == null && platformFilter == null) null else filtered.mapTo(HashSet()) { it.id }
                com.vythera.vyxelapps.expressive.data.source.discoveryCandidates(byCategory[selected].orEmpty().filter { allowed == null || it.id in allowed }).seededOrder(seed).take(600)
            }
        }
        }
    }
    val shown=ordered.orEmpty()
    val shownRows=remember(shown) {shown.chunked(3)}
    val ordering=ordered==null
    val sourceCount=remember(pool) {pool.map {it.source}.distinct().size}
    val poolSources=remember(pool) {pool.map {it.source}.distinct().sortedBy {it.displayName}}
    // Featured, charts and new arrivals, worked out off the main thread like the categories.
    val trending by preparedState(preparation.trending,filtered,emptyList()) {
            com.vythera.vyxelapps.expressive.data.source.trendingOrder(filtered.filter { it.looksLikeApp() }).take(40)
    }
    val newest by preparedState(preparation.newest,filtered,emptyList()) {
            filtered.filter {it.addedAt>0 && it.summary.isNotBlank()}.sortedByDescending {it.addedAt}.take(15)
    }
    var filtersOpen by remember {mutableStateOf(false)}
    // A fresh draw from the top of the trending list each time the seed changes. Vythera's
    // own apps have their own tab (More from dev) instead of taking carousel slots.
    val featured=remember(trending,seed) {trending.filterNot {it.isDeveloperApp()}.take(18).seededOrder(seed).take(6)}
    val developerApps=remember(pool,home) {developerFeatured(home.hero+home.rails.flatMap {it.items}+pool)}
    val charts=remember(trending) {trending.filterNot {it.isDeveloperApp()}.take(18)}
    val bentoCategories by preparedState(preparation.bento,byCategory to categories,emptyList()) {
            categories.mapNotNull {c ->
                val apps=byCategory[c.label].orEmpty()
                if(apps.isEmpty()) null else BentoCategory(c.label,c.icon,apps.size,
                    apps.sortedByDescending {it.popularity()}.take(3))
            }
    }
    ExpressiveRefreshBox(isRefreshing=home.loading && pool.isNotEmpty(),onRefresh={seed=System.nanoTime();heroSeed=nextExploreHeroSeed(context);onRefresh()},modifier=Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=22.dp,end=22.dp,top=16.dp,bottom=144.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item(key="header") {ReferencePageHeader("Explore","${pool.size} ${t("apps")} · $sourceCount ${t("sources")}",Sym.Explore) {
            HeaderAction(Sym.Shuffle,"Shuffle",{seed=System.nanoTime()})
        }}
        item(key="search") {ExploreSearchPill(pool.size,listOfNotNull(platformFilter,sourceFilter).size,onSearch) {filtersOpen=true}}
        item(key="bubbles") {CategoryBubbles(bentoCategories,selected,EXPLORE_ALL,EXPLORE_TRENDING,s.sectionTrending,EXPLORE_DEVELOPER) {selected=it}}
        if(selected==EXPLORE_ALL && pool.isNotEmpty()) {
            item(key="featured") {FeaturedPager(featured,onOpen,heroSeed)}
            if(charts.isNotEmpty()) {
                item(key="charts-title") {ExploreSectionTitle(t("Top charts"),t("See all")) {selected=EXPLORE_TRENDING}}
                item(key="charts") {TopCharts(charts,onOpen)}
            }
            if(newest.isNotEmpty()) {
                item(key="new-title") {ExploreSectionTitle(t("New & noteworthy"))}
                item(key="new") {NewArrivals(newest,onOpen)}
            }
            item(key="shortcuts") {ExploreShortcuts(onSource,onModules) {
                com.vythera.vyxelapps.expressive.data.source.discoveryCandidates(filtered).randomOrNull()?.let(onOpen)
            }}
            item(key="discover-title") {ExploreSectionTitle(t("Discover"))}
        }
        if(selected==EXPLORE_DEVELOPER) {
            item(key="developer-title") {ExploreSectionTitle(t("More from dev"),t("All")) {selected=EXPLORE_ALL}}
            item(key="developer-apps") {DeveloperAppList(developerApps,onOpen)}
        }
        if(selected!=EXPLORE_ALL && selected!=EXPLORE_DEVELOPER) item(key="selection-title") {
            val label=if(selected==EXPLORE_TRENDING) s.sectionTrending else selected
            ExploreSectionTitle(t("{n} in {category}").replace("{n}","${shown.size}").replace("{category}",t(label)),t("All")) {selected=EXPLORE_ALL}
        }
        if(selected!=EXPLORE_DEVELOPER && (home.loading || ordering) && shown.isEmpty()) item {LoadingCatalog("Loading the catalog…")}
        if(selected!=EXPLORE_DEVELOPER && shown.isEmpty() && !home.loading && !ordering) item {EmptyStore("More to discover","Turn on more app sources to fill this page.",action="App sources",onAction=onSource)}
        // The list itself as a bento mosaic, three apps to a row.
        itemsIndexed(shownRows,key={_,row -> "explore:"+row.first().id}) {index,row -> AppBentoRow(row,index,onOpen)}
        if(shown.isNotEmpty()) item {MadeWithLove()}
    }
    }
    if(filtersOpen) ExploreFilterSheet(platformFilter,sourceFilter,poolSources,{platformFilter=it},{sourceFilter=it}) {filtersOpen=false}
}

internal data class SearchPreparationKey(
    val results: List<AppItem>,
    val order: SearchOrder,
    val installedOnly: Boolean,
    val installedPackages: Set<String>,
)

@Composable
internal fun SearchScreen(state: SearchUiState, recent: List<String>, platform: Platform?, shizuku: Boolean,
    onQuery: (String) -> Unit, onClearRecent: () -> Unit, onPlatform: (Platform?) -> Unit, onShizuku: (Boolean) -> Unit,
    onOpen: (AppItem) -> Unit, suggestions: List<AppItem>, enabledSources: Set<SourceId>, action: @Composable (AppItem) -> Unit,
    listState: LazyListState, preparation: PreparationCache<SearchPreparationKey, List<AppItem>>,
    onRetry: () -> Unit = {}, installedPackages: Set<String> = emptySet(),
    showTopShortcut: Boolean = true, shortcutBottomPadding: Dp = 110.dp) {
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=LocalFocusManager.current
    var filtersOpen by rememberSaveable {mutableStateOf(false)}
    var orderName by rememberSaveable {mutableStateOf(SearchOrder.Relevance.name)}
    val order=SearchOrder.entries.firstOrNull {it.name==orderName} ?: SearchOrder.Relevance
    var sortOpen by remember {mutableStateOf(false)}
    val tabActive=LocalStoreTabActive.current
    LaunchedEffect(tabActive) {if(!tabActive) sortOpen=false}
    var installedOnly by rememberSaveable {mutableStateOf(false)}
    // Narrows results to some of the enabled sources; turning sources on and off for
    // the whole app is done in App sources, and switched-off ones never show here.
    var picked by rememberSaveable {mutableStateOf(listOf<String>())}
    val sources=remember(enabledSources) {SourceId.entries.filter {it in enabledSources}}
    val pickedNow=picked.filter {name -> sources.any {it.name==name}}
    val platforms=remember(sources) {sources.map {it.platform}.distinct()}
    val searchSuggestions = remember(suggestions, enabledSources) {
        com.vythera.vyxelapps.expressive.data.source.searchSuggestions(suggestions,enabledSources)
    }
    val active=(if(platform!=null) 1 else 0)+(if(shizuku) 1 else 0)+pickedNow.size
    val filteredResults=remember(state.results,pickedNow,enabledSources) {
        state.results.filter {it.source in enabledSources && (pickedNow.isEmpty() || it.source.name in pickedNow)}
    }
    val preparationKey = SearchPreparationKey(filteredResults, order, installedOnly, installedPackages)
    val results by preparedState(preparation, preparationKey, filteredResults) {
        prepareSearchResults(filteredResults, order, installedOnly, installedPackages)
    }
    fun toggleSource(id: SourceId) {picked=if(id.name in pickedNow) pickedNow-id.name else pickedNow+id.name}
    val scope = rememberCoroutineScope()
    val searchControlsOffscreen by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex > 2 }
    }
    Box(Modifier.fillMaxSize()) {
    LazyColumn(state=listState, modifier=Modifier.fillMaxSize(),
        contentPadding=PaddingValues(start=22.dp,end=22.dp,top=22.dp,bottom=144.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { ReferencePageHeader("Search","Find apps across your enabled sources",Sym.Search) }
        item {Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(state.query,onQuery,Modifier.weight(1f).glassControl(RoundedCornerShape(18.dp)),placeholder={Text(t("Apps, games and more"))},singleLine=true,
                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                keyboardActions=KeyboardActions(onSearch={keyboard?.hide();focus.clearFocus()}),
                shape=RoundedCornerShape(18.dp),leadingIcon={Icon(Sym.Search,null)},trailingIcon={if(state.query.isNotEmpty()) IconButton(onClick={onQuery("")}) {Icon(Sym.Close,t("Clear search"))}})
            BadgedBox(badge={if(active>0) Badge {Text("$active")}}) {
                if(filtersOpen) FilledIconButton(onClick={keyboard?.hide();focus.clearFocus();filtersOpen=false},modifier=Modifier.size(56.dp)) {Icon(Sym.Tune,t("Hide filters"))}
                else FilledTonalIconButton(onClick={keyboard?.hide();focus.clearFocus();filtersOpen=true},modifier=Modifier.size(56.dp)) {Icon(Sym.Tune,t("Show filters"))}
            }
        }}
        item(key="result-tools") {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick={keyboard?.hide();focus.clearFocus();sortOpen=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                        Icon(Sym.Tune,null,Modifier.size(18.dp));Spacer(Modifier.width(7.dp))
                        Text(t(order.label),Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                        Icon(Sym.ExpandMore,null,Modifier.size(18.dp))
                    }
                    DropdownMenu(sortOpen,{sortOpen=false},containerColor=dialogContainerColor()) {
                        SearchOrder.entries.forEach {choice -> DropdownMenuItem(text={Text(t(choice.label))},modifier=Modifier.semantics {selected=choice==order},
                            leadingIcon={if(choice==order) Icon(Sym.Check,null)},onClick={orderName=choice.name;sortOpen=false})}
                    }
                }
                FilterChip(installedOnly,{keyboard?.hide();focus.clearFocus();installedOnly=!installedOnly},label={Text(t("Installed only"))},
                    leadingIcon={if(installedOnly) Icon(Sym.Check,null,Modifier.size(18.dp))},modifier=Modifier.heightIn(min=48.dp))
            }
        }
        item {
            androidx.compose.animation.AnimatedVisibility(filtersOpen) {
                StoreCard(Modifier.fillMaxWidth()) {
                    Eyebrow("PLATFORM")
                    FilterOption("All platforms",Sym.Devices,platform==null,radio=true) {onPlatform(null)}
                    platforms.forEach {p -> FilterOption(p.name.lowercase().replaceFirstChar {it.titlecase()},platformIcon(p),platform==p,radio=true) {onPlatform(p)}}
                    HorizontalDivider()
                    Eyebrow("WORKS WITH")
                    FilterOption("Shizuku apps only",Sym.Bolt,shizuku) {onShizuku(!shizuku)}
                    HorizontalDivider()
                    Eyebrow("SOURCES")
                    FilterOption("All enabled sources",Sym.Layers,pickedNow.isEmpty()) {picked=emptyList()}
                    sources.forEach {id -> FilterOption(id.displayName,Sym.Public,id.name in pickedNow) {toggleSource(id)}}
                    if(active>0) TextButton(onClick={onPlatform(null);onShizuku(false);picked=emptyList()}) {Icon(Sym.RestartAlt,null);Spacer(Modifier.width(6.dp));Text(t("Reset filters"))}
                }
            }
        }
        // While folded, the active filters stay visible and can be removed one by one.
        if(!filtersOpen && active>0) item {LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            platform?.let {p -> item {InputChip(true,{onPlatform(null)},label={Text(p.name.lowercase().replaceFirstChar {it.titlecase()})},trailingIcon={Icon(Sym.Close,"Remove",Modifier.size(16.dp))})}}
            if(shizuku) item {InputChip(true,{onShizuku(false)},label={Text(t("Shizuku"))},trailingIcon={Icon(Sym.Close,"Remove",Modifier.size(16.dp))})}
            items(pickedNow) {name -> val id=SourceId.valueOf(name)
                InputChip(true,{toggleSource(id)},label={Text(id.displayName)},trailingIcon={Icon(Sym.Close,"Remove",Modifier.size(16.dp))})}
        }}
        if(state.query.isBlank()) {
            if(recent.isNotEmpty()) {
                item {Row(verticalAlignment=Alignment.CenterVertically) {Text(t("Recent"),Modifier.weight(1f),style=MaterialTheme.typography.titleLarge);TextButton(onClick=onClearRecent) {Text(t("Clear"))}}}
                item {LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {items(recent) {query -> SuggestionChip(modifier=Modifier.glassControl(MaterialTheme.shapes.small),onClick={onQuery(query)},label={Text(query)},icon={Icon(Sym.History,null,Modifier.size(16.dp))})}}}
            }
            if(searchSuggestions.isNotEmpty()) item {SectionTitle("Worth searching for")}
            else if(recent.isEmpty()) item {EmptyStore("Find your next app","Search by app name, developer or repository.",Sym.Search)}
            items(searchSuggestions,key={it.id}) {item -> ReferenceRepoCard(item,{onOpen(item)},showView=true)}
        } else {
            if(state.searching) item {LinearWavyProgressIndicator(Modifier.fillMaxWidth())}
            item {Text(if(state.searching && results.isEmpty()) t("Searching your sources…") else t("{n} results").replace("{n}","${results.size}"),color=MaterialTheme.colorScheme.onSurfaceVariant)}
            if(state.error!=null) item {EmptyStore("Search unavailable",state.error,Sym.SearchOff,"Try again",onRetry)}
            if(results.isEmpty() && !state.searching && state.error==null) item {
                if(installedOnly) EmptyStore("No installed matches","Try all apps or loosen your filters.",Sym.Apps,"Show all apps",{installedOnly=false})
                else EmptyStore(t("Nothing for “{query}”").replace("{query}",state.query),"Try another name, or loosen your filters.")
            }
            items(results,key={it.id}) {item -> ReferenceRepoCard(item,{onOpen(item)},showView=true)}
        }
    }
        if (tabActive && showTopShortcut && searchControlsOffscreen && state.query.isNotBlank()) {
            FloatingActionButton(
                onClick = {
                    keyboard?.hide()
                    focus.clearFocus()
                    scope.launch { listState.animateScrollToItem(0) }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = shortcutBottomPadding),
                shape = CircleShape,
            ) {
                Icon(Sym.ExpandLess, t("Back to search and filters"))
            }
        }
    }
}

/** A list-style filter row: radio for one-of choices, check for the rest. Themed by the skin's colour scheme. */
@Composable
private fun FilterOption(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, radio: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clip(RoundedCornerShape(14.dp))
        .then(if(radio) Modifier.selectable(selected=selected,role=Role.RadioButton,onClick=onClick)
            else Modifier.toggleable(value=selected,role=Role.Checkbox,onValueChange={onClick()}))
        .padding(vertical=6.dp,horizontal=4.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        Icon(icon,null,tint=if(selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(t(label),Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
        if(radio) RadioButton(selected,onClick=null) else Checkbox(selected,onCheckedChange=null)
    }
}

private fun platformIcon(p: Platform) = when(p.name) {
    "Android" -> Sym.PhoneAndroid
    "Module" -> Sym.Extension
    "Windows" -> Sym.DesktopWindows
    else -> Sym.Computer
}

/**
 * Four apps as a bento block: one large tile beside two stacked small ones, then a wide
 * tile underneath. [mirrored] swaps the sides so consecutive blocks interlock.
 */
@Composable
private fun BentoGroup(group: List<AppItem>, mirrored: Boolean, onOpen: (AppItem) -> Unit, action: @Composable (AppItem) -> Unit) {
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        if(group.size>=3) Row(Modifier.fillMaxWidth().height(272.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            val big: @Composable RowScope.() -> Unit = {BentoTile(group[0],BentoSize.Big,Modifier.weight(1.15f).fillMaxHeight(),onOpen,action)}
            val stack: @Composable RowScope.() -> Unit = {
                Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    BentoTile(group[1],BentoSize.Small,Modifier.weight(1f).fillMaxWidth(),onOpen,action)
                    BentoTile(group[2],BentoSize.Small,Modifier.weight(1f).fillMaxWidth(),onOpen,action)
                }
            }
            if(mirrored) {stack();big()} else {big();stack()}
        }
        group.drop(if(group.size>=3) 3 else 0).forEach {BentoTile(it,BentoSize.Wide,Modifier.fillMaxWidth(),onOpen,action)}
    }
}

private enum class BentoSize {Big,Small,Wide}

@Composable
private fun BentoTile(item: AppItem, size: BentoSize, modifier: Modifier, onOpen: (AppItem) -> Unit, action: @Composable (AppItem) -> Unit) {
    val style=LocalStoreStyle.current
    val hue=Math.floorMod(item.id.hashCode(),360)
    val material=style.id=="material"
    val bg=if(material) oklch(if(style.dark) .3 else .92,.07,hue) else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg=if(material) oklch(if(style.dark) .95 else .25,.05,hue) else MaterialTheme.colorScheme.onSurface
    val shape=com.vythera.vyxelapps.expressive.ui.theme.LocalVyxelShapes.current.Card
    StoreTile(onClick={onOpen(item)},modifier=modifier,shape=shape,color=bg,contentColor=fg) {
        when(size) {
            BentoSize.Big -> Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                AppIcon(item,size=68.dp,shared=true)
                Spacer(Modifier.weight(1f))
                Eyebrow(item.categories.firstOrNull() ?: item.source.displayName,fg.copy(alpha=.75f))
                Text(item.displayName,style=MaterialTheme.typography.titleLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                if(item.summary.isNotBlank()) Text(item.summary,style=MaterialTheme.typography.bodySmall,maxLines=3,overflow=TextOverflow.Ellipsis)
            }
            BentoSize.Small -> Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                AppIcon(item,size=44.dp,shared=true)
                Spacer(Modifier.weight(1f))
                Text(item.displayName,style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(item.source.displayName,style=MaterialTheme.typography.labelSmall,color=fg.copy(alpha=.7f),maxLines=1)
            }
            BentoSize.Wide -> Row(Modifier.padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                AppIcon(item,size=56.dp,shared=true)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                    Text(item.displayName,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text(item.summary.ifBlank {item.source.displayName},style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis,color=fg.copy(alpha=.8f))
                }
                action(item)
            }
        }
    }
}

/**
 * A shuffle that holds still while the catalogue streams in: each app's place comes
 * from its own id mixed with [seed], so apps arriving from a slow source slot in
 * without reordering everything already on screen. A new seed gives a new order.
 */
internal fun List<AppItem>.seededOrder(seed: Long): List<AppItem> = sortedBy { splitMix(it.id.hashCode().toLong() xor seed) }

private fun splitMix(x: Long): Long {
    var z = x + -0x61c8864680b583ebL
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
    return z xor (z ushr 31)
}
