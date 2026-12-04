package com.vythera.vyxelapps.store.features
import com.vythera.vyxelapps.expressive.ui.theme.Sym

import com.vythera.vyxelapps.expressive.ui.theme.glassActionFill
import com.vythera.vyxelapps.expressive.ui.theme.glassActionInk

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.vythera.vyxelapps.store.ExpressiveRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.data.feed.ActivityFeed
import com.vythera.vyxelapps.expressive.data.feed.FeedEntry
import com.vythera.vyxelapps.expressive.data.feed.Subscription
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.ui.components.AppIcon
import com.vythera.vyxelapps.expressive.ui.components.AppListRow
import com.vythera.vyxelapps.expressive.ui.components.EmptyState
import com.vythera.vyxelapps.expressive.ui.components.SourceBadge
import com.vythera.vyxelapps.expressive.ui.formatRelativeTime
import com.vythera.vyxelapps.expressive.ui.theme.VyxelShapeTokens
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface
import com.vythera.vyxelapps.i18n.t

/** The two halves of the Activity tab. */
private enum class ActivityView { Following, NewApps }

/**
 * Activity: what changed in the apps you follow, and what is new in the catalogue.
 *
 * Two questions people kept answering by hand — "did anything I use ship an update"
 * meant opening each app's page in turn, and "what's new out there" meant scrolling
 * a home screen ordered for discovery rather than recency. Both live here, on one
 * page, as two views of the same tab.
 *
 * Shell-neutral: colours come from `MaterialTheme`, so the Classic shell draws the
 * same screen in its own palette.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoreActivityContent(
    entries: List<FeedEntry>,
    subscriptions: List<Subscription>,
    feedState: ActivityFeed.FeedState,
    refreshing: Boolean,
    newApps: List<AppItem>,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onOpenApp: (AppItem) -> Unit,
    onUnfollow: (String) -> Unit,
    onViewed: () -> Unit,
    onLoadNewApps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var view by rememberSaveable { mutableStateOf(ActivityView.Following) }
    // Captured once per visit so the "new" dots stay put while the reader scrolls,
    // and only clear the next time the tab is opened.
    val lastViewed = remember { feedState.lastViewedAt }

    LaunchedEffect(Unit) {
        onRefresh()
        onLoadNewApps()
        onViewed()
    }

    ExpressiveRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding() + 16.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item(key = "title") {
                Column(Modifier.padding(horizontal = 24.dp)) {
                    Text(
                        text = t("Activity"),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            view == ActivityView.NewApps ->
                                t("Recently published across your sources")
                            subscriptions.isEmpty() -> t("Follow apps to see their releases here")
                            else -> String.format(t("Releases from %d apps you follow"), subscriptions.size)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ViewChip(t("Following"), view == ActivityView.Following) {
                            view = ActivityView.Following
                        }
                        ViewChip(t("New apps"), view == ActivityView.NewApps) {
                            view = ActivityView.NewApps
                        }
                    }
                    feedState.note?.takeIf { view == ActivityView.Following }?.let { note ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = t(note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            when (view) {
                ActivityView.Following -> {
                    if (subscriptions.isNotEmpty()) {
                        item(key = "followed") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(subscriptions, key = { it.id }) { sub ->
                                    FollowedChip(
                                        sub = sub,
                                        onClick = { onOpenApp(sub.toAppItem()) },
                                        onLongClick = { onUnfollow(sub.id) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                        }
                    }
                    if (entries.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(
                                title = if (subscriptions.isEmpty()) t("Nothing followed yet")
                                else t("No releases yet"),
                                subtitle = if (subscriptions.isEmpty()) {
                                    t("Tap the bell on any app's page. Its new versions and changelogs collect here, so you never have to visit each page.")
                                } else {
                                    t("Pull down to check again. Releases appear here as the apps you follow publish them.")
                                },
                                icon = Sym.NotificationsNone,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        items(entries, key = { it.key }) { entry ->
                            FeedEntryCard(
                                entry = entry,
                                isNew = entry.seenAt > lastViewed && lastViewed > 0L,
                                onClick = {
                                    subscriptions.firstOrNull { it.id == entry.appId }
                                        ?.let { onOpenApp(it.toAppItem()) }
                                },
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                ActivityView.NewApps -> {
                    if (newApps.isEmpty()) {
                        item(key = "emptyNew") {
                            EmptyState(
                                title = t("Looking for new apps…"),
                                subtitle = t("New arrivals come from the F-Droid indexes and GitHub. Pull down to check again."),
                                icon = Sym.FiberNew,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        items(newApps, key = { "new:" + it.id }) { app ->
                            AppListRow(
                                item = app,
                                onClick = { onOpenApp(app) },
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) glassActionInk(MaterialTheme.colorScheme.onPrimary)
        else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .clip(VyxelShapeTokens.Pill)
            .glassSurface(
                if (selected) glassActionFill(MaterialTheme.colorScheme.primary)
                else MaterialTheme.colorScheme.surfaceContainerHigh, VyxelShapeTokens.Pill
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FollowedChip(sub: Subscription, onClick: () -> Unit, onLongClick: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Column(
        Modifier
            .width(72.dp)
            .clip(VyxelShapeTokens.Card)
            .combinedClickable(onClick = onClick, onLongClick = { confirm = true }),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(item = sub.toAppItem(), size = 56.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = sub.name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (confirm) {
        androidx.compose.material3.AlertDialog(
            // Opaque on purpose: glass skins make surfaces translucent, and the page
            // behind a dialog then reads through its text.
            containerColor = com.vythera.vyxelapps.store.dialogContainerColor(),
            onDismissRequest = { confirm = false },
            title = { Text(sub.name) },
            text = { Text(t("Stop following this app? Its releases leave the feed.")) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { confirm = false; onLongClick() }) {
                    Text(t("Unfollow"))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirm = false }) {
                    Text(com.vythera.vyxelapps.LocalStrings.current.cancel)
                }
            },
        )
    }
}

/** One release: the app, the version, when, and its notes — expandable in place. */
@Composable
private fun FeedEntryCard(
    entry: FeedEntry,
    isNew: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(entry.key) { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxWidth()
            .glassSurface(MaterialTheme.colorScheme.surfaceContainerLow, VyxelShapeTokens.Card)
            .clickable { if (entry.notes.isNotBlank()) expanded = !expanded else onClick() }
            .padding(14.dp)
            .animateContentSize(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clickable(onClick = onClick)) {
                AppIcon(
                    item = AppItem(
                        id = entry.appId,
                        source = entry.source,
                        name = entry.appName,
                        iconUrl = entry.iconUrl,
                    ),
                    size = 44.dp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entry.appName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isNew) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
                val meta = buildList {
                    add(entry.version)
                    if (entry.prerelease) add(t("Pre-release"))
                    formatRelativeTime(entry.publishedAt).takeIf { it.isNotBlank() }?.let(::add)
                }.joinToString("  ·  ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            SourceBadge(entry.source, compact = true)
        }
        if (entry.notes.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = entry.notes.cleanNotes(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) 40 else 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (!expanded && entry.notes.length > 220) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = com.vythera.vyxelapps.LocalStrings.current.readMore,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** Release notes are markdown; a feed card reads better without the syntax. */
private fun String.cleanNotes(): String = lineSequence()
    .map { line ->
        line.trim()
            .replace(Regex("^#{1,6}\\s*"), "")
            .replace(Regex("^[*-]\\s+"), "• ")
            .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("<[^>]+>"), "")
    }
    .filter { it.isNotBlank() }
    .joinToString("\n")
