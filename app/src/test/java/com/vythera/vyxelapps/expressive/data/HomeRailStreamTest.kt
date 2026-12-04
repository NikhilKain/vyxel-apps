package com.vythera.vyxelapps.expressive.data

import com.vythera.vyxelapps.expressive.data.model.AppRail
import com.vythera.vyxelapps.expressive.data.model.SourceId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRailStreamTest {
    @Test fun burstKeepsEverySourceAndTheLastRevisionOfEach() = runBlocking {
        val sources=listOf(SourceId.FDroid,SourceId.GitHub,SourceId.Codeberg)
        val rails=(1..30).flatMap { revision -> sources.map { AppRail("$it-$revision",source=it,items=emptyList()) } }
        val snapshots=mutableListOf<Map<SourceId,AppRail>>()
        rails.asFlow().homeRailSnapshots().collect {snapshots+=it;delay(2)}
        assertTrue(snapshots.size<rails.size)
        assertEquals(sources.toSet(),snapshots.last().keys)
        sources.forEach {assertEquals("$it-30",snapshots.last()[it]?.title)}
    }

    @Test fun emptyStreamDoesNotReplaceAnExistingFeedWithAnEmptySnapshot() = runBlocking {
        assertTrue(emptyFlow<AppRail>().homeRailSnapshots().toList().isEmpty())
    }
}
