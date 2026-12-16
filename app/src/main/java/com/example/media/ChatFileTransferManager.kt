package com.example.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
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
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class FileLimitExceeded(maxBytes: Long) : Exception("Максимальный размер файла — ${maxBytes / 1073741824L} ГБ")

data class FileUploadResult(
    val downloadUrl: String,
    val localUri: String,
    val storagePath: String,
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val width: Int = 0,
    val height: Int = 0,
    val thumbBase64: String = "",
    val isUploadedToCloud: Boolean = false
) {
    fun toDocumentJson(isSpoiler: Boolean = false): String {
        val json = JSONObject().apply {
            put("uri", downloadUrl)
            put("localUri", localUri)
            if (storagePath.isNotBlank()) put("storagePath", storagePath)
            put("name", fileName)
            put("size", sizeBytes)
            put("mimeType", mimeType.ifBlank { "application/octet-stream" })
            if (width > 0) put("width", width)
            if (height > 0) put("height", height)
            if (isSpoiler) put("isSpoiler", true)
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

data class AudioUploadResult(
    val downloadUrl: String,
    val localUri: String,
    val storagePath: String,
    val fileName: String,
    val title: String,
    val artist: String,
    val durationSec: Int,
    val sizeBytes: Long,
    val mimeType: String,
    val isUploadedToCloud: Boolean = false
)

sealed class FileDownloadState {
    object Idle : FileDownloadState()
    data class Downloading(
        val progress: Float,
        val bytesLoaded: Long,
        val totalBytes: Long
    ) : FileDownloadState()

    data class Ready(val localFile: File) : FileDownloadState()
    data class Error(val message: String) : FileDownloadState()
}

/**
 * Coordinates cross-device upload, Firestore/Storage synchronization, and recipient-side
 * caching/opening for documents, uncompressed gallery files, and music/audio tracks.
 */
object ChatFileTransferManager {

    private const val TAG = "ChatFileTransferMgr"
    private const val UPLOAD_TIMEOUT_MS = 60_000L
    private const val DOWNLOAD_TIMEOUT_MS = 90_000L
    private const val FILE_CACHE_DIR = "file_cache"
    private const val MAX_IMAGE_THUMB_BASE64_CHARS = 1500

    private val _downloadStates = MutableStateFlow<Map<String, FileDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, FileDownloadState>> = _downloadStates.asStateFlow()

    private val inFlightDownloads = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<File?>>()

    fun inferMimeType(fileName: String, rawMime: String?): String {
        val cleaned = rawMime?.trim().orEmpty()
        if (cleaned.isNotBlank() && cleaned != "application/octet-stream") {
            return cleaned
        }
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isBlank()) return "application/octet-stream"
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic" -> "image/heic"
            "mp4" -> "video/mp4"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "flac" -> "audio/flac"
            "aac" -> "audio/aac"
            "pdf" -> "application/pdf"
            "txt", "log", "md", "csv" -> "text/plain"
            "json" -> "application/json"
            "zip" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: cleaned.ifBlank { "application/octet-stream" }
        }
    }

    fun isImageMimeOrName(mimeType: String?, fileName: String?): Boolean {
        val m = mimeType.orEmpty().lowercase(Locale.US)
        val n = fileName.orEmpty().lowercase(Locale.US)
        return m.startsWith("image/") ||
            n.endsWith(".jpg") || n.endsWith(".jpeg") ||
            n.endsWith(".png") || n.endsWith(".webp") ||
            n.endsWith(".gif") || n.endsWith(".bmp") || n.endsWith(".heic")
    }

    fun isVideoMimeOrName(mimeType: String?, fileName: String?): Boolean {
        val m = mimeType.orEmpty().lowercase(Locale.US)
        val n = fileName.orEmpty().lowercase(Locale.US)
        return m.startsWith("video/") ||
            n.endsWith(".mp4") || n.endsWith(".mov") ||
            n.endsWith(".webm") || n.endsWith(".mkv")
    }

    fun isAudioMimeOrName(mimeType: String?, fileName: String?): Boolean {
        val m = mimeType.orEmpty().lowercase(Locale.US)
        val n = fileName.orEmpty().lowercase(Locale.US)
        return m.startsWith("audio/") ||
            n.endsWith(".mp3") || n.endsWith(".m4a") ||
            n.endsWith(".wav") || n.endsWith(".ogg") ||
            n.endsWith(".flac") || n.endsWith(".aac") || n.endsWith(".opus")
    }

    fun formatFileSize(bytes: Long): String = ChatVideoTransferManager.formatFileSize(bytes)

    suspend fun prepareAndUploadFile(
        context: Context,
        chatId: String,
        sourceUri: Uri,
        fileName: String,
        knownSizeBytes: Long = 0L,
        knownMimeType: String = "",
        maxBytes: Long = Long.MAX_VALUE
    ): FileUploadResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (knownSizeBytes > maxBytes || resolveUriSize(appContext, sourceUri) > maxBytes) throw FileLimitExceeded(maxBytes)
        val resolvedName = resolveFileName(appContext, sourceUri, fileName)
        val resolvedMime = inferMimeType(resolvedName, knownMimeType.ifBlank {
            runCatching { appContext.contentResolver.getType(sourceUri) }.getOrNull()
        })

        FirebaseStorageManager.setExternalUploadState(UploadProgressState.Compressing(resolvedName))

        val persistedUri = ImageCompressionManager.persistContentUriIfNeeded(
            context = appContext,
            sourceUri = sourceUri,
            subDir = "sent_files",
            preferredName = resolvedName
        )
        val localFile = persistedUri.path?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
        val actualSize = (localFile?.length() ?: knownSizeBytes).coerceAtLeast(resolveUriSize(appContext, sourceUri))

        if (actualSize > maxBytes) throw FileLimitExceeded(maxBytes)
        var width = 0
        var height = 0
        var thumbBase64 = ""
        if (localFile != null && isImageMimeOrName(resolvedMime, resolvedName)) {
            val (w, h, b64) = extractCompactImageThumb(localFile)
            width = w
            height = h
            thumbBase64 = b64
        }

        val uniquePrefix = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        val sanitizedName = resolvedName.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
        val storagePath = "chats/$chatId/files/${uniquePrefix}_$sanitizedName"

        val remoteUrl = uploadLocalFileToFirebaseStorage(
            localFile = localFile,
            storagePath = storagePath,
            totalBytes = actualSize.coerceAtLeast(1L)
        )
        val uploaded = !remoteUrl.isNullOrBlank()
        if (!uploaded) {
            FirebaseStorageManager.resetState()
        }

        FileUploadResult(
            downloadUrl = remoteUrl ?: persistedUri.toString(),
            localUri = persistedUri.toString(),
            storagePath = if (uploaded) storagePath else "",
            fileName = resolvedName,
            sizeBytes = actualSize,
            mimeType = resolvedMime,
            width = width,
            height = height,
            thumbBase64 = thumbBase64,
            isUploadedToCloud = uploaded
        )
    }

    suspend fun prepareAndUploadAudio(
        context: Context,
        chatId: String,
        sourceUri: Uri,
        title: String,
        artist: String,
        durationSec: Int,
        fileName: String = "",
        mimeType: String = ""
    ): AudioUploadResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val rawName = fileName.ifBlank {
            resolveFileName(appContext, sourceUri, title.ifBlank { "audio_${System.currentTimeMillis()}" })
        }
        val normalizedName = if (rawName.contains('.')) rawName else "$rawName.mp3"
        val resolvedMime = inferMimeType(normalizedName, mimeType.ifBlank {
            runCatching { appContext.contentResolver.getType(sourceUri) }.getOrNull()
        }).let { if (it == "application/octet-stream") "audio/mpeg" else it }

        FirebaseStorageManager.setExternalUploadState(UploadProgressState.Compressing(normalizedName))

        val persistedUri = ImageCompressionManager.persistContentUriIfNeeded(
            context = appContext,
            sourceUri = sourceUri,
            subDir = "sent_audio",
            preferredName = normalizedName
        )
        val localFile = persistedUri.path?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
        val actualSize = (localFile?.length() ?: resolveUriSize(appContext, sourceUri)).coerceAtLeast(0L)

        var finalTitle = title
        var finalArtist = artist
        var finalDurationSec = durationSec

        if (localFile != null && (finalTitle.isBlank() || finalArtist.isBlank() || finalDurationSec <= 0)) {
            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(localFile.absolutePath)
                if (finalTitle.isBlank()) {
                    finalTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
                }
                if (finalArtist.isBlank()) {
                    finalArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
                }
                if (finalDurationSec <= 0) {
                    val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                    if (durMs > 0L) {
                        finalDurationSec = (durMs / 1000L).toInt().coerceAtLeast(1)
                    }
                }
            }
            runCatching { retriever.release() }
        }

        finalTitle = finalTitle.ifBlank { normalizedName.substringBeforeLast('.') }
        finalArtist = finalArtist.ifBlank { "Аудиозапись" }
        finalDurationSec = finalDurationSec.coerceAtLeast(1)

        val uniquePrefix = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        val sanitizedName = normalizedName.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
        val storagePath = "chats/$chatId/audio/${uniquePrefix}_$sanitizedName"

        val remoteUrl = uploadLocalFileToFirebaseStorage(
            localFile = localFile,
            storagePath = storagePath,
            totalBytes = actualSize.coerceAtLeast(1L)
        )
        val uploaded = !remoteUrl.isNullOrBlank()
        if (!uploaded) {
            FirebaseStorageManager.resetState()
        }

        AudioUploadResult(
            downloadUrl = remoteUrl ?: persistedUri.toString(),
            localUri = persistedUri.toString(),
            storagePath = if (uploaded) storagePath else "",
            fileName = normalizedName,
            title = finalTitle,
            artist = finalArtist,
            durationSec = finalDurationSec,
            sizeBytes = actualSize,
            mimeType = resolvedMime,
            isUploadedToCloud = uploaded
        )
    }

    private suspend fun uploadLocalFileToFirebaseStorage(
        localFile: File?,
        storagePath: String,
        totalBytes: Long
    ): String? {
        if (localFile == null || !localFile.exists() || localFile.length() <= 0L) return null
        FirebaseStorageManager.setExternalUploadState(
            UploadProgressState.Uploading(
                progress = 0.05f,
                bytesUploaded = 0L,
                totalBytes = totalBytes
            )
        )
        val remoteUrl = withTimeoutOrNull(UPLOAD_TIMEOUT_MS) {
            runCatching {
                val ref = FirebaseStorage.getInstance().reference.child(storagePath)
                val task = ref.putFile(Uri.fromFile(localFile))
                task.addOnProgressListener { snap ->
                    val total = snap.totalByteCount.coerceAtLeast(totalBytes)
                    val transferred = snap.bytesTransferred.coerceAtLeast(0L)
                    val fraction = (transferred.toFloat() / total.toFloat()).coerceIn(0.05f, 0.98f)
                    FirebaseStorageManager.setExternalUploadState(
                        UploadProgressState.Uploading(
                            progress = fraction,
                            bytesUploaded = transferred,
                            totalBytes = total
                        )
                    )
                }
                Tasks.await(task)
                val downloadUri = Tasks.await(ref.downloadUrl)
                downloadUri.toString().takeIf { it.isNotBlank() }
            }.onFailure { err ->
                Log.w(TAG, "Firebase Storage upload failed for $storagePath: ${err.message}")
            }.getOrNull()
        }
        if (!remoteUrl.isNullOrBlank()) {
            FirebaseStorageManager.setExternalUploadState(
                UploadProgressState.Uploading(
                    progress = 1f,
                    bytesUploaded = totalBytes,
                    totalBytes = totalBytes
                )
            )
        }
        return remoteUrl
    }

    fun getFileCacheTarget(context: Context, keySource: String, fileName: String): File {
        val dir = File(context.filesDir, FILE_CACHE_DIR).apply { if (!exists()) mkdirs() }
        val hash = ChatVideoTransferManager.sha256Hex(keySource).take(20)
        val safeName = fileName.ifBlank { "file.bin" }.replace("[^a-zA-Z0-9._-]".toRegex(), "_").takeLast(64)
        return File(dir, "${hash}_$safeName")
    }

    fun findExistingLocalOrCachedFile(
        context: Context,
        fileUrl: String?,
        localUri: String? = null,
        storagePath: String? = null,
        fileName: String = "file.bin"
    ): File? {
        val localCandidates = listOfNotNull(
            localUri?.trim()?.takeIf { it.isNotBlank() },
            fileUrl?.trim()?.takeIf { it.isNotBlank() }
        )
        for (candidate in localCandidates) {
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
        }

        val cacheKeys = listOfNotNull(
            storagePath?.trim()?.takeIf { it.isNotBlank() },
            fileUrl?.trim()?.takeIf { it.isNotBlank() }
        )
        for (key in cacheKeys) {
            val cached = getFileCacheTarget(context, key, fileName)
            if (cached.exists() && cached.length() > 0L) return cached
        }
        return null
    }

    suspend fun ensureFileCached(
        context: Context,
        stateKey: String,
        fileUrl: String?,
        localUri: String? = null,
        storagePath: String? = null,
        fileName: String = "file.bin"
    ): File? = withContext(Dispatchers.IO) {
        val existing = findExistingLocalOrCachedFile(context, fileUrl, localUri, storagePath, fileName)
        if (existing != null) {
            updateState(stateKey, FileDownloadState.Ready(existing))
            return@withContext existing
        }

        // Handle content:// URI directly if still readable on sender device
        val contentCandidate = listOfNotNull(localUri, fileUrl).firstOrNull { it.startsWith("content://") }
        if (contentCandidate != null) {
            val target = getFileCacheTarget(context, contentCandidate, fileName)
            val copied = runCatching {
                context.contentResolver.openInputStream(Uri.parse(contentCandidate))?.use { input ->
                    FileOutputStream(target).use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
                target.exists() && target.length() > 0L
            }.getOrDefault(false)
            if (copied) {
                updateState(stateKey, FileDownloadState.Ready(target))
                return@withContext target
            }
        }

        val cacheKey = storagePath?.takeIf { it.isNotBlank() }
            ?: fileUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext null

        val targetFile = getFileCacheTarget(context, cacheKey, fileName)
        if (targetFile.exists() && targetFile.length() > 0L) {
            updateState(stateKey, FileDownloadState.Ready(targetFile))
            return@withContext targetFile
        }

        val deferred = coroutineScope {
            inFlightDownloads.computeIfAbsent(cacheKey) {
                async {
                    downloadFileInternal(
                        stateKey = stateKey,
                        fileUrl = fileUrl,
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
            inFlightDownloads.remove(cacheKey)
        }
    }

    private suspend fun downloadFileInternal(
        stateKey: String,
        fileUrl: String?,
        storagePath: String?,
        targetFile: File
    ): File? {
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
        updateState(stateKey, FileDownloadState.Downloading(progress = 0.03f, bytesLoaded = 0L, totalBytes = 0L))

        try {
            if (!storagePath.isNullOrBlank()) {
                val ok = withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
                    runCatching {
                        val ref = FirebaseStorage.getInstance().reference.child(storagePath)
                        val task = ref.getFile(tempFile)
                        task.addOnProgressListener { snap ->
                            val total = snap.totalByteCount.coerceAtLeast(1L)
                            val loaded = snap.bytesTransferred.coerceAtLeast(0L)
                            val fraction = (loaded.toFloat() / total.toFloat()).coerceIn(0.03f, 0.99f)
                            updateState(stateKey, FileDownloadState.Downloading(fraction, loaded, total))
                        }
                        Tasks.await(task)
                        tempFile.exists() && tempFile.length() > 0L
                    }.getOrDefault(false)
                } ?: false

                if (ok && finalizeTempFile(tempFile, targetFile)) {
                    updateState(stateKey, FileDownloadState.Ready(targetFile))
                    return targetFile
                }
            }

            val resolvedUrl = ChatVideoTransferManager.resolvePlayableHttpOrStorageUrl(fileUrl, storagePath)
            if (resolvedUrl.isNullOrBlank()) {
                updateState(stateKey, FileDownloadState.Error("Файл недоступен или ещё не загружен"))
                return null
            }

            val streamed = withTimeoutOrNull(DOWNLOAD_TIMEOUT_MS) {
                streamHttpToFile(resolvedUrl, tempFile) { loaded, total ->
                    val fraction = if (total > 0L) {
                        (loaded.toFloat() / total.toFloat()).coerceIn(0.03f, 0.99f)
                    } else 0.35f
                    updateState(stateKey, FileDownloadState.Downloading(fraction, loaded, total))
                }
            } ?: false

            if (streamed && finalizeTempFile(tempFile, targetFile)) {
                updateState(stateKey, FileDownloadState.Ready(targetFile))
                return targetFile
            }

            updateState(stateKey, FileDownloadState.Error("Не удалось скачать файл"))
            return null
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "File download failed for $stateKey: ${t.message}")
            runCatching { tempFile.delete() }
            updateState(stateKey, FileDownloadState.Error(t.message ?: "Ошибка загрузки файла"))
            return null
        }
    }

    fun openFileInSystemViewer(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String = "Открыть файл с помощью..."
    ): Boolean {
        val resolvedMime = inferMimeType(file.name, mimeType)
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        }.getOrNull() ?: return false

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolvedMime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrElse {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(Intent.createChooser(fallback, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
        }
    }

    fun shareFileViaFileProvider(
        context: Context,
        file: File,
        mimeType: String,
        title: String = "Поделиться файлом"
    ): Boolean {
        val resolvedMime = inferMimeType(file.name, mimeType)
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        }.getOrNull() ?: return false

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = resolvedMime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    suspend fun saveFileToDownloads(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return@withContext false
        val safeName = displayName.ifBlank { sourceFile.name }
        val resolvedMime = inferMimeType(safeName, mimeType)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/KuoteX")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = runCatching {
                resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            }.getOrNull()
            if (uri != null) {
                val ok = runCatching {
                    FileInputStream(sourceFile).use { input ->
                        resolver.openOutputStream(uri)?.use { output ->
                            input.copyTo(output)
                            output.flush()
                            true
                        } ?: false
                    }
                }.getOrDefault(false)
                if (ok) {
                    val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    runCatching { resolver.update(uri, done, null, null) }
                    return@withContext true
                } else {
                    runCatching { resolver.delete(uri, null, null) }
                }
            }
        }

        runCatching {
            val extDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "KuoteX").apply {
                if (!exists()) mkdirs()
            }
            val dest = File(extDir, safeName)
            sourceFile.copyTo(dest, overwrite = true)
            dest.exists() && dest.length() > 0L
        }.getOrDefault(false)
    }

    private fun resolveFileName(context: Context, uri: Uri, fallbackName: String): String {
        if (fallbackName.isNotBlank()) return fallbackName
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = c.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "file_${System.currentTimeMillis()}"
    }

    private fun resolveUriSize(context: Context, uri: Uri): Long {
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

    internal fun extractCompactImageThumb(file: File): Triple<Int, Int, String> {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val w = bounds.outWidth.coerceAtLeast(0)
            val h = bounds.outHeight.coerceAtLeast(0)
            if (w <= 0 || h <= 0) return Triple(0, 0, "")

            var sample = 1
            while ((w / sample) > 256 || (h / sample) > 256) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return Triple(w, h, "")
            val attempts = listOf(144 to 52, 112 to 42, 84 to 35)
            var thumb = ""
            for ((edge, quality) in attempts) {
                val ratio = minOf(edge.toFloat() / bmp.width.coerceAtLeast(1), edge.toFloat() / bmp.height.coerceAtLeast(1), 1f)
                val tw = (bmp.width * ratio).toInt().coerceAtLeast(1)
                val th = (bmp.height * ratio).toInt().coerceAtLeast(1)
                val scaled = if (tw != bmp.width || th != bmp.height) Bitmap.createScaledBitmap(bmp, tw, th, true) else bmp
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                if (scaled !== bmp) scaled.recycle()
                if (b64.length <= MAX_IMAGE_THUMB_BASE64_CHARS) {
                    thumb = b64
                    break
                }
            }
            bmp.recycle()
            Triple(w, h, thumb)
        }.getOrDefault(Triple(0, 0, ""))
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
            outFile.exists() && outFile.length() > 0L
        } catch (t: Throwable) {
            Log.w(TAG, "HTTP file download failed: ${t.message}")
            runCatching { outFile.delete() }
            false
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun updateState(key: String, state: FileDownloadState) {
        _downloadStates.update { current -> current + (key to state) }
    }
}
