package com.vythera.vyxelapps

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.vythera.vyxelapps.expressive.core.net.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Credentials are erased before any screen starts. HTTP responses have opaque cache
 * names, so that disposable cache is evicted once; retained offline rows are untouched.
 * Completion is recorded only after successful cleanup, allowing a failed run to retry.
 */
object RemovedSourcesMigration {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun beforeStartup(context: Context) {
        val credentials = File(context.filesDir, "play-auth.json")
        if (credentials.exists() && !credentials.delete()) {
            android.util.Log.w("SourceMigration", "Credential cleanup will retry at next startup")
        }
        val prefs = context.getSharedPreferences("vyxel_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("removed_source_records_v1", false)) return
        runCatching {
            fun array(key: String): JsonArray? = prefs.getString(key, null)?.let {
                JsonParser.parseString(it).takeIf { value -> value.isJsonArray }?.asJsonArray
            }
            val removedIds = array("install_history")?.mapNotNull { value ->
                val entry = value.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                if (isRemovedSource(entry.string("source"))) entry.string("repoId") else null
            }.orEmpty().toSet()
            val editor = prefs.edit()
            array("cached_updates")?.let { updates ->
                editor.putString("cached_updates", JsonArray().apply {
                    updates.forEach { value ->
                        val entry = value.takeIf { it.isJsonObject }?.asJsonObject
                        if (entry != null && !isRemovedSource(entry.string("source")) &&
                            entry.string("repoId") !in removedIds) add(value)
                    }
                }.toString())
            }
            // History remains an archive. Its adapter handles the removed source as a
            // device-only entry; old tracked records explicitly tied to it are skipped.
            for (key in listOf("settings", "app_settings_v2")) {
                val raw = prefs.getString(key, null) ?: continue
                val settings = JsonParser.parseString(raw).takeIf { it.isJsonObject }?.asJsonObject ?: continue
                settings.getAsJsonArray("trackedApps")?.let { tracked ->
                    settings.add("trackedApps", JsonArray().apply {
                        tracked.forEach { value ->
                            val entry = value.takeIf { it.isJsonObject }?.asJsonObject
                            if (entry != null && !isRemovedSource(entry.string("source"))) add(value)
                        }
                    })
                    editor.putString(key, settings.toString())
                }
            }
            check(editor.putBoolean("removed_source_records_v1", true).commit())
        }.onFailure {
            android.util.Log.w("SourceMigration", "Saved-record cleanup will retry", it)
        }
    }

    fun cleanCache(context: Context) {
        val prefs = context.getSharedPreferences("vyxel_prefs", Context.MODE_PRIVATE)
        scope.launch {
            // Open even when offline browsing is disabled, so upgrades remove retired
            // catalogue records at startup. SQLiteOpenHelper versions this transaction.
            runCatching {
                com.vythera.vyxelapps.expressive.data.offline.OfflineCatalog.get(context).writableDatabase
            }.onFailure { android.util.Log.w("SourceMigration", "Catalogue cleanup will retry", it) }
            if (prefs.getBoolean("removed_source_http_v1", false)) return@launch
            runCatching {
                Net.client().cache?.evictAll()
                check(prefs.edit().putBoolean("removed_source_http_v1", true).commit())
            }.onFailure { android.util.Log.w("SourceMigration", "Cache cleanup will retry", it) }
        }
    }

    private fun JsonObject.string(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString
}
