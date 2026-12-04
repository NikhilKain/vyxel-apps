package com.vythera.vyxelapps.expressive.data

import com.vythera.vyxelapps.AppSource
import com.vythera.vyxelapps.GitHubRepo
import com.vythera.vyxelapps.InstallHistoryEntry
import com.vythera.vyxelapps.RepoOwner
import com.vythera.vyxelapps.iconUrlOrNull
import com.vythera.vyxelapps.UpdateInfo
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.source.epochMillisToIso
import com.vythera.vyxelapps.expressive.data.source.isoToEpochMillis
import com.vythera.vyxelapps.updater.AppScanResult
import com.vythera.vyxelapps.updater.UpdaterSource

/**
 * Adapters between the Classic data model and the Expressive one.
 *
 * These exist so the two shells can be one app rather than two. Classic owns the
 * catalog, search and update engines (`AppViewModel`); Expressive renders the same
 * state through its own components. Previously each shell had its own repository and
 * its own scan logic, which is why they behaved like separate apps — different
 * results, different update lists, and two sets of network traffic.
 */

/** Classic's source enum -> Expressive's. */
fun AppSource?.toSourceId(): SourceId = when (this) {
    AppSource.FDROID -> SourceId.FDroid
    AppSource.IZZY -> SourceId.IzzyOnDroid
    AppSource.GITLAB -> SourceId.GitLab
    AppSource.CODEBERG -> SourceId.Codeberg
    AppSource.FLATHUB -> SourceId.Flathub
    AppSource.WINGET -> SourceId.WinGet
    AppSource.APTOIDE -> SourceId.Aptoide
    // Classic collapses the four module repositories into one source value; the
    // Alt Repo is the safest landing spot because it is the one whose entries
    // carry a real zip url without a further lookup.
    AppSource.MODULE -> SourceId.MagiskAlt
    else -> SourceId.GitHub
}

/**
 * Renders a Classic catalog entry through Expressive's components.
 *
 * `packageId` is preferred over `full_name` for the package name because for
 * IzzyOnDroid entries `full_name` is `owner/repo`, not an Android package id.
 */
fun GitHubRepo.toAppItem(): AppItem {
    val mappedSource = source.toSourceId()
    val pkg = packageId.takeIf { it.isNotBlank() }
    return AppItem(
        id = "${mappedSource.name}:${pkg ?: full_name.ifBlank { name }}",
        source = mappedSource,
        name = name,
        summary = description.orEmpty().take(240),
        description = description.orEmpty(),
        iconUrl = iconUrlOrNull,
        packageName = pkg,
        version = cdnVersion.takeIf { it.isNotBlank() },
        author = owner.login.takeIf { it.isNotBlank() },
        categories = listOfNotNull(language?.takeIf { it.isNotBlank() }),
        stars = stargazers_count,
        // Forks and the last-update date are two of the five inputs to the Vyxel
        // Trust Score. Dropping them here meant a round trip through this bridge
        // silently zeroed them, and the same app scored up to 45 points lower in
        // Expressive than in Classic — an unknown value being scored as a bad one.
        forks = forks_count,
        updatedAt = updated_at.isoToEpochMillis(),
        downloadUrl = apkUrl.takeIf { it.isNotBlank() },
        website = html_url.takeIf { it.isNotBlank() },
        sourceCodeUrl = sourceCodeUrl.takeIf { it.isNotBlank() } ?: html_url,
        sizeBytes = apkSize,
        // A repo with no APK resolved yet still needs its release looked up.
        needsReleaseLookup = apkUrl.isBlank() && mappedSource.isRepoHost,
    )
}

/**
 * Renders one multi-source scan hit as an Expressive card.
 *
 * The scan engine reports where the update came from as its own [UpdaterSource], and
 * the download is a [ScanLink] rather than a plain URL, so the actual fetch stays
 * with Classic's `downloadFromScanResult`.
 */
