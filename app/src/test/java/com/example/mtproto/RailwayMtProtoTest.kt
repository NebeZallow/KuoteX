package com.example.mtproto

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class RailwayMtProtoTest {
    @Test fun websocketEndpointAcceptsOnlyHttpsOrigins() {
        assertEquals("https://example.org:1234/v1/mtproto",
            RailwayRpc.endpoint("https://example.org:1234/").toString())
        for (origin in listOf("http://example.org", "wss://example.org", "https://user@example.org",
            "https://example.org/path", "https://example.org/?a=b", "https://example.org/#fragment")) {
            assertThrows(IllegalArgumentException::class.java) { RailwayRpc.endpoint(origin) }
        }
    }

    @Test fun greetingValidatesVersionAndSizes() {
        val modulus = "f".repeat(512)
        val secret = "05".repeat(32)
        val hello = """{"v":1,"n":"$modulus","e":65537,"secret":"$secret"}"""
        val (rsa, bytes) = RailwayRpc.greeting(hello)
        assertEquals(2048, rsa.n.bitLength())
        assertTrue(bytes.contentEquals(ByteArray(32) { 5 }))
        assertThrows(IllegalArgumentException::class.java) { RailwayRpc.greeting(hello.replace(secret, "00")) }
        assertThrows(IllegalArgumentException::class.java) { RailwayRpc.greeting(hello.replace(modulus, "ff")) }
        assertThrows(IllegalArgumentException::class.java) { RailwayRpc.greeting(hello.replace("65537", "3")) }
    }

    @Test fun requestUsesUtf8LengthsAndZeroPadding() {
        val encoded = checkNotNull(RailwayRpc.request("POST", "/ai/translate", "test", """{"text":"Привет"}"""))
        assertEquals(0, encoded.size % 4)
        val buffer = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x4b580001, buffer.int)
        val payload = ByteArray(buffer.int).also { buffer.get(it) }
        assertEquals("""{"method":"POST","path":"/ai/translate","token":"test","body":"{\"text\":\"Привет\"}"}""",
            String(payload, Charsets.UTF_8))
        assertTrue(buffer.remaining() < 4)
        while (buffer.hasRemaining()) assertEquals(0, buffer.get().toInt())
        assertNull(RailwayRpc.request("GET", "/healthz", "token", ""))
        assertNull(RailwayRpc.request("GET", "/v1/photos/../unexpected", "token", ""))
        assertNull(RailwayRpc.request("GET", "/ai/translate", "token", ""))
        assertNull(RailwayRpc.request("POST", "/v1/photos/upload", "token", ""))
        assertNull(RailwayRpc.request("POST", "/ai/rewrite", "token", "я".repeat(1024 * 1024)))
    }

    private fun result(json: String): ByteArray {
        val bytes = json.toByteArray()
        return ByteBuffer.allocate(20 + ((bytes.size + 3) and -4)).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(MTProtoService.RPC_RESULT).putLong(456L).putInt(0x4b580002).putInt(bytes.size).put(bytes).array()
    }

    @Test fun resultRequiresMatchingRpcAndValidFrame() {
        val valid = result("""{"status":401,"body":"отказ"}""")
        assertEquals(401 to "отказ", RailwayRpc.response(valid, 456L))
        assertThrows(IllegalArgumentException::class.java) { RailwayRpc.response(valid, 123L) }
        assertThrows(IllegalArgumentException::class.java) { RailwayRpc.response(valid.copyOf(19), 456L) }
        assertThrows(IllegalArgumentException::class.java) { RailwayRpc.response(valid + ByteArray(4), 456L) }
        assertThrows(IllegalArgumentException::class.java) {
            RailwayRpc.response(valid.clone().apply { this[12] = 0 }, 456L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            RailwayRpc.response(result("""{"status":200.5,"body":"bad"}"""), 456L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            val padded = result("""{"status":200,"body":"ok"}""")
            padded[padded.lastIndex] = 1
            RailwayRpc.response(padded, 456L)
        }
    }

    @Test fun writesFallBackOnlyBeforeSend() {
        for (verb in listOf("POST", "PUT")) {
            assertNull(runBlocking { RailwayRpc.withFallback(verb) { throw IOException("offline") } })
            var calls = 0
            assertThrows(IOException::class.java) {
                runBlocking {
                    RailwayRpc.withFallback(verb) { sent ->
                        calls++
                        sent()
                        throw MTProtoTransport.TransportError(-404)
                    }
                }
            }
            assertEquals(1, calls)
        }
    }

    @Test fun getRetriesUnknownKeyOnlyOnce() = runBlocking {
        var attempts = 0
        val response = RailwayRpc.withFallback("GET") { sent ->
            sent()
            if (attempts++ == 0) throw MTProtoTransport.TransportError(-404)
            200 to "ok"
        }
        assertEquals(200 to "ok", response)
        assertEquals(2, attempts)
        var errors = 0
        assertNull(RailwayRpc.withFallback("GET") { sent ->
            sent()
            errors++
            throw MTProtoTransport.TransportError(-404)
        })
        assertEquals(2, errors)
    }

    @Test fun cancellationNeverFallsBack() {
        assertThrows(CancellationException::class.java) {
            runBlocking { RailwayRpc.withFallback("GET") { throw CancellationException("cancel") } }
        }
    }

    @Test fun liveHealthAndInvalidBearer() {
        val origin = System.getenv("KUOTEX_MTP_TEST_ORIGIN").orEmpty()
        assumeTrue("Set KUOTEX_MTP_TEST_ORIGIN for the Railway smoke test", origin.isNotBlank())
        runBlocking {
            val health = RailwayMtProto.call(origin, "smoke", "", "GET", "/healthz")
            assertEquals("GET /healthz over MTProto", 200, health?.first)
            val photos = RailwayMtProto.call(origin, "smoke", "invalid", "GET", "/v1/photos/privacy/status")
            assertTrue("Photo API must reject invalid authentication or be disabled, status=" + photos?.first,
                photos?.first == 401 || photos?.first == 503)
        }
    }
}
