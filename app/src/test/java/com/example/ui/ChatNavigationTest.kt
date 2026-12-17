package com.example.ui

import android.app.Application
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ChatNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun doubleTapDoesNotDuplicateChatOrDiscardPreviousDestination() {
        lateinit var controller: NavHostController
        compose.setContent {
            controller = rememberNavController()
            NavHost(controller, "list", enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None }) {
                composable("list") { Text("Inbox") }
                composable("chat/{id}") { entry ->
                    val id = entry.arguments?.getString("id")
                    key(id) {
                        val expanded = rememberSaveable { mutableStateOf(false) }
                        Text("$id-${expanded.value}", Modifier.clickable { expanded.value = true })
                    }
                }
            }
        }
        compose.runOnIdle {
            assertFalse(controller.popBackStackSafe())
            controller.navigateSafe("chat/alice")
            controller.navigateSafe("chat/alice")
        }
        compose.onNodeWithText("alice-false").performClick()
        compose.onNodeWithText("alice-true").assertExists()
        compose.runOnIdle { controller.navigateSafe("chat/bob") }
        compose.runOnIdle {
            assertEquals("bob", controller.currentBackStackEntry?.arguments?.getString("id"))
            assertEquals("alice", controller.previousBackStackEntry?.arguments?.getString("id"))
        }
        compose.onNodeWithText("bob-false").assertExists()
        compose.runOnIdle { assertTrue(controller.popBackStackSafe()) }
        compose.onNodeWithText("alice-true").assertExists()
        compose.runOnIdle { assertTrue(controller.popBackStackSafe()) }
        compose.onNodeWithText("Inbox").assertExists()
    }
}
