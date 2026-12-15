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
import com.google.android.gms.tasks.Tasks
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Result of the photo upload to Firebase Storage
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
 * FirebaseStorageManager coordinates compressing images locally before
 * uploading them to Firebase Cloud Storage, ensuring optimal bandwidth usage
 * and cross-device sync for recipients.
 */
object FirebaseStorageManager {

    private const val TAG = "FirebaseStorageManager"
    private const val PHOTO_UPLOAD_TIMEOUT_MS = 45_000L

    private val _currentUploadState = MutableStateFlow<UploadProgressState>(UploadProgressState.Idle)
    val currentUploadState: StateFlow<UploadProgressState> = _currentUploadState.asStateFlow()

    /**
     * Complete pipeline:
     * 1. Compresses photo on background thread using ImageCompressionManager.
     * 2. Extracts tiny JPEG preview thumbnail for instant recipient display.
     * 3. Uploads compressed file to Firebase Storage and resolves HTTPS download URL.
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
        Log.i(TAG, "[Firebase Storage Pipeline] Initiating compressed upload for $fileName in chat $chatId (${preset.name})")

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
        val uniqueFileId = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        val safeName = fileName.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
        val storagePath = "chats/$chatId/photos/${uniqueFileId}_$safeName"
        val totalBytes = compressionResult.compressedSizeBytes.coerceAtLeast(1L)

        _currentUploadState.value = UploadProgressState.Uploading(
            progress = 0.08f,
            bytesUploaded = 0L,
            totalBytes = totalBytes
        )

        val remoteUrl = if (compressionResult.compressedFile.exists() && compressionResult.compressedFile.length() > 0L) {
            withTimeoutOrNull(PHOTO_UPLOAD_TIMEOUT_MS) {
                runCatching {
                    val ref = FirebaseStorage.getInstance().reference.child(storagePath)
                    val task = ref.putFile(Uri.fromFile(compressionResult.compressedFile))
                    task.addOnProgressListener { snap ->
                        val total = snap.totalByteCount.coerceAtLeast(totalBytes)
                        val transferred = snap.bytesTransferred.coerceAtLeast(0L)
                        val fraction = (transferred.toFloat() / total.toFloat()).coerceIn(0.08f, 0.96f)
                        _currentUploadState.value = UploadProgressState.Uploading(
                            progress = fraction,
                            bytesUploaded = transferred,
                            totalBytes = total
                        )
                    }
                    Tasks.await(task)
                    Tasks.await(ref.downloadUrl).toString().takeIf { it.isNotBlank() }
                }.onFailure { err ->
                    Log.w(TAG, "Firebase Storage photo upload failed, falling back to compressed local URI: ${err.message}")
                }.getOrNull()
            }
        } else null

        val uploaded = !remoteUrl.isNullOrBlank()
        val uploadDuration = System.currentTimeMillis() - uploadStart
        val totalDuration = System.currentTimeMillis() - pipelineStart
        val downloadUrl = remoteUrl ?: compressionResult.compressedUri.toString()

        val uploadResult = FirebaseStorageUploadResult(
            downloadUrl = downloadUrl,
            storagePath = if (uploaded) storagePath else "",
            compressionResult = compressionResult,
            uploadDurationMs = uploadDuration,
            totalDurationMs = totalDuration,
            isCachedLocally = true,
            isUploadedToCloud = uploaded,
            thumbBase64 = thumbBase64
        )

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
            action = "firebase_storage_photo_upload",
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
            "[Firebase Storage] Photo ready (cloud=$uploaded, path=${uploadResult.storagePath}). " +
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
