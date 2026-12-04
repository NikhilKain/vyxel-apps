package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.expressive.ui.theme.glassControl
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.expressive.data.feed.*
import com.vythera.vyxelapps.expressive.data.model.*
import com.vythera.vyxelapps.expressive.ui.components.AppIcon
import com.vythera.vyxelapps.expressive.ui.formatRelativeTime
import com.vythera.vyxelapps.expressive.ui.readableText
import androidx.compose.ui.text.style.TextOverflow
import com.vythera.vyxelapps.i18n.t

@Composable
fun ReferenceActivityContent(entries: List<FeedEntry>, subscriptions: List<Subscription>, feedState: ActivityFeed.FeedState,
    refreshing: Boolean, newApps: List<AppItem>, contentPadding: PaddingValues,
    onRefresh: ()->Unit, onOpenApp: (AppItem)->Unit, onUnfollow: (String)->Unit,
    onViewed: ()->Unit, onLoadNewApps: ()->Unit,
    loadingNewApps: Boolean = false, newAppsError: String? = null, onReloadNewApps: ()->Unit = onLoadNewApps) {
    var view by rememberSaveable {mutableStateOf("Following")}
    var pendingUnfollow by remember {mutableStateOf<Subscription?>(null)}
    val lastViewed=remember {feedState.lastViewedAt}
    val refreshCurrent: ()->Unit = {if(view=="Following") onRefresh() else onReloadNewApps()}
    val active=LocalStoreTabActive.current
    LaunchedEffect(active) {if(active) {onRefresh();onLoadNewApps();onViewed()}}
    ExpressiveRefreshBox(isRefreshing=if(view=="Following") refreshing else loadingNewApps,onRefresh=refreshCurrent,modifier=Modifier.fillMaxSize()) {
        LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,top=16.dp,bottom=contentPadding.calculateBottomPadding()+24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            item {ReferencePageHeader("Activity","${subscriptions.size} ${t(if(subscriptions.size==1) "followed app" else "followed apps")} · ${entries.size} ${t(if(entries.size==1) "release" else "releases")}",Sym.DynamicFeed) {
                HeaderAction(Sym.Refresh,"Refresh",refreshCurrent)
            }}
            item {GlassSegmented(listOf(t("Following") to Sym.NotificationsActive,t("New apps") to Sym.NewReleases),
                if(view=="Following") 0 else 1) {view=if(it==0) "Following" else "New apps"}}
            if((view=="Following" && refreshing) || (view!="Following" && loadingNewApps)) item {LinearWavyProgressIndicator(Modifier.fillMaxWidth())}
            if(view=="Following") {
                feedState.note?.takeIf {it.isNotBlank()}?.let {note -> item {Text(t(note),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}}
                if(subscriptions.isNotEmpty()) item {LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    items(subscriptions,key={it.id}) {sub ->
                        Surface(onClick={onOpenApp(sub.toAppItem())},modifier=Modifier.glassControl(MaterialTheme.shapes.large),shape=MaterialTheme.shapes.large,color=chromeFill(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                            Row(Modifier.padding(start=8.dp,end=2.dp,top=5.dp,bottom=5.dp),horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
                                AppIcon(sub.toAppItem(),28.dp)
                                Text(sub.name,modifier=Modifier.widthIn(max=180.dp),style=MaterialTheme.typography.labelMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                                IconButton(onClick={pendingUnfollow=sub},modifier=Modifier.size(48.dp)) {Icon(Sym.Close,t("Unfollow"),Modifier.size(18.dp))}
                            }
                        }
                    }
                }}
                if(entries.isEmpty() && !refreshing) item {EmptyStore("Your release feed starts here",
                    if(subscriptions.isEmpty()) "Follow apps from their detail pages to collect new versions and changelogs here." else "Pull down to check for new releases.",
                    Sym.NotificationsNone,if(subscriptions.isEmpty()) "Discover apps" else null,{view="New apps"})}
                // An empty feed is a dead end; a strip of fresh arrivals gives the first follow somewhere to come from.
                if(entries.isEmpty() && newApps.isNotEmpty()) item {FreshStrip(newApps.take(12),onOpenApp)}
                items(entries,key={it.key}) {entry ->
                    val sub=subscriptions.firstOrNull {it.id==entry.appId}
                    var expanded by rememberSaveable(entry.key) {mutableStateOf(false)}
                    val notes=remember(entry.notes) {entry.notes.readableText()}
                    StoreCard(Modifier.fillMaxWidth().animateContentSize()) {
                        Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
                            AppIcon(sub?.toAppItem() ?: AppItem(entry.appId,entry.source,entry.appName,iconUrl=entry.iconUrl),44.dp)
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                Text(entry.appName,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                                Text(listOfNotNull(entry.source.displayName,formatRelativeTime(entry.publishedAt).takeIf {it.isNotBlank()}).joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(entry.version,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary,maxLines=1,overflow=TextOverflow.Ellipsis,
                                modifier=Modifier.widthIn(max=112.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary.copy(alpha=.14f)).padding(horizontal=10.dp,vertical=5.dp))
                        }
                        if(entry.seenAt>lastViewed && lastViewed>0) Text(t("New release"),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
                        if(notes.isNotBlank()) Text(notes,
                            Modifier.clickable {expanded=!expanded},style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=if(expanded) Int.MAX_VALUE else 3)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                            if(notes.length>150 || '\n' in notes) TextButton(onClick={expanded=!expanded}) {Text(t(if(expanded) "Show less" else "Read changelog"))}
                            if(sub!=null) FilledTonalButton(onClick={onOpenApp(sub.toAppItem())},modifier=Modifier.glassControl(),
                                colors=com.vythera.vyxelapps.expressive.ui.theme.glassButtonColors(ButtonDefaults.filledTonalButtonColors())) {Text(t("View app"))}
                        }
                    }
                }
            } else {
                if(loadingNewApps && newApps.isEmpty()) item {LoadingCatalog("Checking for new apps…")}
                if(newAppsError!=null) item {EmptyStore("Couldn't check for new apps",newAppsError,Sym.CloudOff,"Try again",onReloadNewApps)}
                if(newApps.isEmpty() && !loadingNewApps && newAppsError==null) item {EmptyStore("No new apps yet","Refresh your sources to check for new arrivals.",Sym.NewReleases,"Check again",onReloadNewApps)}
                items(newApps,key={it.id}) {item -> ReferenceRepoCard(item,{onOpenApp(item)},showView=true)}
            }
        }
    }
    pendingUnfollow?.let {sub -> AlertDialog(containerColor=dialogContainerColor(),onDismissRequest={pendingUnfollow=null},
        title={Text(sub.name)},text={Text(t("Stop following this app? Its releases leave the feed."))},
        confirmButton={TextButton(onClick={onUnfollow(sub.id);pendingUnfollow=null}) {Text(t("Unfollow"))}},
        dismissButton={TextButton(onClick={pendingUnfollow=null}) {Text(t("Cancel"))}}) }
}

@Composable
private fun FreshStrip(apps: List<AppItem>, onOpen: (AppItem)->Unit) {
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(t("Fresh this week"),style=MaterialTheme.typography.titleMedium,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
        LazyRow(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            items(apps,key={"fresh:"+it.id}) {app ->
                StoreTile({onOpen(app)},Modifier.width(104.dp).height(122.dp),shape=RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        AppIcon(app,44.dp)
                        Text(app.displayName,style=MaterialTheme.typography.labelLarge,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
