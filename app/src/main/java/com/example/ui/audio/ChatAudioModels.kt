package com.example.ui.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.media.ChatFileTransferManager
import com.example.ui.Chat
import com.example.ui.Message
import com.example.ui.UserAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import kotlin.math.abs

enum class AudioRepeatMode {
    OFF,
    ALL,
    ONE
}

enum class AudioPlaybackMode {
    NORMAL,
    REPEAT_ONE,
    REPEAT_ALL,
    SHUFFLE,
    REVERSE
}

data class ChatAudioItem(
    val messageId: String,
    val chatId: String,
    val isVoiceNote: Boolean,
    val title: String,
    val artist: String,
    val sourceUrl: String,
    val localUri: String,
    val storagePath: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val senderName: String,
    val senderAvatarUrl: String?,
    val isMe: Boolean,
    val timestamp: Long,
    val waveformBars: List<Float>,
    val viaInlineSounds: Boolean = false,
    val artworkUri: String? = null
) {
    val stateKey: String
        get() = messageId.ifBlank { sourceUrl.ifBlank { localUri } }

    val displayTitle: String
        get() = when {
            isVoiceNote -> "Голосовое сообщение"
            title.isNotBlank() -> title
            fileName.isNotBlank() -> fileName.substringBeforeLast('.')
            else -> "Аудиозапись"
        }

    val displayArtist: String
        get() = when {
            isVoiceNote -> senderName.ifBlank { if (isMe) "Вы" else "Собеседник" }
            artist.isNotBlank() -> artist
            else -> "Аудиозапись"
        }

    val effectiveFileName: String
        get() {
            if (fileName.isNotBlank()) return fileName
            val ext = when {
                mimeType.contains("ogg", ignoreCase = true) -> "ogg"
                mimeType.contains("wav", ignoreCase = true) -> "wav"
                mimeType.contains("flac", ignoreCase = true) -> "flac"
                mimeType.contains("aac", ignoreCase = true) -> "aac"
                mimeType.contains("mp4", ignoreCase = true) || mimeType.contains("m4a", ignoreCase = true) -> "m4a"
                isVoiceNote -> "m4a"
                else -> "mp3"
            }
            val safeBase = displayTitle
                .replace("[^\\p{L}\\p{N}._-]+".toRegex(), "_")
                .trim('_')
                .ifBlank { "audio_${timestamp}" }
            return "$safeBase.$ext"
        }

    companion object {
        fun isVoiceNoteMessage(message: Message): Boolean {
            val mt = message.mediaType.orEmpty().lowercase(Locale.ROOT)
            if (mt == "voice" || mt == "voice_note") return true
            val raw = message.documentData
            if (!raw.isNullOrBlank()) {
                val docType = runCatching {
                    JSONObject(raw).optString("type").lowercase(Locale.ROOT)
                }.getOrDefault("")
                if (docType == "voice" || docType == "voice_note") return true
                val title = runCatching {
                    JSONObject(raw).optString("title")
                }.getOrDefault("")
                if (title.equals("Голосовое сообщение", ignoreCase = true)) return true
            }
            return false
        }

        fun isAudioOrVoiceMessage(message: Message): Boolean {
            if (isVoiceNoteMessage(message)) return true
            val mt = message.mediaType.orEmpty().lowercase(Locale.ROOT)
            if (mt == "audio") return true
            val raw = message.documentData
            if (!raw.isNullOrBlank()) {
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (json != null) {
                    val docType = json.optString("type").lowercase(Locale.ROOT)
                    if (docType == "telegram_sound" || docType == "audio") return true
                    val mime = json.optString("mimeType").lowercase(Locale.ROOT)
                    val fileName = json.optString("fileName").ifBlank { json.optString("name") }
                    if (docType.isBlank() && ChatFileTransferManager.isAudioMimeOrName(mime, fileName)) {
                        return true
                    }
                }
            }
            return !message.audioPath.isNullOrBlank()
        }

        fun fromMessage(
            message: Message,
            senderName: String,
            isMe: Boolean,
            senderAvatarUrl: String? = null
        ): ChatAudioItem? {
            if (!isAudioOrVoiceMessage(message)) return null
            val json = message.documentData?.takeIf { it.isNotBlank() }?.let {
                runCatching { JSONObject(it) }.getOrNull()
            }
            val isVoice = isVoiceNoteMessage(message)
            val rawUrl = listOfNotNull(
                json?.optString("uri")?.takeIf { it.isNotBlank() },
                message.audioPath?.takeIf { it.isNotBlank() },
                message.mediaPath?.takeIf { it.isNotBlank() }
            ).firstOrNull().orEmpty()
            val localUri = json?.optString("localUri").orEmpty()
            val storagePath = json?.optString("storagePath").orEmpty()
            val rawName = json?.optString("fileName").orEmpty()
                .ifBlank { json?.optString("name").orEmpty() }
                .ifBlank {
                    rawUrl.substringAfterLast('/').substringBefore('?')
                        .takeIf { it.contains('.') }.orEmpty()
                }
            val rawTitle = json?.optString("title").orEmpty()
                .ifBlank { message.text.removePrefix("🎵").trim().takeIf { !isVoice && it.isNotBlank() }.orEmpty() }
                .ifBlank { rawName.substringBeforeLast('.') }
            val rawArtist = json?.optString("artist").orEmpty()
                .ifBlank { if (isVoice) senderName else "Аудиозапись" }
            val durationMs = extractAudioDurationMs(json)
            val mime = json?.optString("mimeType").orEmpty()
                .ifBlank { if (isVoice) "audio/mp4" else "audio/mpeg" }
            val sizeBytes = json?.optLong("size", 0L)?.coerceAtLeast(0L) ?: 0L
            val viaInline = json?.optBoolean("viaInlineSounds", false) ?: false
            val parsedWaveform = parseWaveformBars(json?.optJSONArray("waveform"))
            val waveform = if (parsedWaveform.isNotEmpty()) {
                parsedWaveform
            } else {
                generateDeterministicWaveform(
                    seed = message.id.ifBlank { rawUrl },
                    barCount = 40
                )
            }
            val resolvedAvatar = senderAvatarUrl?.takeIf { it.isNotBlank() }
                ?: json?.optString("forwardSenderAvatarUrl")?.takeIf { it.isNotBlank() }
                ?: message.senderAvatarUrl?.takeIf { it.isNotBlank() }

            val resolvedArtwork = json?.optString("artworkUri")?.takeIf { it.isNotBlank() }
                ?: json?.optString("coverUrl")?.takeIf { it.isNotBlank() }

            return ChatAudioItem(
                messageId = message.id,
                chatId = message.chatId,
                isVoiceNote = isVoice,
                title = rawTitle,
                artist = rawArtist,
                sourceUrl = rawUrl,
                localUri = localUri,
                storagePath = storagePath,
                fileName = rawName,
                mimeType = mime,
                sizeBytes = sizeBytes,
                durationMs = durationMs,
                senderName = senderName,
                senderAvatarUrl = resolvedAvatar,
                isMe = isMe,
                timestamp = message.timestamp,
                waveformBars = waveform,
                viaInlineSounds = viaInline,
                artworkUri = resolvedArtwork
            )
        }
    }
}

