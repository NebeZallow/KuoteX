package com.example.ui.contacts

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.example.data.ProfilePhotos
import com.example.ui.LocalActiveAccount
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// These local overrides never enter the public avatar album or contact records.
private val photoRevision = MutableStateFlow(0L)
private val photoLock = Mutex()

private fun photoFolder(context: Context, owner: String, peerId: String): File {
    require(owner.isNotBlank() && peerId.isNotBlank() && owner != peerId)
    val input = "${owner.length}:$owner:$peerId".toByteArray()
    val digest = MessageDigest.getInstance("SHA-256").digest(input)
    val name = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    return File(context.noBackupFilesDir, "contact_photos/$name")
}

@Composable
internal fun rememberContactPhoto(peerId: String): String? =
    rememberContactPhoto(LocalActiveAccount.current?.id, peerId)

@Composable
internal fun rememberContactPhoto(owner: String?, peerId: String): String? {
    if (owner.isNullOrBlank() || peerId.isBlank() || peerId == owner) return null
    val context = LocalContext.current.applicationContext
    return key(owner, peerId) {
        produceState<String?>(null) {
            photoRevision.collect {
                value = withContext(Dispatchers.IO) {
                    photoLock.withLock {
                        val folder = photoFolder(context, owner, peerId)
                        val photo = folder.listFiles()?.filter { it.extension == "jpg" }?.maxByOrNull { it.lastModified() }
                        photo?.let { Uri.fromFile(it).toString() }
                    }
                }
            }
        }.value
    }
}

internal suspend fun prepareContactPhoto(context: Context, uri: Uri): ByteArray? =
    withContext(Dispatchers.IO) {
        try {
            require(uri.scheme == "content")
            // Downsample, normalize EXIF orientation, remove metadata and cap the JPEG at 1280 px.
            ProfilePhotos.prepareJpeg(context, uri).takeIf { it.size in 1..(3 * 1024 * 1024) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

internal suspend fun deleteContactPhoto(context: Context, owner: String, peerId: String): Boolean =
    replaceContactPhoto(context, owner, peerId, null)

internal suspend fun replaceContactPhoto(context: Context, owner: String, peerId: String, jpeg: ByteArray?): Boolean =
    withContext(Dispatchers.IO) {
        photoLock.withLock {
            val folder = photoFolder(context, owner, peerId)
            try {
                if (jpeg == null && !folder.exists()) return@withLock true
                if (!folder.isDirectory && !folder.mkdirs()) return@withLock false
                val oldFiles = folder.listFiles() ?: return@withLock false
                if (jpeg != null) {
                    // Unique paths invalidate Coil's memory cache. Only publish a fully written file.
                    val name = UUID.randomUUID().toString()
                    val temp = File(folder, "$name.tmp")
                    try {
                        temp.writeBytes(jpeg)
                        if (!temp.renameTo(File(folder, "$name.jpg"))) return@withLock false
                    } finally {
                        temp.delete()
                    }
                }
                val removed = oldFiles.map { it.delete() }.all { it }
                if (jpeg == null) folder.delete()
                photoRevision.update { it + 1 }
                removed
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }
