package com.vythera.vyxelapps.expressive.ui.screens

import com.vythera.vyxelapps.expressive.ui.theme.Sym
import com.vythera.vyxelapps.store.developerPlayUrl
import com.vythera.vyxelapps.expressive.ui.theme.glassControl
import com.vythera.vyxelapps.expressive.ui.theme.glassButtonColors

import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.DeleteOutline
import com.vythera.vyxelapps.expressive.ui.readableText
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.rememberAsyncImagePainter
import com.vythera.vyxelapps.expressive.data.model.isDeviceOnly
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.Platform
import com.vythera.vyxelapps.expressive.install.DownloadState
import com.vythera.vyxelapps.expressive.ui.components.AppIcon
import com.vythera.vyxelapps.expressive.ui.components.InstallAction
import com.vythera.vyxelapps.expressive.ui.components.InstallButton
import com.vythera.vyxelapps.expressive.data.source.isoToEpochMillis
import com.vythera.vyxelapps.expressive.ui.formatCount
import com.vythera.vyxelapps.expressive.ui.formatRelativeTime
import com.vythera.vyxelapps.expressive.ui.formatSize
import com.vythera.vyxelapps.expressive.ui.theme.LocalVyxelAccents
import com.vythera.vyxelapps.expressive.ui.theme.VyxelShapeTokens
import com.vythera.vyxelapps.expressive.ui.theme.VyxelTextStyles
import com.vythera.vyxelapps.expressive.ui.theme.glassSurface

/**
 * Full app detail.
 *
 * Desktop entries (Flathub, WinGet) intentionally show a copyable install command
 * instead of an install button — surfacing a disabled button for something that
 * fundamentally can't run on the device would be misleading.
 */
