package com.example.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import android.util.Log

sealed class InboundEvent {
    data class NewMessage(
        val messageId: String,
        val chatId: String,
        val senderId: String,
        val text: String,
        val timestamp: Long
    ) : InboundEvent()
    
    data class ReadReceipt(
        val chatId: String,
        val messageId: String
    ) : InboundEvent()
    
    data class UserTyping(
        val chatId: String,
        val userId: String
    ) : InboundEvent()

    data class PresenceUpdate(
        val userId: String,
        val isOnline: Boolean,
        val lastSeen: Long
    ) : InboundEvent()
}

class WebSocketManager(private val okHttpClient: OkHttpClient) {
    
    private var webSocket: WebSocket? = null
    
    private val _events = MutableSharedFlow<InboundEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<InboundEvent> = _events.asSharedFlow()
    
    private var isConnected = false
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    private val reconnectDelayMs = 3000L

    fun connect() {
        if (isConnected) return
        isConnected = true
        Log.d("WebSocketManager", "Connected to mock WS")
        
        scope.launch {
            while (isConnected) {
                delay(10000)
                // Optionally emit mock events here
            }
        }
    }
    
    private fun scheduleReconnect() {
        scope.launch {
            delay(reconnectDelayMs)
            connect()
        }
    }
    
    fun disconnect() {
        webSocket?.close(1000, "User offline")
        webSocket = null
        isConnected = false
    }
    
    fun sendMessage(text: String) {
        webSocket?.send(text)
    }
}