fun extractAudioDurationMs(json: JSONObject?): Long {
    if (json == null) return 0L
    val ms = json.optLong("durationMs", 0L)
    if (ms > 0L) return ms
    val sec = json.optDouble("durationSec", 0.0)
    if (sec.isFinite() && sec > 0.0) return (sec * 1000.0).toLong()
    val secsAlt = json.optDouble("durationSeconds", 0.0)
    if (secsAlt.isFinite() && secsAlt > 0.0) return (secsAlt * 1000.0).toLong()
    val durStr = json.optString("duration", "").trim()
    if (durStr.isNotEmpty()) {
        val parts = durStr.split(":")
        if (parts.size == 2) {
            val m = parts[0].toLongOrNull() ?: return 0L
            val s = parts[1].toLongOrNull() ?: return 0L
            return (m * 60L + s) * 1000L
        } else if (parts.size == 3) {
            val h = parts[0].toLongOrNull() ?: return 0L
            val m = parts[1].toLongOrNull() ?: return 0L
            val s = parts[2].toLongOrNull() ?: return 0L
            return (h * 3600L + m * 60L + s) * 1000L
        }
    }
    return 0L
}

private fun parseWaveformBars(array: JSONArray?): List<Float> {
    if (array == null || array.length() == 0) return emptyList()
    val result = ArrayList<Float>(array.length())
    for (i in 0 until array.length()) {
        val v = array.optDouble(i, -1.0)
        if (v.isFinite() && v >= 0.0) {
            val normalized = if (v > 1.0) (v / 100.0) else v
            result.add(normalized.toFloat().coerceIn(0.12f, 1.0f))
        }
    }
    return result
}

