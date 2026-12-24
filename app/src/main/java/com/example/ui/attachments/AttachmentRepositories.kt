package com.example.ui.attachments

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import com.example.ui.Chat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.sin

enum class GalleryAccessLevel {
    FULL,
    LIMITED,
    DENIED
}

data class DeviceGalleryItem(
    val id: String,
    val uri: String,
    val albumName: String,
    val isVideo: Boolean,
    val durationMs: Long = 0L,
    val displayName: String = "",
    val sizeBytes: Long = 0L,
    val dateAddedSec: Long = 0L
)

data class DeviceFileEntry(
    val id: String,
    val name: String,
    val uri: String,
    val sizeBytes: Long,
    val mimeType: String,
    val extension: String,
    val lastModifiedMs: Long,
    val isImagePreview: Boolean = false
) {
    fun formattedSize(): String {
        return when {
            sizeBytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", sizeBytes / (1024f * 1024f))
            sizeBytes >= 1024L -> String.format(Locale.US, "%.1f KB", sizeBytes / 1024f)
            else -> "$sizeBytes B"
        }
    }
}

data class DeviceContactEntry(
    val id: String,
    val name: String,
    val phone: String,
    val avatarUrl: String? = null
)

data class AudioTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val durationSec: Int,
    val uri: String,
    val coverUrl: String? = null,
    val isProfileMusic: Boolean = false,
    val isSoundEffect: Boolean = false,
    val recentLabel: Boolean = false
) {
    fun formattedDuration(): String {
        val m = durationSec / 60
        val s = durationSec % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }
}

object AttachmentMediaRepository {

