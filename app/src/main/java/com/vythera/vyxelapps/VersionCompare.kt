package com.vythera.vyxelapps

/**
 * Version comparison shared by the update checker and the multi-source scanner.
 *
 * The old implementations parsed with `split(".").mapNotNull { it.toIntOrNull() }`,
 * which silently *drops* any component carrying a suffix: "1.0.7-beta" parsed as
 * [1, 0] and therefore compared as older than "1.0.6" — a real release the user
 * would never be notified about. Pre-release parts are now kept and ranked by
 * semver rules (1.0.7-beta < 1.0.7), and a leading "v"/"release-" is tolerated.
 */

private val LEADING_JUNK    = Regex("^[^0-9]*")
private val SEPARATORS      = Regex("[._+\\s]")
private val PRE_SEPARATORS  = Regex("[._+\\s-]")

private data class ParsedVersion(
    val numbers    : List<Int>,
    val preRelease : List<String>,
    val raw        : String
)

private fun parseVersion(raw: String): ParsedVersion {
    val cleaned = raw.trim().replace(LEADING_JUNK, "")
    // Everything from the first '-' on is a pre-release qualifier (semver).
    val dash    = cleaned.indexOf('-')
    val core    = if (dash >= 0) cleaned.substring(0, dash) else cleaned
    val pre     = if (dash >= 0) cleaned.substring(dash + 1) else ""

    val numbers = core.split(SEPARATORS)
        .mapNotNull { part -> part.takeWhile { it.isDigit() }.toIntOrNull() }

    val parts = pre.split(PRE_SEPARATORS).filter { it.isNotEmpty() }

    // Digits alone after the dash are a build revision ("1.0.0-10"), which extends
    // the version rather than qualifying it: 1.0.0-10 follows 1.0.0-9, and an
    // installed 1.2.3-1 is not older than a plain 1.2.3 tag.
    if (parts.isNotEmpty() && parts.all { part -> part.all(Char::isDigit) }) {
        return ParsedVersion(numbers + parts.mapNotNull { it.toIntOrNull() }, emptyList(), raw.trim())
    }

    // Otherwise a suffix is only a pre-release if it says so. "1.4.2-fdroid",
    // "-foss", "-release" and "-arm64-v8a" are flavours of the same build, and
    // ranking them as pre-releases put the installed copy *below* the plain "1.4.2"
    // tag — which is how the updater came to offer an app its own version.
    val preParts = parts.takeIf { it.any { part -> PRE_RELEASE_MARKER.matches(part) } }.orEmpty()

    return ParsedVersion(numbers, preParts, raw.trim())
}

private val PRE_RELEASE_MARKER = Regex(
    "(alpha|beta|rc|pre|preview|dev|snapshot|nightly|canary|test|eap|a|b)\\d*",
    RegexOption.IGNORE_CASE,
)

/** Semver identifier ordering: numeric < alphanumeric, numerics compare as numbers. */
private fun comparePreRelease(a: List<String>, b: List<String>): Int {
    // No pre-release outranks any pre-release: 1.0.0 > 1.0.0-rc1
    if (a.isEmpty() && b.isEmpty()) return 0
    if (a.isEmpty()) return 1
    if (b.isEmpty()) return -1

    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrNull(i) ?: return -1   // shorter set of identifiers is lower
        val y = b.getOrNull(i) ?: return 1
        val xn = x.toIntOrNull()
        val yn = y.toIntOrNull()
        val cmp = when {
            xn != null && yn != null -> xn.compareTo(yn)
            xn != null               -> -1   // numeric identifiers rank below alphanumeric
            yn != null               -> 1
            // alpha < beta < rc falls out of plain lexical ordering
            else                     -> x.compareTo(y, ignoreCase = true)
        }
        if (cmp != 0) return cmp
    }
    return 0
}

