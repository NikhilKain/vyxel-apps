package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.expressive.ui.theme.glassControl

import com.vythera.vyxelapps.i18n.t
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.*
import com.vythera.vyxelapps.expressive.data.toAppItem
import com.vythera.vyxelapps.expressive.data.model.*
import com.vythera.vyxelapps.expressive.ui.StoreViewModel

@Composable
fun SourcesPanel(
    engine: StoreViewModel,
    open: (AppItem) -> Unit,
    customRepoCount: Int,
    onOpenCustomRepos: () -> Unit,
    onOpenGitWorkshop: () -> Unit,
) {
    val settings by engine.settings.collectAsStateWithLifecycle()
    val catalogs by engine.sourceCatalogs.collectAsStateWithLifecycle()
    val listings by engine.sourceListings.collectAsStateWithLifecycle()
    var order by rememberSaveable {mutableStateOf("Featured")}
    val states by engine.sourceStates.collectAsStateWithLifecycle()
    var selected by rememberSaveable {mutableStateOf<String?>(null)}
    val source=SourceId.entries.firstOrNull {it.name==selected}
    val sourceSearch by engine.sourceSearch.collectAsStateWithLifecycle()
    var query by rememberSaveable(selected) {mutableStateOf("")}
    LaunchedEffect(source,order) {source?.let {engine.loadSourceListing(it,com.vythera.vyxelapps.expressive.data.source.Listing.valueOf(order))}}
    LaunchedEffect(source, query) {
        if (source == null || query.isBlank()) engine.clearSourceSearch()
        else engine.onSourceQueryChange(source, query)
    }
    val listStates = rememberSaveableStateHolder()
    listStates.SaveableStateProvider(selected ?: "source-directory") {
    LazyColumn(contentPadding=PaddingValues(22.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if(source!=null) {
            item {TextButton(onClick={selected=null}) {Text(t("All sources"))}}
            item {ReferencePageHeader(source.displayName,"Browse and search this source",Sym.Public)}
            if(source==SourceId.ApkMirror) item {StoreCard(Modifier.fillMaxWidth()) {
                Text(t("Paste an APKMirror app link below. Compatible downloads use the Parse key in Settings > Device. Opening an app uses Parse credits; recent lookups are cached."),style=MaterialTheme.typography.bodyMedium)
                ApkMirrorLookup(engine::openApkMirror)
            }}
            item {OutlinedTextField(query,{query=it},
                Modifier.fillMaxWidth().glassControl(),placeholder={Text("Search ${source.displayName}")},singleLine=true,shape=androidx.compose.foundation.shape.CircleShape,
                leadingIcon={Icon(Sym.Search,null)},
                trailingIcon={if(query.isNotEmpty()) IconButton(onClick={query=""}) {Icon(Sym.Close,"Clear search")}})}
            if(query.isNotBlank()) {
                if(sourceSearch.searching) item {LinearWavyProgressIndicator(Modifier.fillMaxWidth())}
                if(sourceSearch.results.isEmpty() && !sourceSearch.searching) item {EmptyStore("Nothing for “$query”","Try another name in ${source.displayName}.")}
                items(sourceSearch.results,key={"s:${it.id}"}) {item -> AppRow(item,{open(item)})}
                return@LazyColumn
            }
            if(source==SourceId.ApkMirror) return@LazyColumn
            item {ChoiceRow(listOf("Featured","Recent","Trending"),order,{order=it})}
            val listing=com.vythera.vyxelapps.expressive.data.source.Listing.valueOf(order)
            val items=listings[source to listing] ?: catalogs[source].orEmpty()
            if(items.isEmpty()) item {EmptyStore("Loading ${source.displayName}","If the source is unavailable, try refreshing its catalog.",Sym.Public,"Refresh",{engine.loadSourceCatalog(source)})}
            items(items,key={it.id}) {item -> AppRow(item,{open(item)})}
        } else {
            item {ReferencePageHeader("App sources","Choose where your apps come from",Sym.Public)}
            item {FilledTonalButton(onClick={engine.loadHome(true)}) {Text(t("Refresh catalogs"))}}
            item(key = "custom-repos") {
                StoreCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().clickable(onClick = onOpenCustomRepos),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Sym.Storefront, null, Modifier.padding(end = 14.dp).size(24.dp), tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(t("Custom repos"), style = MaterialTheme.typography.titleMedium)
                            Text(t(if (customRepoCount == 1) "1 saved repo" else "{n} saved repos").replace("{n}", customRepoCount.toString()),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    TextButton(onClick = onOpenCustomRepos) { Text(t("Browse")) }
                }
            }
            item(key = "gitworkshop") {
                SettingsRow("GitWorkshop", "Signed releases on Nostr", Sym.Public, onOpenGitWorkshop)
            }
            items(SourceId.entries) {id -> StoreCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Icon(Sym.Storefront,null,Modifier.padding(end=14.dp).size(24.dp),tint=MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).clickable {selected=id.name;engine.loadSourceCatalog(id)}) {
                        Text(id.displayName,style=MaterialTheme.typography.titleMedium)
                        Text(id.platform.name,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(id in settings.enabledSources,{engine.toggleSource(id,it)})
                }
                Row {TextButton(onClick={selected=id.name;engine.loadSourceCatalog(id)}) {Text(t("Browse"))};TextButton(onClick={engine.toggleFollow(id)}) {Text(if(id in settings.followedSources) t("Unfollow source") else t("Follow source"))}}
            }}
        }
    }
    }
}

