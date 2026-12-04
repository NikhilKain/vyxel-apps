package com.vythera.vyxelapps.expressive.data.source

import com.vythera.vyxelapps.expressive.data.model.AppItem

/**
 * The three orders a source page offers: Featured, Trending, Recently updated.
 *
 * A source that can answer one of these itself — GitHub's "created this season,
 * by stars", Flathub's trending collection — does so
 * through [AppSource.listing]. The functions below are the local fallback, and the
 * ordering the sources themselves reuse when they hold the data but not the query.
 *
 * They used to be one list in three costumes. A catalogue that carries stars but no
 * dates, dates but no stars (F-Droid) or neither (WinGet) gave the
 * same order to all three tabs; each source now brings the signal it actually has.
 */
enum class Listing { Featured, Trending, Recent }

fun AppItem.popularity(): Long = maxOf(stars.toLong(), installs)

/** Last update, or first publication when the source only knows that. */
fun AppItem.lastActivity(): Long = maxOf(updatedAt, addedAt)

/** Discovery excludes known abandoned listings; explicit search still finds them. */
fun discoveryCandidates(all: List<AppItem>, now: Long = System.currentTimeMillis()): List<AppItem> =
    all.filter { (it.lastActivity() == 0L || it.lastActivity() >= now - 365L * 86_400_000L) && it.looksLikeApp() }

/** Recommendations must be installable listings; unresolved repositories stay searchable. */
fun searchSuggestions(all: List<AppItem>, enabled: Set<com.vythera.vyxelapps.expressive.data.model.SourceId>): List<AppItem> =
    discoveryCandidates(all.filter {it.source in enabled})
        .filter {!it.source.isRepoHost || !it.downloadUrl.isNullOrBlank()}
        .take(8)

// Words that mark a repository as code to build with rather than an app to install.
private val NOT_AN_APP = Regex(
    "\\b(librar(y|ies)|sdk|framework|boilerplate|template|starter|samples?|examples?|demo|tutorial|course|" +
        "awesome|cheat ?sheet|clean architecture|architecture|wrapper|bindings|react native|flutter package|" +
        "kotlin library|api client|interview|leetcode|dotfiles)\\b",
    RegexOption.IGNORE_CASE,
)
private val CAMEL_CASE = Regex("([a-z])([A-Z])")

/**
 * Whether a listing is an app someone can install. Store listings always are; a
 * repository is unless its name, summary or topics say it is a library, a template,
 * a sample or a list — which on GitHub is much of what trends, and filled Home and
 * Explore with source code instead of apps.
 */
fun AppItem.looksLikeApp(): Boolean {
    if (!source.isRepoHost) return true
    val text = (listOf(name, summary) + categories).joinToString(" ")
        .replace(CAMEL_CASE, "$1 $2").replace('-', ' ').replace('_', ' ')
    return !NOT_AN_APP.containsMatchIn(text)
}

/**
 * The source's own order, tidied: complete listings — an icon and a real
 * description — first, and one app per developer up front, so a prolific author's
 * twenty repos do not fill the first screen.
 */
fun featuredOrder(all: List<AppItem>): List<AppItem> {
    val (complete, sparse) = all.partition {
        !it.iconUrl.isNullOrBlank() && it.displaySummary.length >= 20
    }
    val seenAuthors = HashSet<String>()
    val (lead, rest) = complete.partition { item ->
        val author = item.author?.lowercase()
        author == null || seenAuthors.add(author)
    }
    return lead + rest + sparse
}

/**
 * Popularity weighted by how recently the app moved.
 *
 * The log keeps a 100k-star giant from owning the list outright, and the decay —
 * halving roughly every month — lets something small and busy climb past something
 * big and dormant. Undated entries are judged on popularity at a heavy discount.
 */
fun trendingOrder(all: List<AppItem>): List<AppItem> {
    val now = System.currentTimeMillis()
    val day = 86_400_000.0
    return discoveryCandidates(all, now).sortedByDescending { item ->
        val weight = kotlin.math.ln(item.popularity() + 10.0)
        val activity = item.lastActivity()
        val freshness = if (activity > 0) {
            val ageDays = ((now - activity) / day).coerceAtLeast(0.0)
            1.0 / (1.0 + ageDays / 30.0)
        } else 0.15
        weight * freshness
    }
}

/**
 * Momentum: popularity per year of existence.
 *
 * The young project gathering attention outranks the old one that simply had longer
 * to collect it, and one untouched for three months is halved. Entries with no
 * creation date are judged on popularity alone, at a heavy discount.
 */
fun momentumOrder(all: List<AppItem>): List<AppItem> {
    val now = System.currentTimeMillis()
    val day = 86_400_000L
    val year = 365.0 * day
    return all.sortedByDescending { item ->
        val born = item.addedAt
        val base = if (born > 0) {
            item.popularity() / (((now - born) / year).coerceAtLeast(0.0) + 0.5)
        } else item.popularity() * 0.1
        val stale = item.updatedAt in 1 until now - 90 * day
        if (stale) base * 0.5 else base
    }
}

/** Newest first; entries with no date at all follow, most popular first. */
fun recentOrder(all: List<AppItem>): List<AppItem> {
    val (dated, undated) = all.partition { it.lastActivity() > 0 }
    return dated.sortedByDescending { it.lastActivity() } +
        undated.sortedByDescending { it.popularity() }
}

/** `yyyy-MM-dd`, [days] ago — the form every repo host's date filter takes. */
internal fun daysAgo(days: Long): String = java.time.LocalDate.now().minusDays(days).toString()
