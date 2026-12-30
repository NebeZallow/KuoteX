package com.example.ui.audio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * Builds Media3 MediaMetadata and loads/caches compact square artwork bytes
 * so lock-screen and shade notifications always render crisp cover art safely
 * across the System UI process boundary.
 */
object AudioNotificationArtworkHelper {
    private const val TARGET_SIZE_PX = 256
    private const val JPEG_QUALITY = 84
    private const val NETWORK_TIMEOUT_MS = 4_000
    const val EXTRA_MESSAGE_ID = "kuotex_audio_message_id"
    const val EXTRA_CHAT_ID = "kuotex_audio_chat_id"
    const val EXTRA_IS_VOICE = "kuotex_audio_is_voice"
    const val EXTRA_DURATION_MS = "kuotex_audio_duration_ms"

    private val bytesCache = ConcurrentHashMap<String, ByteArray>()

    @Volatile
    private var defaultMusicPlaceholderBytes: ByteArray? = null

    @Volatile
    private var defaultVoicePlaceholderBytes: ByteArray? = null

    /**
     * Pure metadata builder for unit testing and MediaSession updates.
     */
    fun buildAudioMediaMetadata(
        item: ChatAudioItem,
        artworkBytes: ByteArray? = null,
        durationMs: Long = item.durationMs
    ): MediaMetadata {
        val extras = Bundle().apply {
            putString(EXTRA_MESSAGE_ID, item.messageId)
            putString(EXTRA_CHAT_ID, item.chatId)
            putBoolean(EXTRA_IS_VOICE, item.isVoiceNote)
            putLong(EXTRA_DURATION_MS, durationMs.coerceAtLeast(0L))
        }
        val builder = MediaMetadata.Builder()
            .setTitle(item.displayTitle)
            .setDisplayTitle(item.displayTitle)
            .setArtist(item.displayArtist)
            .setSubtitle(item.displayArtist)
            .setIsPlayable(true)
            .setMediaType(
                if (item.isVoiceNote) MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE
                else MediaMetadata.MEDIA_TYPE_MUSIC
            )
            .setExtras(extras)
        if (artworkBytes != null && artworkBytes.isNotEmpty()) {
            builder.setArtworkData(artworkBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }
        return builder.build()
    }

    fun cachedPlaceholderBytes(isVoiceNote: Boolean): ByteArray {
        val existing = if (isVoiceNote) defaultVoicePlaceholderBytes else defaultMusicPlaceholderBytes
        if (existing != null && existing.isNotEmpty()) return existing
        val generated = renderPlaceholderBytes(isVoiceNote)
        if (isVoiceNote) defaultVoicePlaceholderBytes = generated
        else defaultMusicPlaceholderBytes = generated
        return generated
    }

    suspend fun loadNotificationArtworkBytes(
        context: Context,
        item: ChatAudioItem,
        resolvedArtworkUri: String?
    ): ByteArray = withContext(Dispatchers.IO) {
        val candidateUri = if (item.isVoiceNote) {
            item.senderAvatarUrl?.takeIf { it.isNotBlank() }
        } else {
            resolvedArtworkUri?.takeIf { it.isNotBlank() }
                ?: item.artworkUri?.takeIf { it.isNotBlank() }
                ?: AudioArtworkLoader.resolveAndCacheArtworkForItem(context, item)
        }

        if (!candidateUri.isNullOrBlank()) {
            val cacheKey = "${if (item.isVoiceNote) "v" else "m"}_$candidateUri"
            bytesCache[cacheKey]?.let { return@withContext it }

            val loaded = decodeSquareJpegBytes(context, candidateUri)
            if (loaded != null && loaded.isNotEmpty()) {
                if (bytesCache.size > 48) {
                    bytesCache.clear()
                }
                bytesCache[cacheKey] = loaded
                return@withContext loaded
            }
        }

        cachedPlaceholderBytes(item.isVoiceNote)
    }

    private fun decodeSquareJpegBytes(context: Context, uriString: String): ByteArray? {
        val rawBytes = readUriBytes(context, uriString) ?: return null
        if (rawBytes.isEmpty()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= TARGET_SIZE_PX &&
                bounds.outHeight / (sample * 2) >= TARGET_SIZE_PX
            ) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return null
            val square = centerCropAndScale(decoded, TARGET_SIZE_PX)
            if (square !== decoded) decoded.recycle()
            val out = ByteArrayOutputStream()
            square.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            square.recycle()
            out.toByteArray()
        }.getOrNull()
    }