@Composable
internal fun CustomReposPanel(
    repos: List<CustomRepo>,
    onAdd: () -> Unit,
    onBrowse: (CustomRepo) -> Unit,
    onDelete: (CustomRepo) -> Unit,
) {
    var removing by remember { mutableStateOf<CustomRepo?>(null) }
    removing?.let { repo ->
        AlertDialog(
            containerColor = dialogContainerColor(),
            onDismissRequest = { removing = null },
            title = { Text(t("Remove this repo?")) },
            text = { Text(repo.name) },
            confirmButton = {
                TextButton(onClick = { removing = null; onDelete(repo) }) {
                    Text(t("Remove"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(t("Cancel")) } },
        )
    }
    LazyColumn(contentPadding = PaddingValues(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "header") { ReferencePageHeader("Custom repos", "Browse your saved repositories", Sym.Public) }
        item(key = "add") {
            ExpressiveTonalButton(onClick = onAdd) {
                Icon(Sym.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t("Add custom repo"))
            }
        }
        if (repos.isEmpty()) item(key = "empty") {
            EmptyStore("No custom repos yet", "Add a repository, project or APK download page to browse it here.", Sym.Public)
        }
        items(repos, key = { "custom:${it.id}" }) { repo ->
            StoreCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clickable { onBrowse(repo) }, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    CustomRepoIcon(repo.iconUri)
                    Column(Modifier.weight(1f)) {
                        Text(repo.name, style = MaterialTheme.typography.titleMedium)
                        Text(repo.url, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onBrowse(repo) }) { Text(t("Browse")) }
                    IconButton(onClick = { removing = repo }) { Icon(Sym.DeleteOutline, t("Remove")) }
                }
            }
        }
    }
}

/** A repo's own icon when it has one, otherwise the same tile the page header uses. */
@Composable
private fun CustomRepoIcon(iconUri: String) {
    Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(15.dp))
        .background(MaterialTheme.colorScheme.primary.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
        if (iconUri.isEmpty()) Icon(Sym.Public, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        else coil3.compose.AsyncImage(iconUri, null, Modifier.matchParentSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop)
    }
}

