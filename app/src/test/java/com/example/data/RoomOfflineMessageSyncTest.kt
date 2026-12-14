package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.repository.FirestoreChatRepository
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.ui.Message
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RoomOfflineMessageSyncTest {

    private lateinit var database: AppDatabase
    private lateinit var queuedMessageDao: QueuedMessageDao
    private lateinit var messageDao: MessageDao
    private lateinit var chatDao: ChatDao
    private lateinit var repository: MessengerRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        queuedMessageDao = database.queuedMessageDao()
        messageDao = database.messageDao()
        chatDao = database.chatDao()

        val sharedPrefs = context.getSharedPreferences("test_prefs", Context.MODE_PRIVATE)
        val okHttpClient = NetworkModule.provideOkHttpClient(context) { _, _, _, _ -> }
        val webSocketManager = WebSocketManager(okHttpClient)

        repository = MessengerRepository(
            database.botDao(),
            database.userDao(),
            chatDao,
            messageDao,
            database.groupMemberDao(),
            database.draftDao(),
            database.contactDao(),
            database.paymentTransactionDao(),
            queuedMessageDao,
            sharedPrefs,
            webSocketManager
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun testCacheOutgoingMessageInRoom() = runBlocking {
        val chatId = "chat_test_123"
        val messageId = "msg_offline_001"
        val queuedMsg = QueuedMessage(
            id = messageId,
            chatId = chatId,
            senderId = "me",
            text = "Hello while offline",
            status = "QUEUED"
        )

        // Cache in Room
        repository.insertQueuedMessage(queuedMsg)

        val pending = repository.getPendingQueueList()
        assertEquals(1, pending.size)
        assertEquals(messageId, pending[0].id)
        assertEquals("Hello while offline", pending[0].text)

        val count = repository.getQueuedCount().first()
        assertEquals(1, count)

        val countForChat = repository.getQueuedCountForChat(chatId).first()
        assertEquals(1, countForChat)
    }

    private fun offlineFirestore() = FirestoreChatRepositoryImpl(
        chatDao, messageDao, queuedMessageDao, database.draftDao(),
        firestoreProvider = { null }
    )

    private suspend fun queue(id: String, chatId: String, sender: String = "me") {
        messageDao.insertMessage(Message(id = id, chatId = chatId, senderId = sender, text = id))
        repository.insertQueuedMessage(QueuedMessage(id = id, chatId = chatId, senderId = sender, text = id))
    }

    @Test
    fun unavailableFirestorePreservesQueuedMessages() = runBlocking {
        queue("pending", "direct_me_peer")
        val result = runCatching {
            FirebaseMessageSyncManager.syncAllCachedMessages(repository, offlineFirestore(), "me")
        }
        assertTrue(result.isFailure)
        assertEquals(listOf("pending"), repository.getPendingQueueList().map { it.id })
        assertFalse(requireNotNull(messageDao.getMessageById("pending")).isDelivered)
        val state = FirebaseMessageSyncManager.syncState.value
        assertEquals(1, (state as FirebaseMessageSyncManager.SyncState.Error).pendingCount)
    }

    @Test
    fun signedOutAndUnrelatedMessagesDoNotTriggerFirestore() = runBlocking {
        queue("other", "direct_alice_bob", "alice")
        queue("group", "group_test")
        val offline = offlineFirestore()
        assertEquals(0, FirebaseMessageSyncManager.syncAllCachedMessages(repository, offline, "me"))
        assertEquals(0, FirebaseMessageSyncManager.syncAllCachedMessages(repository, offline, null))
        assertEquals(2, repository.getPendingQueueList().size)
        assertFalse(requireNotNull(messageDao.getMessageById("other")).isDelivered)
        assertFalse(requireNotNull(messageDao.getMessageById("group")).isDelivered)
    }

    @Test
    fun onlyConfirmedMessagesLeaveTheQueue() = runBlocking {
        queue("first", "direct_me_peer")
        queue("second", "direct_me_peer")
        queue("group", "group_test")
        val firestore = object : FirestoreChatRepository by offlineFirestore() {
            override suspend fun syncPendingMessages(): Result<Int> {
                val pending = repository.getPendingQueueList().first { it.chatId == "direct_me_peer" }
                messageDao.updateMessageDelivery(pending.id, true)
                queuedMessageDao.deleteQueuedMessage(pending.id)
                return Result.success(1)
            }
        }

        val partial = runCatching {
            FirebaseMessageSyncManager.syncAllCachedMessages(repository, firestore, "me")
        }
        assertTrue(partial.isFailure)
        val state = FirebaseMessageSyncManager.syncState.value
        assertEquals(1, (state as FirebaseMessageSyncManager.SyncState.Error).pendingCount)
        assertEquals(2, repository.getPendingQueueList().size)
        assertEquals(1, FirebaseMessageSyncManager.syncAllCachedMessages(repository, firestore, "me"))
        assertEquals(listOf("group"), repository.getPendingQueueList().map { it.id })
        assertTrue(requireNotNull(messageDao.getMessageById("first")).isDelivered)
        assertTrue(requireNotNull(messageDao.getMessageById("second")).isDelivered)
        assertFalse(requireNotNull(messageDao.getMessageById("group")).isDelivered)
        assertNull(queuedMessageDao.getQueuedMessageById("first"))
    }
}
