package com.vythera.vyxelapps.expressive.data.source

import com.vythera.vyxelapps.expressive.core.net.Net
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * TapTap's international catalogue — games, with charts and write-ups.
 *
 * Read through the same public endpoints taptap.io's own pages call. Those answer
 * search, charts and details, including the package name, but never a download: the
 * site's "Download" button fetches the TapTap client, and game files only come out of
 * that client's signed API. This source does not go near that API. Entries carry no
 * [AppItem.downloadUrl], and their page finds the same package in a store that does
 * serve it — Play, Aptoide or an open index — when it opens.
 */
class TapTapSource : AppSource {

    override val id: SourceId = SourceId.TapTap

    /**
     * The "hot" chart, three pages deep.
     *
     * The API refuses a page larger than 15 outright (HTTP 400), so the chart is read
     * in its own page size. A page that fails ends the walk and keeps what arrived.
     */
    override suspend fun featured(): List<AppItem> = withContext(Dispatchers.IO) {
        val out = ArrayList<AppItem>(CHART_PAGE * CHART_PAGES)
        for (page in 0 until CHART_PAGES) {
            val body = runCatching {
                Net.getString(
                    "$API/app-top/v2/hits?type_name=hot&platform=android" +
                        "&from=${page * CHART_PAGE}&limit=$CHART_PAGE&$UA",
                    retries = 2,
                )
            }.getOrElse { if (out.isEmpty()) throw it else break }
            val rows = list(body).mapNotNull { row -> row.obj("app")?.let(::toItem) }
            if (rows.isEmpty()) break
            out += rows
        }
        out.distinctBy { it.id }
    }

    override suspend fun search(query: String): List<AppItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val kw = java.net.URLEncoder.encode(trimmed, "UTF-8")
        val body = Net.getString("$API/app-search/v1/by-keyword?kw=$kw&from=0&limit=$SEARCH_PAGE&$UA", retries = 1)
        list(body).mapNotNull(::toItem)
    }

    /** The full write-up, screenshots and "what's new" — the list calls carry a teaser. */
    override suspend fun resolve(item: AppItem): AppItem = withContext(Dispatchers.IO) {
        val appId = item.id.substringAfter(':').substringBefore(':').toLongOrNull()
            ?: return@withContext item
        runCatching {
            val body = Net.getString("$API/app/v2/detail-by-id/$appId?$UA", retries = 1)
            val data = Net.json.parseToJsonElement(body).jsonObject.obj("data")
                ?: return@runCatching item
            val detailed = toItem(data) ?: return@runCatching item
            item.copy(
                description = detailed.description.ifBlank { item.description },
                screenshots = detailed.screenshots.ifEmpty { item.screenshots },
                changelog = data.obj("whatsnew")?.str("text")?.stripHtml()?.trim()
                    ?.takeIf { it.isNotBlank() } ?: item.changelog,
                version = detailed.version ?: item.version,
                sizeBytes = detailed.sizeBytes.takeIf { it > 0 } ?: item.sizeBytes,
                updatedAt = detailed.updatedAt.takeIf { it > 0 } ?: item.updatedAt,
            )
        }.getOrDefault(item)
    }

    private fun list(body: String): List<JsonObject> = runCatching {
        Net.json.parseToJsonElement(body).jsonObject.obj("data")
            ?.get("list")?.jsonArray.orEmpty()
            .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
    }.getOrDefault(emptyList())

    private fun toItem(app: JsonObject): AppItem? {
        val appId = app.str("id") ?: return null
        val pkg = app.str("identifier")?.takeIf { '.' in it } ?: return null
        val title = app.str("title") ?: return null
        val apk = app.obj("download")?.obj("apk")
        val description = app.obj("description")?.str("text")?.stripHtml()?.trim().orEmpty()
        return AppItem(
            id = "${SourceId.TapTap.name}:$appId",
            source = SourceId.TapTap,
            name = title,
            summary = description.substringBefore('\n').take(240),
            description = description,
            iconUrl = app.obj("icon")?.let { it.str("original_url") ?: it.str("url") },
            packageName = pkg,
            version = apk?.str("version_name"),
            sizeBytes = apk?.str("size")?.toLongOrNull() ?: 0L,
            updatedAt = app.str("update_date").toEpochDay(),
            author = (app["developers"] as? JsonArray)?.firstOrNull()
                ?.let { runCatching { it.jsonObject.str("name") }.getOrNull() },
            categories = (app["tags"] as? JsonArray).orEmpty()
                .mapNotNull { runCatching { it.jsonObject.str("value") }.getOrNull() }
                .take(4),
            screenshots = (app["screenshots"] as? JsonArray).orEmpty()
                .mapNotNull { runCatching { it.jsonObject.str("url") }.getOrNull() },
            bannerUrl = app.obj("banner")?.str("url"),
            website = "https://www.taptap.io/app/$appId",
        )
    }

    private companion object {
        const val API = "https://www.taptap.io/webapiv2"

        /** The largest page each endpoint accepts; one more and it answers 400. */
        const val CHART_PAGE = 15
        const val SEARCH_PAGE = 10
        const val CHART_PAGES = 3

        /**
         * The client descriptor the site sends with every call. Without it the API
         * answers 404; with it, English and the global catalogue. UID is a fixed
         * placeholder — nothing here is tied to a person or a device.
         */
        const val UA = "X-UA=V%3D1%26PN%3DWebAppIntl2%26LANG%3Den_US%26VN_CODE%3D114" +
            "%26LOC%3DUS%26PLT%3DPC%26DS%3DAndroid%26UID%3Dvyxel%26DT%3DPC"
    }
}

private fun JsonObject.obj(key: String): JsonObject? =
    runCatching { (this[key] as? JsonObject) }.getOrNull()

private fun JsonObject.str(key: String): String? =
    runCatching { (this[key] as? JsonElement)?.jsonPrimitive?.contentOrNull }.getOrNull()
        ?.takeIf { it.isNotBlank() }

/** TapTap dates are `"2026-09-22"`. */
private fun String?.toEpochDay(): Long {
    if (this.isNullOrBlank()) return 0L
    return runCatching {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        format.timeZone = java.util.TimeZone.getTimeZone("UTC")
        format.parse(this)?.time ?: 0L
    }.getOrDefault(0L)
}