@Composable
internal fun AddCustomRepoPanel(existing: List<CustomRepo>, onSave: (CustomRepo) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Not saveable: the page keeps its saved state, and a finished form must not come back filled in.
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var iconUri by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf<String?>(null) }
    val iconPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let {
            // Keeps the picked image readable after a restart.
            runCatching { context.contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            iconUri = it.toString()
        }
    }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "header") { ReferencePageHeader("Add custom repo", "Paste a public HTTPS catalog, project or APK page", Sym.Public) }
        item(key = "name") {
            OutlinedTextField(name, { name = it; nameError = false }, Modifier.fillMaxWidth().glassControl(shape),
                label = { Text(t("Name")) }, singleLine = true, shape = shape, isError = nameError,
                supportingText = if (nameError) { { Text(t("Name is required")) } } else null)
        }
        item(key = "url") {
            OutlinedTextField(url, { url = it; urlError = null }, Modifier.fillMaxWidth().glassControl(shape),
                label = { Text(t("Repository URL")) }, placeholder = { Text("https://example.org/repo") },
                singleLine = true, shape = shape, isError = urlError != null,
                supportingText = { Text(t(urlError ?: "Paste an HTTPS catalog or project link.")) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri))
        }
        item(key = "icon") {
            StoreCard(Modifier.fillMaxWidth().clickable {
                iconPicker.launch(androidx.activity.result.PickVisualMediaRequest(
                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CustomRepoIcon(iconUri)
                    Column(Modifier.weight(1f)) {
                        Text(t(if (iconUri.isEmpty()) "Choose an icon" else "Icon selected"), style = MaterialTheme.typography.titleMedium)
                        Text(t("Optional"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item(key = "save") {
            ExpressiveButton(modifier = Modifier.fillMaxWidth(), onClick = {
                val link = com.vythera.vyxelapps.expressive.data.normalizeCustomRepoUrl(url)
                nameError = name.isBlank()
                urlError = when {
                    link == null -> "Enter a valid HTTPS repository URL."
                    existing.any { com.vythera.vyxelapps.expressive.data.normalizeCustomRepoUrl(it.url)?.trimEnd('/') == link.trimEnd('/') } ->
                        "This repository is already saved."
                    else -> null
                }
                if (!nameError && urlError == null && link != null) onSave(CustomRepo(name = name.trim(), url = link, iconUri = iconUri))
            }) {
                Icon(Sym.Check, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t("Add custom repo"))
            }
        }
    }
}

@Composable
fun ModulesPanel(engine: StoreViewModel, open: (AppItem) -> Unit) {
    val modules by engine.modules.collectAsStateWithLifecycle()
    val loading by engine.modulesLoading.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {engine.loadModules()}
    LazyColumn(contentPadding=PaddingValues(22.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {StoreCard(color=MaterialTheme.colorScheme.tertiaryContainer) {Icon(Sym.Extension,null);Text(t("More possibilities."),style=MaterialTheme.typography.headlineLarge);Text(t("Discover modules for your device's root manager."))}}
        item {TextButton(onClick={engine.loadModules(true)}) {Text(t("Refresh modules"))}}
        if(loading && modules.isEmpty()) item {LoadingCatalog("Finding modules…")}
        if(!loading && modules.isEmpty()) item {EmptyStore("No modules loaded","Enable a module source or try again.",action="Try again",onAction={engine.loadModules(true)})}
        items(modules,key={it.id}) {item -> AppRow(item,{open(item)})}
    }
}

@Composable
fun ActivityPanel(engine: StoreViewModel, open: (AppItem) -> Unit) {
    val entries by engine.feed.entries.collectAsStateWithLifecycle()
    val subscriptions by engine.feed.subscriptions.collectAsStateWithLifecycle()
    val refreshing by engine.feedRefreshing.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {engine.feed.markViewed();engine.refreshFeed()}
    LazyColumn(contentPadding=PaddingValues(22.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {Text(t("A little news from your apps."),style=MaterialTheme.typography.headlineLarge)}
        item {TextButton(onClick={engine.refreshFeed(true)},enabled=!refreshing) {Text(if(refreshing) t("Refreshing…") else t("Refresh releases"))}}
        if(entries.isEmpty()) item {EmptyStore("Keep in the loop","Follow an app on its detail page to see new releases here.",Sym.DynamicFeed)}
        items(entries,key={it.key}) {entry ->
            val sub=subscriptions.firstOrNull {it.id==entry.appId}
            StoreCard(Modifier.fillMaxWidth()) {
                Eyebrow(entry.source.displayName)
                Text(entry.appName,style=MaterialTheme.typography.titleLarge)
                Text(entry.version,color=MaterialTheme.colorScheme.primary)
                Text(entry.notes.take(450).ifBlank {"A new release is available."})
                if(sub!=null) TextButton(onClick={open(sub.toAppItem())}) {Text(t("View app"))}
            }
        }
        if(subscriptions.isNotEmpty()) item {SectionTitle("Following")}
        items(subscriptions,key={"sub:${it.id}"}) {sub ->
            AppRow(sub.toAppItem(),{open(sub.toAppItem())}) {TextButton(onClick={engine.feed.unsubscribe(sub.id)}) {Text(t("Unfollow"))}}
        }
    }
}

@Composable
fun RepositoriesPanel(app: AppViewModel, engine: StoreViewModel) {
    var adding by remember {mutableStateOf(false)}
    var name by remember {mutableStateOf("")}
    var url by remember {mutableStateOf("")}
    var removing by remember {mutableStateOf<CustomRepo?>(null)}
    LazyColumn(contentPadding=PaddingValues(22.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {Button(onClick={adding=true}) {Icon(Sym.Add,null);Text(t("Add repository"))}}
        if(app.state.customRepos.isEmpty()) item {EmptyStore("Make room for your favourites","Add a GitHub, GitLab or Codeberg repository.",Sym.Code)}
        items(app.state.customRepos,key={it.id}) {repo -> StoreCard {
            Text(repo.name,style=MaterialTheme.typography.titleLarge);Text(repo.url,style=MaterialTheme.typography.bodySmall)
            Row {TextButton(onClick={repo.toAppItem()?.let(engine::select)},enabled=repo.toAppItem()!=null) {Text(t("Open"))};TextButton(onClick={removing=repo}) {Text(t("Remove"))}}
        }}
    }
    if(adding) AlertDialog(containerColor=dialogContainerColor(),onDismissRequest={adding=false},title={Text(t("Add repository"))},text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(name,{name=it},label={Text(t("Name"))},singleLine=true)
        OutlinedTextField(url,{url=it},label={Text(t("Repository URL"))},singleLine=true)
    }},confirmButton={TextButton(onClick={app.addCustomRepo(CustomRepo(name=name.trim(),url=url.trim()));adding=false;name="";url=""},
        enabled=name.isNotBlank() && Regex("https://(github.com|gitlab.com|codeberg.org)/[^/\\s]+/[^/\\s]+/?").matches(url.trim())) {Text(t("Add"))}},dismissButton={TextButton(onClick={adding=false}) {Text(t("Cancel"))}})
    removing?.let {repo -> AlertDialog(containerColor=dialogContainerColor(),onDismissRequest={removing=null},title={Text("Remove ${repo.name}?")},text={Text(t("This only removes it from your repositories."))},confirmButton={TextButton(onClick={app.removeCustomRepo(repo.id);removing=null}) {Text(t("Remove"))}},dismissButton={TextButton(onClick={removing=null}) {Text(t("Cancel"))}})}
}

@Composable
fun InstallHistoryPanel(app: AppViewModel, open: (AppItem) -> Unit, navigate: (String) -> Unit = {}) {
    var rollback by remember {mutableStateOf<InstallHistoryEntry?>(null)}
    LazyColumn(contentPadding=PaddingValues(22.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item {Text(t("Your install history"),style=MaterialTheme.typography.headlineLarge)}
        if(app.state.installHistory.isEmpty()) item {EmptyStore("A fresh start","Apps installed through Vyxel will appear here.",Sym.History)}
        items(app.state.installHistory.sortedByDescending {it.installedAt}) {entry ->
            StoreCard(Modifier.fillMaxWidth()) {
                AppRow(entry.toAppItem(),{open(entry.toAppItem())})
                Text(entry.tagName,color=MaterialTheme.colorScheme.primary)
                TextButton(onClick={rollback=entry},enabled=java.io.File(entry.apkPath).isFile) {Text(t("Reinstall saved version"))}
            }
        }
    }
    rollback?.let {entry -> AlertDialog(containerColor=dialogContainerColor(),onDismissRequest={rollback=null},title={Text("Reinstall ${entry.tagName}?")},text={Text(t("Vyxel will verify the saved APK before asking Android to install it."))},
        confirmButton={TextButton(onClick={app.rollbackTo(entry);rollback=null}) {Text(t("Continue"))}},dismissButton={TextButton(onClick={rollback=null}) {Text(t("Cancel"))}})}
}

@Composable
fun RandomStorePanel(engine: StoreViewModel,open: (AppItem)->Unit) {
    val home by engine.home.collectAsStateWithLifecycle()
    var seed by remember {mutableLongStateOf(System.currentTimeMillis())}
    var filter by remember {mutableStateOf("All")}
    val picks=remember(seed,filter,home) {engine.randomPicks(seed=seed,count=60).filter {
        when(filter) {"Open source" -> !it.sourceCodeUrl.isNullOrBlank() || it.source.isRepoHost
            "Popular" -> it.stars>=1000 || it.installs>=1000000
            "Hidden gems" -> it.stars in 20..800 && it.installs<100000
            else -> true}
    }.take(30)}
    LazyColumn(contentPadding=PaddingValues(22.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {Text(t("Something unexpected"),style=MaterialTheme.typography.headlineLarge)}
        item {Button(onClick={seed=System.currentTimeMillis()}) {Text(t("Shuffle again"))}}
        item {LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {items(listOf("All","Open source","Popular","Hidden gems")) {choice -> FilterChip(filter==choice,{filter=choice},label={Text(choice)})}}}
        if(picks.isEmpty()) item {EmptyStore("No matches yet","Try a different filter or refresh your catalogs.")}
        items(picks,key={it.id}) {AppRow(it,{open(it)})}
    }
}