fun generateDeterministicWaveform(seed: String, barCount: Int = 40): List<Float> {
    if (barCount <= 0) return emptyList()
    var state = seed.hashCode().toLong() and 0xFFFFFFFFL
    if (state == 0L) state = 0x5DEECE66DL
    return List(barCount) { idx ->
        state = (state * 1664525L + 1013904223L) and 0xFFFFFFFFL
        val raw = (state and 0xFFFFL).toFloat() / 65535f
        // Gentle envelope so voice waves look natural like Telegram
        val pos = idx.toFloat() / (barCount - 1).coerceAtLeast(1).toFloat()
        val envelope = 0.55f + 0.45f * kotlin.math.sin(pos * Math.PI).toFloat()
        val pulse = if (abs(idx - barCount * 0.62f) < 4f) 1.25f else 1.0f
        (0.16f + raw * 0.72f * envelope * pulse).coerceIn(0.14f, 1.0f)
    }
}

/**
 * Telegram-style voice timer (`00:17`).
 */
fun formatVoiceTimer(durationMs: Long): String {
    val totalSec = ((durationMs.coerceAtLeast(0L) + 250L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.ROOT, "%02d:%02d", mins, secs)
}

/**
 * Telegram-style track timer (`0:00`, `0:41`, `3:44`, `1:02:15`).
 */
fun formatAudioTrackTimer(durationMs: Long): String {
    val totalSec = (durationMs.coerceAtLeast(0L) / 1000L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.ROOT, "%d:%02d", mins, secs)
    }
}

fun nextAudioSpeed(current: Float): Float = when {
    current < 1.25f -> 1.5f
    current < 1.75f -> 2f
    else -> 1f
}

fun formatAudioSpeedLabel(speed: Float): String = when {
    speed >= 1.9f -> "2X"
    speed >= 1.4f -> "1.5X"
    else -> "1X"
}

fun formatAudioSpeedToast(speed: Float): String = when {
    speed >= 1.9f -> "Звук будет проигрываться в два раза быстрее."
    speed >= 1.4f -> "Звук будет проигрываться быстрее."
    else -> "Звук будет проигрываться с обычной скоростью."
}

fun formatForwardHeadingForMessages(messages: List<Message>): String {
    if (messages.isEmpty()) return "Переслать сообщение"
    val allVoice = messages.all { ChatAudioItem.isVoiceNoteMessage(it) }
    val allAudio = messages.all { ChatAudioItem.isAudioOrVoiceMessage(it) && !ChatAudioItem.isVoiceNoteMessage(it) }
    val count = messages.size
    return when {
        allAudio -> when {
            count == 1 -> "Переслать 1 аудиофайл"
            count % 10 in 2..4 && count % 100 !in 12..14 -> "Переслать $count аудиофайла"
            else -> "Переслать $count аудиофайлов"
        }
        allVoice -> when {
            count == 1 -> "Переслать 1 голосовое сообщение"
            count % 10 in 2..4 && count % 100 !in 12..14 -> "Переслать $count голосовых сообщения"
            else -> "Переслать $count голосовых сообщений"
        }
        count == 1 -> "Переслать 1 сообщение"
        count % 10 in 2..4 && count % 100 !in 12..14 -> "Переслать $count сообщения"
        else -> "Переслать $count сообщений"
    }
}

