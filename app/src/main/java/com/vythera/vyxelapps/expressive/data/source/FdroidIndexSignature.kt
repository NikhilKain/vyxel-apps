package com.vythera.vyxelapps.expressive.data.source

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.jar.JarFile

private const val MAX_INDEX_BYTES = 128L * 1024 * 1024

internal fun InputStream.copyBoundedIndexTo(output: OutputStream? = null) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val count = read(buffer)
        if (count < 0) return
        total += count
        if (total > MAX_INDEX_BYTES) throw IOException("Repository index is too large")
        output?.write(buffer, 0, count)
    }
}

internal fun <T> readVerifiedFdroidIndex(
    file: File,
    expectedFingerprint: String,
    readIndex: (InputStream) -> T,
): T = JarFile(file, true).use { jar ->
    val entry = jar.getJarEntry("index-v1.json") ?: throw IOException("Missing F-Droid v1 index")
    // The JAR verifier exposes signers only after the whole entry has been read.
    jar.getInputStream(entry).use { it.copyBoundedIndexTo() }
    val signer = entry.codeSigners?.singleOrNull()?.signerCertPath?.certificates?.firstOrNull()
        ?: throw SecurityException("Repository index has no single verified signer")
    val fingerprint = MessageDigest.getInstance("SHA-256").digest(signer.encoded)
        .joinToString("") { "%02x".format(it) }
    if (!fingerprint.equals(expectedFingerprint, ignoreCase = true)) {
        throw SecurityException("Repository signing fingerprint does not match")
    }
    jar.getInputStream(entry).use(readIndex)
}
