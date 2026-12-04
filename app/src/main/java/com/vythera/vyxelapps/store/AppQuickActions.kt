package com.vythera.vyxelapps.store

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.AppViewModel
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.toGitHubRepo
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.copyToClipboard
import com.vythera.vyxelapps.expressive.ui.openUrl
import com.vythera.vyxelapps.expressive.ui.formatSize
import com.vythera.vyxelapps.expressive.ui.components.AppIcon
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.i18n.t
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal val LocalAppActions=staticCompositionLocalOf<((AppItem)->Unit)?> {null}

@Composable
internal fun Modifier.appCardClick(item: AppItem,onOpen: ()->Unit): Modifier {
    val actions=LocalAppActions.current
    return combinedClickable(onClick=onOpen,onLongClick=actions?.let {{it(item)}},
        onLongClickLabel=if(actions!=null) t("App actions") else null)
}

@Composable
internal fun AppActionsButton(item: AppItem) {
    val actions=LocalAppActions.current ?: return
    IconButton(onClick={actions(item)},modifier=Modifier.size(48.dp)) {
        Box(Modifier.size(36.dp).background(tonalFill(),androidx.compose.foundation.shape.CircleShape),contentAlignment=Alignment.Center) {
            Icon(Sym.MoreVert,t("App actions"),Modifier.size(18.dp),tint=MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun QuickActionsHost(selected: MutableState<AppItem?>, app: AppViewModel,
    engine: StoreViewModel,onOpen: (AppItem)->Unit) {
    val item=selected.value ?: return
    val context=LocalContext.current
    val link=remember(item) {item.publicListingUrl()}
    val identifier=remember(item) {item.copyableIdentifier()}
    val repo=remember(item) {item.toGitHubRepo()}
    val saved=app.state.favourites.any {it.id==repo.id}
    val subscribed=engine.feed.isSubscribed(item.id)
    val updated=remember(item.updatedAt) {runCatching {
        if(item.updatedAt>0) DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .format(Instant.ofEpochMilli(item.updatedAt).atZone(ZoneId.systemDefault())) else null
    }.getOrNull()}
    val shareTitle=t("Share app")
    ModalBottomSheet(onDismissRequest={selected.value=null},containerColor=dialogContainerColor()) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=680.dp),contentPadding=PaddingValues(start=22.dp,end=22.dp,bottom=28.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                    AppIcon(item,56.dp)
                    Column(Modifier.weight(1f)) {
                        Text(item.displayName,style=MaterialTheme.typography.titleLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(listOfNotNull(item.author?.takeIf {it.isNotBlank()},item.source.displayName).joinToString(" · "),
                            style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {QuickActionRow("View app",Sym.OpenInNew) {selected.value=null;onOpen(item)}}
            item {QuickActionRow(if(saved) "Remove from favourites" else "Save to favourites",if(saved) Sym.Bookmark else Sym.BookmarkBorder) {
                app.toggleFavourite(repo);selected.value=null
            }}
            if(!item.id.startsWith("installed:")) item {QuickActionRow(if(subscribed) "Stop following releases" else "Follow releases",Sym.Notifications) {
                engine.toggleSubscription(item);selected.value=null
            }}
            if(link!=null) {
                item {QuickActionRow("Share app",Icons.Rounded.Share) {
                    selected.value=null
                    runCatching {context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND)
                        .setType("text/plain").putExtra(Intent.EXTRA_TEXT,"${item.displayName}\n$link"),shareTitle)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
                        .onFailure {Toast.makeText(context,com.vythera.vyxelapps.R.string.share_unavailable,Toast.LENGTH_SHORT).show()}
                }}
                item {QuickActionRow("Open source page",Sym.Public) {selected.value=null;context.openUrl(link)}}
                item {QuickActionRow("Copy link",Sym.ContentCopy) {context.copyToClipboard(link);selected.value=null}}
            }
            if(identifier!=null) item {QuickActionRow("Copy app identifier",Sym.ContentCopy) {
                context.copyToClipboard(identifier);selected.value=null
            }}
            item {HorizontalDivider()}
            item {
                Column(verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    Text(t("Listing details"),style=MaterialTheme.typography.titleMedium)
                    identifier?.let {Text(it,style=MaterialTheme.typography.bodyMedium)}
                    listOfNotNull(item.version?.takeIf {it.isNotBlank()},item.license?.takeIf {it.isNotBlank()},
                        item.sizeBytes.takeIf {it>0}?.let(::formatSize),updated).takeIf {it.isNotEmpty()}?.let {
                        Text(it.joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    link?.let {Text(it,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                }
            }
            if(item.antiFeatures.isNotEmpty()) item {
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(t("Source notices"),style=MaterialTheme.typography.titleMedium)
                    item.antiFeatures.distinct().forEach {flag ->
                        val notice=sourceNotice(flag)
                        Text(t(notice.title),style=MaterialTheme.typography.labelLarge)
                        Text(t(notice.description),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionRow(label: String,icon: androidx.compose.ui.graphics.vector.ImageVector,onClick: ()->Unit) {
    TextButton(onClick=onClick,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),contentPadding=PaddingValues(horizontal=12.dp)) {
        Icon(icon,null,Modifier.size(22.dp));Spacer(Modifier.width(16.dp))
        Text(t(label),Modifier.weight(1f),maxLines=2);Icon(Sym.ChevronRight,null,Modifier.size(18.dp))
    }
}