fun resolveNextAudioTrackIndex(
    currentIndex: Int,
    playlistSize: Int,
    repeatMode: AudioRepeatMode,
    userInitiated: Boolean
): Int {
    if (playlistSize <= 0) return -1
    if (currentIndex !in 0 until playlistSize) return 0
    if (!userInitiated && repeatMode == AudioRepeatMode.ONE) return currentIndex
    val next = currentIndex + 1
    return when {
        next < playlistSize -> next
        repeatMode == AudioRepeatMode.ALL || userInitiated -> 0
        else -> -1
    }
}

fun resolvePreviousAudioTrackIndex(
    currentIndex: Int,
    playlistSize: Int
): Int {
    if (playlistSize <= 0) return -1
    if (currentIndex <= 0) return playlistSize - 1
    return currentIndex - 1
}

fun resolveNextPlaylistIndex(
    currentIndex: Int,
    playlistSize: Int,
    mode: AudioPlaybackMode,
    userInitiated: Boolean,
    randomIndexProvider: (Int) -> Int = { size -> kotlin.random.Random.nextInt(size) }
): Int {
    if (playlistSize <= 0) return -1
    if (currentIndex !in 0 until playlistSize) return if (mode == AudioPlaybackMode.REVERSE) playlistSize - 1 else 0
    if (!userInitiated && mode == AudioPlaybackMode.REPEAT_ONE) return currentIndex
    if (playlistSize == 1) {
        return if (mode == AudioPlaybackMode.REPEAT_ONE || mode == AudioPlaybackMode.REPEAT_ALL || userInitiated) 0 else -1
    }
    return when (mode) {
        AudioPlaybackMode.SHUFFLE -> {
            val picked = randomIndexProvider(playlistSize).coerceIn(0, playlistSize - 1)
            if (picked == currentIndex) (picked + 1) % playlistSize else picked
        }
        AudioPlaybackMode.REVERSE -> {
            val prev = currentIndex - 1
            if (prev >= 0) prev else if (userInitiated) playlistSize - 1 else -1
        }
        AudioPlaybackMode.REPEAT_ALL -> (currentIndex + 1) % playlistSize
        AudioPlaybackMode.REPEAT_ONE -> if (userInitiated) (currentIndex + 1) % playlistSize else currentIndex
        AudioPlaybackMode.NORMAL -> {
            val next = currentIndex + 1
            if (next < playlistSize) next else if (userInitiated) 0 else -1
        }
    }
}

fun resolvePreviousPlaylistIndex(
    currentIndex: Int,
    playlistSize: Int,
    mode: AudioPlaybackMode
): Int {
    if (playlistSize <= 0) return -1
    if (mode == AudioPlaybackMode.REVERSE) {
        return if (currentIndex + 1 < playlistSize) currentIndex + 1 else 0
    }
    return resolvePreviousAudioTrackIndex(currentIndex, playlistSize)
}

