package com.example.webrtc

import org.junit.Assert.assertEquals
import org.junit.Test

class CallSignalingModelsTest {

    @Test
    fun `resolvePeerUserId extracts other participant from deterministic direct chatId`() {
        val peer = CallManager.resolvePeerUserId(
            chatId = "direct_alice123_bob456",
            currentUserId = "alice123"
        )
        assertEquals("bob456", peer)

        val peerReversed = CallManager.resolvePeerUserId(
            chatId = "direct_alice123_bob456",
            currentUserId = "bob456"
        )
        assertEquals("alice123", peerReversed)
    }

    @Test
    fun `resolvePeerUserId falls back to chatId for non-direct chats`() {
        assertEquals("user_789", CallManager.resolvePeerUserId("user_789", "alice123"))
        assertEquals("alice123", CallManager.resolvePeerUserId("", "alice123"))
    }

    @Test
    fun `CallSignalStatus parses case insensitively and defaults to ENDED`() {
        assertEquals(CallSignalStatus.RINGING, CallSignalStatus.fromRaw("ringing"))
        assertEquals(CallSignalStatus.ACTIVE, CallSignalStatus.fromRaw("ACTIVE"))
        assertEquals(CallSignalStatus.DECLINED, CallSignalStatus.fromRaw("declined"))
        assertEquals(CallSignalStatus.MISSED, CallSignalStatus.fromRaw("MISSED"))
        assertEquals(CallSignalStatus.ENDED, CallSignalStatus.fromRaw("unknown_value"))
        assertEquals(CallSignalStatus.ENDED, CallSignalStatus.fromRaw(null))
    }

    @Test
    fun `sanitizeId strips invalid characters and bounds length`() {
        val sanitized = FirebaseCallSignalingRepository.sanitizeId("call/id:with*bad#chars!")
        assertEquals("call_id_with_bad_chars_", sanitized)

        val longId = "a".repeat(200)
        assertEquals(128, FirebaseCallSignalingRepository.sanitizeId(longId).length)
    }
}
