package com.example.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.call.WebRtcVideoSurface
import com.example.webrtc.ActiveCallUiState
import com.example.webrtc.CallConnectionState
import com.example.webrtc.CallManager
import com.example.webrtc.CallSignalStatus
import com.example.webrtc.FirestoreCallDoc
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.firebase.auth.FirebaseAuth
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import java.text.SimpleDateFormat
import java.util.Locale

enum class CallState {
    CONNECTING, RINGING, CONNECTED, ENDED
}

/**
 * NavHost entry route "call/{chatId}?isVideo={isVideo}".
 * Delegates call creation to the singleton CallManager so the call persists
 * across navigation and can seamlessly transition into FloatingCallOverlay.
 */
@Composable
fun CallScreen(
    viewModel: AppViewModel,
    chatId: String,
    isVideo: Boolean,
    navController: NavController
) {
    val callManager: CallManager = koinInject()
    val chats by viewModel.chats.collectAsState()
    val chat = chats.find { it.id == chatId }

    LaunchedEffect(chatId, isVideo) {
        val avatarUrl = "https://picsum.photos/seed/$chatId/400"
        callManager.startOutgoingCall(
            chatId = chatId,
            peerName = chat?.title ?: chatId,
            peerAvatarUrl = avatarUrl,
            isVideo = isVideo
        )
        navController.popBackStack()
    }
}

/**
 * Full-screen interactive WebRTC P2P Call overlay hosted at MainScreen level.
 * Supports Back-press and top-left minimize button to collapse into FloatingCallOverlay.
 */
