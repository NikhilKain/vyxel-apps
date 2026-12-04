package com.vythera.vyxelapps.expressive.data.source

import com.vythera.vyxelapps.expressive.core.net.Net
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * WinGet (Windows), via the community winget.run API over the winget-pkgs manifests.
 *
 * Browsable only, like Flathub — the detail screen surfaces the `winget install`
 * command. WinGet manifests carry no icons, so the UI falls back to a generated
 * monogram tile for these entries.
 */
class WingetSource : AppSource {

    override val id = SourceId.WinGet

    private val base = "https://api.winget.run/v2"

    override suspend fun featured(): List<AppItem> {
        // The API rejects unknown sort/order keys with a 400; plain paging is the
        // only listing form it accepts.
        val body = Net.getString("$base/packages?page=1&take=40")
        return (Net.decodeOrNull<WgResponse>(body)?.packages).orEmpty().map { it.toAppItem() }
    }

    override suspend fun search(query: String): List<AppItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val encoded = java.net.URLEncoder.encode(q, "UTF-8")
        val body = Net.getString("$base/packages?query=$encoded&take=30", retries = 1)
        return (Net.decodeOrNull<WgResponse>(body)?.packages).orEmpty().map { it.toAppItem() }
    }

    /**
     * winget.run's listing is alphabetical and its timestamps are its own import
     * date — every package reads 16 March 2023 — so it can say neither what is popular
     * nor what changed. The three tabs come from where that is actually recorded:
     *
     *  - Featured: well-known packages, looked up by id.
     *  - Trending: what is shipping hardest right now — the packages with the most
     *    version bumps across the last few hundred commits to microsoft/winget-pkgs,
     *    the manifest repo itself. (Brand-new packages are too rare to fill a tab:
     *    a hundred commits routinely hold none.)
     *  - Recently updated: its newest version bumps, dated by their commits.
     */
    override suspend fun listing(order: Listing): List<AppItem> = when (order) {
        Listing.Featured -> lookup(WELL_KNOWN)
        Listing.Trending -> fromCommits(trending = true)
        Listing.Recent -> fromCommits(trending = false)
    }

    private suspend fun fromCommits(trending: Boolean): List<AppItem> {
        // A hundred commits is a few hours of bumps: enough for "recent", too few to
        // tell a busy package from a lucky one.
        val pages = if (trending) 3 else 1
        val all = (1..pages)
            .flatMap { page ->
                runCatching {
                    Net.decodeOrNull<List<GhCommit>>(
                        Net.getString(
                            "https://api.github.com/repos/microsoft/winget-pkgs/commits" +
                                "?per_page=100&page=$page",
                            headers = mapOf("Accept" to "application/vnd.github+json"),
                            retries = 1,
                        )
                    ).orEmpty()
                }.getOrDefault(emptyList())
            }
            .mapNotNull { c ->
                val title = c.commit.message.lineSequence().firstOrNull().orEmpty()
                val match = COMMIT.find(title) ?: return@mapNotNull null
                Bump(match.groupValues[2], match.groupValues[3], c.commit.committer?.date.isoToEpochMillis())
            }

        // Commits arrive newest first, so the first bump per package is its latest.
        val bumps = if (trending) {
            all.groupBy { it.packageId }
                .entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, List<Bump>>> { it.value.size }
                        .thenByDescending { it.value.first().at }
                )
                .map { it.value.first() }
        } else {
            all.distinctBy { it.packageId }
        }.take(40)

        val known = lookup(bumps.map { it.packageId }).associateBy { it.packageName }
        return bumps.map { bump ->
            (known[bump.packageId] ?: stub(bump.packageId)).copy(
                version = bump.version,
                updatedAt = bump.at,
            )
        }
    }

    /** Looks packages up by id, ten at a time; ones the mirror does not have drop out. */
    private suspend fun lookup(ids: List<String>): List<AppItem> = coroutineScope {
        ids.chunked(10).flatMap { batch ->
            batch.map { packageId ->
                async {
                    // "Mozilla.Firefox" lives at /packages/Mozilla/Firefox.
                    val path = packageId.replaceFirst('.', '/')
                    runCatching {
                        Net.decodeOrNull<WgSingle>(Net.getString("$base/packages/$path", retries = 1))
                            ?.pkg?.toAppItem()
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull()
        }
    }

    /** A package new enough that the mirror has not caught up with it. */
    private fun stub(packageId: String) = AppItem(
        id = "${SourceId.WinGet.name}:$packageId",
        source = SourceId.WinGet,
        name = packageId.substringAfter('.').replace('.', ' '),
        packageName = packageId,
        author = packageId.substringBefore('.'),
        installCommand = "winget install --id $packageId",
    )

    private fun WgPackage.toAppItem(): AppItem {
        val latest = this.latest
        return AppItem(
            id = "${SourceId.WinGet.name}:$packageId",
            source = SourceId.WinGet,
            name = latest?.name?.takeIf { it.isNotBlank() } ?: packageId.substringAfterLast('.'),
            summary = latest?.description.orEmpty().take(240),
            description = latest?.description.orEmpty(),
            packageName = packageId,
            author = latest?.publisher,
            license = latest?.license,
            categories = latest?.tags.orEmpty().take(6),
            version = versions.firstOrNull(),
            website = latest?.homepage,
            installCommand = "winget install --id $packageId",
        )
    }

    private data class Bump(val packageId: String, val version: String, val at: Long)

    private companion object {
        /**
         * "New version: Mozilla.Firefox version 130.0 (#170000)", "New package: …",
         * "Update version: …" and the shorter "Update: KDE.Dolphin version 26.08.1 …".
         */
        val COMMIT = Regex(
            """^(New version|New package|Update version|Update):?\s+(\S+)\s+(?:version\s+)?v?([^\s(]+)""",
            RegexOption.IGNORE_CASE,
        )

        /** Well-known Windows software, for a Featured tab worth opening. */
        val WELL_KNOWN = listOf(
            "Mozilla.Firefox", "Google.Chrome", "Brave.Brave", "VideoLAN.VLC", "7zip.7zip",
            "Microsoft.VisualStudioCode", "Git.Git", "Notepad++.Notepad++",
            "OBSProject.OBSStudio", "Valve.Steam", "Discord.Discord", "Spotify.Spotify",
            "GIMP.GIMP", "Audacity.Audacity", "Telegram.TelegramDesktop",
            "Microsoft.PowerToys", "Microsoft.WindowsTerminal", "ShareX.ShareX",
            "KeePassXCTeam.KeePassXC", "BlenderFoundation.Blender", "qBittorrent.qBittorrent",
            "voidtools.Everything", "Rufus.Rufus", "Inkscape.Inkscape", "HandBrake.HandBrake",
            "Obsidian.Obsidian", "Bitwarden.Bitwarden", "Zoom.Zoom",
        )
    }

    // ------------------------------------------------------------------ dtos
    // The API mixes PascalCase and camelCase keys; only the PascalCase set is
    // mapped here since that is what carries the package data.

    @Serializable
    private data class WgResponse(@SerialName("Packages") val packages: List<WgPackage> = emptyList())

    @Serializable
    private data class WgSingle(@SerialName("Package") val pkg: WgPackage? = null)

    @Serializable
    private data class WgPackage(
        @SerialName("Id") val packageId: String = "",
        @SerialName("Versions") val versions: List<String> = emptyList(),
        @SerialName("Latest") val latest: WgLatest? = null,
    )

    @Serializable
    private data class WgLatest(
        @SerialName("Name") val name: String? = null,
        @SerialName("Publisher") val publisher: String? = null,
        @SerialName("Description") val description: String? = null,
        @SerialName("Homepage") val homepage: String? = null,
        @SerialName("License") val license: String? = null,
        @SerialName("Tags") val tags: List<String> = emptyList(),
    )

    @Serializable
    private data class GhCommit(val commit: GhCommitBody = GhCommitBody())

    @Serializable
    private data class GhCommitBody(val message: String = "", val committer: GhWho? = null)

    @Serializable
    private data class GhWho(val date: String? = null)
}
