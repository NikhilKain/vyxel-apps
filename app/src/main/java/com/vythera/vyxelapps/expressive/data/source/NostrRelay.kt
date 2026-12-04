package com.vythera.vyxelapps.expressive.data.source

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.bouncycastle.asn1.sec.SECNamedCurves
import org.bouncycastle.math.ec.ECAlgorithms
import java.io.IOException
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.coroutines.resume

@Serializable
internal data class NostrEvent(
    val id: String,
    val pubkey: String,
    @SerialName("created_at") val createdAt: Long,
    val kind: Int,
    val tags: List<List<String>>,
    val content: String,
    val sig: String,
) {
    fun tag(key: String) = tags.firstOrNull { it.firstOrNull() == key }?.getOrNull(1)
    fun values(key: String) = tags.filter { it.firstOrNull() == key }.mapNotNull { it.getOrNull(1) }
}

internal object NostrRelay {
    private val json = Json { ignoreUnknownKeys = true }
    private val client by lazy { OkHttpClient.Builder().followRedirects(false).build() }
    private val curve by lazy { SECNamedCurves.getByName("secp256k1") }
    private val scalarPattern = Regex("[0-9a-f]{64}")
    private val signaturePattern = Regex("[0-9a-f]{128}")
    private val challengeTag by lazy { sha256("BIP0340/challenge".toByteArray(Charsets.UTF_8)) }

    fun isEventId(value: String) = scalarPattern.matches(value)

