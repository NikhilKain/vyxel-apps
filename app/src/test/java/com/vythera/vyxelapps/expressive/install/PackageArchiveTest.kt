package com.vythera.vyxelapps.expressive.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipOutputStream

class PackageArchiveTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun detectsApkAndSplitBundleByContent() {
        assertEquals(emptyList<String>(), zip("download.xapk", "AndroidManifest.xml", "assets/example.apk").let(::inspectPackageArchive))
        assertEquals(listOf("base.apk", "splits/config.apk"), inspectPackageArchive(zip("download.apk", "base.apk", "splits/config.apk", "manifest.json")))
    }

    @Test fun rejectsErrorPageAndUnrelatedZip() {
        val html = temporary.newFile("error.apk").apply { writeText("<html>Access denied</html>") }
        assertThrows(ZipException::class.java) { inspectPackageArchive(html) }
        assertThrows(ZipException::class.java) { inspectPackageArchive(zip("other.apk", "readme.txt")) }
    }

    private fun zip(name: String, vararg entries: String): File = temporary.newFile(name).apply {
        ZipOutputStream(outputStream()).use { zip ->
            for (entry in entries) {
                zip.putNextEntry(ZipEntry(entry))
                zip.write(1)
                zip.closeEntry()
            }
        }
    }
}
