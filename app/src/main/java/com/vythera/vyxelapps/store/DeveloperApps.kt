package com.vythera.vyxelapps.store

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vythera.vyxelapps.BuildConfig
import com.vythera.vyxelapps.R
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.ui.openUrl
import com.vythera.vyxelapps.i18n.t

/**
 * Vythera's own apps, listed in Explore's "More from dev" tab and on Home. Each is
 * published on Google Play, on GitHub releases, or both; the icons ship with Vyxel so
 * the list looks right before (or without) the catalogue knowing the app.
 */
private class DeveloperApp(
    val name: String,
    val repo: String,
    val packageName: String,
    val summary: String,
    @DrawableRes val icon: Int,
    /** Published on Google Play. */
    val onPlay: Boolean,
    /** Publishes APKs on GitHub releases, so Vyxel can install it directly. */
    val onGithub: Boolean,
) {
    val playUrl get() = "https://play.google.com/store/apps/details?id=$packageName"
    val iconUri get() = "android.resource://${BuildConfig.APPLICATION_ID}/$icon"
}

private val DEVELOPER_APPS = listOf(
    DeveloperApp("Yomi", "NikhilKain/yomi", "com.manga.yomi",
        "A manga, webtoon and comic reader, redesigned in Material 3 Expressive", R.drawable.dev_yomi, onPlay = false, onGithub = true),
    DeveloperApp("Stride", "NikhilKain/stride", "com.vythera.stride",
        "An expressive step counter with no account", R.drawable.dev_stride, onPlay = true, onGithub = true),
    DeveloperApp("Auralis", "NikhilKain/auralis-live-lyrics", "com.vythera.auralis",
        "Floating, time-synced live lyrics over any music app", R.drawable.dev_auralis, onPlay = true, onGithub = false),
    DeveloperApp("Relay", "NikhilKain/relay", "com.vythera.relay",
        "Files, clipboard and links between your phone and your computer", R.drawable.dev_relay, onPlay = true, onGithub = true),
    DeveloperApp("Fetchify", "NikhilKain/fetchify", "com.vythera.fetchify",
        "A fast, native download manager", R.drawable.dev_fetchify, onPlay = true, onGithub = false),
    DeveloperApp("Hanami", "NikhilKain/hanami-app", "com.vythera.hanami",
        "A watch list for anime, series and films", R.drawable.dev_hanami, onPlay = false, onGithub = true),
)

private fun AppItem.developerApp(): DeveloperApp? = DEVELOPER_APPS.firstOrNull { dev ->
    packageName.equals(dev.packageName, true) ||
        sourceCodeUrl?.trimEnd('/')?.endsWith(dev.repo, ignoreCase = true) == true ||
        (author.equals("NikhilKain", true) && displayName.equals(dev.name, true))
}

/** The Google Play page for one of Vythera's apps, or null for anyone else's or a GitHub-only one. */
fun AppItem.developerPlayUrl(): String? = developerApp()?.takeIf { it.onPlay }?.playUrl

/**
 * Every app, in a fixed order, as rich as the catalogue knows it: the catalogue's own
 * entry when it has one (icon, release, stars), a plain entry with the bundled icon
 * pointing at the repo and Play otherwise.
 */
fun developerFeatured(pool: List<AppItem>): List<AppItem> = DEVELOPER_APPS.map { dev ->
    (pool.firstOrNull { it.developerApp() === dev } ?: AppItem(
        id = "${SourceId.GitHub.name}:${dev.repo}",
        source = SourceId.GitHub,
        name = dev.name,
        summary = dev.summary,
        author = "NikhilKain",
        packageName = dev.packageName,
        sourceCodeUrl = "https://github.com/${dev.repo}",
        iconUrl = dev.iconUri,
        website = if (dev.onPlay) dev.playUrl else "https://github.com/${dev.repo}",
        needsReleaseLookup = dev.onGithub,
    )).let { if (it.promoLabel == null) it.copy(promoLabel = "From the developer") else it }
}

