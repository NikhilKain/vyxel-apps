package com.vythera.vyxelapps

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.drawable.toBitmap
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.vythera.vyxelapps.updater.InstalledUpdateScanner

data class WidgetRequest(val destination: String, val sequence: Long = System.nanoTime())

/**
 * Every Vyxel home-screen widget except App of the Day.
 *
 * The layouts follow Android's widget guidance: the system corner radius, system
 * colours on Android 12 and later (with light and dark fallbacks before), a header
 * whose icon is always shown, 48dp touch targets, and content that is dropped rather
 * than squeezed as the widget gets smaller. Nothing here touches the network; the
 * app and the update worker call [refreshAll] when the data changes.
 */
object WidgetPack {
    const val EXTRA_DESTINATION = "com.vythera.vyxelapps.WIDGET_DESTINATION"
    internal const val ACTION_REFRESH = "com.vythera.vyxelapps.WIDGET_REFRESH"

    /** The free widgets, in the order Settings' widget card shows them. */
    val providers = listOf(SearchWidgetProvider::class.java, UpdatesWidgetProvider::class.java,
        TrackedWidgetProvider::class.java, CompactSearchWidgetProvider::class.java,
        CompactUpdatesWidgetProvider::class.java, CompactTrackedWidgetProvider::class.java)
    val destinations = listOf("search", "updates", "tracked", "search", "updates", "tracked")
    private val extraDestinations = setOf("library", "today")

    fun request(intent: Intent?): WidgetRequest? = intent?.getStringExtra(EXTRA_DESTINATION)
        ?.takeIf { it in destinations || it in extraDestinations }?.let { WidgetRequest(it) }

