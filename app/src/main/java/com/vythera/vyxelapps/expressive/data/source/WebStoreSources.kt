package com.vythera.vyxelapps.expressive.data.source

import com.vythera.vyxelapps.expressive.core.net.Net
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Uptodown and APKMirror: stores read through their public web pages.
 *
 * Neither publishes an API, and neither hands its files to anything but a browser —
 * Uptodown puts a bot challenge in front of every download and APKMirror only links
 * files from its own download pages. Getting past either would mean defeating a
 * control the site put there on purpose, so these sources do the honest part: they
 * find the app, name its package and its latest version, and the page then installs
 * from a store that carries the same package. When none does, the page links out.
 *
 * Search is the only time they are asked, one request a query, the same load a
 * person with a browser puts on the site.
 */
private const val BROWSER_UA =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/124.0 Mobile Safari/537.36"

private val PAGE_HEADERS = mapOf("User-Agent" to BROWSER_UA, "Accept-Language" to "en")

/** The minimal HTML-entity decoding these pages need for names and summaries. */
internal fun String.unescapeHtml(): String = this
    .replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'")
    .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
    .replace("&nbsp;", " ").replace(Regex("&#(\\d+);")) { m ->
        m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value
    }
    .trim()

private fun String.stripTags(): String = replace(Regex("<[^>]+>"), " ")
    .unescapeHtml().replace(Regex("\\s+"), " ").trim()

class UptodownSource : AppSource {

    override val id: SourceId = SourceId.Uptodown

    override suspend fun featured(): List<AppItem> = emptyList()

