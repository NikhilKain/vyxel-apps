package com.vythera.vyxelapps

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.google.gson.Gson
import com.vythera.vyxelapps.contextTranslator
import com.vythera.vyxelapps.updater.InstalledUpdateScanner

// Home-screen widget: App of the Day as a hero card, with the pending update count.
// Reads the same vyxel_prefs entries the app persists, so it needs no network of its
// own; the app and UpdateCheckWorker call refreshAll() whenever those values change.
class TodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { runCatching { update(context, mgr, it) } }
    }

    companion object {
        fun refreshAll(context: Context) {
            WidgetPack.refreshAll(context)
            try {
                val mgr = AppWidgetManager.getInstance(context)
                mgr.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
                    .forEach { runCatching { update(context, mgr, it) } }
            } catch (_: Exception) {}
        }

        /** Also used for the preview in Settings. */
        fun views(context: Context): RemoteViews {
            val t = contextTranslator(context)
            val prefs = context.getSharedPreferences("vyxel_prefs", Context.MODE_PRIVATE)
            val pick = runCatching { Gson().fromJson(prefs.getString("today_picks", null), TodayPicks::class.java) }
                .getOrNull()?.appOfTheDay
            val scanned = InstalledUpdateScanner.cached(context).count { it.hasUpdate }
            val updateCount = maxOf(scanned, runCatching {
                com.google.gson.JsonParser.parseString(prefs.getString("cached_updates", "[]")).asJsonArray.size()
            }.getOrDefault(0))

            val views = RemoteViews(context.packageName, R.layout.widget_today_card)
            views.setTextViewText(R.id.w_label, t("App of the day").uppercase(t.locale))
            views.setTextViewText(R.id.w_title, pick?.name?.substringAfterLast('/') ?: context.getString(R.string.app_name))
            views.setTextViewText(R.id.w_detail, pick?.description?.takeIf { it.isNotBlank() }
                ?: t("A new pick from the open-source world, every day."))
            views.setTextViewText(R.id.w_action_text, t("See app"))
            views.setTextViewText(R.id.w_updates, when (updateCount) {
                0 -> t("Up to date")
                1 -> t("1 update")
                else -> t("{n} updates").replace("{n}", "$updateCount")
            })
            WidgetPack.palette(context)?.let { p ->
                val hero = context.resources.getIdentifier("w_hero" + p.suffix, "drawable", context.packageName)
                views.setInt(android.R.id.background, "setBackgroundResource", hero)
                views.setInt(R.id.w_action, "setBackgroundResource",
                    context.resources.getIdentifier("w_btn" + p.suffix, "drawable", context.packageName))
                views.setInt(R.id.w_updates_btn, "setBackgroundResource",
                    context.resources.getIdentifier("w_pill" + p.suffix, "drawable", context.packageName))
                listOf(R.id.w_label, R.id.w_title, R.id.w_detail).forEach { views.setTextColor(it, p.onSurface) }
                views.setTextColor(R.id.w_action_text, p.onPrimary)
                views.setTextColor(R.id.w_updates, p.onSurface)
                views.setInt(R.id.w_glyph, "setColorFilter", p.primary)
                views.setInt(R.id.w_updates_icon, "setColorFilter", p.primary)
                views.setInt(R.id.w_action_icon, "setColorFilter", p.onPrimary)
            }
            val open = PendingIntent.getActivity(context, 3001,
                Intent(context, MainActivity::class.java).putExtra(WidgetPack.EXTRA_DESTINATION, "today")
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            views.setOnClickPendingIntent(android.R.id.background, open)
            views.setOnClickPendingIntent(R.id.w_action, open)
            views.setOnClickPendingIntent(R.id.w_updates_btn, WidgetPack.pendingIntent(context, "updates"))
            return views
        }

        private fun update(context: Context, mgr: AppWidgetManager, id: Int) {
            mgr.updateAppWidget(id, views(context))
        }
    }
}