    fun pendingIntent(context: Context, destination: String): PendingIntent = PendingIntent.getActivity(
        context, destination.hashCode(), Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_DESTINATION, destination)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun refreshIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 7301, Intent(context, UpdatesWidgetProvider::class.java).setAction(ACTION_REFRESH),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun refreshAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        providers.forEachIndexed { index, provider ->
            runCatching { manager.getAppWidgetIds(ComponentName(context, provider)) }.getOrDefault(IntArray(0)).forEach {
                runCatching { update(context, manager, it, destinations[index], compact = index >= 3) }
            }
        }
    }

    /** Starts an update check from the widget's refresh button. */
    internal fun startCheck(context: Context) {
        context.getSharedPreferences("vyxel_prefs", Context.MODE_PRIVATE).edit()
            .putLong("widget_checking_until", System.currentTimeMillis() + 3 * 60_000).apply()
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("vyxel_widget_check", ExistingWorkPolicy.KEEP, request)
        refreshAll(context)
    }

    // ── Styles ────────────────────────────────────────────────────────────────

    /** A fixed widget look. Null means the layout's own system colours. */
    internal data class Palette(
        val suffix: String, val onSurface: Int, val variant: Int, val primary: Int, val onPrimary: Int, val onTonal: Int,
    )

    /** The open-core widgets always follow the system colours. */
    @Suppress("UNUSED_PARAMETER")
    internal fun palette(context: Context): Palette? = null

    private fun drawable(context: Context, base: String, p: Palette?): Int =
        context.resources.getIdentifier(base + (p?.suffix ?: ""), "drawable", context.packageName)

    private fun RemoteViews.background(id: Int, context: Context, base: String, p: Palette?) {
        if (p != null) setInt(id, "setBackgroundResource", drawable(context, base, p))
    }

    private fun RemoteViews.color(p: Palette?, pick: (Palette) -> Int, vararg ids: Int) {
        if (p != null) ids.forEach { setTextColor(it, pick(p)) }
    }

    private fun RemoteViews.tint(p: Palette?, pick: (Palette) -> Int, vararg ids: Int) {
        if (p != null) ids.forEach { setInt(it, "setColorFilter", pick(p)) }
    }

    private fun color(context: Context, res: Int) = context.getColor(res)

    // ── Data ──────────────────────────────────────────────────────────────────

    private fun JsonObject.text(key: String): String = runCatching {
        get(key)?.takeUnless { it.isJsonNull }?.asString.orEmpty()
    }.getOrDefault("")

    private fun records(context: Context, key: String): List<JsonObject> = runCatching {
        JsonParser.parseString(context.getSharedPreferences("vyxel_prefs", Context.MODE_PRIVATE).getString(key, null)).asJsonArray
            .mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
    }.getOrDefault(emptyList())

    private data class Entry(val name: String, val detail: String, val trail: String = "", val packageName: String? = null)

    private fun updateEntries(context: Context): List<Entry> {
        val scanned = InstalledUpdateScanner.cached(context).filter { it.hasUpdate }.distinctBy { it.packageName }
        val fromScan = scanned.map {
            Entry(it.appName, listOf(it.currentVersion, it.newVersion).filter(String::isNotBlank).joinToString(" → "),
                "", it.packageName)
        }
        val seen = fromScan.mapNotNull { it.packageName }.toSet()
        val fromRepos = records(context, "cached_updates").mapNotNull { entry ->
            val pkg = entry.text("packageName").ifBlank { null }
            if (pkg != null && pkg in seen) return@mapNotNull null
            Entry(entry.text("repoName").substringAfterLast("/"),
                listOf(entry.text("currentTag"), entry.text("latestTag")).filter(String::isNotBlank).joinToString(" → "), "", pkg)
        }
        return fromScan + fromRepos
    }

    private fun trackedEntries(context: Context): List<Entry> = runCatching {
        val prefs = context.getSharedPreferences("vyxel_prefs", Context.MODE_PRIVATE)
        val settings = prefs.getString("settings", null) ?: prefs.getString("app_settings_v2", null)
        JsonParser.parseString(settings).asJsonObject.getAsJsonArray("trackedApps")
            .mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
            .map { Entry(it.text("appName").ifBlank { it.text("packageName") }, it.text("repoFullName"), "", it.text("packageName").ifBlank { null }) }
    }.getOrDefault(emptyList())

    private fun appIcon(context: Context, packageName: String?, px: Int = 96): Bitmap? = packageName?.takeIf { it.isNotBlank() }?.let {
        runCatching { context.packageManager.getApplicationIcon(it).toBitmap(px, px) }.getOrNull()
    }

    private fun checkedLine(context: Context): String {
        val t = contextTranslator(context)
        val prefs = context.getSharedPreferences("vyxel_prefs", Context.MODE_PRIVATE)
        if (prefs.getLong("widget_checking_until", 0) > System.currentTimeMillis()) return t("Checking…")
        val at = prefs.getLong("installed_update_scan_at", 0)
        if (at <= 0) return t("Tap ↻ to check")
        return t("Checked {time}").replace("{time}", DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString())
    }

    private fun names(context: Context, entries: List<Entry>): String {
        val t = contextTranslator(context)
        val first = entries.take(2).joinToString(", ") { it.name }
        return if (entries.size > 2) t("{apps} and {n} more").replace("{apps}", first).replace("{n}", "${entries.size - 2}") else first
    }

    // ── Views ─────────────────────────────────────────────────────────────────

    /** Shared by the launcher and Settings' previews. */
    fun views(context: Context, destination: String, expanded: Boolean = false, compact: Boolean = false, rows: Int = if (expanded) 2 else 0): RemoteViews {
        val p = palette(context)
        return when {
            destination == "search" -> searchViews(context, compact, p)
            compact -> countViews(context, destination, p)
            else -> listViews(context, destination, rows, p)
        }
    }

    private fun searchViews(context: Context, compact: Boolean, p: Palette?): RemoteViews {
        val t = contextTranslator(context)
        val views = RemoteViews(context.packageName, if (compact) R.layout.widget_search_small else R.layout.widget_search_bar)
        views.background(android.R.id.background, context, "w_pill", p)
        views.setTextViewText(R.id.w_hint, t(if (compact) "Search" else "Search apps"))
        views.color(p, { it.variant }, R.id.w_hint)
        views.tint(p, { it.variant }, R.id.w_glyph)
        views.setOnClickPendingIntent(android.R.id.background, pendingIntent(context, "search"))
        if (!compact) {
            val count = updateEntries(context).size
            views.setViewVisibility(R.id.w_badge, if (count > 0) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.w_badge, if (count > 99) "99+" else "$count")
            views.background(R.id.w_updates_icon, context, "w_tonal", p)
            views.background(R.id.w_library_btn, context, "w_tonal", p)
            views.background(R.id.w_badge, context, "w_btn", p)
            views.tint(p, { it.onTonal }, R.id.w_updates_icon, R.id.w_library_btn)
            views.color(p, { it.onPrimary }, R.id.w_badge)
            views.setContentDescription(R.id.w_updates_btn, t("Updates"))
            views.setContentDescription(R.id.w_library_btn, t("Library"))
            views.setOnClickPendingIntent(R.id.w_search, pendingIntent(context, "search"))
            views.setOnClickPendingIntent(R.id.w_updates_btn, pendingIntent(context, "updates"))
            views.setOnClickPendingIntent(R.id.w_library_btn, pendingIntent(context, "library"))
        }
        return views
    }

    private fun countViews(context: Context, destination: String, p: Palette?): RemoteViews {
        val t = contextTranslator(context)
        val views = RemoteViews(context.packageName, R.layout.widget_count)
        val tracked = destination == "tracked"
        val count = if (tracked) trackedEntries(context).size else updateEntries(context).size
        views.setImageViewResource(R.id.w_glyph, if (tracked) R.drawable.w_ic_tracked else if (count == 0) R.drawable.w_ic_check else R.drawable.w_ic_update)
        views.setTextViewText(R.id.w_count, "$count")
        views.setTextViewText(R.id.w_caption, t(when {
            tracked -> if (count == 1) "app tracked" else "apps tracked"
            count == 0 -> "Up to date"
            count == 1 -> "update ready"
            else -> "updates ready"
        }))
        views.background(android.R.id.background, context, "w_bg", p)
        views.background(R.id.w_glyph, context, "w_chip", p)
        views.tint(p, { it.onTonal }, R.id.w_glyph)
        views.color(p, { it.onSurface }, R.id.w_count)
        views.color(p, { it.variant }, R.id.w_caption)
        views.setOnClickPendingIntent(android.R.id.background, pendingIntent(context, destination))
        return views
    }

    private fun listViews(context: Context, destination: String, rows: Int, p: Palette?): RemoteViews {
        val t = contextTranslator(context)
        val views = RemoteViews(context.packageName, R.layout.widget_list)
        val entries = when (destination) {
            "tracked" -> trackedEntries(context)
            else -> updateEntries(context)
        }
        val count = entries.size
        val target = destination
        when (destination) {
            "tracked" -> {
                views.setImageViewResource(R.id.w_glyph, R.drawable.w_ic_tracked)
                views.setTextViewText(R.id.w_title, t("Tracked apps"))
                views.setTextViewText(R.id.w_sub, t("Releases from their repositories"))
                views.setTextViewText(R.id.w_caption, t(if (count == 1) "app tracked" else "apps tracked"))
                views.setTextViewText(R.id.w_detail, if (count == 0) t("Link an installed app to its repository") else names(context, entries))
                views.setTextViewText(R.id.w_action_text, t("Manage"))
                views.setViewVisibility(R.id.w_refresh, View.GONE)
            }
            else -> {
                views.setImageViewResource(R.id.w_glyph, if (count == 0) R.drawable.w_ic_check else R.drawable.w_ic_update)
                views.setTextViewText(R.id.w_title, t("Updates"))
                views.setTextViewText(R.id.w_sub, checkedLine(context))
                views.setTextViewText(R.id.w_caption, t(when (count) { 0 -> "All up to date"; 1 -> "update ready"; else -> "updates ready" }))
                val checked = InstalledUpdateScanner.cached(context).size
                views.setTextViewText(R.id.w_detail, when {
                    count > 0 -> names(context, entries)
                    checked > 0 -> t("{n} apps checked").replace("{n}", "$checked")
                    else -> t("Check your apps for new versions")
                })
                views.setTextViewText(R.id.w_action_text, t(if (count > 0) "Update all" else "Open"))
                views.setContentDescription(R.id.w_refresh, t("Check for updates"))
                views.setOnClickPendingIntent(R.id.w_refresh, refreshIntent(context))
            }
        }
        views.setTextViewText(R.id.w_count, "$count")

        // Rows when there is room; otherwise a strip of app icons.
        val shown = entries.take(rows)
        val rowIds = listOf(R.id.w_row_1, R.id.w_row_2, R.id.w_row_3, R.id.w_row_4)
        val nameIds = listOf(R.id.w_name_1, R.id.w_name_2, R.id.w_name_3, R.id.w_name_4)
        val detailIds = listOf(R.id.w_detail_1, R.id.w_detail_2, R.id.w_detail_3, R.id.w_detail_4)
        val trailIds = listOf(R.id.w_trail_1, R.id.w_trail_2, R.id.w_trail_3, R.id.w_trail_4)
        val initialIds = listOf(R.id.w_initial_1, R.id.w_initial_2, R.id.w_initial_3, R.id.w_initial_4)
        val iconIds = listOf(R.id.w_icon_1, R.id.w_icon_2, R.id.w_icon_3, R.id.w_icon_4)
        shown.forEachIndexed { i, entry ->
            views.setViewVisibility(rowIds[i], View.VISIBLE)
            views.setTextViewText(nameIds[i], entry.name)
            views.setTextViewText(detailIds[i], entry.detail)
            views.setTextViewText(trailIds[i], entry.trail)
            views.setTextViewText(initialIds[i], entry.name.take(1).uppercase())
            appIcon(context, entry.packageName)?.let {
                views.setImageViewBitmap(iconIds[i], it)
                views.setViewVisibility(iconIds[i], View.VISIBLE)
                views.setViewVisibility(initialIds[i], View.GONE)
            }
            views.background(rowIds[i], context, "w_row", p)
            views.background(initialIds[i], context, "w_avatar", p)
        }
        val avatarIds = listOf(R.id.w_av_1, R.id.w_av_2, R.id.w_av_3, R.id.w_av_4)
        val icons = if (shown.isEmpty()) entries.mapNotNull { appIcon(context, it.packageName, 72) }.take(4) else emptyList()
        icons.forEachIndexed { i, bitmap ->
            views.setImageViewBitmap(avatarIds[i], bitmap)
            views.setViewVisibility(avatarIds[i], View.VISIBLE)
            views.background(avatarIds[i], context, "w_avatar", p)
        }
        val hidden = count - maxOf(shown.size, icons.size)
        views.setTextViewText(R.id.w_more, if (hidden > 0 && (icons.isNotEmpty() || shown.isNotEmpty())) "+$hidden" else "")

        views.background(android.R.id.background, context, "w_bg", p)
        views.background(R.id.w_glyph, context, "w_chip", p)
        views.background(R.id.w_refresh, context, "w_tonal", p)
        views.background(R.id.w_action, context, "w_btn", p)
        views.tint(p, { it.onTonal }, R.id.w_glyph, R.id.w_refresh)
        views.tint(p, { it.onPrimary }, R.id.w_action_icon)
        views.color(p, { it.onSurface }, R.id.w_title, R.id.w_count, R.id.w_caption, *nameIds.toIntArray())
        views.color(p, { it.variant }, R.id.w_sub, R.id.w_detail, R.id.w_more, *detailIds.toIntArray())
        views.color(p, { it.primary }, *trailIds.toIntArray())
        views.color(p, { it.onPrimary }, R.id.w_action_text)
        views.color(p, { it.onTonal }, *initialIds.toIntArray())
        val action = pendingIntent(context, target)
        views.setOnClickPendingIntent(android.R.id.background, action)
        views.setOnClickPendingIntent(R.id.w_action, action)
        return views
    }

    /** Rows that fit the widget's current height. */
    private fun rowsFor(heightDp: Int): Int = ((heightDp - 190) / 58).coerceIn(0, 4)

    fun update(context: Context, manager: AppWidgetManager, id: Int, destination: String, compact: Boolean = false) {
        val options = manager.getAppWidgetOptions(id)
        val portrait = context.resources.configuration.orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val height = options.getInt(if (portrait) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
            else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        manager.updateAppWidget(id, views(context, destination, compact = compact, rows = rowsFor(height)))
    }
}

abstract class PackWidgetProvider(private val destination: String, private val compact: Boolean = false) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { runCatching { WidgetPack.update(context, manager, it, destination, compact) } }
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        runCatching { WidgetPack.update(context, manager, id, destination, compact) }
    }
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == WidgetPack.ACTION_REFRESH) { WidgetPack.startCheck(context); return }
        super.onReceive(context, intent)
    }
}
class SearchWidgetProvider : PackWidgetProvider("search")
class UpdatesWidgetProvider : PackWidgetProvider("updates")
class TrackedWidgetProvider : PackWidgetProvider("tracked")
class CompactSearchWidgetProvider : PackWidgetProvider("search", true)
class CompactUpdatesWidgetProvider : PackWidgetProvider("updates", true)
class CompactTrackedWidgetProvider : PackWidgetProvider("tracked", true)