    fun relayUrl(value: String): String? {
        if (!value.startsWith("wss://") || value.length > 350) return null
        val url = ("https://" + value.removePrefix("wss://")).toHttpUrlOrNull() ?: return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null) return null
        return url.toString().replaceFirst("https://", "wss://")
    }

    suspend fun query(relays: List<String>, filter: JsonObject, limit: Int): List<NostrEvent> = coroutineScope {
        val batches = relays.mapNotNull(::relayUrl).distinct().take(6).map { relay ->
            async {
                try {
                    withTimeoutOrNull(4200) { fetch(relay, filter, limit) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
        }.awaitAll().filterNotNull()
        if (batches.isEmpty()) throw IOException("No Nostr relay responded")
        batches.flatten().distinctBy { it.id }.sortedWith(compareByDescending<NostrEvent> { it.createdAt }.thenBy { it.id })
    }

    private suspend fun fetch(relay: String, filter: JsonObject, limit: Int): List<NostrEvent>? =
        suspendCancellableCoroutine { continuation ->
            val sub = "vyxel"
            val request = JsonArray(listOf(JsonPrimitive("REQ"), JsonPrimitive(sub), filter)).toString()
            val events = mutableListOf<NostrEvent>()
            val listener = object : WebSocketListener() {
                private var done = false
                private var received = 0

                private fun finish(webSocket: WebSocket, closed: Boolean) {
                    if (done) return
                    done = true
                    webSocket.close(1000, null)
                    continuation.resume(events.toList().takeIf { !closed || it.isNotEmpty() })
                }

                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(request)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (done) return
                    if (++received > limit * 2 + 8) {
                        finish(webSocket, closed = true)
                        return
                    }
                    if (text.length > 131_072) return
                    runCatching {
                        val message = json.parseToJsonElement(text).jsonArray
                        if (message.getOrNull(1)?.jsonPrimitive?.contentOrNull != sub) return
                        when (message[0].jsonPrimitive.content) {
                            "EVENT" -> {
                                val event = json.decodeFromJsonElement<NostrEvent>(message[2])
                                if (verify(event)) events.add(event)
                                if (events.size >= limit) finish(webSocket, closed = false)
                            }
                            "EOSE" -> finish(webSocket, closed = false)
                            "CLOSED" -> finish(webSocket, closed = true)
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
                    finish(webSocket, closed = true)

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) =
                    finish(webSocket, closed = true)
            }
            val socket = client.newWebSocket(Request.Builder().url(relay).build(), listener)
            continuation.invokeOnCancellation { socket.cancel() }
        }

    /** NIP-01 event ID and its BIP-340 Schnorr signature, using the secp256k1 group. */
    fun verify(event: NostrEvent): Boolean {
        if (!isEventId(event.id) || !isEventId(event.pubkey) || !signaturePattern.matches(event.sig)) return false
        val serialized = buildJsonArray {
            add(0)
            add(event.pubkey)
            add(event.createdAt)
            add(event.kind)
            add(JsonArray(event.tags.map { tag -> JsonArray(tag.map { JsonPrimitive(it) }) }))
            add(event.content)
        }.toString()
        val id = sha256(serialized.toByteArray(Charsets.UTF_8))
        if (id.toHexString() != event.id) return false

        return runCatching {
            val key = event.pubkey.hexToByteArray()
            val signature = event.sig.hexToByteArray()
            val rBytes = signature.copyOfRange(0, 32)
            val r = BigInteger(1, rBytes)
            val s = BigInteger(1, signature.copyOfRange(32, 64))
            if (r >= curve.curve.field.characteristic || s >= curve.n) return false
            val point = curve.curve.decodePoint(byteArrayOf(2) + key)
            val e = BigInteger(1, sha256(challengeTag + challengeTag + rBytes + key + id)).mod(curve.n)
            val candidate = ECAlgorithms.sumOfTwoMultiplies(curve.g, s, point, e.negate()).normalize()
            !candidate.isInfinity && !candidate.affineYCoord.toBigInteger().testBit(0) &&
                candidate.affineXCoord.toBigInteger() == r
        }.getOrDefault(false)
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
}

internal data class NostrRepoAddress(val pubkey: String, val identifier: String, val relays: List<String>) {
    val coordinate: String get() = "30617:$pubkey:$identifier"
}

internal object NostrRepoLinks {
    private const val ALPHABET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"
    private val generators = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)

    fun npub(key: String): String {
        val data = mutableListOf<Int>()
        var pending = 0
        var bits = 0
        for (byte in key.hexToByteArray()) {
            pending = (pending shl 8) or (byte.toInt() and 255)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                data.add((pending shr bits) and 31)
            }
            pending = pending and ((1 shl bits) - 1)
        }
        if (bits > 0) data.add(pending shl (5 - bits))
        val checksum = checksum("npub", data + List(6) { 0 }) xor 1
        repeat(6) { data.add((checksum shr (5 * (5 - it))) and 31) }
        return "npub1" + data.joinToString("") { ALPHABET[it].toString() }
    }

    fun parse(url: String): NostrRepoAddress? {
        val address = url.toHttpUrlOrNull()?.takeIf { it.isHttps && it.host == "gitworkshop.dev" } ?: return null
        val parts = address.pathSegments
        val head = parts.firstOrNull() ?: return null
        val bytes = decode(head, "naddr")
        if (bytes != null) return parseAddress(bytes)

        val key = decode(head, "npub")?.takeIf { it.size == 32 } ?: return null
        val relay = parts.getOrNull(1)?.let { NostrRelay.relayUrl("wss://$it") }
        val hasRelay = parts.size >= 3 && parts[1].contains('.') && relay != null
        val name = parts.getOrNull(if (hasRelay) 2 else 1)?.takeIf(String::isNotBlank) ?: return null
        return NostrRepoAddress(key.toHexString(), name, if (hasRelay) listOfNotNull(relay) else emptyList())
    }

    private fun parseAddress(bytes: ByteArray): NostrRepoAddress? {
        val fields = mutableMapOf<Int, MutableList<ByteArray>>()
        var index = 0
        while (index + 2 <= bytes.size) {
            val type = bytes[index++].toInt() and 255
            val size = bytes[index++].toInt() and 255
            if (index + size > bytes.size) return null
            fields.getOrPut(type) { mutableListOf() }.add(bytes.copyOfRange(index, index + size))
            index += size
        }
        if (index != bytes.size) return null
        val kind = fields[3]?.singleOrNull()?.takeIf { it.size == 4 } ?: return null
        if (ByteBuffer.wrap(kind).int != 30617) return null
        val key = fields[2]?.singleOrNull()?.takeIf { it.size == 32 } ?: return null
        val name = fields[0]?.singleOrNull()?.toString(Charsets.UTF_8)?.takeIf(String::isNotBlank) ?: return null
        val relays = fields[1].orEmpty().mapNotNull { NostrRelay.relayUrl(it.toString(Charsets.UTF_8)) }
        return NostrRepoAddress(key.toHexString(), name, relays)
    }

    private fun decode(text: String, prefix: String): ByteArray? {
        if (text.length !in 12..1600 || text != text.lowercase() || !text.startsWith(prefix + "1")) return null
        val data = text.substring(prefix.length + 1).map { ALPHABET.indexOf(it) }
        if (data.any { it < 0 }) return null
        if (checksum(prefix, data) != 1) return null
        val bytes = ArrayList<Byte>()
        var pending = 0
        var bits = 0
        for (value in data.dropLast(6)) {
            pending = (pending shl 5) or value
            bits += 5
            if (bits >= 8) {
                bits -= 8
                bytes.add((pending shr bits).toByte())
                pending = pending and ((1 shl bits) - 1)
            }
        }
        if (bits >= 5 || pending != 0) return null
        return bytes.toByteArray()
    }

    private fun checksum(prefix: String, data: List<Int>): Int {
        val spread = prefix.map { it.code shr 5 } + 0 + prefix.map { it.code and 31 }
        var checksum = 1
        for (value in spread + data) {
            val upper = checksum ushr 25
            checksum = ((checksum and 0x1ffffff) shl 5) xor value
            for (bit in generators.indices) if ((upper shr bit) and 1 != 0) checksum = checksum xor generators[bit]
        }
        return checksum
    }
}