@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun ActiveCallFullscreenOverlay(
    callState: ActiveCallUiState,
    callManager: CallManager,
    modifier: Modifier = Modifier
) {
    BackHandler {
        callManager.minimizeToFloatingOverlay()
    }

    val permissionsToRequest = remember(callState.isVideo, callState.isLocalVideoEnabled) {
        buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (callState.isVideo || callState.isLocalVideoEnabled) {
                add(Manifest.permission.CAMERA)
            }
        }
    }
    val permissionsState = rememberMultiplePermissionsState(permissionsToRequest)

    LaunchedEffect(Unit) {
        if (!permissionsState.allPermissionsGranted) {
            permissionsState.launchMultiplePermissionRequest()
        }
    }

    LaunchedEffect(permissionsState.allPermissionsGranted) {
        if (permissionsState.allPermissionsGranted) {
            callManager.onMediaPermissionsGranted()
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "call_ring_pulse")
    val ringScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_scale"
    )

    val eglContext = callManager.eglContext

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(145f)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A0F1D), Color(0xFF070A12), Color(0xFF030509))
                )
            )
            .testTag("active_call_fullscreen_overlay")
    ) {
        // 1. Remote Video Stream (Full Screen)
        if (callState.hasRemoteVideoTrack && eglContext != null) {
            WebRtcVideoSurface(
                eglContext = eglContext,
                mirror = false,
                zOrderMediaOverlay = false,
                cornerRadius = 0.dp,
                onAttachRenderer = { callManager.attachRemoteRenderer(it) },
                onDetachRenderer = { callManager.detachRemoteRenderer(it) },
                modifier = Modifier.fillMaxSize()
            )
            // Top & bottom readability scrims
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
            )
        } else if (callState.isVideo && callState.hasLocalCamera && callState.isLocalVideoEnabled && eglContext != null) {
            // While waiting for remote participant, display full-screen local camera preview softly dimmed
            WebRtcVideoSurface(
                eglContext = eglContext,
                mirror = callState.isFrontCamera,
                zOrderMediaOverlay = false,
                cornerRadius = 0.dp,
                onAttachRenderer = { callManager.attachLocalRenderer(it) },
                onDetachRenderer = { callManager.detachLocalRenderer(it) },
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
            )
        }

        // 2. Local Self-View PiP when Remote Video is active
        if (callState.hasRemoteVideoTrack && callState.hasLocalCamera && callState.isLocalVideoEnabled && eglContext != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 68.dp, end = 16.dp)
                    .size(width = 106.dp, height = 152.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.5.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                    .clickable { callManager.switchCamera() }
                    .testTag("local_pip_preview")
            ) {
                WebRtcVideoSurface(
                    eglContext = eglContext,
                    mirror = callState.isFrontCamera,
                    zOrderMediaOverlay = true,
                    cornerRadius = 16.dp,
                    onAttachRenderer = { callManager.attachLocalRenderer(it) },
                    onDetachRenderer = { callManager.detachLocalRenderer(it) },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 3. Call HUD (Top Minimize Bar, Peer Info, Permissions Card if needed, Controls Dock)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Minimize to Floating Overlay + Encryption Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = { callManager.minimizeToFloatingOverlay() },
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("call_minimize_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.call_minimize),
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = stringResource(R.string.call_encrypted),
                        tint = Color(0xFF22C55E),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.call_encrypted),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.size(48.dp))
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Show central avatar when remote video isn't rendering yet
            if (!callState.hasRemoteVideoTrack) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size((118 * ringScale).dp)
                        .background(Color(0xFF38BDF8).copy(alpha = 0.14f), CircleShape)
                ) {
                    AsyncImage(
                        model = callState.peerAvatarUrl.ifBlank {
                            "https://picsum.photos/seed/${callState.chatId}/400"
                        },
                        contentDescription = callState.peerName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(104.dp)
                            .clip(CircleShape)
                            .border(2.dp, Color(0xFF38BDF8), CircleShape)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            Text(
                text = callState.peerName,
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            val statusText = when (callState.connectionState) {
                CallConnectionState.IDLE,
                CallConnectionState.INITIALIZING,
                CallConnectionState.CONNECTING -> stringResource(R.string.call_connecting)
                CallConnectionState.RINGING -> stringResource(R.string.call_ringing)
                CallConnectionState.CONNECTED -> formatDuration(callState.durationSeconds)
                CallConnectionState.DISCONNECTED -> "Звонок завершён"
                CallConnectionState.FAILED -> callState.errorMessage ?: "Ошибка подключения"
            }

            Text(
                text = statusText,
                color = if (callState.connectionState == CallConnectionState.FAILED) Color(0xFFFCA5A5) else Color(0xFFCBD5E1),
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(modifier = Modifier.height(10.dp))

            val qualityTint = when (callState.connectionState) {
                CallConnectionState.CONNECTED -> Color(0xFF22C55E)
                CallConnectionState.FAILED -> Color(0xFFEF4444)
                else -> Color(0xFF38BDF8)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.SignalCellularAlt,
                    contentDescription = "Качество соединения",
                    tint = qualityTint,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${callState.networkQuality} • ${callState.iceStateLabel}",
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.labelSmall
                )
            }

            if (!permissionsState.allPermissionsGranted) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF1E293B).copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Разрешите доступ к камере и микрофону для звонка",
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { permissionsState.launchMultiplePermissionRequest() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Разрешить", fontSize = 12.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Bottom Control Dock
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = Color(0xFF111827).copy(alpha = 0.85f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FloatingActionButton(
                        onClick = { callManager.toggleSpeakerphone() },
                        containerColor = if (callState.isSpeakerphone) Color.White else Color(0xFF1F2937),
                        contentColor = if (callState.isSpeakerphone) Color.Black else Color.White,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("call_speaker_button")
                    ) {
                        Icon(Icons.Filled.VolumeUp, contentDescription = "Динамик")
                    }

                    FloatingActionButton(
                        onClick = { callManager.toggleMute() },
                        containerColor = if (callState.isMuted) Color.White else Color(0xFF1F2937),
                        contentColor = if (callState.isMuted) Color.Black else Color.White,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("call_mute_button")
                    ) {
                        Icon(
                            imageVector = if (callState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = "Микрофон"
                        )
                    }

                    FloatingActionButton(
                        onClick = { callManager.toggleVideo() },
                        containerColor = if (!callState.isLocalVideoEnabled) Color.White else Color(0xFF1F2937),
                        contentColor = if (!callState.isLocalVideoEnabled) Color.Black else Color.White,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("call_video_button")
                    ) {
                        Icon(
                            imageVector = if (callState.isLocalVideoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                            contentDescription = "Видео"
                        )
                    }

                    if (callState.hasLocalCamera && callState.isLocalVideoEnabled) {
                        FloatingActionButton(
                            onClick = { callManager.switchCamera() },
                            containerColor = Color(0xFF1F2937),
                            contentColor = Color.White,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("call_switch_camera_button")
                        ) {
                            Icon(Icons.Filled.Cameraswitch, contentDescription = "Переключить камеру")
                        }
                    }

                    FloatingActionButton(
                        onClick = { callManager.endCurrentCall() },
                        containerColor = Color(0xFFEF4444),
                        contentColor = Color.White,
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("call_end_button")
                    ) {
                        Icon(Icons.Filled.CallEnd, contentDescription = stringResource(R.string.call_end))
                    }
                }
            }
        }
    }
}

fun formatDuration(seconds: Int): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallsListScreen(
    navController: NavController,
    viewModel: AppViewModel = koinViewModel()
) {
    val callManager: CallManager = koinInject()
    val history by callManager.callHistory.collectAsStateWithLifecycle()
    val currentUid = com.example.data.safeCurrentFirebaseUser()?.uid.orEmpty()
    val timeFormatter = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Звонки") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                }
            )
        }
    ) { padding ->
        if (history.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Filled.Call,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(72.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape).padding(19.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "История звонков пуста",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(history, key = { it.id }) { doc ->
                    CallHistoryRow(
                        doc = doc,
                        currentUid = currentUid,
                        timeText = doc.createdAt?.toDate()?.let { timeFormatter.format(it) }.orEmpty(),
                        onStartCall = { isVideo ->
                            val isOutgoing = doc.callerId == currentUid
                            val peerId = if (isOutgoing) doc.calleeId else doc.callerId
                            val peerName = if (isOutgoing) {
                                doc.calleeName.ifBlank { doc.callerName.ifBlank { peerId } }
                            } else {
                                doc.callerName.ifBlank { peerId }
                            }
                            callManager.startOutgoingCall(
                                chatId = doc.chatId.ifBlank { peerId },
                                peerName = peerName,
                                peerAvatarUrl = doc.callerAvatarUrl,
                                isVideo = isVideo,
                                explicitPeerUserId = peerId
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CallHistoryRow(
    doc: FirestoreCallDoc,
    currentUid: String,
    timeText: String,
    onStartCall: (isVideo: Boolean) -> Unit
) {
    val isOutgoing = doc.callerId == currentUid
    val status = doc.toStatus()
    val peerName = if (isOutgoing) {
        doc.calleeName.ifBlank { "Абонент" }
    } else {
        doc.callerName.ifBlank { "Абонент" }
    }
    val directionIcon = when {
        !isOutgoing && (status == CallSignalStatus.MISSED || status == CallSignalStatus.DECLINED) ->
            Icons.AutoMirrored.Filled.CallMissed
        isOutgoing -> Icons.AutoMirrored.Filled.CallMade
        else -> Icons.AutoMirrored.Filled.CallReceived
    }
    val directionTint = when {
        status == CallSignalStatus.MISSED || status == CallSignalStatus.DECLINED -> Color(0xFFEF4444)
        else -> Color(0xFF22C55E)
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(48.dp).clip(CircleShape)) {
                ProfileInitials(peerName, Modifier.fillMaxSize())
                if (!isOutgoing && doc.callerAvatarUrl.isNotBlank()) {
                    AsyncImage(
                        model = doc.callerAvatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peerName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = directionIcon,
                        contentDescription = null,
                        tint = directionTint,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = buildString {
                            append(if (doc.isVideo) "Видеозвонок" else "Аудиозвонок")
                            if (timeText.isNotBlank()) {
                                append(" • ")
                                append(timeText)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = { onStartCall(false) },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Call,
                    contentDescription = "Позвонить",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = { onStartCall(true) },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Videocam,
                    contentDescription = "Видеозвонок",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