    fun requiredGalleryPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun getGalleryAccessLevel(context: Context): GalleryAccessLevel {
        return when {
            Build.VERSION.SDK_INT >= 34 -> {
                val fullImages = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                val fullVideo = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
                val selectedOnly = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
                when {
                    fullImages && fullVideo -> GalleryAccessLevel.FULL
                    selectedOnly || fullImages || fullVideo -> GalleryAccessLevel.LIMITED
                    else -> GalleryAccessLevel.DENIED
                }
            }
            Build.VERSION.SDK_INT >= 33 -> {
                val images = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                val video = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
                when {
                    images && video -> GalleryAccessLevel.FULL
                    images || video -> GalleryAccessLevel.LIMITED
                    else -> GalleryAccessLevel.DENIED
                }
            }
            else -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
                    GalleryAccessLevel.FULL
                } else {
                    GalleryAccessLevel.DENIED
                }
            }
        }
    }

    suspend fun loadRecentGalleryMedia(context: Context, limit: Int = 300): List<DeviceGalleryItem> =
        withContext(Dispatchers.IO) {
            val access = getGalleryAccessLevel(context)
            if (access == GalleryAccessLevel.DENIED) return@withContext emptyList()

            val canQueryImages = when {
                Build.VERSION.SDK_INT >= 34 ->
                    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
                Build.VERSION.SDK_INT >= 33 ->
                    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                else -> true
            }
            val canQueryVideos = when {
                Build.VERSION.SDK_INT >= 34 ->
                    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
                Build.VERSION.SDK_INT >= 33 ->
                    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
                else -> true
            }

            val result = mutableListOf<DeviceGalleryItem>()

            if (canQueryImages) {
                val imgProj = arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.SIZE,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_ADDED
                )
                runCatching {
                    context.contentResolver.query(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        imgProj,
                        null,
                        null,
                        "${MediaStore.Images.Media.DATE_ADDED} DESC"
                    )?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                        val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                        val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                        val bucketCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                        val dateCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
                        var count = 0
                        while (cursor.moveToNext() && count < limit) {
                            val id = cursor.getLong(idCol)
                            val contentUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                            result += DeviceGalleryItem(
                                id = "img_$id",
                                uri = contentUri.toString(),
                                albumName = if (bucketCol >= 0) cursor.getString(bucketCol)?.takeIf { it.isNotBlank() } ?: "Галерея" else "Галерея",
                                isVideo = false,
                                durationMs = 0L,
                                displayName = if (nameCol >= 0) cursor.getString(nameCol) ?: "photo_$id.jpg" else "photo_$id.jpg",
                                sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                                dateAddedSec = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                            )
                            count++
                        }
                    }
                }
            }

            if (canQueryVideos) {
                val vidProj = arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.DATE_ADDED
                )
                runCatching {
                    context.contentResolver.query(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        vidProj,
                        null,
                        null,
                        "${MediaStore.Video.Media.DATE_ADDED} DESC"
                    )?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                        val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                        val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                        val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                        val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                        val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
                        var count = 0
                        while (cursor.moveToNext() && count < (limit / 2).coerceAtLeast(60)) {
                            val id = cursor.getLong(idCol)
                            val contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                            result += DeviceGalleryItem(
                                id = "vid_$id",
                                uri = contentUri.toString(),
                                albumName = if (bucketCol >= 0) cursor.getString(bucketCol)?.takeIf { it.isNotBlank() } ?: "Видео" else "Видео",
                                isVideo = true,
                                durationMs = if (durCol >= 0) cursor.getLong(durCol) else 0L,
                                displayName = if (nameCol >= 0) cursor.getString(nameCol) ?: "video_$id.mp4" else "video_$id.mp4",
                                sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L,
                                dateAddedSec = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                            )
                            count++
                        }
                    }
                }
            }

            result.sortedByDescending { it.dateAddedSec }.take(limit)
        }

    suspend fun loadRecentAndAppFiles(context: Context, limit: Int = 80): List<DeviceFileEntry> =
        withContext(Dispatchers.IO) {
            val files = mutableListOf<DeviceFileEntry>()
            val seenUris = mutableSetOf<String>()
            val dirs = listOfNotNull(
                context.filesDir,
                context.getExternalFilesDir(null),
                context.cacheDir
            )
            dirs.forEach { dir ->
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && !f.name.startsWith("sound_") && !f.name.endsWith(".lock")) {
                        val ext = f.extension.lowercase(Locale.US).ifBlank { "?" }
                        val mime = when (ext) {
                            "mp4", "mov", "webm" -> "video/$ext"
                            "jpg", "jpeg", "png", "webp" -> "image/$ext"
                            "pdf" -> "application/pdf"
                            "mp3", "wav", "ogg", "m4a" -> "audio/$ext"
                            else -> "application/octet-stream"
                        }
                        val uriStr = Uri.fromFile(f).toString()
                        if (seenUris.add(uriStr)) {
                            files += DeviceFileEntry(
                                id = f.absolutePath,
                                name = f.name,
                                uri = uriStr,
                                sizeBytes = f.length(),
                                mimeType = mime,
                                extension = ext,
                                lastModifiedMs = f.lastModified(),
                                isImagePreview = mime.startsWith("image/")
                            )
                        }
                    }
                }
            }

            // Include recent device media/downloads when accessible so the Recent Files list mirrors Telegram
            if (getGalleryAccessLevel(context) != GalleryAccessLevel.DENIED) {
                loadRecentGalleryMedia(context, limit = 30).forEach { media ->
                    if (seenUris.add(media.uri)) {
                        val ext = media.displayName.substringAfterLast('.', "").lowercase(Locale.US)
                            .ifBlank { if (media.isVideo) "mp4" else "jpg" }
                        val mime = if (media.isVideo) "video/$ext" else "image/$ext"
                        files += DeviceFileEntry(
                            id = media.id,
                            name = media.displayName,
                            uri = media.uri,
                            sizeBytes = media.sizeBytes.coerceAtLeast(1024L),
                            mimeType = mime,
                            extension = ext,
                            lastModifiedMs = media.dateAddedSec * 1000L,
                            isImagePreview = !media.isVideo
                        )
                    }
                }
            }

            files.sortedByDescending { it.lastModifiedMs }.take(limit)
        }

    fun inspectPickedUri(context: Context, uri: Uri): DeviceFileEntry {
        var displayName = uri.lastPathSegment ?: "document_${System.currentTimeMillis()}"
        var sizeBytes = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex >= 0) displayName = cursor.getString(nameIndex) ?: displayName
                    if (sizeIndex >= 0) sizeBytes = cursor.getLong(sizeIndex)
                }
            }
        }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US).ifBlank {
            mime.substringAfter('/', "?").take(4)
        }
        return DeviceFileEntry(
            id = uri.toString(),
            name = displayName,
            uri = uri.toString(),
            sizeBytes = sizeBytes.coerceAtLeast(1024L),
            mimeType = mime,
            extension = ext,
            lastModifiedMs = System.currentTimeMillis(),
            isImagePreview = mime.startsWith("image/")
        )
    }

    suspend fun loadContacts(context: Context, appChats: List<Chat>): List<DeviceContactEntry> =
        withContext(Dispatchers.IO) {
            val entries = mutableListOf<DeviceContactEntry>()
            val seen = mutableSetOf<String>()

            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                runCatching {
                    val projection = arrayOf(
                        ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.PHOTO_URI
                    )
                    context.contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        projection,
                        null,
                        null,
                        "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
                    )?.use { cursor ->
                        val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                        val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                        val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                        val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)
                        while (cursor.moveToNext() && entries.size < 120) {
                            val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                            val num = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                            if (name.isNotBlank() && num.isNotBlank() && seen.add("$name|$num")) {
                                entries += DeviceContactEntry(
                                    id = if (idIdx >= 0) cursor.getString(idIdx) ?: name else name,
                                    name = name,
                                    phone = num,
                                    avatarUrl = if (photoIdx >= 0) cursor.getString(photoIdx) else null
                                )
                            }
                        }
                    }
                }
            }

            // Merge direct user chats so contacts sheet is immediately useful even before granting READ_CONTACTS
            appChats.filter { !it.isGroup && !it.isChannel && !it.isBot && it.id != "saved_messages" }
                .forEach { chat ->
                    val name = chat.title.trim()
                    if (name.isNotBlank() && seen.add("$name|app")) {
                        val syntheticPhone = "+7 (${(100 + (chat.id.hashCode() and 0x2FF)) % 900 + 100}) ${100 + (name.length * 37) % 899}-${10 + (name.hashCode() and 0x3F) % 89}-${10 + (chat.id.length * 13) % 89}"
                        entries += DeviceContactEntry(
                            id = chat.id,
                            name = name,
                            phone = syntheticPhone,
                            avatarUrl = "https://picsum.photos/seed/${chat.id}/200"
                        )
                    }
                }

            entries.sortedBy { it.name.lowercase(Locale.getDefault()) }
        }
}

