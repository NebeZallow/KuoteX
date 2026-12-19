package com.example.ui

import com.example.data.story.StoryRecord
import org.junit.Assert.*
import org.junit.Test

class StoryBehaviorTest {
    private fun story(id: String, author: String, time: Long, read: Boolean = false, type: String = "profile") =
        StoryRecord(id = id, owner = author, ownerType = type, ownerName = author, ownerAvatar = "",
            mediaUrl = "", mediaType = "text", caption = id, privacy = "everyone", durationHours = 24,
            expiresAt = Long.MAX_VALUE, archiveAt = Long.MAX_VALUE, createdAt = time, editedAt = time,
            allowScreenshots = true, reactionsCount = 0, reactionEmoji = null, viewersCount = 0, isViewed = read)

    @Test fun oneGroupPerAuthorWithUnseenBeforeReadAndOldestFrameFirst() {
        val groups = storyGroups(listOf(story("a2", "a", 3), story("a1", "a", 1, true),
            story("b", "b", 5, true), story("c", "a", 4, type = "channel")))
        assertEquals(listOf(listOf("c"), listOf("a1", "a2"), listOf("b")), groups.map { g -> g.map { it.id } })
    }

    @Test fun privateAudiencesAreIndependentAndNeverWidenWhenEmpty() {
        val registered = setOf("a", "b", "c")
        val close = setOf("a", "former")
        val selected = setOf("b")
        fun recipients(mode: TelegramStoryAudience) = storyAudience(mode, registered, close, selected)
        assertEquals(listOf("a"), recipients(TelegramStoryAudience.CLOSE_FRIENDS))
        assertEquals(listOf("b"), recipients(TelegramStoryAudience.SELECTED))
        assertEquals(registered, recipients(TelegramStoryAudience.CONTACTS).toSet())
        assertTrue(recipients(TelegramStoryAudience.EVERYONE).isEmpty())
        assertTrue(storyAudience(TelegramStoryAudience.CLOSE_FRIENDS, registered, emptySet(), selected).isEmpty())
    }

    @Test fun storyNotificationsRespectContactsChannelsBlocksAndOverrides() {
        val chats = listOf(
            Chat(id = "a", title = "News", lastMessage = "", isChannel = true),
            Chat(id = "b", title = "Muted", lastMessage = "", isChannel = true, isMuted = true),
            Chat(id = "c", title = "Blocked", lastMessage = "", isChannel = true, isBlocked = true)
        )
        val result = storyRecipients("me", setOf("me", "contact", "muted"), chats,
            setOf("profile:other", "channel:c"), setOf("profile:muted"))
        assertEquals(setOf("profile:contact", "profile:other", "channel:a"), result)
    }

    @Test fun publicationTimeUsesRealElapsedTime() {
        assertEquals("только что", storyTime(2000, 1000))
        assertEquals("12 мин. назад", storyTime(1000, 721000))
        assertEquals("2 ч. назад", storyTime(1000, 7201000))
    }
}
