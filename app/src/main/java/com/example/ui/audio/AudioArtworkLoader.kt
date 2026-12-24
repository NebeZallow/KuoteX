package com.example.ui.audio

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Size
import androidx.core.content.ContextCompat
import com.example.media.ChatFileTransferManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads device audio metadata and extracts/caches embedded album artwork safely on IO threads.
 */
object AudioArtworkLoader {
    private const val ARTWORK_DIR = "audio_artwork"
    private const val MAX_ARTWORK_PX = 256
    private val memoryCache = ConcurrentHashMap<String, String>()
    private val failedKeys = ConcurrentHashMap.newKeySet<String>()

    fun hasDeviceAudioPermission(context: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    fun requiredDeviceAudioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun albumArtContentUri(albumId: Long): String? {
        if (albumId <= 0L) return null
        return ContentUris.withAppendedId(
            Uri.parse("content://media/external/audio/albumart"),
            albumId
        ).toString()
    }

    /**
     * Queries real music tracks stored on the device via MediaStore.Audio.Media.
     */
    suspend fun loadDeviceAudioTracks(
        context: Context,
        query: String = "",
        limit: Int = 200
    ): List<ProfilePlaylistTrack> = withContext(Dispatchers.IO) {
        if (!hasDeviceAudioPermission(context)) return@withContext emptyList()
        val trimmed = query.trim().lowercase(Locale.ROOT)
        val result = ArrayList<ProfilePlaylistTrack>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE
        )
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0",
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)

                while (cursor.moveToNext() && result.size < limit) {
                    val id = cursor.getLong(idCol)
                    val displayName = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol).orEmpty() else ""
                    val title = rawTitle.ifBlank { displayName.substringBeforeLast('.') }.ifBlank { "Audio $id" }
                    val rawArtist = if (artistCol >= 0) cursor.getString(artistCol).orEmpty() else ""
                    val artist = rawArtist.takeIf { it.isNotBlank() } ?: "<unknown>"
                    if (trimmed.isNotEmpty() &&
                        !title.lowercase(Locale.ROOT).contains(trimmed) &&
                        !artist.lowercase(Locale.ROOT).contains(trimmed) &&
                        !displayName.lowercase(Locale.ROOT).contains(trimmed)
                    ) {
                        continue
                    }
                    val durMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    val albumId = if (albumCol >= 0) cursor.getLong(albumCol) else -1L
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty().ifBlank { "audio/mpeg" } else "audio/mpeg"
                    val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val trackUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

