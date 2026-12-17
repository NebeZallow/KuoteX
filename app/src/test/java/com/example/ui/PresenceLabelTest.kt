package com.example.ui

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PresenceLabelTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun animatedStatusRemovesOldTextAndHandlesRapidReturn() {
        val status = mutableStateOf(PresenceStatus("В сети", true))
        // The halo runs continuously. Advance the finite label transition explicitly.
        compose.mainClock.autoAdvance = false
        fun update(next: PresenceStatus) {
            compose.runOnIdle {
                status.value = next
                Snapshot.sendApplyNotifications()
            }
        }
        compose.setContent {
            PresenceLabel(status.value.label, status.value.online, MaterialTheme.typography.labelSmall)
        }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("В сети").assertExists()
        update(PresenceStatus("был(а) недавно"))
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithText("был(а) недавно").assertExists()
        compose.onNodeWithText("В сети").assertDoesNotExist()
        update(PresenceStatus("был(а) неделю назад"))
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText("был(а) неделю назад").assertExists()
        update(PresenceStatus("В сети", true))
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithText("В сети").assertExists()
        compose.onNodeWithText("был(а) неделю назад").assertDoesNotExist()
        compose.onNodeWithText("был(а) недавно").assertDoesNotExist()
        update(PresenceStatus(""))
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithText("В сети").assertDoesNotExist()
    }
}
