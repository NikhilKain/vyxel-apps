package com.vythera.vyxelapps.updater

import com.google.gson.Gson
import com.vythera.vyxelapps.InstallHistoryEntry
import com.vythera.vyxelapps.UpdateInfo
import com.vythera.vyxelapps.expressive.data.toAppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import org.junit.Assert.*
import org.junit.Test

class UpdatePolicyTest {
    private fun result(version: String = "2.0", source: UpdaterSource = GitHubUpdaterSource) =
        AppScanResult("Example", "org.example.app", "1.0", version, source)



    @Test fun releaseOnlyTrackingWorksWithoutAPackageButHonorsDisabledSources() {
        val policy=UpdatePolicy(enabledSources=setOf(SourceId.GitHub),excludedPackages=setOf("org.example.app"),
            skippedVersions=setOf(skippedVersionKey("org.other.app","2")))
        assertTrue(policy.allowsRelease(null,SourceId.GitHub,"2"))
        assertFalse(policy.allowsRelease(null,SourceId.ApkPure,"2"))
        assertFalse(policy.allowsRelease("org.example.app",SourceId.GitHub,"2"))
        assertFalse(policy.allowsRelease("org.other.app",SourceId.GitHub,"2"))
        assertTrue(policy.allowsRelease("org.other.app",SourceId.GitHub,"3"))
    }
    @Test fun globalPreferenceWinsOverANewerMirrorWhenItHasAMatch() {
        val policy=UpdatePolicy(preferredSource=SourceId.GitHub)
        assertEquals(GitHubUpdaterSource,selectScanResults(listOf(result("2"),result("9",ApkPureUpdaterSource)),policy).single().source)
    }
    @Test fun globalPreferenceFallsBackWhenMissingOrDisabled() {
        val policy=UpdatePolicy(preferredSource=SourceId.GitHub)
        assertEquals(ApkPureUpdaterSource,selectScanResults(listOf(result("9",ApkPureUpdaterSource)),policy).single().source)
        val disabled=policy.copy(enabledSources=setOf(SourceId.ApkPure))
        assertEquals(ApkPureUpdaterSource,selectScanResults(listOf(result("2"),result("9",ApkPureUpdaterSource)),disabled).single().source)
    }
    @Test fun packageLockOverridesGlobalPreferenceButNeverSourceDisable() {
        val policy=UpdatePolicy(preferredSource=SourceId.GitHub,sourceLocks=mapOf("org.example.app" to SourceId.ApkPure))
        assertEquals(ApkPureUpdaterSource,selectScanResults(listOf(result(),result("3",ApkPureUpdaterSource)),policy).single().source)
        assertTrue(selectScanResults(listOf(result(),result("3",ApkPureUpdaterSource)),policy.copy(enabledSources=setOf(SourceId.GitHub))).isEmpty())
    }
    @Test fun skippingPreferredVersionDoesNotExposeAnAlternateMirror() {
        val policy=UpdatePolicy(preferredSource=SourceId.GitHub,skippedVersions=setOf(skippedVersionKey("org.example.app","2")))
        assertTrue(selectScanResults(listOf(result("2"),result("9",ApkPureUpdaterSource)),policy).isEmpty())
    }
    @Test fun preferredMatchWithoutAnUpdateStillPreventsSwitchingStores() {
        val policy=UpdatePolicy(preferredSource=SourceId.GitHub)
        assertFalse(selectScanResults(listOf(result("1").copy(hasUpdate=false),result("9",ApkPureUpdaterSource)),policy).single().hasUpdate)
    }
    @Test fun excludedPackageCannotReturnFromAnotherSource() {
        val policy = UpdatePolicy(excludedPackages = setOf("org.example.app"))
        for (source in listOf(GitHubUpdaterSource, ApkPureUpdaterSource, FdroidUpdaterSource)) {
            assertFalse(policy.allows(result(source = source)))
        }
        assertFalse(policy.allowsPackage("org.example.app"))
        assertTrue(policy.allowsPackage("org.other.app"))
    }

