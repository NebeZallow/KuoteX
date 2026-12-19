package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import android.graphics.Canvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import com.example.ui.navigation.AppDestinations
import com.example.ui.theme.KuoteXTheme
import com.example.ui.theme.kuoteXPalette
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h820dp-xhdpi")
class KuoteXStyleTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun mainTabsRetainSelectionAndHideInConversation() {
        val routes = listOf(AppDestinations.CHAT_LIST, AppDestinations.CONTACTS, AppDestinations.CALLS,
            AppDestinations.MY_PROFILE, AppDestinations.SETTINGS)
        lateinit var controller: NavHostController
        compose.setContent {
            controller = rememberNavController()
            val entry by controller.currentBackStackEntryAsState()
            val route = entry?.destination?.route
            Column {
                NavHost(controller, routes.first(), Modifier.weight(1f),
                    enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }) {
                    routes.forEach { name -> composable(name) { Text(name) } }
                    composable("chat/{id}") { Text("Conversation") }
                }
                if (route != null && isMainSection(route)) {
                    KuoteXNavigation(route, 120, null) { controller.navigateToTopLevel(it) }
                }
            }
        }
        for (route in routes + routes.first()) {
            compose.onNodeWithTag("main_tab_$route").performClick().assertIsSelected()
            compose.onNodeWithText(route).assertExists()
        }
        compose.runOnIdle { controller.navigate("chat/1") }
        compose.onNodeWithContentDescription("Чаты").assertDoesNotExist()
        compose.runOnIdle { assertTrue(controller.popBackStack()) }
        compose.onNodeWithContentDescription("Чаты").assertIsSelected()
        compose.runOnIdle { assertNull(controller.previousBackStackEntry) }
        assertFalse(isMainSection("settings/profile"))
    }

    @Test
    fun compactNavigationKeepsAccessibleNamesAndTouchTargets() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.6f)) {
                Box(Modifier.width(320.dp)) {
                    KuoteXNavigation(AppDestinations.CHAT_LIST, 102, null) {}
                }
            }
        }
        listOf("Чаты", "Контакты", "Звонки", "Профиль", "Настройки").forEach {
            compose.onNodeWithContentDescription(it).assertHasClickAction()
                .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun textContrastOnDefaultSurfacesAndCustomAccent() {
        val options = listOf(false, true).flatMap { listOf(it to null, it to Color.Yellow) }
        for ((night, accent) in options) {
            with(kuoteXPalette(night, customPrimary = accent)) {
                for ((ink, fill) in listOf(onSurface to surface, onSurfaceVariant to surface,
                    onPrimaryContainer to primaryContainer, onPrimary to primary, error to surface,
                    onError to error, onSurfaceVariant to surfaceContainerHighest)) {
                    val a = ink.luminance()
                    val b = fill.luminance()
                    assertTrue("$ink on $fill", (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f) >= 4.5f)
                }
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun renderInboxComponentsInBothThemes() {
        lateinit var view: android.view.View
        val night = mutableStateOf(false)
        compose.setContent {
            view = LocalView.current
            KuoteXTheme(night.value) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Column(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 10.dp)) {
                        Text("KuoteX", Modifier.padding(14.dp), style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.primary)
                        OutlinedTextField("", {}, Modifier.fillMaxWidth().padding(6.dp),
                            placeholder = { Text("Поиск") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                            colors = kuoteXSearchColors(), shape = CircleShape, singleLine = true)
                        ChatListItem(Chat("saved_messages", "Избранное", lastMessage = "Идеи для путешествия", isPinned = true), onClick = {})
                        ChatListItem(Chat("a", "Анна", lastMessage = "До встречи!", unreadCount = 3), onClick = {})
                        ChatListItem(Chat("b", "Илья", lastMessage = "Открытие в пятницу", isMuted = true, unreadCount = 12), onClick = {})
                        ChatListItem(Chat("c", "Мария", lastMessage = ""), draftText = "Как дела?", onClick = {})
                    }
                    KuoteXNavigation(AppDestinations.CHAT_LIST, 3, null) {}
                }
            }
        }
        for (dark in listOf(false, true)) {
            compose.runOnIdle { night.value = dark }
            compose.onNodeWithContentDescription("Чаты").assertIsSelected()
            val image = compose.runOnIdle {
                Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                    view.draw(Canvas(it))
                }
            }
            assertTrue(image.width > 0 && image.height > 0)
            val directory = File("build/reports/kuotex").apply { mkdirs() }
            File(directory, if (dark) "night.png" else "day.png").outputStream().use {
                assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
    }
}
