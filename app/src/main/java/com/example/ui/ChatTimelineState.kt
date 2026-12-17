package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/** Scoped to a navigation entry. Null means the first Room snapshot has not arrived. */
internal class ChatTimelineState(source: Flow<List<Message>>) : ViewModel() {
    val messages = source.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 30_000),
        null
    )
}
