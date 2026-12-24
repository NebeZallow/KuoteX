package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import android.util.LruCache
import com.example.data.FirebaseStorageManager
import com.example.data.UploadProgressState
import com.example.utils.ImageCompressionManager
import com.google.android.gms.tasks.Tasks
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class VideoMetadataInfo(
    val durationMs: Long = 0L,
    val durationText: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0L,
    val mimeType: String = "video/mp4",
    val thumbBase64: String = ""
)

data class VideoUploadResult(
    val downloadUrl: String,
    val localUri: String,
    val storagePath: String,
    val fileName: String,
    val metadata: VideoMetadataInfo,
    val isUploadedToCloud: Boolean
) {
    fun toDocumentJson(
        isHd: Boolean = false,
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L,
        videoMuted: Boolean = false,
        videoQualityLevel: Float = 1f,
        isSpoiler: Boolean = false,
        groupId: String? = null
    ): String {
        val json = JSONObject().apply {
            put("uri", downloadUrl)
            put("localUri", localUri)
            if (storagePath.isNotBlank()) put("storagePath", storagePath)
            put("name", fileName)
            put("size", metadata.sizeBytes)
            put("mimeType", metadata.mimeType.ifBlank { "video/mp4" })
            if (metadata.durationMs > 0L) put("durationMs", metadata.durationMs)
            if (metadata.durationText.isNotBlank()) put("duration", metadata.durationText)
            if (metadata.width > 0) put("width", metadata.width)
            if (metadata.height > 0) put("height", metadata.height)
            if (isHd) put("isHd", true)
            if (trimStartMs > 0L) put("trimStartMs", trimStartMs)
            if (trimEndMs > 0L) put("trimEndMs", trimEndMs)
            if (videoMuted) put("videoMuted", true)
            if (videoQualityLevel != 1f) put("videoQualityLevel", videoQualityLevel.toDouble())
            if (isSpoiler) put("isSpoiler", true)
            if (!groupId.isNullOrBlank()) put("groupId", groupId)
            // Keep documentData well under Firestore's 6000-byte limit even with E2E envelope overhead.
            if (metadata.thumbBase64.isNotBlank()) {
                put("thumbBase64", metadata.thumbBase64)
            }
        }
        val rendered = json.toString()
        if (rendered.length > MAX_DOCUMENT_DATA_CHARS && json.has("thumbBase64")) {
            json.remove("thumbBase64")
            return json.toString()
        }
        return rendered
    }

    companion object {
        private const val MAX_DOCUMENT_DATA_CHARS = 3800
    }
}

sealed class VideoDownloadState {
    object Idle : VideoDownloadState()
    data class Downloading(
        val progress: Float,
        val bytesLoaded: Long,
        val totalBytes: Long
    ) : VideoDownloadState()

    data class Ready(
        val localFile: File,
        val durationMs: Long = 0L
    ) : VideoDownloadState()

    data class Error(val message: String) : VideoDownloadState()
}

/**
 * Coordinates cross-device video initialization:
 * 1. Sender: persists local video, extracts real metadata + compact JPEG thumbnail, uploads MP4 to
 *    Firebase Storage, and attaches both HTTPS downloadUrl and storagePath into Firestore message metadata.
 * 2. Recipient: detects unreachable sender-local file:// URIs, resolves fresh Firebase Storage
 *    download URLs when needed, streams/caches MP4s into filesDir/video_cache, and decodes thumbnails.
 */
object ChatVideoTransferManager {

    private const val TAG = "ChatVideoTransferMgr"
    private const val MAX_THUMB_BASE64_CHARS = 2200
    private const val DOWNLOAD_TIMEOUT_MS = 90_000L
    private const val VIDEO_CACHE_DIR = "video_cache"

    private val _downloadStates = MutableStateFlow<Map<String, VideoDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, VideoDownloadState>> = _downloadStates.asStateFlow()

    private val thumbnailCache = object : LruCache<String, Bitmap>(48) {}
    private val inFlightDownloads = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<File?>>()

