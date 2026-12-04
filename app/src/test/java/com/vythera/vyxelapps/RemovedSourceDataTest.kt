package com.vythera.vyxelapps

import com.google.gson.Gson
import com.vythera.vyxelapps.expressive.data.toAppItem
import com.vythera.vyxelapps.expressive.data.model.isDeviceOnly
import org.junit.Assert.*
import org.junit.Test

class RemovedSourceDataTest {
    @Test fun retainedChoicesDoNotEnableDisabledSources() {
        assertEquals(setOf("FDroid", "FutureSource"),
            retainedSourceNames(setOf("FDroid", "Play", "Patched", "FutureSource")))
        assertEquals(emptySet<String>(), retainedSourceNames(setOf("play", "PATCHED")))
    }

    @Test fun archivedInstallsStillOpenAsPackageLookups() {
        for (source in listOf("play", "patched")) {
            val entry = Gson().fromJson("""{"repoId":12,"repoName":"Example",
                "ownerLogin":"old-store","tagName":"1.0","apkPath":"",
                "installedAt":1,"packageName":"example.app","source":"$source"}""",
                InstallHistoryEntry::class.java)
            val item = entry.toAppItem()
            assertTrue(item.isDeviceOnly)
            assertEquals("example.app", item.packageName)
            assertNull(item.downloadUrl)
            assertNull(item.sourceCodeUrl)
            val update = UpdateInfo(12, "Example", "1.0", "2.0", "")
            assertTrue(currentReleaseUpdates(listOf(update), listOf(entry), emptyMap()).isEmpty())
        }
    }

    @Test fun publicStoreLinkOnlyReplacesAMissingDownloadForPlayInstalls() {
        assertTrue(needsPlayStoreLink("com.android.vending", null))
        assertTrue(needsPlayStoreLink("com.android.vending", ""))
        assertFalse(needsPlayStoreLink("com.android.vending", "https://example.org/app.apk"))
        assertFalse(needsPlayStoreLink("com.aurora.store", null))
        assertFalse(needsPlayStoreLink(null, null))
    }
}
