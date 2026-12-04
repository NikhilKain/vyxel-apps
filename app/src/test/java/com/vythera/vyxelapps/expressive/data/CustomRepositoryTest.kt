package com.vythera.vyxelapps.expressive.data

import com.vythera.vyxelapps.CustomRepo
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import com.vythera.vyxelapps.expressive.data.source.readVerifiedFdroidIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CustomRepositoryTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    private fun idFor(identity: String, pkg: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
        return "custom-fdroid-" + digest.joinToString("") { "%02x".format(it) } + ":" + pkg
    }

    @Test fun trackedAppFindsTheRepositoryItCameFromAndOnlyThatOne() {
        val base = "https://catalog.example.org/fdroid/repo"
        val pin = "39eb57052f8d684514176819d1645f6a0a7bd943dbc31ab101949006ac0bc228"
        val open = CustomRepo(id = "a", name = "Open", url = base)
        val pinned = CustomRepo(id = "b", name = "Pinned", url = "$base?fingerprint=$pin")
        val dir = temporaryFolder.root
        val fromOpen = idFor(base, "org.example")
        val fromPinned = idFor("$base\n$pin", "org.example")
        assertEquals(true, isCustomCatalogApp(fromOpen))
        assertEquals(false, isCustomCatalogApp("FDroid:org.example"))
        assertEquals(false, isCustomCatalogApp(null))
        assertNotNull(customCatalogFor(listOf(open), fromOpen, dir))
        // A pinned app is never read through the same address without its pin, nor the reverse.
        assertNull(customCatalogFor(listOf(open), fromPinned, dir))
        assertNull(customCatalogFor(listOf(pinned), fromOpen, dir))
        assertNotNull(customCatalogFor(listOf(open, pinned), fromPinned, dir))
        // Removing the repository stops its checks.
        assertNull(customCatalogFor(emptyList(), fromOpen, dir))
    }

    @Test fun customRepoUpdatesSurviveTheBuiltInDeveloperReposBeingOff() {
        val policy = com.vythera.vyxelapps.updater.UpdatePolicy(enabledSources = SourceId.entries.toSet() - SourceId.Repos)
        val custom = com.vythera.vyxelapps.updater.AppScanResult("App", "org.example", "1.0", "1.1",
            com.vythera.vyxelapps.updater.CustomRepoUpdaterSource)
        val other = custom.copy(source = com.vythera.vyxelapps.updater.UpdaterSource("Unknown"))
        assertEquals(listOf(custom), com.vythera.vyxelapps.updater.selectScanResults(listOf(custom, other), policy))
        assertEquals(false, policy.copy(excludedPackages = setOf("org.example")).allows(custom))
    }

    @Test fun acceptsCustomHostsAndPreservesWebsiteLinks() {
        assertEquals("https://catalog.example.org/apps", normalizeCustomRepoUrl(" catalog.example.org/apps "))
        assertEquals("https://host.example.org/repos?q=app#files", normalizeCustomRepoUrl("https://host.example.org/repos?q=app#files"))
        assertNull(normalizeCustomRepoUrl("http://catalog.example.org/apps"))
        assertNull(normalizeCustomRepoUrl("https://user:secret@catalog.example.org/apps"))
    }

    @Test fun indexLinksUseTheirParentAndPreserveValidFingerprintPins() {
        val base = "https://catalog.example.org/fdroid/repo"
        val fingerprint = "39EB57052F8D684514176819D1645F6A0A7BD943DBC31AB101949006AC0BC228"
        assertEquals(CustomFdroidAddress(base, null), customFdroidAddress("$base/"))
        assertEquals(CustomFdroidAddress(base, null), customFdroidAddress("$base/index-v1.jar"))
        assertEquals(CustomFdroidAddress(base, fingerprint.lowercase()), customFdroidAddress("$base?fingerprint=$fingerprint"))
        assertNull(customFdroidAddress("$base?fingerprint=1234"))
        assertNull(customFdroidAddress("$base?fingerprint=$fingerprint&fingerprint=$fingerprint"))
    }

    @Test fun pinnedIndexNeverExposesUnsignedCatalogContents() {
        val jar = temporaryFolder.newFile("unsigned-index.jar")
        ZipOutputStream(jar.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("index-v1.json"))
            zip.write("{}".toByteArray())
            zip.closeEntry()
        }
        assertThrows(SecurityException::class.java) {
            readVerifiedFdroidIndex(jar, "0".repeat(64)) { error("Unsigned index reached the parser") }
        }
    }

    @Test fun nestedGitLabProjectRetainsItsFullPath() {
        val item = CustomRepo(url = "https://gitlab.com/group/subgroup/app/-/releases").toAppItem()
        assertEquals("GitLab:group/subgroup/app", item?.id)
        assertEquals("https://gitlab.com/group/subgroup/app", item?.sourceCodeUrl)
    }

    @Test fun samePackageFromTwoCatalogsKeepsSeparateDetailIdentity() {
        val one = AppItem("custom-fdroid-one:org.example.app", SourceId.Repos, "Example",
            packageName = "org.example.app", customCatalogUrl = "https://one.example.org/repo")
        val two = one.copy(id = "custom-fdroid-two:org.example.app", customCatalogUrl = "https://two.example.org/repo")
        assertNotEquals(one.toGitHubRepo().id, two.toGitHubRepo().id)
        assertEquals("org.example.app", two.toGitHubRepo().full_name)
    }
}
