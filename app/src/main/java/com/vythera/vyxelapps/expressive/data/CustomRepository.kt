package com.vythera.vyxelapps.expressive.data

import com.vythera.vyxelapps.CustomRepo
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.source.FdroidRepoSource
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.security.MessageDigest

private val fingerprintPattern = Regex("[0-9a-fA-F]{64}")

internal fun normalizeCustomRepoUrl(input: String): String? {
    val link = input.trim()
    if (link.isEmpty() || link.any { it.isWhitespace() || it == '\\' }) return null
    val url = (if ("://" in link) link else "https://$link").toHttpUrlOrNull() ?: return null
    if (!url.isHttps || url.encodedUsername.isNotEmpty() || url.encodedPassword.isNotEmpty()) return null
    return url.toString()
}

internal data class CustomFdroidAddress(val baseUrl: String, val fingerprint: String?)

internal fun customFdroidAddress(link: String): CustomFdroidAddress? {
    val url = normalizeCustomRepoUrl(link)?.toHttpUrlOrNull() ?: return null
    val fingerprint = if (url.query != null) {
        if (url.querySize != 1 || url.queryParameterName(0) != "fingerprint") return null
        url.queryParameterValue(0)?.takeIf(fingerprintPattern::matches)?.lowercase() ?: return null
    } else null
    val path = url.encodedPath.trimEnd('/').removeSuffix("/index-v1.jar")
    val base = url.newBuilder().query(null).fragment(null).encodedPath(path.ifEmpty { "/" })
        .build().toString().trimEnd('/')
    return CustomFdroidAddress(base, fingerprint)
}

private const val CUSTOM_KEY_PREFIX = "custom-fdroid-"

private fun catalogKey(address: CustomFdroidAddress): String {
    // A catalog cached from an unpinned URL must never satisfy a pinned request.
    val cacheIdentity = address.fingerprint?.let { "${address.baseUrl}\n$it" } ?: address.baseUrl
    val digest = MessageDigest.getInstance("SHA-256").digest(cacheIdentity.toByteArray(Charsets.UTF_8))
    return CUSTOM_KEY_PREFIX + digest.joinToString("") { "%02x".format(it) }
}

internal fun CustomRepo.catalogSource(cacheDir: File, ttlMillis: Long = 12 * 60 * 60 * 1000L): FdroidRepoSource? {
    val address = customFdroidAddress(url) ?: return null
    return FdroidRepoSource(
        id = SourceId.Repos,
        repoUrl = address.baseUrl,
        cacheDir = File(cacheDir, "custom-catalogs"),
        ttlMillis = ttlMillis,
        cacheKey = catalogKey(address),
        label = name,
        customCatalog = true,
        expectedFingerprint = address.fingerprint,
    )
}

/** True for an app listed by one of the reader's own F-Droid repositories. */
internal fun isCustomCatalogApp(appId: String?): Boolean = appId?.startsWith(CUSTOM_KEY_PREFIX) == true

/**
 * The reader's repository that an app id such as "custom-fdroid-KEY:PACKAGE" came
 * from, or null once that repository has been removed. The key covers the address and
 * its signing fingerprint, so a pinned repository is only ever read pinned.
 */
internal fun customCatalogFor(repos: List<CustomRepo>, appId: String, cacheDir: File, ttlMillis: Long = 12 * 60 * 60 * 1000L): FdroidRepoSource? {
    if (!isCustomCatalogApp(appId)) return null
    val key = appId.substringBefore(':')
    val repo = repos.firstOrNull { repo -> customFdroidAddress(repo.url)?.let(::catalogKey) == key } ?: return null
    return repo.catalogSource(cacheDir, ttlMillis)
}