                    result += ProfilePlaylistTrack(
                        id = "dev_$id",
                        title = title,
                        artist = artist,
                        sourceUrl = "",
                        localUri = trackUri.toString(),
                        fileName = displayName.ifBlank { "$title.mp3" },
                        mimeType = mime,
                        sizeBytes = sizeBytes,
                        durationMs = durMs,
                        artworkUri = albumArtContentUri(albumId),
                        albumId = albumId,
                        isCached = true,
                        addedAt = System.currentTimeMillis()
                    )
                }
            }
        }
        result
    }

    /**
     * Reads metadata and extracts embedded cover art from a user-picked SAF audio Uri.
     */
    suspend fun extractTrackFromPickedUri(
        context: Context,
        uri: Uri
    ): ProfilePlaylistTrack = withContext(Dispatchers.IO) {
        var fileName = ""
        var sizeBytes = 0L
        var mimeType = context.contentResolver.getType(uri).orEmpty().ifBlank { "audio/mpeg" }
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) fileName = cursor.getString(nameIdx).orEmpty()
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                }
            }
        }

        var title = fileName.substringBeforeLast('.').ifBlank { "Аудиозапись" }
        var artist = "<unknown>"
        var durationMs = 0L
        val retriever = MediaMetadataRetriever()
        var embeddedBytes: ByteArray? = null
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.takeIf { it > 0L }?.let { durationMs = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?.takeIf { it.isNotBlank() }?.let { mimeType = it }
            embeddedBytes = runCatching { retriever.embeddedPicture }.getOrNull()
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }

        val key = shaKey(uri.toString())
        val cachedArt = if (embeddedBytes != null && embeddedBytes.isNotEmpty()) {
            saveArtworkBytes(context, key, embeddedBytes)
        } else {
            loadThumbnailFallback(context, uri, key)
        }

        ProfilePlaylistTrack(
            id = "picked_$key",
            title = title,
            artist = artist,
            sourceUrl = "",
            localUri = uri.toString(),
            fileName = fileName.ifBlank { "$title.mp3" },
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            durationMs = durationMs,
            artworkUri = cachedArt,
            isCached = true,
            addedAt = System.currentTimeMillis()
        )
    }

    /**
     * Resolves and caches embedded album art for a local or cached audio item.
     */
    suspend fun resolveAndCacheArtworkForUri(
        context: Context,
        keySeed: String,
        localUri: String? = null,
        localFile: File? = null,
        existingArtworkUri: String? = null
    ): String? = withContext(Dispatchers.IO) {
        val key = shaKey(keySeed)
        memoryCache[key]?.takeIf { File(Uri.parse(it).path.orEmpty()).exists() }?.let { return@withContext it }

        val targetFile = artworkFile(context, key)
        if (targetFile.exists() && targetFile.length() > 0L) {
            return@withContext Uri.fromFile(targetFile).toString().also { memoryCache[key] = it }
        }

        if (failedKeys.contains(key)) return@withContext existingArtworkUri

        // 1. Try MediaMetadataRetriever embeddedPicture from local file or content Uri
        val retriever = MediaMetadataRetriever()
        val embedded: ByteArray? = try {
            when {
                localFile != null && localFile.exists() && localFile.length() > 0L -> {
                    retriever.setDataSource(localFile.absolutePath)
                    retriever.embeddedPicture
                }
                !localUri.isNullOrBlank() -> {
                    val uri = Uri.parse(localUri)
                    if (uri.scheme == "file" && uri.path != null) {
                        retriever.setDataSource(uri.path)
                    } else {
                        retriever.setDataSource(context, uri)
                    }
                    retriever.embeddedPicture
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }

        if (embedded != null && embedded.isNotEmpty()) {
            saveArtworkBytes(context, key, embedded)?.let { return@withContext it }
        }

        // 2. Try Android 10+ ContentResolver.loadThumbnail for MediaStore content URIs
        if (!localUri.isNullOrBlank() && localUri.startsWith("content://")) {
            loadThumbnailFallback(context, Uri.parse(localUri), key)?.let { return@withContext it }
        }

        // 3. Fall back to MediaStore albumart URI if valid and readable
        if (!existingArtworkUri.isNullOrBlank()) {
            if (existingArtworkUri.startsWith("http://") || existingArtworkUri.startsWith("https://")) {
                return@withContext existingArtworkUri
            }
            val readable = runCatching {
                context.contentResolver.openInputStream(Uri.parse(existingArtworkUri))?.use { it.read() >= 0 } ?: false
            }.getOrDefault(false)
            if (readable) {
                memoryCache[key] = existingArtworkUri
                return@withContext existingArtworkUri
            }
        }

        failedKeys.add(key)
        null
    }

    suspend fun resolveAndCacheArtworkForItem(
        context: Context,
        item: ChatAudioItem
    ): String? = withContext(Dispatchers.IO) {
        if (item.isVoiceNote) return@withContext null
        val cachedFile = ChatFileTransferManager.findExistingLocalOrCachedFile(
            context = context,
            fileUrl = item.sourceUrl,
            localUri = item.localUri,
            storagePath = item.storagePath,
            fileName = item.effectiveFileName
        )
        resolveAndCacheArtworkForUri(
            context = context,
            keySeed = item.stateKey,
            localUri = item.localUri.takeIf { it.isNotBlank() },
            localFile = cachedFile,
            existingArtworkUri = item.artworkUri
        )
    }

    private fun loadThumbnailFallback(context: Context, uri: Uri, key: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val bmp = context.contentResolver.loadThumbnail(uri, Size(MAX_ARTWORK_PX, MAX_ARTWORK_PX), null)
            saveBitmap(context, key, bmp)
        }.getOrNull()
    }

    private fun saveArtworkBytes(context: Context, key: String, bytes: ByteArray): String? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= MAX_ARTWORK_PX &&
                bounds.outHeight / (sample * 2) >= MAX_ARTWORK_PX
            ) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            saveBitmap(context, key, bmp)
        }.getOrNull()
    }

    private fun saveBitmap(context: Context, key: String, bitmap: Bitmap): String? {
        return runCatching {
            val file = artworkFile(context, key)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
                out.flush()
            }
            if (file.exists() && file.length() > 0L) {
                Uri.fromFile(file).toString().also {
                    memoryCache[key] = it
                    failedKeys.remove(key)
                }
            } else {
                null
            }
        }.getOrNull()
    }

    private fun artworkFile(context: Context, key: String): File {
        val dir = File(context.cacheDir, ARTWORK_DIR).apply { if (!exists()) mkdirs() }
        return File(dir, "$key.jpg")
    }

    private fun shaKey(input: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        return md.digest(input.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
    }
}
