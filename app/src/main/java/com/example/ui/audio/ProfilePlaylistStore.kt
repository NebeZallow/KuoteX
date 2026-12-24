package com.example.ui.audio

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class ProfilePlaylistTrack(
    val id: String,
    val title: String,
    val artist: String,
    val sourceUrl: String = "",
    val localUri: String = "",
    val storagePath: String = "",
    val fileName: String = "",
    val mimeType: String = "audio/mpeg",
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val albumId: Long = -1L,
    val isCached: Boolean = true,
    val addedAt: Long = System.currentTimeMillis()
) {
    val displayTitle: String
        get() = title.ifBlank { fileName.substringBeforeLast('.') }.ifBlank { "Аудиозапись" }

    val displayArtist: String
        get() = artist.ifBlank { "<unknown>" }

    fun toChatAudioItem(): ChatAudioItem = ChatAudioItem(
        messageId = "profile_$id",
        chatId = "profile_playlist",
        isVoiceNote = false,
        title = displayTitle,
        artist = displayArtist,
        sourceUrl = sourceUrl,
        localUri = localUri,
        storagePath = storagePath,
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        senderName = displayArtist,
        senderAvatarUrl = null,
        isMe = true,
        timestamp = addedAt,
        waveformBars = emptyList(),
        viaInlineSounds = false,
        artworkUri = artworkUri
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("sourceUrl", sourceUrl)
        put("localUri", localUri)
        put("storagePath", storagePath)
        put("fileName", fileName)
        put("mimeType", mimeType)
        put("sizeBytes", sizeBytes)
        put("durationMs", durationMs)
        put("artworkUri", artworkUri.orEmpty())
        put("albumId", albumId)
        put("isCached", isCached)
        put("addedAt", addedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): ProfilePlaylistTrack? {
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
            return ProfilePlaylistTrack(
                id = id,
                title = obj.optString("title"),
                artist = obj.optString("artist"),
                sourceUrl = obj.optString("sourceUrl"),
                localUri = obj.optString("localUri"),
                storagePath = obj.optString("storagePath"),
                fileName = obj.optString("fileName"),
                mimeType = obj.optString("mimeType").ifBlank { "audio/mpeg" },
                sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
                artworkUri = obj.optString("artworkUri").takeIf { it.isNotBlank() },
                albumId = obj.optLong("albumId", -1L),
                isCached = obj.optBoolean("isCached", true),
                addedAt = obj.optLong("addedAt", System.currentTimeMillis())
            )
        }

        fun fromChatAudioItem(item: ChatAudioItem): ProfilePlaylistTrack = ProfilePlaylistTrack(
            id = item.messageId.removePrefix("profile_").ifBlank { item.stateKey },
            title = item.displayTitle,
            artist = item.displayArtist,
            sourceUrl = item.sourceUrl,
            localUri = item.localUri,
            storagePath = item.storagePath,
            fileName = item.effectiveFileName,
            mimeType = item.mimeType,
            sizeBytes = item.sizeBytes,
            durationMs = item.durationMs,
            artworkUri = item.artworkUri,
            isCached = item.localUri.isNotBlank(),
            addedAt = System.currentTimeMillis()
        )
    }
}

/**
 * Pure helper to reorder a playlist list safely.
 */
fun <T> moveListItem(list: List<T>, fromIndex: Int, toIndex: Int): List<T> {
    if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return list
    val mutable = list.toMutableList()
    val item = mutable.removeAt(fromIndex)
    mutable.add(toIndex, item)
    return mutable
}

/**
 * Pure helper to filter playlist tracks by title or artist.
 */
fun filterPlaylistTracks(tracks: List<ProfilePlaylistTrack>, query: String): List<ProfilePlaylistTrack> {
    val q = query.trim()
    if (q.isEmpty()) return tracks
    return tracks.filter {
        it.displayTitle.contains(q, ignoreCase = true) ||
            it.displayArtist.contains(q, ignoreCase = true) ||
            it.fileName.contains(q, ignoreCase = true)
    }
}

/**
 * Persistent per-account store for tracks added to the user's profile playlist.
 */
object ProfilePlaylistStore {
    private const val PREFS_NAME = "kuotex_profile_playlist"
    private const val KEY_PREFIX = "tracks_"

