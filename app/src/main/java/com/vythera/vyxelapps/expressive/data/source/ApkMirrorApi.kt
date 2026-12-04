package com.vythera.vyxelapps.expressive.data.source

import com.vythera.vyxelapps.expressive.core.net.Net
import com.vythera.vyxelapps.expressive.core.net.awaitText
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Paid lookups are explicit and cached in memory; credentials never go to the file host. */
class ApkMirrorApi(
    private val key: () -> String,
    private val sdk: Int,
    private val abi: String,
    private val now: () -> Long = System::currentTimeMillis,
    private val fetch: suspend (String, String) -> String = ::fetchApkMirrorApi,
) {
    private val lock = Mutex()
    private data class Cached(val key: String, val until: Long, val item: AppItem)
    private val cache = mutableMapOf<String, Cached>()

    suspend fun resolve(item: AppItem): AppItem = lock.withLock {
        val slug = slug(item.website.orEmpty()) ?: throw IllegalArgumentException("Enter an APKMirror app link or developer/app slug.")
        val credential = key().trim()
        check(credential.isNotEmpty()) { "Add your Parse API key in Settings > Device > APKMirror." }
        cache[slug]?.takeIf { it.key == credential && it.until > now() }?.let { return@withLock it.item.copy(id=item.id) }
        val url = ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("app_slug", slug)
            .addQueryParameter("android_api", sdk.toString())
            .addQueryParameter("architecture", abi)
            .addQueryParameter("include_beta", "false").build().toString()
        val resolved = parse(fetch(url, credential), item, sdk, abi, now())
        cache[slug] = Cached(credential, minOf(now()+15*60_000L, resolved.downloadExpiresAt-60_000L), resolved)
        resolved
    }

    companion object {
        const val ENDPOINT = "https://api.parse.bot/scraper/e42793fb-c47d-4b49-87a5-6794a6de3495/get_latest_download_url"
        fun slug(input: String): String? {
            val raw = input.trim()
            val path = if(raw.startsWith("https://", true)) {
                val url=raw.toHttpUrlOrNull() ?: return null
                if(url.host !in setOf("apkmirror.com","www.apkmirror.com") || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
                if(!url.encodedPath.startsWith("/apk/")) return null
                url.encodedPath.removePrefix("/apk/").trim('/').split('/').take(2).joinToString("/")
            } else raw.trim('/')
            return path.takeIf { it.matches(Regex("[a-z0-9][a-z0-9-]*/[a-z0-9][a-z0-9-]*")) }
        }
        fun app(input: String): AppItem? = slug(input)?.let {
            AppItem(id="ApkMirror:/apk/$it/",source=SourceId.ApkMirror,
                name=it.substringAfter('/').replace('-',' '),author=it.substringBefore('/').replace('-',' '),
                website="https://www.apkmirror.com/apk/$it/",needsReleaseLookup=true)
        }
        internal fun parse(body: String, item: AppItem, sdk: Int, abi: String, now: Long): AppItem {
            val root=Net.json.parseToJsonElement(body).jsonObject
            check(root["status"]?.jsonPrimitive?.contentOrNull != "error") { "APKMirror lookup failed. Check the app link and your Parse account." }
            val data=(root["data"] as? JsonObject) ?: root
            fun value(name:String)=data[name]?.jsonPrimitive?.contentOrNull
            check(value("match_status")=="matched") { "No compatible stable APKMirror release was found for this device." }
            val minSdk=value("min_sdk")?.toIntOrNull() ?: error("APKMirror returned no Android compatibility information.")
            check(minSdk in 1..sdk) { "This APKMirror release requires a newer Android version." }
            val architectures=(data["architectures"] as? JsonArray)?.mapNotNull {it.jsonPrimitive.contentOrNull}.orEmpty()
            check(architectures.any {it==abi || it in setOf("universal","noarch")}) { "This APKMirror release does not support this device's CPU." }
            val format=value("file_format")?.uppercase()
            check(format in setOf("APK","APKM")) { "APKMirror returned an unsupported file format." }
            val url=value("download_url")?.toHttpUrlOrNull()
            check(url!=null && url.isHttps && url.username.isEmpty() && url.password.isEmpty()) { "APKMirror returned an invalid download URL." }
            val expiry=value("download_url_expires_at")?.let {runCatching {Instant.parse(it).toEpochMilli()}.getOrNull()}
                ?: (now+5*60_000L)
            check(expiry>now+60_000L) { "The APKMirror download link has expired. Open the app again to refresh it." }
            val fileName=value("file_name").orEmpty()
            val pkg=fileName.substringBefore('_').takeIf { it.matches(Regex("[A-Za-z][A-Za-z0-9]*(?:\\.[A-Za-z0-9]+)+")) }
            return item.copy(name=value("app_name")?.takeIf {it.isNotBlank()} ?: item.name,
                packageName=pkg ?: item.packageName, version=value("version"),versionCode=value("version_code")?.toLongOrNull() ?: 0L,
                minSdk=minSdk,downloadUrl=url.toString(),downloadFormat=format!!,downloadExpiresAt=expiry,
                needsReleaseLookup=false)
        }
    }
}

private suspend fun fetchApkMirrorApi(url: String, key: String): String {
    // Do not follow a redirect with X-API-Key, retry paid requests, or persist signed URLs.
    val client=Net.client().newBuilder().cache(null).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(120,TimeUnit.SECONDS).readTimeout(120,TimeUnit.SECONDS).build()
    val result=client.newCall(Request.Builder().url(url).header("X-API-Key",key).build()).awaitText()
    check(result.isSuccessful) {
        when(result.code) {
            401,403 -> "Parse rejected the API key. Update it in Settings > Device > APKMirror."
            402,429 -> "Parse credits or request limit reached. Check your Parse account."
            404 -> "APKMirror app or Parse endpoint was not found. Check the app link."
            else -> "APKMirror lookup is unavailable (HTTP ${result.code}). Try again later."
        }
    }
    return result.body
}
