package com.example.auth

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.ui.HeaderSearchAction
import com.example.ui.HeaderSearchVisibility
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountSwitchDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun searchActionFollowsScrollDirectionAndOpensSearch() {
        val state = HeaderSearchVisibility()
        var opened = false
        compose.setContent { MaterialTheme { HeaderSearchAction(state.visible) { opened = true } } }
        val action = compose.onNodeWithTag("chat_header_search")
        action.assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(opened); state.onScroll(-20f, 10f) }
        action.assertDoesNotExist()
        compose.runOnIdle { state.onScroll(20f, 10f) }
        action.assertIsDisplayed()
    }

    @Test fun twoFirebaseLoginsSurviveReopeningAndExplicitSignOutRemovesOnlyOne() {
        // Never use the project's default Firebase app or real accounts here.
        assumeTrue(InstrumentationRegistry.getArguments().getString("localAuth") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test-" + UUID.randomUUID().toString()
        val options = FirebaseOptions.Builder()
            .setApplicationId("1:123456789:android:1234567890abcdef")
            .setApiKey("fake-api-key")
            .setProjectId("demo-kuotex-accounts")
            .build()
        val instances = mutableMapOf<String, FirebaseAuth>()
        fun auth(app: FirebaseApp): FirebaseAuth = instances.getOrPut(app.name) {
            FirebaseAuth.getInstance(app).apply { useEmulator("127.0.0.1", 19099) }
        }
        fun open() = FirebaseApp.initializeApp(context, options, name)
        fun close() {
            instances.clear()
            FirebaseApp.getApps(context).filter { it.name == name || it.name.startsWith("KuoteX-account-$name-") }
                .forEach { it.delete() }
        }
        try {
            runBlocking {
                val app = open()
                val initial = auth(app)
                val saved = SavedFirebaseAccounts(app, ::auth)
                val first = initial.createUserWithEmailAndPassword("a-$name@example.test", UUID.randomUUID().toString()).await().user!!.uid
                saved.retainCurrent()
                val second = initial.createUserWithEmailAndPassword("b-$name@example.test", UUID.randomUUID().toString()).await().user!!.uid
                assertNotEquals(first, second)
                assertNull(saved.restore("missing"))
                assertEquals(second, initial.currentUser?.uid)
                assertEquals(first, saved.restore(first)?.uid)
                assertEquals(first, initial.currentUser?.uid)
                close()
                val reopened = open()
                val sessions = SavedFirebaseAccounts(reopened, ::auth)
                val active = auth(reopened)
                assertEquals(first, active.currentUser?.uid)
                assertEquals(second, sessions.restore(second)?.uid)
                assertEquals(second, active.currentUser?.uid)
                sessions.forget(second)
                active.signOut()
                assertNull(sessions.restore(second))
                assertEquals(first, sessions.restore(first)?.uid)
                assertEquals(first, active.currentUser?.uid)
            }
        } finally {
            instances.values.forEach { it.signOut() }
            close()
        }
    }
}
