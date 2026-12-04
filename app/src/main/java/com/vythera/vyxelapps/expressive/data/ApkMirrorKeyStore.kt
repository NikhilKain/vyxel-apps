package com.vythera.vyxelapps.expressive.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Uses the existing encrypted store, already excluded from Android backup. No plaintext fallback. */
class ApkMirrorKeyStore(context: Context) {
    private val preferences by lazy {
        val master=MasterKey.Builder(context.applicationContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(context.applicationContext,"vyxel_secure",master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }
    fun read(): String = preferences.getString("apkmirror_parse_key", "").orEmpty()
    fun save(value: String) {
        val edit=preferences.edit()
        if(value.isBlank()) edit.remove("apkmirror_parse_key") else edit.putString("apkmirror_parse_key",value.trim())
        check(edit.commit()) { "Could not save the Parse API key." }
    }
}
