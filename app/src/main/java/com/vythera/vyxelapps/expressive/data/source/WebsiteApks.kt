package com.vythera.vyxelapps.expressive.data.source

import android.text.Html
import android.text.style.URLSpan
import com.vythera.vyxelapps.expressive.core.net.HttpException
import com.vythera.vyxelapps.expressive.core.net.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException

internal data class WebsiteApk(val name: String, val filename: String, val url: String)

private fun HttpUrl.apkLink(label: String): WebsiteApk? {
    val filename = pathSegments.last()
    if (!isHttps || encodedUsername.isNotEmpty() || encodedPassword.isNotEmpty() ||
        !filename.endsWith(".apk", ignoreCase = true)) return null
    return WebsiteApk(label.trim().take(160).ifBlank { filename }, filename, newBuilder().fragment(null).build().toString())
}

internal suspend fun websiteApks(link: String): List<WebsiteApk> = withContext(Dispatchers.IO) {
    link.toHttpUrl().apkLink("")?.let { return@withContext listOf(it) }
    Net.execute(link).use { response ->
        if (!response.isSuccessful) throw HttpException(response.code, link)
        val body = response.body ?: return@use emptyList()
        if (!response.request.url.isHttps || body.contentType()?.subtype !in setOf("html", "xhtml+xml")) {
            return@use emptyList()
        }
        // Parse static links without executing scripts or loading any page resources.
        if (body.source().request(2L * 1024 * 1024 + 1)) throw IOException("Download page is too large")
        val page = Html.fromHtml(body.string(), Html.FROM_HTML_MODE_COMPACT)
        page.getSpans(0, page.length, URLSpan::class.java).asSequence()
            .mapNotNull { span ->
                val label = page.subSequence(page.getSpanStart(span), page.getSpanEnd(span)).toString()
                response.request.url.resolve(span.url)?.apkLink(label)
            }
            .distinctBy { it.url }
            .take(120)
            .toList()
    }
}
