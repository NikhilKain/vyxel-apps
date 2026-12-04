package com.vythera.vyxelapps.store

import com.vythera.vyxelapps.InstallHistoryEntry
import com.vythera.vyxelapps.expressive.install.InstalledApp
import org.junit.Assert.*
import org.junit.Test

class InstalledLibraryTest {
    private val id = "com.vythera.vyxelapps"
    private fun device(pkg: String, installer: String? = null) = InstalledApp(pkg, "1", 1L, false, installerPackage = installer)
    private fun history(pkg: String) = InstallHistoryEntry(1L, "Example", "owner", "1", "", packageName = pkg)

    @Test fun historyAndAndroidInstallerBothCountButOtherStoresDoNot() {
        val apps = listOf(device("org.root.app", "com.android.shell"), device("org.session.app", id), device("org.play.app", "com.android.vending"))
            .associateBy { it.packageName }
        assertEquals(setOf("org.root.app", "org.session.app"), vyxelInstalledPackages(listOf(history("org.root.app")), apps, id))
    }

    @Test fun uninstalledDuplicateAndUnresolvedHistoryDoNotInflateTheList() {
        val apps = mapOf("org.example.app" to device("org.example.app"))
        assertEquals(setOf("org.example.app"), vyxelInstalledPackages(listOf(history("org.example.app"), history("org.example.app"),
            history("org.uninstalled.app"), history("")), apps, id))
        assertTrue(vyxelInstalledPackages(listOf(history("org.example.app")), emptyMap(), id).isEmpty())
    }
}
