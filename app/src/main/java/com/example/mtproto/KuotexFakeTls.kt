package com.example.mtproto

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * KuoteX KT1 record stream inside an authenticated WSS connection. This is
 * framing, not a substitute for TLS validation. The per-connection secret and
 * the MTProto RSA public key arrive over the same verified WSS channel.
 */
internal class KuotexFakeTls(
    input: InputStream,
    private val output: OutputStream,
    private val host: String,
    private val secret: ByteArray
) {
    private val source = DataInputStream(input)
    private val random = SecureRandom()

    fun handshake(): Pair<InputStream, OutputStream> {
        require(secret.size == 32)
        val client = clientHello()
        output.write(client)
        output.flush()
        val hello = record(0x16)
        if (hello.size < 81 || hello[5].toInt() != 2 || hello[6].toInt() != 0 ||
            uint16(hello, 7) != hello.size - 9 || uint16(hello, 9) != 0x0303 ||
            hello[43].toInt() != 32 || !hello.copyOfRange(44, 76).contentEquals(client.copyOfRange(44, 76))
        ) throw IOException("Invalid KT1 ServerHello")
        val ccs = record(0x14)
        if (!ccs.contentEquals(CCS)) throw IOException("Invalid KT1 ChangeCipherSpec")
        val finish = record(0x17)
        if (finish.size != 69) throw IOException("Invalid KT1 finish")
        val received = hello.copyOfRange(11, 43)
        hello.fill(0, 11, 43)
        val expected = mac(client.copyOfRange(11, 43) + hello + ccs + finish)
        if (!MessageDigest.isEqual(expected, received)) throw IOException("Invalid KT1 response")
        output.write(CCS)
        output.flush()
        return RecordsIn() to RecordsOut()
    }

    private fun clientHello(): ByteArray {
        val name = host.toByteArray(Charsets.US_ASCII)
        require(name.size in 1..253)
        val bytes = ByteArrayOutputStream(517)
        fun u16(n: Int) { bytes.write(n ushr 8); bytes.write(n) }
        fun extension(id: Int, data: ByteArray) {
            u16(id)
            u16(data.size)
            bytes.write(data)
        }
        // TLS-shaped ClientHello. No key agreement is performed at this layer.
        bytes.write(byteArrayOf(22, 3, 1, 2, 0, 1, 0, 1, -4, 3, 3))
        bytes.write(ByteArray(32))
        bytes.write(32)
        bytes.write(ByteArray(32).also(random::nextBytes))
        bytes.write(byteArrayOf(0, 6, 19, 1, 19, 2, 19, 3, 1, 0))
        u16(517 - bytes.size() - 2)
        u16(0)
        u16(name.size + 5)
        u16(name.size + 3)
        bytes.write(0)
        u16(name.size)
        bytes.write(name)
        extension(43, byteArrayOf(2, 3, 4))
        extension(10, byteArrayOf(0, 2, 0, 29))
        extension(13, byteArrayOf(0, 6, 4, 3, 8, 4, 8, 5))
        extension(51, byteArrayOf(0, 36, 0, 29, 0, 32) + ByteArray(32).also(random::nextBytes))
        extension(21, ByteArray(517 - bytes.size() - 4))
        val result = bytes.toByteArray()
        mac(result).copyInto(result, 11)
        val time = System.currentTimeMillis() / 1000
        for (i in 0..3) {
            result[39 + i] = (result[39 + i].toInt() xor (time ushr (8 * i)).toInt()).toByte()
        }
        return result
    }

    private fun mac(data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(secret, algorithm))
        doFinal(data)
    }

    private fun record(type: Int): ByteArray {
        val header = ByteArray(5).also { source.readFully(it) }
        val length = uint16(header, 3)
        if (header[0].toInt() != type || uint16(header, 1) != 0x0303 || length !in 1..MAX_RECORD) {
            throw IOException("Invalid KT1 record")
        }
        return header.copyOf(length + 5).also { source.readFully(it, 5, length) }
    }

    private inner class RecordsIn : InputStream() {
        private var data = ByteArray(0)
        private var offset = 0

        private fun ensureData() {
            if (offset == data.size) {
                data = record(0x17)
                offset = 5
            }
        }

        override fun read(): Int {
            ensureData()
            return data[offset++].toInt() and 255
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            ensureData()
            val count = minOf(len, data.size - offset)
            data.copyInto(b, off, offset, offset + count)
            offset += count
            return count
        }

        override fun close() = source.close()
    }

    private inner class RecordsOut : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()))

        override fun write(b: ByteArray, off: Int, len: Int) {
            var sent = 0
            while (sent < len) {
                val count = minOf(MAX_RECORD, len - sent)
                val frame = ByteArray(count + 5)
                frame[0] = 23
                frame[1] = 3
                frame[2] = 3
                frame[3] = (count ushr 8).toByte()
                frame[4] = count.toByte()
                b.copyInto(frame, 5, off + sent, off + sent + count)
                output.write(frame)
                sent += count
            }
        }

        override fun flush() = output.flush()
        override fun close() = output.close()
    }

    private companion object {
        val CCS = byteArrayOf(20, 3, 3, 0, 1, 1)
        const val MAX_RECORD = 16 * 1024
        fun uint16(data: ByteArray, at: Int) =
            ((data[at].toInt() and 255) shl 8) or (data[at + 1].toInt() and 255)
    }
}
