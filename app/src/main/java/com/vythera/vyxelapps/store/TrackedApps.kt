package com.vythera.vyxelapps.store

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.AppViewModel
import com.vythera.vyxelapps.TrackedApp
import com.vythera.vyxelapps.expressive.data.*
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.components.AppIcon
import com.vythera.vyxelapps.expressive.ui.components.InstallAction
import com.vythera.vyxelapps.expressive.ui.components.InstallButton
import com.vythera.vyxelapps.expressive.install.DownloadState
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.i18n.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class TrackedDisplay(
    val tracked: TrackedApp, val item: AppItem, val installedVersion: String?,
    val latestVersion: String?, val released: Long, val offer: AppItem?, val excluded: Boolean,
)

/** Compact, lazy rows; filtering/sorting never run in a scrolling frame. */
@Composable
fun TrackedPanel(app: AppViewModel, engine: StoreViewModel, open: (AppItem) -> Unit, navigate: (String) -> Unit) {
    val tracked by remember(app) { derivedStateOf { app.state.settings.trackedApps } }
    val scans by remember(app) { derivedStateOf { app.state.multiSourceUpdates } }
    val scanning by remember(app) { derivedStateOf { app.state.isMultiSourceScanning } }
    val scanError by remember(app) { derivedStateOf { app.state.updateScanError } }
    val installed by engine.installed.collectAsStateWithLifecycle()
    val settings by engine.settings.collectAsStateWithLifecycle()
    val entries by engine.feed.entries.collectAsStateWithLifecycle()
    val refreshing by engine.feedRefreshing.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var sort by rememberSaveable { mutableStateOf("Name A–Z") }
    var filters by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<TrackedApp?>(null) }
    val dateFormat = remember { DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneId.systemDefault()) }
    val preparedRows by produceState<List<TrackedDisplay>?>(null, tracked, scans, installed, entries, settings.excludedUpdatePackages) {
        value = withContext(Dispatchers.Default) {
            val releases = entries.groupBy { it.appId }.mapValues { (_, list) -> list.maxByOrNull { it.publishedAt.takeIf { time -> time > 0 } ?: it.seenAt } }
            val offers = scans.filter { it.hasUpdate }.associateBy { it.packageName }
            tracked.map { saved ->
                val item = saved.toAppItem()
                val entry = releases[item.id]
                val offer = offers[saved.packageName]?.toAppItem()
                TrackedDisplay(saved, item, installed[saved.packageName]?.versionName,
                    offer?.version ?: entry?.version ?: item.version,
                    entry?.publishedAt?.takeIf { it > 0 } ?: item.updatedAt,
                    offer, saved.packageName in settings.excludedUpdatePackages)
            }
        }
    }
    val rows = preparedRows ?: run { LoadingCatalog("Loading tracked apps…"); return }
    val filteredRows by produceState<List<TrackedDisplay>?>(null, rows, query, filter, sort) {
        value = withContext(Dispatchers.Default) {
            rows.filter { row ->
                (query.isBlank() || listOf(row.item.displayName, row.tracked.repoFullName, row.tracked.packageName, row.item.source.displayName).any { it.contains(query.trim(),true) }) &&
                    when(filter) { "Updates" -> row.offer != null; "Installed" -> row.installedVersion != null; "Not installed" -> row.installedVersion == null; else -> true }
            }.let { list -> when(sort) {
                "Recently updated" -> list.sortedByDescending { it.released }
                "Updates first" -> list.sortedWith(compareByDescending<TrackedDisplay> { it.offer != null }.thenBy { it.item.displayName.lowercase() })
                else -> list.sortedBy { it.item.displayName.lowercase() }
            } }
        }
    }
    val shown = filteredRows ?: run { LoadingCatalog("Loading tracked apps…"); return }
    val updates = remember(rows) { rows.mapNotNull { it.offer }.distinctBy { it.packageName } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,top=12.dp,bottom=104.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item(key="search") { OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,
                placeholder={Text(t("Search tracked apps"))},leadingIcon={Icon(Sym.Search,null)},
                trailingIcon={Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(if(query.isBlank() && filter=="All") "${rows.size}" else "${shown.size}/${rows.size}",
                        style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Box {
                        IconButton(onClick={filters=true}) {Icon(Sym.FilterList,t("Filter and sort tracked apps"))}
                        DropdownMenu(filters,{filters=false}) {
                            DropdownMenuItem(text={Text(t("Update preferences"))},leadingIcon={Icon(Sym.Tune,null)},
                                onClick={filters=false;navigate("Update preferences")})
                            HorizontalDivider()
                            listOf("All","Updates","Installed","Not installed").forEach { choice -> DropdownMenuItem(
                                text={Text(t(choice))},leadingIcon={RadioButton(filter==choice,onClick=null)},onClick={filter=choice;filters=false}) }
                            HorizontalDivider()
                            listOf("Name A–Z","Recently updated","Updates first").forEach { choice -> DropdownMenuItem(
                                text={Text(t(choice))},leadingIcon={RadioButton(sort==choice,onClick=null)},onClick={sort=choice;filters=false}) }
                        }
                    }
                }}) }
            if(filter!="All" || sort!="Name A–Z") item(key="filter-summary") { TextButton(onClick={filter="All";sort="Name A–Z"}) {
                Text("${t(filter)} · ${t(sort)} · ${t("Reset")}")
            } }
            item(key="summary") { StorePanel(Modifier.fillMaxWidth(),color=MaterialTheme.colorScheme.primaryContainer,
                contentColor=MaterialTheme.colorScheme.onPrimaryContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Icon(Sym.SystemUpdate,null,Modifier.size(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if(updates.isEmpty()) t("Release tracking") else "${updates.size} ${t(if(updates.size==1) "update" else "updates")}",
                            style=MaterialTheme.typography.titleSmall)
                        Text(t(if(scanning || refreshing) "Checking…" else "Your apps, in one place"),style=MaterialTheme.typography.bodySmall)
                    }
                    if(updates.isNotEmpty()) {
                        val states by engine.downloads.states.collectAsStateWithLifecycle()
                        val left = updates.count { states[it.id].isUpdateInFlight() }
                        FilledTonalButton(onClick={updates.filter { !states[it.id].isUpdateInFlight() }.forEach { installTrackedUpdate(it,engine,app) }},
                            enabled=left==0) {Text(if(left>0) t("{n} left").replace("{n}","$left") else t("Update all"))}
                    }
                    IconButton(onClick={app.checkForUpdatesNow();engine.refreshFeed(true)},enabled=!scanning && !refreshing) {
                        Icon(Sym.Refresh,t("Check for updates"))
                    }
                }
            } }
            if(scanning || refreshing) item(key="progress") {LinearWavyProgressIndicator(Modifier.fillMaxWidth())}
            scanError?.let { error -> item(key="error") {Text(t(error),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)} }
            if(tracked.isEmpty()) item(key="empty") {EmptyStore("Your tracked apps, together", "Track an app from its detail page or add a repository. Installation is optional.", Sym.TrackChanges,"Add app",{adding=true})}
            else if(shown.isEmpty()) item(key="no-matches") {EmptyStore("No matching apps","Try another search or clear the filters.",Sym.Search)}
            items(shown,key={it.tracked.id},contentType={"tracked"}) { row ->
                val item = remember(row) { row.item.copy(version=row.latestVersion,updatedAt=row.released) }
                StoreTile({open(item)},Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        AppIcon(item,44.dp)
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            Text(item.displayName,style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text(listOfNotNull(item.author ?: row.tracked.repoFullName.substringBeforeLast('/',"").takeIf { it.isNotBlank() },item.source.displayName).joinToString(" · "),
                                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
                            if(row.excluded) Text(t("Excluded from updates"),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            else if(row.installedVersion==null) Text(t(if(row.tracked.packageName.isBlank()) "Release tracking" else "Not installed"),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(Modifier.widthIn(max=116.dp),horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            val version = if(row.offer!=null) "${row.installedVersion} → ${row.latestVersion}" else row.latestVersion ?: row.installedVersion ?: t("Open releases")
                            Text(version,style=MaterialTheme.typography.labelMedium,maxLines=2,overflow=TextOverflow.Ellipsis,
                                color=if(row.offer!=null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            if(row.released>0) Text(dateFormat.format(Instant.ofEpochMilli(row.released)),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            row.offer?.let { TrackedInstallAction(it,engine,app) }
                        }
                        UpdateOptionsMenu(row.offer ?: item,engine,canSkip=row.offer!=null,onStopTracking={removing=row.tracked})
                    }
                }
            }
        }
        FloatingActionButton(onClick={adding=true},modifier=Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
            Icon(Sym.Add,t("Add tracked app"))
        }
    }
    if(adding) AddTrackedAppDialog(app.state.customRepos,tracked,{ item -> app.addTrackedApp(item);engine.refreshFeed(true);adding=false },{adding=false})
    removing?.let { item -> AlertDialog(containerColor=dialogContainerColor(),onDismissRequest={removing=null},
        title={Text(t("Stop tracking") + " ${item.appName}?")},text={Text(t("The app stays installed. A release subscription created by tracking is removed too."))},
        confirmButton={TextButton(onClick={app.removeTrackedApp(item.id);removing=null}) {Text(t("Stop tracking"))}},
        dismissButton={TextButton(onClick={removing=null}) {Text(t("Cancel"))}}) }
}

@Composable
private fun TrackedInstallAction(item: AppItem, engine: StoreViewModel, app: AppViewModel) {
    val states by engine.downloads.states.collectAsStateWithLifecycle()
    InstallButton(InstallAction.Update,states[item.id] ?: DownloadState.Idle,
        {installTrackedUpdate(item,engine,app)},{engine.open(item)},{engine.cancelDownload(item)},compact=true)
}

/** An update that has started and not finished, which "Update all" leaves alone. */
internal fun DownloadState?.isUpdateInFlight(): Boolean = this == DownloadState.Connecting ||
    this is DownloadState.Downloading || this is DownloadState.Ready || this == DownloadState.Installing

private fun installTrackedUpdate(item: AppItem, engine: StoreViewModel, app: AppViewModel) = installScannedUpdate(item, engine, app)

@Composable
private fun AddTrackedAppDialog(repos: List<com.vythera.vyxelapps.CustomRepo>,tracked: List<TrackedApp>,onAdd: (TrackedApp)->Unit,onDismiss: ()->Unit) {
    var name by rememberSaveable {mutableStateOf("")}
    var pkg by rememberSaveable {mutableStateOf("")}
    var repository by rememberSaveable {mutableStateOf("")}
    val parsed = remember(repository) {parseTrackingRepository(repository)}
    // Only F-Droid-style repositories list apps with versions Vyxel can check.
    val catalogs = remember(repos) { repos.filter { customFdroidAddress(it.url) != null } }
    var picking by remember { mutableStateOf<com.vythera.vyxelapps.CustomRepo?>(null) }
    val packageValid = pkg.isBlank() || Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+").matches(pkg.trim())
    AlertDialog(containerColor=dialogContainerColor(),onDismissRequest=onDismiss,title={Text(t("Track an app"))},
        text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(t("Add a GitHub, GitLab or Codeberg repository. The app does not need to be installed."),style=MaterialTheme.typography.bodySmall)
            OutlinedTextField(name,{name=it},label={Text(t("App name"))},singleLine=true)
            OutlinedTextField(repository,{repository=it},label={Text(t("Repository URL or GitHub owner/repo"))},singleLine=true,
                isError=repository.isNotBlank() && parsed==null)
            OutlinedTextField(pkg,{pkg=it},label={Text(t("Package name (optional)"))},singleLine=true,isError=!packageValid,
                supportingText={Text(t("Link the installed app for update checks."))})
            if(catalogs.isNotEmpty()) {
                HorizontalDivider()
                Text(t("Or pick an app from one of your repositories"),style=MaterialTheme.typography.labelLarge)
                catalogs.forEach { repo -> OutlinedButton(onClick={picking=repo},modifier=Modifier.fillMaxWidth()) {
                    Icon(Sym.Public,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp))
                    Text(repo.name.ifBlank { repo.url },Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                } }
            }
        }},confirmButton={TextButton(enabled=name.isNotBlank() && parsed!=null && packageValid,onClick={
            parsed?.let { (source,url) -> onAdd(TrackedApp(packageName=pkg.trim(),appName=name.trim(),
                repoFullName=java.net.URI(url).path.trim('/'),repoUrl=url,sourceName=source.name)) }
        }) {Text(t("Track"))}},dismissButton={TextButton(onClick=onDismiss) {Text(t("Cancel"))}})
    picking?.let { repo -> TrackFromRepoDialog(repo,tracked,{ item -> item.forTracking()?.let(onAdd) },{picking=null}) }
}

/**
 * The apps one of the reader's repositories lists, to track one in a tap. Updates
 * for it are then checked against that repository, the same as an app from a forge.
 */
@Composable
private fun TrackFromRepoDialog(repo: com.vythera.vyxelapps.CustomRepo,tracked: List<TrackedApp>,onPick: (AppItem)->Unit,onDismiss: ()->Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var query by remember { mutableStateOf("") }
    val catalog by produceState<Result<List<AppItem>>?>(null, repo) {
        value = runCatching { repo.catalogSource(context.cacheDir)?.catalog().orEmpty() }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }
    val apps = remember(catalog, query) {
        catalog?.getOrNull().orEmpty().filter { query.isBlank() || it.displayName.contains(query.trim(), true) ||
            it.packageName?.contains(query.trim(), true) == true }.sortedBy { it.displayName.lowercase() }
    }
    AlertDialog(containerColor=dialogContainerColor(),onDismissRequest=onDismiss,
        title={Text(repo.name.ifBlank { t("Custom repository") },maxLines=1,overflow=TextOverflow.Ellipsis)},
        text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,
                placeholder={Text(t("Search this repository"))},leadingIcon={Icon(Sym.Search,null)})
            when {
                catalog == null -> LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                catalog?.isFailure == true -> Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(t("Couldn’t load this catalog"),color=MaterialTheme.colorScheme.error)
                    // A download page added as a repo has no app index, so there are no versions to check.
                    Text(t("Only F-Droid-style repositories can be tracked. Check the connection, or browse this one from its page."),
                        style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                apps.isEmpty() -> Text(t("No matching apps"),style=MaterialTheme.typography.bodyMedium)
                else -> LazyColumn(Modifier.heightIn(max=360.dp)) {
                    items(apps,key={it.id}) { item ->
                        val already = tracked.any { it.matches(item) }
                        ListItem(headlineContent={Text(item.displayName,maxLines=1,overflow=TextOverflow.Ellipsis)},
                            supportingContent={Text(if(already) t("Already tracked") else item.packageName.orEmpty(),maxLines=1,overflow=TextOverflow.Ellipsis)},
                            leadingContent={AppIcon(item,36.dp)},
                            colors=ListItemDefaults.colors(containerColor=androidx.compose.ui.graphics.Color.Transparent),
                            modifier=Modifier.then(if(already) Modifier else Modifier.clickable { onPick(item) }))
                    }
                }
            }
        }},
        confirmButton={},dismissButton={TextButton(onClick=onDismiss) {Text(t("Cancel"))}})
}
