package com.example.ui.audio

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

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
    val playbackMode: AudioPlaybackMode = AudioPlaybackMode.NORMAL,
    val speedToastText: String? = null,
    val speedToastSeq: Int = 0,
    val hasError: Boolean = false,
    val probedDurations: Map<String, Long> = emptyMap(),
    val artworkUris: Map<String, String> = emptyMap()
) {
    val isActive: Boolean get() = activeItem != null
    val activeMessageId: String? get() = activeItem?.messageId
    val currentPlaylistIndex: Int
        get() = activeItem?.let { active -> playlist.indexOfFirst { it.messageId == active.messageId } } ?: -1
    val canSkipPlaylist: Boolean
        get() = playlist.size > 1
    val activeArtworkUri: String?
        get() = activeItem?.let { artworkUris[it.messageId] ?: it.artworkUri }
}

/**
 * Thin Compose-facing controller delegating all playback, queue, artwork, and
 * speed state to the app-scoped [BackgroundAudioEngine] backed by [AudioPlaybackMediaService].
 * This keeps playback alive across chat navigation, app minimizing, and screen sleep.
 */
class ChatAudioPlayerController(
    context: Context,
    @Suppress("UNUSED_PARAMETER") scope: CoroutineScope? = null,
    private val onPlaybackStarted: () -> Unit = {}
) {
    private val engine = BackgroundAudioEngine.getInstance(context)

    val state: StateFlow<ChatAudioPlayerState>
        get() = engine.state

    fun registerPlaybackStartedListener(): () -> Unit =
        engine.addPlaybackStartedListener(onPlaybackStarted)

    fun probeLocalDurationIfNeeded(item: ChatAudioItem) =
        engine.probeLocalDurationIfNeeded(item)

    fun resolveArtworkIfNeeded(item: ChatAudioItem) =
        engine.resolveArtworkIfNeeded(item)

    fun resolvedArtworkUri(item: ChatAudioItem): String? =
        engine.resolvedArtworkUri(item)

    fun updatePlaylist(newPlaylist: List<ChatAudioItem>) =
        engine.updatePlaylist(newPlaylist)

    fun resolvedDurationMs(item: ChatAudioItem): Long =
        engine.resolvedDurationMs(item)

    fun playOrToggle(item: ChatAudioItem, playlist: List<ChatAudioItem> = emptyList()) =
        engine.playOrToggle(item, playlist)

    fun togglePlayPause() =
        engine.togglePlayPause()

    fun seekToFraction(fraction: Float) =
        engine.seekToFraction(fraction)

    fun seekToFractionForMessage(
        messageId: String,
        fraction: Float,
        item: ChatAudioItem,
        playlist: List<ChatAudioItem>
    ) = engine.seekToFractionForMessage(messageId, fraction, item, playlist)

    fun cycleSpeed() =
        engine.cycleSpeed()

    fun dismissSpeedToast() =
        engine.dismissSpeedToast()

    fun setPlaybackMode(mode: AudioPlaybackMode) =
        engine.setPlaybackMode(mode)

    fun toggleRepeatMode() =
        engine.toggleRepeatMode()

    fun skipNext() =
        engine.skipNext()

    fun skipPrevious() =
        engine.skipPrevious()

    fun pause() =
        engine.pause()

    fun stop() =
        engine.stop()
}

@Composable
fun rememberChatAudioPlayerController(
    chatId: String,
    onPlaybackStarted: () -> Unit = {}
): ChatAudioPlayerController {
    val context = LocalContext.current.applicationContext
    val callbackState = rememberUpdatedState(onPlaybackStarted)
    val controller = remember(context, chatId) {
        ChatAudioPlayerController(
            context = context,
            onPlaybackStarted = { callbackState.value() }
        )
    }
    // Only register/unregister the local screen callback (e.g., pausing video notes).
    // Do NOT pause or stop playback on ON_PAUSE/ON_STOP/onDispose so background & lock-screen playback continues.
    DisposableEffect(controller) {
        val unregister = controller.registerPlaybackStartedListener()
        onDispose {
            unregister()
        }
    }
    return controller
}