    override suspend fun search(query: String): List<AppItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        // The site refuses queries shorter than three characters.
        if (trimmed.length < 3) return@withContext emptyList()
        val encoded = java.net.URLEncoder.encode(trimmed, "UTF-8")
        val html = Net.getString(
            "https://en.uptodown.com/android/search?query=$encoded",
            PAGE_HEADERS,
            retries = 1,
        )
        parseSearch(html)
    }

    /**
     * One result card per app: an `item` block holding the app page link, its icon,
     * an `<h2>` name, the author and a one-line description.
     */
    private fun parseSearch(html: String): List<AppItem> =
        html.replace('\n', ' ').split("<div class='item").drop(1).asSequence()
            .mapNotNull { card ->
                val slug = APP_LINK.find(card)?.groupValues?.get(1) ?: return@mapNotNull null
                val name = CARD_NAME.find(card)?.groupValues?.get(1)?.stripTags()
                    ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                AppItem(
                    id = "${SourceId.Uptodown.name}:$slug",
                    source = SourceId.Uptodown,
                    name = name,
                    summary = CARD_DESCRIPTION.find(card)?.groupValues?.get(1)?.stripTags().orEmpty(),
                    author = CARD_AUTHOR.find(card)?.groupValues?.get(1)?.stripTags(),
                    iconUrl = CARD_ICON.find(card)?.groupValues?.get(1),
                    website = "https://$slug.en.uptodown.com/android",
                    // The package is on the app's own page; resolve() reads it there.
                    needsReleaseLookup = true,
                )
            }
            .distinctBy { it.id }
            .take(20)
            .toList()

    /**
     * Fills in the package, version, icon and description from the app's page.
     *
     * The package is what matters: it is how the page finds an installable build of
     * the same app in another store.
     */
    override suspend fun resolve(item: AppItem): AppItem = withContext(Dispatchers.IO) {
        val page = item.website ?: return@withContext item
        val html = runCatching { Net.getString(page, PAGE_HEADERS, retries = 1) }
            .getOrElse { return@withContext item }
            .replace('\n', ' ')
        val pkg = PACKAGE_CELL.find(html)?.groupValues?.get(1)
            ?: PLAY_LINK.find(html)?.groupValues?.get(1)
        val version = VERSION_DIV.find(html)?.groupValues?.get(1)?.stripTags()
        val icon = OG_IMAGE.find(html)?.groupValues?.get(1)
        val description = DESCRIPTION.find(html)?.groupValues?.get(1)?.stripTags()?.take(3000)
        item.copy(
            packageName = pkg ?: item.packageName,
            version = version ?: item.version,
            iconUrl = item.iconUrl ?: icon,
            description = description?.takeIf { it.length > item.description.length } ?: item.description,
            needsReleaseLookup = false,
        )
    }

    private companion object {
        val APP_LINK = Regex("""https://([a-z0-9-]+)\.en\.uptodown\.com/android""")
        val CARD_NAME = Regex("""<h2>(.*?)</h2>""")
        val CARD_AUTHOR = Regex("""<div class="author">(.*?)</div>""")
        val CARD_DESCRIPTION = Regex("""<div class="description">(.*?)</div>""")
        val CARD_ICON = Regex("""<img[^>]+src="(https://img\.utdstc\.com/icon/[^"]+)"""")
        val PACKAGE_CELL = Regex("""<td>\s*([a-zA-Z][a-zA-Z0-9_]*(?:\.[a-zA-Z0-9_]+){1,})\s*</td>""")
        val PLAY_LINK = Regex("""play\.google\.com/store/apps/details\?id=([a-zA-Z0-9._]+)""")
        val VERSION_DIV = Regex("""<div class="version">([^<]+)</div>""")
        val OG_IMAGE = Regex("""og:image" content="([^"]+)"""")
        val DESCRIPTION = Regex("""<div class="text-description"\s*>(.*?)</div>""")
    }
}

class ApkMirrorSource(private val api: ApkMirrorApi? = null) : AppSource {

    override val id: SourceId = SourceId.ApkMirror

    override suspend fun featured(): List<AppItem> = emptyList()

    override suspend fun search(query: String): List<AppItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        ApkMirrorApi.app(trimmed)?.let { return@withContext listOf(it) }
        val encoded = java.net.URLEncoder.encode(trimmed, "UTF-8")
        val html = Net.getString(
            "https://www.apkmirror.com/?post_type=app_release&searchtype=app&s=$encoded",
            PAGE_HEADERS,
            retries = 1,
        )
        parseSearch(html.replace('\n', ' '))
    }

    /** Each app is an `appRow` with an `<h5 title=…>` name and a link to its page. */
    private fun parseSearch(html: String): List<AppItem> =
        html.split("<div class=\"appRow\">").drop(1).asSequence()
            .mapNotNull { row ->
                val link = ROW_LINK.find(row) ?: return@mapNotNull null
                val path = link.groupValues[1]
                val name = link.groupValues[2].unescapeHtml()
                // Release rows link deeper than /apk/<developer>/<app>/; only the app's
                // own page is a result.
                if (path.trimEnd('/').count { it == '/' } != 3) return@mapNotNull null
                val icon = ROW_ICON.find(row)?.groupValues?.get(1)
                    ?.let { java.net.URLDecoder.decode(it, "UTF-8") }
                val developer = path.trim('/').split('/').getOrNull(1)
                    ?.replace('-', ' ')?.replaceFirstChar { it.uppercase() }
                AppItem(
                    id = "${SourceId.ApkMirror.name}:$path",
                    source = SourceId.ApkMirror,
                    name = name,
                    summary = developer.orEmpty(),
                    author = developer,
                    iconUrl = icon,
                    website = "https://www.apkmirror.com$path",
                    needsReleaseLookup = true,
                )
            }
            .distinctBy { it.id }
            .take(20)
            .toList()

    override suspend fun resolve(item: AppItem): AppItem = withContext(Dispatchers.IO) {
        api?.let { return@withContext it.resolve(item) }
        val page = item.website ?: return@withContext item
        val html = runCatching { Net.getString(page, PAGE_HEADERS, retries = 1) }
            .getOrElse { return@withContext item }
            .replace('\n', ' ')
        val pkg = PLAY_LINK.find(html)?.groupValues?.get(1)
        val latest = RELEASE_LINK.findAll(html)
            .firstOrNull { it.groupValues[1].startsWith(page.removePrefix("https://www.apkmirror.com")) }
            ?.groupValues?.get(2)?.unescapeHtml()
        val version = latest?.removePrefix(item.name)?.trim()?.takeIf { it.isNotBlank() }
        val icon = OG_IMAGE.find(html)?.groupValues?.get(1)
        item.copy(
            packageName = pkg ?: item.packageName,
            version = version ?: item.version,
            iconUrl = icon ?: item.iconUrl,
            needsReleaseLookup = false,
        )
    }

    private companion object {
        val ROW_LINK = Regex("""class="fontBlack" href="(/apk/[^"]+)">([^<]+)<""")
        val ROW_ICON = Regex("""src="[^"]*ap_resize\.php\?src=([^&"]+)""")
        val RELEASE_LINK = Regex("""class="fontBlack" href="(/apk/[^"]+-release/)">([^<]+)<""")
        val PLAY_LINK = Regex("""play\.google\.com/store/apps/details\?id=([a-zA-Z0-9._]+)""")
        val OG_IMAGE = Regex("""og:image" content="([^"]+)"""")
    }
}
