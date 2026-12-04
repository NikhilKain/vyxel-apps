package com.vythera.vyxelapps.store

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.AppViewModel
import com.vythera.vyxelapps.BuildConfig
import com.vythera.vyxelapps.R
import com.vythera.vyxelapps.SelfUpdateInfo
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.install.DownloadState
import com.vythera.vyxelapps.expressive.ui.StoreViewModel
import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.i18n.t
import com.vythera.vyxelapps.statusBarSpace

/*
 * Vyxel's own updater. It used to open the release page and leave the rest to the
 * browser; now the new APK goes through the same downloader and installer as every
 * other app (progress, background service, signature check against the installed
 * Vyxel), and Android's installer takes it from there.
 */

private const val SELF_UPDATE_ID = "self:vyxel-apps"

private fun vyxelUpdateItem(info: SelfUpdateInfo): AppItem {
    val apk = info.apkUrl.trim().takeIf { it.substringBefore('?').endsWith(".apk", ignoreCase = true) }
    return AppItem(
        id = SELF_UPDATE_ID,
        source = SourceId.GitHub,
        name = "Vyxel Apps",
        summary = "Vyxel Apps ${info.latestVersion}",
        packageName = BuildConfig.APPLICATION_ID,
        version = info.latestVersion.trimStart('v', 'V'),
        author = "NikhilKain",
        iconUrl = "android.resource://${BuildConfig.APPLICATION_ID}/${R.drawable.vyxel_mark}",
        sourceCodeUrl = "https://github.com/NikhilKain/vyxel-apps",
        downloadUrl = apk,
        sizeBytes = info.apkSize,
        changelog = info.changelog,
        // Without a direct APK link the release is looked up like any GitHub app.
        needsReleaseLookup = apk == null,
    )
}

private fun megabytes(bytes: Long) = "%.1f MB".format(bytes / 1_048_576f)

/** The release notes as plain text: markdown markers dropped, blank runs collapsed. */
private fun plainNotes(markdown: String): String = markdown.lines()
    .map { it.trim().trimStart('#', '>').trim().replace("**", "").replace("__", "").replace("`", "")
        .let { line -> if (line.startsWith("* ") || line.startsWith("- ")) "•  " + line.drop(2) else line } }
    .joinToString("\n")
    .replace(Regex("\n{3,}"), "\n\n")
    .trim()

/** The banner at the top of the app, and the update dialog it opens. */
@Composable
internal fun VyxelUpdateNotice(info: SelfUpdateInfo, engine: StoreViewModel, onDismiss: () -> Unit) {
    val downloads by engine.downloads.states.collectAsStateWithLifecycle()
    val state = downloads[SELF_UPDATE_ID] ?: DownloadState.Idle
    var open by rememberSaveable { mutableStateOf(false) }
    val busy = state is DownloadState.Connecting || state is DownloadState.Downloading || state == DownloadState.Installing
    Box(Modifier.fillMaxWidth().statusBarSpace().padding(horizontal = 16.dp, vertical = 8.dp)) {
        ElevatedCard(shape = RoundedCornerShape(28.dp), elevation = CardDefaults.elevatedCardElevation(defaultElevation = 6.dp),
            colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.vyxel_mark), null, Modifier.size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t("Update available: {version}").replace("{version}", info.latestVersion),
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(statusLine(state, info), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .75f))
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(onClick = { open = true }) { Text(t(if (busy) "View" else "Update")) }
                    if (!busy) IconButton(onClick = onDismiss) {
                        Icon(Sym.Close, t("Dismiss"), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                if (busy) UpdateProgress(state, Modifier.padding(top = 8.dp, end = 8.dp))
            }
        }
    }
    if (open) VyxelUpdateDialog(info, state, onInstall = { engine.install(vyxelUpdateItem(info)) },
        onCancel = { engine.cancelDownload(vyxelUpdateItem(info)) }, onClose = { open = false })
}