/** True for Vythera's own apps, which feeds, charts and the carousel leave out. */
fun AppItem.isDeveloperApp(): Boolean = developerApp() != null

/**
 * "By the developer of Vyxel Apps": Vythera's apps as a row of small tiles — icon, name,
 * and a download button — on Home, above the feed.
 */
@Composable
fun DeveloperTiles(apps: List<AppItem>, onOpen: (AppItem) -> Unit, onPlay: (String) -> Unit) {
    val typography = MaterialTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(t("By the developer of Vyxel Apps"), style = typography.titleMedium, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(apps, key = { it.id }) { app ->
                StoreTile({ onOpen(app) }, Modifier.width(144.dp).heightIn(min = 168.dp), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DeveloperIcon(app, 56.dp)
                        Text(app.displayName, style = typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        DeveloperDownloadButton(app, onOpen, onPlay, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/**
 * Explore's "More from dev" tab: every Vythera app as a grouped row with its icon,
 * a line about it, where it is published, and a button to get it.
 */
@Composable
fun DeveloperAppList(apps: List<AppItem>, onOpen: (AppItem) -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(t("Apps made by Vythera, the developer of Vyxel Apps."), Modifier.padding(horizontal = 6.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        RowGroup(apps.size) { index, position ->
            val app = apps[index]
            val dev = app.developerApp()
            Row(Modifier.fillMaxWidth().groupRowSurface(position).clickable { onOpen(app) }
                .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                DeveloperIcon(app, 52.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(app.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(dev?.summary ?: app.summary, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (dev != null) Text(listOfNotNull("Google Play".takeIf { dev.onPlay }, "GitHub".takeIf { dev.onGithub })
                        .joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                DeveloperDownloadButton(app, onOpen, { context.openUrl(it) })
            }
        }
    }
}

/** The bundled icon for Vythera's apps, so they never show a placeholder. */
@Composable
private fun DeveloperIcon(app: AppItem, size: androidx.compose.ui.unit.Dp) {
    val dev = app.developerApp()
    if (dev == null) com.vythera.vyxelapps.expressive.ui.components.AppIcon(app, size, shared = true)
    else Image(painterResource(dev.icon), null, Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)),
        contentScale = ContentScale.Crop)
}

/** Build a real GitHub entry, never a mirror entry with only its badge changed. */
internal fun AppItem.developerGithubItem(): AppItem? = developerApp()?.takeIf { it.onGithub }?.let { dev ->
    AppItem(id = "${SourceId.GitHub.name}:${dev.repo}", source = SourceId.GitHub, name = dev.name,
        packageName = dev.packageName, summary = dev.summary, author = "NikhilKain", iconUrl = iconUrl ?: dev.iconUri,
        sourceCodeUrl = "https://github.com/${dev.repo}", needsReleaseLookup = true)
}

/** Play only → opens Play; GitHub only → opens the app's page to install; both → asks which. */
@Composable
private fun DeveloperDownloadButton(app: AppItem, onOpen: (AppItem) -> Unit, onPlay: (String) -> Unit,
    modifier: Modifier = Modifier) {
    val play = app.developerPlayUrl()
    val github = app.developerGithubItem()
    if (play == null && github == null) return
    val both = play != null && github != null
    val choosing = remember(app.id) { mutableStateOf(false) }
    Box(modifier) {
        FilledTonalButton(onClick = {
            when {
                both -> choosing.value = true
                play != null -> onPlay(play)
                else -> github?.let(onOpen)
            }
        }, modifier = modifier.heightIn(min = 40.dp), contentPadding = PaddingValues(horizontal = 14.dp)) {
            Text(t(if (play != null && github == null) "Google Play" else "Get"),
                style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        DropdownMenu(choosing.value, { choosing.value = false }) {
            DropdownMenuItem(text = { Text("GitHub") }, onClick = { choosing.value = false; github?.let(onOpen) })
            DropdownMenuItem(text = { Text("Google Play") }, onClick = { choosing.value = false; play?.let(onPlay) })
        }
    }
}
