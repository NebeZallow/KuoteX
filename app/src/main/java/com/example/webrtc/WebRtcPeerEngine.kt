package com.example.webrtc

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real WebRTC peer connection & media capture engine backed by stream-webrtc-android (org.webrtc).
 * Manages EglBase context, PeerConnectionFactory, Audio/Video tracks, Camera2 capturer,
 * ICE candidate buffering before remote SDP is set, and dynamic SurfaceViewRenderer binding
 * for seamless transitions between Fullscreen and Floating Call Overlay.
 */
class WebRtcPeerEngine(private val appContext: Context) {

    interface Listener {
        fun onLocalIceCandidate(candidate: IceCandidate)
        fun onIceConnectionChanged(newState: PeerConnection.IceConnectionState)
        fun onRemoteVideoTrackChanged(hasVideo: Boolean)
        fun onPeerError(message: String)
    }

    companion object {
        private const val TAG = "WebRtcPeerEngine"
        private const val AUDIO_TRACK_ID = "kuotex_audio_track"
        private const val VIDEO_TRACK_ID = "kuotex_video_track"
        private const val STREAM_ID = "kuotex_media_stream"
        private const val VIDEO_WIDTH = 1280
        private const val VIDEO_HEIGHT = 720
        private const val VIDEO_FPS = 30

        private val factoryInitialized = AtomicBoolean(false)
    }

    private var listener: Listener? = null
    private var eglBase: EglBase? = null
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var videoSource: VideoSource? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var localVideoTrack: VideoTrack? = null

    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack.asStateFlow()

    private val _iceConnectionState = MutableStateFlow(PeerConnection.IceConnectionState.NEW)
    val iceConnectionState: StateFlow<PeerConnection.IceConnectionState> = _iceConnectionState.asStateFlow()

    private val _hasLocalCamera = MutableStateFlow(false)
    val hasLocalCamera: StateFlow<Boolean> = _hasLocalCamera.asStateFlow()

    private val _networkQualityLabel = MutableStateFlow("Отличное")
    val networkQualityLabel: StateFlow<String> = _networkQualityLabel.asStateFlow()

    private val pendingRemoteIceCandidates = CopyOnWriteArrayList<IceCandidate>()
    private val isRemoteDescriptionSet = AtomicBoolean(false)
    private val isDisposed = AtomicBoolean(false)
    private val isCapturing = AtomicBoolean(false)
    private var isFrontCamera = true
    private var attachedLocalRenderer: SurfaceViewRenderer? = null
    private var attachedRemoteRenderer: SurfaceViewRenderer? = null

    val eglContext: EglBase.Context?
        get() = eglBase?.eglBaseContext