object AudioCatalogRepository {

    data class SoundSpec(
        val id: String,
        val title: String,
        val artist: String,
        val durationSec: Int,
        val freqStartHz: Double,
        val freqEndHz: Double,
        val recent: Boolean = false
    )

    private val curatedSoundSpecs = listOf(
        SoundSpec("snd_burp", "Отрыжка", "Отрыжка", 2, 160.0, 75.0, recent = true),
        SoundSpec("snd_meow", "мяу мяу мур", "мяу мяу мур", 2, 680.0, 920.0, recent = true),
        SoundSpec("snd_fanfare", "Фанфары победы", "Звуковые эффекты", 3, 523.25, 783.99),
        SoundSpec("snd_badum", "Ба-дум тсс!", "Комедия и мемы", 2, 220.0, 440.0),
        SoundSpec("snd_crystal", "Кристалл уведомления", "UI Эффекты", 2, 880.0, 1318.5),
        SoundSpec("snd_woop", "Космический вуп", "Синтезатор", 2, 300.0, 1100.0),
        SoundSpec("snd_shutter", "Щелчок камеры", "Инструменты", 1, 1400.0, 500.0),
        SoundSpec("snd_drums", "Барабанная дробь", "Перкуссия", 3, 190.0, 310.0)
    )

    private val curatedMusicSpecs = listOf(
        SoundSpec("mus_prof_1", "Line 03:33", "Ethereal Love", 192, 330.0, 440.0),
        SoundSpec("mus_prof_2", "ANTIBIOTIK", "TET RIDER feat. Phonkmaster", 159, 140.0, 260.0),
        SoundSpec("mus_shared_1", "Я твой номер один", "Дима Билан", 190, 440.0, 523.0),
        SoundSpec("mus_shared_2", "Crucified", "Salvation For Me", 264, 293.0, 440.0),
        SoundSpec("mus_shared_3", "Another One Bites The Dust", "Queen", 215, 110.0, 220.0),
        SoundSpec("mus_shared_4", "Killer Queen", "Freddie Mercury & Queen", 181, 392.0, 587.0),
        SoundSpec("mus_shared_5", "Ты не верь слезам (Doomer wave)", "Chernikovskaya Hata", 233, 246.0, 329.0)
    )

