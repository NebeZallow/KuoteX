package com.example.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSessionTest {
    @Test
    fun signInAndFirebaseListenerActivateOneProfileAfterCommit() = runBlocking {
        val session = AccountSession { "google-user" }
        val started = CompletableDeferred<Unit>()
        val committed = CompletableDeferred<Unit>()
        var writes = 0
        val login = async {
            session.prepare("google-user") {
                writes++
                started.complete(Unit)
                committed.await()
                true
            }
        }
        started.await()
        val listener = async { session.prepare("google-user") { writes++; true } }
        assertEquals(AccountSession.State.Idle, session.state.value)
        committed.complete(Unit)
        assertTrue(login.await())
        assertTrue(listener.await())
        assertEquals(1, writes)
        assertEquals(AccountSession.State.Ready("google-user"), session.state.value)
    }

    @Test
    fun changedUidCannotFinishAnEarlierSignIn() = runBlocking {
        var current = "first"
        val session = AccountSession { current }
        assertFalse(session.prepare("first") { current = "second"; true })
        assertFalse(session.prepare("first") { error("stale login") })
        assertTrue(session.prepare("second") { true })
        assertEquals(AccountSession.State.Ready("second"), session.state.value)
        session.reset()
        assertEquals(AccountSession.State.Idle, session.state.value)
    }

    @Test
    fun failedLocalActivationWaitsForExplicitRetry() = runBlocking {
        val session = AccountSession { "user" }
        assertFalse(session.prepare("user") { error("database unavailable") })
        assertEquals(AccountSession.State.Failed("user"), session.state.value)
        assertFalse(session.prepare("user") { true })
        assertTrue(session.prepare("user", force = true) { true })
        assertEquals(AccountSession.State.Ready("user"), session.state.value)
    }

    @Test
    fun cancelledLoginDoesNotLockOutRestoration() = runBlocking {
        val session = AccountSession { "user" }
        val failure = runCatching { session.prepare("user") { throw CancellationException() } }
        assertTrue(failure.exceptionOrNull() is CancellationException)
        assertEquals(AccountSession.State.Idle, session.state.value)
        assertTrue(session.prepare("user") { true })
    }
}
