package com.vythera.vyxelapps

/**
 * The curated home queries, kept from the Classic shell.
 *
 * These are search strings that were tuned against live results rather than
 * guessed: the star floors are what separates a category that returns apps from
 * one that returns awesome-lists, and they differ per topic because the topics
 * are not equally populated. Expressive has nothing equivalent — it fetches one
 * generic `topic:android-app` page — so this is the one piece of Classic's home
 * screen worth outliving the screen itself.
 *
 * [COLLECTIONS] in AppData covers thirteen more categories, with icons and
 * subtitles; these are the chip-row queries that sat above it.
 */

/** The default home feed: popular Android apps that actually ship an APK. */
const val Q_TRENDING = "topic:android apk stars:>500"

/**
 * The Open source chip's sentinel query.
 *
 * Never sent as-is — the chip swaps it for [Q_TRENDING]. A topic search for
 * "open-source" returns curated link lists rather than installable apps, and
 * every app Vyxel carries is open source anyway.
 */
const val Q_OPEN_SOURCE = "topic:android open-source"

/** The announcements channel, opened by the header's Telegram mark. */
const val VYXEL_TELEGRAM_URL = "https://t.me/vyxelapps_announcement"

/** The support group, where the help assistant sends what it cannot answer. */
const val VYXEL_COMMUNITY_URL = "https://t.me/vythera_apps"

const val Q_MEDIA        = "topic:android media player stars:>100"
const val Q_TOOLS        = "topic:android utility tool stars:>100"
const val Q_GAMES        = "topic:android game emulator stars:>100"
const val Q_BROWSERS     = "topic:android browser privacy stars:>50"
const val Q_PRODUCTIVITY = "topic:android productivity notes stars:>50"
const val Q_SECURITY     = "topic:android security stars:>50"
const val Q_DEVTOOLS     = "topic:android developer-tools stars:>50"
const val Q_PHOTO        = "topic:android photo video editor stars:>100"
const val Q_MUSIC        = "topic:android music audio stars:>100"
const val Q_FINANCE      = "topic:android finance banking stars:>100"
const val Q_EDUCATION    = "topic:android education learning stars:>100"
const val Q_FITNESS      = "topic:android fitness health workout stars:>100"
const val Q_ART          = "topic:android art design creative stars:>100"
const val Q_NEWS         = "topic:android news reader stars:>100"
const val Q_SOCIAL       = "topic:android social network stars:>100"
const val Q_CLOUD        = "topic:android cloud storage files stars:>100"
const val Q_COOKING      = "topic:android cooking food recipe stars:>50"
