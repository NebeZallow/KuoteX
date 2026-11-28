package com.example.ui.call

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.formatDuration
import com.example.webrtc.ActiveCallUiState
import com.example.webrtc.CallConnectionState
import com.example.webrtc.CallManager
import com.example.webrtc.FirestoreCallDoc
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Draggable Floating Call Overlay rendered above ChatScreen and the rest of the app
 * when an active WebRTC call is minimized.
 */
@Composable
fun FloatingCallOverlay(
    callState: ActiveCallUiState,
    callManager: CallManager,
    onExpand: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    val isVideoLayout = callState.isVideo || callState.hasRemoteVideoTrack || callState.isLocalVideoEnabled
    val cardWidthDp = if (isVideoLayout) 186.dp else 232.dp
    val cardHeightDp = if (isVideoLayout) 256.dp else 124.dp

    val infiniteTransition = rememberInfiniteTransition(label = "floating_call_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .zIndex(140f)
    ) {
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val cardWidthPx = with(density) { cardWidthDp.toPx() }
        val cardHeightPx = with(density) { cardHeightDp.toPx() }
        val marginPx = with(density) { 12.dp.toPx() }
        val topMarginPx = with(density) { 72.dp.toPx() }
        val bottomMarginPx = with(density) { 88.dp.toPx() }

        val minX = marginPx
        val maxX = (maxWidthPx - cardWidthPx - marginPx).coerceAtLeast(minX)
        val minY = topMarginPx
        val maxY = (maxHeightPx - cardHeightPx - bottomMarginPx).coerceAtLeast(minY)

        val offsetX = remember { Animatable(maxX) }
        val offsetY = remember { Animatable(minY + with(density) { 24.dp.toPx() }) }

        LaunchedEffect(maxX, maxY) {
            offsetX.snapTo(offsetX.value.coerceIn(minX, maxX))
            offsetY.snapTo(offsetY.value.coerceIn(minY, maxY))
        }

        var isDragging by remember { mutableStateOf(false) }
        val dragScale by animateFloatAsState(
            targetValue = if (isDragging) 1.04f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "floating_call_drag_scale"
        )

        val statusLabel = when (callState.connectionState) {
            CallConnectionState.INITIALIZING -> stringResource(R.string.call_connecting)
            CallConnectionState.RINGING -> stringResource(R.string.call_ringing)
            CallConnectionState.CONNECTING -> stringResource(R.string.call_connecting)
            CallConnectionState.CONNECTED -> formatDuration(callState.durationSeconds)
            CallConnectionState.FAILED -> "Ошибка сети"
            else -> stringResource(R.string.call_connecting)
        }

        val statusColor = when (callState.connectionState) {
            CallConnectionState.CONNECTED -> Color(0xFF22C55E)
            CallConnectionState.FAILED -> Color(0xFFEF4444)
            else -> Color(0xFF38BDF8)
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(offsetX.value.roundToInt(), offsetY.value.roundToInt()) }
                .size(cardWidthDp, cardHeightDp)
                .scale(dragScale)
                .shadow(
                    elevation = if (isDragging) 24.dp else 16.dp,
                    shape = RoundedCornerShape(22.dp),
                    spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                )
                .clip(RoundedCornerShape(22.dp))
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF38BDF8).copy(alpha = 0.85f),
                            Color(0xFFA855F7).copy(alpha = 0.75f)
                        )
                    ),
                    shape = RoundedCornerShape(22.dp)
                )
                .background(Color(0xFF0E131F))
                .testTag("floating_call_overlay")
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDragStart = { isDragging = true },
                        onDragEnd = {
                            isDragging = false
                            val midX = (minX + maxX) / 2f
                            val snapX = if (offsetX.value < midX) minX else maxX
                            val snapY = offsetY.value.coerceIn(minY, maxY)
                            coroutineScope.launch {
                                offsetX.animateTo(
                                    snapX,
                                    spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                            coroutineScope.launch {
                                offsetY.animateTo(
                                    snapY,
                                    spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        },
                        onDragCancel = { isDragging = false }
                    ) { change, dragAmount ->
                        change.consume()
                        coroutineScope.launch {
                            offsetX.snapTo((offsetX.value + dragAmount.x).coerceIn(minX - 16f, maxX + 16f))
                            offsetY.snapTo((offsetY.value + dragAmount.y).coerceIn(minY - 16f, maxY + 16f))
                        }
                    }
                }
                .clickable { onExpand() }
        ) {
            if (isVideoLayout) {
                // Video Background: Remote WebRTC feed or local camera preview if still ringing
                val eglContext = callManager.eglContext
                if (callState.hasRemoteVideoTrack && eglContext != null) {
                    WebRtcVideoSurface(
                        eglContext = eglContext,
                        mirror = false,
                        zOrderMediaOverlay = false,
                        cornerRadius = 22.dp,
                        onAttachRenderer = { callManager.attachRemoteRenderer(it) },
                        onDetachRenderer = { callManager.detachRemoteRenderer(it) },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (callState.hasLocalCamera && callState.isLocalVideoEnabled && eglContext != null) {
                    WebRtcVideoSurface(
                        eglContext = eglContext,
                        mirror = callState.isFrontCamera,
                        zOrderMediaOverlay = false,
                        cornerRadius = 22.dp,
                        onAttachRenderer = { callManager.attachLocalRenderer(it) },
                        onDetachRenderer = { callManager.detachLocalRenderer(it) },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // Fallback frosted avatar view when camera/remote video unavailable
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0xFF172033), Color(0xFF0A0F1A))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = callState.peerAvatarUrl.ifBlank {
                                "https://picsum.photos/seed/${callState.chatId}/200"
                            },
                            contentDescription = callState.peerName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .border(2.dp, statusColor.copy(alpha = 0.8f), CircleShape)
                        )
                    }
                }

                // Corner Local PiP when Remote video is also playing
                if (callState.hasRemoteVideoTrack && callState.hasLocalCamera && callState.isLocalVideoEnabled && eglContext != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 34.dp, end = 8.dp)
                            .size(50.dp, 68.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    ) {
                        WebRtcVideoSurface(
                            eglContext = eglContext,
                            mirror = callState.isFrontCamera,
                            zOrderMediaOverlay = true,
                            cornerRadius = 10.dp,
                            onAttachRenderer = { callManager.attachLocalRenderer(it) },
                            onDetachRenderer = { callManager.detachLocalRenderer(it) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Top scrim with live pill & expand button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(statusColor.copy(alpha = pulseAlpha), CircleShape)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = statusLabel,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    IconButton(
                        onClick = onExpand,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("floating_call_expand_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInFull,
                                contentDescription = stringResource(R.string.call_expand),
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                // Bottom controls scrim: Peer Name + Mute / Video / End Call
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))
                            )
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = callState.peerName,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { callManager.toggleMute() },
                            shape = CircleShape,
                            color = if (callState.isMuted) Color.White else Color.White.copy(alpha = 0.2f),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("floating_call_mute_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (callState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                    contentDescription = "Микрофон",
                                    tint = if (callState.isMuted) Color.Black else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = { callManager.toggleVideo() },
                            shape = CircleShape,
                            color = if (!callState.isLocalVideoEnabled) Color.White else Color.White.copy(alpha = 0.2f),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("floating_call_video_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (callState.isLocalVideoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                    contentDescription = "Камера",
                                    tint = if (!callState.isLocalVideoEnabled) Color.Black else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = onEndCall,
                            shape = CircleShape,
                            color = Color(0xFFEF4444),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("floating_call_end_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.CallEnd,
                                    contentDescription = stringResource(R.string.call_end),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                // Compact Voice-Only Floating Overlay Card
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AsyncImage(
                            model = callState.peerAvatarUrl.ifBlank {
                                "https://picsum.photos/seed/${callState.chatId}/200"
                            },
                            contentDescription = callState.peerName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, statusColor, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = callState.peerName,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = statusLabel,
                                color = statusColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                        IconButton(
                            onClick = onExpand,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("floating_call_expand_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInFull,
                                contentDescription = stringResource(R.string.call_expand),
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { callManager.toggleMute() },
                            shape = CircleShape,
                            color = if (callState.isMuted) Color.White else Color.White.copy(alpha = 0.16f),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("floating_call_mute_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (callState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                    contentDescription = "Микрофон",
                                    tint = if (callState.isMuted) Color.Black else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = { callManager.toggleVideo() },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("floating_call_video_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Videocam,
                                    contentDescription = "Включить видео",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = onEndCall,
                            shape = CircleShape,
                            color = Color(0xFFEF4444),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("floating_call_end_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.CallEnd,
                                    contentDescription = stringResource(R.string.call_end),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Floating Incoming Call notification banner anchored at the top of MainScreen.
 */
@Composable
fun IncomingCallOverlayBanner(
    incomingCall: FirestoreCallDoc?,
    onAccept: (FirestoreCallDoc) -> Unit,
    onDecline: (FirestoreCallDoc) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = incomingCall != null,
        enter = slideInVertically(
            initialOffsetY = { -it },
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
        ) + fadeIn(),
        exit = slideOutVertically(
            targetOffsetY = { -it },
            animationSpec = tween(200, easing = FastOutSlowInEasing)
        ) + fadeOut(),
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .zIndex(150f)
    ) {
        incomingCall?.let { callDoc ->
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF121826).copy(alpha = 0.96f),
                border = BorderStroke(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color(0xFF38BDF8), Color(0xFF22C55E))
                    )
                ),
                shadowElevation = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("incoming_call_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = callDoc.callerAvatarUrl.ifBlank {
                            "https://picsum.photos/seed/${callDoc.callerId}/200"
                        },
                        contentDescription = callDoc.callerName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, Color(0xFF38BDF8), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = callDoc.callerName.ifBlank { "Абонент" },
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (callDoc.isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(
                                    if (callDoc.isVideo) R.string.call_incoming_video else R.string.call_incoming_voice
                                ),
                                color = Color(0xFF94A3B8),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        onClick = { onDecline(callDoc) },
                        shape = CircleShape,
                        color = Color(0xFFEF4444),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("incoming_call_decline_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.CallEnd,
                                contentDescription = stringResource(R.string.call_decline),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Surface(
                        onClick = { onAccept(callDoc) },
                        shape = CircleShape,
                        color = Color(0xFF22C55E),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("incoming_call_accept_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (callDoc.isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                                contentDescription = stringResource(R.string.call_accept),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