fun AppScanResult.toAppItem(): AppItem = AppItem(
    id = "scan:$packageName:$newVersion",
    source = scanSourceToSourceId(source),
    // The file the scan already found. Without it the app page had nothing to install
    // and asked the source to look the app up again, which for a Play-only app found
    // on APKPure, or a tracked repo, has no answer — so the page read "No APK" for
    // exactly the update the row next to it was offering.
    downloadUrl = when (val found = link) {
        is com.vythera.vyxelapps.updater.ScanLink.Url -> found.link.takeIf { it.isNotBlank() }
        is com.vythera.vyxelapps.updater.ScanLink.Xapk -> found.link.takeIf { it.isNotBlank() }
        else -> null
    },
    sizeBytes = (link as? com.vythera.vyxelapps.updater.ScanLink.Url)?.size ?: 0L,
    // A tracked repo's hit names its repository; the release list and README on the
    // page are looked up from this, and without it they went to a repo named after
    // the app's label under no owner at all.
    sourceCodeUrl = repoFullName.takeIf { it.contains('/') }?.let { "https://github.com/$it" },
    name = appName.ifBlank { packageName },
    // An entry the scan found but that is already current has no "→ newer" to show,
    // so it reads as the installed version alone, the way Classic renders it.
    // Isolated left-to-right: in Arabic the two version numbers otherwise swap
    // places around the arrow, so an update read as a downgrade.
    summary = if (hasUpdate) "\u2066$currentVersion  →  $newVersion\u2069"
    else "$currentVersion  ·  ${source.name}",
    description = whatsNew,
    iconUrl = iconUrl.takeIf { it.isNotBlank() },
    packageName = packageName,
    version = newVersion,
    changelog = whatsNew.takeIf { it.isNotBlank() },
)

/** Expressive's source enum -> Classic's. */
fun SourceId.toAppSource(): AppSource = when (this) {
    SourceId.FDroid -> AppSource.FDROID
    // Same index format as F-Droid. Classic asks f-droid.org for the version list,
    // finds nothing for a developer-only package and falls back to the index APK.
    SourceId.Repos -> AppSource.FDROID
    SourceId.IzzyOnDroid -> AppSource.IZZY
    SourceId.GitLab -> AppSource.GITLAB
    SourceId.Codeberg -> AppSource.CODEBERG
    SourceId.Flathub -> AppSource.FLATHUB
    SourceId.WinGet -> AppSource.WINGET
    SourceId.Aptoide, SourceId.ApkPure -> AppSource.APTOIDE
    SourceId.TapTap -> AppSource.APTOIDE
    SourceId.MagiskAlt, SourceId.Googlers,
    SourceId.XposedRepo, SourceId.MagiskLegacy -> AppSource.MODULE
    else -> AppSource.GITHUB
}

/**
 * Turns an Expressive card back into the repo shape Classic's engines expect.
 *
 * Release history, version selection and installation all live on `AppViewModel`,
 * keyed by [GitHubRepo]. Rather than grow a second release fetcher for Expressive —
 * with its own bugs and its own idea of which APK to pick — the detail screen converts
 * back and drives the engine Classic already uses.
 *
 * The id is derived from the item id with the same per-source offsets
 * `AppEntry.toGitHubRepo` applies, so the two shells land on the same
 * `installStates` entry for the same app and a release list fetched by one is
 * immediately available to the other.
 */
