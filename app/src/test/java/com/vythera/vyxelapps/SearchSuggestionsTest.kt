package com.vythera.vyxelapps

import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.source.searchSuggestions
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSuggestionsTest {
    @Test fun suggestionsExcludeUnresolvedCodeRepositoriesButKeepInstallableApps() {
        val library=AppItem("github:fastjson",SourceId.GitHub,"fastjson",summary="Fast JSON processing")
        val app=AppItem("github:player",SourceId.GitHub,"Player",summary="A music player",
            downloadUrl="https://example.org/player.apk")
        val storeApp=AppItem("fdroid:notes",SourceId.FDroid,"Notes",summary="Private notes")
        assertEquals(listOf(app,storeApp),searchSuggestions(listOf(library,app,storeApp),setOf(SourceId.GitHub,SourceId.FDroid)))
    }

    @Test fun disabledSourcesNeverLeakIntoSuggestions() {
        val app=AppItem("github:player",SourceId.GitHub,"Player",downloadUrl="https://example.org/player.apk")
        val storeApp=AppItem("fdroid:notes",SourceId.FDroid,"Notes")
        assertEquals(listOf(storeApp),searchSuggestions(listOf(app,storeApp),setOf(SourceId.FDroid)))
    }
}
