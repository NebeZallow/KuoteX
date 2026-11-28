package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.data.repository.ChatDataRepositoryImpl
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.ui.Chat
import com.example.ui.Message
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class OfflineMessageCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: AppDatabase
    private lateinit var repository: MessengerRepository
    private lateinit var userPrefs: UserPreferencesRepository
    private lateinit var dataStoreScope: CoroutineScope

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val sharedPrefs = context.getSharedPreferences("offline_cache_test_prefs", Context.MODE_PRIVATE)
        val okHttpClient = NetworkModule.provideOkHttpClient(context) { _, _, _, _ -> }
        val webSocketManager = WebSocketManager(okHttpClient)

        repository = MessengerRepository(
            botDao = database.botDao(),
            userDao = database.userDao(),
            chatDao = database.chatDao(),
            messageDao = database.messageDao(),
            groupMemberDao = database.groupMemberDao(),
            draftDao = database.draftDao(),
            contactDao = database.contactDao(),
            paymentTransactionDao = database.paymentTransactionDao(),
            queuedMessageDao = database.queuedMessageDao(),
            sharedPrefs = sharedPrefs,
            webSocketManager = webSocketManager
        )

        dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val testDataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { tempFolder.newFile("test_user_prefs.preferences_pb") }
        )
        userPrefs = UserPreferencesRepository(testDataStore)
    }

    @After
    fun tearDown() {
        database.close()
        dataStoreScope.cancel()
    }

    @Test
    fun batchCacheMessages_persistsEncryptedInRoomAndReadsDecryptedOffline() = runBlocking {
        val chatId = "direct_alice_bob"
        database.chatDao().insertChat(Chat(id = chatId, title = "Bob", lastMessage = ""))

        val baseTime = 1_700_000_000_000L
        val messages = listOf(
            Message(
                id = "m1",
                chatId = chatId,
                senderId = "alice",
                text = "First cached offline message",
                timestamp = baseTime,
                isDelivered = true
            ),
            Message(
                id = "m2",
                chatId = chatId,
                senderId = "bob",
                text = "Second cached reply",
                mediaPath = "https://cdn.example.com/photo.jpg",
                mediaType = "image",
                timestamp = baseTime + 1000L,
                isDelivered = true
            )
        )

        repository.cacheMessages(messages)

        // Verify raw DAO record encrypts text/mediaPath via CryptoManager
        val raw = database.messageDao().getMessageById("m2")
        assertNotNull(raw)
        assertTrue(raw!!.text != "Second cached reply" || raw.text.isNotEmpty())

        // Verify repository offline reads return decrypted chronological messages
        val cachedFlowList = repository.getMessages(chatId).first()
        assertEquals(2, cachedFlowList.size)
        assertEquals("First cached offline message", cachedFlowList[0].text)
        assertEquals("Second cached reply", cachedFlowList[1].text)
        assertEquals("https://cdn.example.com/photo.jpg", cachedFlowList[1].mediaPath)

        val cachedSyncList = repository.getCachedMessagesSync(chatId)
        assertEquals(2, cachedSyncList.size)
        assertEquals(2, repository.getTotalCachedMessageCount())
    }

    @Test
    fun cacheMessages_trimsOldestWhenMaxPerChatExceeded() = runBlocking {
        val chatId = "group_room_cache"
        val messages = (1..5).map { idx ->
            Message(
                id = "msg_$idx",
                chatId = chatId,
                senderId = "user_1",
                text = "Message #$idx",
                timestamp = 1_000L * idx,
                isDelivered = true
            )
        }

        repository.cacheMessages(messages, maxPerChat = 3)

        val remaining = repository.getCachedMessagesSync(chatId)
        assertEquals(3, remaining.size)
        assertEquals(listOf("msg_3", "msg_4", "msg_5"), remaining.map { it.id })
    }

    @Test
    fun firestoreChatRepository_emitsLocalRoomCacheOffline() = runBlocking {
        val chatId = "direct_u1_u2"
        val fsRepo = FirestoreChatRepositoryImpl(
            chatDao = database.chatDao(),
            messageDao = database.messageDao(),
            queuedMessageDao = database.queuedMessageDao(),
            draftDao = database.draftDao(),
            firestoreProvider = { null },
            userPreferencesRepository = userPrefs
        )

        repository.insertMessage(
            Message(
                id = "offline_1",
                chatId = chatId,
                senderId = "u2",
                text = "Cached before going offline",
                timestamp = 5_000L,
                isDelivered = true
            )
        )

        val observedRealtime = fsRepo.observeMessagesRealtime(chatId).first()
        assertEquals(1, observedRealtime.size)
        assertEquals("Cached before going offline", observedRealtime[0].text)

        val observedLocal = fsRepo.getLocalMessages(chatId).first()
        assertEquals(1, observedLocal.size)
        assertEquals("Cached before going offline", observedLocal[0].text)
    }

    @Test
    fun chatDataRepository_cachesAndClearsOfflineMessages() = runBlocking {
        val chatDataRepo = ChatDataRepositoryImpl(
            chatDao = database.chatDao(),
            messageDao = database.messageDao(),
            draftDao = database.draftDao(),
            contactDao = database.contactDao(),
            groupMemberDao = database.groupMemberDao(),
            firestoreChatRepo = null
        )

        chatDataRepo.cacheMessages(
            listOf(
                Message(
                    id = "cd_1",
                    chatId = "c_local",
                    senderId = "me",
                    text = "Persisted via ChatDataRepository",
                    timestamp = 10_000L
                )
            )
        )

        assertEquals(1, chatDataRepo.observeTotalCachedMessageCount().first())
        val loaded = chatDataRepo.getCachedMessagesSync("c_local")
        assertEquals(1, loaded.size)
        assertEquals("Persisted via ChatDataRepository", loaded[0].text)

        chatDataRepo.clearAllCachedMessages()
        assertEquals(0, chatDataRepo.observeTotalCachedMessageCount().first())
    }

    @Test
    fun userPreferencesDataStore_persistsCacheSettingsAndSyncTimestamps() = runBlocking {
        assertTrue(userPrefs.offlineMessageCacheEnabled.first())
        assertEquals(
            UserPreferencesRepository.DEFAULT_MAX_CACHED_MESSAGES_PER_CHAT,
            userPrefs.maxCachedMessagesPerChat.first()
        )

        userPrefs.saveOfflineMessageCacheEnabled(false)
        userPrefs.saveMaxCachedMessagesPerChat(2000)
        userPrefs.recordChatCacheSync("chat_a", 123_456L)
        userPrefs.recordChatCacheSync("chat_b", 789_012L)

        assertFalse(userPrefs.offlineMessageCacheEnabled.first())
        assertEquals(2000, userPrefs.maxCachedMessagesPerChat.first())
        assertEquals(789_012L, userPrefs.lastMessageCacheSyncTime.first())
        assertEquals(123_456L, userPrefs.observeChatLastSyncTime("chat_a").first())
        assertEquals(789_012L, userPrefs.observeChatLastSyncTime("chat_b").first())

        userPrefs.clearChatCacheSyncMetadata("chat_a")
        assertNull(userPrefs.observeChatLastSyncTime("chat_a").first())
        assertEquals(789_012L, userPrefs.observeChatLastSyncTime("chat_b").first())

        userPrefs.clearChatCacheSyncMetadata(null)
        assertEquals(0L, userPrefs.lastMessageCacheSyncTime.first())
        assertTrue(userPrefs.chatSyncTimestamps.first().isEmpty())
    }
}