fun AppItem.toGitHubRepo(): GitHubRepo {
    val classicSource = source.toAppSource()
    val key = sourceCodeUrl?.takeIf { source.isRepoHost && it.isNotBlank() }?.trimEnd('/')
        ?: packageName?.takeIf { it.isNotBlank() }
        ?: id.substringAfter(':', "").ifBlank { name }

    /**
     * GitHub's own numeric repo id, when the catalog entry carries one.
     *
     * The CDN index has no Android package name for GitHub repos, so it puts the
     * numeric GitHub id in that field instead. Classic keys `installStates` and its
     * whole release cache by exactly that number, because it is what the GitHub API
     * returns as `id`. Expressive was hashing it into a synthetic key like every
     * other source — so the two shells sat on different entries for the same app,
     * `fetchRelease` resolved into a slot Expressive never read, and a GitHub app
     * could show "No APK" here while Classic had its release the whole time.
     *
     * Reusing the number verbatim is what puts both shells on Classic's resolver.
     */
    val githubRepoId = packageName
        ?.takeIf { classicSource == AppSource.GITHUB }
        ?.toLongOrNull()
        ?.takeIf { it > 0 }
    val offset = when (source) {
        SourceId.GitLab -> 9_000_000_000L
        SourceId.Codeberg -> 8_000_000_000L
        SourceId.FDroid -> 7_000_000_000L
        SourceId.Flathub -> 6_000_000_000L
        SourceId.WinGet -> 5_000_000_000L
        SourceId.IzzyOnDroid -> 4_000_000_000L
        // Own bands so a synthesised id can never land on a real GitHub repo id,
        // which is the one source whose ids are used verbatim.
        SourceId.Aptoide, SourceId.ApkPure -> 3_000_000_000L
        SourceId.MagiskAlt, SourceId.Googlers,
        SourceId.XposedRepo, SourceId.MagiskLegacy -> 2_000_000_000L
        SourceId.Aurora -> 1_500_000_000L
        SourceId.Repos -> 1_100_000_000L
        SourceId.TapTap -> 1_000_000_000L
        else -> 0L
    }
    val sourceKey = when (source) {
        SourceId.FDroid -> "fdroid"
        SourceId.IzzyOnDroid -> "izzy"
        SourceId.GitLab -> "gitlab"
        SourceId.Codeberg -> "codeberg"
        SourceId.Flathub -> "flathub"
        SourceId.WinGet -> "winget"
        SourceId.Aptoide -> "aptoide"
        SourceId.ApkPure -> "apkpure"
        SourceId.Aurora -> "aurora"
        SourceId.Repos -> "repos"
        SourceId.TapTap -> "taptap"
        SourceId.MagiskAlt -> "magiskalt"
        SourceId.Googlers -> "googlers"
        SourceId.XposedRepo -> "xposed"
        SourceId.MagiskLegacy -> "magisklegacy"
        else -> "github"
    }
    /**
     * "owner" and "repo" as the host itself spells them, taken from the source URL.
     *
     * Classic's release lookup calls `getReleases(repo.owner.login, repo.name)` and
     * builds its CDN cache path the same way — it works because its own GitHubRepo
     * came from the API with a real owner. Expressive synthesises the object from a
     * catalog entry, and CDN entries for repo hosts carry no author, so `owner.login`
     * was empty and every lookup went out as `getReleases("", "rustdesk")` — a
     * guaranteed 404, which is why GitHub apps sat on "No APK" no matter how many
     * releases they published. The display name is no substitute either: it is the
     * catalog's label, which is often title-cased or renamed.
     */
    val urlParts = sourceCodeUrl?.let { runCatching { java.net.URI(it).path }.getOrNull() }
        ?.trim('/')?.removeSuffix(".git")?.split('/')
        ?.takeIf { parts -> parts.size >= 2 && parts.all { it.isNotBlank() } }
    val repoOwner = urlParts?.dropLast(1)?.joinToString("/") ?: author.orEmpty()
    val repoSlug = urlParts?.last() ?: name
    val identityKey = if (customCatalogUrl != null) id else key

    return GitHubRepo(
        id = githubRepoId ?: (kotlin.math.abs("$sourceKey:$identityKey".hashCode()).toLong() + offset),
        // The host's own repo name, not the catalog's display label.
        name = if (source.isRepoHost) repoSlug else name,
        // GitHub/GitLab/Codeberg release lookups are keyed by "owner/repo", which for
        // these entries is carried in the source URL rather than the package name.
        full_name = when (source) {
            SourceId.FDroid, SourceId.IzzyOnDroid, SourceId.Repos -> key
            else -> urlParts?.joinToString("/") ?: key
        },
        description = description.ifBlank { summary }.takeIf { it.isNotBlank() },
        stargazers_count = stars,
        // Both feed the trust score, which is computed from this object. See the note
        // on the reverse mapping: without them Expressive scores every repo as having
        // no forks and no update in living memory.
        forks_count = forks,
        updated_at = epochMillisToIso(updatedAt),
        html_url = website ?: sourceCodeUrl.orEmpty(),
        owner = RepoOwner(login = repoOwner, avatar_url = iconUrl.orEmpty()),
        source = classicSource,
        apkUrl = downloadUrl.orEmpty(),
        cdnVersion = version.orEmpty(),
        sourceCodeUrl = sourceCodeUrl.orEmpty(),
        // A numeric GitHub id is not a package name — passing it through made the
        // detail page print "Package 111583593" and made every installed-app match
        // fail, since no package is ever called that.
        packageId = if (githubRepoId != null) "" else packageName.orEmpty(),
        // Aptoide, the CDN and the module repos all report a size in their search
        // response. Classic has no release asset to read one from for these, so
        // without this the detail page prints "0 B".
        apkSize = sizeBytes,
        // The first category, which for a module is its family — Magisk, Zygisk,
        // LSPosed or KernelSU. `language` is the only free-text field on GitHubRepo
        // that nothing else needs, and Classic's module screen filters on it.
        language = categories.firstOrNull(),
    )
}

/**
 * One row of the "from all sources" scan list, carrying whether the entry is actually
 * out of date.
 *
 * A scan reports on *every* installed app it can match, and most of them are current
 * — `hasUpdate` is false far more often than not. [AppItem] has no field for that, so
 * dropping to it alone loses the distinction. Expressive used to render only
 * `hasUpdate` entries, which meant a scan that matched three apps and found all three
 * current displayed nothing at all and looked like a dead button.
 */
