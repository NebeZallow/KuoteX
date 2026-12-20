package com.example.auth

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.tasks.await

/**
 * Keep the default app as the sole identity used by Firestore, Storage and FCM.
 * Named apps hold inactive logins using Firebase Auth's own persistent store.
 * An account row in Room is never sufficient to establish a session.
 */
internal class SavedFirebaseAccounts(
    private val app: FirebaseApp = FirebaseApp.getInstance(),
    private val authFor: (FirebaseApp) -> FirebaseAuth = { FirebaseAuth.getInstance(it) }
) {
    private val primary get() = authFor(app)

    private fun slot(uid: String): FirebaseAuth {
        require(uid.isNotBlank())
        val name = "KuoteX-account-${app.name}-$uid"
        val secondary = synchronized(lock) {
            FirebaseApp.getApps(app.applicationContext).firstOrNull { it.name == name }
                ?: FirebaseApp.initializeApp(app.applicationContext, app.options, name)
        }
        return authFor(secondary)
    }

    suspend fun retainCurrent() {
        val user = primary.currentUser?.takeUnless { it.isAnonymous } ?: return
        val saved = slot(user.uid)
        saved.updateCurrentUser(user).await()
        check(saved.currentUser?.uid == user.uid && primary.currentUser?.uid == user.uid)
    }

    fun forget(uid: String) {
        val saved = slot(uid)
        if (saved.currentUser?.uid == uid) saved.signOut()
    }

    suspend fun restore(uid: String, beforeChange: suspend () -> Unit = {}): FirebaseUser? {
        val original = primary.currentUser
        if (original?.uid == uid && !original.isAnonymous) return original
        val saved = slot(uid)
        val user = saved.currentUser?.takeIf { it.uid == uid && !it.isAnonymous } ?: return null
        try {
            // Validate with Firebase before changing the active identity. A network
            // error is recoverable and must not discard either account.
            user.reload().await()
        } catch (_: FirebaseAuthInvalidUserException) {
            saved.signOut()
            return null
        }
        val valid = saved.currentUser?.takeIf { it.uid == uid && !it.isAnonymous } ?: return null
        check(primary.currentUser?.uid == original?.uid)
        retainCurrent()
        beforeChange()
        check(primary.currentUser?.uid == original?.uid)
        primary.updateCurrentUser(valid).await()
        return checkNotNull(primary.currentUser?.takeIf { it.uid == uid && !it.isAnonymous })
    }

    private companion object {
        val lock = Any()
    }
}
