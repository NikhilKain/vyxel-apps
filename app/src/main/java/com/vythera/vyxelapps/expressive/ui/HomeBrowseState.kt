package com.vythera.vyxelapps.expressive.ui

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.vythera.vyxelapps.expressive.data.model.AppItem
import java.io.File

data class HomeFeedSnapshot(val tab: String, val items: List<AppItem>)

/** Bounded presentation cache survives detail pages and activity recreation. */
class HomeBrowseState {
    var ready by mutableStateOf(false)
    var candidates: List<AppItem> = emptyList()
    var feed: HomeFeedSnapshot? = null
    var restoringSession: Boolean = false
    var rootTab: String = "Today"
    var selectedFeed: String = "Trending"
    var platform: String? = null
    var seed: Long = System.nanoTime()
    var firstIndex: Int = 0
    var firstOffset: Int = 0

    fun restore(snapshot: HomeSession?, restoreNavigation: Boolean = true) {
        if(snapshot!=null) {
            rootTab=if(restoreNavigation) snapshot.rootTab.takeIf {it in ROOT_TABS} ?: "Today" else "Today"
            selectedFeed=snapshot.selectedFeed.takeIf {it in FEEDS} ?: "Trending"
            platform=snapshot.platform
            seed=snapshot.seed
            firstIndex=if(restoreNavigation) snapshot.firstIndex.coerceAtLeast(0) else 0
            firstOffset=if(restoreNavigation) snapshot.firstOffset.coerceAtLeast(0) else 0
            feed=HomeFeedSnapshot(selectedFeed,snapshot.items.take(100))
            restoringSession=snapshot.items.isNotEmpty()
        }
        ready=true
    }

    fun snapshot(tab: String, index: Int, offset: Int) = HomeSession(
        rootTab=tab,selectedFeed=selectedFeed,platform=platform,seed=seed,
        firstIndex=index,firstOffset=offset,
        items=feed?.takeIf {it.tab==selectedFeed}?.items.orEmpty().take(100),
    )

    private companion object {
        val ROOT_TABS=setOf("Today","Explore","Search","Activity","Library","Settings")
        val FEEDS=setOf("Trending","New","Updated","For you")
    }
}

/** Public catalogue rows and UI coordinates only; no account or installation data. */
data class HomeSession(
    val rootTab: String = "Today",
    val selectedFeed: String = "Trending",
    val platform: String? = null,
    val seed: Long = 0L,
    val firstIndex: Int = 0,
    val firstOffset: Int = 0,
    val items: List<AppItem> = emptyList(),
)

/** Called on IO. Atomic replacement keeps a killed write from corrupting the session. */
class HomeSessionStore(context: Context) {
    private val file=AtomicFile(File(context.filesDir,"home-session.json"))
    private val gson=Gson()
    fun read(): HomeSession? = runCatching {
        file.openRead().bufferedReader().use {gson.fromJson(it,HomeSession::class.java)}
    }.getOrNull()

    fun write(session: HomeSession) {
        val output=file.startWrite()
        try {
            output.write(gson.toJson(session).toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch(error: Exception) {
            file.failWrite(output)
            throw error
        }
    }
}
