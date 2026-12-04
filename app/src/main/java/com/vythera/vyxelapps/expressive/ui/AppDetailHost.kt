package com.vythera.vyxelapps.expressive.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vythera.vyxelapps.AppViewModel
import com.vythera.vyxelapps.expressive.data.matches
import com.vythera.vyxelapps.expressive.data.forTracking
import com.vythera.vyxelapps.expressive.data.model.isDeviceOnly
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.Platform
import com.vythera.vyxelapps.expressive.data.toGitHubRepo
import com.vythera.vyxelapps.expressive.install.DownloadState
import com.vythera.vyxelapps.expressive.ui.screens.DetailScreen

/**
 * One app's page, for whichever shell is drawing.
 *
 * This exists because there is exactly one detail page in this app and there must
 * only ever be one implementation of it. Everything on it — the release history, the
 * ABI-aware APK picker, the README screenshots, the long-form description, the
 * translation, the trust score, favourites, hiding, uninstalling — is assembled from
 * two view models in a particular order, and a second copy of that assembly is not a
 * second design, it is a second set of bugs. The Classic shell reached this
 * conclusion the hard way: its own hand-written page had no screenshots, no README,
 * no version list and no translate button, because reproducing them meant
 * reproducing all of this.
 *
 * The page itself takes its colours from `MaterialTheme`, so it looks like whichever
 * shell hosts it without knowing which one that is.
 */
