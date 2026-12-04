package com.vythera.vyxelapps.store.sync

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/** Sign in with Google through Android's Credential Manager. No password is ever seen or stored. */
object GoogleSignIn {
    data class Result(val idToken: String, val email: String, val name: String, val picture: String)

    /** Thrown when the person closed the account picker; not an error worth showing. */
    class Cancelled : Exception("Sign-in cancelled")

    /** [context] must be an Activity: the account picker is shown over it. */
    suspend fun request(context: Context, webClientId: String): Result {
        val option = GetSignInWithGoogleOption.Builder(webClientId).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = try {
            CredentialManager.create(context).getCredential(context, request).credential
        } catch (e: GetCredentialCancellationException) { throw Cancelled() }
        catch (e: NoCredentialException) { throw IllegalStateException("Add a Google account to this phone to sign in.") }
        catch (e: GetCredentialException) { throw IllegalStateException("Google sign-in isn't available right now. ${e.message.orEmpty()}".trim()) }
        check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "Google returned an unexpected sign-in result."
        }
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        return Result(google.idToken, google.id, google.displayName.orEmpty(), google.profilePictureUri?.toString().orEmpty())
    }

    /** Forgets the chosen account so the next sign-in asks again. */
    suspend fun clear(context: Context) {
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }
}
