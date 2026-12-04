package com.vythera.vyxelapps.expressive.install

import java.io.File
import java.util.zip.ZipException
import java.util.zip.ZipFile

/** Returns the APK entries of a split archive, or an empty list for a plain APK. */
internal fun inspectPackageArchive(file: File): List<String> = try {
    ZipFile(file).use { zip ->
        if (zip.getEntry("AndroidManifest.xml")?.isDirectory == false) return@use emptyList()
        zip.entries().asSequence()
            .filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }
            .map { it.name }
            .toList()
            .takeIf { it.isNotEmpty() && it.distinct().size == it.size }
            ?: throw ZipException()
    }
} catch (error: ZipException) {
    throw ZipException("The source did not provide a valid APK or split APK archive. Try downloading it again.")
        .apply { initCause(error) }
}
