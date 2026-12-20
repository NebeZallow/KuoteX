package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.analytics.AnalyticsTracker
import com.example.media.ChatFileTransferManager
import com.example.utils.ImageCompressionManager
import com.example.utils.ImageCompressionPreset
import com.example.utils.ImageCompressionResult
import com.example.utils.NetworkBandwidthMonitor
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.io.File
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Locale

/**
 * Result of the photo upload to Railway
 */
data class FirebaseStorageUploadResult(
    val downloadUrl: String,
    val storagePath: String,
    val compressionResult: ImageCompressionResult,
    val uploadDurationMs: Long,
    val totalDurationMs: Long,
    val isCachedLocally: Boolean = true,
    val isUploadedToCloud: Boolean = false,
    val thumbBase64: String = ""
) {
    fun toDocumentJson(): String {
        val json = JSONObject().apply {
            put("uri", downloadUrl)
            put("localUri", compressionResult.compressedUri.toString())
            put("name", compressionResult.originalFileName)
            put("size", compressionResult.compressedSizeBytes)
            put("originalSize", compressionResult.originalSizeBytes)
            put("width", compressionResult.compressedWidth)
            put("height", compressionResult.compressedHeight)
            put("savedBytes", compressionResult.savedBytes)
            put("compressionRatio", compressionResult.compressionRatioPercent.toDouble())
            put("mimeType", compressionResult.mimeType)
            if (storagePath.isNotBlank()) put("storagePath", storagePath)
            put("isCompressed", true)
            if (thumbBase64.isNotBlank()) put("thumbBase64", thumbBase64)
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

/**
 * Upload state tracking
 */
sealed class UploadProgressState {
    object Idle : UploadProgressState()
    data class Compressing(val fileName: String) : UploadProgressState()
    data class Uploading(val progress: Float, val bytesUploaded: Long, val totalBytes: Long) : UploadProgressState()
    data class Success(val result: FirebaseStorageUploadResult) : UploadProgressState()
    data class Failure(val error: String) : UploadProgressState()
}

/**
 * Shared attachment progress. Photos use Railway, while other attachment
 * types retain their existing Firebase Storage transport.
 */
object FirebaseStorageManager {

    private const val TAG = "FirebaseStorageManager"

    /** Only a completed upload with a download token can be shared with a second device. */
    internal suspend fun uploadAttachment(file: File?, path: String, mime: String): String? {
        if (file == null || !file.isFile || file.length() == 0L) return null
        if (mime.startsWith("image/", ignoreCase = true)) {
            return uploadPhoto(file, mime)
        }
        val size = file.length()
        val timeout = 90_000L + (size / 128L).coerceAtMost(7_200_000L)
        return try {
            withTimeoutOrNull(timeout) {
                val ref = FirebaseStorage.getInstance().reference.child(path)
                val metadata = StorageMetadata.Builder()
                    .setContentType(mime.ifBlank { "application/octet-stream" })
                    .setCustomMetadata("ownerUid", safeCurrentFirebaseUser()?.uid.orEmpty())
                    .build()
                val task = ref.putFile(Uri.fromFile(file), metadata)
                task.addOnProgressListener { snapshot ->
                    val sent = snapshot.bytesTransferred
                    _currentUploadState.value = UploadProgressState.Uploading(
                        (sent.toFloat() / size).coerceIn(0.05f, 0.99f), sent, size
                    )
                }
                try {
                    task.await()
                    ref.downloadUrl.await().toString().takeIf { it.startsWith("https://") }
                } finally {
                    if (!task.isComplete) task.cancel()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Attachment upload failed", e)
            null
        }
    }

    private suspend fun uploadPhoto(file: File, mime: String): String =
        RailwayPhotos.upload(file, mime) { sent, total ->
            _currentUploadState.value = UploadProgressState.Uploading(
                (sent.toFloat() / total).coerceIn(0.05f, 0.99f), sent, total
            )
        }

    private val _currentUploadState = MutableStateFlow<UploadProgressState>(UploadProgressState.Idle)
    val currentUploadState: StateFlow<UploadProgressState> = _currentUploadState.asStateFlow()

    /**
     * Complete pipeline:
     * 1. Compresses photo on background thread using ImageCompressionManager.
     * 2. Extracts tiny JPEG preview thumbnail for instant recipient display.
     * 3. Uploads compressed file to Railway and resolves HTTPS download URL.
     * 4. Logs bandwidth savings & analytics.
     */
    suspend fun compressAndUploadPhoto(
        context: Context,
        chatId: String,
        imageUri: Uri,
        fileName: String = "photo_${System.currentTimeMillis()}.jpg",
        preset: ImageCompressionPreset = ImageCompressionPreset.BALANCED_AUTO
    ): FirebaseStorageUploadResult = withContext(Dispatchers.IO) {
        val pipelineStart = System.currentTimeMillis()
        Log.i(TAG, "[Railway Pipeline] Initiating compressed upload for $fileName in chat $chatId (${preset.name})")

        _currentUploadState.value = UploadProgressState.Compressing(fileName)

        val compressionResult = ImageCompressionManager.compressImage(
            context = context,
            imageUri = imageUri,
            originalName = fileName,
            preset = preset
        )

        val (_, _, thumbBase64) = if (compressionResult.compressedFile.exists()) {
            ChatFileTransferManager.extractCompactImageThumb(compressionResult.compressedFile)
        } else {
            Triple(0, 0, "")
        }

        val uploadStart = System.currentTimeMillis()
        val totalBytes = compressionResult.compressedSizeBytes.coerceAtLeast(1L)

        _currentUploadState.value = UploadProgressState.Uploading(
            progress = 0.08f,
            bytesUploaded = 0L,
            totalBytes = totalBytes
        )

        val remoteUrl = if (chatId == "saved_messages") {
            try {
                uploadPhoto(compressionResult.compressedFile, compressionResult.mimeType)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null // Saved messages also work offline.
            }
        } else uploadPhoto(compressionResult.compressedFile, compressionResult.mimeType)

        val uploaded = !remoteUrl.isNullOrBlank()
        val uploadDuration = System.currentTimeMillis() - uploadStart
        val totalDuration = System.currentTimeMillis() - pipelineStart
        val downloadUrl = remoteUrl ?: compressionResult.compressedUri.toString()

        val uploadResult = FirebaseStorageUploadResult(
            downloadUrl = downloadUrl,
            storagePath = "",
            compressionResult = compressionResult,
            uploadDurationMs = uploadDuration,
            totalDurationMs = totalDuration,
            isCachedLocally = true,
            isUploadedToCloud = uploaded,
            thumbBase64 = thumbBase64
        )

        if (!uploaded) {
            _currentUploadState.value = UploadProgressState.Failure("Фото не загружено")
            return@withContext uploadResult
        }
        _currentUploadState.value = UploadProgressState.Success(uploadResult)

        try {
            NetworkBandwidthMonitor.recordBatchSpike(
                label = "Photo Upload (Compressed ${compressionResult.compressedSizeBytes / 1024} KB)",
                sentBytes = compressionResult.compressedSizeBytes,
                receivedBytes = 512L
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not notify bandwidth monitor: ${e.message}")
        }

        AnalyticsTracker.logChatAction(
            action = "railway_photo_upload",
            chatId = chatId,
            metadata = mapOf(
                "storage_path" to uploadResult.storagePath,
                "uploaded_to_cloud" to uploaded,
                "original_kb" to (compressionResult.originalSizeBytes / 1024L),
                "compressed_kb" to (compressionResult.compressedSizeBytes / 1024L),
                "saved_bandwidth_kb" to compressionResult.savedKilobytes,
                "savings_percent" to compressionResult.compressionRatioPercent,
                "compression_duration_ms" to compressionResult.durationMs,
                "upload_duration_ms" to uploadDuration,
                "total_duration_ms" to totalDuration
            )
        )

        Log.i(
            TAG,
            "[Railway] Photo ready (cloud=$uploaded, path=${uploadResult.storagePath}). " +
                "Saved ${compressionResult.savedKilobytes} KB (${String.format(Locale.US, "%.1f", compressionResult.compressionRatioPercent)}%), " +
                "Total: ${totalDuration}ms"
        )

        uploadResult
    }

    fun setExternalUploadState(state: UploadProgressState) {
        _currentUploadState.value = state
    }

    /**
     * Reset upload state back to Idle
     */
    fun resetState() {
        _currentUploadState.value = UploadProgressState.Idle
    }
}
