package com.vythera.vyxelapps

import com.vythera.vyxelapps.expressive.install.InstalledApp
import com.vythera.vyxelapps.updater.AppScanResult
import com.vythera.vyxelapps.updater.UpdaterSource
import org.junit.Assert.*
import org.junit.Test

class InstalledReconciliationTest {
    private val pkg = "example.lifecycle"
    private val history = listOf(InstallHistoryEntry(1, "example", "owner", "1.0", "", packageName = pkg))
    private val update = UpdateInfo(1, "example", "1.0", "2.0", "")
    private val scan = AppScanResult("Example", pkg, "1.0", "2.0", UpdaterSource("GitHub"))
    private fun device(version: String) = mapOf(pkg to InstalledApp(pkg, version, 2, false))

    @Test fun newerOfferSurvivesForOlderInstalledVersion() {
        assertEquals(listOf(update), currentReleaseUpdates(listOf(update), history, device("1.0")))
        assertTrue(currentScanResults(listOf(scan), device("1.0")).single().hasUpdate)
    }
    @Test fun updateElsewhereClearsBothKindsOfOffer() {
        assertTrue(currentReleaseUpdates(listOf(update), history, device("2.0")).isEmpty())
        val result = currentScanResults(listOf(scan), device("2.0")).single()
        assertFalse(result.hasUpdate)
        assertEquals("2.0", result.currentVersion)
    }
    @Test fun newerInstalledVersionDoesNotOfferDowngrade() {
        assertTrue(currentReleaseUpdates(listOf(update), history, device("3.0")).isEmpty())
        assertFalse(currentScanResults(listOf(scan), device("3.0")).single().hasUpdate)
    }
    @Test fun uninstallRemovesReleaseAndScanRowsEvenForAnEmptyDevice() {
        assertTrue(currentReleaseUpdates(listOf(update), history, emptyMap()).isEmpty())
        assertTrue(currentScanResults(listOf(scan), emptyMap()).isEmpty())
    }
    @Test fun scanFinishingAfterUninstallCannotReintroduceTheApp() {
        val lateResults = listOf(scan, scan.copy(newVersion = "3.0"))
        assertTrue(currentScanResults(lateResults, emptyMap()).isEmpty())
    }
    @Test fun repositorySubscriptionsWithoutAnInstalledPackageAreNotUpdates() {
        assertTrue(currentReleaseUpdates(listOf(update), emptyList(), emptyMap()).isEmpty())
    }
    @Test fun prefixedVersionsAreEquivalent() {
        assertTrue(currentReleaseUpdates(listOf(update.copy(latestTag = "v2.0")), history, device("2.0")).isEmpty())
    }
}
