package com.example.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Mode of the rightmost input action button in Telegram-style chat:
 * - VOICE: Microphone icon, records voice note
 * - VIDEO: Video Camera icon, records round video note (видеокружочек)
 */
enum class ChatInputMode {
    VOICE,
    VIDEO
}

/**
 * Interactive Telegram-style Audio/Video switcher button with:
 * - Single click / tap: Instant toggle between Microphone and Camera mode
 * - Press and hold: Starts recording (voice or round video)
 * - Release finger: Stops recording and sends the note to the chat
 * - Swipe left: Cancels recording
 */
@Composable
fun TelegramRecordActionButton(
    mode: ChatInputMode,
    isRecording: Boolean,
    onToggleMode: () -> Unit,
    onStartRecording: (ChatInputMode) -> Unit,
    onStopAndSend: (ChatInputMode) -> Unit,
    onCancelRecording: () -> Unit,
    onLockRecording: (() -> Unit)? = null,
    onStartHandsFree: ((ChatInputMode) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val currentMode by rememberUpdatedState(mode)
    val start by rememberUpdatedState(onStartRecording)
    val stop by rememberUpdatedState(onStopAndSend)
    val cancel by rememberUpdatedState(onCancelRecording)
    val lock by rememberUpdatedState(onLockRecording)
    val toggle by rememberUpdatedState(onToggleMode)

    // Pulse animation while recording
    val infiniteTransition = rememberInfiniteTransition(label = "rec_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isRecording) 1.25f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val buttonBgColor = if (isRecording) {
        Color(0xFFE53935)
    } else {
        MaterialTheme.colorScheme.primary
    }

    val actionButtonDescription = if (isRecording) {
        "Идет запись сообщения. Отпустите для отправки, смахните влево для отмены"
    } else if (mode == ChatInputMode.VIDEO) {
        "Кнопка видеокружочка. Нажмите для переключения на голос, удерживайте для записи"
    } else {
        "Кнопка голосового сообщения. Нажмите для переключения на видео, удерживайте для записи"
    }

    Box(
        modifier = modifier
            .size(46.dp)
            .scale(if (isRecording) pulseScale else 1f)
            .clip(CircleShape)
            .background(buttonBgColor)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = actionButtonDescription
                if (!isRecording) {
                    onClick(label = "Переключить режим записи") {
                        onToggleMode()
                        true
                    }
                    onStartHandsFree?.let { begin ->
                        onLongClick(label = "Начать запись без удержания") {
                            begin(mode)
                            true
                        }
                    }
                }

            }
            .pointerInput(mode) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var held = false
                    var finished = false
                    var drag = Offset.Zero
                    val holdJob = coroutineScope.launch {
                        delay(220L)
                        held = true
                        start(currentMode)
                    }
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            drag += change.position - change.previousPosition
                            if (held) change.consume()
                            when {
                                drag.x < -72.dp.toPx() -> {
                                    if (held) cancel()
                                }
                                held && lock != null && drag.y < -64.dp.toPx() -> lock?.invoke()
                                !change.pressed -> if (held) stop(currentMode) else toggle()
                                else -> continue
                            }
                            finished = true
                            break
                        }
                    } finally {
                        holdJob.cancel()
                        if (held && !finished) cancel()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = if (isRecording) "recording" else mode.name,
            transitionSpec = {
                (scaleIn(animationSpec = tween(180)) + fadeIn()) togetherWith
                        (scaleOut(animationSpec = tween(180)) + fadeOut())
            },
            label = "icon_mode_anim"
        ) { target ->
            when {
                isRecording -> {
                    Icon(
                        imageVector = if (mode == ChatInputMode.VIDEO) Icons.Filled.Videocam else Icons.Filled.Mic,
                        contentDescription = "Recording active",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                target == ChatInputMode.VIDEO.name -> {
                    Icon(
                        imageVector = Icons.Filled.Videocam,
                        contentDescription = "Video note mode (tap to switch to voice)",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = "Voice note mode (tap to switch to video)",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

/**
 * Recording indicator banner that replaces or overlays the input text field
 * during active voice or video note recording, with animated red dot, timer,
 * and slide-to-cancel chevron.
 */
@Composable
fun TelegramRecordingBar(
    mode: ChatInputMode,
    recordingSeconds: Int,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    locked: Boolean = false
) {
    val infiniteTransition = rememberInfiniteTransition(label = "red_dot_anim")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_alpha"
    )

    val slideTransition = rememberInfiniteTransition(label = "slide_anim")
    val slideOffset by slideTransition.animateFloat(
        initialValue = 0f,
        targetValue = -12f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "slide_offset"
    )

    val formattedTimer = remember(recordingSeconds) {
        val minutes = recordingSeconds / 60
        val seconds = recordingSeconds % 60
        String.format("%02d:%02d", minutes, seconds)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Red recording indicator dot
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(Color(0xFFE53935).copy(alpha = dotAlpha))
        )
        
        Spacer(Modifier.width(8.dp))

        // Timer
        Text(
            text = formattedTimer,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            ),
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(Modifier.width(16.dp))

        // Slide to cancel / instruction indicator
        Row(
            modifier = Modifier
                .weight(1f)
                .offset(x = slideOffset.dp)
                .clickable { onCancel() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = when {
                    locked -> "Запись без удержания"
                    mode == ChatInputMode.VIDEO -> "Отпустите для отправки"
                    else -> "← отмена   ↑ запись без удержания"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }

        // Cancel trash button
        IconButton(
            onClick = onCancel,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = "Отменить запись",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TelegramRoundVideoBubble(
    messageId: String,
    source: String?,
    storagePath: String?,
    thumbnail: String?,
    durationText: String,
    timestamp: Long,
    isMe: Boolean,
    isDelivered: Boolean,
    isRead: Boolean,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onOpenViewer: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val frame by produceState<android.graphics.Bitmap?>(null, messageId, source, storagePath, thumbnail) {
        value = null
        value = com.example.media.ChatVideoTransferManager.extractFrameBitmap(
            context, "note_$messageId", source, storagePath, thumbnail
        )
    }
    val videoAccessibilityLabel = remember(durationText, isMe, isDelivered, isRead) {
        buildString {
            if (isMe) append("Вы: ") else append("Собеседник: ")
            append("Видеокружок. ")
            if (durationText.isNotBlank()) append("Длительность $durationText. ")

            if (isMe) {
                if (isRead) append("Прочитано. ")
                else if (isDelivered) append("Доставлено. ")
                else append("В очереди. ")
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .size(210.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = videoAccessibilityLabel
                    role = Role.Button
                    if (isSelectionMode) {
                        selected = isSelected
                        role = Role.Checkbox
                    }
                }
                .combinedClickable(
                    onClick = {
                        if (isSelectionMode) {
                            onToggleSelect?.invoke()
                        } else {
                            onOpenViewer?.invoke()
                        }
                    },
                    onClickLabel = if (isSelectionMode) "Выбрать видеосообщение" else "Воспроизвести видеосообщение",
                    onLongClick = {
                        onLongClick?.invoke()
                    },
                    onLongClickLabel = "Действия с видеосообщением"
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(200.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                frame?.let {
                    Image(it.asImageBitmap(), null, Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                }
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White,
                    modifier = Modifier.size(52.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(10.dp))
                if (durationText.isNotBlank()) {
                    Text(
                        durationText, color = Color.White, fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(horizontal = 8.dp)
                    )
                }
            }
            Row(
                Modifier.align(if (isMe) Alignment.BottomStart else Alignment.BottomEnd)
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(formatTime(timestamp), style = MaterialTheme.typography.labelSmall)
                if (isMe) Icon(
                    if (isRead || isDelivered) Icons.Filled.DoneAll else Icons.Filled.Schedule,
                    if (isRead) "Прочитано" else if (isDelivered) "Доставлено" else "В очереди",
                    Modifier.size(14.dp), tint = if (isRead) MaterialTheme.colorScheme.primary else LocalContentColor.current
                )
            }

            // Selection Checkmark Badge
            if (isSelectionMode) {
                Surface(
                    shape = CircleShape,
                    color = if (isSelected) Color(0xFF4CAF50) else Color.Black.copy(alpha = 0.6f),
                    border = BorderStroke(2.dp, if (isSelected) Color(0xFF4CAF50) else Color.White.copy(alpha = 0.8f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(28.dp)
                ) {
                    if (isSelected) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Выбрано",
                            tint = Color.White,
                            modifier = Modifier.padding(4.dp)
                        )
                    }
                }
            }

        }
    }
}

/**
 * Dedicated Interactive Video Note (Кружочек) Full Viewer Dialog!
 * Displays the video circle in a prominent enlarged view with full playback controls,
 * speed multiplier, scrub bar, audio volume, and quick action options.
 */
@Composable
fun TelegramVideoNoteViewerDialog(
    senderName: String,
    durationText: String,
    timestamp: Long,
    videoUri: String? = null,
    onDismiss: () -> Unit,
    onReply: (() -> Unit)? = null,
    onForward: (() -> Unit)? = null
) {
    FullScreenVideoPlayerDialog(
        videoUri = videoUri,
        senderName = senderName,
        timestamp = timestamp,
        durationText = durationText,
        isCircular = true,
        onDismiss = onDismiss,
        onReply = onReply,
        onForward = onForward
    )
}

private val timeFormatter = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
private fun formatTime(timestamp: Long): String {
    return timeFormatter.format(java.util.Date(timestamp))
}
