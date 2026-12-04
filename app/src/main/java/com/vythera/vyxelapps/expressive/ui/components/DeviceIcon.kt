package com.vythera.vyxelapps.expressive.ui.components

import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Icons of apps already on the phone, for entries the catalogue has no artwork for.
 *
 * The Installed list is read off the package manager and matched back to the
 * catalogue; anything the loaded rails do not carry comes through as a bare package
 * id with no icon URL, and both shells drew those as a letter tile — for apps whose
 * real icon was sitting on the device the whole time. Shared by both icon composables
 * so the two shells cannot disagree about what an installed app looks like.
 *
 * Decoded once per package and kept: a scrolling list re-enters composition
 * constantly, and a launcher icon is a drawable that has to be rasterised each time.
 */
private val deviceIcons = LruCache<String, ImageBitmap>(160)

/** Packages known not to be installed, so a miss is not retried on every scroll. */
private val notInstalled = ConcurrentHashMap.newKeySet<String>()

private const val ICON_PX = 144
private val iconRevision = MutableStateFlow(0L)

/** Called after a completed package snapshot, including changes made outside Vyxel. */
fun invalidateDeviceIcons(packages: Collection<String>) {
    if (packages.isEmpty()) return
    packages.forEach { deviceIcons.remove(it); notInstalled.remove(it) }
    iconRevision.value += 1
}

@Composable
fun rememberDeviceIcon(packageName: String?): ImageBitmap? {
    if (packageName.isNullOrBlank()) return null
    val context = LocalContext.current
    val revision by iconRevision.collectAsState()
    val icon by produceState(deviceIcons.get(packageName), packageName, revision) {
        value = deviceIcons.get(packageName)
        if (value != null || packageName in notInstalled) return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(packageName)
                    .toBitmap(ICON_PX, ICON_PX)
                    .asImageBitmap()
                    .also { if (revision == iconRevision.value) deviceIcons.put(packageName, it) }
            } catch (_: PackageManager.NameNotFoundException) {
                if (revision == iconRevision.value) notInstalled += packageName
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }
    return icon
}

/** The name the launcher shows for [packageName], or null if it has none worth using. */
fun deviceAppLabel(pm: PackageManager, packageName: String): String? = runCatching {
    pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
}.getOrNull()?.takeIf { it.isNotBlank() && it != packageName }

