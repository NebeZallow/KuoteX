package com.example.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Compact dark Telegram-style audio player modal sheet opened by tapping the top audio mini-player bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompactAudioPlayerSheet(
    controller: ChatAudioPlayerController,
    onDismiss: () -> Unit,
    onOpenMenu: (ChatAudioItem) -> Unit
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val active = state.activeItem ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var isScrubbing by remember(active.messageId) { mutableStateOf(false) }
    var scrubFraction by remember(active.messageId) { mutableFloatStateOf(0f) }

    val durationMs = state.durationMs.coerceAtLeast(active.durationMs)
    val displayedFraction = if (isScrubbing) scrubFraction else state.progress.coerceIn(0f, 1f)
    val displayedPosMs = if (isScrubbing && durationMs > 0L) {
        (durationMs * scrubFraction).toLong()
    } else {
        state.positionMs
    }
    val accentBlue = Color(0xFF60A5FA)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1D2230),
        contentColor = Color.White,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.25f)) },
        modifier = Modifier.testTag("compact_audio_player_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            // Top bar: close | title/artist | more menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("audio_sheet_close")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Свернуть плеер",
                        tint = Color.White.copy(alpha = 0.78f)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = active.displayTitle,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = active.displayArtist,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = { onOpenMenu(active) },
                    modifier = Modifier.testTag("audio_sheet_more")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "Меню аудио",
                        tint = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Seek slider
            Slider(
                value = displayedFraction,
                onValueChange = { value ->
                    isScrubbing = true
                    scrubFraction = value
                },
                onValueChangeFinished = {
                    controller.seekToFraction(scrubFraction)
                    isScrubbing = false
                },
                enabled = durationMs > 0L,
                colors = SliderDefaults.colors(
                    thumbColor = accentBlue,
                    activeTrackColor = accentBlue,
                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("audio_sheet_slider")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatAudioTrackTimer(displayedPosMs),
                    color = accentBlue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (durationMs > 0L) formatAudioTrackTimer(durationMs) else "0:00",
                    color = Color.White.copy(alpha = 0.60f),
                    fontSize = 12.sp
                )
            }

            Spacer(Modifier.height(14.dp))

            // Playback controls: repeat | previous | play-pause | next | speed
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = controller::toggleRepeatMode,
                    modifier = Modifier.testTag("audio_sheet_repeat")
                ) {
                    val isRepeatActive = state.repeatMode != AudioRepeatMode.OFF
                    Icon(
                        imageVector = if (state.repeatMode == AudioRepeatMode.ONE) {
                            Icons.Filled.RepeatOne
                        } else {
                            Icons.Filled.Repeat
                        },
                        contentDescription = when (state.repeatMode) {
                            AudioRepeatMode.OFF -> "Повтор выключен"
                            AudioRepeatMode.ALL -> "Повторять все"
                            AudioRepeatMode.ONE -> "Повторять трек"
                        },
                        tint = if (isRepeatActive) accentBlue else Color.White.copy(alpha = 0.60f),
                        modifier = Modifier.size(24.dp)
                    )
                }

                IconButton(
                    onClick = controller::skipPrevious,
                    enabled = state.canSkipPlaylist || state.positionMs > 3000L,
                    modifier = Modifier.testTag("audio_sheet_prev")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = "Предыдущий трек",
                        tint = if (state.canSkipPlaylist || state.positionMs > 3000L) Color.White else Color.White.copy(alpha = 0.30f),
                        modifier = Modifier.size(32.dp)
                    )
                }

                Surface(
                    onClick = controller::togglePlayPause,
                    shape = CircleShape,
                    color = accentBlue,
                    modifier = Modifier
                        .size(60.dp)
                        .testTag("audio_sheet_play_pause")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (state.isBuffering && state.positionMs == 0L) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(26.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (state.isPlaying) "Пауза" else "Воспроизвести",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = controller::skipNext,
                    enabled = state.canSkipPlaylist,
                    modifier = Modifier.testTag("audio_sheet_next")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Следующий трек",
                        tint = if (state.canSkipPlaylist) Color.White else Color.White.copy(alpha = 0.30f),
                        modifier = Modifier.size(32.dp)
                    )
                }

                TextButton(
                    onClick = controller::cycleSpeed,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (state.speed >= 1.4f) accentBlue.copy(alpha = 0.16f) else Color.Transparent
                        )
                        .testTag("audio_sheet_speed")
                ) {
                    Text(
                        text = formatAudioSpeedLabel(state.speed),
                        color = if (state.speed >= 1.4f) accentBlue else Color.White.copy(alpha = 0.80f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
