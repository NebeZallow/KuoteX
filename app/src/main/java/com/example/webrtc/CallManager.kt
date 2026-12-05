package com.example.webrtc

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.PeerConnection
import org.webrtc.SessionDescription
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Central singleton coordinator for peer-to-peer WebRTC calls and Firebase Firestore signaling.
 * Decouples the WebRTC session lifecycle from individual NavHost destinations so calls continue
 * seamlessly when minimized into the Floating Call Overlay over ChatScreen and other screens.
 */
class CallManager(
    private val appContext: Context,
    private val signalingRepository: FirebaseCallSignalingRepository
) {
    companion object {
        private const val TAG = "CallManager"

        fun resolvePeerUserId(chatId: String, currentUserId: String): String {
            if (chatId.startsWith("direct_") && currentUserId.isNotBlank()) {
                val rest = chatId.removePrefix("direct_")
                if (rest.startsWith("${currentUserId}_")) {
                    return rest.removePrefix("${currentUserId}_").ifBlank { chatId }
                }
                if (rest.endsWith("_${currentUserId}")) {
                    return rest.removeSuffix("_${currentUserId}").ifBlank { chatId }
                }
                val parts = rest.split("_")
                val candidate = parts.firstOrNull { it.isNotBlank() && it != currentUserId }
                if (!candidate.isNullOrBlank()) return candidate
            }
            return chatId.ifBlank { currentUserId }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _activeCallState = MutableStateFlow<ActiveCallUiState?>(null)
    val activeCallState: StateFlow<ActiveCallUiState?> = _activeCallState.asStateFlow()

    private val _incomingCall = MutableStateFlow<FirestoreCallDoc?>(null)
    val incomingCall: StateFlow<FirestoreCallDoc?> = _incomingCall.asStateFlow()

    private val _callHistory = MutableStateFlow<List<FirestoreCallDoc>>(emptyList())
    val callHistory: StateFlow<List<FirestoreCallDoc>> = _callHistory.asStateFlow()

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private var peerEngine: WebRtcPeerEngine? = null
    private var incomingCallsJob: Job? = null
    private var historyJob: Job? = null
    private var activeCallObserverJob: Job? = null
    private var activeIceObserverJob: Job? = null
    private var durationTimerJob: Job? = null
    private var remoteTrackCollectorJob: Job? = null
    private var listeningUserId: String? = null
    private var remoteAnswerApplied = AtomicBoolean(false)
    private var isEndingCall = AtomicBoolean(false)

    val eglContext: EglBase.Context?
        get() = peerEngine?.eglContext

    fun startListeningForIncomingCalls(userId: String) {
        if (userId.isBlank()) return
        if (listeningUserId == userId && incomingCallsJob?.isActive == true) return

        stopListeningForIncomingCalls()
        listeningUserId = userId

        incomingCallsJob = scope.launch {
            signalingRepository.observeIncomingCalls(userId)
                .catch { e -> Log.w(TAG, "Incoming calls stream error: ${e.message}") }
                .collect { ringingDocs ->
                    val currentCallId = _activeCallState.value?.callId
                    val candidate = ringingDocs.firstOrNull { it.id != currentCallId }
                    _incomingCall.value = candidate
                }
        }

        historyJob = scope.launch {
            signalingRepository.observeCallHistory(userId)
                .catch { e -> Log.w(TAG, "Call history stream error: ${e.message}") }
                .collect { docs ->
                    _callHistory.value = docs
                }
        }
    }

    fun stopListeningForIncomingCalls() {
        listeningUserId = null
        incomingCallsJob?.cancel()
        incomingCallsJob = null
        historyJob?.cancel()
        historyJob = null
        _incomingCall.value = null
    }

    fun startOutgoingCall(
        chatId: String,
        peerName: String,
        peerAvatarUrl: String = "",
        isVideo: Boolean,
        explicitPeerUserId: String? = null
    ) {
        val existing = _activeCallState.value
        if (existing != null && existing.chatId == chatId && existing.connectionState != CallConnectionState.DISCONNECTED) {
            expandToFullscreen()
            return
        }
        if (existing != null) {
            cleanupSessionOnly()
        }

        val currentUser = com.example.data.safeCurrentFirebaseUser()
        if (currentUser == null) {
            _activeCallState.value = ActiveCallUiState(
                chatId = chatId,
                peerName = peerName,
                peerAvatarUrl = peerAvatarUrl,
                isVideo = isVideo,
                connectionState = CallConnectionState.FAILED,
                displayMode = CallDisplayMode.FULLSCREEN,
                errorMessage = "Требуется авторизация для совершения звонков"
            )
            return
        }

        val uid = currentUser.uid
        val callerName = currentUser.displayName?.takeIf { it.isNotBlank() } ?: "KuoteX User"
        val callerAvatar = currentUser.photoUrl?.toString().orEmpty()
        val resolvedPeerId = explicitPeerUserId?.takeIf { it.isNotBlank() }
            ?: resolvePeerUserId(chatId, uid)
        val callId = FirebaseCallSignalingRepository.sanitizeId(
            "call_${System.currentTimeMillis()}_${uid.take(6)}"
        )

        isEndingCall.set(false)
        remoteAnswerApplied.set(false)

        val engine = createAndInitEngine(
            callId = callId,
            uid = uid,
            isCaller = true,
            isVideo = isVideo
        )

        _activeCallState.value = ActiveCallUiState(
            callId = callId,
            chatId = chatId,
            peerUserId = resolvedPeerId,
            peerName = peerName.ifBlank { "Абонент" },
            peerAvatarUrl = peerAvatarUrl,
            isVideo = isVideo,
            isIncoming = false,
            connectionState = CallConnectionState.INITIALIZING,
            displayMode = CallDisplayMode.FULLSCREEN,
            isMuted = false,
            isLocalVideoEnabled = isVideo,
            isRemoteVideoEnabled = false,
            isSpeakerphone = isVideo,
            isFrontCamera = true,
            hasLocalCamera = engine.hasLocalCamera.value,
            hasRemoteVideoTrack = false,
            durationSeconds = 0,
            networkQuality = "Подготовка",
            iceStateLabel = "ICE: NEW"
        )

        // Create SDP Offer and write to Firestore
        engine.createOffer(
            onSuccess = { sdp ->
                scope.launch {
                    val result = signalingRepository.createCallOffer(
                        callId = callId,
                        chatId = chatId,
                        callerId = uid,
                        callerName = callerName,
                        calleeId = resolvedPeerId,
                        calleeName = peerName,
                        callerAvatarUrl = callerAvatar,
                        isVideo = isVideo,
                        offerSdp = sdp.description
                    )
                    if (result.isSuccess) {
                        _activeCallState.update { state ->
                            if (state?.callId == callId) {
                                state.copy(
                                    connectionState = CallConnectionState.RINGING,
                                    hasLocalCamera = engine.hasLocalCamera.value
                                )
                            } else state
                        }
                        startCallObservers(callId = callId, isCaller = true, engine = engine)
                    } else {
                        val err = result.exceptionOrNull()?.message ?: "Не удалось создать вызов"
                        _activeCallState.update { state ->
                            if (state?.callId == callId) {
                                state.copy(
                                    connectionState = CallConnectionState.FAILED,
                                    errorMessage = err
                                )
                            } else state
                        }
                    }
                }
            },
            onFailure = { err ->
                scope.launch {
                    _activeCallState.update { state ->
                        if (state?.callId == callId) {
                            state.copy(
                                connectionState = CallConnectionState.FAILED,
                                errorMessage = err
                            )
                        } else state
                    }
                }
            }
        )
    }

    fun acceptIncomingCall(callDoc: FirestoreCallDoc) {
        _incomingCall.value = null
        if (_activeCallState.value != null) {
            cleanupSessionOnly()
        }

        val currentUser = com.example.data.safeCurrentFirebaseUser() ?: return
        val uid = currentUser.uid
        val callId = callDoc.id
        if (callId.isBlank()) return

        isEndingCall.set(false)
        remoteAnswerApplied.set(true)

        val engine = createAndInitEngine(
            callId = callId,
            uid = uid,
            isCaller = false,
            isVideo = callDoc.isVideo
        )

        _activeCallState.value = ActiveCallUiState(
            callId = callId,
            chatId = callDoc.chatId.ifBlank { callDoc.callerId },
            peerUserId = callDoc.callerId,
            peerName = callDoc.callerName.ifBlank { "Входящий звонок" },
            peerAvatarUrl = callDoc.callerAvatarUrl,
            isVideo = callDoc.isVideo,
            isIncoming = true,
            connectionState = CallConnectionState.CONNECTING,
            displayMode = CallDisplayMode.FULLSCREEN,
            isMuted = false,
            isLocalVideoEnabled = callDoc.isVideo,
            isRemoteVideoEnabled = callDoc.isVideo,
            isSpeakerphone = callDoc.isVideo,
            isFrontCamera = true,
            hasLocalCamera = engine.hasLocalCamera.value,
            hasRemoteVideoTrack = false,
            durationSeconds = 0,
            networkQuality = "Соединение…",
            iceStateLabel = "ICE: NEW"
        )

        val offerSdp = callDoc.offer?.sdp.orEmpty()
        if (offerSdp.isBlank()) {
            _activeCallState.update { state ->
                state?.copy(
                    connectionState = CallConnectionState.FAILED,
                    errorMessage = "Отсутствует SDP offer"
                )
            }
            return
        }

        engine.setRemoteDescription(
            type = SessionDescription.Type.OFFER,
            sdp = offerSdp,
            onSuccess = {
                engine.createAnswer(
                    onSuccess = { answerSdp ->
                        scope.launch {
                            val res = signalingRepository.publishAnswer(callId, answerSdp.description)
                            if (res.isSuccess) {
                                startCallObservers(callId = callId, isCaller = false, engine = engine)
                            } else {
                                _activeCallState.update { state ->
                                    if (state?.callId == callId) {
                                        state.copy(
                                            connectionState = CallConnectionState.FAILED,
                                            errorMessage = res.exceptionOrNull()?.message ?: "Ошибка ответа"
                                        )
                                    } else state
                                }
                            }
                        }
                    },
                    onFailure = { err ->
                        scope.launch {
                            _activeCallState.update { state ->
                                if (state?.callId == callId) {
                                    state.copy(
                                        connectionState = CallConnectionState.FAILED,
                                        errorMessage = err
                                    )
                                } else state
                            }
                        }
                    }
                )
            },
            onFailure = { err ->
                scope.launch {
                    _activeCallState.update { state ->
                        if (state?.callId == callId) {
                            state.copy(
                                connectionState = CallConnectionState.FAILED,
                                errorMessage = err
                            )
                        } else state
                    }
                }
            }
        )
    }

    fun declineIncomingCall(callId: String) {
        if (_incomingCall.value?.id == callId) {
            _incomingCall.value = null
        }
        scope.launch {
            signalingRepository.updateCallStatus(callId, CallSignalStatus.DECLINED)
        }
    }

    fun endCurrentCall(statusOverride: CallSignalStatus? = null) {
        if (!isEndingCall.compareAndSet(false, true)) return
        val active = _activeCallState.value
        val callId = active?.callId
        val resolvedStatus = statusOverride ?: when {
            active != null && !active.isIncoming && active.connectionState == CallConnectionState.RINGING ->
                CallSignalStatus.MISSED
            else -> CallSignalStatus.ENDED
        }

        cleanupSessionOnly()

        if (!callId.isNullOrBlank()) {
            scope.launch {
                runCatching {
                    signalingRepository.updateCallStatus(callId, resolvedStatus)
                }
            }
        }
    }

    fun minimizeToFloatingOverlay() {
        _activeCallState.update { state ->
            state?.copy(displayMode = CallDisplayMode.FLOATING_OVERLAY)
        }
    }

    fun expandToFullscreen() {
        _activeCallState.update { state ->
            state?.copy(displayMode = CallDisplayMode.FULLSCREEN)
        }
    }

    fun onMediaPermissionsGranted() {
        val engine = peerEngine ?: return
        val active = _activeCallState.value ?: return
        if (active.isVideo || active.isLocalVideoEnabled) {
            engine.ensureVideoMediaStarted()
        } else {
            engine.ensureVideoMediaStarted()
        }
        _activeCallState.update { state ->
            state?.copy(hasLocalCamera = engine.hasLocalCamera.value)
        }
    }

    fun toggleMute() {
        val current = _activeCallState.value ?: return
        val next = !current.isMuted
        peerEngine?.setMicrophoneMuted(next)
        _activeCallState.update { it?.copy(isMuted = next) }
    }

    fun toggleVideo() {
        val current = _activeCallState.value ?: return
        val next = !current.isLocalVideoEnabled
        if (next) {
            peerEngine?.ensureVideoMediaStarted()
        }
        peerEngine?.setLocalVideoEnabled(next)
        _activeCallState.update {
            it?.copy(
                isLocalVideoEnabled = next,
                hasLocalCamera = peerEngine?.hasLocalCamera?.value ?: it.hasLocalCamera
            )
        }
        val callId = current.callId
        if (!callId.isNullOrBlank()) {
            scope.launch {
                signalingRepository.updateVideoState(callId, next)
            }
        }
    }

    fun toggleSpeakerphone() {
        val current = _activeCallState.value ?: return
        val next = !current.isSpeakerphone
        peerEngine?.setSpeakerphoneEnabled(next)
        _activeCallState.update { it?.copy(isSpeakerphone = next) }
    }

    fun switchCamera() {
        peerEngine?.switchCamera { isFront ->
            scope.launch {
                _activeCallState.update { it?.copy(isFrontCamera = isFront) }
            }
        }
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        peerEngine?.attachLocalRenderer(renderer)
    }

    fun detachLocalRenderer(renderer: SurfaceViewRenderer) {
        peerEngine?.detachLocalRenderer(renderer)
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) {
        peerEngine?.attachRemoteRenderer(renderer)
    }

    fun detachRemoteRenderer(renderer: SurfaceViewRenderer) {
        peerEngine?.detachRemoteRenderer(renderer)
    }

    private fun createAndInitEngine(
        callId: String,
        uid: String,
        isCaller: Boolean,
        isVideo: Boolean
    ): WebRtcPeerEngine {
        val engine = WebRtcPeerEngine(appContext.applicationContext)
        peerEngine = engine

        remoteTrackCollectorJob?.cancel()
        remoteTrackCollectorJob = scope.launch {
            engine.remoteVideoTrack.collect { track ->
                _remoteVideoTrack.value = track
            }
        }

        engine.initialize(
            isVideo = isVideo,
            listener = object : WebRtcPeerEngine.Listener {
                override fun onLocalIceCandidate(candidate: IceCandidate) {
                    scope.launch {
                        signalingRepository.addIceCandidate(
                            callId = callId,
                            isCaller = isCaller,
                            candidate = IceCandidatePayload(
                                senderId = uid,
                                sdpMid = candidate.sdpMid ?: "",
                                sdpMLineIndex = candidate.sdpMLineIndex,
                                candidate = candidate.sdp
                            )
                        )
                    }
                }

                override fun onIceConnectionChanged(newState: PeerConnection.IceConnectionState) {
                    scope.launch {
                        val quality = when (newState) {
                            PeerConnection.IceConnectionState.CONNECTED,
                            PeerConnection.IceConnectionState.COMPLETED -> "Отличное"
                            PeerConnection.IceConnectionState.CHECKING -> "Соединение…"
                            PeerConnection.IceConnectionState.DISCONNECTED -> "Нестабильно"
                            PeerConnection.IceConnectionState.FAILED -> "Потеряно"
                            else -> "Подготовка"
                        }
                        val connState = when (newState) {
                            PeerConnection.IceConnectionState.CONNECTED,
                            PeerConnection.IceConnectionState.COMPLETED -> CallConnectionState.CONNECTED
                            PeerConnection.IceConnectionState.FAILED -> CallConnectionState.FAILED
                            else -> _activeCallState.value?.connectionState ?: CallConnectionState.CONNECTING
                        }
                        if (connState == CallConnectionState.CONNECTED) {
                            startDurationTimerIfNeeded()
                        }
                        _activeCallState.update { state ->
                            if (state?.callId == callId) {
                                state.copy(
                                    connectionState = connState,
                                    networkQuality = quality,
                                    iceStateLabel = "ICE: ${newState.name}"
                                )
                            } else state
                        }
                    }
                }

                override fun onRemoteVideoTrackChanged(hasVideo: Boolean) {
                    scope.launch {
                        _activeCallState.update { state ->
                            if (state?.callId == callId) {
                                state.copy(
                                    hasRemoteVideoTrack = hasVideo,
                                    isRemoteVideoEnabled = hasVideo
                                )
                            } else state
                        }
                    }
                }

                override fun onPeerError(message: String) {
                    scope.launch {
                        _activeCallState.update { state ->
                            if (state?.callId == callId) {
                                state.copy(
                                    connectionState = CallConnectionState.FAILED,
                                    errorMessage = message
                                )
                            } else state
                        }
                    }
                }
            }
        )
        return engine
    }

    private fun startCallObservers(callId: String, isCaller: Boolean, engine: WebRtcPeerEngine) {
        activeCallObserverJob?.cancel()
        activeIceObserverJob?.cancel()

        activeCallObserverJob = scope.launch {
            signalingRepository.observeCall(callId)
                .catch { e ->
                    if (e is CancellationException) throw e
                    Log.w(TAG, "observeCall error: ${e.message}")
                }
                .collect { doc ->
                    if (doc == null) return@collect
                    val status = doc.toStatus()

                    if (status == CallSignalStatus.DECLINED ||
                        status == CallSignalStatus.ENDED ||
                        status == CallSignalStatus.MISSED
                    ) {
                        cleanupSessionOnly()
                        return@collect
                    }

                    if (status == CallSignalStatus.ACTIVE &&
                        _activeCallState.value?.connectionState == CallConnectionState.RINGING
                    ) {
                        _activeCallState.update { state ->
                            if (state?.callId == callId) {
                                state.copy(connectionState = CallConnectionState.CONNECTING)
                            } else state
                        }
                        startDurationTimerIfNeeded()
                    }

                    // Caller applies callee's SDP answer once
                    val answer = doc.answer
                    if (isCaller && answer != null && answer.sdp.isNotBlank() &&
                        remoteAnswerApplied.compareAndSet(false, true)
                    ) {
                        engine.setRemoteDescription(
                            type = SessionDescription.Type.ANSWER,
                            sdp = answer.sdp,
                            onSuccess = {
                                scope.launch {
                                    _activeCallState.update { state ->
                                        if (state?.callId == callId &&
                                            state.connectionState != CallConnectionState.CONNECTED
                                        ) {
                                            state.copy(connectionState = CallConnectionState.CONNECTING)
                                        } else state
                                    }
                                }
                            },
                            onFailure = { err ->
                                scope.launch {
                                    _activeCallState.update { state ->
                                        if (state?.callId == callId) {
                                            state.copy(errorMessage = err)
                                        } else state
                                    }
                                }
                            }
                        )
                    }

                    _activeCallState.update { state ->
                        if (state?.callId == callId) {
                            state.copy(isRemoteVideoEnabled = doc.isVideo || state.hasRemoteVideoTrack)
                        } else state
                    }
                }
        }

        // Caller listens to calleeCandidates; callee listens to callerCandidates
        activeIceObserverJob = scope.launch {
            signalingRepository.observeIceCandidates(
                callId = callId,
                listenForCallerCandidates = !isCaller
            )
                .catch { e ->
                    if (e is CancellationException) throw e
                    Log.w(TAG, "observeIceCandidates error: ${e.message}")
                }
                .collect { cand ->
                    engine.addRemoteIceCandidate(cand.sdpMid, cand.sdpMLineIndex, cand.candidate)
                }
        }
    }

    private fun startDurationTimerIfNeeded() {
        if (durationTimerJob?.isActive == true) return
        durationTimerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                _activeCallState.update { state ->
                    state?.copy(durationSeconds = state.durationSeconds + 1)
                }
            }
        }
    }

    private fun cleanupSessionOnly() {
        activeCallObserverJob?.cancel()
        activeCallObserverJob = null
        activeIceObserverJob?.cancel()
        activeIceObserverJob = null
        durationTimerJob?.cancel()
        durationTimerJob = null
        remoteTrackCollectorJob?.cancel()
        remoteTrackCollectorJob = null
        _remoteVideoTrack.value = null
        peerEngine?.dispose()
        peerEngine = null
        _activeCallState.value = null
    }
}
