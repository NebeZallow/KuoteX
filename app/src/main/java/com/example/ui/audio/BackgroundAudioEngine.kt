package com.example.ui.audio

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.media.ChatFileTransferManager
import com.example.media.ChatVideoTransferManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/**
 * App-scoped singleton audio playback engine backing both the Compose UI controllers
 * and [AudioPlaybackMediaService]. Keeping ExoPlayer here lets audio from chats,
 * channels, groups, voice notes, and the profile playlist continue seamlessly when
 * switching screens, minimizing the app, or turning the screen off.
 */
class BackgroundAudioEngine private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(ChatAudioPlayerState())
    val state: StateFlow<ChatAudioPlayerState> = _state.asStateFlow()

    private val _currentMetadata = MutableStateFlow(MediaMetadata.EMPTY)
    val currentMetadata: StateFlow<MediaMetadata> = _currentMetadata.asStateFlow()

    private var player: ExoPlayer? = null
    private var tickerJob: Job? = null
    private var loadJob: Job? = null
    private var artworkJob: Job? = null
    private var toastJob: Job? = null
    private var pendingStartUri: Uri? = null

    private val probedCache = ConcurrentHashMap<String, Long>()
    private val probeInFlight = ConcurrentHashMap.newKeySet<String>()
    private val artworkInFlight = ConcurrentHashMap.newKeySet<String>()
    private val playbackStartedListeners = CopyOnWriteArraySet<() -> Unit>()
    private val coordinatorId = "kuotex_background_audio_engine"

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startTicker()
            } else {
                tickerJob?.cancel()
                tickerJob = null
                syncProgressSnapshot()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> _state.update { it.copy(isBuffering = true) }
                Player.STATE_READY -> {
                    val p = player ?: return
                    val rawDuration = p.duration.coerceAtLeast(0L)
                    val activeId = _state.value.activeMessageId
                    if (rawDuration > 0L && activeId != null) {
                        probedCache[activeId] = rawDuration
                    }
                    _state.update { current ->
                        val effectiveDuration = if (rawDuration > 0L) rawDuration else current.durationMs
                        current.copy(
                            isBuffering = false,
                            hasError = false,
                            durationMs = effectiveDuration,
                            probedDurations = if (rawDuration > 0L && activeId != null) {
                                current.probedDurations + (activeId to rawDuration)
                            } else current.probedDurations
                        )
                    }
                    if (rawDuration > 0L) {
                        val active = _state.value.activeItem
                        val existingArt = _currentMetadata.value.artworkData
                        if (active != null) {
                            _currentMetadata.value = AudioNotificationArtworkHelper.buildAudioMediaMetadata(
                                item = active,
                                artworkBytes = existingArt,
                                durationMs = rawDuration
                            )
                        }
                    }
                }
                Player.STATE_ENDED -> handleTrackEnded()
                Player.STATE_IDLE -> _state.update { it.copy(isBuffering = false) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w("BackgroundAudioEngine", "Audio playback error: ${error.errorCodeName}", error)
            _state.update { it.copy(isBuffering = false, isPlaying = false, hasError = true) }
        }
    }

    fun getOrCreatePlayer(): ExoPlayer {
        player?.let { return it }
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        return ExoPlayer.Builder(appContext).build().apply {
            setAudioAttributes(attrs, true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_NETWORK)
            repeatMode = Player.REPEAT_MODE_OFF
            playbackParameters = PlaybackParameters(_state.value.speed)
            addListener(listener)
        }.also { player = it }
    }

    fun addPlaybackStartedListener(callback: () -> Unit): () -> Unit {
        playbackStartedListeners.add(callback)
        return { playbackStartedListeners.remove(callback) }
    }

    fun probeLocalDurationIfNeeded(item: ChatAudioItem) {
        if (item.durationMs > 0L) return
        val key = item.messageId
        if (probedCache.containsKey(key) || !probeInFlight.add(key)) return
        scope.launch {
            try {
                val localFile = ChatFileTransferManager.findExistingLocalOrCachedFile(
                    context = appContext,
                    fileUrl = item.sourceUrl,
                    localUri = item.localUri,
                    storagePath = item.storagePath,
                    fileName = item.effectiveFileName
                )
                if (localFile != null) {
                    val probed = probeAudioDurationMs(localFile)
                    if (probed > 0L) {
                        probedCache[key] = probed
                        _state.update { it.copy(probedDurations = it.probedDurations + (key to probed)) }
                    }
                }
            } finally {
                probeInFlight.remove(key)
            }
        }
    }

    fun resolveArtworkIfNeeded(item: ChatAudioItem) {
        if (item.isVoiceNote) return
        val key = item.messageId
        if (_state.value.artworkUris.containsKey(key) || !artworkInFlight.add(key)) return
        scope.launch {
            try {
                val resolved = AudioArtworkLoader.resolveAndCacheArtworkForItem(appContext, item)
                if (!resolved.isNullOrBlank()) {
                    _state.update { current ->
                        current.copy(artworkUris = current.artworkUris + (key to resolved))
                    }
                    if (item.messageId.startsWith("profile_")) {
                        ProfilePlaylistStore.updateArtwork(appContext, null, item.messageId, resolved)
                    }
                    if (_state.value.activeMessageId == item.messageId) {
                        refreshNotificationArtwork(item, resolved)
                    }
                }
            } finally {
                artworkInFlight.remove(key)
            }
        }
    }

    fun resolvedArtworkUri(item: ChatAudioItem): String? =
        _state.value.artworkUris[item.messageId] ?: item.artworkUri

    fun updatePlaylist(newPlaylist: List<ChatAudioItem>) {
        _state.update { it.copy(playlist = newPlaylist) }
    }

    fun resolvedDurationMs(item: ChatAudioItem): Long {
        val current = _state.value
        if (current.activeMessageId == item.messageId && current.durationMs > 0L) {
            return current.durationMs
        }
        return current.probedDurations[item.messageId]
            ?: probedCache[item.messageId]
            ?: item.durationMs
    }

    fun playOrToggle(item: ChatAudioItem, playlist: List<ChatAudioItem> = emptyList()) {
        val current = _state.value
        if (current.activeMessageId == item.messageId && !current.hasError && player != null) {
            if (playlist.isNotEmpty() && current.playlist != playlist) {
                _state.update { it.copy(playlist = playlist) }
            }
            togglePlayPause()
            return
        }
        val effectivePlaylist = when {
            playlist.isNotEmpty() -> playlist
            current.playlist.any { it.messageId == item.messageId } -> current.playlist
            else -> listOf(item)
        }
        startItem(item, effectivePlaylist)
    }

    fun play() {
        val current = _state.value
        val active = current.activeItem ?: return
        val p = player
        if (p == null || p.playbackState == Player.STATE_IDLE || p.mediaItemCount == 0) {
            startItem(active, current.playlist.ifEmpty { listOf(active) }, startPositionMs = current.positionMs)
            return
        }
        ActiveAudioCoordinator.claim(coordinatorId) { pause() }
        notifyPlaybackStarted()
        if (p.playbackState == Player.STATE_ENDED) {
            p.seekTo(0L)
        }
        p.play()
        AudioPlaybackMediaService.ensureStarted(appContext)
        startTicker()
    }

    fun togglePlayPause() {
        val p = player
        if (p != null && p.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun pause() {
        player?.pause()
        syncProgressSnapshot()
    }

    /**
     * Triggered when the system notification is swiped away or receives COMMAND_STOP.
     * Pauses playback and lets the service drop foreground priority without losing the
     * active item, queue, or position inside the app.
     */
    fun pauseAndPreserveState() {
        loadJob?.cancel()
        loadJob = null
        player?.pause()
        syncProgressSnapshot()
        _state.update { it.copy(isPlaying = false, isBuffering = false) }
        ActiveAudioCoordinator.release(coordinatorId)
    }

    /**
     * Explicitly stops playback and clears the active track (used by the in-app close button).
     */
    fun stop() {
        ActiveAudioCoordinator.release(coordinatorId)
        stopInternal(resetState = true)
        AudioPlaybackMediaService.stopService(appContext)
    }

    fun seekToMs(targetMs: Long) {
        val p = player ?: return
        val duration = p.duration.coerceAtLeast(0L).takeIf { it > 0L } ?: _state.value.durationMs
        val clampedMs = if (duration > 0L) targetMs.coerceIn(0L, duration) else targetMs.coerceAtLeast(0L)
        p.seekTo(clampedMs)
        val fraction = if (duration > 0L) (clampedMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
        _state.update { it.copy(positionMs = clampedMs, progress = fraction) }
    }

    fun seekToFraction(fraction: Float) {
        val p = player ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        val duration = p.duration.coerceAtLeast(0L).takeIf { it > 0L } ?: _state.value.durationMs
        if (duration <= 0L) return
        seekToMs((duration * clamped).toLong())
    }

    fun seekToFractionForMessage(
        messageId: String,
        fraction: Float,
        item: ChatAudioItem,
        playlist: List<ChatAudioItem>
    ) {
        if (_state.value.activeMessageId == messageId && player != null) {
            seekToFraction(fraction)
        } else {
            playOrToggle(item, playlist)
        }
    }

    fun cycleSpeed() {
        val next = nextAudioSpeed(_state.value.speed)
        player?.playbackParameters = PlaybackParameters(next)
        val toastText = formatAudioSpeedToast(next)
        _state.update {
            it.copy(
                speed = next,
                speedToastText = toastText,
                speedToastSeq = it.speedToastSeq + 1
            )
        }
        toastJob?.cancel()
        toastJob = scope.launch {
            delay(2300L)
            _state.update { it.copy(speedToastText = null) }
        }
    }

    fun dismissSpeedToast() {
        toastJob?.cancel()
        _state.update { it.copy(speedToastText = null) }
    }

    fun setPlaybackMode(mode: AudioPlaybackMode) {
        val mappedRepeat = when (mode) {
            AudioPlaybackMode.REPEAT_ONE -> AudioRepeatMode.ONE
            AudioPlaybackMode.REPEAT_ALL -> AudioRepeatMode.ALL
            else -> AudioRepeatMode.OFF
        }
        _state.update { it.copy(playbackMode = mode, repeatMode = mappedRepeat) }
    }

    fun toggleRepeatMode() {
        val next = when (_state.value.playbackMode) {
            AudioPlaybackMode.NORMAL -> AudioPlaybackMode.REPEAT_ALL
            AudioPlaybackMode.REPEAT_ALL -> AudioPlaybackMode.REPEAT_ONE
            else -> AudioPlaybackMode.NORMAL
        }
        setPlaybackMode(next)
    }

    fun skipNext() {
        val current = _state.value
        val nextIdx = resolveNextPlaylistIndex(
            currentIndex = current.currentPlaylistIndex,
            playlistSize = current.playlist.size,
            mode = current.playbackMode,
            userInitiated = true
        )
        if (nextIdx in current.playlist.indices) {
            startItem(current.playlist[nextIdx], current.playlist)
        }
    }

    fun skipPrevious() {
        val current = _state.value
        if (current.positionMs > PREVIOUS_RESTART_THRESHOLD_MS && player != null) {
            seekToMs(0L)
            return
        }
        val prevIdx = resolvePreviousPlaylistIndex(
            currentIndex = current.currentPlaylistIndex,
            playlistSize = current.playlist.size,
            mode = current.playbackMode
        )
        if (prevIdx in current.playlist.indices) {
            startItem(current.playlist[prevIdx], current.playlist)
        }
    }

    fun currentDurationForSession(): Long {
        val p = player
        val raw = p?.duration ?: C.TIME_UNSET
        if (raw != C.TIME_UNSET && raw > 0L) return raw
        return _state.value.durationMs.coerceAtLeast(0L)
    }

    private fun handleTrackEnded() {
        val current = _state.value
        val nextIdx = resolveNextPlaylistIndex(
            currentIndex = current.currentPlaylistIndex,
            playlistSize = current.playlist.size,
            mode = current.playbackMode,
            userInitiated = false
        )
        if (nextIdx in current.playlist.indices) {
            val nextItem = current.playlist[nextIdx]
            if (nextItem.messageId == current.activeMessageId && player != null) {
                player?.seekTo(0L)
                player?.play()
                _state.update { it.copy(positionMs = 0L, progress = 0f, isPlaying = true) }
            } else {
                startItem(nextItem, current.playlist)
            }
        } else {
            pauseAndPreserveState()
            seekToMs(0L)
        }
    }

    private fun startItem(
        item: ChatAudioItem,
        playlist: List<ChatAudioItem>,
        startPositionMs: Long = 0L
    ) {
        ActiveAudioCoordinator.claim(coordinatorId) { pause() }
        notifyPlaybackStarted()

        loadJob?.cancel()
        tickerJob?.cancel()
        artworkJob?.cancel()

        val currentState = _state.value
        val initialDuration = currentState.probedDurations[item.messageId]
            ?: probedCache[item.messageId]
            ?: item.durationMs

        _state.value = currentState.copy(
            activeItem = item,
            playlist = playlist,
            isPlaying = true,
            isBuffering = true,
            positionMs = startPositionMs.coerceAtLeast(0L),
            durationMs = initialDuration,
            progress = if (initialDuration > 0L) {
                (startPositionMs.toFloat() / initialDuration.toFloat()).coerceIn(0f, 1f)
            } else 0f,
            hasError = false
        )

        // Immediately publish metadata with a placeholder artwork so the lock screen updates instantly
        val placeholderBytes = AudioNotificationArtworkHelper.cachedPlaceholderBytes(item.isVoiceNote)
        _currentMetadata.value = AudioNotificationArtworkHelper.buildAudioMediaMetadata(
            item = item,
            artworkBytes = placeholderBytes,
            durationMs = initialDuration
        )
        refreshNotificationArtwork(item, resolvedArtworkUri(item))
        resolveArtworkIfNeeded(item)

        // Prepare the shared player and show the MediaStyle shade/lock-screen card immediately.
        // AudioPlaybackMediaService promotes synchronously in onStartCommand so async buffering is safe.
        val exo = getOrCreatePlayer()
        exo.pause()
        AudioPlaybackMediaService.ensureStarted(appContext)

        loadJob = scope.launch {
            val directContentUri = item.localUri.takeIf { it.startsWith("content://") }?.let {
                runCatching { Uri.parse(it) }.getOrNull()
            }
            val localFile = if (directContentUri != null) {
                null
            } else {
                ChatFileTransferManager.findExistingLocalOrCachedFile(
                    context = appContext,
                    fileUrl = item.sourceUrl,
                    localUri = item.localUri,
                    storagePath = item.storagePath,
                    fileName = item.effectiveFileName
                ) ?: ChatFileTransferManager.ensureFileCached(
                    context = appContext,
                    stateKey = item.stateKey,
                    fileUrl = item.sourceUrl,
                    localUri = item.localUri,
                    storagePath = item.storagePath,
                    fileName = item.effectiveFileName
                )
            }

            if (_state.value.activeMessageId != item.messageId) return@launch

            if (localFile != null && localFile.exists() && localFile.length() > 0L) {
                val probed = probeAudioDurationMs(localFile)
                if (probed > 0L) {
                    probedCache[item.messageId] = probed
                    _state.update {
                        it.copy(
                            durationMs = probed,
                            probedDurations = it.probedDurations + (item.messageId to probed)
                        )
                    }
                }
                if (!item.isVoiceNote) {
                    val art = AudioArtworkLoader.resolveAndCacheArtworkForUri(
                        context = appContext,
                        keySeed = item.stateKey,
                        localUri = item.localUri.takeIf { it.isNotBlank() },
                        localFile = localFile,
                        existingArtworkUri = item.artworkUri
                    )
                    if (!art.isNullOrBlank()) {
                        _state.update { it.copy(artworkUris = it.artworkUris + (item.messageId to art)) }
                        refreshNotificationArtwork(item, art)
                    }
                }
            }

            val uri = when {
                directContentUri != null -> directContentUri
                localFile != null && localFile.exists() && localFile.length() > 0L -> Uri.fromFile(localFile)
                item.sourceUrl.isNotBlank() -> {
                    val resolved = ChatVideoTransferManager.resolvePlayableHttpOrStorageUrl(
                        videoUrl = item.sourceUrl,
                        storagePath = item.storagePath
                    )
                    if (!resolved.isNullOrBlank()) Uri.parse(resolved)
                    else runCatching { Uri.parse(item.sourceUrl) }.getOrNull()
                }
                item.localUri.isNotBlank() -> runCatching { Uri.parse(item.localUri) }.getOrNull()
                else -> null
            }

            if (uri == null || _state.value.activeMessageId != item.messageId) {
                _state.update { it.copy(isBuffering = false, isPlaying = false, hasError = true) }
                return@launch
            }

            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(if (item.isVoiceNote) C.AUDIO_CONTENT_TYPE_SPEECH else C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()
            pendingStartUri = uri

            val mediaItem = MediaItem.Builder()
                .setMediaId(item.messageId)
                .setUri(uri)
                .setMediaMetadata(_currentMetadata.value)
                .build()

            exo.apply {
                setAudioAttributes(attrs, true)
                setMediaItem(mediaItem)
                if (startPositionMs > 0L) {
                    seekTo(startPositionMs)
                }
                playbackParameters = PlaybackParameters(_state.value.speed)
                prepare()
                playWhenReady = true
            }
            AudioPlaybackMediaService.ensureStarted(appContext)
            startTicker()
        }
    }

    private fun refreshNotificationArtwork(item: ChatAudioItem, resolvedArtUri: String?) {
        artworkJob?.cancel()
        artworkJob = scope.launch {
            val bytes = AudioNotificationArtworkHelper.loadNotificationArtworkBytes(
                context = appContext,
                item = item,
                resolvedArtworkUri = resolvedArtUri
            )
            if (_state.value.activeMessageId != item.messageId) return@launch
            val duration = _state.value.durationMs.coerceAtLeast(item.durationMs)
            _currentMetadata.value = AudioNotificationArtworkHelper.buildAudioMediaMetadata(
                item = item,
                artworkBytes = bytes,
                durationMs = duration
            )
        }
    }

    private fun stopInternal(resetState: Boolean) {
        tickerJob?.cancel()
        tickerJob = null
        loadJob?.cancel()
        loadJob = null
        artworkJob?.cancel()
        artworkJob = null
        pendingStartUri = null
        player?.let { p ->
            runCatching {
                p.stop()
                p.clearMediaItems()
            }
        }
        if (resetState) {
            val prev = _state.value
            _state.value = ChatAudioPlayerState(
                speed = prev.speed,
                repeatMode = prev.repeatMode,
                playbackMode = prev.playbackMode,
                probedDurations = prev.probedDurations,
                artworkUris = prev.artworkUris
            )
            _currentMetadata.value = MediaMetadata.EMPTY
        }
    }

    private fun syncProgressSnapshot() {
        val p = player ?: return
        val rawDuration = p.duration.coerceAtLeast(0L)
        val duration = if (rawDuration > 0L) rawDuration else _state.value.durationMs
        val pos = p.currentPosition.coerceAtLeast(0L)
        val progress = if (duration > 0L) (pos.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
        _state.update {
            it.copy(
                positionMs = pos,
                durationMs = duration,
                progress = progress,
                isPlaying = p.isPlaying
            )
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && player != null) {
                syncProgressSnapshot()
                delay(TICK_INTERVAL_MS)
            }
        }
    }

    private fun notifyPlaybackStarted() {
        playbackStartedListeners.forEach { cb ->
            runCatching { cb() }
        }
    }

    companion object {
        const val PREVIOUS_RESTART_THRESHOLD_MS = 3_000L
        private const val TICK_INTERVAL_MS = 120L

        @Volatile
        private var instance: BackgroundAudioEngine? = null

        fun getInstance(context: Context): BackgroundAudioEngine {
            return instance ?: synchronized(this) {
                instance ?: BackgroundAudioEngine(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
