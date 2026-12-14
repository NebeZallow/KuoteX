package com.example.data

import com.example.ui.UserAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserDirectoryTest {
    private val fallback = defaultDirectoryHandle("abc12345", "podkinmitya@example.com")
    private val generated = DirectoryProfile(fallback, "Дмитрий")
    private val chosen = DirectoryProfile.from(" @XeRoliks ", " Дмитрий ", fallback)

    @Test fun onlyPublicFieldsAreIndexed() {
        assertEquals("@podkinmitya", fallback)
        assertEquals(mapOf(
            "username" to "@xeroliks",
            "display_name" to "Дмитрий",
            "display_name_lower" to "дмитрий"
        ), chosen.fields())
    }

    @Test fun legacyEmailAndPhoneAreNotPublished() {
        for (name in listOf("+7 (999) 123-45-67", "user@example.com", "Name user@example.com", " ")) {
            assertEquals("podkinmitya", DirectoryProfile.from("user@example.com", name, fallback).displayName)
        }
        assertEquals(fallback, DirectoryProfile.from("@+79991234567", "", fallback).username)
        assertEquals("@user_abc12345", defaultDirectoryHandle("abc12345", "79991234567@example.com"))
        assertFalse(DirectoryProfile.from("12345", "", fallback).displayName.all { it.isDigit() })
    }

    @Test fun emailAndGoogleRegistrationKeepTheChosenHandle() {
        assertEquals(chosen, resolveDirectoryProfile(chosen, null, fallback, null, false))
        assertEquals(chosen, resolveDirectoryProfile(chosen, generated, fallback, null, false))
        // A legacy private profile may already have been migrated before the user's first launch.
        assertEquals(chosen, resolveDirectoryProfile(chosen, generated, fallback, null, true))
    }

    @Test fun reinstallAndReturningDeviceRestoreTheServerNameUnlessEditedLocally() {
        assertEquals(chosen, resolveDirectoryProfile(generated, chosen, fallback, null, true))
        assertEquals(chosen, resolveDirectoryProfile(generated, chosen, fallback, null, false))
        assertEquals(chosen, resolveDirectoryProfile(generated, chosen, fallback, generated.identity, true))
        val edited = chosen.copy(username = "@new_name")
        assertEquals(edited, resolveDirectoryProfile(edited, chosen, fallback, chosen.identity, true))
    }

    @Test fun localAndLiveResultsPreferExactRemoteMatchAndExcludeSelf() {
        val me = UserAccount("me", "@xeroliks_me", "Myself", "")
        val localOnly = UserAccount("local", "@xeroliks2", "Local", "")
        val friend = UserAccount("firebaseUid", chosen.username, chosen.displayName, "")
        val old = friend.copy(username = "@xeroliks_old")
        val results = mergeUserSearch("XeRoliks", listOf(localOnly, old), DirectoryPage(listOf(me, friend, friend)), me.id)
        assertEquals(listOf(friend, localOnly), results.users)
        assertEquals(setOf(friend.id), results.directoryUserIds)
        assertEquals(listOf(friend), mergeUserSearch("ДМИ", emptyList(), DirectoryPage(listOf(friend)), me.id).users)
    }

    @Test fun unavailableAndEmptyDirectoryAreDistinct() {
        val local = UserAccount("local", "@podkinmitya", "Local", "")
        val offline = mergeUserSearch("podkin", listOf(local), DirectoryPage(status = DirectoryStatus.UNAVAILABLE), "me")
        assertEquals(listOf(local), offline.users)
        assertEquals(DirectoryStatus.UNAVAILABLE, offline.directoryStatus)
        assertTrue(offline.directoryUserIds.isEmpty())
        val empty = mergeUserSearch("missing", emptyList(), DirectoryPage(), "me")
        assertTrue(empty.isEmpty)
        assertEquals(DirectoryStatus.READY, empty.directoryStatus)
    }
}
