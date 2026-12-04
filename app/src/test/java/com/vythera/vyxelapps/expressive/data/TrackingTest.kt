package com.vythera.vyxelapps.expressive.data

import com.google.gson.Gson
import com.vythera.vyxelapps.TrackedApp
import com.vythera.vyxelapps.expressive.data.model.*
import org.junit.Assert.*
import org.junit.Test

class TrackingTest {
    private val item=AppItem(id="GitHub:owner/app",source=SourceId.GitHub,name="Example",packageName="org.example.app",
        author="owner",sourceCodeUrl="https://github.com/owner/app",iconUrl="https://example.org/icon.png",version="2.0",updatedAt=12345L)

    @Test fun numericCatalogRepoIdsAreNotTreatedAsAndroidPackages() {
        assertEquals("",item.copy(packageName="12345").forTracking()!!.packageName)
    }
    @Test fun successfulInstallLinksOnlyTheMatchingReleaseOnlyEntry() {
        val saved=item.copy(packageName=null).forTracking()!!
        assertEquals("org.example.app",saved.linkedAfterInstall(item,"org.example.app").packageName)
        val fork=item.copy(id="GitHub:fork/app",sourceCodeUrl="https://github.com/fork/app")
        assertEquals(saved,saved.linkedAfterInstall(fork,"org.example.app"))
        assertEquals(saved,saved.linkedAfterInstall(item,""))
        val linked=saved.copy(packageName="org.original.app")
        assertEquals(linked,linked.linkedAfterInstall(item,"org.other.app"))
    }
    @Test fun trackingDoesNotRequireTheAppToBeInstalledOrHaveAPackageYet() {
        val saved=item.copy(packageName=null).forTracking()!!
        assertEquals("",saved.packageName)
        assertTrue(saved.matches(item))
        assertEquals(item.id,saved.toAppItem().id)
        assertEquals(item.version,saved.toAppItem().version)
        assertEquals(item.updatedAt,saved.toAppItem().updatedAt)
    }
    @Test fun identicalNamesAndPackagesDoNotMergeDifferentForks() {
        val saved=item.forTracking()!!
        assertFalse(saved.matches(item.copy(id="GitHub:fork/app",sourceCodeUrl="https://github.com/fork/app")))
        assertFalse(saved.matches(item.copy(id="FDroid:org.example.app",source=SourceId.FDroid,sourceCodeUrl=null)))
        assertTrue(saved.matches(item.copy(name="Renamed")))
    }
    @Test fun legacyGsonEntriesStillOpenTheCorrectRepository() {
        val saved=Gson().fromJson("""{"id":"old","packageName":"org.example.app","appName":"Example","repoFullName":"owner/app","repoUrl":"https://github.com/owner/app"}""",TrackedApp::class.java)
        assertNull(saved.sourceName);assertNull(saved.feedManaged)
        assertTrue(saved.matches(item))
        assertEquals("https://github.com/owner/app",saved.toAppItem().sourceCodeUrl)
        assertEquals("tracked:old",saved.toAppItem().id)
    }
    @Test fun legacyForksWithTheSamePackageStillHaveDistinctListKeys() {
        val a=TrackedApp("a","org.example.app","App","a/app","https://github.com/a/app")
        val b=a.copy(id="b",repoFullName="b/app",repoUrl="https://github.com/b/app")
        assertNotEquals(a.toAppItem().id,b.toAppItem().id)
    }
    @Test fun repositoryEntryAcceptsSupportedHostsAndRejectsImpersonation() {
        assertEquals(SourceId.GitHub to "https://github.com/owner/app",parseTrackingRepository("owner/app"))
        assertEquals(SourceId.GitLab to "https://gitlab.com/owner/app",parseTrackingRepository("https://gitlab.com/owner/app.git/"))
        assertEquals(SourceId.Codeberg to "https://codeberg.org/owner/app",parseTrackingRepository("https://codeberg.org/owner/app"))
        for(url in listOf("https://github.com.evil.test/owner/app","https://user@github.com/owner/app","http://github.com/owner/app","https://github.com/../app","owner")) assertNull(url,parseTrackingRepository(url))
    }
    @Test fun storeTrackingRetainsStoreIdentityWithoutInventingAGithubUrl() {
        val saved=item.copy(id="FDroid:org.example.app",source=SourceId.FDroid,sourceCodeUrl=null,website="https://f-droid.org/packages/org.example.app").forTracking()!!
        assertEquals(SourceId.FDroid,saved.toAppItem().source)
        assertNull(saved.toAppItem().sourceCodeUrl)
        assertEquals("https://f-droid.org/packages/org.example.app",saved.toAppItem().website)
    }
    @Test fun devicePlaceholdersAndOtherPlatformsCannotBeTrackedAsAndroidApps() {
        assertNull(item.copy(source=SourceId.Flathub).forTracking())
        assertNull(item.copy(id="installed:org.example.app",sourceCodeUrl=null,website=null).forTracking())
    }
}
