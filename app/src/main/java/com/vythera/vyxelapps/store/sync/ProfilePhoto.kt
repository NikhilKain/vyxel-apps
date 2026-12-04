package com.vythera.vyxelapps.store.sync

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The profile photo as it travels with the account.
 *
 * A photo picked in Vyxel is a link to a file on that phone, which means nothing on
 * another one. So the backup carries a small square copy, about 20 KB, and the other
 * phone saves it as its own file. The copy is reused as-is from then on, so syncing
 * it back never re-encodes it and never looks like a change.
 */
object ProfilePhoto {
    private const val SIZE = 192
    private const val MAX_BYTES = 40 * 1024
    private const val FILE = "synced_profile_photo.jpg"

    private var cached: Pair<String, String?>? = null

    private fun file(context: Context) = File(context.filesDir, FILE)

    /** True when [uri] is the copy that came from another phone. */
    fun isSyncedCopy(context: Context, uri: String): Boolean =
        uri.isNotBlank() && Uri.parse(uri).path == file(context).absolutePath

    /** Base64 JPEG for the backup, or null when there is no custom photo or it can't be read. */
    fun encode(context: Context, uri: String): String? {
        if (uri.isBlank()) return null
        cached?.let { (key, value) -> if (key == uri) return value }
        val value = runCatching {
            val bytes = if (isSyncedCopy(context, uri)) file(context).readBytes() else shrink(context, Uri.parse(uri))
            bytes?.takeIf { it.size in 1..MAX_BYTES }?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        }.getOrNull()
        cached = uri to value
        return value
    }

    /** Saves a photo from the backup and returns the link to use for it, or null if it isn't a usable image. */
    fun restore(context: Context, encoded: String): String? = runCatching {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        if (bytes.size > MAX_BYTES) return null
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val target = file(context)
        val temp = File(context.filesDir, "$FILE.part")
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) { temp.copyTo(target, overwrite = true); temp.delete() }
        val uri = Uri.fromFile(target).buildUpon().appendQueryParameter("v", "${encoded.hashCode()}").build().toString()
        cached = uri to encoded
        uri
    }.getOrNull()

    fun deleteSyncedCopy(context: Context) { file(context).delete() }

    private fun shrink(context: Context, uri: Uri): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
        val source = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val side = minOf(source.width, source.height)
        val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        return ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            out.toByteArray()
        }
    }
}
