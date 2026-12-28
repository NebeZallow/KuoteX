package com.example.mtproto

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class KuotexFakeTlsTest {
    private val key = ByteArray(32) { it.toByte() }
    private val out = ByteArrayOutputStream()
    private val ccs = byteArrayOf(20, 3, 3, 0, 1, 1)

    private fun record(type: Int, data: ByteArray) =
        byteArrayOf(type.toByte(), 3, 3, (data.size ushr 8).toByte(), data.size.toByte()) + data

    private fun tag(data: ByteArray) = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, algorithm))
        doFinal(data)
    }

    private fun handshake(tampered: Boolean = false): Pair<InputStream, java.io.OutputStream> {
        val peer = object : InputStream() {
            val reply by lazy {
                val client = out.toByteArray()
                assertEquals(517, client.size)
                val random = client.copyOfRange(11, 43)
                client.fill(0, 11, 43)
                assertArrayEquals(tag(client).copyOf(28), random.copyOf(28))
                val fields = byteArrayOf(3, 3) + ByteArray(32) + client.copyOfRange(43, 76) +
                    byteArrayOf(19, 1, 0, 0, 0)
                val hello = record(22, byteArrayOf(2, 0, 0, fields.size.toByte()) + fields)
                val response = hello + ccs + record(23, ByteArray(64))
                tag(random + response).copyInto(response, 11)
                if (tampered) response[11] = response[11].inc()
                ByteArrayInputStream(response + record(23, byteArrayOf(7)) + record(23, byteArrayOf(8, 9)))
            }
            override fun read() = reply.read()
        }
        return KuotexFakeTls(peer, out, "localhost", key).handshake()
    }

    @Test fun verifiesServerAndHandlesSplitRecords() {
        val (input, output) = handshake()
        assertArrayEquals(byteArrayOf(7, 8, 9), ByteArray(3).also { DataInputStream(input).readFully(it) })
        val payload = ByteArray(17000) { it.toByte() }
        output.write(payload)
        val sent = out.toByteArray()
        assertArrayEquals(ccs + record(23, payload.copyOf(16384)) +
            record(23, payload.copyOfRange(16384, payload.size)), sent.copyOfRange(517, sent.size))
    }

    @Test fun rejectsUnverifiedServer() {
        assertThrows(IOException::class.java) { handshake(tampered = true) }
        assertEquals(517, out.size())
    }
}