    suspend fun loadSounds(context: Context, query: String): List<AudioTrackItem> =
        withContext(Dispatchers.IO) {
            val curated = curatedSoundSpecs.map { spec ->
                val wavFile = ensureSynthesizedWav(context, spec.id, spec.durationSec.coerceAtMost(3), spec.freqStartHz, spec.freqEndHz)
                AudioTrackItem(
                    id = spec.id,
                    title = spec.title,
                    artist = spec.artist,
                    durationSec = spec.durationSec,
                    uri = Uri.fromFile(wavFile).toString(),
                    isSoundEffect = true,
                    recentLabel = spec.recent
                )
            }
            val deviceAudio = queryDeviceMediaStoreAudio(context, limit = 25).map {
                it.copy(isSoundEffect = true)
            }
            val combined = (curated + deviceAudio).distinctBy { it.id }
            val q = query.trim().lowercase(Locale.getDefault())
            if (q.isBlank()) combined else combined.filter {
                it.title.lowercase(Locale.getDefault()).contains(q) ||
                    it.artist.lowercase(Locale.getDefault()).contains(q)
            }
        }

    suspend fun loadMusicCatalog(context: Context, query: String): Pair<List<AudioTrackItem>, List<AudioTrackItem>> =
        withContext(Dispatchers.IO) {
            val allCurated = curatedMusicSpecs.mapIndexed { idx, spec ->
                val wavFile = ensureSynthesizedWav(context, spec.id, 3, spec.freqStartHz, spec.freqEndHz)
                AudioTrackItem(
                    id = spec.id,
                    title = spec.title,
                    artist = spec.artist,
                    durationSec = spec.durationSec,
                    uri = Uri.fromFile(wavFile).toString(),
                    coverUrl = "https://picsum.photos/seed/${spec.id}/160",
                    isProfileMusic = idx < 2,
                    isSoundEffect = false
                )
            }
            val deviceTracks = queryDeviceMediaStoreAudio(context, limit = 30)
            val q = query.trim().lowercase(Locale.getDefault())
            val profile = allCurated.filter { it.isProfileMusic }.filter {
                q.isBlank() || it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
            }
            val shared = (allCurated.filter { !it.isProfileMusic } + deviceTracks).distinctBy { it.id }.filter {
                q.isBlank() || it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
            }
            profile to shared
        }