@Composable
fun DetailScreen(
    item: AppItem,
    resolving: Boolean,
    installAction: InstallAction,
    downloadState: DownloadState,
    onBack: () -> Unit,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopy: (String) -> Unit,
    contentPadding: PaddingValues,
    onOpenPlayStore: (() -> Unit)? = null,
    /** Description rendered in the chosen language; null until the user asks. */
    translatedDescription: String? = null,
    /** "What's New" in the chosen language; null until the user asks. */
    translatedChangelog: String? = null,
    translating: Boolean = false,
    onTranslate: () -> Unit = {},
    onUndoTranslate: () -> Unit = {},
    /** Every published release, newest first — drives the version picker. */
    releases: List<com.vythera.vyxelapps.Release> = emptyList(),
    selectedRelease: com.vythera.vyxelapps.Release? = null,
    loadingReleases: Boolean = false,
    /**
     * Why the release lookup came back empty, when it did.
     *
     * Without this the install button just reads "No APK", which is a statement about
     * the app. It is usually a statement about the request: an exhausted GitHub quota,
     * a rejected token, or no connection. Those are all fixable by the user, and none
     * of them are fixable if the screen refuses to name them.
     */
    releaseError: String? = null,
    onSelectRelease: (com.vythera.vyxelapps.Release) -> Unit = {},
    onInstallRelease: (com.vythera.vyxelapps.Release) -> Unit = {},
    /**
     * Favourites, shared with Classic's list.
     *
     * Expressive could display favourites once the library screen existed but had no
     * way to *create* one, which made the list permanently empty for anyone who lives
     * in this shell.
     */
    isFavourite: Boolean = false,
    onToggleFavourite: () -> Unit = {},
    /**
     * Classic's trust score for this app, already computed by its release lookup.
     *
     * Expressive had no equivalent and simply didn't show it, so the same app looked
     * differently vetted depending on which shell you opened it in.
     */
    trustScore: com.vythera.vyxelapps.TrustScore? = null,
    /**
     * Removal, which this shell had no control for at all.
     *
     * Installing from Expressive and then having to leave for Android Settings — or
     * for the Classic shell — to undo it was the single most reported gap.
     */
    onUninstall: () -> Unit = {},
    /** Whether this app is on the user's hidden list. */
    isHidden: Boolean = false,
    onToggleHidden: () -> Unit = {},
    /** Saves a root module's zip to Downloads, for flashing by hand. */
    onDownloadZip: () -> Unit = {},
    /**
     * Saves the APK to Downloads without installing it.
     *
     * For keeping a copy, moving it to another device, or installing it later with
     * another tool. It also answers the question the install button cannot once an
     * app is on the phone: which file is this, and can I have it.
     */
    onDownloadApk: () -> Unit = {},
    /**
     * Why there is no file, when the reason is something the reader can change.
     *
     * A TapTap entry has no file of its own; it installs from Play or Aptoide. With
     * both switched off, "No APK" is true but tells the reader nothing about the fix.
     */
    unavailableHint: String? = null,
    /** Flashes the module through the device's own root manager. */
    onInstallModule: () -> Unit = {},
    /**
     * Art behind the header, supplied by whichever shell is drawing.
     *
     * A slot rather than a picture, because the two shells decorate differently and
     * both are right. Classic puts its painting here, matching the hero card on its
     * home screen; Expressive leaves it null and keeps the aurora glow tinted from
     * the source's brand colour, which is that shell's own idea. Everything below
     * the header — the page itself — stays one implementation.
     */
    headerBackdrop: (@Composable BoxScope.() -> Unit)? = null,
    /**
     * The file the store picked from the shown release for this phone's ABI. Marked
     * in the file list so a reader choosing by hand can see what "Install" would do.
     */
    autoPickUrl: String? = null,
    /** Installs one particular file of one particular release. */
    onInstallAsset: (com.vythera.vyxelapps.Release, com.vythera.vyxelapps.ReleaseAsset) -> Unit = { _, _ -> },
    /** Saves one particular file to Downloads. */
    onSaveAsset: (com.vythera.vyxelapps.ReleaseAsset) -> Unit = {},
    /** Every store carrying this package, for the "Available from" list. */
    alternatives: List<AppItem> = emptyList(),
    lockedSource: com.vythera.vyxelapps.expressive.data.model.SourceId? = null,
    onOpenAlternative: (AppItem) -> Unit = {},
    onLockSource: (com.vythera.vyxelapps.expressive.data.model.SourceId?) -> Unit = {},
    /** Whether the app's releases are followed in the Activity tab. */
    trackable: Boolean = false,
    tracked: Boolean = false,
    onToggleTrack: () -> Unit = {},
    updateOptions: (@Composable () -> Unit)? = null,
    following: Boolean = false,
    onToggleFollow: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val accents = LocalVyxelAccents.current
    val s = com.vythera.vyxelapps.LocalStrings.current
    val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current
    var descriptionExpanded by remember(item.id) { mutableStateOf(false) }
    // Which screenshot is open full-screen, or null. Reset per app so returning to a
    // different detail page never opens the previous app's gallery.
    var shotFullscreen by remember(item.id) { mutableStateOf<Int?>(null) }
    // The release whose files are being chosen from, when it has more than one.
    var choosingFrom by remember(item.id) { mutableStateOf<com.vythera.vyxelapps.Release?>(null) }
    // The version list shows the newest few until the reader asks for all of them.
    var allVersions by remember(item.id) { mutableStateOf(false) }
    // Whether the page has finished arriving. Outside the shell's page transition
    // there is nothing to wait for.
    val page = com.vythera.vyxelapps.expressive.ui.components.LocalPageScope.current
    var bodyReady by remember(item.id) {
        mutableStateOf(page == null || page.transition.currentState == androidx.compose.animation.EnterExitState.Visible)
    }
    if (!bodyReady && page != null) LaunchedEffect(item.id) {
        androidx.compose.runtime.snapshotFlow { page.transition.currentState }
            .first { it == androidx.compose.animation.EnterExitState.Visible }
        bodyReady = true
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            bottom = contentPadding.calculateBottomPadding() + 40.dp,
        ),
    ) {
        item(key = "header") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BackButton(onBack)
                    Text(com.vythera.vyxelapps.i18n.t("App details"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.padding(start=10.dp))
                    Spacer(Modifier.weight(1f))
                    androidx.compose.material3.IconButton(modifier = Modifier.glassControl(CircleShape), onClick = { onCopy(item.website ?: item.sourceCodeUrl ?: item.packageName ?: item.displayName) }) {
                        Icon(Sym.ContentCopy, "Copy app link")
                    }
                    updateOptions?.invoke()
                    FavouriteButton(isFavourite, onToggleFavourite)
                }
                com.vythera.vyxelapps.store.ReferenceDetailHero(item)
                Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DetailChip(item.source.displayName, onClick = { (if(item.source.isRepoHost) item.sourceCodeUrl ?: item.website else item.website)?.let(onOpenUrl) })
                    if(item.packageName=="com.vythera.stride") item.developerPlayUrl()?.let { play ->
                        DetailChip("Google Play",onClick={onOpenUrl(play)})
                    }
                    if(item.verified) DetailChip(com.vythera.vyxelapps.i18n.t("Verified source"), onClick = {})
                    if(item.usesShizuku) DetailChip(xs.shizukuBadge, onClick = {})
                    if(trackable) DetailChip(com.vythera.vyxelapps.i18n.t(if(tracked) "Tracked" else "Track app"), selected=tracked, onClick=onToggleTrack)
                    if(item.platform != Platform.Module) DetailChip(com.vythera.vyxelapps.i18n.t(if(following) "Following" else "Follow releases"), selected = following, onClick = onToggleFollow)
                }
                if(resolving) {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text("Finding the best version for your device…", style = MaterialTheme.typography.bodySmall)
                }
                when(item.platform) {
                    Platform.Android -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if(onOpenPlayStore != null && !resolving) com.vythera.vyxelapps.store.ExpressiveButton(colors = glassButtonColors(), onClick = onOpenPlayStore, modifier = Modifier.weight(1f).height(56.dp).glassControl()) {Text("Open in Play Store")}
                            else InstallButton(installAction, downloadState, onInstall, onOpen, onCancel, Modifier.weight(1f).height(56.dp))
                            (selectedRelease ?: releases.firstOrNull())?.let {release ->
                                androidx.compose.material3.FilledTonalIconButton(onClick={choosingFrom=release},modifier=Modifier.size(56.dp).glassControl(RoundedCornerShape(16.dp))) {
                                    Icon(Sym.ExpandMore,"Choose APK or version")
                                }
                            }
                        }
                        if(!unavailableHint.isNullOrBlank() && installAction == InstallAction.Unavailable && !resolving) Text(unavailableHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        // An action bar of equal icon tiles, like a share sheet's row, instead
                        // of four bare text links that read as one sentence.
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (selectedRelease ?: releases.firstOrNull())?.let { release ->
                                DetailAction(Sym.FolderOpen, com.vythera.vyxelapps.i18n.t("Choose APK"), Modifier.weight(1f)) { choosingFrom = release }
                            }
                            if(item.downloadUrl != null) DetailAction(Sym.Download, com.vythera.vyxelapps.i18n.t("Save APK"), Modifier.weight(1f), onClick = onDownloadApk)
                            DetailAction(if(isHidden) Sym.Visibility else Sym.VisibilityOff,
                                com.vythera.vyxelapps.i18n.t(if(isHidden) "Unhide" else "Hide"), Modifier.weight(1f), onClick = onToggleHidden)
                            if(installAction==InstallAction.Open || installAction==InstallAction.Update)
                                DetailAction(Sym.DeleteOutline, com.vythera.vyxelapps.i18n.t("Uninstall"), Modifier.weight(1f), danger = true, onClick = onUninstall)
                        }
                        autoPickUrl?.let { url -> Text("${com.vythera.vyxelapps.i18n.t("Default APK")}: ${url.substringBefore('?').substringAfterLast('/')}",
                            style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Platform.Module -> {
                        Text("Requires a compatible root manager.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        com.vythera.vyxelapps.store.ExpressiveButton(colors = glassButtonColors(), onClick = onInstallModule, modifier = Modifier.fillMaxWidth().height(56.dp).glassControl()) {Text("Install module")}
                        com.vythera.vyxelapps.store.ExpressiveTonalButton(onClick = onDownloadZip, modifier = Modifier.fillMaxWidth().glassControl()) {Text("Save module ZIP")}
                        androidx.compose.material3.TextButton(modifier = Modifier.glassControl(), onClick = onToggleHidden) {Text(if(isHidden) xs.unhideApp else xs.hideApp)}
                    }
                    else -> item.installCommand?.let {command -> InstallCommandCard(command, {onCopy(command)})}
                }
                StatStrip(item)
            }
        }

        // While the page flies in only the header exists; the rest arrives once it
        // has settled, so loading screenshots does not compete with the animation.
        if (!bodyReady) return@LazyColumn

        if (item.screenshots.isNotEmpty()) {
            item(key = "shots") {
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(item.screenshots, key = { _, url -> url }) { index, url ->
                        Image(
                            painter = rememberAsyncImagePainter(url),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .height(300.dp)
                                .width(if (index == 0) 260.dp else 150.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                // A 160dp-wide thumbnail is unreadable for a phone
                                // screenshot; tapping opens the full-size gallery,
                                // which is what Classic has always done.
                                .clickable { shotFullscreen = index },
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }

        if (item.description.isNotBlank()) {
            item(key = "about") {
                Column(Modifier.padding(horizontal = 24.dp).fillMaxWidth().glassControl(VyxelShapeTokens.Card).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = s.about,
                            style = VyxelTextStyles.RailHeader,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        // Same affordance as Classic: translate on demand, and tap
                        // again to go back to the author's own wording.
                        Text(
                            text = when {
                                translating -> xs.translating
                                translatedDescription != null -> s.translatedRedo
                                else -> s.translate
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable(enabled = !translating) {
                                if (translatedDescription != null) onUndoTranslate()
                                else onTranslate()
                            },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    val raw = translatedDescription ?: item.description
                    val body = remember(raw) { raw.readableText() }
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (descriptionExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .animateContentSize()
                            .clickable { descriptionExpanded = !descriptionExpanded },
                    )
                    if (body.length > 280) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (descriptionExpanded) s.showLess else s.readMore,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                descriptionExpanded = !descriptionExpanded
                            },
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        if (item.antiFeatures.isNotEmpty()) {
            item(key = "anti") {
                Column(Modifier.padding(horizontal = 24.dp).fillMaxWidth().glassControl(VyxelShapeTokens.Card).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Sym.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = xs.thingsToKnow,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    item.antiFeatures.forEach { flag ->
                        Text(
                            text = "•  ${flag.humanizeAntiFeature()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        if (!item.changelog.isNullOrBlank()) {
            item(key = "changelog") {
                Column(Modifier.padding(horizontal = 24.dp).fillMaxWidth().glassControl(VyxelShapeTokens.Card).padding(16.dp)) {
                    Text(
                        text = s.whatsNew,
                        style = VyxelTextStyles.RailHeader,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = remember(translatedChangelog, item.changelog) { (translatedChangelog ?: item.changelog.orEmpty()).readableText() },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 14,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        if (trustScore != null) {
            item(key = "trust") {
                TrustCard(trustScore, Modifier.padding(horizontal = 24.dp))
                Spacer(Modifier.height(22.dp))
            }
        }

        // Everything the source told us about the app, beyond the four headline stats.
        item(key = "details") {
            AppFactsCard(item, Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(22.dp))
        }

        // Releases and the version picker are an APK feature, and are hidden for
        // modules.
        //
        // Their "Install this" routes through Classic's installer, which hands the
        // asset to PackageInstaller — so on a module it would feed a flashable zip
        // to the package manager and fail with a parse error that looks like the
        // module is broken. Modules install from the button above, through the root
        // manager, and their version history is not fetched at all.
        val isModule = item.platform == Platform.Module
        val shown = (selectedRelease ?: releases.firstOrNull()).takeUnless { isModule }
        if (shown != null) {
            item(key = "release") {
                ReleaseCard(
                    release = shown,
                    autoPickUrl = autoPickUrl,
                    onInstallAsset = { asset -> onInstallAsset(shown, asset) },
                    onSaveAsset = onSaveAsset,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(22.dp))
            }
        }

        // Only when there is nothing to install: an app that resolved fine has no
        // reason to carry a warning, even if some earlier attempt failed.
        if (!isModule && shown == null && !loadingReleases && !releaseError.isNullOrBlank()) {
            item(key = "releaseError") {
                Text(
                    text = releaseError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(22.dp))
            }
        }

        // Version history. The whole point is being able to go *back* — a bad update
        // is the most common reason someone opens this screen at all.
        if (!isModule && (loadingReleases || releases.size > 1)) {
            item(key = "versionsHeader") {
                Row(
                    Modifier.padding(horizontal = 24.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = xs.allVersions,
                        style = VyxelTextStyles.RailHeader,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (loadingReleases) {
                        Text(
                            text = s.checkingRelease,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            // Keyed by position as well as tag: F-Droid publishes each ABI of one
            // version as its own build under the same name, and a duplicate key
            // takes the whole page down the moment the list scrolls into view.
            // The newest three, until the reader asks for the rest. A long history
            // pushed the links and everything else on the page out of reach.
            val visibleReleases = if (allVersions) releases else releases.take(COLLAPSED_VERSIONS)
            itemsIndexed(visibleReleases, key = { i, r -> "rel:$i:" + r.tag_name }) { index, release ->
                VersionRow(
                    release = release,
                    isLatest = index == 0,
                    isSelected = release.tag_name == shown?.tag_name,
                    onClick = { onSelectRelease(release) },
                    onInstall = {
                        // More than one file: ask which, rather than guess.
                        if (release.apkAssets().size > 1) choosingFrom = release
                        else onInstallRelease(release)
                    },
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 3.dp),
                )
            }
            if (releases.size > COLLAPSED_VERSIONS) {
                item(key = "versionsToggle") {
                    Text(
                        text = if (allVersions) com.vythera.vyxelapps.i18n.t("Show fewer versions")
                        else String.format(
                            com.vythera.vyxelapps.i18n.t("Show all %d versions"),
                            releases.size,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 24.dp, vertical = 6.dp)
                            .clip(VyxelShapeTokens.Pill)
                            .clickable { allVersions = !allVersions }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            item(key = "versionsTail") { Spacer(Modifier.height(22.dp)) }
        }

        if (item.platform == Platform.Android && alternatives.isNotEmpty() &&
            !item.packageName.isNullOrBlank()
        ) {
            item(key = "sources") {
                AvailableFromSection(
                    current = item,
                    alternatives = alternatives,
                    lockedSource = lockedSource,
                    onOpen = onOpenAlternative,
                    onLock = onLockSource,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Spacer(Modifier.height(22.dp))
            }
        }

        item(key = "links") {
            Column(
                Modifier.padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item.website?.let {
                    LinkRow(Sym.Language, xs.website, it) { onOpenUrl(it) }
                }
                item.sourceCodeUrl?.let {
                    LinkRow(Sym.Code, s.viewSourceCode, it) { onOpenUrl(it) }
                }
                item.donateUrl?.let {
                    LinkRow(Sym.Favorite, xs.donate, it) { onOpenUrl(it) }
                }
            }
        }
    }

    // Classic's own pinch-zoom gallery rather than a second implementation — it is a
    // Dialog, so it lays itself over the whole screen from here.
    choosingFrom?.let { release ->
        AssetChooserDialog(
            release = release,
            autoPickUrl = autoPickUrl.takeIf { release.tag_name == (selectedRelease ?: releases.firstOrNull())?.tag_name },
            onInstall = { asset -> onInstallAsset(release, asset) },
            onSave = onSaveAsset,
            onDismiss = { choosingFrom = null },
        )
    }

    shotFullscreen?.let { index ->
        com.vythera.vyxelapps.FullScreenImageViewer(
            urls = item.screenshots,
            initialIndex = index,
            onDismiss = { shotFullscreen = null },
        )
    }
}

/** One pane for both the visual chip and its touch target; avoids a second pill inside glass. */
@Composable
private fun DetailChip(label: String, selected: Boolean? = null, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = VyxelShapeTokens.Chip
    Box(
        Modifier.heightIn(min = 48.dp)
            .glassSurface(if (selected == true) scheme.primary.copy(alpha = .24f) else scheme.surfaceContainerHigh, shape)
            .then(if (com.vythera.vyxelapps.store.skinKeepsRim()) Modifier.border(1.dp, if (selected == true) scheme.primary else scheme.outlineVariant, shape) else Modifier)
            .then(if (selected != null) Modifier.selectable(selected, role = androidx.compose.ui.semantics.Role.Checkbox, onClick = onClick)
                else Modifier.clickable(onClick = onClick))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected == true) scheme.primary else scheme.onSurface) }
}

@Composable
private fun BackButton(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(42.dp)
            .glassSurface(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Sym.ArrowBack,
            contentDescription = com.vythera.vyxelapps.LocalStrings.current.back,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Heart toggle, filled once the app is in the shared favourites list. */
@Composable
private fun FavouriteButton(isFavourite: Boolean, onClick: () -> Unit) {
    val s = com.vythera.vyxelapps.LocalStrings.current
    Box(
        Modifier
            .size(42.dp)
            .glassSurface(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isFavourite) Sym.Favorite
            else Sym.FavoriteBorder,
            contentDescription = s.favourites,
            tint = if (isFavourite) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun DetailAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier,
    danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    com.vythera.vyxelapps.store.StoreTile(onClick, modifier.height(68.dp), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
            Icon(icon, null, Modifier.size(20.dp), tint = tint)
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (danger) tint else MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Version / size / updated / license, skipping whatever the source didn't provide. */
@Composable
private fun StatStrip(item: AppItem, modifier: Modifier = Modifier) {
    val s = com.vythera.vyxelapps.LocalStrings.current
    val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current
    val stats = buildList {
        item.version?.takeIf { it.isNotBlank() }?.let { add(s.version to it) }
        if(item.stars>0) add(s.stars to formatCount(item.stars.toLong()))
        if(item.forks>0) add("Forks" to formatCount(item.forks.toLong()))
        formatSize(item.sizeBytes).takeIf { it.isNotBlank() }?.let { add(xs.statSize to it) }
        formatRelativeTime(item.updatedAt).takeIf { it.isNotBlank() }
            ?.let { add(xs.statUpdated to it) }
        item.license?.takeIf { it.isNotBlank() }?.let { add(xs.statLicense to it) }
        item.minSdk.takeIf { it > 0 }?.let { add(xs.statMinAndroid to "API $it") }
    }
    if (stats.isEmpty()) return

    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(stats, key = { it.first }) { (label, value) ->
            Column(
                Modifier
                    .glassSurface(
                        MaterialTheme.colorScheme.surfaceContainer,
                        VyxelShapeTokens.Card,
                    )
                    .then(if (com.vythera.vyxelapps.store.skinKeepsRim()) Modifier.border(1.dp,MaterialTheme.colorScheme.outlineVariant,VyxelShapeTokens.Card) else Modifier)
                    .width(112.dp).padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * The facts a store page is expected to carry — package id, developer, categories,
 * popularity — which the header alone has no room for.
 *
 * Rows for fields the source did not provide are skipped rather than shown empty; a
 * catalogue entry with half the metadata missing looks broken when rendered as blanks.
 */
@Composable
private fun AppFactsCard(item: AppItem, modifier: Modifier = Modifier) {
    val s = com.vythera.vyxelapps.LocalStrings.current
    val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current

    val facts = buildList {
        // The CDN addresses GitHub entries by their numeric repo id and stores it in
        // this field, so it is a lookup key rather than a package name. Printing
        // "Package 111583593" was just leaking an internal id at the user.
        item.packageName
            ?.takeIf { it.isNotBlank() && it.toLongOrNull() == null }
            ?.let { add(xs.factPackage to it) }
        item.author?.takeIf { it.isNotBlank() }?.let { add(xs.factDeveloper to it) }
        if (!item.isDeviceOnly) add(xs.factSource to item.source.displayName)
        item.categories.takeIf { it.isNotEmpty() }
            ?.let { add(s.topics to it.joinToString(", ")) }
        item.stars.takeIf { it > 0 }?.let { add(s.stars to formatCount(it.toLong())) }
        item.installs.takeIf { it > 0 }?.let { add(xs.factInstalls to formatCount(it)) }
        item.license?.takeIf { it.isNotBlank() }?.let { add(xs.statLicense to it) }
        item.minSdk.takeIf { it > 0 }?.let { add(xs.statMinAndroid to "API $it") }
        item.antiFeatures.takeIf { it.isNotEmpty() }
            ?.let { add(xs.factFlags to it.size.toString()) }
    }
    if (facts.isEmpty()) return

    Column(
        modifier
            .fillMaxWidth()
            .glassSurface(MaterialTheme.colorScheme.surfaceContainerLow, VyxelShapeTokens.Card)
            .padding(18.dp),
    ) {
        Text(
            text = xs.factsHeader,
            style = VyxelTextStyles.Overline,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(12.dp))
        facts.forEachIndexed { index, (label, value) ->
            if (index > 0) Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(120.dp),
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Vyxel score — how well-maintained the project looks.
 *
 * Same numbers Classic shows, from the same `calculateTrustScore`: popularity,
 * recency of the last update, fork count and how many releases have shipped. The bar
 * is the fastest read; the four stats underneath are what it is made of, because a
 * bare number with no working out invites distrust of the number itself.
 */
@Composable
private fun TrustCard(
    score: com.vythera.vyxelapps.TrustScore,
    modifier: Modifier = Modifier,
) {
    val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current
    val s = com.vythera.vyxelapps.LocalStrings.current
    val tint = when {
        score.score >= 85 -> Color(0xFF3DDC84)
        score.score >= 65 -> MaterialTheme.colorScheme.primary
        score.score >= 45 -> Color(0xFFFFC107)
        else -> MaterialTheme.colorScheme.error
    }

    Column(
        modifier
            .fillMaxWidth()
            .glassSurface(MaterialTheme.colorScheme.surfaceContainerLow, VyxelShapeTokens.Card)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = s.trustScoreTitle.uppercase(),
                style = VyxelTextStyles.Overline,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${score.score}",
                style = MaterialTheme.typography.headlineSmall,
                color = tint,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            // Classic's own translated band labels rather than TrustScore.label,
            // which is a hardcoded English string on the model.
            text = when {
                score.score >= 85 -> s.trustHighlyTrusted
                score.score >= 65 -> s.trustTrusted
                score.score >= 45 -> s.trustModerate
                else -> s.trustLow
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(VyxelShapeTokens.Pill)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth((score.score / 100f).coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(VyxelShapeTokens.Pill)
                    .background(tint),
            )
        }
        Spacer(Modifier.height(14.dp))
        val facts = listOf(
            s.stars to formatCount(score.stars.toLong()),
            s.forks to formatCount(score.forks.toLong()),
            s.releaseHistory to score.releaseCount.toString(),
            xs.statUpdated to
                if (score.daysSinceUpdate >= 999) "—" else "${score.daysSinceUpdate}d",
        )
        facts.forEachIndexed { index, (label, value) ->
            if (index > 0) Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(120.dp),
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** How many versions the history shows before "Show all". */
private const val COLLAPSED_VERSIONS = 3

/** Tag, publication date and downloadable assets for one release. */
@Composable
private fun ReleaseCard(
    release: com.vythera.vyxelapps.Release,
    autoPickUrl: String?,
    onInstallAsset: (com.vythera.vyxelapps.ReleaseAsset) -> Unit,
    onSaveAsset: (com.vythera.vyxelapps.ReleaseAsset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current
    val apks = release.apkAssets()

    Column(
        modifier
            .fillMaxWidth()
            .glassSurface(MaterialTheme.colorScheme.surfaceContainerLow, VyxelShapeTokens.Card)
            .padding(18.dp),
    ) {
        Text(
            text = xs.releaseHeader,
            style = VyxelTextStyles.Overline,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = release.tag_name.ifBlank { release.name.orEmpty() },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (release.prerelease) {
                Text(
                    text = xs.prerelease,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier
                        .clip(VyxelShapeTokens.Chip)
                        .background(MaterialTheme.colorScheme.tertiaryContainer)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        release.published_at?.takeIf { it.isNotBlank() }?.let { published ->
            Spacer(Modifier.height(3.dp))
            Text(
                text = formatRelativeTime(published.isoToEpochMillis()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (apks.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            if (apks.size > 1) {
                Text(
                    text = com.vythera.vyxelapps.i18n.t("Pick a file to install, or let the button above choose."),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
            }
            apks.forEach { asset ->
                AssetRow(
                    asset = asset,
                    isAutoPick = apks.size > 1 && asset.browser_download_url == autoPickUrl,
                    onInstall = { onInstallAsset(asset) },
                    onSave = { onSaveAsset(asset) },
                )
            }
        }
    }
}

/**
 * One row of the version list, with its own install action.
 *
 * Installing an older build is a downgrade: Android refuses it unless the current
 * install is removed first, so the label says so rather than failing silently at the
 * package installer.
 */
@Composable
private fun VersionRow(
    release: com.vythera.vyxelapps.Release,
    isLatest: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onInstall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = com.vythera.vyxelapps.LocalStrings.current
    val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current

    Row(
        modifier
            .fillMaxWidth()
            .glassSurface(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow,
                VyxelShapeTokens.Card,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = release.tag_name.ifBlank { release.name.orEmpty() },
                style = MaterialTheme.typography.titleSmall,
                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                if (isLatest) add(xs.latestLabel)
                if (release.prerelease) add(xs.prerelease)
                release.published_at?.takeIf { it.isNotBlank() }
                    ?.let { add(formatRelativeTime(it.isoToEpochMillis())) }
            }.joinToString("  ·  ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = if (isLatest) s.install else xs.installThisVersion,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(VyxelShapeTokens.Pill)
                .clickable(onClick = onInstall)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun InstallCommandCard(
    command: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .glassSurface(MaterialTheme.colorScheme.surfaceContainerHigh, VyxelShapeTokens.Card)
            .padding(16.dp),
    ) {
        val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current
        Text(
            text = xs.installOnDesktop,
            style = VyxelTextStyles.Overline,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = command,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(onClick = onCopy),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Sym.ContentCopy,
                    contentDescription = xs.copyCommand,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun LinkRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    url: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .glassSurface(MaterialTheme.colorScheme.surfaceContainerLow, VyxelShapeTokens.Card)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** F-Droid anti-feature codes are terse; expand the common ones. */
@Composable
private fun String.humanizeAntiFeature(): String {
    val xs = com.vythera.vyxelapps.expressive.ui.LocalExpressiveStrings.current
    return when (this) {
        "Ads" -> xs.antiAdsDesc
        "Tracking" -> xs.antiTrackingDesc
        "NonFreeNet" -> xs.antiNonFreeNet
        "NonFreeAdd" -> xs.antiNonFreeAdd
        "NonFreeDep" -> xs.antiNonFreeDep
        "NonFreeAssets" -> xs.antiNonFreeAssets
        "UpstreamNonFree" -> xs.antiUpstreamNonFree
        "KnownVuln" -> xs.antiKnownVuln
        "NoSourceSince" -> xs.antiNoSourceSince
        // The code F-Droid publishes is unchanged upstream; only the wording is ours.
        "ApplicationDebuggable" -> xs.antiDebuggable
        else -> this
    }
}
