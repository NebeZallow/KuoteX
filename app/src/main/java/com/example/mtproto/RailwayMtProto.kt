package com.example.mtproto

import com.squareup.moshi.Moshi
import java.io.IOException
import java.math.BigInteger
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.decodeHex

/** One authenticated WSS connection per RPC. Only the MTProto auth key survives the call. */
internal object RailwayMtProto {
    private const val DC = 2
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(8, TimeUnit.SECONDS).build()
    private val slots = Semaphore(4)
    private class Keys(val endpoint: HttpUrl, val uid: String, val rsa: MTProtoPq.RsaKey) {
        val provider = AuthKeyProvider(InMemoryAuthKeyStore(), listOf(rsa), maxAgeMs = 55 * 60_000L)
    }
    private var current: Keys? = null

    @Synchronized
    private fun keys(endpoint: HttpUrl, uid: String, rsa: MTProtoPq.RsaKey): Keys {
        val previous = current
        if (previous != null && previous.endpoint == endpoint && previous.uid == uid && previous.rsa == rsa) {
            return previous
        }
        previous?.provider?.logout()
        return Keys(endpoint, uid, rsa).also { current = it }
    }

    @Synchronized
    private fun invalidate(keys: Keys) {
        if (current === keys) {
            keys.provider.logout()
            current = null
        }
    }

    suspend fun call(
        origin: String,
        uid: String,
        token: String,
        method: String,
        path: String,
        body: String = ""
    ): Pair<Int, String>? = withContext(Dispatchers.IO) {
        val endpoint = RailwayRpc.endpoint(origin)
        val health = method == "GET" && path == "/healthz"
        if (!health && (uid.isBlank() || token.isBlank())) return@withContext null
        val payload = RailwayRpc.request(method, path, token, body) ?: return@withContext null
        slots.withPermit {
            RailwayRpc.withFallback(method) { markSent ->
                val bridge = RailwayBridge()
                val socket = client.newWebSocket(Request.Builder().url(endpoint).build(), bridge)
                var success = false
                try {
                    val (keys, stream, session) = withTimeoutOrNull(15_000L) {
                        val (rsa, secret) = RailwayRpc.greeting(bridge.greeting.await())
                        val keys = keys(endpoint, uid, rsa)
                        val stream = runInterruptible {
                            val (input, output) = KuotexFakeTls(
                                bridge.input, bridge.output(socket), endpoint.host, secret
                            ).handshake()
                            RailwayFrames(input, output, DC)
                        }
                        val session = keys.provider.obtainSession(DC) { request ->
                            runInterruptible { stream.exchange(request) }
                        }
                        Triple(keys, stream, session)
                    } ?: throw IOException("MTProto connection timed out")

                    try {
                        val requestId = session.nextMessageId()
                        val envelope = session.encryptWithIds(payload, requestId, session.nextSeqNo(true))
                        val timeout = if (path.startsWith("/ai/")) 42_000L else 20_000L
                        val response = withTimeoutOrNull(timeout) {
                            runInterruptible {
                                markSent()
                                stream.send(envelope)
                                RailwayRpc.response(session.decrypt(stream.receive()).body, requestId)
                            }
                        } ?: throw IOException("MTProto response timed out")
                        success = true
                        response
                    } catch (e: MTProtoTransport.TransportError) {
                        if (e.code == -404) invalidate(keys)
                        throw e
                    } finally {
                        session.authKey.fill(0) // InMemoryAuthKeyStore owns an independent copy.
                    }
                } finally {
                    if (success) socket.close(1000, null) else socket.cancel()
                }
            }
        }
    }
}

internal object RailwayRpc {
    private const val REQUEST = 0x4b580001
    private const val RESPONSE = 0x4b580002
    private const val MAX_REQUEST = 2 * 1024 * 1024
    private const val MAX_RESPONSE = 4 * 1024 * 1024
    private val json = Moshi.Builder().build().adapter(Map::class.java)
    private val modulus = Regex("[89a-fA-F][0-9a-fA-F]{511}")

    fun endpoint(origin: String): HttpUrl {
        val uri = URI.create(origin)
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty() &&
            uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
            (uri.rawPath.isEmpty() || uri.rawPath == "/")) { "Expected a public HTTPS origin" }
        return origin.toHttpUrl().newBuilder().encodedPath("/v1/mtproto").build()
    }

    fun greeting(text: String): Pair<MTProtoPq.RsaKey, ByteArray> {
        require(text.length <= 4096)
        val hello = requireNotNull(json.fromJson(text))
        require(hello["v"] == 1.0 && hello["e"] == 65537.0)
        val n = hello["n"] as String
        val secret = hello["secret"] as String
        require(modulus.matches(n) && secret.length == 64)
        return MTProtoPq.RsaKey(BigInteger(n, 16), BigInteger.valueOf(65537)) to secret.decodeHex().toByteArray()
    }

    fun request(method: String, path: String, token: String, body: String): ByteArray? {
        if (path.length > 4096 || path.contains("..") || path.any { it <= ' ' || it == '#' || it == '\\' }) return null
        val allowed = when {
            path == "/healthz" -> method == "GET" && token.isEmpty()
            path.startsWith("/v1/photos/") -> method == "GET" || method == "PUT"
            path == "/ai/translate" || path == "/ai/rewrite" -> method == "POST"
            else -> false
        }
        if (!allowed || (method == "GET" && body.isNotEmpty()) || body.length > MAX_REQUEST - 8 || token.length > 16384) return null
        val bytes = json.toJson(mapOf("method" to method, "path" to path, "token" to token, "body" to body))
            .toByteArray(Charsets.UTF_8)
        if (aligned(bytes.size) > MAX_REQUEST - 8) return null
        return ByteBuffer.allocate(8 + aligned(bytes.size)).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(REQUEST).putInt(bytes.size).put(bytes).array()
    }

    fun response(body: ByteArray, requestId: Long): Pair<Int, String> {
        val bytes = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
        require(bytes.remaining() >= 20 && bytes.int == MTProtoService.RPC_RESULT && bytes.long == requestId)
        require(bytes.int == RESPONSE)
        val size = bytes.int
        require(size in 1..MAX_RESPONSE && bytes.remaining() == aligned(size))
        for (index in 20 + size until body.size) require(body[index] == 0.toByte())
        bytes.limit(20 + size)
        val value = requireNotNull(json.fromJson(Charsets.UTF_8.newDecoder().decode(bytes).toString()))
        val status = value["status"] as Double
        require(status in 100.0..599.0 && status == status.toInt().toDouble())
        return status.toInt() to (value["body"] as String)
    }

    private fun aligned(size: Int) = (size + 3) and -4

    /** A write may already have committed when its reply is lost. Never ask the caller to replay it. */
    suspend fun withFallback(
        method: String,
        attempt: suspend (markSent: () -> Unit) -> Pair<Int, String>
    ): Pair<Int, String>? {
        var retried = false
        while (true) {
            var sent = false
            try {
                return attempt { sent = true }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (sent && method != "GET") throw IOException("MTProto write outcome unknown", e)
                if (retried || e !is MTProtoTransport.TransportError || e.code != -404) return null
                retried = true
            }
        }
    }
}