    private fun readUriBytes(context: Context, uriString: String): ByteArray? = runCatching {
        when {
            uriString.startsWith("http://") || uriString.startsWith("https://") -> {
                val conn = (URL(uriString).openConnection() as HttpURLConnection).apply {
                    connectTimeout = NETWORK_TIMEOUT_MS
                    readTimeout = NETWORK_TIMEOUT_MS
                    instanceFollowRedirects = true
                }
                try {
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { it.readBytes() }
                    } else null
                } finally {
                    conn.disconnect()
                }
            }
            uriString.startsWith("file://") -> {
                val path = Uri.parse(uriString).path ?: return null
                val file = File(path)
                if (file.exists() && file.length() > 0L) file.readBytes() else null
            }
            uriString.startsWith("content://") -> {
                context.contentResolver.openInputStream(Uri.parse(uriString))?.use { it.readBytes() }
            }
            else -> {
                val file = File(uriString)
                if (file.exists() && file.length() > 0L) file.readBytes() else null
            }
        }
    }.getOrNull()

    private fun centerCropAndScale(src: Bitmap, targetPx: Int): Bitmap {
        val side = min(src.width, src.height).coerceAtLeast(1)
        val x = (src.width - side) / 2
        val y = (src.height - side) / 2
        val cropped = if (src.width == src.height) src else Bitmap.createBitmap(src, x, y, side, side)
        val scaled = if (cropped.width == targetPx) cropped else Bitmap.createScaledBitmap(cropped, targetPx, targetPx, true)
        if (cropped !== src && cropped !== scaled) cropped.recycle()
        return scaled
    }

    private fun renderPlaceholderBytes(isVoiceNote: Boolean): ByteArray {
        return runCatching {
            val size = TARGET_SIZE_PX
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, size.toFloat(), size.toFloat(),
                    if (isVoiceNote) intArrayOf(0xFF334155.toInt(), 0xFF1D4ED8.toInt())
                    else intArrayOf(0xFF1E293B.toInt(), 0xFF4F46E5.toInt()),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

            val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                style = Paint.Style.FILL
                strokeCap = Paint.Cap.ROUND
            }
            if (isVoiceNote) {
                // Clean centered voice waveform glyph
                val barHeights = floatArrayOf(0.24f, 0.48f, 0.72f, 0.56f, 0.80f, 0.44f, 0.28f)
                val barWidth = size * 0.055f
                val gap = size * 0.042f
                val totalW = barHeights.size * barWidth + (barHeights.size - 1) * gap
                var left = (size - totalW) / 2f
                val centerY = size / 2f
                for (h in barHeights) {
                    val half = (size * 0.50f * h) / 2f
                    canvas.drawRoundRect(
                        RectF(left, centerY - half, left + barWidth, centerY + half),
                        barWidth / 2f,
                        barWidth / 2f,
                        iconPaint
                    )
                    left += barWidth + gap
                }
            } else {
                // Clean centered music note glyph
                val path = Path().apply {
                    val s = size / 24f
                    moveTo(12f * s, 5f * s)
                    lineTo(12f * s, 14.3f * s)
                    addCircle(9.8f * s, 15.8f * s, 2.8f * s, Path.Direction.CW)
                }
                val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFFFFFF.toInt()
                    strokeWidth = size * 0.075f
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                }
                canvas.drawPath(path, iconPaint)
                canvas.drawLine(size * 0.50f, size * 0.26f, size * 0.50f, size * 0.63f, stemPaint)
                canvas.drawLine(size * 0.50f, size * 0.26f, size * 0.67f, size * 0.31f, stemPaint)
                canvas.drawCircle(size * 0.42f, size * 0.66f, size * 0.115f, iconPaint)
            }

            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            bitmap.recycle()
            out.toByteArray()
        }.getOrElse { ByteArray(0) }
    }
}
