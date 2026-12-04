package com.vythera.vyxelapps.api

/**
 * The one GitHub token, wherever it was typed.
 *
 * The two shells keep their settings in different places — Classic in its own prefs,
 * Expressive in a DataStore — and each wired its own token into its own HTTP client.
 * That was invisible right up until it wasn't: a user who saved a token in Expressive
 * Settings still saw "9 / 10" on the quota meter, because the requests the meter was
 * reading came from Classic's client, which had never been told. Same in reverse.
 *
 * Neither store is moved. Both write through to here, and both clients fall back to
 * here when their own copy is empty, so one token entered anywhere authenticates every
 * GitHub call the app makes.
 */
object GitHubToken {

    @Volatile
    var shared: String = ""
        private set

    /**
     * Records what one shell now has stored.
     *
     * A blank only clears the shared copy when it is *this* token being withdrawn —
     * both shells publish their stored value on start-up, and the empty one arriving
     * second must not wipe a token the other shell legitimately holds.
     */
    fun publish(token: String) {
        val clean = token.trim()
        if (clean.isNotEmpty()) {
            shared = clean
            return
        }
    }

    /** The user cleared [previous] in one shell; drop it everywhere it was standing in. */
    fun withdraw(previous: String) {
        if (previous.isNotBlank() && shared == previous.trim()) shared = ""
    }

    /** [own] if that shell has one, otherwise whatever the other shell holds. */
    fun effective(own: String): String = own.ifBlank { shared }
}
