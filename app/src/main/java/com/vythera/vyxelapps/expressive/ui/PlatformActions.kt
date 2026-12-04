package com.vythera.vyxelapps.expressive.ui

import android.widget.Toast
import com.vythera.vyxelapps.R

/** Shared platform actions retained independently of the retired UI shell. */
internal fun android.content.Context.openUrl(url: String) {
    runCatching {
        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {Toast.makeText(this,R.string.link_open_failed,Toast.LENGTH_LONG).show()}
}

internal fun android.content.Context.copyToClipboard(text: String) {
    val clipboard=getSystemService(android.content.ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Vyxel Apps", text))
    // Android 13+ shows its own clipboard confirmation.
    if(android.os.Build.VERSION.SDK_INT<33) Toast.makeText(this,R.string.copied_to_clipboard,Toast.LENGTH_SHORT).show()
}
