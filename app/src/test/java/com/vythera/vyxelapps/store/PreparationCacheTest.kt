package com.vythera.vyxelapps.store

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreparationCacheTest {
    @Test fun returningToTheSameCatalogueDoesNotPrepareItAgain() = runBlocking {
        val cache=PreparationCache<String,List<String>>()
        var calls=0
        assertEquals(listOf("app"),cache.prepare("catalogue") {calls++;listOf("app")})
        assertEquals(listOf("app"),cache.prepare("catalogue") {calls++;error("Must use prepared value")})
        assertEquals(1,calls)
    }

    @Test fun changedFiltersReplaceThePreviousPreparedValue() = runBlocking {
        val cache=PreparationCache<String,List<String>>()
        cache.prepare("all") {listOf("android","linux")}
        assertNull(cache.peek("android"))
        assertEquals(listOf("android"),cache.prepare("android") {listOf("android")})
        assertNull(cache.peek("all"))
    }

    @Test fun leavingDuringPreparationDoesNotCacheAnIncompleteResult() = runBlocking {
        val cache=PreparationCache<String,List<String>>()
        val started=CompletableDeferred<Unit>()
        val never=CompletableDeferred<List<String>>()
        val job=launch {cache.prepare("catalogue") {started.complete(Unit);never.await()}}
        started.await()
        job.cancelAndJoin()
        assertNull(cache.peek("catalogue"))
        assertEquals(listOf("ready"),cache.prepare("catalogue") {listOf("ready")})
    }
}
