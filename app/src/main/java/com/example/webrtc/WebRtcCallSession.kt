package com.example.webrtc

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.PeerConnection
import org.webrtc.SessionDescription
import org.webrtc.SurfaceViewRenderer
import java.io.Closeable

/**
 * Call connection state
 */
enum class CallConnectionState {
    IDLE,
    INITIALIZING,
    CONNECTING,
    RINGING,
    CONNECTED,
    DISCONNECTED,
    FAILED
}

/**
 * Ephemeral WebRTC Call Session.
 * Wraps WebRtcPeerEngine when an Android Context is supplied, and keeps lightweight state
 * tracking for factory/DI compatibility.
 */
class WebRtcCallSession(
    val chatId: String,
    val isVideo: Boolean,
    private val context: Context? = null
) : Closeable {

    private val _connectionState = MutableStateFlow(CallConnectionState.IDLE)
    val connectionState: StateFlow<CallConnectionState> = _connectionState.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isVideoEnabled = MutableStateFlow(isVideo)
    val isVideoEnabled: StateFlow<Boolean> = _isVideoEnabled.asStateFlow()

    private val _isSpeakerphone = MutableStateFlow(isVideo)
    val isSpeakerphone: StateFlow<Boolean> = _isSpeakerphone.asStateFlow()

    private var peerEngine: WebRtcPeerEngine? = null
    private var isDisposed = false

    val eglContext: EglBase.Context?
        get() = peerEngine?.eglContext

    fun initializeCall(listener: WebRtcPeerEngine.Listener? = null) {
        if (isDisposed) return
        _connectionState.value = CallConnectionState.CONNECTING
        val ctx = context
        if (ctx != null && peerEngine == null) {
            val engine = WebRtcPeerEngine(ctx.applicationContext)
            peerEngine = engine
            engine.initialize(
                isVideo = isVideo,
                listener = listener ?: object : WebRtcPeerEngine.Listener {
                    override fun onLocalIceCandidate(candidate: IceCandidate) {}
                    override fun onIceConnectionChanged(newState: PeerConnection.IceConnectionState) {
                        if (newState == PeerConnection.IceConnectionState.CONNECTED ||
                            newState == PeerConnection.IceConnectionState.COMPLETED
                        ) {
                            _connectionState.value = CallConnectionState.CONNECTED
                        }
                    }
                    override fun onRemoteVideoTrackChanged(hasVideo: Boolean) {}
                    override fun onPeerError(message: String) {
                        _connectionState.value = CallConnectionState.FAILED
                    }
                }
            )
        }
        Log.d("WebRtcCallSession", "Initialized WebRTC session for chat $chatId (isVideo=$isVideo)")
    }

    fun getEngine(): WebRtcPeerEngine? = peerEngine

    fun setConnected() {
        if (isDisposed) return
        _connectionState.value = CallConnectionState.CONNECTED
    }

    fun createOffer(onSuccess: (SessionDescription) -> Unit, onFailure: (String) -> Unit) {
        peerEngine?.createOffer(onSuccess, onFailure)
            ?: onFailure("WebRTC engine not initialized")
    }

    fun createAnswer(onSuccess: (SessionDescription) -> Unit, onFailure: (String) -> Unit) {
        peerEngine?.createAnswer(onSuccess, onFailure)
            ?: onFailure("WebRTC engine not initialized")
    }

    fun setRemoteDescription(
        type: SessionDescription.Type,
        sdp: String,
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {}
    ) {
        peerEngine?.setRemoteDescription(type, sdp, onSuccess, onFailure)
    }

    fun addRemoteIceCandidate(sdpMid: String, sdpMLineIndex: Int, candidate: String) {
        peerEngine?.addRemoteIceCandidate(sdpMid, sdpMLineIndex, candidate)
    }

    fun toggleMute(): Boolean {
        if (isDisposed) return false
        val next = !_isMuted.value
        _isMuted.value = next
        peerEngine?.setMicrophoneMuted(next)
        return next
    }

    fun toggleVideo(): Boolean {
        if (isDisposed) return false
        val next = !_isVideoEnabled.value
        _isVideoEnabled.value = next
        peerEngine?.setLocalVideoEnabled(next)
        return next
    }

    fun toggleSpeaker(): Boolean {
        if (isDisposed) return false
        val next = !_isSpeakerphone.value
        _isSpeakerphone.value = next
        peerEngine?.setSpeakerphoneEnabled(next)
        return next
    }

    fun switchCamera(onSwitched: (Boolean) -> Unit = {}) {
        peerEngine?.switchCamera(onSwitched)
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

    override fun close() {
        if (!isDisposed) {
            isDisposed = true
            peerEngine?.dispose()
            peerEngine = null
            _connectionState.value = CallConnectionState.DISCONNECTED
            Log.d("WebRtcCallSession", "Disposed WebRTC call session for chat $chatId and freed memory.")
        }
    }
}
