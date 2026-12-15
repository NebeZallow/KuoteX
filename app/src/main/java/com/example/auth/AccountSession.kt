package com.example.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Firebase can notify the listener before the sign-in task returns its profile. */
internal class AccountSession(private val currentUid: () -> String?) {
    sealed interface State {
        data object Idle : State
        data class Ready(val uid: String) : State
        data class Failed(val uid: String) : State
    }

    private val mutex = Mutex()
    private val mutableState = MutableStateFlow<State>(State.Idle)
    val state = mutableState.asStateFlow()

    fun reset() {
        mutableState.value = State.Idle
    }

    suspend fun prepare(
        uid: String,
        force: Boolean = false,
        activate: suspend () -> Boolean
    ): Boolean = mutex.withLock {
        if (uid.isBlank() || uid != currentUid()) return@withLock false
        if (!force && mutableState.value == State.Ready(uid)) return@withLock true
        if (!force && mutableState.value == State.Failed(uid)) return@withLock false
        reset()
        val success = try {
            activate()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (uid != currentUid()) return@withLock false
        mutableState.value = if (success) State.Ready(uid) else State.Failed(uid)
        success
    }
}