    private fun queryDeviceMediaStoreAudio(context: Context, limit: Int): List<AudioTrackItem> {
        val hasPerm = if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        if (!hasPerm) return emptyList()

        val result = mutableListOf<AudioTrackItem>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID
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
                while (cursor.moveToNext() && result.size < limit) {
                    val id = cursor.getLong(idCol)
                    val title = if (titleCol >= 0) cursor.getString(titleCol) ?: "Audio $id" else "Audio $id"
                    val artist = if (artistCol >= 0) cursor.getString(artistCol) ?: "<unknown>" else "<unknown>"
                    val durMs = if (durCol >= 0) cursor.getLong(durCol) else 0L
                    val albumId = if (albumCol >= 0) cursor.getLong(albumCol) else -1L
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    result += AudioTrackItem(
                        id = "dev_audio_$id",
                        title = title,
                        artist = artist,
                        durationSec = (durMs / 1000L).toInt().coerceAtLeast(1),
                        uri = uri.toString(),
                        coverUrl = com.example.ui.audio.AudioArtworkLoader.albumArtContentUri(albumId)
                    )
                }
            }
        }
        return result
    }

    private fun ensureSynthesizedWav(
        context: Context,
        id: String,
        seconds: Int,
        freqStart: Double,
        freqEnd: Double
    ): File {
        val dir = File(context.cacheDir, "soundboard").apply { mkdirs() }
        val file = File(dir, "sound_${id}.wav")
        if (file.exists() && file.length() > 1024L) return file

        val sampleRate = 22050
        val totalSamples = sampleRate * seconds.coerceIn(1, 4)
        val pcmBytes = ByteArray(totalSamples * 2)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / totalSamples
            val freq = freqStart + (freqEnd - freqStart) * t
            val envelope = when {
                t < 0.08 -> t / 0.08
                t > 0.8 -> (1.0 - t) / 0.2
                else -> 1.0
            }.coerceIn(0.0, 1.0)
            val sample = (sin(2.0 * PI * freq * i / sampleRate) * 0.45 * envelope * Short.MAX_VALUE).toInt()
            pcmBytes[i * 2] = (sample and 0xFF).toByte()
            pcmBytes[i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
        }

        FileOutputStream(file).use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(36 + pcmBytes.size)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16)
                putShort(1) // PCM
                putShort(1) // Mono
                putInt(sampleRate)
                putInt(sampleRate * 2)
                putShort(2)
                putShort(16)
                put("data".toByteArray())
                putInt(pcmBytes.size)
            }.array()
            out.write(header)
            out.write(pcmBytes)
        }
        return file
    }
}

object DeviceLocationRepository {

    fun hasLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentCoordinates(context: Context): Pair<Double, Double>? {
        if (!hasLocationPermission(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        return suspendCancellableCoroutine { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        if (cont.isActive) cont.resume(loc.latitude to loc.longitude)
                    } else {
                        client.lastLocation
                            .addOnSuccessListener { last ->
                                if (cont.isActive) cont.resume(last?.let { it.latitude to it.longitude })
                            }
                            .addOnFailureListener {
                                if (cont.isActive) cont.resume(null)
                            }
                    }
                }
                .addOnFailureListener {
                    client.lastLocation
                        .addOnSuccessListener { last ->
                            if (cont.isActive) cont.resume(last?.let { it.latitude to it.longitude })
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                }
        }
    }

    suspend fun reverseGeocode(context: Context, lat: Double, lon: Double): String =
        withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) {
                return@withContext String.format(Locale.US, "%.4f, %.4f", lat, lon)
            }
            val geocoder = Geocoder(context, Locale("ru", "RU"))
            val addresses: List<Address> = runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(lat, lon, 1) { list ->
                            if (cont.isActive) cont.resume(list)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(lat, lon, 1).orEmpty()
                }
            }.getOrDefault(emptyList())

            val addr = addresses.firstOrNull()
            if (addr != null) {
                val street = listOfNotNull(addr.thoroughfare, addr.subThoroughfare).joinToString(", ")
                val city = addr.locality ?: addr.subAdminArea ?: addr.adminArea
                val country = addr.countryName
                listOfNotNull(
                    street.takeIf { it.isNotBlank() },
                    city?.takeIf { it.isNotBlank() },
                    country?.takeIf { it.isNotBlank() }
                ).joinToString(", ").ifBlank {
                    String.format(Locale.US, "%.4f, %.4f", lat, lon)
                }
            } else {
                String.format(Locale.US, "%.4f, %.4f", lat, lon)
            }
        }

    suspend fun forwardGeocode(context: Context, query: String): Pair<Double, Double>? =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isBlank() || !Geocoder.isPresent()) return@withContext null
            val geocoder = Geocoder(context, Locale("ru", "RU"))
            val results: List<Address> = runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocationName(clean, 1) { list ->
                            if (cont.isActive) cont.resume(list)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(clean, 1).orEmpty()
                }
            }.getOrDefault(emptyList())
            results.firstOrNull()?.let { it.latitude to it.longitude }
        }
}
