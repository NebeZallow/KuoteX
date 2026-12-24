package com.example.ui.audio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.media.ChatFileTransferManager
import com.example.media.FileDownloadState

/**
 * Telegram-style voice message bubble content:
 * - White circle play/pause button (shows download arrow before first cache, spinner while downloading)
 * - Scrubbable horizontal waveform filling bright left-to-right during playback
 * - Pre-playback duration timer (`00:17 •`) transitioning to live elapsed time (`00:05 •`)
 */
@Composable
fun VoiceMessageBubbleContent(
    item: ChatAudioItem,
    playlist: List<ChatAudioItem>,
    controller: ChatAudioPlayerController,
    isMe: Boolean,
    isSelectionMode: Boolean,
    onSelectionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playerState by controller.state.collectAsStateWithLifecycle()
    val downloadStates by ChatFileTransferManager.downloadStates.collectAsState()
    val downloadState = downloadStates[item.stateKey]
    val isDownloading = downloadState is FileDownloadState.Downloading
    val downloadProgress = (downloadState as? FileDownloadState.Downloading)?.progress ?: 0f

    var cachedFile by remember(item.messageId, item.sourceUrl, item.localUri, item.storagePath) {
        mutableStateOf(
            ChatFileTransferManager.findExistingLocalOrCachedFile(
                context = context,
                fileUrl = item.sourceUrl,
                localUri = item.localUri,
                storagePath = item.storagePath,
                fileName = item.effectiveFileName
            )
        )
    }
    LaunchedEffect(downloadState) {
        if (downloadState is FileDownloadState.Ready) {
            cachedFile = downloadState.localFile
        }
    }
    LaunchedEffect(item.messageId, cachedFile) {
        if (item.durationMs <= 0L && cachedFile != null) {
            controller.probeLocalDurationIfNeeded(item)
        }
    }

    val isActive = playerState.activeMessageId == item.messageId
    val isPlaying = isActive && playerState.isPlaying
    val isBuffering = isActive && playerState.isBuffering && playerState.positionMs == 0L
    val totalDurationMs = if (isActive && playerState.durationMs > 0L) {
        playerState.durationMs
    } else {
        playerState.probedDurations[item.messageId] ?: item.durationMs
    }
    val displayedMs = if (isActive && (playerState.positionMs > 0L || playerState.isPlaying)) {
        playerState.positionMs
    } else {
        totalDurationMs
    }
    val progress = if (isActive) playerState.progress.coerceIn(0f, 1f) else 0f

    val circleBg = if (isMe) Color.White else MaterialTheme.colorScheme.primary
    val circleIconTint = if (isMe) Color(0xFF8B5CF6) else MaterialTheme.colorScheme.onPrimary
    val activeWaveColor = if (isMe) Color.White else MaterialTheme.colorScheme.primary
    val inactiveWaveColor = if (isMe) Color.White.copy(alpha = 0.42f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
    val timerTextColor = if (isMe) Color.White.copy(alpha = 0.90f) else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier
            .widthIn(min = 212.dp, max = 278.dp)
            .padding(vertical = 2.dp)
            .testTag("voice_bubble_${item.messageId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // White circular action button (download arrow / spinner / play / pause)
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(44.dp)
                .clip(CircleShape)
                .background(circleBg)
                .clickable {
                    if (isSelectionMode) onSelectionClick()
                    else controller.playOrToggle(item, playlist)
                }
                .testTag("voice_play_button_${item.messageId}"),
            contentAlignment = Alignment.Center
        ) {
            when {
                isDownloading || isBuffering -> {
                    CircularProgressIndicator(
                        progress = { if (isDownloading) downloadProgress.coerceIn(0.08f, 1f) else 0.35f },
                        color = circleIconTint,
                        trackColor = circleIconTint.copy(alpha = 0.22f),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp)
                    )
                }
                isPlaying -> {
                    Icon(
                        imageVector = Icons.Filled.Pause,
                        contentDescription = "Пауза",
                        tint = circleIconTint,
                        modifier = Modifier.size(24.dp)
                    )
                }
                cachedFile == null && !isActive -> {
                    Icon(
                        imageVector = Icons.Filled.ArrowDownward,
                        contentDescription = "Скачать и воспроизвести",
                        tint = circleIconTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Воспроизвести",
                        tint = circleIconTint,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            // Scrubbable waveform bars
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .pointerInput(item.messageId, isSelectionMode) {
                        detectTapGestures { offset ->
                            if (isSelectionMode) {
                                onSelectionClick()
                            } else {
                                val fraction = if (size.width > 0) {
                                    (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                } else 0f
                                controller.seekToFractionForMessage(item.messageId, fraction, item, playlist)
                            }
                        }
                    }
                    .testTag("voice_waveform_${item.messageId}"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val bars = item.waveformBars
                    if (bars.isEmpty()) return@Canvas
                    val count = bars.size
                    val gap = 2.dp.toPx()
                    val totalGap = gap * (count - 1).coerceAtLeast(0)
                    val barW = ((size.width - totalGap) / count.toFloat()).coerceAtLeast(1.8.dp.toPx())
                    val centerY = size.height / 2f
                    val maxBarH = size.height * 0.86f
                    val minBarH = 2.8.dp.toPx()

                    bars.forEachIndexed { idx, amp ->
                        val x = idx * (barW + gap)
                        val barH = (minBarH + (maxBarH - minBarH) * amp).coerceAtLeast(minBarH)
                        val barCenterFraction = (idx + 0.5f) / count.toFloat()
                        val filled = isActive && barCenterFraction <= progress
                        drawRoundRect(
                            color = if (filled) activeWaveColor else inactiveWaveColor,
                            topLeft = Offset(x, centerY - barH / 2f),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            // Pre-playback duration / live elapsed timer with unread dot like Telegram (`00:17 •`)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = if (totalDurationMs > 0L || displayedMs > 0L) formatVoiceTimer(displayedMs) else "00:00",
                    color = timerTextColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.testTag("voice_timer_${item.messageId}")
                )
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(timerTextColor.copy(alpha = if (isActive && isPlaying) 0.55f else 0.9f))
                )
            }
        }
    }
}

/**
 * Telegram-style audio file bubble content:
 * - White circular play/pause button (with corner `↓` badge if not cached yet, spinner while downloading)
 * - Bold title + artist subtitle (replaced by interactive seek slider when active)
 * - Pre-playback duration timer (`0:00 / 3:44` -> live `0:41 / 3:44`)
 * - Top-right `⋮` button opening the modular audio action sheet
 */
@Composable
fun AudioFileBubbleContent(
    item: ChatAudioItem,
    playlist: List<ChatAudioItem>,
    controller: ChatAudioPlayerController,
    isMe: Boolean,
    isSelectionMode: Boolean,
    onSelectionClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playerState by controller.state.collectAsStateWithLifecycle()
    val downloadStates by ChatFileTransferManager.downloadStates.collectAsState()
    val downloadState = downloadStates[item.stateKey]
    val isDownloading = downloadState is FileDownloadState.Downloading
    val downloadProgress = (downloadState as? FileDownloadState.Downloading)?.progress ?: 0f

    var cachedFile by remember(item.messageId, item.sourceUrl, item.localUri, item.storagePath) {
        mutableStateOf(
            ChatFileTransferManager.findExistingLocalOrCachedFile(
                context = context,
                fileUrl = item.sourceUrl,
                localUri = item.localUri,
                storagePath = item.storagePath,
                fileName = item.effectiveFileName
            )
        )
    }
    LaunchedEffect(downloadState) {
        if (downloadState is FileDownloadState.Ready) {
            cachedFile = downloadState.localFile
        }
    }
    LaunchedEffect(item.messageId, cachedFile) {
        if (item.durationMs <= 0L && cachedFile != null) {
            controller.probeLocalDurationIfNeeded(item)
        }
    }

    val isActive = playerState.activeMessageId == item.messageId
    val isPlaying = isActive && playerState.isPlaying
    val isBuffering = isActive && playerState.isBuffering && playerState.positionMs == 0L
    val totalDurationMs = if (isActive && playerState.durationMs > 0L) {
        playerState.durationMs
    } else {
        playerState.probedDurations[item.messageId] ?: item.durationMs
    }
    val currentMs = if (isActive) playerState.positionMs else 0L

    var isScrubbing by remember(item.messageId) { mutableStateOf(false) }
    var scrubFraction by remember(item.messageId) { mutableFloatStateOf(0f) }
    val sliderFraction = if (isScrubbing) scrubFraction else if (isActive) playerState.progress.coerceIn(0f, 1f) else 0f

    val circleBg = if (isMe) Color.White else MaterialTheme.colorScheme.primary
    val circleIconTint = if (isMe) Color(0xFF7C3AED) else MaterialTheme.colorScheme.onPrimary
    val primaryText = if (isMe) Color.White else MaterialTheme.colorScheme.onSurface
    val secondaryText = if (isMe) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .widthIn(min = 236.dp, max = 286.dp)
            .testTag("audio_bubble_${item.messageId}")
    ) {
        if (item.viaInlineSounds) {
            Text(
                text = "via @sounds",
                color = if (isMe) Color.White.copy(alpha = 0.80f) else MaterialTheme.colorScheme.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            // Play/pause circle with subtle download badge when uncached
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(46.dp)
                    .clickable {
                        if (isSelectionMode) onSelectionClick()
                        else controller.playOrToggle(item, playlist)
                    }
                    .testTag("audio_play_button_${item.messageId}"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(circleBg),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isDownloading || isBuffering -> {
                            CircularProgressIndicator(
                                progress = { if (isDownloading) downloadProgress.coerceIn(0.08f, 1f) else 0.35f },
                                color = circleIconTint,
                                trackColor = circleIconTint.copy(alpha = 0.22f),
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        isPlaying -> {
                            Icon(
                                imageVector = Icons.Filled.Pause,
                                contentDescription = "Пауза",
                                tint = circleIconTint,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Воспроизвести",
                                tint = circleIconTint,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
                if (cachedFile == null && !isDownloading && !isActive) {
                    Surface(
                        shape = CircleShape,
                        color = circleIconTint,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(16.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.ArrowDownward,
                                contentDescription = "Не скачано",
                                tint = Color.White,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayTitle,
                    color = primaryText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (isActive && totalDurationMs > 0L) {
                    Slider(
                        value = sliderFraction,
                        onValueChange = { value ->
                            isScrubbing = true
                            scrubFraction = value
                        },
                        onValueChangeFinished = {
                            controller.seekToFraction(scrubFraction)
                            isScrubbing = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = primaryText,
                            activeTrackColor = primaryText,
                            inactiveTrackColor = primaryText.copy(alpha = 0.30f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .testTag("audio_seek_slider_${item.messageId}")
                    )
                } else {
                    Text(
                        text = if (isDownloading) "Загрузка ${(downloadProgress * 100).toInt()}%" else item.displayArtist,
                        color = secondaryText,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val timerText = if (totalDurationMs > 0L) {
                    val displayedCurrent = if (isScrubbing) (totalDurationMs * scrubFraction).toLong() else currentMs
                    "${formatAudioTrackTimer(displayedCurrent)} / ${formatAudioTrackTimer(totalDurationMs)}"
                } else if (isActive && currentMs > 0L) {
                    formatAudioTrackTimer(currentMs)
                } else {
                    "0:00"
                }

                Text(
                    text = timerText,
                    color = secondaryText.copy(alpha = 0.90f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier.testTag("audio_timer_${item.messageId}")
                )
            }

            if (!isSelectionMode) {
                IconButton(
                    onClick = onMoreClick,
                    modifier = Modifier.testTag("audio_more_button_${item.messageId}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Меню аудио",
                        tint = primaryText.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
