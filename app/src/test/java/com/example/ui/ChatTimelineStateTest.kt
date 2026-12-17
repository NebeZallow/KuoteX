package com.example.ui

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatTimelineStateTest {
    @Test
    fun briefNavigationKeepsSnapshotButStopsRoomCollection() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val source = MutableSharedFlow<List<Message>>(extraBufferCapacity = 1)
        val timeline = ChatTimelineState(source)
        try {
            val visible = timeline.messages.launchIn(backgroundScope)
            runCurrent()
            assertNull(timeline.messages.value)
            assertEquals(1, source.subscriptionCount.value)
            source.emit(emptyList())
            runCurrent()
            visible.cancel()
            runCurrent()
            assertEquals(0, source.subscriptionCount.value)
            advanceTimeBy(5_000)
            val returned = timeline.messages.launchIn(backgroundScope)
            runCurrent()
            assertEquals(emptyList<Message>(), timeline.messages.value)
            assertEquals(1, source.subscriptionCount.value)
            returned.cancel()
            runCurrent()
            advanceTimeBy(30_001)
            assertNull(timeline.messages.value)
        } finally {
            timeline.viewModelScope.cancel()
            runCurrent()
            Dispatchers.resetMain()
        }
    }
}
