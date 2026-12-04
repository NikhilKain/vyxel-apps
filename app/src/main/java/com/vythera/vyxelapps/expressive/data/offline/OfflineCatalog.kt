package com.vythera.vyxelapps.expressive.data.offline

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.vythera.vyxelapps.expressive.core.net.Net
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId

/**
 * Every source's listing, kept on the device.
 *
 * The store could not show anything without a connection: the F-Droid indexes were
 * cached, but in `cacheDir`, which Android empties whenever storage runs low, and
 * everything else was fetched fresh on each launch. This keeps one row per app per
 * source in a database under the app's own files, so the home rails and search both
 * work offline and search answers from disk before any network call returns.
 *
 * Deliberately lightweight: a row holds what a card and a search need — name,
 * summary, icon, package, version, file URL, counts. The long description, the
 * screenshots, the changelog and a repo's release list are not stored; the app page
 * fetches them when it opens, as it always has.
 *
 * Framework SQLite with an FTS4 table, rather than Room: two tables and a handful
 * of queries do not justify an annotation processor and a new dependency.
 */
class OfflineCatalog private constructor(private val context: Context) :
    SQLiteOpenHelper(context, NAME, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE apps (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                key TEXT NOT NULL UNIQUE,
                source TEXT NOT NULL,
                updated INTEGER NOT NULL DEFAULT 0,
                hash INTEGER NOT NULL,
                payload TEXT NOT NULL
            )"""
        )
        db.execSQL("CREATE INDEX apps_source ON apps(source, updated)")
        // External-content-free FTS4: docid mirrors apps.id, kept in step by hand.
        db.execSQL("CREATE VIRTUAL TABLE apps_fts USING fts4(name, summary, pkg, author, tokenize=unicode61)")
        db.execSQL(
            """CREATE TABLE sync_state (
                source TEXT PRIMARY KEY,
                synced_at INTEGER NOT NULL,
                count INTEGER NOT NULL,
                note TEXT
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // SQLiteOpenHelper runs upgrades in a transaction. Remove FTS rows first,
            // while their app ids still exist, and preserve every other offline source.
            db.execSQL("DELETE FROM apps_fts WHERE docid IN (SELECT id FROM apps WHERE source IN ('Play','Patched'))")
            db.execSQL("DELETE FROM apps WHERE source IN ('Play','Patched')")
            db.execSQL("DELETE FROM sync_state WHERE source IN ('Play','Patched')")
        }
    }

    /** What changed in one source's rows. */
    data class Delta(val added: Int, val changed: Int, val removed: Int, val unchanged: Int) {
        val touched: Int get() = added + changed + removed
    }

    /**
     * Writes one source's rows, touching only what changed.
     *
     * Each row carries a hash of its stored form, so a sync that brings back the same
     * 4,000 F-Droid entries it brought yesterday writes the forty that moved and
     * leaves the rest alone. With [complete] the list is the source's whole listing
     * and rows missing from it are removed; without, it is a partial view — a home
     * rail, a search page — and only adds or refreshes.
     */
    fun write(source: SourceId, items: List<AppItem>, complete: Boolean): Delta {
        val db = writableDatabase
        var added = 0
        var changed = 0
        var removed = 0
        var unchanged = 0
        db.beginTransaction()
        try {
            val existing = HashMap<String, Pair<Long, Int>>()
            db.rawQuery("SELECT key, id, hash FROM apps WHERE source = ?", arrayOf(source.name)).use { c ->
                while (c.moveToNext()) existing[c.getString(0)] = c.getLong(1) to c.getInt(2)
            }
            val seen = HashSet<String>(items.size * 2)
            for (item in items) {
                if (item.source != source) continue
                val lite = item.lite()
                val payload = runCatching { Net.json.encodeToString(AppItem.serializer(), lite) }
                    .getOrNull() ?: continue
                val hash = payload.hashCode()
                seen += item.id
                val prior = existing[item.id]
                when {
                    prior == null -> {
                        val row = ContentValues().apply {
                            put("key", item.id)
                            put("source", source.name)
                            put("updated", item.updatedAt)
                            put("hash", hash)
                            put("payload", payload)
                        }
                        val id = db.insertWithOnConflict("apps", null, row, SQLiteDatabase.CONFLICT_REPLACE)
                        if (id > 0) {
                            db.insertOrThrow("apps_fts", null, lite.ftsValues(id))
                            added++
                        }
                    }
                    prior.second != hash -> {
                        val row = ContentValues().apply {
                            put("updated", item.updatedAt)
                            put("hash", hash)
                            put("payload", payload)
                        }
                        db.update("apps", row, "id = ?", arrayOf(prior.first.toString()))
                        db.delete("apps_fts", "docid = ?", arrayOf(prior.first.toString()))
                        db.insertOrThrow("apps_fts", null, lite.ftsValues(prior.first))
                        changed++
                    }
                    else -> unchanged++
                }
            }
            if (complete) {
                for ((key, row) in existing) {
                    if (key in seen) continue
                    db.delete("apps", "id = ?", arrayOf(row.first.toString()))
                    db.delete("apps_fts", "docid = ?", arrayOf(row.first.toString()))
                    removed++
                }
                val count = existing.size + added - removed
                db.insertWithOnConflict(
                    "sync_state", null,
                    ContentValues().apply {
                        put("source", source.name)
                        put("synced_at", System.currentTimeMillis())
                        put("count", count)
                        putNull("note")
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return Delta(added, changed, removed, unchanged)
    }

    /** Records why a source was not synced this time, keeping its last good time. */
    fun note(source: SourceId, note: String) {
        val db = writableDatabase
        val updated = db.update(
            "sync_state",
            ContentValues().apply { put("note", note) },
            "source = ?", arrayOf(source.name),
        )
        if (updated == 0) {
            db.insert("sync_state", null, ContentValues().apply {
                put("source", source.name)
                put("synced_at", 0L)
                put("count", 0)
                put("note", note)
            })
        }
    }

    /** When [source] last completed a full sync, or 0. */
    fun syncedAt(source: SourceId): Long =
        readableDatabase.rawQuery(
            "SELECT synced_at FROM sync_state WHERE source = ?", arrayOf(source.name),
        ).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    /**
     * Full-text search over name, summary, package and author.
     *
     * Every word is a prefix match and all must appear, so "new pi" finds NewPipe on
     * the second keystroke. Ranking is left to the caller, which already scores
     * results from every source on one scale.
     */
    fun search(query: String, sources: Set<SourceId>, limit: Int = 80): List<AppItem> {
        val terms = query.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.isNotBlank() }
            .take(6)
        if (terms.isEmpty() || sources.isEmpty()) return emptyList()
        val match = terms.joinToString(" ") { "$it*" }
        val inList = sources.joinToString(",") { "'${it.name}'" }
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT a.payload FROM apps_fts f JOIN apps a ON a.id = f.docid " +
                    "WHERE apps_fts MATCH ? AND a.source IN ($inList) LIMIT $limit",
                arrayOf(match),
            ).use { c ->
                buildList { while (c.moveToNext()) decode(c.getString(0))?.let(::add) }
            }
        }.getOrDefault(emptyList())
    }

    /** One source's rows, most recently updated first — an offline home rail. */
    fun bySource(source: SourceId, limit: Int = 120): List<AppItem> = runCatching {
        readableDatabase.rawQuery(
            "SELECT payload FROM apps WHERE source = ? ORDER BY updated DESC LIMIT $limit",
            arrayOf(source.name),
        ).use { c -> buildList { while (c.moveToNext()) decode(c.getString(0))?.let(::add) } }
    }.getOrDefault(emptyList())

    /** One package from any of [sources], for pages that know an app only by package. */
    fun byPackage(packageName: String, sources: Set<SourceId>): List<AppItem> = runCatching {
        readableDatabase.rawQuery(
            "SELECT a.payload FROM apps_fts f JOIN apps a ON a.id = f.docid WHERE f.pkg MATCH ?",
            arrayOf("\"" + packageName.lowercase().replace("\"", "") + "\""),
        ).use { c -> buildList { while (c.moveToNext()) decode(c.getString(0))?.let(::add) } }
            .filter { it.source in sources && it.packageName.equals(packageName, ignoreCase = true) }
    }.getOrDefault(emptyList())

    data class Stats(
        val apps: Int,
        val bytes: Long,
        val lastSync: Long,
        val perSource: Map<SourceId, Int>,
        val notes: Map<SourceId, String>,
    )

    fun stats(): Stats {
        val per = HashMap<SourceId, Int>()
        val notes = HashMap<SourceId, String>()
        var last = 0L
        runCatching {
            readableDatabase.rawQuery("SELECT source, COUNT(*) FROM apps GROUP BY source", null).use { c ->
                while (c.moveToNext()) {
                    runCatching { SourceId.valueOf(c.getString(0)) }.getOrNull()
                        ?.let { per[it] = c.getInt(1) }
                }
            }
            readableDatabase.rawQuery("SELECT source, synced_at, note FROM sync_state", null).use { c ->
                while (c.moveToNext()) {
                    last = maxOf(last, c.getLong(1))
                    val id = runCatching { SourceId.valueOf(c.getString(0)) }.getOrNull() ?: continue
                    c.getString(2)?.takeIf { it.isNotBlank() }?.let { notes[id] = it }
                }
            }
        }
        return Stats(per.values.sum(), sizeBytes(), last, per, notes)
    }

    /** The database and its journal, as they sit on disk. */
    fun sizeBytes(): Long {
        val file = context.getDatabasePath(NAME)
        return listOf(file, java.io.File(file.path + "-journal"), java.io.File(file.path + "-wal"))
            .sumOf { if (it.exists()) it.length() else 0L }
    }

    /**
     * Brings the database under [limitBytes], oldest entries first.
     *
     * "Oldest" is the app's own last update, not when the row was written: an app
     * nobody has touched in years is the one least likely to be looked for offline.
     * Deletes in slices sized to the overshoot, then compacts, so the file actually
     * shrinks instead of keeping the space as free pages.
     */
    fun trimTo(limitBytes: Long): Int {
        if (limitBytes <= 0) return 0
        var removed = 0
        repeat(6) {
            val size = sizeBytes()
            if (size <= limitBytes) return removed
            val db = writableDatabase
            val total = db.rawQuery("SELECT COUNT(*) FROM apps", null)
                .use { if (it.moveToFirst()) it.getInt(0) else 0 }
            if (total == 0) return removed
            val share = ((size - limitBytes).toDouble() / size).coerceIn(0.02, 0.9)
            val slice = (total * share).toInt().coerceAtLeast(50)
            val ids = db.rawQuery(
                "SELECT id FROM apps ORDER BY updated ASC LIMIT $slice", null,
            ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
            db.beginTransaction()
            try {
                ids.chunked(500).forEach { chunk ->
                    val list = chunk.joinToString(",")
                    db.execSQL("DELETE FROM apps WHERE id IN ($list)")
                    db.execSQL("DELETE FROM apps_fts WHERE docid IN ($list)")
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            removed += ids.size
            runCatching { db.execSQL("VACUUM") }
        }
        return removed
    }

    fun clear() {
        val db = writableDatabase
        db.execSQL("DELETE FROM apps")
        db.execSQL("DELETE FROM apps_fts")
        db.execSQL("DELETE FROM sync_state")
        runCatching { db.execSQL("VACUUM") }
    }

    private fun decode(payload: String): AppItem? =
        runCatching { Net.json.decodeFromString(AppItem.serializer(), payload) }.getOrNull()

    private fun AppItem.ftsValues(docId: Long) = ContentValues().apply {
        put("docid", docId)
        put("name", name)
        put("summary", summary)
        put("pkg", packageName.orEmpty())
        put("author", author.orEmpty())
    }

    companion object {
        const val NAME = "offline_catalog.db"
        private const val VERSION = 2

        @Volatile
        private var instance: OfflineCatalog? = null

        fun get(context: Context): OfflineCatalog =
            instance ?: synchronized(this) {
                instance ?: OfflineCatalog(context.applicationContext).also { instance = it }
            }
    }
}

/**
 * The card-and-search subset of an entry.
 *
 * Page-only fields are dropped: they are the bulk of an entry's size and are fetched
 * fresh when the page opens anyway. The summary is capped because some sources put
 * their whole description there.
 */
internal fun AppItem.lite(): AppItem = copy(
    summary = summary.take(280),
    description = "",
    screenshots = emptyList(),
    changelog = null,
    splitUrls = emptyList(),
    antiFeatures = antiFeatures.take(6),
    categories = categories.take(4),
)