@Composable
fun VyxelAppDetail(
    item: AppItem,
    viewModel: StoreViewModel,
    appViewModel: AppViewModel,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    /** Art behind the header. Passed straight through; see [DetailScreen]. */
    headerBackdrop: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = null,
) {
    val context = LocalContext.current
    val classicState = appViewModel.state
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloads.states.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val alternatives by viewModel.alternatives.collectAsStateWithLifecycle()
    val subscriptions by viewModel.feed.subscriptions.collectAsStateWithLifecycle()

    // Drive Classic's release engine for this app: it owns the version history, the
    // ABI-aware APK picker and the installer, so this converts back rather than
    // growing a second copy of all three.
    val classicRepo = remember(item.id) { item.toGitHubRepo() }
    val isModuleItem = item.platform == Platform.Module
    val classicLookups = !item.isDeviceOnly && item.customCatalogUrl == null

    LaunchedEffect(classicRepo.id, isModuleItem, classicLookups) {
        // Classic's release lookup is for APKs. A module's artefact is a flashable
        // zip resolved by its own source, so asking here spends a request to populate
        // a version list the module page does not show — and hands an ABI-aware *APK*
        // picker a chance to substitute an asset below.
        if (!isModuleItem && classicLookups) appViewModel.fetchRelease(classicRepo, force=item.id.startsWith("update:") || item.id.startsWith("scan:"))
        // Repo hosts publish no screenshot metadata, so Classic digs them out of the
        // project README. Without this, GitHub, GitLab and Codeberg apps show none.
        if (classicLookups) appViewModel.fetchScreenshots(classicRepo)
        // Classic records a visit whenever an app is opened; without it the shared
        // "recently viewed" list stays empty for anyone browsing in this shell.
        // After the page has flown in: the visit replaces the whole app state and
        // writes history to disk, which mid-flight stalled the opening animation.
        kotlinx.coroutines.delay(450)
        appViewModel.addToHistory(classicRepo)
    }

    val classicInstall = if (classicLookups) appViewModel.installStates[classicRepo.id] else null

    /**
     * The item, topped up from Classic's release lookup.
     *
     * The per-source APK lookup hits the live API for repo hosts and quietly fails on
     * a rate limit or a release whose assets it cannot read — leaving `downloadUrl`
     * null and the button stuck on "No APK" while the version list below it lists
     * real releases. Classic's resolver reads the CDN's static release cache and
     * picks an ABI-aware asset, so when it has an answer and the source does not, use
     * it. Filling the field rather than special-casing the button keeps one download
     * and progress pipeline in charge.
     */
    val effectiveItem = remember(item, classicInstall?.apkAsset, classicInstall?.release, isModuleItem) {
        val asset = classicInstall?.apkAsset
        // Never for a module: that picker chooses an APK for the device's ABI, and
        // swapping one in for a module's zip would flash the wrong artefact entirely.
        if (!isModuleItem && classicLookups && asset != null &&
            asset.browser_download_url.isNotBlank()
        ) {
            item.copy(
                downloadUrl = asset.browser_download_url,
                version = classicInstall.release?.tag_name ?: item.version,
                versionCode = 0L,
                sizeBytes = asset.size.takeIf { it > 0 } ?: item.sizeBytes,
                needsReleaseLookup = false,
            )
        } else item
    }

    val readmeShots =
        if (classicLookups) classicState.screenshots[classicRepo.id].orEmpty() else emptyList()

    /**
     * The long-form description, when Classic resolved a better one.
     *
     * A card reached through the search tab carries whatever the search response
     * held — for an Aptoide app that is the single signer line, which rendered
     * "Signed by Instagram Inc" as the entire write-up. The real body is parked in
     * `readmes`, keyed by the same repo id the screenshots use. Longer wins rather
     * than "non-empty wins", so a source that already supplied a full description is
     * never overwritten by a shorter README blurb.
     */
    val classicAbout = if (classicLookups) classicState.readmes[classicRepo.id].orEmpty() else ""

    val trackedEntry = classicState.settings.trackedApps.firstOrNull { it.matches(effectiveItem) }
    val trackingCandidate = remember(effectiveItem) { effectiveItem.forTracking() }
    DetailScreen(
        item = effectiveItem.let { base ->
            val withShots =
                if (readmeShots.isNotEmpty() && base.screenshots.isEmpty()) {
                    base.copy(screenshots = readmeShots)
                } else base
            if (classicAbout.length > withShots.description.length) {
                withShots.copy(description = classicAbout)
            } else withShots
        },
        resolving = detail.resolving,
        installAction = viewModel.installAction(effectiveItem),
        downloadState = downloadStates[item.id] ?: DownloadState.Idle,
        onBack = onBack,
        onInstall = { viewModel.install(effectiveItem) },
        onOpen = { viewModel.open(effectiveItem) },
        onOpenPlayStore = detail.playStorePackage
            ?.takeIf { detail.item?.id == item.id && effectiveItem.downloadUrl.isNullOrBlank() }
            ?.let { pkg -> { context.openInPlayStore(pkg) } },
        onCancel = { viewModel.cancelDownload(item) },
        onOpenUrl = { url -> context.openUrl(url) },
        onCopy = { text -> context.copyToClipboard(text) },
        contentPadding = contentPadding,
        translatedDescription = detail.translatedDescription,
        translatedChangelog = detail.translatedChangelog,
        translating = detail.translating,
        // The target language lives in Classic's settings, the single source of truth
        // both shells read.
        onTranslate = { viewModel.translateDetailDescription(classicState.settings.language) },
        onUndoTranslate = viewModel::clearTranslation,
        releases = classicInstall?.releases.orEmpty(),
        selectedRelease = classicInstall?.release,
        loadingReleases = classicInstall?.isLoadingRelease == true,
        // Only a repository has releases to be missing. Store listings run the same
        // lookup for their APK and showed its "No releases found." as an error.
        releaseError = classicInstall?.error?.takeIf { item.source.isRepoHost },
        onSelectRelease = { release -> appViewModel.selectRelease(classicRepo.id, release) },
        autoPickUrl = classicInstall?.apkAsset?.browser_download_url,
        onInstallAsset = { release, asset ->
            appViewModel.selectRelease(classicRepo.id, release)
            viewModel.install(item.copy(downloadUrl = asset.browser_download_url, sizeBytes = asset.size,
                version = release.tag_name, versionCode = 0L, needsReleaseLookup = false))
        },
        onSaveAsset = { asset -> appViewModel.downloadOnly(classicRepo, asset) },
        alternatives = alternatives,
        lockedSource = effectiveItem.packageName?.let { settings.sourceLocks[it] },
        onOpenAlternative = viewModel::select,
        onLockSource = { source ->
            effectiveItem.packageName?.takeIf { it.isNotBlank() }
                ?.let { viewModel.setSourceLock(it, source) }
        },
        trackable = trackingCandidate != null,
        tracked = trackedEntry != null,
        onToggleTrack = {
            if (trackedEntry != null) appViewModel.removeTrackedApp(trackedEntry.id)
            else trackingCandidate?.let { appViewModel.addTrackedApp(it);viewModel.refreshFeed(true) }
        },
        updateOptions = { com.vythera.vyxelapps.store.UpdateOptionsMenu(effectiveItem,viewModel) },
        following = subscriptions.any { it.id == item.id },
        onToggleFollow = { viewModel.toggleSubscription(effectiveItem) },
        onInstallRelease = { release ->
            // Route through Classic so its ABI-aware APK picker, Shizuku path and
            // install history all still apply. selectRelease updates the map
            // synchronously, so the chosen asset is readable on the next line.
            appViewModel.selectRelease(classicRepo.id, release)
            appViewModel.installStates[classicRepo.id]?.apkAsset
                ?.let { asset -> viewModel.install(item.copy(downloadUrl = asset.browser_download_url,
                    sizeBytes = asset.size, version = release.tag_name, versionCode = 0L, needsReleaseLookup = false)) }
        },
        // Favourites are Classic's list, keyed by the same repo id, so a heart tapped
        // here shows up in the library on either shell.
        isFavourite = classicState.favourites.any { it.id == classicRepo.id },
        onToggleFavourite = { appViewModel.toggleFavourite(classicRepo) },
        trustScore = classicInstall?.trustScore,
        onUninstall = { viewModel.uninstall(effectiveItem) },
        onDownloadZip = { viewModel.downloadModuleZip(effectiveItem) },
        onDownloadApk = { viewModel.saveApk(effectiveItem) },
        unavailableHint = detail.resolutionError ?: if (
            effectiveItem.source != com.vythera.vyxelapps.expressive.data.model.SourceId.TapTap &&
            effectiveItem.source.linkOnly && effectiveItem.downloadUrl == null
        ) {
            String.format(
                com.vythera.vyxelapps.i18n.t(
                    "%s only hands out files from its own website, and no other store you have on carries this app. Open its page from the Website link below."
                ),
                effectiveItem.source.displayName,
            )
        } else if (
            effectiveItem.source == com.vythera.vyxelapps.expressive.data.model.SourceId.TapTap &&
            effectiveItem.downloadUrl == null
        ) {
            val on = settings.enabledSources
            val stores = com.vythera.vyxelapps.expressive.data.model.SourceId.Aptoide in on
            if (!stores) {
                com.vythera.vyxelapps.i18n.t(
                    "TapTap only hands out files through its own app. Turn on Aptoide in Sources to install games found here."
                )
            } else {
                com.vythera.vyxelapps.i18n.t(
                    "TapTap only hands out files through its own app. Aptoide has no verified build of this game."
                )
            }
        } else null,
        onInstallModule = { viewModel.installModule(effectiveItem) },
        isHidden = effectiveItem.packageName in settings.hiddenPackages,
        onToggleHidden = {
            viewModel.setHidden(
                effectiveItem,
                effectiveItem.packageName !in settings.hiddenPackages,
            )
        },
        headerBackdrop = headerBackdrop,
    )
}