    @Test fun skipIsExactAndDoesNotSuppressTheNextReleaseOrAnotherApp() {
        val policy = UpdatePolicy(skippedVersions = setOf(skippedVersionKey("org.example.app", "v2.0")))
        assertFalse(policy.allows(result("2.0")))
        assertFalse(policy.allows(result(" V2.0 ")))
        assertTrue(policy.allows(result("2.1")))
        assertTrue(policy.allows(result("2.0-beta")))
        assertTrue(policy.allows(result("2.0").copy(packageName = "org.other.app")))
    }

    @Test fun skippedNewestReleaseDoesNotFallBackToAnOlderMirror() {
        val policy = UpdatePolicy(skippedVersions = setOf(skippedVersionKey("org.example.app", "3.0")))
        assertTrue(selectScanResults(listOf(result("2.0"), result("3.0", ApkPureUpdaterSource)), policy).isEmpty())
        assertEquals("4.0", selectScanResults(listOf(result("3.0"), result("4.0")), policy).single().newVersion)
    }

    @Test fun disabledSourceCannotWinDeduplicationOrSurviveAnOldCache() {
        val policy = UpdatePolicy(enabledSources = setOf(SourceId.GitHub))
        val cached = result("9.0", ApkPureUpdaterSource)
        assertFalse(policy.allows(cached))
        assertFalse(policy.allows(cached.toAppItem()))
        assertEquals(GitHubUpdaterSource, selectScanResults(listOf(result(), cached), policy).single().source)
        assertTrue(selectScanResults(listOf(cached), policy).isEmpty())
        assertTrue(selectScanResults(listOf(result()), policy.copy(enabledSources = emptySet())).isEmpty())
    }

    @Test fun googlePlayExclusionUsesInstallerRatherThanUpdateSource() {
        val policy = UpdatePolicy(excludePlayApps = true)
        assertFalse(policy.allows(result(), "com.android.vending"))
        assertFalse(policy.allows(result(source = ApkPureUpdaterSource), "com.google.android.feedback"))
        assertTrue(policy.allows(result(source = ApkPureUpdaterSource), "com.vythera.vyxelapps"))
        assertTrue(policy.allows(result(), null))
        assertTrue(policy.copy(excludePlayApps = false).allows(result(), "com.android.vending"))
    }

    @Test fun sourceLockDoesNotEnableADisabledStoreOrAllowAnotherStore() {
        val policy = UpdatePolicy(enabledSources = setOf(SourceId.GitHub), sourceLocks = mapOf("org.example.app" to SourceId.ApkPure))
        assertTrue(selectScanResults(listOf(result(), result(source = ApkPureUpdaterSource)), policy).isEmpty())
    }

    @Test fun unknownUpdaterSourceCannotBeMislabelledAsGithub() {
        assertFalse(UpdatePolicy().allows(result(source = UpdaterSource("unknown"))))
    }

    @Test fun cachedUpdateRetainsTheActualSourceEvenWhenInstallHistoryDiffers() {
        val update = UpdateInfo(1, "example", "1", "2", "", sourceName = "ApkPure", packageName = "org.example.app")
        val history = listOf(InstallHistoryEntry(1, "example", "owner", "1", "", packageName = "org.example.app", source = "github"))
        val restored = Gson().fromJson(Gson().toJson(update), UpdateInfo::class.java).toAppItem(history)
        assertEquals(SourceId.ApkPure, restored.source)
        assertEquals("org.example.app", restored.packageName)
        assertNull(restored.sourceCodeUrl)
    }

    @Test fun skippedVersionKeysRoundTripWithoutDiscardingChannelOrBuildMetadata() {
        val key = skippedVersionKey("org.example.app", "v2.0-beta+42")
        assertEquals("org.example.app" to "2.0-beta+42", parseSkippedVersion(key))
        assertNull(parseSkippedVersion("invalid"))
        assertNull(parseSkippedVersion("org.example.app\n"))
    }
}