@Composable
private fun statusLine(state: DownloadState, info: SelfUpdateInfo): String = when (state) {
    DownloadState.Connecting -> t("Connecting…")
    is DownloadState.Downloading -> t("Downloading {percent}%").replace("{percent}", "${(state.progress * 100).toInt()}")
    is DownloadState.Ready, DownloadState.Installing -> t("Installing…")
    is DownloadState.Failed -> t("Couldn't finish: {reason}").replace("{reason}", state.message)
    else -> plainNotes(info.changelog).lineSequence().firstOrNull { it.isNotBlank() }
        ?: t("Tap Update to download and install it")
}

@Composable
private fun UpdateProgress(state: DownloadState, modifier: Modifier = Modifier) {
    if (state is DownloadState.Downloading && state.totalBytes > 0)
        LinearProgressIndicator(progress = { state.progress }, modifier = modifier.fillMaxWidth())
    else LinearProgressIndicator(modifier = modifier.fillMaxWidth())
}

@Composable
private fun VyxelUpdateDialog(info: SelfUpdateInfo, state: DownloadState, onInstall: () -> Unit, onCancel: () -> Unit,
    onClose: () -> Unit) {
    val downloading = state is DownloadState.Connecting || state is DownloadState.Downloading
    val installing = state is DownloadState.Ready || state == DownloadState.Installing
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = dialogContainerColor(),
        icon = { Image(painterResource(R.drawable.vyxel_mark), null, Modifier.size(48.dp)) },
        title = { Text(t("Vyxel Apps {version}").replace("{version}", info.latestVersion)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(listOfNotNull(t("You have {version}").replace("{version}", BuildConfig.VERSION_NAME),
                    info.apkSize.takeIf { it > 0 }?.let(::megabytes)).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val notes = plainNotes(info.changelog)
                if (notes.isNotBlank()) Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                    Text(notes, style = MaterialTheme.typography.bodyMedium)
                }
                when {
                    state is DownloadState.Downloading -> {
                        UpdateProgress(state)
                        Text(if (state.totalBytes > 0) "${megabytes(state.bytesRead)} / ${megabytes(state.totalBytes)}"
                            else megabytes(state.bytesRead), style = MaterialTheme.typography.labelMedium)
                    }
                    downloading -> UpdateProgress(state)
                    installing -> {
                        UpdateProgress(state)
                        Text(t("Android will ask you to confirm the update."), style = MaterialTheme.typography.labelMedium)
                    }
                    state is DownloadState.Failed -> Text(t("Couldn't finish: {reason}").replace("{reason}", state.message),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when {
                downloading -> TextButton(onClick = onCancel) { Text(t("Cancel download")) }
                installing -> TextButton(onClick = onClose) { Text(t("Hide")) }
                else -> Button(onClick = onInstall) {
                    Text(t(if (state is DownloadState.Failed) "Try again" else "Download and install"))
                }
            }
        },
        dismissButton = { if (!downloading && !installing) TextButton(onClick = onClose) { Text(t("Later")) } },
    )
}

/**
 * Settings → About: "Check for updates". Asks GitHub right away, and either opens the
 * banner for a new version or says Vyxel is up to date.
 */
@Composable
internal fun SelfUpdateCheckButton(app: AppViewModel) {
    var status by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val foundText = t("A new version is ready. Use the banner at the top to install it.")
    val latestText = t("You're on the latest version.")
    val failedText = t("Couldn't check for updates. Try again later.")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilledTonalButton(onClick = {
            checking = true
            status = null
            app.checkSelfUpdate(force = true) { found ->
                checking = false
                status = when (found) {
                    true -> foundText
                    false -> latestText
                    null -> failedText
                }
            }
        }, enabled = !checking) {
            Icon(Sym.SystemUpdate, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(t(if (checking) "Checking…" else "Check for updates"))
        }
        status?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}
