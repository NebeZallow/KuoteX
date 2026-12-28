package com.example.mtproto

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ArrayBlockingQueue
import kotlinx.coroutines.CompletableDeferred
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

/** The WSS server speaks a text greeting followed by an arbitrary sequence of binary chunks. */
internal class RailwayBridge : WebSocketListener() {
    val greeting = CompletableDeferred<String>()
    private val chunks = ArrayBlockingQueue<ByteString>(1024)
    private var remaining = 5 * 1024 * 1024 // One 4 MiB RPC plus protocol headers and handshake.

    private fun finish() {
        greeting.completeExceptionally(IOException("WSS closed before greeting"))
        if (!chunks.offer(ByteString.EMPTY)) {
            chunks.clear()
            chunks.offer(ByteString.EMPTY)
        }
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        if (text.length > 4096 || !greeting.complete(text)) {
            finish()
            webSocket.cancel()
        }
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        if (!greeting.isCompleted || bytes.size !in 1..remaining || !chunks.offer(bytes)) {
            finish()
            webSocket.cancel()
            return
        }
        remaining -= bytes.size
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        finish()
        webSocket.close(1000, null)
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = finish()

    // Reads run in runInterruptible. Cancelling or timing out the coroutine wakes chunks.take().
    val input: InputStream = object : InputStream() {
        private var chunk = ByteArrayInputStream(ByteArray(0))
        private var eof = false

        private fun readable(): Boolean {
            if (chunk.available() > 0) return true
            if (eof) return false
            val bytes = chunks.take()
            eof = bytes.size == 0
            chunk = ByteArrayInputStream(bytes.toByteArray())
            return !eof
        }

        override fun read(): Int = if (readable()) chunk.read() else -1

        override fun read(bytes: ByteArray, off: Int, len: Int): Int = when {
            len == 0 -> 0
            readable() -> chunk.read(bytes, off, len)
            else -> -1
        }
    }

    fun output(socket: WebSocket): OutputStream = object : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(bytes: ByteArray, off: Int, len: Int) {
            if (len > 0 && !socket.send(bytes.toByteString(off, len))) {
                throw IOException("WSS send queue closed or full")
            }
        }
    }
}

/** Same obfuscated2 abridged frames as MTProtoTransport, over the bridge's streams. */
internal class RailwayFrames(input: InputStream, private val output: OutputStream, dc: Int) {
    private val reader = DataInputStream(input)
    private val obfuscator = MTProtoObfuscator.create(dc)
    private var lastId = 0L

    init {
        output.write(obfuscator.initialPayload)
        output.flush()
    }

    fun send(payload: ByteArray) {
        output.write(obfuscator.encrypt(MTProtoObfuscator.frame(payload)))
        output.flush()
    }

    private fun read(size: Int) = obfuscator.decrypt(ByteArray(size).also { reader.readFully(it) })

    fun receive(): ByteArray {
        val first = read(1)[0].toInt() and 255
        val words = when (first) {
            in 1..126 -> first
            127 -> {
                val ext = read(3)
                (ext[0].toInt() and 255) or ((ext[1].toInt() and 255) shl 8) or ((ext[2].toInt() and 255) shl 16)
            }
            else -> throw IOException("Invalid abridged header")
        }
        if (words !in 1..(5 * 1024 * 1024 / 4)) throw IOException("Invalid MTProto frame size")
        val payload = read(words * 4)
        if (words == 1) throw MTProtoTransport.TransportError(MTProtoCrypto.readIntLE(payload, 0))
        return payload
    }

    fun exchange(request: ByteArray): ByteArray {
        val now = System.currentTimeMillis()
        lastId = maxOf(lastId + 4, ((now / 1000) shl 32) or (((now % 1000) shl 32) / 1000 and -4L))
        val packet = ByteBuffer.allocate(20 + request.size).order(ByteOrder.LITTLE_ENDIAN)
            .putLong(0).putLong(lastId).putInt(request.size).put(request).array()
        send(packet)
        val reply = ByteBuffer.wrap(receive()).order(ByteOrder.LITTLE_ENDIAN)
        require(reply.remaining() >= 20 && reply.long == 0L && (reply.long and 1L) == 1L)
        val size = reply.int
        require(size in 4..65536 && size % 4 == 0 && size == reply.remaining())
        return ByteArray(size).also { reply.get(it) }
    }
}
