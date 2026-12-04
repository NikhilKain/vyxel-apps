package com.vythera.vyxelapps.expressive.data.source

import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.*
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal const val GITWORKSHOP_URL = "https://gitworkshop.dev/"

internal data class GitWorkshopApp(
    val event: NostrEvent,
    val repository: NostrRepoAddress,
) {
    val packageName get() = event.tag("d").orEmpty()
    val name get() = event.tag("name") ?: packageName
    val key get() = "${event.pubkey}:$packageName"
    val repositoryUrl: String
        get() = HttpUrl.Builder().scheme("https").host("gitworkshop.dev")
            .addPathSegment(NostrRepoLinks.npub(repository.pubkey))
            .addPathSegment(repository.identifier).build().toString()
}

internal data class GitWorkshopRepository(val title: String, val summary: String, val url: String)

internal object GitWorkshopSource {
    private const val APK_MIME = "application/vnd.android.package-archive"
    private val defaults = listOf("wss://index.ngit.dev", "wss://relay.ngit.dev", "wss://relay.zapstore.dev")
    private val androidPackage = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    private val tagRef = Regex("refs/tags/[^\\s]+")
    private val gitObject = Regex("[a-f0-9]{40}|[a-f0-9]{64}")

    suspend fun repositories(): List<GitWorkshopRepository> =
        NostrRelay.query(defaults.take(2), buildJsonObject {
            put("kinds", buildJsonArray { add(30617) })
            put("limit", 30)
        }, 30).asSequence().filter { it.kind == 30617 && !it.tag("d").isNullOrBlank() }
            .distinctBy { it.pubkey to it.tag("d") }
            .map { event ->
                val name = event.tag("d").orEmpty()
                val url = HttpUrl.Builder().scheme("https").host("gitworkshop.dev")
                    .addPathSegment(NostrRepoLinks.npub(event.pubkey))
                    .addPathSegment(name).build().toString()
                GitWorkshopRepository(event.tag("name") ?: name, event.tag("description").orEmpty(), url)
            }.toList()

    suspend fun apps(repo: NostrRepoAddress?): List<GitWorkshopApp> {
        val limit = if (repo == null) 80 else 30
        val relays = repo?.relays.orEmpty() + defaults
        val events = NostrRelay.query(relays, buildJsonObject {
            put("kinds", buildJsonArray { add(32267) })
            put("limit", limit)
            if (repo != null) put("#a", strings(listOf(repo.coordinate)))
        }, limit)
        return events.asSequence()
            .filter { it.kind == 32267 }
            .distinctBy { it.pubkey to it.tag("d") }
            .filter { it.tag("d")?.matches(androidPackage) == true }
            .filter { it.values("f").any { platform -> platform == "android" || platform.startsWith("android-") } }
            .mapNotNull { event ->
                val repoTag = event.tags.firstOrNull { tag ->
                    tag.firstOrNull() == "a" &&
                        tag.getOrNull(1)?.startsWith("30617:${event.pubkey}:") == true &&
                        (repo == null || tag.getOrNull(1) == repo.coordinate)
                } ?: return@mapNotNull null
                val identifier = repoTag[1].split(':', limit = 3)[2].takeIf(String::isNotBlank) ?: return@mapNotNull null
                val hints = repoTag.getOrNull(2)?.let(NostrRelay::relayUrl)
                GitWorkshopApp(event, NostrRepoAddress(event.pubkey, identifier, relays = repo?.relays.orEmpty() + listOfNotNull(hints)))
            }.toList()
    }

    suspend fun tags(repo: NostrRepoAddress): List<String> {
        val events = NostrRelay.query(repo.relays + defaults, buildJsonObject {
            put("kinds", buildJsonArray { add(30618) })
            put("authors", strings(listOf(repo.pubkey)))
            put("#d", strings(listOf(repo.identifier)))
            put("limit", 4)
        }, 8)
        val state = events.firstOrNull { it.kind == 30618 && it.pubkey == repo.pubkey && it.tag("d") == repo.identifier }
        return state?.tags.orEmpty().mapNotNull { row ->
            val ref = row.firstOrNull()?.takeIf(tagRef::matches) ?: return@mapNotNull null
            if (row.getOrNull(1)?.matches(gitObject) != true || ref.endsWith("^{}")) return@mapNotNull null
            ref.removePrefix("refs/tags/")
        }.distinct().take(30)
    }

