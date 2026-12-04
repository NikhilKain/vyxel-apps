package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import org.junit.Assert.*
import org.junit.Test

class AppDiscoveryToolsTest {
    private fun app(id: String,date: Long=0,stars: Int=0)=AppItem(id,SourceId.FDroid,id,packageName="org.test.$id",updatedAt=date,stars=stars)

    @Test fun updatedOrderingKeepsRelevanceForTiesAndPutsUnknownDatesLast() {
        val items=listOf(app("unknown"),app("first",200),app("second",200),app("old",100))
        assertEquals(listOf("first","second","old","unknown"),prepareSearchResults(items,SearchOrder.Updated,false,emptySet()).map {it.id})
        assertEquals(items,prepareSearchResults(items,SearchOrder.Relevance,false,emptySet()))
    }
    @Test fun installedFilterUsesRealPackagesAndLeavesInputUnchanged() {
        val items=listOf(app("installed",stars=2),app("other",stars=100))
        assertEquals(listOf("installed"),prepareSearchResults(items,SearchOrder.Popular,true,setOf("org.test.installed")).map {it.id})
        assertEquals(2,items.size)
        assertEquals(listOf("other","installed"),prepareSearchResults(items,SearchOrder.Popular,false,emptySet()).map {it.id})
    }
    @Test fun namesAreCaseInsensitiveAndUnknownDatesAreNotInvented() {
        val items=listOf(app("zebra"),app("alpha").copy(name="Alpha"))
        assertEquals(listOf("alpha","zebra"),prepareSearchResults(items,SearchOrder.Name,false,emptySet()).map {it.id})
        assertEquals(items,prepareSearchResults(items,SearchOrder.Updated,false,emptySet()))
    }
    @Test fun sharedLinkUsesThePublishedPageAndNeverFallsBackToAnApk() {
        val item=app("sample").copy(sourceCodeUrl="https://github.com/owner/repo",downloadUrl="https://cdn.example/app.apk?token=private")
        assertEquals("https://github.com/owner/repo",item.publicListingUrl())
        assertNull(item.copy(sourceCodeUrl=null).publicListingUrl())
        assertNull(item.copy(sourceCodeUrl=item.downloadUrl).publicListingUrl())
    }
    @Test fun unsafeOrPrivateLinksAreRejectedWithSafeWebsiteFallback() {
        val item=app("sample").copy(website="https://example.org/app")
        listOf("javascript:alert(1)","file:///private/app.apk","https://user:password@example.org/repo",
            "https://example.org/app.apk","https://example.org/app?token=private").forEach {bad ->
            assertEquals(item.website,item.copy(sourceCodeUrl=bad).publicListingUrl())
        }
    }
    @Test fun numericRepositoryIdsAreNotPresentedAsAndroidPackages() {
        assertNull(app("app").copy(packageName="12345").copyableIdentifier())
        assertEquals("org.test.app",app("app").copyableIdentifier())
    }
}