    fun formatDurationMs(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSec = (durationMs / 1000L).coerceAtLeast(1L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        return when {
            bytes >= 1024L * 1024L * 1024L ->
                String.format(Locale("ru"), "%.1f ГБ", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L ->
                String.format(Locale("ru"), "%.1f МБ", bytes / (1024.0 * 1024.0))
            bytes >= 1024L ->
                String.format(Locale("ru"), "%d КБ", (bytes / 1024L).coerceAtLeast(1L))
            else -> "$bytes Б"
        }
    }

    fun decodeThumbnailBitmap(cacheKey: String, thumbBase64: String?): Bitmap? {
        if (thumbBase64.isNullOrBlank()) return null
        val key = "b64_${cacheKey}_${thumbBase64.hashCode()}"
        thumbnailCache.get(key)?.let { return it }
        return runCatching {
            val bytes = Base64.decode(thumbBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { bmp ->
                thumbnailCache.put(key, bmp)
            }
        }.getOrNull()
    }

    fun getCachedThumbnail(key: String): Bitmap? = thumbnailCache.get(key)

    fun putCachedThumbnail(key: String, bitmap: Bitmap) {
        thumbnailCache.put(key, bitmap)
    }

    suspend fun extractVideoMetadataAndThumb(
        context: Context,
        uri: Uri,
        knownSizeBytes: Long = 0L,
        knownMimeType: String = ""
    ): VideoMetadataInfo = withContext(Dispatchers.IO) {
        var durationMs = 0L
        var width = 0
        var height = 0
        var sizeBytes = knownSizeBytes
        var mimeType = knownMimeType.ifBlank {
            runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        }.ifBlank { "video/mp4" }

        if (sizeBytes <= 0L) {
            sizeBytes = resolveUriSizeBytes(context, uri)
        }

        var thumbBase64 = ""
        val retriever = MediaMetadataRetriever()
        try {
            when (uri.scheme?.lowercase()) {
                "file", null -> {
                    val path = uri.path.orEmpty()
                    if (path.isNotBlank() && File(path).exists()) {
                        retriever.setDataSource(path)
                    } else {
                        retriever.setDataSource(context, uri)
                    }
                }
                else -> retriever.setDataSource(context, uri)
            }

            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val detectedMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            if (!detectedMime.isNullOrBlank()) {
                mimeType = detectedMime
            }

            val rawFrame = pickBestPreviewFrame(retriever, durationMs, maxSize = 320)

            if (rawFrame != null) {
                thumbBase64 = encodeCompactThumbBase64(rawFrame)
                runCatching { rawFrame.recycle() }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Metadata extraction failed for $uri: ${t.message}")
        } finally {
            runCatching { retriever.release() }
        }

        VideoMetadataInfo(
            durationMs = durationMs,
            durationText = formatDurationMs(durationMs),
            width = width,
            height = height,
            sizeBytes = sizeBytes,
            mimeType = mimeType,
            thumbBase64 = thumbBase64
        )
    }

    private fun pickBestPreviewFrame(
        retriever: MediaMetadataRetriever,
        durationMs: Long,
        maxSize: Int
    ): Bitmap? {
        val candidatesUs = buildList {
            if (durationMs > 900L) {
                add(500_000L)
                add(minOf(1_200_000L, (durationMs * 500L)))
                add(250_000L)
            } else if (durationMs > 200L) {
                add((durationMs * 500L))
                add(150_000L)
            }
            add(0L)
        }.distinct()

        var brightest: Bitmap? = null
        var bestScore = -1f
        for (timeUs in candidatesUs) {
            val frame = runCatching {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST,
                        maxSize,
                        maxSize
                    )
                } else {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                }
            }.getOrNull() ?: runCatching {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        maxSize,
                        maxSize
                    )
                } else {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
            }.getOrNull() ?: continue

            val score = estimateAverageLuminance(frame)
            if (score >= MIN_BRIGHT_LUMA) {
                if (brightest != null && brightest !== frame) runCatching { brightest.recycle() }
                return frame
            }
            if (score > bestScore) {
                if (brightest != null && brightest !== frame) runCatching { brightest.recycle() }
                brightest = frame
                bestScore = score
            } else if (frame !== brightest) {
                runCatching { frame.recycle() }
            }
        }
        return brightest
    }

    internal fun estimateAverageLuminance(bitmap: Bitmap): Float {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return 0f
        val stepX = (w / 10).coerceAtLeast(1)
        val stepY = (h / 10).coerceAtLeast(1)
        var sum = 0.0
        var count = 0
        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                sum += 0.299 * r + 0.587 * g + 0.114 * b
                count++
                x += stepX
            }
            y += stepY
        }
        return if (count > 0) (sum / count).toFloat() else 0f
    }

    private fun encodeCompactThumbBase64(source: Bitmap): String {
        val attempts = listOf(168 to 52, 136 to 44, 108 to 36, 84 to 32)
        for ((maxEdge, quality) in attempts) {
            val scaled = scaleBitmapDown(source, maxEdge)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            if (scaled !== source) {
                scaled.recycle()
            }
            if (encoded.length <= MAX_THUMB_BASE64_CHARS) {
                return encoded
            }
        }
        return ""
    }

    private fun scaleBitmapDown(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxEdge && h <= maxEdge) return bitmap
        val ratio = if (w >= h) maxEdge.toFloat() / w else maxEdge.toFloat() / h
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun resolveUriSizeBytes(context: Context, uri: Uri): Long {
        if (uri.scheme == "file" || uri.scheme == null) {
            val f = File(uri.path.orEmpty())
            if (f.exists()) return f.length()
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0) c.getLong(idx) else 0L
                } else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    suspend fun prepareAndUploadVideo(
        context: Context,
        chatId: String,
        sourceUri: Uri,
        fileName: String,
        knownSizeBytes: Long = 0L,
        knownMimeType: String = "video/mp4",
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L
    ): VideoUploadResult = withContext(Dispatchers.IO) {
        val safeInputName = fileName.ifBlank { "video_${System.currentTimeMillis()}.mp4" }
        val normalizedName = if (safeInputName.contains('.')) safeInputName else "$safeInputName.mp4"

        FirebaseStorageManager.setExternalUploadState(UploadProgressState.Compressing(normalizedName))

        val persistedUri = ImageCompressionManager.persistContentUriIfNeeded(
            context = context,
            sourceUri = sourceUri,
            subDir = "sent_videos",
            preferredName = normalizedName
        )

        val localFile = persistedUri.path?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
        val baseMeta = extractVideoMetadataAndThumb(
            context = context,
            uri = persistedUri,
            knownSizeBytes = localFile?.length() ?: knownSizeBytes,
            knownMimeType = knownMimeType
        )
        val effectiveDurationMs = when {
            trimEndMs > trimStartMs -> (trimEndMs - trimStartMs)
            else -> baseMeta.durationMs
        }
        val metadata = baseMeta.copy(
            durationMs = effectiveDurationMs,
            durationText = formatDurationMs(effectiveDurationMs).ifBlank { baseMeta.durationText }
        )

        val uniquePrefix = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        val sanitizedFileName = normalizedName.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
        val storagePath = "chats/$chatId/videos/${uniquePrefix}_$sanitizedFileName"

        val remoteDownloadUrl = FirebaseStorageManager.uploadAttachment(localFile, storagePath, metadata.mimeType)
        val uploadedToCloud = !remoteDownloadUrl.isNullOrBlank()
        val finalUrl = remoteDownloadUrl ?: persistedUri.toString()
        if (uploadedToCloud) {
            FirebaseStorageManager.setExternalUploadState(
                UploadProgressState.Uploading(
                    progress = 1f,
                    bytesUploaded = metadata.sizeBytes,
                    totalBytes = metadata.sizeBytes
                )
            )
        } else {
            FirebaseStorageManager.resetState()
        }

        VideoUploadResult(
            downloadUrl = finalUrl,
            localUri = persistedUri.toString(),
            storagePath = "",
            fileName = normalizedName,
            metadata = metadata,
            isUploadedToCloud = uploadedToCloud
        )
    }

    fun getVideoCacheFile(context: Context, keySource: String): File {
        val cacheDir = File(context.filesDir, VIDEO_CACHE_DIR).apply { if (!exists()) mkdirs() }
        val hash = sha256Hex(keySource)
        return File(cacheDir, "$hash.mp4")
    }

    fun findExistingLocalOrCachedFile(
        context: Context,
        videoUrl: String?,
        storagePath: String? = null
    ): File? {
        val candidates = listOfNotNull(
            videoUrl?.trim()?.takeIf { it.isNotBlank() },
            storagePath?.trim()?.takeIf { it.isNotBlank() }
        )
        for (candidate in candidates) {
            if (candidate.startsWith("file://")) {
                val p = runCatching { Uri.parse(candidate).path }.getOrNull().orEmpty()
                if (p.isNotBlank()) {
                    val f = File(p)
                    if (f.exists() && f.length() > 0L) return f
                }
            } else if (candidate.startsWith("/")) {
                val f = File(candidate)
                if (f.exists() && f.length() > 0L) return f
            }
            val cached = getVideoCacheFile(context, candidate)
            if (cached.exists() && cached.length() > 0L) return cached
        }
        return null
    }

    fun isRemoteVideoUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("gs://", ignoreCase = true)
    }

    suspend fun resolvePlayableHttpOrStorageUrl(
        videoUrl: String?,
        storagePath: String?
    ): String? = withContext(Dispatchers.IO) {
        val trimmed = videoUrl?.trim().orEmpty()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext trimmed
        }
        val pathToResolve = when {
            !storagePath.isNullOrBlank() -> storagePath.trim()
            trimmed.startsWith("gs://", ignoreCase = true) -> trimmed
            else -> ""
        }
        if (pathToResolve.isBlank()) return@withContext null

        runCatching {
            val storage = FirebaseStorage.getInstance()
            val ref = if (pathToResolve.startsWith("gs://", ignoreCase = true)) {
                storage.getReferenceFromUrl(pathToResolve)
            } else {
                storage.reference.child(pathToResolve)
            }
            Tasks.await(ref.downloadUrl).toString().takeIf { it.isNotBlank() }
        }.onFailure { err ->
            Log.w(TAG, "Failed resolving downloadUrl for $pathToResolve: ${err.message}")
        }.getOrNull()
    }

    /**
     * Ensures a sent video is downloaded & initialized on the recipient device so playback,
     * thumbnails, MediaStore export, and sharing all work reliably.
     */
    suspend fun ensureVideoCached(
        context: Context,
        stateKey: String,
        videoUrl: String?,
        storagePath: String? = null
    ): File? = withContext(Dispatchers.IO) {
        val existing = findExistingLocalOrCachedFile(context, videoUrl, storagePath)
        if (existing != null) {
            val durationMs = extractDurationQuick(existing)
            updateState(stateKey, VideoDownloadState.Ready(existing, durationMs))
            return@withContext existing
        }

        val effectiveCacheKey = storagePath?.takeIf { it.isNotBlank() }
            ?: videoUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext null

        val targetFile = getVideoCacheFile(context, effectiveCacheKey)
        if (targetFile.exists() && targetFile.length() > 0L) {
            val durationMs = extractDurationQuick(targetFile)
            updateState(stateKey, VideoDownloadState.Ready(targetFile, durationMs))
            return@withContext targetFile
        }

        val deferred = coroutineScope {
            inFlightDownloads.computeIfAbsent(effectiveCacheKey) {
                async {
                    downloadVideoInternal(
                        context = context,
                        stateKey = stateKey,
                        videoUrl = videoUrl,
                        storagePath = storagePath,
                        targetFile = targetFile
                    )
                }
            }
        }

        return@withContext try {
            deferred.await()
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            inFlightDownloads.remove(effectiveCacheKey)
        }
    }

    private suspend fun downloadVideoInternal(
        context: Context,
        stateKey: String,
        videoUrl: String?,
        storagePath: String?,
        targetFile: File
    ): File? {
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
        updateState(stateKey, VideoDownloadState.Downloading(progress = 0.02f, bytesLoaded = 0L, totalBytes = 0L))

        try {
            // Token URLs work for recipients without direct bucket read access.
            if (!storagePath.isNullOrBlank() && !videoUrl.orEmpty().startsWith("https://")) {
                val firebaseOk = withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
                    runCatching {
                        val ref = FirebaseStorage.getInstance().reference.child(storagePath)
                        val task = ref.getFile(tempFile)
                        task.addOnProgressListener { snap ->
                            val total = snap.totalByteCount.coerceAtLeast(1L)
                            val loaded = snap.bytesTransferred.coerceAtLeast(0L)
                            val fraction = (loaded.toFloat() / total.toFloat()).coerceIn(0.02f, 0.99f)
                            updateState(stateKey, VideoDownloadState.Downloading(fraction, loaded, total))
                        }
                        Tasks.await(task)
                        tempFile.exists() && tempFile.length() > 0L
                    }.getOrDefault(false)
                } ?: false

                if (firebaseOk && finalizeTempFile(tempFile, targetFile)) {
                    val durationMs = extractDurationQuick(targetFile)
                    updateState(stateKey, VideoDownloadState.Ready(targetFile, durationMs))
                    return targetFile
                }
            }

            // Strategy 2: Resolve HTTP(S) URL (either direct or via storagePath downloadUrl) and stream
            val resolvedUrl = resolvePlayableHttpOrStorageUrl(videoUrl, storagePath)
            if (resolvedUrl.isNullOrBlank()) {
                updateState(stateKey, VideoDownloadState.Error("Видео ещё не синхронизировано"))
                return null
            }

            val streamed = withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
                streamHttpToFile(resolvedUrl, tempFile) { loaded, total ->
                    val fraction = if (total > 0L) {
                        (loaded.toFloat() / total.toFloat()).coerceIn(0.02f, 0.99f)
                    } else 0.35f
                    updateState(stateKey, VideoDownloadState.Downloading(fraction, loaded, total))
                }
            } ?: false

            if (streamed && finalizeTempFile(tempFile, targetFile)) {
                val durationMs = extractDurationQuick(targetFile)
                updateState(stateKey, VideoDownloadState.Ready(targetFile, durationMs))
                return targetFile
            }

            updateState(stateKey, VideoDownloadState.Error("Не удалось загрузить видео"))
            return null
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "Video initialization failed for $stateKey: ${t.message}")
            runCatching { tempFile.delete() }
            updateState(stateKey, VideoDownloadState.Error(t.message ?: "Ошибка загрузки видео"))
            return null
        }
    }

    private fun finalizeTempFile(tempFile: File, targetFile: File): Boolean {
        if (!tempFile.exists() || tempFile.length() <= 0L) return false
        if (targetFile.exists()) targetFile.delete()
        if (tempFile.renameTo(targetFile)) return true
        return runCatching {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
            targetFile.exists() && targetFile.length() > 0L
        }.getOrDefault(false)
    }

    private fun streamHttpToFile(
        urlStr: String,
        outFile: File,
        onProgress: (loaded: Long, total: Long) -> Unit
    ): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
            }
            connection.connect()
            if (connection.responseCode !in 200..299) {
                return false
            }
            val total = connection.contentLengthLong.coerceAtLeast(0L)
            var loaded = 0L
            connection.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        loaded += read
                        onProgress(loaded, total)
                    }
                    output.flush()
                }
            }
            loaded > 0L && (total == 0L || loaded == total) && outFile.length() == loaded
        } catch (t: Throwable) {
            Log.w(TAG, "HTTP video download failed: ${t.message}")
            runCatching { outFile.delete() }
            false
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun extractDurationQuick(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun extractFrameBitmap(
        context: Context,
        cacheKey: String,
        source: String?,
        storagePath: String? = null,
        thumbBase64: String? = null
    ): Bitmap? = withContext(Dispatchers.IO) {
        thumbnailCache.get(cacheKey)?.let { return@withContext it }
        decodeThumbnailBitmap(cacheKey, thumbBase64)?.let { bmp ->
            thumbnailCache.put(cacheKey, bmp)
            return@withContext bmp
        }

        val cachedOrLocal = findExistingLocalOrCachedFile(context, source, storagePath)
        val targetSource = cachedOrLocal?.absolutePath ?: source?.trim().orEmpty()
        if (targetSource.isBlank()) return@withContext null

        val retriever = MediaMetadataRetriever()
        val frame = try {
            when {
                targetSource.startsWith("content://") -> retriever.setDataSource(context, Uri.parse(targetSource))
                targetSource.startsWith("file://") -> {
                    val p = Uri.parse(targetSource).path.orEmpty()
                    if (p.isBlank() || !File(p).exists()) return@withContext null
                    retriever.setDataSource(p)
                }
                targetSource.startsWith("/") -> {
                    if (!File(targetSource).exists()) return@withContext null
                    retriever.setDataSource(targetSource)
                }
                targetSource.startsWith("http://") || targetSource.startsWith("https://") -> {
                    retriever.setDataSource(targetSource, emptyMap())
                }
                else -> return@withContext null
            }
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            pickBestPreviewFrame(retriever, durationMs, maxSize = 480)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }

        if (frame != null) {
            thumbnailCache.put(cacheKey, frame)
        }
        frame
    }

    suspend fun saveVideoToDownloads(
        context: Context,
        stateKey: String,
        source: String?,
        storagePath: String? = null,
        suggestedName: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val file = findExistingLocalOrCachedFile(context, source, storagePath)
            ?: ensureVideoCached(context, stateKey, source, storagePath)
            ?: return@withContext false

        val cleanName = (suggestedName?.takeIf { it.isNotBlank() } ?: "KuoteX_video_note_${System.currentTimeMillis()}.mp4")
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .let { if (it.endsWith(".mp4", ignoreCase = true)) it else "$it.mp4" }

        runCatching {
            val resolver = context.contentResolver
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, cleanName)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, "video/mp4")
                    put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_DOWNLOADS}/KuoteX")
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext false
                resolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { input -> input.copyTo(out) }
                } ?: run {
                    resolver.delete(uri, null, null)
                    return@withContext false
                }
                val done = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
                true
            } else {
                val dir = android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS
                )?.let { File(it, "KuoteX") } ?: return@withContext false
                if (!dir.exists()) dir.mkdirs()
                val dest = File(dir, cleanName)
                file.copyTo(dest, overwrite = true)
                dest.exists() && dest.length() > 0L
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed saving video to Downloads: ${err.message}")
        }.getOrDefault(false)
    }

    private fun updateState(key: String, state: VideoDownloadState) {
        _downloadStates.update { current ->
            current + (key to state)
        }
    }

    internal fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    private const val MIN_BRIGHT_LUMA = 18f
}
