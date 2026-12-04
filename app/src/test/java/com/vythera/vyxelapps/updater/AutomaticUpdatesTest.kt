package com.vythera.vyxelapps.updater

import com.vythera.vyxelapps.expressive.data.Settings
import com.vythera.vyxelapps.expressive.data.model.SourceId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticUpdatesTest {
    private val pkg = "org.example.app"
    private val offer = AppScanResult("Example", pkg, "1.0", "v2.0", GitHubUpdaterSource,
        link = ScanLink.Url("https://example.org/app.apk"))
    private val enabled = Settings(autoUpdateEnabled = true)

    @Test fun requiresOptInAndAnInstallableUpdateOffer() {
        assertFalse(Settings().permitsAutomaticUpdate(offer, null, null))
        assertTrue(enabled.permitsAutomaticUpdate(offer, null, null))
        assertFalse(enabled.permitsAutomaticUpdate(offer.copy(hasUpdate = false), null, null))
        assertFalse(enabled.permitsAutomaticUpdate(offer.copy(link = ScanLink.Empty), null, null))
    }

    @Test fun respectsBothKindsOfPerAppExclusion() {
        for (settings in listOf(
            enabled.copy(autoUpdateExcludedPackages = setOf(pkg)),
            enabled.copy(excludedUpdatePackages = setOf(pkg)),
        )) assertFalse(settings.permitsAutomaticUpdate(offer, null, null))
    }

    @Test fun checksOfferedAndDownloadedVersionsAgainstTheSkipList() {
        val settings = enabled.copy(skippedUpdateVersions = setOf(skippedVersionKey(pkg, "2.0")))
        assertFalse(settings.permitsAutomaticUpdate(offer, null, null))
        assertFalse(settings.permitsAutomaticUpdate(offer.copy(newVersion = "release-2.0"), null, null, "2.0"))
        assertTrue(settings.permitsAutomaticUpdate(offer.copy(newVersion = "2.1"), null, null, "2.1"))
    }

    @Test fun rejectsDisabledSourcesConflictingLocksAndStalePreferences() {
        val changed = enabled.copy(preferredUpdateSource = SourceId.FDroid)
        val locked = enabled.copy(sourceLocks = mapOf(pkg to SourceId.FDroid))
        val disabled = enabled.copy(enabledSources = setOf(SourceId.FDroid))
        for (settings in listOf(changed, locked, disabled)) {
            assertFalse(settings.permitsAutomaticUpdate(offer, null, null))
        }
        assertTrue(changed.permitsAutomaticUpdate(offer, SourceId.FDroid, null))
    }

    @Test fun honorsPlayExclusionWithRecordedInstaller() {
        val settings = enabled.copy(excludePlayUpdates = true)
        assertFalse(settings.permitsAutomaticUpdate(offer, null, "com.android.vending"))
        assertTrue(settings.permitsAutomaticUpdate(offer, null, "com.vythera.vyxelapps"))
    }
}
