package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.example.ui.GroupMember
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * Storage holds immutable JPEGs. Firestore contains only download URLs, never
 * local file names or transient grants from the Android photo picker.
 */
object ProfilePhotos {
    private const val TAG = "ProfilePhotos"
    private const val CHAT_PHOTOS = "chat_photos"
    private val validId = Regex("[a-zA-Z0-9_-]{1,128}")

    enum class Album(val folder: String) {
        AVATAR("avatars"), PUBLICATION("publications")
    }

    fun observeAlbum(uid: String, album: Album, limit: Long = 30): Flow<List<String>> = callbackFlow<List<String>> {
        val db = FirestoreClientProvider.getFirestoreOrNull()
        if (db == null || !validId.matches(uid)) {
            close()
            return@callbackFlow
        }
        val owner = safeCurrentFirebaseUser()?.uid == uid
        // Firestore uses the document ID as a descending tiebreaker for a batch.
        val registration = db.collection("users").document(uid).collection(album.folder)
            .orderBy("createdAt", Query.Direction.DESCENDING).limit(limit)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Album listener: ${error.code}")
                    if (error.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        trySend(emptyList())
                    }
                    close()
                } else if (snapshot != null && !snapshot.metadata.hasPendingWrites()) {
                    val urls = snapshot.documents.mapNotNull { it.getString("url")?.takeIf(::isStorageUrl) }
                    // Firestore's local cache is shared across logins. Only the owner
                    // can restore private account photos before the server checks access.
                    if (!snapshot.metadata.isFromCache || (owner && urls.isNotEmpty())) trySend(urls)
                }
            }
        awaitClose { registration.remove() }
    }.distinctUntilChanged()

    fun observeChat(chatId: String): Flow<String> = callbackFlow<String> {
        val db = FirestoreClientProvider.getFirestoreOrNull()
        if (db == null || !validId.matches(chatId)) {
            close()
            return@callbackFlow
        }
        val registration = db.collection(CHAT_PHOTOS).document(chatId)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Chat photo listener: ${error.code}")
                    if (error.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        trySend("")
                    }
                    close()
                } else if (snapshot != null && !snapshot.metadata.hasPendingWrites()) {
                    snapshot.getString("url")?.takeIf(::isStorageUrl)?.let { trySend(it) }
                }
            }
        awaitClose { registration.remove() }
    }.distinctUntilChanged()

    private fun isStorageUrl(url: String): Boolean =
        url.startsWith("https://firebasestorage.googleapis.com/v0/b/") && url.length <= 500

    private fun checkOwner(uid: String) {
        val user = safeCurrentFirebaseUser()
        check(user != null && !user.isAnonymous && user.uid == uid && validId.matches(uid))
    }

    // Only the creator can register the chat and grant/revoke editing rights.
    // Merge keeps the existing photo intact across permission changes.
    fun registerChat(chatId: String, uid: String) {
        checkOwner(uid)
        FirestoreClientProvider.getFirestore().collection(CHAT_PHOTOS).document(chatId)
            .set(mapOf("ownerId" to uid, "editors" to emptyList<String>()), SetOptions.merge())
            .addOnFailureListener { Log.w(TAG, "Photo registration: ${it.javaClass.simpleName}") }
    }

    suspend fun setEditors(chatId: String, uid: String, members: List<GroupMember>) {
        checkOwner(uid)
        val owner = members.single { it.role == "creator" }
        val editors = members.filter { it.role != "creator" && (it.role == "admin" || it.isAdmin) && it.canChangeChannelInfo }
            .map { it.userId }.distinct()
        FirestoreClientProvider.getFirestore().collection(CHAT_PHOTOS).document(chatId)
            .set(mapOf("ownerId" to owner.userId, "editors" to editors), SetOptions.merge()).await()
    }

    // Respect a pre-existing restriction from an older, local-only app version.
    // Never override an audience that has already been set on another device.
    suspend fun requireSyncedPrivacy(context: Context, uid: String) {
        checkOwner(uid)
        val rule = com.example.ui.privacy.PrivacySettingsManager.savedPhotoRule(context, uid)
        if (rule.audience != com.example.ui.privacy.PrivacyAudience.EVERYONE || !rule.alwaysDisallow.isEmpty) {
            val audience = FirestoreClientProvider.getFirestore().document("users/$uid/audiences/profile_photos")
            if (!audience.get(com.google.firebase.firestore.Source.SERVER).await().exists()) {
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
        val db = FirestoreClientProvider.getFirestore(context)
        val storage = FirebaseStorage.getInstance()
        val batch = db.batch()
        val files = mutableListOf<com.google.firebase.storage.StorageReference>()
        val urls = mutableListOf<String>()
        try {
            sources.forEachIndexed { index, source ->
                checkOwner(uid)
                onProgress(index + 1, sources.size)
                val jpeg = prepareJpeg(context, source)
                val id = "${9 - index}_${UUID.randomUUID()}"
                val ref = storage.reference.child("users/$uid/${album.folder}/$id.jpg")
                val metadata = StorageMetadata.Builder().setContentType("image/jpeg").build()
                ref.putBytes(jpeg, metadata).await()
                files.add(ref)
                val url = ref.downloadUrl.await().toString()
                require(isStorageUrl(url))
                urls.add(url)
                cacheFile(context, url).writeBytes(jpeg)
                if (chatId == null) {
                    val doc = db.collection("users").document(uid).collection(album.folder).document(id)
                    batch.set(doc, mapOf("url" to url, "createdAt" to FieldValue.serverTimestamp()))
                } else {
                    batch.update(db.collection(CHAT_PHOTOS).document(chatId), "url", url)
                }
            }
            checkOwner(uid)
            batch.commit().await()
            urls
        } catch (cancelled: CancellationException) {
            // A queued Firestore commit may still complete after the screen closes.
            throw cancelled
        } catch (error: Exception) {
            files.forEach { it.delete() }
            urls.forEach { cacheFile(context, it).delete() }
            throw error
        }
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