data class ScanRow(val item: AppItem, val hasUpdate: Boolean)

fun AppScanResult.toScanRow(): ScanRow = ScanRow(toAppItem(), hasUpdate)

/**
 * Renders a tracked-release update as an Expressive card.
 *
 * [UpdateInfo] carries no package name — it is keyed by repo — so the repo name is
 * used as the identity and the install is routed back through Classic.
 */
fun UpdateInfo.toAppItem(history: List<InstallHistoryEntry> = emptyList()): AppItem {
    // The install record this update was computed from. It knows what UpdateInfo
    // does not: the owner, the package and the store it came from. Without it the
    // page was pointed at "github.com/<repo>" with no owner, found no release and
    // showed "No APK" for an app with an update waiting.
    val entry = history.filter { it.repoId == repoId }.maxByOrNull { it.installedAt }
    if (entry != null && com.vythera.vyxelapps.isRemovedSource(entry.source)) {
        return entry.toAppItem()
    }
    val owner = ownerLogin?.takeIf { it.isNotBlank() } ?: entry?.ownerLogin?.takeIf { it.isNotBlank() }
    val slug = repoName.substringAfterLast('/')
    val fullName = when {
        repoName.contains('/') -> repoName
        owner != null -> "$owner/$slug"
        else -> null
    }
    val source = sourceName?.let { runCatching { SourceId.valueOf(it) }.getOrNull() }
        ?: installSourceToSourceId(entry?.source)
    val host = when (source) {
        SourceId.GitLab -> "https://gitlab.com/"
        SourceId.Codeberg -> "https://codeberg.org/"
        else -> "https://github.com/"
    }
    return AppItem(
        id = "update:$repoId:$latestTag",
        source = source,
        name = slug,
        summary = "\u2066$currentTag  →  $latestTag\u2069",
        description = changelog,
        iconUrl = entry?.iconUrl?.takeIf { it.isNotBlank() },
        packageName = packageName?.takeIf { it.isNotBlank() } ?: entry?.packageName?.takeIf { it.isNotBlank() },
        version = latestTag,
        changelog = changelog.takeIf { it.isNotBlank() },
        sourceCodeUrl = fullName?.takeIf { source.isRepoHost }?.let { host + it },
        author = owner,
        needsReleaseLookup = source.isRepoHost,
    )
}

/**
 * Renders an app the user installed through Vyxel as an Expressive card.
 *
 * Classic's "Installed" list is its install history, which Expressive had no view of
 * at all — the two shells showed different things for the same device.
 */
fun InstallHistoryEntry.toAppItem(): AppItem {
    if (com.vythera.vyxelapps.isRemovedSource(source)) {
        return AppItem(
            id = "installed:" + packageName.ifBlank { repoName },
            source = SourceId.GitHub, // Device-only sentinel: no source URL or download.
            name = repoName.substringAfterLast('/'),
            packageName = packageName.takeIf { it.isNotBlank() },
            version = tagName,
            updatedAt = installedAt,
        )
    }
    return AppItem(
        id = "installed:${packageName.ifBlank { repoName }}",
        source = installSourceToSourceId(source),
        name = repoName.substringAfterLast('/'),
        // Show the package identity, not the repository owner's username.
        summary = packageName.ifBlank { ownerLogin },
        iconUrl = iconUrl?.takeIf { it.isNotBlank() },
        packageName = packageName.takeIf { it.isNotBlank() },
        version = tagName.removePrefix("v").takeIf { it.isNotBlank() },
        updatedAt = installedAt,
        author = ownerLogin.takeIf { it.isNotBlank() },
        sourceCodeUrl = if (ownerLogin.isNotBlank() && installSourceToSourceId(source).isRepoHost) {
            val host = when (installSourceToSourceId(source)) {
                SourceId.GitLab -> "gitlab.com"
                SourceId.Codeberg -> "codeberg.org"
                else -> "github.com"
            }
            "https://$host/$ownerLogin/${repoName.substringAfterLast('/')}"
        } else null,
        needsReleaseLookup = installSourceToSourceId(source).isRepoHost,
    )
}

