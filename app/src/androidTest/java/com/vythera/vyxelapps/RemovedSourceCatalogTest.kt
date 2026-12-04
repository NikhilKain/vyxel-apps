package com.vythera.vyxelapps

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vythera.vyxelapps.expressive.data.offline.OfflineCatalog
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** An isolated database: never modifies the user's actual offline catalogue. */
@RunWith(AndroidJUnit4::class)
class RemovedSourceCatalogTest {
    @Test fun upgradePreservesOtherSourcesAndTheirSearchRows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val helper = OfflineCatalog.get(context)
        SQLiteDatabase.create(null).use { db ->
            helper.onCreate(db)
            listOf("Play", "Patched", "FDroid", "Aurora").forEachIndexed { index, source ->
                val id = index + 1
                db.execSQL("INSERT INTO apps(id,key,source,hash,payload) VALUES(?,?,?,0,'{}')",
                    arrayOf<Any>(id, source, source))
                db.execSQL("INSERT INTO apps_fts(docid,name) VALUES(?,?)", arrayOf<Any>(id, source))
                db.execSQL("INSERT INTO sync_state(source,synced_at,count) VALUES(?,1,1)", arrayOf(source))
            }
            repeat(2) { helper.onUpgrade(db, 1, 2) }
            fun values(sql: String): List<String> = db.rawQuery(sql, null).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            assertEquals(listOf("Aurora", "FDroid"), values("SELECT source FROM apps ORDER BY source"))
            assertEquals(listOf("Aurora", "FDroid"), values("SELECT source FROM sync_state ORDER BY source"))
            assertEquals(listOf("FDroid"), values("SELECT name FROM apps_fts WHERE apps_fts MATCH 'FDroid'"))
            assertEquals(emptyList<String>(), values("SELECT name FROM apps_fts WHERE apps_fts MATCH 'Play OR Patched'"))
        }
    }
}
