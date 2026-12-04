package com.vythera.vyxelapps.expressive.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId

/** The same package-manager artwork as Installed, including its graceful fallback. */
@Composable
fun InstalledPackageIcon(packageName: String?, name: String, size: Dp) {
    AppIcon(AppItem(id = "installed:$packageName", source = SourceId.GitHub,
        name = name, packageName = packageName), size)
}
