package com.vythera.vyxelapps.expressive.data

import com.vythera.vyxelapps.TrackedApp
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.Platform
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.model.isDeviceOnly
import java.net.URI

/** A repository, not its display/package name, distinguishes forks. */
internal fun TrackedApp.matches(item: AppItem): Boolean {
    val own = toAppItem()
    if (own.source != item.source) return false
    if (!sourceAppId.isNullOrBlank() && sourceAppId == item.id) return true
    val url = item.sourceCodeUrl ?: item.website
    if (repoUrl.isNotBlank() && !url.isNullOrBlank()) return canonicalTrackingUrl(repoUrl) == canonicalTrackingUrl(url)
    return !item.source.isRepoHost && packageName.isNotBlank() && packageName == item.packageName
}

internal fun AppItem.forTracking(): TrackedApp? {
    if (platform != Platform.Android || isDeviceOnly) return null
    val url = sourceCodeUrl ?: website.orEmpty()
    return TrackedApp(packageName = packageName?.takeIf { '.' in it }.orEmpty(), appName = displayName,
        repoFullName = if (source.isRepoHost) runCatching { URI(url).path.trim('/').removeSuffix(".git") }.getOrDefault("") else author.orEmpty(),
        repoUrl = url, sourceName = source.name, sourceAppId = id, iconUrl = iconUrl,
        latestVersion = version, releaseTime = updatedAt.takeIf { it > 0 })
}

internal fun canonicalTrackingUrl(url: String): String = runCatching {
    val uri = URI(url.trim())
    val path = uri.path.orEmpty().trim('/').removeSuffix(".git")
    "${uri.host.orEmpty().lowercase()}/${if (uri.host.equals("github.com", true)) path.lowercase() else path}"
}.getOrDefault(url.trim().trimEnd('/'))

/** Manual entry accepts a full supported repository URL or GitHub owner/repo. */
internal fun parseTrackingRepository(input: String): Pair<SourceId, String>? = runCatching {
    val value = input.trim()
    val url = if ("://" in value) value else "https://github.com/$value"
    val uri = URI(url)
    if (uri.scheme != "https" || uri.userInfo != null || uri.port != -1) return null
    val source = when (uri.host?.lowercase()) {
        "github.com" -> SourceId.GitHub
        "gitlab.com" -> SourceId.GitLab
        "codeberg.org" -> SourceId.Codeberg
        else -> return null
    }
    val path = uri.path.orEmpty().trim('/').removeSuffix(".git")
    if (!Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(path) || path.split('/').any { it == "." || it == ".." }) return null
    source to "https://${uri.host!!.lowercase()}/$path"
}.getOrNull()

/** Link a release-only entry only after the installer confirms its package. Never guess by name. */
internal fun TrackedApp.linkedAfterInstall(installedItem: AppItem, confirmedPackage: String): TrackedApp {
    if ('.' !in confirmedPackage || '.' in packageName || !matches(installedItem)) return this
    return copy(packageName=confirmedPackage)
}
