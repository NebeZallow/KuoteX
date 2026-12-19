package com.example.data.story

import com.example.data.FirestoreClientProvider
import com.example.data.safeCurrentFirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Date

/** A cloud story record. Media is referenced by an HTTPS URL and is never copied into Room. */
data class StoryRecord(
    val id: String,
    val owner: String,
    val publisherId: String = "",
    val ownerType: String,
    val ownerName: String,
    val ownerAvatar: String,
    val mediaUrl: String,
    val mediaType: String,
    val caption: String,
    val privacy: String,
    val durationHours: Int,
    val expiresAt: Long,
    val archiveAt: Long,
    val createdAt: Long,
    val editedAt: Long,
    val allowScreenshots: Boolean,
    val reactionsCount: Long,
    val reactionEmoji: String?,
    val viewersCount: Long,
    val audienceUserIds: List<String> = emptyList(),
    val stickers: List<String> = emptyList(),
    val musicUrl: String? = null,
    val oneView: Boolean = false,
    val isViewed: Boolean = false,
    val viewerReaction: String? = null
)

object StoryPrivacy {
    const val EVERYONE = "everyone"
    const val CONTACTS = "contacts"
    const val CLOSE_FRIENDS = "close_friends"
    const val SELECTED = "selected"
}

object StoryMediaType {
    const val TEXT = "text"
    const val PHOTO = "photo"
    const val VIDEO = "video"
}

/** Firestore transport for Telegram-like profile and channel stories. */
class StoryRepository {
    private val database
        get() = checkNotNull(FirestoreClientProvider.getFirestoreOrNull()) {
            "Firestore is unavailable"
        }
    private val stories get() = database.collection(COLLECTION)

    fun observeFeed(uid: String, contactIds: Set<String> = emptySet()): Flow<List<StoryRecord>> = callbackFlow {
        if (uid.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val values = linkedMapOf<String, StoryRecord>()
        val registrations = mutableListOf<ListenerRegistration>()

        fun emit() {
            val now = System.currentTimeMillis()
            val result = values.values
                .filter { story ->
                    story.expiresAt > now && !story.isArchived(now) &&
                        (story.privacy == StoryPrivacy.EVERYONE ||
                            story.owner == uid ||
                            (story.privacy == StoryPrivacy.CONTACTS &&
                                (story.owner in contactIds || uid in story.audienceUserIds)))
                }
                .sortedBy { it.createdAt }
            trySend(result)
        }

        fun attach(query: Query) {
            registrations += query.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                snapshot?.documents?.forEach { document ->
                    document.toStoryRecord()?.let { values[it.id] = it.withViewed(uid) }
                }
                emit()
            }
        }

        try {
            attach(
                stories.whereEqualTo("privacy", StoryPrivacy.EVERYONE)
                    .whereGreaterThan("expiresAt", Timestamp.now())
                    .orderBy("expiresAt", Query.Direction.ASCENDING)
                    .limit(MAX_FEED)
            )
            // The owner must always be able to see their own active story, including a
            // contacts-only story. Rules enforce access to this owner query.
            attach(
                stories.whereEqualTo("owner", uid)
                    .whereEqualTo("ownerType", "profile")
                    .limit(MAX_OWNER)
            )
            if (contactIds.isNotEmpty()) {
                attach(
                    stories.whereArrayContains("audienceUserIds", uid)
                        .whereEqualTo("privacy", StoryPrivacy.CONTACTS)
                        .whereGreaterThan("expiresAt", Timestamp.now())
                        .limit(MAX_FEED)
                )
            }
        } catch (error: Throwable) {
            close(error)
        }
        awaitClose { registrations.forEach { it.remove() } }
    }.conflate().catch { error ->
        if (error is CancellationException) throw error
        emit(emptyList())
    }.flowOn(Dispatchers.IO)

