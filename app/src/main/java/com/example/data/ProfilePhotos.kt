package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.example.ui.GroupMember
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Railway holds immutable JPEGs. Firestore contains only download URLs, never
 * local file names or transient grants from the Android photo picker.
 */
object ProfilePhotos {
    private const val TAG = "ProfilePhotos"
    private val reads = Semaphore(4)
    private val changes = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val validId = Regex("[a-zA-Z0-9_-]{1,128}")

    enum class Album(val folder: String) {
        AVATAR("avatars"), PUBLICATION("publications")
    }

    fun observeAlbum(uid: String, album: Album, limit: Long = 30): Flow<List<String>> =
        observe(uid, "albums/$uid/" + album.folder + "?limit=" + limit.coerceIn(1, 30))

    fun observeChat(chatId: String): Flow<String> = flow {
        observe(chatId, "chat/$chatId").collect { emit(it.firstOrNull().orEmpty()) }
    }

    // Refresh matching active screens immediately after an upload. Other devices
    // revalidate while visible. Never reuse a visitor's response across accounts.
    fun avatarVideos(owner: String): Flow<Map<String, String>> = flow {
        if (!validId.matches(owner)) return@flow
        val viewer = safeCurrentFirebaseUser()?.uid ?: return@flow
        while (safeCurrentFirebaseUser()?.uid == viewer) {
            val version = changes.value[owner]
            val videos = try {
                val data = reads.withPermit { RailwayPhotos.read(viewer, "albums/$owner/avatars").optJSONObject("videos") }
                data?.keys()?.asSequence()?.associateWith { data.getString(it) }
                    ?.filterValues { RailwayPhotos.accepts(it) }.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { emptyMap() }
            if (safeCurrentFirebaseUser()?.uid != viewer) return@flow
            if (changes.value[owner] == version) emit(videos)
            withTimeoutOrNull(120000L) { changes.first { it[owner] != version } }
        }
    }.distinctUntilChanged()

    private fun observe(key: String, path: String): Flow<List<String>> = flow {
        if (!validId.matches(key)) return@flow
        val viewer = safeCurrentFirebaseUser()?.uid ?: return@flow
        while (safeCurrentFirebaseUser()?.uid == viewer) {
            val version = changes.value[key]
            val urls = try {
                val list = reads.withPermit { RailwayPhotos.read(viewer, path).getJSONArray("urls") }
                List(list.length()) { list.getString(it) }.filter(::isStorageUrl)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Photo read failed: " + e.javaClass.simpleName)
                if (e is PhotoFailure && e.status in listOf(401, 403)) emptyList() else null
            }
            if (safeCurrentFirebaseUser()?.uid != viewer) return@flow
            if (urls != null && version == changes.value[key]) emit(urls)
            withTimeoutOrNull(if (urls == null) 15_000L else 120_000L) {
                changes.first { it[key] != version }
            }
        }
    }.distinctUntilChanged()

    private fun isStorageUrl(url: String): Boolean =
        (url.startsWith("https://firebasestorage.googleapis.com/v0/b/") && url.length <= 500) || RailwayPhotos.accepts(url)

    private fun checkOwner(uid: String) {
        val user = safeCurrentFirebaseUser()
        check(user != null && !user.isAnonymous && user.uid == uid && validId.matches(uid))
    }

    // Only the creator can register the chat and grant/revoke editing rights.
    // Merge keeps the existing photo intact across permission changes.
    suspend fun registerChat(chatId: String, uid: String) {
        checkOwner(uid)
        require(validId.matches(chatId))
        RailwayPhotos.update(uid, "chat/$chatId/editors", mapOf(
            "ownerId" to uid, "editors" to emptyList<String>(), "register" to true
        ))
    }

    suspend fun setEditors(chatId: String, uid: String, members: List<GroupMember>) {
        checkOwner(uid)
        val owner = members.single { it.role == "creator" }
        val editors = members.filter { it.role != "creator" && (it.role == "admin" || it.isAdmin) && it.canChangeChannelInfo }
            .map { it.userId }.distinct()
        require(validId.matches(chatId))
        RailwayPhotos.update(uid, "chat/$chatId/editors", mapOf(
            "ownerId" to owner.userId, "editors" to editors
        ))
    }

    // Respect a pre-existing restriction from an older, local-only app version.
    // Never override an audience that has already been set on another device.
    suspend fun requireSyncedPrivacy(context: Context, uid: String) {
        checkOwner(uid)
        val rule = com.example.ui.privacy.PrivacySettingsManager.savedPhotoRule(context, uid)
        if (rule.audience != com.example.ui.privacy.PrivacyAudience.EVERYONE || !rule.alwaysDisallow.isEmpty) {
            if (!RailwayPhotos.read(uid, "privacy/status").getBoolean("synced")) {
                throw UnsyncedPhotoPrivacy()
            }
        }
    }

    class UnsyncedPhotoPrivacy : IllegalStateException()

    suspend fun publish(
        context: Context,
        uid: String,
        sources: List<Uri>,
        album: Album = Album.AVATAR,
        chatId: String? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): List<String> = withContext(Dispatchers.IO) {
        require(sources.size in 1..10)
        require(chatId == null || (validId.matches(chatId) && sources.size == 1 && album == Album.AVATAR))
        checkOwner(uid)
        val videos = mutableMapOf<Int, String>()
        val images = sources.mapIndexed { index, source ->
            checkOwner(uid)
            onProgress(index + 1, sources.size)
            if (chatId == null && album == Album.AVATAR &&
                context.contentResolver.getType(source)?.startsWith("video/") == true) {
                val retriever = android.media.MediaMetadataRetriever()
                val cover = try {
                    retriever.setDataSource(context, source)
                    encodeJpeg(requireNotNull(retriever.getFrameAtTime(0)), 1)
                } finally { retriever.release() }
                videos[index] = RailwayPhotos.uploadUri(context, source, uid, "video/mp4")
                cover
            } else prepareJpeg(context, source)
        }
        val urls = RailwayPhotos.uploadJpegs(uid, album.folder, chatId, images, videos)
        urls.forEachIndexed { index, url ->
            // A local cache failure must not turn a committed publication into a retry.
            runCatching {
                val destination = cacheFile(context, url)
                val pending = File(destination.parentFile, destination.name + ".tmp")
                try {
                    pending.writeBytes(images[index])
                    check(pending.renameTo(destination))
                } finally {
                    pending.delete()
                }
            }.onFailure { Log.w(TAG, "Could not cache published photo") }
        }
        val key = chatId ?: uid
        changes.update { it + (key to ((it[key] ?: 0L) + 1L)) }
        urls
    }

    // An immutable URL changes the Coil cache key even for consecutive edits.
    internal fun cacheFile(context: Context, url: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        val key = android.util.Base64.encodeToString(digest, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
        return File(context.filesDir, "avatars/$key.jpg").also { it.parentFile?.mkdirs() }
    }

    fun model(context: Context, url: String): String {
        if (!isStorageUrl(url)) return url
        val file = cacheFile(context, url)
        return if (file.length() > 0) Uri.fromFile(file).toString() else url
    }

    internal fun prepareJpeg(context: Context, source: Uri): ByteArray {
        require(source.scheme == "content" || source.scheme == "file")
        fun open() = requireNotNull(context.contentResolver.openInputStream(source))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        val maxEdge = maxOf(bounds.outWidth, bounds.outHeight)
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxEdge / inSampleSize > 2048) inSampleSize *= 2
        }
        val orientation = runCatching {
            open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
        }.getOrDefault(1)
        val original = requireNotNull(open().use { BitmapFactory.decodeStream(it, null, options) })
        return encodeJpeg(original, orientation)
    }

    private fun encodeJpeg(original: Bitmap, orientation: Int): ByteArray {
        val transform = Matrix().apply {
            val scale = (1280f / maxOf(original.width, original.height)).coerceAtMost(1f)
            setScale(scale, scale)
            when (orientation) {
                2 -> postScale(-1f, 1f)
                3 -> postRotate(180f)
                4 -> postScale(1f, -1f)
                5 -> { postRotate(90f); postScale(-1f, 1f) }
                6 -> postRotate(90f)
                7 -> { postRotate(90f); postScale(1f, -1f) }
                8 -> postRotate(-90f)
            }
        }
        val resized = Bitmap.createBitmap(original, 0, 0, original.width, original.height, transform, true)
        if (resized !== original) original.recycle()
        return try {
            val bytes = ByteArrayOutputStream()
            check(resized.compress(Bitmap.CompressFormat.JPEG, 88, bytes))
            bytes.toByteArray()
        } finally {
            resized.recycle()
        }
    }
}
