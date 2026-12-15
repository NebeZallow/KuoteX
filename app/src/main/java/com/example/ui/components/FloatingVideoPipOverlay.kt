package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.ui.Chat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

data class VideoPipSession(
    val item: LightboxMediaItem,
    val allItems: List<LightboxMediaItem>,
    val itemIndex: Int,
    val chatTitle: String,
    val chats: List<Chat> = emptyList(),
    val savedMessagesChatId: String = "",
    val channelShareLink: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isMuted: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val isPlaying: Boolean = true,
    val isExpandedFromPip: Boolean = false,
    val onReply: ((LightboxMediaItem) -> Unit)? = null,
    val onShowInChat: ((LightboxMediaItem) -> Unit)? = null,
    val onDelete: ((LightboxMediaItem) -> Unit)? = null,
    val onForwardItems: ((targetChatId: String, itemsToForward: List<LightboxMediaItem>) -> Unit)? = null
)

/**
 * Holds active in-app Picture-in-Picture (PiP) video state so a video minimized from the
 * full-screen player keeps playing in a draggable floating card across navigation.
 */
object VideoPipController {
    private val _session = MutableStateFlow<VideoPipSession?>(null)
    val session: StateFlow<VideoPipSession?> = _session.asStateFlow()

    fun minimizeFromViewer(
        item: LightboxMediaItem,
        allItems: List<LightboxMediaItem>,
        itemIndex: Int,
        chatTitle: String,
        chats: List<Chat>,
        savedMessagesChatId: String,
        channelShareLink: String,
        positionMs: Long,
        durationMs: Long,
        isMuted: Boolean,
        playbackSpeed: Float,
        onReply: ((LightboxMediaItem) -> Unit)?,
        onShowInChat: ((LightboxMediaItem) -> Unit)?,
        onDelete: ((LightboxMediaItem) -> Unit)?,
        onForwardItems: ((targetChatId: String, itemsToForward: List<LightboxMediaItem>) -> Unit)?
    ) {
        _session.value = VideoPipSession(
            item = item,
            allItems = allItems.ifEmpty { listOf(item) },
            itemIndex = itemIndex.coerceAtLeast(0),
            chatTitle = chatTitle,
            chats = chats,
            savedMessagesChatId = savedMessagesChatId,
            channelShareLink = channelShareLink,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            isMuted = isMuted,
            playbackSpeed = playbackSpeed,
            isPlaying = true,
            isExpandedFromPip = false,
            onReply = onReply,
            onShowInChat = onShowInChat,
            onDelete = onDelete,
            onForwardItems = onForwardItems
        )
    }

    fun updatePlaybackPosition(positionMs: Long, durationMs: Long) {
        _session.update { current ->
            current?.copy(
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = if (durationMs > 0L) durationMs else current.durationMs
            )
        }
    }

    fun toggleMuted() {
        _session.update { current ->
            current?.copy(isMuted = !current.isMuted)
        }
    }

    fun togglePlaying() {
        _session.update { current ->
            current?.copy(isPlaying = !current.isPlaying)
        }
    }

    fun expandToFullscreen() {
        _session.update { current ->
            current?.copy(isExpandedFromPip = true)
        }
    }

