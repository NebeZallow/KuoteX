package com.example.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PresenceStatusTest {
    private val stamp = 1_770_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour
    private val connected = UserPresence("friend", true, stamp)

    @Test
    fun russianLabelsAndBoundaries() {
        val left = connected.copy(isOnline = false)
        for ((age, label) in listOf(
            0L to "недавно", 5 * minute - 1 to "недавно", 5 * minute to "5 минут назад",
            11 * minute to "11 минут назад", 21 * minute to "21 минуту назад",
            22 * minute to "22 минуты назад", hour to "час назад", 4 * hour to "4 часа назад",
            14 * hour to "14 часов назад", 21 * hour to "21 час назад",
            day to "вчера", 2 * day to "2 дня назад", 6 * day to "6 дней назад",
            7 * day to "неделю назад", 14 * day to "2 недели назад", 29 * day to "4 недели назад",
            30 * day to "месяц назад", 60 * day to "2 месяца назад", 90 * day to "давно"
        )) {
            assertEquals(PresenceStatus("был(а) $label"), left.statusAt(stamp + age))
        }
        assertNull(left.nextChange(stamp + 90 * day))
        assertNull(connected.copy(lastSeen = 0).statusAt(stamp))
        assertEquals(PresenceStatus("В сети", true), connected.statusAt(stamp - minute))
    }

    @Test
    fun expiryAndRelativeTimesAdvanceWithoutSnapshotEvents() = runTest {
        val source = MutableStateFlow<UserPresence?>(connected)
        val seen = mutableListOf<PresenceStatus?>()
        presenceUpdates(source) { stamp + testScheduler.currentTime }
            .onEach { seen.add(it) }.launchIn(backgroundScope)
        runCurrent()
        assertEquals(PresenceStatus("В сети", true), seen.single())
        advanceTimeBy(ONLINE_TTL_MS - 1)
        runCurrent()
        assertEquals(1, seen.size)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(PresenceStatus("был(а) недавно"), seen.last())
        advanceTimeBy(5 * minute - ONLINE_TTL_MS)
        runCurrent()
        assertEquals(PresenceStatus("был(а) 5 минут назад"), seen.last())
        advanceTimeBy(55 * minute)
        runCurrent()
        assertEquals(PresenceStatus("был(а) час назад"), seen.last())
    }

    @Test
    fun foregroundRefreshExtendsLeaseAndBackgroundImmediatelyClearsIt() = runTest {
        val source = MutableStateFlow<UserPresence?>(connected)
        val seen = mutableListOf<PresenceStatus?>()
        presenceUpdates(source) { stamp + testScheduler.currentTime }
            .onEach { seen.add(it) }.launchIn(backgroundScope)
        runCurrent()
        advanceTimeBy(HEARTBEAT_MS)
        source.value = connected.copy(lastSeen = stamp + testScheduler.currentTime)
        runCurrent()
        advanceTimeBy(ONLINE_TTL_MS - HEARTBEAT_MS + 1)
        runCurrent()
        assertEquals(PresenceStatus("В сети", true), seen.single())
        source.value = connected.copy(isOnline = false, lastSeen = stamp + testScheduler.currentTime)
        runCurrent()
        assertEquals(PresenceStatus("был(а) недавно"), seen.last())
        source.value = null
        runCurrent()
        advanceTimeBy(10 * minute)
        runCurrent()
        assertNull(seen.last())
        assertEquals(3, seen.size)
    }

    @Test
    fun directChatIdentifiersRespectTheActiveAccount() {
        assertEquals("user_2", peerForPresence("direct_user_1_user_2", "user_1"))
        assertEquals("user_1", peerForPresence("direct_user_1_user_2", "user_2"))
        assertEquals("person", peerForPresence("person", "viewer"))
        assertNull(peerForPresence("direct_alice_bob", "other"))
        assertNull(peerForPresence("saved_messages", "alice"))
        assertNull(peerForPresence("direct_alice_bob", null))
        assertNull(peerForPresence("malformed/path", "alice"))
    }

    @Test
    fun exitOnlyClearsOwnConfirmedOrInFlightUpdate() {
        assertTrue(ownsPresence(123L, 123L, 135L))
        assertTrue(ownsPresence(135L, 123L, 135L))
        assertFalse(ownsPresence(145L, 123L, 135L))
        assertFalse(ownsPresence(null, 0L, 0L))
    }
}
