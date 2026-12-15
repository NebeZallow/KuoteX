package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ui.UserAccount
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AccountActivationTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: MessengerRepository
    private val previous = UserAccount("previous", "@previous", "Alex", "", isActive = true)
    private val google = UserAccount("google", "@google", "Alex", "", bio = "Profile")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MessengerRepository(
            db.botDao(), db.userDao(), db.chatDao(), db.messageDao(), db.groupMemberDao(),
            db.draftDao(), db.contactDao(), db.paymentTransactionDao(), db.queuedMessageDao(),
            context.getSharedPreferences("test_activation", Context.MODE_PRIVATE),
            WebSocketManager(NetworkModule.provideOkHttpClient(context) { _, _, _, _ -> })
        )
    }

    @After
    fun tearDown() {
        repository.webSocketManager.disconnect()
        db.close()
    }

    @Test
    fun repeatedActivationKeepsOnlyTheFirebaseUidActive() = runBlocking {
        repository.insertAccount(previous)
        repeat(2) { repository.activateAccount(google) }
        val expected = google.copy(isActive = true)
        assertEquals(expected, repository.activeAccountFlow.first())
        assertEquals(setOf(previous.copy(isActive = false), expected), repository.allAccounts.first().toSet())
    }

    @Test
    fun unknownUidDoesNotClearTheSessionAndKnownUidSwitchesIt() = runBlocking {
        repository.insertAccount(previous)
        repository.insertAccount(google)
        repository.switchActiveAccount("not-yet-saved")
        assertEquals(previous, repository.activeAccountFlow.first())
        repository.switchActiveAccount(google.id)
        assertEquals(listOf(google.id), repository.allAccounts.first().filter { it.isActive }.map { it.id })
    }

    @Test
    fun failedActivationRollsBackThePreviousAccount() = runBlocking {
        repository.insertAccount(previous)
        db.openHelper.writableDatabase.execSQL(
            """CREATE TRIGGER fail_activation BEFORE INSERT ON accounts
               BEGIN SELECT RAISE(ABORT, 'simulated insert failure'); END"""
        )
        val result = runCatching { repository.activateAccount(google) }
        assertTrue(result.isFailure)
        assertEquals(listOf(previous), repository.allAccounts.first())
    }
}
