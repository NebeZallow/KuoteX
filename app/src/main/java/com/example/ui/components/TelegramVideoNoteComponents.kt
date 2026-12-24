package com.example.ui.components

import android.view.LayoutInflater
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.media.ChatVideoTransferManager
import com.example.media.VideoDownloadState
import com.example.ui.videonote.VideoNotePlaybackController
import com.example.ui.videonote.formatVideoNoteTimer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
 * - Swipe up: Locks recording hands-free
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
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(Color(0xFFE53935).copy(alpha = dotAlpha))
        )

        Spacer(Modifier.width(8.dp))

        Text(
            text = formattedTimer,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            ),
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(Modifier.width(16.dp))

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

        IconButton(onClick = onCancel) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = "Отменить запись",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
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
    isPinned: Boolean = false,
    reaction: String? = null,
    senderName: String = "",
    trimStartMs: Long = 0L,
    trimEndMs: Long = 0L,
    defaultMuted: Boolean = false,
    playbackController: VideoNotePlaybackController? = null,
    onToggleSelect: (() -> Unit)? = null,
    onOpenViewer: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onSwipeReply: (() -> Unit)? = null,
    onReactionClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stateKey = "note_$messageId"

    val downloadStates by ChatVideoTransferManager.downloadStates.collectAsStateWithLifecycle()
    val downloadState = downloadStates[stateKey]

    val playbackState by (playbackController?.state?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(null) })
    val isThisActive = playbackState?.activeMessageId == messageId
    val isThisPlaying = isThisActive && (playbackState?.isPlaying == true)
    val isThisMuted = isThisActive && (playbackState?.isMuted == true)
    val isFirstFrameReady = isThisActive && (playbackState?.isFirstFrameRendered == true)
    val playbackProgress = if (isThisActive) (playbackState?.progress ?: 0f) else 0f

    // Always decode embedded thumbnail immediately so recipients never see a blank black circle.
    val initialThumb = remember(messageId, thumbnail) {
        ChatVideoTransferManager.decodeThumbnailBitmap(stateKey, thumbnail)
    }
    val frame by produceState<android.graphics.Bitmap?>(
        initialValue = initialThumb,
        messageId, source, storagePath, thumbnail, downloadState
    ) {
        if (initialThumb != null) value = initialThumb
        val extracted = ChatVideoTransferManager.extractFrameBitmap(
            context, stateKey, source, storagePath, thumbnail
        )
        if (extracted != null) value = extracted
    }

    // Automatically pre-cache remote video notes for instant playback on recipient devices
    LaunchedEffect(messageId, source, storagePath) {
        if (ChatVideoTransferManager.findExistingLocalOrCachedFile(context, source, storagePath) == null &&
            (ChatVideoTransferManager.isRemoteVideoUrl(source) || !storagePath.isNullOrBlank())
        ) {
            ChatVideoTransferManager.ensureVideoCached(context, stateKey, source, storagePath)
        }
    }

    // Horizontal swipe-to-reply gesture state
    val density = LocalDensity.current
    val replyThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }
    var swipeOffsetPx by remember { mutableFloatStateOf(0f) }
    val animatedSwipeX by animateFloatAsState(
        targetValue = swipeOffsetPx,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "video_note_swipe"
    )

    val displayedDuration = remember(isThisActive, playbackState?.remainingMs, durationText) {
        if (isThisActive && (playbackState?.durationMs ?: 0L) > 0L) {
            formatVideoNoteTimer(playbackState?.remainingMs ?: 0L)
        } else {
            normalizeDurationText(durationText)
        }
    }

    val videoAccessibilityLabel = remember(durationText, isMe, isDelivered, isRead, isThisActive, isThisMuted) {
        buildString {
            if (isMe) append("Вы: ") else append("Собеседник: ")
            append("Видеокружок. ")
            if (durationText.isNotBlank()) append("Длительность $durationText. ")
            if (isThisActive) {
                append(if (isThisMuted) "Воспроизводится без звука. " else "Воспроизводится со звуком. ")
            }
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
            .padding(vertical = 4.dp)
            .pointerInput(onSwipeReply, isSelectionMode) {
                if (onSwipeReply == null || isSelectionMode) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (kotlin.math.abs(swipeOffsetPx) >= replyThresholdPx) {
                            onSwipeReply()
                        }
                        swipeOffsetPx = 0f
                    },
                    onDragCancel = { swipeOffsetPx = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        val next = swipeOffsetPx + dragAmount
                        swipeOffsetPx = if (isMe) next.coerceIn(-replyThresholdPx * 1.25f, 0f)
                        else next.coerceIn(0f, replyThresholdPx * 1.25f)
                    }
                )
            },
        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
        ) {
            // Swipe reply indicator icon revealed behind bubble
            if (kotlin.math.abs(animatedSwipeX) > 6f) {
                val fraction = (kotlin.math.abs(animatedSwipeX) / replyThresholdPx).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .align(if (isMe) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 10.dp)
                        .size(36.dp)
                        .scale(0.6f + 0.4f * fraction)
                        .alpha(fraction)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.48f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Reply,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(if (isMe) Alignment.CenterEnd else Alignment.CenterStart)
                    .offset { IntOffset(animatedSwipeX.roundToInt(), 0) }
                    .width(232.dp)
                    .wrapContentHeight()
            ) {
                // Main circular video container
                Box(
                    modifier = Modifier
                        .align(if (isMe) Alignment.CenterEnd else Alignment.CenterStart)
                        .size(214.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF23293A), Color(0xFF141824))
                            )
                        )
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
                                } else if (playbackController != null) {
                                    playbackController.onNoteTapped(
                                        messageId = messageId,
                                        source = source,
                                        storagePath = storagePath,
                                        senderName = senderName,
                                        isMe = isMe,
                                        timestamp = timestamp,
                                        trimStartMs = trimStartMs,
                                        trimEndMs = trimEndMs,
                                        defaultMuted = defaultMuted
                                    )
                                } else {
                                    onOpenViewer?.invoke()
                                }
                            },
                            onClickLabel = when {
                                isSelectionMode -> "Выбрать видеосообщение"
                                isThisActive && isThisMuted -> "Включить звук"
                                isThisActive -> "Выключить звук"
                                else -> "Воспроизвести видеосообщение"
                            },
                            onLongClick = { onLongClick?.invoke() },
                            onLongClickLabel = "Действия с видеосообщением"
                        )
                        .testTag("video_note_bubble_$messageId"),
                    contentAlignment = Alignment.Center
                ) {
                    // Thumbnail preview underneath video player so first frames are never black
                    frame?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }

                    // Active inline ExoPlayer using TextureView so it clips cleanly to CircleShape
                    if (isThisActive && playbackController?.player != null) {
                        val playerInstance = playbackController.player
                        val videoAlpha by animateFloatAsState(
                            targetValue = if (isFirstFrameReady) 1f else 0f,
                            animationSpec = tween(180),
                            label = "video_note_first_frame_fade"
                        )
                        AndroidView(
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(videoAlpha),
                            factory = { ctx ->
                                (LayoutInflater.from(ctx)
                                    .inflate(R.layout.round_video_player, null) as PlayerView).apply {
                                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    player = playerInstance
                                }
                            },
                            update = { view ->
                                if (view.player !== playerInstance) {
                                    view.player = playerInstance
                                }
                            }
                        )
                    }

                    // Center status icon: download ring, buffering spinner, or subtle play icon when idle
                    when {
                        downloadState is VideoDownloadState.Downloading -> {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.52f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    progress = { downloadState.progress.coerceIn(0.05f, 1f) },
                                    color = Color.White,
                                    trackColor = Color.White.copy(alpha = 0.25f),
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        }
                        isThisActive && playbackState?.isBuffering == true && !isFirstFrameReady -> {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        isThisActive && playbackState?.hasError == true -> {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .clickable {
                                        scope.launch {
                                            ChatVideoTransferManager.ensureVideoCached(
                                                context, stateKey, source, storagePath
                                            )
                                            playbackController?.onNoteTapped(
                                                messageId = messageId,
                                                source = source,
                                                storagePath = storagePath,
                                                senderName = senderName,
                                                isMe = isMe,
                                                timestamp = timestamp,
                                                trimStartMs = trimStartMs,
                                                trimEndMs = trimEndMs,
                                                defaultMuted = defaultMuted
                                            )
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Refresh,
                                    contentDescription = "Повторить загрузку",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        !isThisActive -> {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.42f))
                                    .padding(10.dp)
                            )
                        }
                    }

                    // White circular progress arc while active (matches screenshot 2 & 3)
                    if (isThisActive) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                            val strokeW = 3.2.dp.toPx()
                            val inset = strokeW / 2f
                            drawArc(
                                color = Color.White,
                                startAngle = -90f,
                                sweepAngle = (360f * playbackProgress).coerceAtLeast(3f),
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - strokeW, size.height - strokeW),
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                        }
                    }

                    // Subtle mute icon indicator when tapped to mute during playback
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isThisActive && isThisMuted,
                        enter = fadeIn() + scaleIn(),
                        exit = fadeOut() + scaleOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.56f))
                                .testTag("video_note_muted_badge"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                                contentDescription = "Без звука",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Selection Checkmark Badge
                    if (isSelectionMode) {
                        Surface(
                            shape = CircleShape,
                            color = if (isSelected) Color(0xFF4CAF50) else Color.Black.copy(alpha = 0.6f),
                            border = BorderStroke(
                                2.dp,
                                if (isSelected) Color(0xFF4CAF50) else Color.White.copy(alpha = 0.8f)
                            ),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(14.dp)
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

                // Bottom-left duration pill with animated equalizer bars (playing) or dot (idle)
                if (displayedDuration.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.58f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 6.dp, bottom = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = displayedDuration,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (isThisPlaying) {
                                VideoNoteEqualizerBars()
                            } else {
                                Box(
                                    Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.90f))
                                )
                            }
                        }
                    }
                }

                // Bottom-right timestamp + read checkmarks + pin indicator
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black.copy(alpha = 0.52f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 6.dp, bottom = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (isPinned) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = "Закреплено",
                                modifier = Modifier.size(11.dp),
                                tint = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        Text(
                            text = formatTime(timestamp),
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 11.sp
                        )
                        if (isMe) {
                            Icon(
                                imageVector = if (isRead || isDelivered) Icons.Filled.DoneAll else Icons.Filled.Schedule,
                                contentDescription = if (isRead) "Прочитано" else if (isDelivered) "Доставлено" else "В очереди",
                                modifier = Modifier.size(14.dp),
                                tint = if (isRead) Color(0xFF60A5FA) else Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }

        // Floating reaction pill beneath the video circle
        if (!reaction.isNullOrBlank()) {
            val emojis = remember(reaction) { reaction.split(" ").filter { it.isNotBlank() } }
            Row(
                modifier = Modifier
                    .padding(top = 4.dp, end = if (isMe) 10.dp else 0.dp, start = if (isMe) 0.dp else 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                emojis.forEach { emoji ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF232635).copy(alpha = 0.92f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onReactionClick?.invoke(emoji) }
                            .testTag("video_note_reaction_badge_$emoji")
                    ) {
                        Text(
                            text = emoji,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoNoteEqualizerBars() {
    val transition = rememberInfiniteTransition(label = "vn_eq")
    val h1 by transition.animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(340), RepeatMode.Reverse), label = "eq1"
    )
    val h2 by transition.animateFloat(
        initialValue = 0.9f, targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(280), RepeatMode.Reverse), label = "eq2"
    )
    val h3 by transition.animateFloat(
        initialValue = 0.45f, targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(390), RepeatMode.Reverse), label = "eq3"
    )
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
        modifier = Modifier.height(10.dp)
    ) {
        listOf(h1, h2, h3).forEach { frac ->
            Box(
                Modifier
                    .width(2.dp)
                    .fillMaxHeight(frac)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Color.White)
            )
        }
    }
}

private fun normalizeDurationText(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val parts = trimmed.split(":")
    return if (parts.size == 2 && parts[0].length == 1) {
        "0${parts[0]}:${parts[1]}"
    } else trimmed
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
