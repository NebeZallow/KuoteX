package com.example.ui.contacts

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.Contact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp")
class PeerContactEditorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun previewAndValidateBeforeSavingPrivateContact() {
        var saved: Pair<String, String>? = null
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                PeerContactEditor("uid", "Александра", null, null, "в сети", {}) { name, note, _ ->
                    saved = name to note
                }
            }
        }
        val name = compose.onNodeWithTag("peer_contact_name")
        val save = compose.onNodeWithTag("peer_contact_save")
        name.assertTextEquals("Александра")
        name.performTextClearance()
        save.assertIsNotEnabled()
        name.performTextReplacement("  Саша ")
        compose.onNodeWithTag("peer_contact_last_name").performTextReplacement(" Петрова ")
        val note = compose.onNodeWithTag("peer_contact_note")
        note.performScrollTo().performTextReplacement("я".repeat(128))
        compose.onNodeWithText("0").assertExists()
        note.performTextReplacement("в".repeat(129))
        compose.onNodeWithText("0").assertExists()
        note.performTextReplacement("  Коллега ")
        save.assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals("Саша Петрова" to "Коллега", saved) }
    }

    @Test fun anEditCanBeCancelledWithoutSaving() {
        var dismissed = false
        compose.setContent {
            PeerContactEditor("uid", "Александра", Contact("uid", "Саша Иванова", null, true, "работа"),
                null, null, { dismissed = true }) { _, _, _ -> error("Unexpected save") }
        }
        compose.onNodeWithText("Изменить контакт").assertExists()
        compose.onNodeWithTag("peer_contact_name").assertTextEquals("Саша")
        compose.onNodeWithTag("peer_contact_last_name").assertTextEquals("Иванова")
        compose.onNodeWithTag("peer_contact_note").assertTextContains("работа")
        compose.onNodeWithContentDescription("Назад").performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }
}