    fun observeOwner(owner: String, includeArchived: Boolean = true): Flow<List<StoryRecord>> = callbackFlow {
        if (owner.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = stories.whereEqualTo("owner", owner)
            .whereEqualTo("ownerType", "profile")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(MAX_ARCHIVE)
            .addSnapshotListener { snapshot, error ->
                if (error != null) close(error)
                else {
                    val now = System.currentTimeMillis()
                    val records = snapshot?.documents.orEmpty().mapNotNull { it.toStoryRecord() }
                        .filter { includeArchived || (it.expiresAt > now && !it.isArchived(now)) }
                    trySend(records)
                }
            }
        awaitClose { registration.remove() }
    }.conflate().catch { error ->
        if (error is CancellationException) throw error
        emit(emptyList())
    }.flowOn(Dispatchers.IO)

    suspend fun publish(
        owner: String,
        ownerType: String,
        ownerName: String,
        ownerAvatar: String,
        mediaUrl: String = "",
        mediaType: String = StoryMediaType.TEXT,
        caption: String = "",
        privacy: String = StoryPrivacy.EVERYONE,
        durationHours: Int = 24,
        allowScreenshots: Boolean = true,
        audienceUserIds: List<String> = emptyList(),
        stickers: List<String> = emptyList(),
        musicUrl: String? = null,
        oneView: Boolean = false,
        actorId: String = currentUid()
    ): StoryRecord = withContext(Dispatchers.IO) {
        validateActor(actorId)
        validateOwner(owner, ownerType, actorId)
        validatePayload(ownerName, ownerAvatar, mediaUrl, mediaType, caption, privacy, durationHours)
        val now = System.currentTimeMillis()
        val expiresAt = now + durationHours * HOUR_MS
        val document = stories.document()
        val fields = mapOf(
            "id" to document.id,
            "owner" to owner,
            // Publisher identity lets channel admins publish on behalf of the
            // channel while the document remains owned by the channel.
            "publisherId" to actorId,
            "ownerType" to ownerType,
            "ownerName" to ownerName.trim(),
            "ownerAvatar" to ownerAvatar.trim(),
            "mediaUrl" to mediaUrl.trim(),
            "mediaType" to mediaType,
            "caption" to caption.trim(),
            "privacy" to privacy,
            "audienceUserIds" to audienceUserIds.distinct().take(500),
            "stickers" to stickers.take(16),
            "musicUrl" to musicUrl.orEmpty(),
            "oneView" to oneView,
            "durationHours" to durationHours,
            "expiresAt" to Timestamp(Date(expiresAt)),
            "archiveAt" to Timestamp(Date(expiresAt)),
            "createdAt" to FieldValue.serverTimestamp(),
            "editedAt" to FieldValue.serverTimestamp(),
            "allowScreenshots" to allowScreenshots,
            "reactionsCount" to 0L,
            "reactionEmoji" to "",
            "viewersCount" to 0L
        )
        document.set(fields).await()
        StoryRecord(
            id = document.id, owner = owner, publisherId = actorId, ownerType = ownerType,
            ownerName = ownerName.trim(), ownerAvatar = ownerAvatar.trim(),
            mediaUrl = mediaUrl.trim(), mediaType = mediaType, caption = caption.trim(),
            privacy = privacy, durationHours = durationHours, expiresAt = expiresAt,
            archiveAt = expiresAt, createdAt = now, editedAt = now,
            allowScreenshots = allowScreenshots, reactionsCount = 0, reactionEmoji = null,
            viewersCount = 0,
            audienceUserIds = audienceUserIds.distinct().take(500), stickers = stickers.take(16),
            musicUrl = musicUrl, oneView = oneView
        )
    }

    suspend fun edit(
        storyId: String,
        caption: String,
        privacy: String? = null,
        allowScreenshots: Boolean? = null,
        actorId: String = currentUid()
    ): Unit = withContext(Dispatchers.IO) {
        validateActor(actorId)
        require(storyId.isNotBlank() && caption.length <= MAX_CAPTION)
        require(privacy == null || privacy in VALID_PRIVACY)
        val document = stories.document(storyId)
        val current = document.get().await()
        require(current.exists() && (current.getString("owner") == actorId || current.getString("publisherId") == actorId))
        val updates = mutableMapOf<String, Any>(
            "caption" to caption.trim(), "editedAt" to FieldValue.serverTimestamp()
        )
        privacy?.let { updates["privacy"] = it }
        allowScreenshots?.let { updates["allowScreenshots"] = it }
        document.update(updates).await()
        Unit
    }

    suspend fun archive(storyId: String, actorId: String = currentUid()): Unit = withContext(Dispatchers.IO) {
        validateActor(actorId)
        val document = stories.document(storyId)
        val current = document.get().await()
        require(current.exists() && (current.getString("owner") == actorId || current.getString("publisherId") == actorId))
        val now = Timestamp.now()
        document.update(
            mapOf("expiresAt" to now, "archiveAt" to now, "editedAt" to FieldValue.serverTimestamp())
        ).await()
        Unit
    }

    suspend fun delete(storyId: String, actorId: String = currentUid()): Unit = withContext(Dispatchers.IO) {
        validateActor(actorId)
        val document = stories.document(storyId)
        val current = document.get().await()
        require(current.exists() && (current.getString("owner") == actorId || current.getString("publisherId") == actorId))
        document.delete().await()
        Unit
    }

    suspend fun markViewed(storyId: String, uid: String = currentUid(), displayName: String = ""): Unit =
        withContext(Dispatchers.IO) {
            validateActor(uid)
            val story = stories.document(storyId)
            val viewer = story.collection("viewers").document(uid)
            database.runTransaction { transaction ->
                val existing = transaction.get(viewer)
                if (!existing.exists()) {
                    transaction.set(viewer, mapOf(
                        "uid" to uid, "name" to displayName.trim().take(MAX_NAME),
                        "viewAt" to FieldValue.serverTimestamp(), "reaction" to ""
                    ))
                    transaction.update(story, "viewersCount", FieldValue.increment(1L))
                }
                Unit
            }.await()
            Unit
        }

    suspend fun react(storyId: String, emoji: String?, uid: String = currentUid()): Unit = withContext(Dispatchers.IO) {
        validateActor(uid)
        val normalized = emoji?.trim()?.takeIf { it.isNotEmpty() }?.also { require(it.length <= 32) }
        val story = stories.document(storyId)
        val reaction = story.collection("reactions").document(uid)
        database.runTransaction { transaction ->
            val current = transaction.get(reaction)
            val oldEmoji = current.getString("emoji")
            when {
                normalized == null && current.exists() -> {
                    transaction.delete(reaction)
                    transaction.update(story, "reactionsCount", FieldValue.increment(-1L), "reactionEmoji", "")
                }
                normalized != null && !current.exists() -> {
                    transaction.set(reaction, mapOf("uid" to uid, "emoji" to normalized, "updatedAt" to FieldValue.serverTimestamp()))
                    transaction.update(story, "reactionsCount", FieldValue.increment(1L), "reactionEmoji", normalized)
                }
                normalized != null && normalized != oldEmoji -> {
                    transaction.update(reaction, "emoji", normalized, "updatedAt", FieldValue.serverTimestamp())
                    transaction.update(story, "reactionEmoji", normalized, "editedAt", FieldValue.serverTimestamp())
                }
            }
            Unit
        }.await()
        Unit
    }

    private fun currentUid(): String = safeCurrentFirebaseUser()?.uid?.takeIf { it.isNotBlank() }
        ?: error("Войдите в аккаунт KuoteX")

    private fun validateActor(actor: String) {
        require(actor.isNotBlank() && safeCurrentFirebaseUser()?.uid == actor) { "Аккаунт изменился" }
    }

    private fun validateOwner(owner: String, ownerType: String, actor: String) {
        require(owner.isNotBlank() && ownerType in VALID_OWNER_TYPES)
        if (ownerType == "profile") require(owner == actor)
    }

    private fun validatePayload(
        ownerName: String,
        ownerAvatar: String,
        mediaUrl: String,
        mediaType: String,
        caption: String,
        privacy: String,
        durationHours: Int
    ) {
        require(ownerName.trim().length in 1..MAX_NAME && ownerAvatar.length <= MAX_URL)
        require(mediaType in VALID_MEDIA_TYPES && mediaUrl.length <= MAX_URL)
        require(caption.length <= MAX_CAPTION && privacy in VALID_PRIVACY)
        require(durationHours in VALID_DURATIONS)
        if (mediaUrl.isNotBlank()) require(mediaUrl.startsWith("https://"))
        require(caption.isNotBlank() || mediaUrl.isNotBlank())
    }

    private fun DocumentSnapshot.toStoryRecord(): StoryRecord? {
        if (!exists()) return null
        val id = getString("id")?.takeIf { it.isNotBlank() } ?: this.id
        val owner = getString("owner")?.takeIf { it.isNotBlank() } ?: return null
        return StoryRecord(
            id = id, owner = owner, ownerType = getString("ownerType") ?: "profile",
            ownerName = getString("ownerName").orEmpty(), ownerAvatar = getString("ownerAvatar").orEmpty(),
            mediaUrl = getString("mediaUrl").orEmpty(), mediaType = getString("mediaType") ?: StoryMediaType.TEXT,
            caption = getString("caption").orEmpty(), privacy = getString("privacy") ?: StoryPrivacy.EVERYONE,
            durationHours = getLong("durationHours")?.toInt() ?: 24,
            expiresAt = timestampMillis(get("expiresAt")), archiveAt = timestampMillis(get("archiveAt")),
            createdAt = timestampMillis(get("createdAt")), editedAt = timestampMillis(get("editedAt")),
            allowScreenshots = getBoolean("allowScreenshots") ?: true,
            reactionsCount = getLong("reactionsCount") ?: 0L,
            reactionEmoji = getString("reactionEmoji")?.takeIf { it.isNotBlank() },
            viewersCount = getLong("viewersCount") ?: 0L,
            publisherId = getString("publisherId").orEmpty(),
            audienceUserIds = get("audienceUserIds") as? List<String> ?: emptyList(),
            stickers = get("stickers") as? List<String> ?: emptyList(),
            musicUrl = getString("musicUrl")?.takeIf { it.isNotBlank() },
            oneView = getBoolean("oneView") ?: false
        )
    }

    private fun StoryRecord.withViewed(uid: String): StoryRecord = this

    private fun StoryRecord.isArchived(now: Long): Boolean = archiveAt > 0L && archiveAt <= now

    private fun timestampMillis(value: Any?): Long = when (value) {
        is Timestamp -> value.toDate().time
        is Date -> value.time
        is Number -> value.toLong()
        else -> 0L
    }

    private companion object {
        const val COLLECTION = "stories"
        const val MAX_FEED = 100L
        const val MAX_OWNER = 100L
        const val MAX_ARCHIVE = 200L
        const val MAX_NAME = 100
        const val MAX_CAPTION = 2048
        const val MAX_URL = 2000
        const val HOUR_MS = 60L * 60L * 1000L
        val VALID_DURATIONS = setOf(6, 12, 24, 48)
        val VALID_PRIVACY = setOf(
            StoryPrivacy.EVERYONE, StoryPrivacy.CONTACTS,
            StoryPrivacy.CLOSE_FRIENDS, StoryPrivacy.SELECTED
        )
        val VALID_OWNER_TYPES = setOf("profile", "channel")
        val VALID_MEDIA_TYPES = setOf(StoryMediaType.TEXT, StoryMediaType.PHOTO, StoryMediaType.VIDEO)
    }
}
