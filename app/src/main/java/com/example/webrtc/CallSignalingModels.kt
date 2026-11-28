package com.example.webrtc

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

enum class CallSignalStatus(val wireValue: String) {
    RINGING("RINGING"),
    ACTIVE("ACTIVE"),
    DECLINED("DECLINED"),
    ENDED("ENDED"),
    MISSED("MISSED");

    companion object {
        fun fromRaw(raw: String?): CallSignalStatus {
            return entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: ENDED
        }
    }
}

enum class CallDisplayMode {
    FULLSCREEN,
    FLOATING_OVERLAY,
    HIDDEN
}

@Keep
@IgnoreExtraProperties
data class SdpPayload(
    val type: String = "",
    val sdp: String = ""
)

@Keep
@IgnoreExtraProperties
data class IceCandidatePayload(
    val senderId: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    val candidate: String = ""
)

@Keep
@IgnoreExtraProperties
data class FirestoreCallDoc(
    @DocumentId
    val id: String = "",
    val callerId: String = "",
    val calleeId: String = "",
    val chatId: String = "",
    val participantIds: List<String> = emptyList(),
    val callerName: String = "",
    val calleeName: String = "",
    val callerAvatarUrl: String = "",
    @get:PropertyName("isVideo")
    @PropertyName("isVideo")
    val isVideo: Boolean = true,
    val status: String = CallSignalStatus.RINGING.wireValue,
    val offer: SdpPayload? = null,
    val answer: SdpPayload? = null,
    @ServerTimestamp
    val createdAt: Timestamp? = null,
    @ServerTimestamp
    val updatedAt: Timestamp? = null,
    val endedAt: Timestamp? = null
) {
    fun toStatus(): CallSignalStatus = CallSignalStatus.fromRaw(status)
}

data class ActiveCallUiState(
    val callId: String? = null,
    val chatId: String = "",
    val peerUserId: String = "",
    val peerName: String = "",
    val peerAvatarUrl: String = "",
    val isVideo: Boolean = true,
    val isIncoming: Boolean = false,
    val connectionState: CallConnectionState = CallConnectionState.IDLE,
    val displayMode: CallDisplayMode = CallDisplayMode.HIDDEN,
    val isMuted: Boolean = false,
    val isLocalVideoEnabled: Boolean = true,
    val isRemoteVideoEnabled: Boolean = false,
    val isSpeakerphone: Boolean = true,
    val isFrontCamera: Boolean = true,
    val hasLocalCamera: Boolean = false,
    val hasRemoteVideoTrack: Boolean = false,
    val durationSeconds: Int = 0,
    val networkQuality: String = "Excellent",
    val iceStateLabel: String = "ICE: NEW",
    val errorMessage: String? = null
)
