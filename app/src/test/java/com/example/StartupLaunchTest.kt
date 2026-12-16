package com.example

import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.data.SecureDatabaseHelper
import com.example.di.Injector
import com.example.utils.CrashReporter
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = KuoteXApplication::class)
class StartupLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @After
    fun tearDown() {
        try {
            if (GlobalContext.getOrNull() != null) {
                stopKoin()
            }
        } catch (_: Throwable) {
        }
    }

    @Test
    fun coldStart_rendersSplashAndAuthWithoutCrash(): Unit {
        // Wait for the signed-out UI so a still-running splash cannot pass the startup checks.
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 30_000L) {
            composeRule.mainClock.advanceTimeBy(500L)
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("google_sign_in_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("send_sms_code_button").assertExists()
        composeRule.onNodeWithTag("google_sign_in_button").assertExists()
        composeRule.onNodeWithText("CRASH:", substring = true).assertDoesNotExist()

        val activity = composeRule.activity
        assertFalse("MainActivity should not be finishing after cold start", activity.isFinishing)
        assertFalse("MainActivity should not be destroyed after cold start", activity.isDestroyed)
        assertNull("No uncaught crash should be recorded on startup", CrashReporter.getLastCrash(activity))

        // Verify Room and dependency injection initialization.
        val db = SecureDatabaseHelper.getInstance(activity).database
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            db.botDao().getAllCustomBotsSync()
        }
        Injector.get().messengerRepository

        // Verify FirebaseApp + Firestore custom database ID initialized from google-services.json & firebase_applet_config.xml
        org.junit.Assert.assertTrue(
            "FirebaseApp should be initialized when google-services.json is present",
            com.google.firebase.FirebaseApp.getApps(activity).isNotEmpty()
        )
        org.junit.Assert.assertFalse(
            "Firestore database ID should be configured",
            com.example.data.FirestoreClientProvider.getDatabaseId(activity).isNullOrBlank()
        )
    }
}
