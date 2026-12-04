package com.vythera.vyxelapps.expressive.ui

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Public store navigation only; Vyxel never authenticates to or downloads from Play. */
internal fun Context.openInPlayStore(packageName: String) {
    val encoded = Uri.encode(packageName)
    val opened = runCatching {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$encoded"))
            .setPackage("com.android.vending")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
    if (!opened) openUrl("https://play.google.com/store/apps/details?id=$encoded")
}
