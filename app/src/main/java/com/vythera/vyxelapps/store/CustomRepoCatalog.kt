package com.vythera.vyxelapps.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.CustomRepo
import com.vythera.vyxelapps.expressive.data.catalogSource
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.normalizeCustomRepoUrl
import com.vythera.vyxelapps.expressive.data.source.WebsiteApk
import com.vythera.vyxelapps.expressive.data.source.websiteApks
import com.vythera.vyxelapps.expressive.ui.openUrl
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.expressive.ui.theme.glassControl
import com.vythera.vyxelapps.i18n.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl

internal const val CUSTOM_REPO_PAGE_PREFIX = "Custom repo:"

private data class RepoListing(val apps: List<AppItem> = emptyList(), val files: List<WebsiteApk> = emptyList())

@Composable
internal fun CustomRepoCatalog(repo: CustomRepo, hiddenPackages: Set<String>, onOpen: (AppItem) -> Unit) {
    val context = LocalContext.current
    val link = remember(repo.url) { normalizeCustomRepoUrl(repo.url) }
    val address = remember(link) { link?.toHttpUrl() }
    if (address?.host == "gitworkshop.dev" && link != null) {
        GitWorkshopCatalog(link, hiddenPackages, onOpen)
        return
    }
    val hasFingerprint = address?.queryParameterNames?.contains("fingerprint") == true
    val source = remember(repo, context) { repo.catalogSource(context.cacheDir) }
    var refresh by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    val catalog by produceState<Result<RepoListing>?>(null, link, source, refresh) {
        if (link == null || (hasFingerprint && source == null)) return@produceState
        value = null
        value = try {
            val apps = try {
                source?.catalog(forceRefresh = refresh > 0)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // A pinned URL must never fall back to links from an unverified page.
                if (hasFingerprint) throw error
                null
            }
            val listing = if (apps != null) {
                RepoListing(apps = withContext(Dispatchers.Default) { apps.sortedByDescending { it.updatedAt } })
            } else RepoListing(files = websiteApks(link))
            Result.success(listing)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    val listing = catalog?.getOrNull()
    val visible by produceState<RepoListing?>(null, listing, query, hiddenPackages) {
        val search = query.trim()
        value = withContext(Dispatchers.Default) {
            listing?.copy(
                apps = listing.apps.filter { app ->
                    app.packageName !in hiddenPackages && (search.isEmpty() ||
                        app.displayName.contains(search, ignoreCase = true) ||
                        app.packageName?.contains(search, ignoreCase = true) == true ||
                        app.summary.contains(search, ignoreCase = true))
                },
                files = listing.files.filter { it.name.contains(search, true) || it.filename.contains(search, true) },
            )
        }
    }

    val canLoad = link != null && (!hasFingerprint || source != null)
    // Restore the saved row only once its contents exist. Laying out a one-row
    // loading list first would clamp the saved index to that temporary row.
    val loading = canLoad && (catalog == null || (listing != null && visible == null))
    val header: @Composable () -> Unit = {
        ReferencePageHeader(repo.name, address?.host ?: t("Custom repository"), Sym.Public) {
            if (canLoad && !loading) HeaderAction(Sym.Refresh, "Refresh catalog") { refresh++ }
            if (link != null) HeaderAction(Sym.OpenInNew, "Open repository website") { context.openUrl(link) }
        }
    }
    if (loading) {
        Column(Modifier.fillMaxWidth().padding(22.dp)) {
            header()
            LoadingCatalog("Loading repository…")
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "repo-header") { header() }
        when {
            !canLoad -> item {
                val reason = if (hasFingerprint) "Check the SHA-256 signing fingerprint in this link."
                    else "Use an HTTPS repository or download page URL."
                EmptyStore("Repository link unavailable", reason, Sym.Public)
            }
            catalog?.isFailure == true -> item {
                val detail = if (catalog?.exceptionOrNull() is SecurityException) {
                    "The repository index could not be verified with the signing fingerprint in this link."
                } else {
                    "Check the connection and repository URL, then try again."
                }
                EmptyStore("Couldn’t load this catalog",
                    detail,
                    Sym.Public, "Try again", { refresh++ })
            }
            else -> {
                item(key = "repo-search") {
                    val shape = RoundedCornerShape(18.dp)
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth().glassControl(shape),
                        placeholder = { Text(t("Search this repository")) },
                        singleLine = true,
                        shape = shape,
                        leadingIcon = { Icon(Sym.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                Icon(Sym.Close, t("Clear search"))
                            }
                        },
                    )
                }
                if (visible?.apps.orEmpty().isNotEmpty()) item(key = "repo-apps") {
                    RepoSection("Apps", visible?.apps.orEmpty().size, if (hasFingerprint) "Fingerprint verified" else null)
                }
                if (visible?.files.orEmpty().isNotEmpty()) item(key = "repo-downloads") {
                    RepoSection("APK files", visible?.files.orEmpty().size)
                }
                if (visible?.apps.orEmpty().isEmpty() && visible?.files.orEmpty().isEmpty()) item {
                    if (query.isBlank()) EmptyStore("No apps to show", "No visible apps or direct APK links were found. You can browse the website above.", Sym.Storefront)
                    else EmptyStore("No matching apps", "Try a different name or package.")
                }
                items(visible?.apps.orEmpty(), key = { it.id }) { app ->
                    ReferenceRepoCard(app, onOpen = { onOpen(app) }, showView = true)
                }
                items(visible?.files.orEmpty(), key = { it.url }) { file ->
                    RepoApkCard(file) { context.openUrl(file.url) }
                }
            }
        }
    }
}

@Composable
private fun RepoSection(label: String, count: Int, status: String? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("${t(label)} · $count", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        status?.let { Eyebrow(it, MaterialTheme.colorScheme.primary) }
    }
}

@Composable
private fun RepoApkCard(file: WebsiteApk, onDownload: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    StoreCard(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(15.dp), color = colors.primary.copy(alpha = .12f), contentColor = colors.primary) {
                Icon(Sym.Android, null, Modifier.size(44.dp).padding(11.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (file.name != file.filename) Text(file.filename, style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        ExpressiveTonalButton(onClick = onDownload, modifier = Modifier.align(Alignment.End)) {
            Icon(Sym.Download, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(t("Download APK"))
        }
    }
}
