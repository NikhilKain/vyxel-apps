package com.vythera.vyxelapps.expressive.core.net

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class TextResponse(val code: Int, val body: String, val headers: okhttp3.Headers) {
    val isSuccessful: Boolean get() = code in 200..299
}

/** Cancellation covers connection AND body reads, and releases the socket immediately. */
internal suspend fun Call.awaitText(): TextResponse = awaitResult {
    TextResponse(it.code, it.body?.string().orEmpty(), it.headers)
}

/** The reader must consume the response, never return its body or other open resources. */
internal suspend fun <T> Call.awaitResult(read: (Response) -> T): T = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            val result = runCatching {
                response.use(read)
            }
            result.fold(continuation::resume, continuation::resumeWithException)
        }
    })
}