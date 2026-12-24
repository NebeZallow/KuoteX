package com.example.ui.videonote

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
import java.io.File
import java.util.Locale

data class VideoNotePlaybackState(
    val activeMessageId: String? = null,
    val senderName: String = "",
    val isMe: Boolean = false,
    val timestamp: Long = 0L,
    val isPlaying: Boolean = false,
    val isMuted: Boolean = false,
    val isBuffering: Boolean = false,
    val isFirstFrameRendered: Boolean = false,
    val hasError: Boolean = false,
    val speed: Float = 1f,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val progress: Float = 0f
) {
    val isActive: Boolean get() = activeMessageId != null
    val remainingMs: Long get() = (durationMs - positionMs).coerceAtLeast(0L)
}

internal fun nextVideoNoteSpeed(current: Float): Float = when {
    current < 1.25f -> 1.5f
    current < 1.75f -> 2f
    else -> 1f
}

internal fun formatVideoNoteSpeed(speed: Float): String = when {
    speed >= 1.9f -> "2X"
    speed >= 1.4f -> "1.5X"
    else -> "1X"
}

internal fun formatVideoNoteTimer(durationMs: Long): String {
    val totalSec = ((durationMs.coerceAtLeast(0L) + 500L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.ROOT, "%02d:%02d", mins, secs)
}

class VideoNotePlaybackController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onPlaybackStarted: () -> Unit = {}
) {
    private val _state = MutableStateFlow(VideoNotePlaybackState())
    val state: StateFlow<VideoNotePlaybackState> = _state.asStateFlow()

    var player: ExoPlayer? = null
        private set

    private var tickerJob: Job? = null
    private var resolveJob: Job? = null
    private var activeTrimStartMs: Long = 0L
    private var activeTrimEndMs: Long = 0L

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onRenderedFirstFrame() {
            _state.update { it.copy(isFirstFrameRendered = true, isBuffering = false) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> _state.update { it.copy(isBuffering = true) }
                Player.STATE_READY -> {
                    val p = player ?: return
                    val rawDuration = p.duration.coerceAtLeast(0L)
                    val effectiveDuration = computeEffectiveDuration(rawDuration)
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            hasError = false,
                            durationMs = if (effectiveDuration > 0L) effectiveDuration else it.durationMs
                        )
                    }
                }
                Player.STATE_ENDED -> {
                    // Stop cleanly when video note completes, mimicking Telegram round video UX.
                    stop()
                }
                Player.STATE_IDLE -> _state.update { it.copy(isBuffering = false) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w("VideoNotePlayer", "Playback error: ${error.errorCodeName}", error)
            _state.update { it.copy(isBuffering = false, isPlaying = false, hasError = true) }
        }
    }

    /**
     * Tapping a video note:
     * - If inactive (or a different note): starts playing it with sound.
     * - If already active: toggles sound on/off (and resumes if paused).
     */
    fun onNoteTapped(
        messageId: String,
        source: String?,
        storagePath: String?,
        senderName: String,
        isMe: Boolean,
        timestamp: Long,
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L,
        defaultMuted: Boolean = false
    ) {
        val current = _state.value
        if (current.activeMessageId == messageId && !current.hasError && player != null) {
            val nextMuted = !current.isMuted
            player?.volume = if (nextMuted) 0f else 1f
            if (!current.isPlaying) {
                player?.play()
            }
            _state.update { it.copy(isMuted = nextMuted, isPlaying = true) }
            return
        }
        startPlayback(
            messageId = messageId,
            source = source,
            storagePath = storagePath,
            senderName = senderName,
            isMe = isMe,
            timestamp = timestamp,
            trimStartMs = trimStartMs,
            trimEndMs = trimEndMs,
            initialMuted = defaultMuted
        )
    }

    private fun startPlayback(
        messageId: String,
        source: String?,
        storagePath: String?,
        senderName: String,
        isMe: Boolean,
        timestamp: Long,
        trimStartMs: Long,
        trimEndMs: Long,
        initialMuted: Boolean
    ) {
        onPlaybackStarted()
        stopInternal(resetState = false)
        activeTrimStartMs = trimStartMs.coerceAtLeast(0L)
        activeTrimEndMs = trimEndMs.coerceAtLeast(0L)

        val currentSpeed = _state.value.speed
        _state.value = VideoNotePlaybackState(
            activeMessageId = messageId,
            senderName = senderName,
            isMe = isMe,
            timestamp = timestamp,
            isPlaying = true,
            isMuted = initialMuted,
            isBuffering = true,
            isFirstFrameRendered = false,
            hasError = false,
            speed = currentSpeed,
            positionMs = 0L,
            durationMs = if (activeTrimEndMs > activeTrimStartMs) activeTrimEndMs - activeTrimStartMs else 0L,
            progress = 0f
        )

        resolveJob = scope.launch {
            val localFile = ChatVideoTransferManager.findExistingLocalOrCachedFile(
                context = context,
                videoUrl = source,
                storagePath = storagePath
            ) ?: ChatVideoTransferManager.ensureVideoCached(
                context = context,
                stateKey = "note_$messageId",
                videoUrl = source,
                storagePath = storagePath
            )

            // Guard in case user switched or closed while downloading
            if (_state.value.activeMessageId != messageId) return@launch

            val uri = when {
                localFile != null && localFile.exists() && localFile.length() > 0L -> Uri.fromFile(localFile)
                !source.isNullOrBlank() -> {
                    val resolved = ChatVideoTransferManager.resolvePlayableHttpOrStorageUrl(source, storagePath)
                    if (!resolved.isNullOrBlank()) Uri.parse(resolved)
                    else runCatching { Uri.parse(source) }.getOrNull()
                }
                !storagePath.isNullOrBlank() -> {
                    val resolved = ChatVideoTransferManager.resolvePlayableHttpOrStorageUrl(null, storagePath)
                    resolved?.let(Uri::parse)
                }
                else -> null
            }

            if (uri == null || _state.value.activeMessageId != messageId) {
                _state.update { it.copy(isBuffering = false, isPlaying = false, hasError = true) }
                return@launch
            }

            val audioAttrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()

            val exo = ExoPlayer.Builder(context).build().apply {
                setAudioAttributes(audioAttrs, true)
                setMediaItem(buildMediaItem(uri))
                repeatMode = Player.REPEAT_MODE_OFF
                volume = if (_state.value.isMuted) 0f else 1f
                playbackParameters = PlaybackParameters(_state.value.speed)
                addListener(listener)
                prepare()
                playWhenReady = true
            }
            player = exo
            startProgressTicker()
        }
    }

    private fun buildMediaItem(uri: Uri): MediaItem {
        val builder = MediaItem.Builder().setUri(uri)
        if (activeTrimStartMs > 0L || activeTrimEndMs > activeTrimStartMs) {
            val clip = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(activeTrimStartMs)
                .apply {
                    if (activeTrimEndMs > activeTrimStartMs) setEndPositionMs(activeTrimEndMs)
                }
                .build()
            builder.setClippingConfiguration(clip)
        }
        return builder.build()
    }

    private fun computeEffectiveDuration(rawDuration: Long): Long {
        return when {
            activeTrimEndMs > activeTrimStartMs -> activeTrimEndMs - activeTrimStartMs
            rawDuration > 0L -> rawDuration
            else -> 0L
        }
    }

    fun togglePlayPause() {
        val p = player ?: return
        if (p.isPlaying) {
            p.pause()
        } else {
            onPlaybackStarted()
            p.play()
        }
    }

    fun toggleMute() {
        val p = player ?: return
        val nextMuted = !_state.value.isMuted
        p.volume = if (nextMuted) 0f else 1f
        _state.update { it.copy(isMuted = nextMuted) }
    }

    fun cycleSpeed() {
        val next = nextVideoNoteSpeed(_state.value.speed)
        player?.playbackParameters = PlaybackParameters(next)
        _state.update { it.copy(speed = next) }
    }

    fun pause() {
        player?.pause()
    }

    fun stop() {
        stopInternal(resetState = true)
    }

    private fun stopInternal(resetState: Boolean) {
        tickerJob?.cancel()
        tickerJob = null
        resolveJob?.cancel()
        resolveJob = null
        player?.let { p ->
            runCatching {
                p.removeListener(listener)
                p.stop()
                p.release()
            }
        }
        player = null
        if (resetState) {
            val preservedSpeed = _state.value.speed
            _state.value = VideoNotePlaybackState(speed = preservedSpeed)
        }
    }

    private fun startProgressTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && player != null) {
                val p = player ?: break
                val duration = computeEffectiveDuration(p.duration.coerceAtLeast(0L))
                    .takeIf { it > 0L } ?: _state.value.durationMs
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
                delay(50L)
            }
        }
    }
}

@Composable
fun rememberVideoNotePlaybackController(
    chatId: String,
    onPlaybackStarted: () -> Unit = {}
): VideoNotePlaybackController {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val callbackState = androidx.compose.runtime.rememberUpdatedState(onPlaybackStarted)
    val controller = remember(context, chatId) {
        VideoNotePlaybackController(context, scope, onPlaybackStarted = { callbackState.value() })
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