    suspend fun releases(app: GitWorkshopApp, abis: List<String>, sdk: Int): List<AppItem> = coroutineScope {
        val relays = app.repository.relays + defaults
        val events = NostrRelay.query(relays, buildJsonObject {
            put("kinds", buildJsonArray { add(30063) })
            put("authors", strings(listOf(app.event.pubkey)))
            put("#i", strings(listOf(app.packageName)))
            put("limit", 16)
        }, 16)
        val releases = events.filter { event ->
            val version = event.tag("version")
            event.kind == 30063 && event.pubkey == app.event.pubkey && event.tag("i") == app.packageName &&
                !version.isNullOrBlank() && event.tag("d") == "${app.packageName}@$version"
        }.distinctBy { it.tag("d") }.take(8)
        val refs = releases.flatMap { it.tags.filter { tag -> tag.firstOrNull() == "e" } }
            .distinctBy { it.getOrNull(1) }
            .filter { it.getOrNull(1)?.let(NostrRelay::isEventId) == true }
            .take(40)
        if (refs.isEmpty()) return@coroutineScope emptyList()

        val assets = async {
            val ids = refs.map { it[1] }
            val hints = refs.mapNotNull { it.getOrNull(2)?.let(NostrRelay::relayUrl) }.distinct().take(3)
            NostrRelay.query(app.repository.relays + hints + defaults, buildJsonObject {
                put("kinds", buildJsonArray { add(3063) })
                put("authors", strings(listOf(app.event.pubkey)))
                put("ids", strings(ids))
                put("limit", ids.size)
            }, ids.size).filter { it.id in ids && it.kind == 3063 && it.pubkey == app.event.pubkey }.associateBy { it.id }
        }
        val byId = assets.await()
        releases.flatMap { release ->
            release.values("e").distinct().mapNotNull { id ->
                val asset = byId[id] ?: return@mapNotNull null
                assetItem(app, release, asset, abis, sdk)
            }
        }.distinctBy { it.id }
    }

    private fun assetItem(app: GitWorkshopApp, release: NostrEvent, asset: NostrEvent, abis: List<String>, sdk: Int): AppItem? {
        val hash = asset.tag("x")?.takeIf(NostrRelay::isEventId) ?: return null
        val version = release.tag("version") ?: return null
        if (asset.tag("i") != app.packageName || asset.tag("m") != APK_MIME) return null
        val supported = asset.values("f")
        if (supported.none { it == "android" || it == "android-universal" || it.removePrefix("android-") in abis }) return null
        val minSdk = asset.tag("min_platform_version")?.toIntOrNull() ?: 0
        if (minSdk > sdk) return null
        val versionCode = asset.tag("version_code")?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        val signers = asset.values("apk_certificate_hash").filter(NostrRelay::isEventId)
        if (signers.isEmpty()) return null
        val url = asset.values("url").firstNotNullOfOrNull(::https) ?: return null
        return AppItem(
            id = "gitworkshop:${asset.id}",
            source = SourceId.Repos,
            name = app.name,
            summary = app.event.tag("summary").orEmpty(),
            description = app.event.content,
            iconUrl = app.event.tag("icon")?.let(::https),
            packageName = app.packageName,
            version = version,
            versionCode = versionCode,
            updatedAt = release.createdAt * 1000,
            author = NostrRepoLinks.npub(app.event.pubkey),
            license = app.event.tag("license"),
            downloadUrl = url,
            sizeBytes = asset.tag("size")?.toLongOrNull()?.coerceAtLeast(0) ?: 0,
            website = app.repositoryUrl,
            sourceCodeUrl = app.repositoryUrl,
            changelog = release.content,
            minSdk = minSdk,
            customCatalogUrl = app.repositoryUrl,
            downloadSha256 = hash,
            downloadSignerSha256 = signers,
        )
    }

    private fun https(value: String): String? = value.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty()
    }?.toString()

    private fun strings(values: List<String>) = JsonArray(values.map(::JsonPrimitive))
}
