package com.vythera.vyxelapps

import com.google.gson.Gson
import com.vythera.vyxelapps.expressive.data.toAppItem
import com.vythera.vyxelapps.expressive.data.toGitHubRepo
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.source.discoveryCandidates
import com.vythera.vyxelapps.expressive.data.source.trendingOrder
import org.junit.Assert.*
import org.junit.Test

class Release115RegressionTest {
    @Test fun forksWithIdenticalPackageNamesKeepSeparateIdentities() {
        val first=AppItem("one",SourceId.GitHub,"Music",packageName="org.example.music",sourceCodeUrl="https://github.com/alice/music")
        val fork=first.copy(id="two",sourceCodeUrl="https://github.com/bob/music")
        assertNotEquals(first.dedupeKey,fork.dedupeKey)
        assertNotEquals(first.toGitHubRepo().id,fork.toGitHubRepo().id)
    }
    @Test fun ownerlessUrlNeverTreatsGithubDotComAsOwner() {
        val item=AppItem("bad",SourceId.GitHub,"app",sourceCodeUrl="https://github.com/app")
        assertEquals("",item.toGitHubRepo().owner.login)
    }
    @Test fun defaultApkAvoidsDebugUniversalWhenReleaseExists() {
        val debug=ReleaseAsset("app-universal-debug.apk","https://example.org/debug.apk",1000,"application/vnd.android.package-archive")
        val release=debug.copy(name="app-universal-release.apk",browser_download_url="https://example.org/release.apk",size=500)
        assertEquals(release,detectBestApk(listOf(debug,release))?.asset)
    }
    @Test fun updateWithoutHistoryKeepsRepositoryOwner() {
        val update=UpdateInfo(15,"health-connect-webhook","v1.9.14","v1.9.25","", "mcnaveen")
        val item=update.toAppItem()
        assertEquals("https://github.com/mcnaveen/health-connect-webhook",item.sourceCodeUrl)
        assertEquals("mcnaveen",item.toGitHubRepo().owner.login)
        assertEquals("health-connect-webhook",item.toGitHubRepo().name)
        assertEquals("mcnaveen/health-connect-webhook",update.fullName)
    }
    @Test fun oldGsonRecordRecoversOwnerFromNewestHistory() {
        val update=Gson().fromJson("""{"repoId":15,"repoName":"app","currentTag":"1","latestTag":"2","changelog":""}""",UpdateInfo::class.java)
        val newest=InstallHistoryEntry(15,"app","new-owner","1","",installedAt=20)
        val oldest=newest.copy(ownerLogin="old-owner",installedAt=10)
        assertEquals("https://github.com/new-owner/app",update.toAppItem(listOf(newest,oldest)).sourceCodeUrl)
        assertNull(update.toAppItem().sourceCodeUrl)
    }
    @Test fun discoveryExcludesKnownAbandonedAppsButKeepsMaintainedOldApps() {
        val now=System.currentTimeMillis()
        val day=86_400_000L
        val old=AppItem("old",SourceId.GitHub,"Old",updatedAt=now-8*365*day,stars=100_000)
        val maintained=old.copy(id="maintained",updatedAt=now-day,addedAt=now-10*365*day,stars=200)
        assertEquals(listOf(maintained),discoveryCandidates(listOf(old,maintained),now))
        assertEquals(listOf(maintained),trendingOrder(listOf(old,maintained)))
    }
}