/** Negative if [a] is older than [b], 0 if equivalent, positive if newer. */
fun compareVersions(a: String, b: String): Int {
    val pa = parseVersion(a)
    val pb = parseVersion(b)

    // Nothing numeric on either side (date tags, code names): fall back to text.
    if (pa.numbers.isEmpty() && pb.numbers.isEmpty())
        return pa.raw.compareTo(pb.raw, ignoreCase = true)
    if (pa.numbers.isEmpty()) return -1
    if (pb.numbers.isEmpty()) return 1

    for (i in 0 until maxOf(pa.numbers.size, pb.numbers.size)) {
        val x = pa.numbers.getOrElse(i) { 0 }
        val y = pb.numbers.getOrElse(i) { 0 }
        if (x != y) return x.compareTo(y)
    }
    return comparePreRelease(pa.preRelease, pb.preRelease)
}

fun isVersionNewerThan(latest: String, current: String): Boolean =
    compareVersions(latest, current) > 0

/**
 * True only when [candidate] is known not to be newer than [installed].
 *
 * The guard every update source applies on top of its own test. Version codes are
 * not comparable across stores — Play, F-Droid and per-ABI builds each number the
 * same release differently — so a bigger code alone offered "updates" from 5.2.0 to
 * 5.2.0. Anything unreadable on either side answers false, leaving the source's own
 * verdict standing rather than hiding a real update.
 */
fun isNotNewerVersion(candidate: String?, installed: String?): Boolean {
    if (candidate.isNullOrBlank() || installed.isNullOrBlank()) return false
    if (parseVersion(candidate).numbers.isEmpty() || parseVersion(installed).numbers.isEmpty()) {
        return false
    }
    return compareVersions(candidate, installed) <= 0
}

// ── Release channels ──────────────────────────────────────────────────────────

/**
 * Package-id suffixes the beta/alpha/dev channels of an app are published under.
 *
 * Android keys an app by its package id, so a beta is a *different app*: Chrome is
 * `com.android.chrome`, Chrome Beta is `com.chrome.beta`. Which is why a mirror that
 * files a beta build under the stable id is not offering an update at all — it is
 * offering a different app under the installed one's name.
 */
private val PRE_RELEASE_PACKAGE = Regex(
    "\\.(beta|alpha|dev|canary|nightly|debug|preview|unstable|testing)\\b",
    RegexOption.IGNORE_CASE,
)

/** The same markers as they appear in a store listing's title. */
private val PRE_RELEASE_LABEL = Regex(
    "\\b(beta|alpha|canary|nightly|unstable|pre-?release|early access|dev build)\\b",
    RegexOption.IGNORE_CASE,
)

/** Whether [version] carries a pre-release qualifier ("1.4.0-beta2", "2.0 rc1"). */
fun isPreReleaseVersion(version: String?): Boolean {
    if (version.isNullOrBlank()) return false
    return PRE_RELEASE_LABEL.containsMatchIn(version) ||
        Regex("[-_. ](rc|pre)\\d*\\b", RegexOption.IGNORE_CASE).containsMatchIn(version)
}

/**
 * True when a candidate build belongs to a different release channel than the app
 * it is being offered for.
 *
 * The guard behind "I had stable Chrome, took the update, and ended up in Chrome
 * Beta". A source that names a build "Chrome Beta", or versions it "141.0-beta",
 * while filing it under the stable package id has mismatched the channel, and
 * installing it replaces the user's app with a different product. Where the
 * installed package id *is* a beta id, a beta build is exactly right and passes.
 */
fun isChannelMismatch(
    packageName: String?,
    candidateName: String?,
    candidateVersion: String?,
    installedVersion: String? = null,
): Boolean {
    val packageIsPreRelease = packageName != null && PRE_RELEASE_PACKAGE.containsMatchIn(packageName)
    if (packageIsPreRelease) return false
    // An app already running a pre-release build keeps getting pre-releases: the
    // user opted into that channel by installing it.
    if (isPreReleaseVersion(installedVersion)) return false
    val candidateIsPreRelease =
        (candidateName != null && PRE_RELEASE_LABEL.containsMatchIn(candidateName)) ||
            isPreReleaseVersion(candidateVersion)
    return candidateIsPreRelease
}
