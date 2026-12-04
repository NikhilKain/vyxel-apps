package com.vythera.vyxelapps.store

import android.app.DownloadManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.install.*
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.components.AppIcon
import com.vythera.vyxelapps.expressive.ui.formatSize
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.i18n.t

@Composable
internal fun DownloadsShortcut(states: State<Map<String,DownloadState>>,onClick: ()->Unit) {
    // Byte-level progress must not recompose the shell, header or Home feed.
    val active by remember(states) {derivedStateOf {states.value.values.count {it.isActiveTransfer()}}}
    BadgedBox(badge={if(active>0) Badge {Text(active.toString())}}) {
        if(yomiActive) YomiHeaderButton(Sym.Download,t("Downloads"),onClick)
        else IconButton(onClick=onClick,modifier=Modifier.size(48.dp)) {Icon(Sym.Download,t("Downloads"))}
    }
}

@Composable
internal fun DownloadsCenter(engine: StoreViewModel,onOpen: (AppItem)->Unit) {
    val states by engine.downloads.states.collectAsStateWithLifecycle()
    val metadata by engine.downloads.items.collectAsStateWithLifecycle()
    val dismissed by engine.downloads.dismissed.collectAsStateWithLifecycle()
    val context=LocalContext.current
    val entries=remember(states,metadata,dismissed) {states.entries.filter {
        it.value!=DownloadState.Idle && (it.key !in dismissed || it.value.isActiveTransfer()) &&
            (it.key in metadata || it.value.isActiveTransfer())}
        .sortedWith(compareBy({transferOrder(it.value)},{metadata[it.key]?.displayName.orEmpty()}))}
    val active=entries.count {it.value.isActiveTransfer()}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=22.dp,end=22.dp,top=12.dp,bottom=112.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item {
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(if(active==0) t("Your download space") else t("{n} active transfers").replace("{n}",active.toString()),
                    style=MaterialTheme.typography.titleLarge)
                Text(t("App installations from this session. Saved APKs are in Android Downloads."),
                    style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick={runCatching {context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.onFailure {Toast.makeText(context,
                        com.vythera.vyxelapps.R.string.downloads_unavailable,Toast.LENGTH_SHORT).show()}}) {
                        Icon(Sym.FolderOpen,null,Modifier.size(18.dp));Spacer(Modifier.width(7.dp));Text(t("Saved APKs"))}
                    if(entries.any {!it.value.isActiveTransfer()}) TextButton(onClick={engine.downloads.dismissFinished()}) {Text(t("Dismiss finished"))}
                }
            }
        }
        if(entries.isEmpty()) item {EmptyStore("No downloads yet","Install an app or save an APK to get started.",Sym.Download)}
        items(entries,key={it.key}) {entry ->
            val item=metadata[entry.key]
            StoreCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        if(item!=null) AppIcon(item,44.dp)
                        Column(Modifier.weight(1f)) {
                            Text(item?.displayName ?: t("App download"),style=MaterialTheme.typography.titleMedium,
                                maxLines=2,overflow=TextOverflow.Ellipsis)
                            item?.let {Text(listOfNotNull(it.source.displayName,it.version).joinToString(" · "),
                                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                        }
                    }
                    val state=entry.value
                    val status=when(state) {
                        DownloadState.Connecting -> "Connecting…"
                        is DownloadState.Downloading -> "Downloading"
                        is DownloadState.Ready -> "Downloaded"
                        DownloadState.Installing -> "Waiting for Android installation"
                        DownloadState.Installed -> "Installed"
                        is DownloadState.Failed -> if(state.message=="Cancelled") "Cancelled" else "Couldn't finish"
                        else -> ""
                    }
                    // The reason, not just that it failed: "blocked by the server", "stopped early"
                    // and "not approved in time" each need a different next step from the reader.
                    val reason=(state as? DownloadState.Failed)?.message?.takeIf { it!="Cancelled" && it.isNotBlank() }
                    Text(if(reason!=null) t(status)+": "+t(reason) else t(status),style=MaterialTheme.typography.bodyMedium,
                        color=if(state is DownloadState.Failed && state.message!="Cancelled") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    if(state is DownloadState.Downloading) {
                        if(state.progress>=0f) LinearProgressIndicator(progress={state.progress.coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
                        else LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(t("Current file")+": "+if(state.totalBytes>0) "${formatSize(state.bytesRead)} / ${formatSize(state.totalBytes)}"
                            else formatSize(state.bytesRead),style=MaterialTheme.typography.bodySmall)
                    } else if(state==DownloadState.Connecting) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        if(item!=null) TextButton(onClick={onOpen(item)}) {Text(t("View app"))}
                        if(state.canCancelTransfer() && item!=null) TextButton(onClick={engine.cancelDownload(item)}) {Text(t("Cancel"))}
                        if(state is DownloadState.Failed && item!=null) TextButton(onClick={engine.install(item)}) {Text(t("Try again"))}
                    }
                }
            }
        }
    }
}
