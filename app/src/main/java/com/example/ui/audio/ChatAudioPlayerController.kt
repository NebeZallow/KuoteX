package com.example.ui.audio

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.media.ChatFileTransferManager
import com.example.media.ChatVideoTransferManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class ChatAudioPlayerState(
    val activeItem: ChatAudioItem? = null,
    val playlist: List<ChatAudioItem> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val progress: Float = 0f,
    val speed: Float = 1f,
    val repeatMode: AudioRepeatMode = AudioRepeatMode.OFF,
    val speedToastText: String? = null,
    val speedToastSeq: Int = 0,
    val hasError: Boolean = false,
    val probedDurations: Map<String, Long> = emptyMap()
) {
    val isActive: Boolean get() = activeItem != null
    val activeMessageId: String? get() = activeItem?.messageId
    val currentPlaylistIndex: Int
        get() = activeItem?.let { active -> playlist.indexOfFirst { it.messageId == active.messageId } } ?: -1
    val canSkipPlaylist: Boolean
        get() = playlist.size > 1
}

/**
 * Single active ExoPlayer controller shared across voice messages and audio files in a chat.
 * Handles playlist prev/next, repeat modes, speed cycling (1X / 1.5X / 2X) with toast messages,
 * remote caching via ChatFileTransferManager, and pre-playback duration probing.
 */
class ChatAudioPlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onPlaybackStarted: () -> Unit = {}
) {
    private val _state = MutableStateFlow(ChatAudioPlayerState())
    val state: StateFlow<ChatAudioPlayerState> = _state.asStateFlow()

    private var player: ExoPlayer? = null
    private var tickerJob: Job? = null
    private var loadJob: Job? = null
    private var toastJob: Job? = null
    private val probedCache = ConcurrentHashMap<String, Long>()
    private val probeInFlight = ConcurrentHashMap.newKeySet<String>()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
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
                }
                Player.STATE_ENDED -> {
                    handleTrackEnded()
                }
                Player.STATE_IDLE -> _state.update { it.copy(isBuffering = false) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w("ChatAudioPlayer", "Audio playback error: ${error.errorCodeName}", error)
            _state.update { it.copy(isBuffering = false, isPlaying = false, hasError = true) }
        }
    }

    /**
     * Probes total audio length from an already-cached local file so the duration timer
     * displays the exact length before playback begins.
     */
    fun probeLocalDurationIfNeeded(item: ChatAudioItem) {
        if (item.durationMs > 0L) return
        val key = item.messageId
        if (probedCache.containsKey(key) || !probeInFlight.add(key)) return
        scope.launch {
            try {
                val localFile = ChatFileTransferManager.findExistingLocalOrCachedFile(
                    context = context,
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

    fun togglePlayPause() {
        val p = player ?: run {
            _state.value.activeItem?.let { startItem(it, _state.value.playlist) }
            return
        }
        if (p.isPlaying) {
            p.pause()
        } else {
            onPlaybackStarted()
            if (p.playbackState == Player.STATE_ENDED) {
                p.seekTo(0L)
            }
            p.play()
        }
    }

    fun seekToFraction(fraction: Float) {
        val p = player ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        val duration = p.duration.coerceAtLeast(0L).takeIf { it > 0L } ?: _state.value.durationMs
        if (duration <= 0L) return
        val targetMs = (duration * clamped).toLong().coerceIn(0L, duration)
        p.seekTo(targetMs)
        _state.update {
            it.copy(
                positionMs = targetMs,
                progress = clamped
            )
        }
    }

    fun seekToFractionForMessage(messageId: String, fraction: Float, item: ChatAudioItem, playlist: List<ChatAudioItem>) {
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

    fun toggleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            AudioRepeatMode.OFF -> AudioRepeatMode.ALL
            AudioRepeatMode.ALL -> AudioRepeatMode.ONE
            AudioRepeatMode.ONE -> AudioRepeatMode.OFF
        }
        _state.update { it.copy(repeatMode = next) }
    }

    fun skipNext() {
        val current = _state.value
        val nextIdx = resolveNextAudioTrackIndex(
            currentIndex = current.currentPlaylistIndex,
            playlistSize = current.playlist.size,
            repeatMode = current.repeatMode,
            userInitiated = true
        )
        if (nextIdx in current.playlist.indices) {
            startItem(current.playlist[nextIdx], current.playlist)
        }
    }

    fun skipPrevious() {
        val current = _state.value
        if (current.positionMs > 3000L && player != null) {
            seekToFraction(0f)
            return
        }
        val prevIdx = resolvePreviousAudioTrackIndex(
            currentIndex = current.currentPlaylistIndex,
            playlistSize = current.playlist.size
        )
        if (prevIdx in current.playlist.indices) {
            startItem(current.playlist[prevIdx], current.playlist)
        }
    }

    fun pause() {
        player?.pause()
    }

    fun stop() {
        stopInternal(resetState = true)
    }

    private fun handleTrackEnded() {
        val current = _state.value
        val nextIdx = resolveNextAudioTrackIndex(
            currentIndex = current.currentPlaylistIndex,
            playlistSize = current.playlist.size,
            repeatMode = current.repeatMode,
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
            stop()
        }
    }

    private fun startItem(item: ChatAudioItem, playlist: List<ChatAudioItem>) {
        onPlaybackStarted()
        stopInternal(resetState = false)

        val currentState = _state.value
        val initialDuration = currentState.probedDurations[item.messageId]
            ?: probedCache[item.messageId]
            ?: item.durationMs

        _state.value = currentState.copy(
            activeItem = item,
            playlist = playlist,
            isPlaying = true,
            isBuffering = true,
            positionMs = 0L,
            durationMs = initialDuration,
            progress = 0f,
            hasError = false
        )

        loadJob = scope.launch {
            val localFile = ChatFileTransferManager.findExistingLocalOrCachedFile(
                context = context,
                fileUrl = item.sourceUrl,
                localUri = item.localUri,
                storagePath = item.storagePath,
                fileName = item.effectiveFileName
            ) ?: ChatFileTransferManager.ensureFileCached(
                context = context,
                stateKey = item.stateKey,
                fileUrl = item.sourceUrl,
                localUri = item.localUri,
                storagePath = item.storagePath,
                fileName = item.effectiveFileName
            )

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
            }

            val uri = when {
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

            val exo = ExoPlayer.Builder(context).build().apply {
                setAudioAttributes(attrs, true)
                setMediaItem(MediaItem.fromUri(uri))
                repeatMode = Player.REPEAT_MODE_OFF
                playbackParameters = PlaybackParameters(_state.value.speed)
                addListener(listener)
                prepare()
                playWhenReady = true
            }
            player = exo
            startTicker()
        }
    }

    private fun stopInternal(resetState: Boolean) {
        tickerJob?.cancel()
        tickerJob = null
        loadJob?.cancel()
        loadJob = null
        player?.let { p ->
            runCatching {
                p.removeListener(listener)
                p.stop()
                p.release()
            }
        }
        player = null
        if (resetState) {
            val prev = _state.value
            _state.value = ChatAudioPlayerState(
                speed = prev.speed,
                repeatMode = prev.repeatMode,
                probedDurations = prev.probedDurations
            )
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && player != null) {
                val p = player ?: break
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
                delay(60L)
            }
        }
    }
}

@Composable
fun rememberChatAudioPlayerController(
    chatId: String,
    onPlaybackStarted: () -> Unit = {}
): ChatAudioPlayerController {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val callbackState = androidx.compose.runtime.rememberUpdatedState(onPlaybackStarted)
    val controller = remember(context, chatId) {
        ChatAudioPlayerController(
            context = context,
            scope = scope,
            onPlaybackStarted = { callbackState.value() }
        )
    }
    DisposableEffect(owner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                controller.pause()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            controller.stop()
        }
    }
    return controller
}
