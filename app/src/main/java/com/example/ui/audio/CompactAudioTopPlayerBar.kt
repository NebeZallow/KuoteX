package com.example.ui.audio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val audioTopTimeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
private val audioTopDateTimeFormat = SimpleDateFormat("d MMM 'в' HH:mm", Locale("ru"))

internal fun formatAudioTopBarDate(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
    val dayDiff = now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR)
    val timeStr = audioTopTimeFormat.format(Date(timestamp))
    return when {
        sameYear && dayDiff == 0 -> "сегодня в $timeStr"
        sameYear && dayDiff == 1 -> "вчера в $timeStr"
        else -> audioTopDateTimeFormat.format(Date(timestamp))
    }
}

/**
 * Compact Telegram-style top mini-player bar directly below the chat header.
 * - Voice note mode: `[|| / ▶]` `Вы вчера в 15:11` `[1X/1.5X/2X]` `[×]`
 * - Audio file mode: `[|| / ▶]` `<artist> - <title>` `[×]` (tap opens expanded player sheet)
 */
@Composable
fun CompactAudioTopPlayerBar(
    controller: ChatAudioPlayerController,
    onJumpToMessage: (String) -> Unit,
    onOpenExpandedPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val active = state.activeItem

    AnimatedVisibility(
        visible = active != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        if (active == null) return@AnimatedVisibility
        val accentBlue = Color(0xFF60A5FA)
        val isBoostedSpeed = state.speed >= 1.4f

        Surface(
            color = Color(0xFF1F2432).copy(alpha = 0.96f),
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .testTag("audio_top_player_bar")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable {
                            if (active.isVoiceNote) {
                                onJumpToMessage(active.messageId)
                            } else {
                                onOpenExpandedPlayer()
                            }
                        }
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = controller::togglePlayPause,
                        modifier = Modifier.testTag("audio_top_play_pause")
                    ) {
                        if (state.isBuffering && state.positionMs == 0L) {
                            CircularProgressIndicator(
                                color = accentBlue,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (state.isPlaying) "Пауза" else "Воспроизвести",
                                tint = accentBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    if (active.isVoiceNote) {
                        val authorLabel = if (active.isMe) "Вы" else active.senderName.ifBlank { "Собеседник" }
                        val whenLabel = remember(active.timestamp) { formatAudioTopBarDate(active.timestamp) }
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) {
                                    append(authorLabel)
                                }
                                if (whenLabel.isNotBlank()) {
                                    withStyle(SpanStyle(color = Color.White.copy(alpha = 0.62f))) {
                                        append(" $whenLabel")
                                    }
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        // Speed toggle chip (1X / 1.5X / 2X) with blue accent border when > 1X
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = controller::cycleSpeed)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("audio_top_speed_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isBoostedSpeed) accentBlue.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(
                                    width = 1.2.dp,
                                    color = if (isBoostedSpeed) accentBlue else Color.White.copy(alpha = 0.36f)
                                )
                            ) {
                                Text(
                                    text = formatAudioSpeedLabel(state.speed),
                                    color = if (isBoostedSpeed) accentBlue else Color.White.copy(alpha = 0.88f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) {
                                    append(active.displayArtist)
                                }
                                withStyle(SpanStyle(color = Color.White.copy(alpha = 0.72f))) {
                                    append(" - ${active.displayTitle}")
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 4.dp)
                        )
                    }

                    IconButton(
                        onClick = controller::stop,
                        modifier = Modifier.testTag("audio_top_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Закрыть плеер",
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Thin progress strip along the bottom edge of the mini-player
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(Color.White.copy(alpha = 0.08f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(state.progress.coerceIn(0f, 1f))
                            .background(accentBlue)
                    )
                }
            }
        }
    }
}

/**
 * Dark Telegram-style bottom toast pill shown when changing playback speed (1X / 1.5X / 2X).
 */
@Composable
fun AudioSpeedToastPill(
    speed: Float,
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
        modifier = modifier
    ) {
        Surface(
            color = Color(0xFF1F2330).copy(alpha = 0.96f),
            shape = RoundedCornerShape(14.dp),
            shadowElevation = 8.dp,
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clickable(onClick = onDismiss)
                .testTag("audio_speed_toast_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.White.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = formatAudioSpeedLabel(speed),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = message.orEmpty(),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