    private val _tracks = MutableStateFlow<List<ProfilePlaylistTrack>>(emptyList())
    val tracks: StateFlow<List<ProfilePlaylistTrack>> = _tracks.asStateFlow()

    @Volatile
    private var loadedAccountKey: String? = null

    private fun accountKey(accountId: String?): String =
        accountId?.takeIf { it.isNotBlank() } ?: "default"

    fun ensureLoaded(context: Context, accountId: String?) {
        val key = accountKey(accountId)
        if (loadedAccountKey == key) return
        synchronized(this) {
            if (loadedAccountKey == key) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString("$KEY_PREFIX$key", null)
            _tracks.value = decodePlaylistJson(raw)
            loadedAccountKey = key
        }
    }

    fun addTrack(context: Context, accountId: String?, track: ProfilePlaylistTrack): Boolean {
        ensureLoaded(context, accountId)
        val current = _tracks.value
        val duplicate = current.any {
            it.id == track.id ||
                (track.localUri.isNotBlank() && it.localUri == track.localUri) ||
                (track.sourceUrl.isNotBlank() && it.sourceUrl == track.sourceUrl)
        }
        if (duplicate) return false
        val updated = current + track
        save(context, accountId, updated)
        return true
    }

    fun removeTrack(context: Context, accountId: String?, trackId: String) {
        ensureLoaded(context, accountId)
        val cleanId = trackId.removePrefix("profile_")
        val updated = _tracks.value.filterNot { it.id == cleanId || "profile_${it.id}" == trackId }
        if (updated.size != _tracks.value.size) {
            save(context, accountId, updated)
        }
    }

    fun moveTrack(context: Context, accountId: String?, fromIndex: Int, toIndex: Int) {
        ensureLoaded(context, accountId)
        val updated = moveListItem(_tracks.value, fromIndex, toIndex)
        if (updated !== _tracks.value) {
            save(context, accountId, updated)
        }
    }

    fun updateArtwork(context: Context, accountId: String?, trackId: String, artworkUri: String) {
        if (artworkUri.isBlank()) return
        val effectiveAccountId = accountId ?: loadedAccountKey
        ensureLoaded(context, effectiveAccountId)
        val cleanId = trackId.removePrefix("profile_")
        var changed = false
        val updated = _tracks.value.map { track ->
            if ((track.id == cleanId || "profile_${track.id}" == trackId) && track.artworkUri != artworkUri) {
                changed = true
                track.copy(artworkUri = artworkUri)
            } else track
        }
        if (changed) save(context, effectiveAccountId, updated)
    }

    fun containsAudioItem(item: ChatAudioItem): Boolean {
        val cleanId = item.messageId.removePrefix("profile_")
        return _tracks.value.any {
            it.id == cleanId ||
                (item.localUri.isNotBlank() && it.localUri == item.localUri) ||
                (item.sourceUrl.isNotBlank() && it.sourceUrl == item.sourceUrl)
        }
    }

    internal fun encodePlaylistJson(tracks: List<ProfilePlaylistTrack>): String {
        val array = JSONArray()
        tracks.forEach { array.put(it.toJson()) }
        return array.toString()
    }

    internal fun decodePlaylistJson(raw: String?): List<ProfilePlaylistTrack> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { obj ->
                        ProfilePlaylistTrack.fromJson(obj)?.let(::add)
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, accountId: String?, list: List<ProfilePlaylistTrack>) {
        val key = accountKey(accountId)
        _tracks.value = list
        loadedAccountKey = key
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("$KEY_PREFIX$key", encodePlaylistJson(list))
            .apply()
    }
}

/**
 * Lightweight coordinator ensuring only one ExoPlayer controller plays at a time
 * across ChatScreen, ChatListScreen, and the audio picker preview.
 */
object ActiveAudioCoordinator {
    @Volatile
    private var activeOwnerId: String? = null
    @Volatile
    private var activePauseCallback: (() -> Unit)? = null

    fun claim(ownerId: String, onPause: () -> Unit) {
        val previousOwner = activeOwnerId
        val previousPause = activePauseCallback
        if (previousOwner != null && previousOwner != ownerId) {
            runCatching { previousPause?.invoke() }
        }
        activeOwnerId = ownerId
        activePauseCallback = onPause
    }

    fun release(ownerId: String) {
        if (activeOwnerId == ownerId) {
            activeOwnerId = null
            activePauseCallback = null
        }
    }
}
