package com.vythera.vyxelapps.store

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.source.GITWORKSHOP_URL
import com.vythera.vyxelapps.expressive.data.source.GitWorkshopApp
import com.vythera.vyxelapps.expressive.data.source.GitWorkshopSource
import com.vythera.vyxelapps.expressive.data.source.NostrRepoLinks
import com.vythera.vyxelapps.expressive.ui.openUrl
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.i18n.t
import kotlinx.coroutines.CancellationException

@Composable
internal fun GitWorkshopCatalog(
    link: String,
    hiddenPackages: Set<String>,
    onOpen: (AppItem) -> Unit,
) {
    val context = LocalContext.current
    var query by rememberSaveable(link) { mutableStateOf("") }
    var selected by rememberSaveable(link) { mutableStateOf<String?>(null) }
    var browsedRepo by rememberSaveable(link) { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val activeLink = browsedRepo ?: link
    val repo = remember(activeLink) { NostrRepoLinks.parse(activeLink) }
    val invalidLink = repo == null && link.trimEnd('/') != GITWORKSHOP_URL.trimEnd('/')
    val apps by produceState<Result<List<GitWorkshopApp>>?>(null, activeLink, refresh) {
        if (invalidLink) return@produceState
        value = null
        value = loadGitWorkshop { GitWorkshopSource.apps(repo) }
    }
    val repositories by produceState(emptyList(), link, refresh) {
        if (link == GITWORKSHOP_URL) value = loadGitWorkshop { GitWorkshopSource.repositories() }.getOrNull().orEmpty()
    }
    val app = apps?.getOrNull()?.firstOrNull { it.key == selected }
    val targetRepo = app?.repository ?: repo
    val tags by produceState<Result<List<String>>?>(null, targetRepo, refresh) {
        value = null
        if (targetRepo != null) value = loadGitWorkshop { GitWorkshopSource.tags(targetRepo) }
    }
    val releases by produceState<Result<List<AppItem>>?>(null, app, refresh) {
        value = null
        if (app != null) {
            value = loadGitWorkshop {
                GitWorkshopSource.releases(app, Build.SUPPORTED_ABIS.toList(), Build.VERSION.SDK_INT)
            }
        }
    }
    val directory = rememberLazyListState()
    val repoList = rememberLazyListState()
    val releaseList = rememberLazyListState()
    val matched = remember(apps, query, hiddenPackages) {
        val match = query.trim()
        apps?.getOrNull().orEmpty().filter {
            it.packageName !in hiddenPackages && (it.name.contains(match, true) || it.packageName.contains(match, true))
        }
    }

    LazyColumn(
        state = when {
            app != null -> releaseList
            browsedRepo != null -> repoList
            else -> directory
        },
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            ReferencePageHeader(app?.name ?: repo?.identifier ?: "GitWorkshop", "Signed releases on Nostr", Sym.Public) {
                HeaderAction(Sym.Refresh, "Refresh catalog") { refresh++ }
                HeaderAction(Sym.OpenInNew, "Open repository website") { context.openUrl(app?.repositoryUrl ?: activeLink) }
            }
        }
        if (invalidLink) {
            item { EmptyStore("Repository link unavailable", "Use a GitWorkshop naddr or npub repository link.", Sym.Public) }
            return@LazyColumn
        }
        if (app != null) {
            item(key = "back-to-catalog") { TextButton(onClick = { selected = null }) { Text(t("Back to apps")) } }
            when {
                releases == null -> item { LoadingCatalog("Loading releases…") }
                releases?.isFailure == true -> item {
                    EmptyStore("Couldn’t load releases", "The Nostr relays may be unavailable.", Sym.Public, "Try again", { refresh++ })
                }
                releases?.getOrNull().isNullOrEmpty() -> item {
                    EmptyStore("No compatible APKs", "This publisher has no compatible, signed Android release files in the relays checked.")
                }
                else -> items(releases?.getOrNull().orEmpty(), key = { it.id }) { apk ->
                    StoreCard(Modifier.fillMaxWidth()) {
                        Text(apk.version.orEmpty(), style = MaterialTheme.typography.titleMedium)
                        Text(app.packageName, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { onOpen(apk) }) { Text(t("View release")) }
                    }
                }
            }
        } else {
            if (browsedRepo != null) item(key = "back-to-repositories") {
                TextButton(onClick = { browsedRepo = null }) { Text(t("Back to repositories")) }
            }
            if (repo == null) item(key = "search-apps") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(t("Search this repository")) },
                    singleLine = true,
                )
            }
            when {
                apps == null -> item { LoadingCatalog("Loading repository…") }
                apps?.isFailure == true -> item {
                    EmptyStore("Couldn’t load this catalog", "The Nostr relays may be unavailable.", Sym.Public, "Try again", { refresh++ })
                }
                matched.isEmpty() -> item {
                    EmptyStore("No matching apps", "No linked Android apps were found in the relays checked.", Sym.Storefront)
                }
                else -> items(matched, key = { it.key }) { entry ->
                    StoreCard(Modifier.fillMaxWidth()) {
                        Text(entry.name, style = MaterialTheme.typography.titleMedium)
                        Text(entry.packageName, style = MaterialTheme.typography.bodySmall)
                        Text(NostrRepoLinks.npub(entry.event.pubkey).let { it.take(13) + "…" + it.takeLast(6) },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { selected = entry.key }) { Text(t("Browse releases")) }
                    }
                }
            }
            val matchedRepos = if (repo == null) repositories.filter {
                it.title.contains(query.trim(), true) || it.summary.contains(query.trim(), true)
            } else emptyList()
            if (matchedRepos.isNotEmpty()) item(key = "repository-section") { SectionTitle("Repositories") }
            items(matchedRepos, key = { it.url }) { entry ->
                StoreCard(Modifier.fillMaxWidth()) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium)
                    if (entry.summary.isNotBlank()) Text(entry.summary, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        selected = null
                        browsedRepo = entry.url
                    }) { Text(t("Browse repository")) }
                }
            }
        }
        val gitTags = tags?.getOrNull().orEmpty()
        if (gitTags.isNotEmpty()) item(key = "git-tags") {
            StoreCard(Modifier.fillMaxWidth()) {
                Text(t("Git tags"), style = MaterialTheme.typography.titleMedium)
                Text(gitTags.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private suspend fun <T> loadGitWorkshop(load: suspend () -> T): Result<T> = try {
    Result.success(load())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Result.failure(error)
}