    fun initialize(isVideo: Boolean, listener: Listener) {
        if (isDisposed.get()) return
        this.listener = listener

        try {
            if (factoryInitialized.compareAndSet(false, true)) {
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(appContext)
                        .setEnableInternalTracer(false)
                        .createInitializationOptions()
                )
            }

            val egl = EglBase.create()
            eglBase = egl

            val useHwAec = JavaAudioDeviceModule.isBuiltInAcousticEchoCancelerSupported()
            val useHwNs = JavaAudioDeviceModule.isBuiltInNoiseSuppressorSupported()
            val adm = JavaAudioDeviceModule.builder(appContext)
                .setUseHardwareAcousticEchoCanceler(useHwAec)
                .setUseHardwareNoiseSuppressor(useHwNs)
                .createAudioDeviceModule()
            audioDeviceModule = adm

            val encoderFactory = DefaultVideoEncoderFactory(egl.eglBaseContext, true, true)
            val decoderFactory = DefaultVideoDecoderFactory(egl.eglBaseContext)

            val factory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(adm)
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()
            peerConnectionFactory = factory

            createPeerConnection(factory)
            setupAudioTrack(factory)
            if (isVideo) {
                setupVideoTrackIfPermitted(factory, egl)
            }
            setSpeakerphoneEnabled(isVideo)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize WebRtcPeerEngine", t)
            listener.onPeerError(t.message ?: "Ошибка инициализации WebRTC")
        }
    }

    fun ensureVideoMediaStarted() {
        if (isDisposed.get()) return
        val factory = peerConnectionFactory ?: return
        val egl = eglBase ?: return
        if (localVideoTrack == null) {
            setupVideoTrackIfPermitted(factory, egl)
        }
        if (localAudioTrack == null) {
            setupAudioTrack(factory)
        }
    }

    private fun setupAudioTrack(factory: PeerConnectionFactory) {
        val hasAudioPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasAudioPerm) {
            Log.w(TAG, "RECORD_AUDIO permission not granted yet; deferring local audio track")
            return
        }
        if (localAudioTrack != null) return

        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        val source = factory.createAudioSource(audioConstraints)
        audioSource = source
        val track = factory.createAudioTrack(AUDIO_TRACK_ID, source).apply {
            setEnabled(true)
        }
        localAudioTrack = track
        peerConnection?.addTrack(track, listOf(STREAM_ID))
    }

    private fun setupVideoTrackIfPermitted(factory: PeerConnectionFactory, egl: EglBase) {
        val hasCamPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCamPerm) {
            Log.w(TAG, "CAMERA permission not granted yet; local camera capture deferred")
            _hasLocalCamera.value = false
            return
        }
        if (localVideoTrack != null) return

        val capturer = createCameraCapturer()
        if (capturer == null) {
            Log.w(TAG, "No camera device available on this device/emulator")
            _hasLocalCamera.value = false
            return
        }

        videoCapturer = capturer
        val texHelper = SurfaceTextureHelper.create("KuoteXCaptureThread", egl.eglBaseContext)
        surfaceTextureHelper = texHelper

        val source = factory.createVideoSource(capturer.isScreencast)
        videoSource = source
        capturer.initialize(texHelper, appContext, source.capturerObserver)
        try {
            capturer.startCapture(VIDEO_WIDTH, VIDEO_HEIGHT, VIDEO_FPS)
            isCapturing.set(true)
        } catch (e: Exception) {
            Log.w(TAG, "Camera startCapture failed: ${e.message}")
            isCapturing.set(false)
        }

        val track = factory.createVideoTrack(VIDEO_TRACK_ID, source).apply {
            setEnabled(true)
        }
        localVideoTrack = track
        _hasLocalCamera.value = true
        peerConnection?.addTrack(track, listOf(STREAM_ID))
        attachedLocalRenderer?.let { renderer ->
            safeAddSink(track, renderer)
        }
    }

    private fun createCameraCapturer(): CameraVideoCapturer? {
        return try {
            val enumerator = Camera2Enumerator(appContext)
            val devices = enumerator.deviceNames
            if (devices.isEmpty()) return null

            val frontName = devices.firstOrNull { enumerator.isFrontFacing(it) }
            val selectedName = frontName ?: devices.firstOrNull()
            isFrontCamera = frontName != null
            selectedName?.let { name ->
                enumerator.createCapturer(name, object : CameraVideoCapturer.CameraEventsHandler {
                    override fun onCameraError(errorDescription: String?) {
                        Log.w(TAG, "Camera error: $errorDescription")
                    }
                    override fun onCameraDisconnected() {
                        Log.w(TAG, "Camera disconnected")
                    }
                    override fun onCameraFreezed(errorDescription: String?) {
                        Log.w(TAG, "Camera freezed: $errorDescription")
                    }
                    override fun onCameraOpening(cameraName: String?) {}
                    override fun onFirstFrameAvailable() {}
                    override fun onCameraClosed() {}
                })
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Camera2Enumerator error: ${t.message}")
            null
        }
    }

    private fun createPeerConnection(factory: PeerConnectionFactory) {
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer()
        )
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            iceTransportsType = PeerConnection.IceTransportsType.ALL
        }

        peerConnection = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                val resolved = newState ?: return
                _iceConnectionState.value = resolved
                _networkQualityLabel.value = when (resolved) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> "Отличное"
                    PeerConnection.IceConnectionState.CHECKING -> "Соединение…"
                    PeerConnection.IceConnectionState.DISCONNECTED -> "Нестабильно"
                    PeerConnection.IceConnectionState.FAILED -> "Потеряно"
                    else -> "Подготовка"
                }
                listener?.onIceConnectionChanged(resolved)
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate?.let { listener?.onLocalIceCandidate(it) }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}

            override fun onAddStream(stream: MediaStream?) {
                val track = stream?.videoTracks?.firstOrNull() ?: return
                handleRemoteVideoTrack(track)
            }

            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dataChannel: DataChannel?) {}
            override fun onRenegotiationNeeded() {}

            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
                val track = receiver?.track() as? VideoTrack ?: return
                handleRemoteVideoTrack(track)
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is VideoTrack) {
                    handleRemoteVideoTrack(track)
                }
            }
        })
    }

    private fun handleRemoteVideoTrack(track: VideoTrack) {
        if (isDisposed.get()) return
        track.setEnabled(true)
        val previous = _remoteVideoTrack.value
        if (previous != null && previous !== track) {
            attachedRemoteRenderer?.let { safeRemoveSink(previous, it) }
        }
        _remoteVideoTrack.value = track
        attachedRemoteRenderer?.let { safeAddSink(track, it) }
        listener?.onRemoteVideoTrackChanged(true)
    }

    fun createOffer(onSuccess: (SessionDescription) -> Unit, onFailure: (String) -> Unit) {
        val pc = peerConnection ?: run {
            onFailure("PeerConnection не инициализирован")
            return
        }
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) {
                    onFailure("Пустой SDP offer")
                    return
                }
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        onSuccess(sdp)
                    }
                    override fun onSetFailure(error: String?) {
                        onFailure(error ?: "Ошибка setLocalDescription")
                    }
                }, sdp)
            }
            override fun onCreateFailure(error: String?) {
                onFailure(error ?: "Ошибка createOffer")
            }
        }, constraints)
    }

    fun createAnswer(onSuccess: (SessionDescription) -> Unit, onFailure: (String) -> Unit) {
        val pc = peerConnection ?: run {
            onFailure("PeerConnection не инициализирован")
            return
        }
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
        }
        pc.createAnswer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) {
                    onFailure("Пустой SDP answer")
                    return
                }
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        onSuccess(sdp)
                    }
                    override fun onSetFailure(error: String?) {
                        onFailure(error ?: "Ошибка setLocalDescription")
                    }
                }, sdp)
            }
            override fun onCreateFailure(error: String?) {
                onFailure(error ?: "Ошибка createAnswer")
            }
        }, constraints)
    }

    fun setRemoteDescription(
        type: SessionDescription.Type,
        sdp: String,
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {}
    ) {
        val pc = peerConnection ?: run {
            onFailure("PeerConnection не инициализирован")
            return
        }
        val desc = SessionDescription(type, sdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                isRemoteDescriptionSet.set(true)
                flushPendingRemoteCandidates()
                onSuccess()
            }
            override fun onSetFailure(error: String?) {
                onFailure(error ?: "Ошибка setRemoteDescription")
            }
        }, desc)
    }

    fun addRemoteIceCandidate(sdpMid: String, sdpMLineIndex: Int, candidate: String) {
        if (isDisposed.get() || candidate.isBlank()) return
        val ice = IceCandidate(sdpMid, sdpMLineIndex, candidate)
        if (!isRemoteDescriptionSet.get()) {
            pendingRemoteIceCandidates.add(ice)
        } else {
            peerConnection?.addIceCandidate(ice)
        }
    }

    private fun flushPendingRemoteCandidates() {
        val pc = peerConnection ?: return
        val copy = pendingRemoteIceCandidates.toList()
        pendingRemoteIceCandidates.clear()
        copy.forEach { pc.addIceCandidate(it) }
    }

    fun setMicrophoneMuted(muted: Boolean) {
        localAudioTrack?.setEnabled(!muted)
        runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.isMicrophoneMute = muted
        }
    }

    fun setLocalVideoEnabled(enabled: Boolean) {
        localVideoTrack?.setEnabled(enabled)
        val capturer = videoCapturer ?: return
        if (enabled && !isCapturing.get()) {
            runCatching {
                capturer.startCapture(VIDEO_WIDTH, VIDEO_HEIGHT, VIDEO_FPS)
                isCapturing.set(true)
            }
        } else if (!enabled && isCapturing.get()) {
            runCatching {
                capturer.stopCapture()
                isCapturing.set(false)
            }
        }
    }

    fun switchCamera(onSwitched: (isFront: Boolean) -> Unit) {
        val camCapturer = videoCapturer ?: return
        camCapturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCameraNow: Boolean) {
                isFrontCamera = isFrontCameraNow
                attachedLocalRenderer?.setMirror(isFrontCameraNow)
                onSwitched(isFrontCameraNow)
            }
            override fun onCameraSwitchError(errorDescription: String?) {
                Log.w(TAG, "Switch camera error: $errorDescription")
            }
        })
    }

    fun setSpeakerphoneEnabled(enabled: Boolean) {
        runCatching {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetType = if (enabled) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                val targetDevice = audioManager.availableCommunicationDevices.firstOrNull { it.type == targetType }
                if (targetDevice != null) {
                    audioManager.setCommunicationDevice(targetDevice)
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = enabled
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = enabled
            }
        }
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        if (isDisposed.get()) return
        if (attachedLocalRenderer !== renderer) {
            attachedLocalRenderer?.let { old ->
                localVideoTrack?.let { safeRemoveSink(it, old) }
            }
            attachedLocalRenderer = renderer
        }
        renderer.setMirror(isFrontCamera)
        localVideoTrack?.let { safeAddSink(it, renderer) }
    }

    fun detachLocalRenderer(renderer: SurfaceViewRenderer) {
        localVideoTrack?.let { safeRemoveSink(it, renderer) }
        if (attachedLocalRenderer === renderer) {
            attachedLocalRenderer = null
        }
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) {
        if (isDisposed.get()) return
        if (attachedRemoteRenderer !== renderer) {
            attachedRemoteRenderer?.let { old ->
                _remoteVideoTrack.value?.let { safeRemoveSink(it, old) }
            }
            attachedRemoteRenderer = renderer
        }
        _remoteVideoTrack.value?.let { safeAddSink(it, renderer) }
    }

    fun detachRemoteRenderer(renderer: SurfaceViewRenderer) {
        _remoteVideoTrack.value?.let { safeRemoveSink(it, renderer) }
        if (attachedRemoteRenderer === renderer) {
            attachedRemoteRenderer = null
        }
    }

    private fun safeAddSink(track: VideoTrack, renderer: SurfaceViewRenderer) {
        runCatching {
            if (track.state() != MediaStreamTrack.State.ENDED) {
                track.addSink(renderer)
            }
        }
    }

    private fun safeRemoveSink(track: VideoTrack, renderer: SurfaceViewRenderer) {
        runCatching {
            track.removeSink(renderer)
        }
    }

    fun dispose() {
        if (!isDisposed.compareAndSet(false, true)) return
        listener = null
        pendingRemoteIceCandidates.clear()

        attachedLocalRenderer?.let { r -> localVideoTrack?.let { safeRemoveSink(it, r) } }
        attachedRemoteRenderer?.let { r -> _remoteVideoTrack.value?.let { safeRemoveSink(it, r) } }
        attachedLocalRenderer = null
        attachedRemoteRenderer = null
        _remoteVideoTrack.value = null

        runCatching {
            if (isCapturing.getAndSet(false)) {
                videoCapturer?.stopCapture()
            }
        }
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null

        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { videoSource?.dispose() }
        videoSource = null

        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null

        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null

        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null

        runCatching { peerConnectionFactory?.dispose() }
        peerConnectionFactory = null

        runCatching { audioDeviceModule?.release() }
        audioDeviceModule = null

        runCatching { eglBase?.release() }
        eglBase = null

        runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                }
                am.isMicrophoneMute = false
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
                am.mode = AudioManager.MODE_NORMAL
            }
        }

        Log.d(TAG, "WebRtcPeerEngine disposed cleanly")
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}