/** Install history stores the source as a lowercase string, not the enum. */
private fun installSourceToSourceId(raw: String?): SourceId =
    when (raw?.lowercase()?.replace("-", "")) {
        "fdroid" -> SourceId.FDroid
        "izzy", "izzyondroid" -> SourceId.IzzyOnDroid
        "gitlab" -> SourceId.GitLab
        "codeberg" -> SourceId.Codeberg
        "flathub" -> SourceId.Flathub
        "winget" -> SourceId.WinGet
        // Classic collapses Aptoide and APKPure onto one enum value, so an app
        // installed from either records as "aptoide". Without these the installed
        // list badged every Play app "GitHub" — the same default that once
        // mislabelled the scan results.
        "aptoide" -> SourceId.Aptoide
        "apkpure" -> SourceId.ApkPure
        "aurora" -> SourceId.Aurora
        "module" -> SourceId.MagiskAlt
        else -> SourceId.GitHub
    }

/** Best-effort mapping of the updater's source label onto a catalog source. */
private fun scanSourceToSourceId(source: UpdaterSource): SourceId =
    when (source.name.lowercase().replace("-", "").replace("_", "")) {
        "fdroid", "fdroidupdatersource" -> SourceId.FDroid
        "izzy", "izzyupdatersource", "izzyondroid" -> SourceId.IzzyOnDroid
        "gitlab" -> SourceId.GitLab
        "codeberg" -> SourceId.Codeberg
        // The two general mirrors, which are where every Play-only app is found.
        //
        // Missing here, they fell through to the GitHub default and every Pinterest,
        // Reddit and Amazon Music update in the scan was badged as coming from
        // GitHub — naming the wrong provenance for exactly the entries whose
        // provenance the reader most wants to check.
        "aptoide" -> SourceId.Aptoide
        "apkpure" -> SourceId.ApkPure
        "custom repo" -> SourceId.Repos
        else -> SourceId.GitHub
    }

/**
 * A repo the user saved by hand, as an app page the store can open.
 *
 * Saved repos are a link and a name — nothing to browse — so the useful thing to do
 * with one is what the store does with any repo it found itself: open its page and
 * resolve the latest release there. That works for the three forges Vyxel reads
 * releases from; any other link returns null and is opened in the browser instead.
 */
fun com.vythera.vyxelapps.CustomRepo.toAppItem(): AppItem? {
    val link = url.trim().let { if (it.startsWith("http")) it else "https://$it" }
    val uri = runCatching { java.net.URI(link) }.getOrNull() ?: return null
    val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
    val source = when (host) {
        "github.com" -> SourceId.GitHub
        "gitlab.com" -> SourceId.GitLab
        "codeberg.org" -> SourceId.Codeberg
        else -> return null
    }
    val parts = uri.path.orEmpty().trim('/').split('/').filter { it.isNotBlank() }
    val project = if (source == SourceId.GitLab) parts.takeWhile { it != "-" } else parts.take(2)
    if (project.size < 2) return null
    val owner = project.dropLast(1).joinToString("/")
    val repo = project.last().removeSuffix(".git")
    return AppItem(
        id = "${source.name}:$owner/$repo",
        source = source,
        name = name.ifBlank { repo },
        summary = "$owner/$repo",
        iconUrl = iconUri.takeIf { it.isNotBlank() },
        author = owner,
        sourceCodeUrl = "https://$host/$owner/$repo",
        needsReleaseLookup = true,
    )
}

/**
 * An app the user pinned to a repository by hand, as a page the store can open.
 *
 * The tracked list only offered "Remove". Opening the page is how anyone checks what
 * the repo actually publishes — and without the repo URL on the item, the page looked
 * for a release under the app's label and read "No APK".
 */
fun com.vythera.vyxelapps.TrackedApp.toAppItem(): AppItem {
    val url = repoUrl.takeIf { it.startsWith("http") }
        ?: repoFullName.takeIf { it.contains('/') }?.let { "https://github.com/$it" }
    val source = sourceName?.let { runCatching { SourceId.valueOf(it) }.getOrNull() } ?: when {
        url?.contains("gitlab.com") == true -> SourceId.GitLab
        url?.contains("codeberg.org") == true -> SourceId.Codeberg
        else -> SourceId.GitHub
    }
    return AppItem(
        id = sourceAppId?.takeIf { it.isNotBlank() } ?: "tracked:$id",
        source = source,
        name = appName.ifBlank { repoFullName.substringAfterLast('/') },
        summary = repoFullName,
        iconUrl = iconUrl,
        version = latestVersion,
        updatedAt = releaseTime ?: 0L,
        packageName = packageName.takeIf { it.isNotBlank() },
        author = (if (source.isRepoHost) repoFullName.substringBefore('/', "") else repoFullName).takeIf { it.isNotBlank() },
        sourceCodeUrl = url.takeIf { source.isRepoHost },
        website = url.takeUnless { source.isRepoHost },
        needsReleaseLookup = source.isRepoHost,
    )
}
