package com.vythera.vyxelapps

import com.vythera.vyxelapps.expressive.core.net.awaitText
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class SearchCancellationTest {
    private fun cancelledRequest(sendHeaders: Boolean) = runBlocking {
        ServerSocket(0).use { server ->
            val ready = CountDownLatch(1)
            val release = CountDownLatch(1)
            val worker = thread(isDaemon = true) {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) { }
                    if (sendHeaders) {
                        socket.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\nx".toByteArray()
                        )
                        socket.getOutputStream().flush()
                    }
                    ready.countDown()
                    release.await(5, TimeUnit.SECONDS)
                }
            }
            val client = OkHttpClient.Builder().readTimeout(20, TimeUnit.SECONDS).build()
            val call = client.newCall(Request.Builder().url("http://127.0.0.1:" + server.localPort + "/").build())
            try {
                val job = launch(Dispatchers.IO) {
                    call.awaitText()
                }
                assertTrue("Request reached server", withContext(Dispatchers.IO) {
                    ready.await(3, TimeUnit.SECONDS)
                })
                withTimeout(1000) { job.cancelAndJoin() }
                assertTrue("Cancellation closes the HTTP call", call.isCanceled())
            } finally {
                release.countDown()
                worker.join(1000)
                client.dispatcher.executorService.shutdownNow()
                client.connectionPool.evictAll()
            }
        }
    }

    @Test fun cancelBeforeHeaders() = cancelledRequest(false)
    @Test fun cancelWhileReadingBody() = cancelledRequest(true)

    @Test fun successfulResponseKeepsBodyAndStatus() = runBlocking {
        ServerSocket(0).use { server ->
            val worker = thread(isDaemon = true) {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) { }
                    socket.getOutputStream().write(
                        "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nOK".toByteArray()
                    )
                    socket.getOutputStream().flush()
                }
            }
            val client = OkHttpClient()
            try {
                val result = withTimeout(3000) {
                    client.newCall(Request.Builder().url("http://127.0.0.1:" + server.localPort + "/").build()).awaitText()
                }
                assertEquals(200, result.code)
                assertEquals("OK", result.body)
            } finally {
                worker.join(1000)
                client.dispatcher.executorService.shutdownNow()
                client.connectionPool.evictAll()
            }
        }
    }
}