    fun close() {
        _session.value = null
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun FloatingVideoPipOverlay(
    modifier: Modifier = Modifier
) {
    val pipSession by VideoPipController.session.collectAsStateWithLifecycle()

    AnimatedVisibility(
        visible = pipSession != null && pipSession?.isExpandedFromPip == false,
        enter = fadeIn(tween(180)) + scaleIn(
            initialScale = 0.72f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
        ),
        exit = fadeOut(tween(150)) + scaleOut(
            targetScale = 0.72f,
            animationSpec = tween(150)
        ),
        modifier = modifier.fillMaxSize()
    ) {
        val currentSession = pipSession ?: return@AnimatedVisibility
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            val density = LocalDensity.current
            val pipWidthDp = 176.dp
            val pipHeightDp = 238.dp
            val pipWidthPx = with(density) { pipWidthDp.toPx() }
            val pipHeightPx = with(density) { pipHeightDp.toPx() }
            val marginPx = with(density) { 12.dp.toPx() }
            val maxXPx = (constraints.maxWidth.toFloat() - pipWidthPx - marginPx).coerceAtLeast(marginPx)
            val maxYPx = (constraints.maxHeight.toFloat() - pipHeightPx - marginPx).coerceAtLeast(marginPx)

            var offsetX by remember(currentSession.item.messageId) { mutableFloatStateOf(maxXPx) }
            var offsetY by remember(currentSession.item.messageId) {
                mutableFloatStateOf(with(density) { 64.dp.toPx() }.coerceIn(marginPx, maxYPx))
            }
            LaunchedEffect(maxXPx, maxYPx) {
                offsetX = offsetX.coerceIn(marginPx, maxXPx)
                offsetY = offsetY.coerceIn(marginPx, maxYPx)
            }

            var livePlaying by remember(currentSession.item.messageId) { mutableStateOf(currentSession.isPlaying) }
            var livePosMs by remember(currentSession.item.messageId) { mutableLongStateOf(currentSession.positionMs) }
            var liveDurMs by remember(currentSession.item.messageId) { mutableLongStateOf(currentSession.durationMs) }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF0E1117),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                    .size(width = pipWidthDp, height = pipHeightDp)
                    .shadow(16.dp, RoundedCornerShape(16.dp))
                    .pointerInput(maxXPx, maxYPx) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            offsetX = (offsetX + dragAmount.x).coerceIn(marginPx, maxXPx)
                            offsetY = (offsetY + dragAmount.y).coerceIn(marginPx, maxYPx)
                        }
                    }
                    .testTag("floating_video_pip_card")
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    VideoPlayerView(
                        videoUri = currentSession.item.imageUrl,
                        storagePath = currentSession.item.storagePath,
                        modifier = Modifier.fillMaxSize(),
                        autoPlay = currentSession.isPlaying,
                        isLooping = true,
                        isMuted = currentSession.isMuted,
                        showControls = false,
                        isCircular = false,
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                        speed = currentSession.playbackSpeed,
                        trimStartMs = currentSession.item.trimStartMs,
                        trimEndMs = currentSession.item.trimEndMs,
                        initialPositionMs = currentSession.positionMs,
                        externalIsPlaying = livePlaying,
                        onPlayerStateChanged = { playing, pos, dur ->
                            livePlaying = playing
                            livePosMs = pos
                            liveDurMs = dur
                            VideoPipController.updatePlaybackPosition(pos, dur)
                        }
                    )

                    // Top controls: Expand & Close
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { VideoPipController.expandToFullscreen() },
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.56f))
                                .testTag("pip_expand_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInFull,
                                contentDescription = "Развернуть видео",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        IconButton(
                            onClick = { VideoPipController.close() },
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.56f))
                                .testTag("pip_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Закрыть мини-плеер",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Center Play/Pause overlay
                    IconButton(
                        onClick = {
                            livePlaying = !livePlaying
                            VideoPipController.togglePlaying()
                        },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.48f))
                            .testTag("pip_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (livePlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (livePlaying) "Пауза" else "Воспроизвести",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    // Bottom Mute toggle + progress bar
                    IconButton(
                        onClick = { VideoPipController.toggleMuted() },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 6.dp, bottom = 8.dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f))
                            .testTag("pip_mute_button")
                    ) {
                        Icon(
                            imageVector = if (currentSession.isMuted) Icons.AutoMirrored.Filled.VolumeMute else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (currentSession.isMuted) "Включить звук" else "Выключить звук",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    val progress = if (liveDurMs > 0L) (livePosMs.toFloat() / liveDurMs.toFloat()).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp),
                        color = Color(0xFF4BA3E3),
                        trackColor = Color.White.copy(alpha = 0.22f)
                    )
                }
            }
        }
    }
}
