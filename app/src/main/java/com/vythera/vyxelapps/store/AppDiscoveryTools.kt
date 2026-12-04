package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.Platform
import java.net.URI
import java.util.Locale

internal enum class SearchOrder(val label: String) {
    Relevance("Relevance"), Updated("Recently updated"), Popular("Most popular"), Name("Name A–Z")
}

/** Pure, stable ordering. Unknown update dates follow known dates; ties keep relevance. */
internal fun prepareSearchResults(items: List<AppItem>, order: SearchOrder,
    installedOnly: Boolean, packages: Set<String>): List<AppItem> {
    val filtered=if(installedOnly) items.filter {it.platform==Platform.Android && it.packageName in packages} else items
    return when(order) {
        SearchOrder.Relevance -> filtered
        SearchOrder.Updated -> filtered.sortedByDescending {it.updatedAt.coerceAtLeast(0L)}
        SearchOrder.Popular -> filtered.sortedByDescending {it.stars.toLong().coerceAtLeast(0L)+it.installs.coerceAtLeast(0L)/1000L}
        SearchOrder.Name -> filtered.sortedBy {it.displayName.lowercase(Locale.ROOT)}
    }
}

/** A published page, never an APK/signed transfer URL. Reject non-web URI schemes. */
internal fun AppItem.publicListingUrl(): String? =
    listOf(sourceCodeUrl,website).firstNotNullOfOrNull {candidate ->
        candidate?.takeIf {it!=downloadUrl}?.takeIf {value -> runCatching {
            val uri=URI(value)
            uri.scheme?.lowercase(Locale.ROOT) in setOf("https","http") &&
                !uri.host.isNullOrBlank() && uri.rawUserInfo==null &&
                !transferSuffix.containsMatchIn(uri.path.orEmpty()) &&
                !privateQuery.containsMatchIn(uri.rawQuery.orEmpty())
        }.getOrDefault(false)}
    }

private val transferSuffix=Regex("\\.(apk|apkm|xapk|zip)$",RegexOption.IGNORE_CASE)
private val privateQuery=Regex("(^|&)(access_token|token|api_key|signature|sig|auth|x-amz-signature|x-goog-signature)=",RegexOption.IGNORE_CASE)

internal fun AppItem.copyableIdentifier(): String? =
    packageName?.takeIf {it.isNotBlank() && it.any(Char::isLetter)}

internal data class SourceNotice(val title: String,val description: String)
internal fun sourceNotice(flag: String): SourceNotice = when(flag) {
    "Ads" -> SourceNotice("Advertising","The source reports that this app contains advertising.")
    "Tracking" -> SourceNotice("Activity reporting","The source reports that this app can track or report activity.")
    "KnownVuln" -> SourceNotice("Known vulnerability","The source reports a known security vulnerability in this app.")
    "DisabledAlgorithm" -> SourceNotice("Outdated signing","The source reports an outdated or unsafe signing algorithm.")
    "NonFreeNet" -> SourceNotice("Proprietary services","This app promotes or depends on proprietary network services.")
    "NonFreeDep" -> SourceNotice("Proprietary dependencies","This app requires another proprietary component to work.")
    "NonFreeAdd" -> SourceNotice("Proprietary add-ons","This app promotes proprietary apps or plug-ins.")
    "NonFreeAssets" -> SourceNotice("Restricted media","Some bundled media uses a restrictive licence.")
    "NoSourceSince" -> SourceNotice("Source unavailable","The source reports that upstream source code is no longer available.")
    "TetheredNet" -> SourceNotice("Service dependency","This app depends on a particular network service that cannot easily be replaced.")
    else -> SourceNotice(flag,"A notice supplied by the app source. Open the listing for more information.")
}