fun resolveForwardedSenderAvatarUrl(
    message: Message,
    activeAccount: UserAccount?,
    knownUsersAvatars: Map<String, String> = emptyMap(),
    allChats: List<Chat> = emptyList()
): String? {
    val json = message.documentData?.takeIf { it.isNotBlank() }?.let {
        runCatching { JSONObject(it) }.getOrNull()
    }
    json?.optString("forwardSenderAvatarUrl")?.takeIf { it.isNotBlank() }?.let { return it }

    val originId = message.forwardOriginalSenderId?.takeIf { it.isNotBlank() }
    if (originId != null) {
        if (activeAccount != null && originId == activeAccount.id) {
            activeAccount.profilePicUrl.takeIf { it.isNotBlank() }?.let { return it }
        }
        knownUsersAvatars[originId]?.takeIf { it.isNotBlank() }?.let { return it }
        val bot = com.example.ui.botapi.BotRegistry.getBot(originId)
            ?: com.example.ui.botapi.BotRegistry.getCustomBots().find { it.id == originId }
        (bot as? com.example.ui.botapi.CustomBot)?.botPicUri?.takeIf { it.isNotBlank() }?.let { return it }
    }
    if (message.isForwarded) {
        message.senderAvatarUrl?.takeIf { it.isNotBlank() }?.let { return it }
    }
    if (originId != null && allChats.any { it.id == originId }) {
        val chatBot = com.example.ui.botapi.BotRegistry.getCustomBots().find { it.id == originId } as? com.example.ui.botapi.CustomBot
        chatBot?.botPicUri?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return null
}

suspend fun probeAudioDurationMs(file: File): Long = withContext(Dispatchers.IO) {
    if (!file.exists() || file.length() <= 0L) return@withContext 0L
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(file.absolutePath)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?.coerceAtLeast(0L) ?: 0L
    } catch (_: Exception) {
        0L
    } finally {
        runCatching { retriever.release() }
    }
}

suspend fun saveAudioToMusic(context: Context, item: ChatAudioItem): Boolean = withContext(Dispatchers.IO) {
    val file = ChatFileTransferManager.ensureFileCached(
        context = context.applicationContext,
        stateKey = item.stateKey,
        fileUrl = item.sourceUrl,
        localUri = item.localUri,
        storagePath = item.storagePath,
        fileName = item.effectiveFileName
    ) ?: return@withContext false
    if (!file.exists() || file.length() <= 0L) return@withContext false

    val safeName = item.effectiveFileName
    val resolvedMime = ChatFileTransferManager.inferMimeType(safeName, item.mimeType).let {
        if (it == "application/octet-stream") "audio/mpeg" else it
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, safeName)
            put(MediaStore.Audio.Media.TITLE, item.displayTitle)
            put(MediaStore.Audio.Media.ARTIST, item.displayArtist)
            put(MediaStore.Audio.Media.MIME_TYPE, resolvedMime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/KuoteX")
            put(MediaStore.Audio.Media.IS_MUSIC, if (item.isVoiceNote) 0 else 1)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri: Uri? = runCatching {
            resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull()
        if (uri != null) {
            val ok = runCatching {
                FileInputStream(file).use { input ->
                    resolver.openOutputStream(uri)?.use { output ->
                        input.copyTo(output)
                        output.flush()
                        true
                    } ?: false
                }
            }.getOrDefault(false)
            if (ok) {
                val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                runCatching { resolver.update(uri, done, null, null) }
                return@withContext true
            } else {
                runCatching { resolver.delete(uri, null, null) }
            }
        }
    }

    runCatching {
        val musicDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "KuoteX").apply {
            if (!exists()) mkdirs()
        }
        val dest = File(musicDir, safeName)
        file.copyTo(dest, overwrite = true)
        dest.exists() && dest.length() > 0L
    }.getOrDefault(false)
}

suspend fun shareAudioFile(context: Context, item: ChatAudioItem): Boolean = withContext(Dispatchers.IO) {
    val file = ChatFileTransferManager.ensureFileCached(
        context = context.applicationContext,
        stateKey = item.stateKey,
        fileUrl = item.sourceUrl,
        localUri = item.localUri,
        storagePath = item.storagePath,
        fileName = item.effectiveFileName
    ) ?: return@withContext false
    if (!file.exists() || file.length() <= 0L) return@withContext false

    withContext(Dispatchers.Main) {
        ChatFileTransferManager.shareFileViaFileProvider(
            context = context,
            file = file,
            mimeType = item.mimeType,
            title = "Поделиться аудио"
        )
    }
}
