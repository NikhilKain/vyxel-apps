package com.vythera.vyxelapps.expressive.ui

import com.google.gson.Gson
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import org.junit.Assert.*
import org.junit.Test

class HomeBrowseStateTest {
    @Test fun freshTaskStartsAtHomeTopWhileReusingTheLightweightFeedCache() {
        val item=AppItem("fixture:1",SourceId.GitHub,"Example")
        val state=HomeBrowseState().apply {restore(HomeSession(rootTab="Library",selectedFeed="New",platform="Android",
            seed=123L,firstIndex=25,firstOffset=88,items=listOf(item)),restoreNavigation=false)}
        assertTrue(state.ready)
        assertEquals("Today",state.rootTab)
        assertEquals(0,state.firstIndex)
        assertEquals(0,state.firstOffset)
        assertEquals("Android",state.platform)
        assertEquals("New",state.selectedFeed)
        assertEquals(listOf(item),state.feed!!.items)
    }

    @Test fun existingTaskRestoresItsTabAndViewportAfterProcessDeath() {
        val state=HomeBrowseState().apply {restore(HomeSession(rootTab="Activity",firstIndex=14,firstOffset=75),restoreNavigation=true)}
        assertEquals("Activity",state.rootTab)
        assertEquals(14,state.firstIndex)
        assertEquals(75,state.firstOffset)
    }
    @Test fun sessionRestoresFeedOrderSelectionAndScrollAfterSerialization() {
        val state=HomeBrowseState().apply {
            restore(null)
            selectedFeed="New"
            platform="Android"
            seed=1234L
            feed=HomeFeedSnapshot("New",(1..110).map {
                AppItem("fixture:$it",SourceId.GitHub,"App $it")
            })
        }
        val saved=state.snapshot("Today",12,93)
        val gson=Gson()
        val restored=HomeBrowseState().apply {
            restore(gson.fromJson(gson.toJson(saved),HomeSession::class.java))
        }
        assertTrue(restored.ready)
        assertEquals("New",restored.selectedFeed)
        assertEquals("Android",restored.platform)
        assertEquals(1234L,restored.seed)
        assertEquals(12,restored.firstIndex)
        assertEquals(93,restored.firstOffset)
        assertEquals(100,restored.feed!!.items.size)
        assertEquals("fixture:1",restored.feed!!.items.first().id)
        assertEquals("fixture:100",restored.feed!!.items.last().id)
    }

    @Test fun missingOrObsoleteSessionFallsBackToAUsableHome() {
        val state=HomeBrowseState()
        state.restore(HomeSession(rootTab="Removed tab",selectedFeed="Removed feed",firstIndex=-3,firstOffset=-20))
        assertTrue(state.ready)
        assertEquals("Today",state.rootTab)
        assertEquals("Trending",state.selectedFeed)
        assertEquals(0,state.firstIndex)
        assertEquals(0,state.firstOffset)
    }
}
