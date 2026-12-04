package com.vythera.vyxelapps.expressive.data.source

import com.vythera.vyxelapps.expressive.core.net.Net
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * APKPure's search, through the API its own client calls.
 *
 * The update scanner already talks to this host; search is the same service asked a
 * different question. Each result carries the file, its type (a plain APK or an XAPK
 * bundle, which the installer unpacks into one session) and the SHA-1 of the signing
 * certificate. The installer's own signature check stands behind every file, so an
 * update signed by anyone else is refused.
 *
 * The website is unreachable from several countries; this API host is not, which is
 * why the client's endpoint is used rather than the web search.
 */
class ApkPureSource : AppSource {

    override val id: SourceId = SourceId.ApkPure

    private companion object {
        const val API = "https://tapi.pureapk.com/v3"
    }

    /** Search-only: there is no listing here worth a home rail. */
    override suspend fun featured(): List<AppItem> = emptyList()

    override suspend fun resolve(item: AppItem): AppItem {
        val pkg = item.packageName ?: return item
        val fresh = byPackage(pkg) ?: return item
        if (fresh.downloadUrl.isNullOrBlank()) return item
        if (item.versionCode > 0 && fresh.versionCode != item.versionCode) return item
        return item.copy(
            downloadUrl = fresh.downloadUrl,
            downloadFormat = fresh.downloadFormat,
            sizeBytes = fresh.sizeBytes,
        )
    }

    override suspend fun search(query: String): List<AppItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val encoded = java.net.URLEncoder.encode(trimmed, "UTF-8")
        val body = Net.getString(
            "$API/search_query_new?hl=en-US&key=$encoded&page=1&search_type=active_search",
            headers(),
            retries = 1,
        )
        parse(body)
    }

    /**
     * One app by package name, or null when APKPure does not carry it.
     *
     * There is no details call open to this client, but searching for a package name
     * puts that package first, so the exact match is picked out of the results.
     */
    suspend fun byPackage(packageName: String): AppItem? = withContext(Dispatchers.IO) {
        try {
            val encoded = java.net.URLEncoder.encode(packageName, "UTF-8")
            val body = Net.getString(
                "$API/search_query_new?hl=en-US&key=$encoded&page=1&search_type=active_search",
                headers(),
                retries = 1,
            )
            parse(body).firstOrNull { it.packageName.equals(packageName, ignoreCase = true) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun headers(): Map<String, String> = mapOf(
        "ual-access-businessid" to "projecta",
        "ual-access-projecta" to DEVICE_HEADER,
    )

    private fun parse(body: String): List<AppItem> {
        val blocks = runCatching {
            Net.json.parseToJsonElement(body).jsonObject["data"]?.jsonObject
                ?.get("data")?.jsonArray
        }.getOrNull() ?: return emptyList()

        return blocks.asSequence()
            .mapNotNull { runCatching { it.jsonObject["data"] as? JsonArray }.getOrNull() }
            .flatMap { it.asSequence() }
            .mapNotNull { runCatching { it.jsonObject["app_info"]?.jsonObject }.getOrNull() }
            .mapNotNull(::entry)
            .distinctBy { it.packageName }
            .toList()
    }

    private fun entry(info: JsonObject): AppItem? {
        val pkg = info.str("package_name") ?: return null
        val asset = info["asset"] as? JsonObject
        val url = asset.str("url")
        val icon = (info["icon"] as? JsonObject)?.get("original")?.let { it as? JsonObject }.str("url")
            ?: info.str("icon_url")
        val banner = (info["banner"] as? JsonObject)?.get("original")?.let { it as? JsonObject }.str("url")
        val updated = info.str("update_date")
        return AppItem(
            id = "${SourceId.ApkPure.name}:$pkg",
            source = SourceId.ApkPure,
            name = info.str("title") ?: info.str("label") ?: pkg,
            summary = info.str("description_short").orEmpty(),
            description = info.str("description").orEmpty(),
            iconUrl = icon,
            bannerUrl = banner,
            packageName = pkg,
            version = info.str("version_name"),
            versionCode = info.str("version_code")?.toLongOrNull() ?: 0L,
            updatedAt = updated.toUtcMillis(),
            author = info.str("developer"),
            changelog = info.str("whatsnew"),
            // A bundle is still one URL. The installer tells an XAPK from an APK by
            // what is inside the file, not by its name, and unpacks the splits.
            downloadUrl = url,
            downloadFormat = asset.str("type") ?: "APK",
            sizeBytes = asset.str("size")?.toLongOrNull() ?: 0L,
            website = "https://apkpure.com/search?q=$pkg",
        )
    }
}

/**
 * Who this client says it is, in the shape APKPure's API expects.
 *
 * Built once: the ABI list is what makes the service pick a build this phone can run.
 */
private val DEVICE_HEADER: String by lazy {
    val abis = android.os.Build.SUPPORTED_ABIS.joinToString(",") { "\"$it\"" }
    """{"device_info":{"abis":[$abis],"os_ver":"${android.os.Build.VERSION.SDK_INT}",""" +
        """"os_ver_name":"${android.os.Build.VERSION.RELEASE}","platform":1}}"""
}

private fun JsonObject?.str(key: String): String? =
    this?.get(key)?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
        ?.takeIf { it.isNotBlank() && it != "null" }

/** APKPure dates read `"2026-10-08 10:58:58"`. */
private fun String?.toUtcMillis(): Long {
    if (this.isNullOrBlank()) return 0L
    return runCatching {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        format.timeZone = java.util.TimeZone.getTimeZone("UTC")
        format.parse(this)?.time ?: 0L
    }.getOrDefault(0L)
}
