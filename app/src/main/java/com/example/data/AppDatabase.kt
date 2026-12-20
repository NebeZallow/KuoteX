package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Room
import androidx.room.RoomDatabase

import com.example.ui.Chat
import com.example.ui.Draft
import com.example.ui.Contact
import com.example.ui.GroupMember
import com.example.ui.Message
import com.example.ui.UserAccount
import com.example.ui.rating.UserRatingDao
import com.example.ui.rating.UserRatingEntity
import com.example.ui.channel.ChannelPostCommentDao
import com.example.ui.channel.ChannelPostCommentEntity
import com.example.ui.channel.PostCommentCountRow
import com.example.ui.group.GroupInviteLinkEntity
import com.example.ui.group.GroupJoinRequestEntity
import com.example.ui.group.UserPrivacyRuleEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Dao
interface UserDao {
    @Query("SELECT * FROM accounts WHERE isActive = 1 LIMIT 1")
    fun getActiveAccount(): Flow<UserAccount?>

    @Query("SELECT COUNT(*) > 0 FROM accounts WHERE phoneNumber = :phoneNumber")
    suspend fun checkPhoneNumberExists(phoneNumber: String): Boolean

    @Query("SELECT * FROM accounts")
    fun getAllAccounts(): Flow<List<UserAccount>>

    @Query("SELECT * FROM accounts WHERE displayName LIKE '%' || :query || '%' OR username LIKE '%' || :query || '%' OR username LIKE '%@' || :query || '%'")
    fun searchAccounts(query: String): Flow<List<UserAccount>>

    @Query("SELECT * FROM accounts WHERE displayName LIKE '%' || :query || '%' OR username LIKE '%' || :query || '%' OR username LIKE '%@' || :query || '%'")
    suspend fun searchAccountsSync(query: String): List<UserAccount>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: UserAccount)
    
    // A failed insert must leave the previous account active. Observers should
    // only see the committed account, never a transient signed-out state.
    @Transaction
    suspend fun activateAccount(account: UserAccount) {
        logoutAll()
        insertAccount(account.copy(isActive = true))
    }

    @Query("""UPDATE accounts SET isActive = (id = :accountId)
        WHERE EXISTS (SELECT 1 FROM accounts WHERE id = :accountId)
        AND isActive != (id = :accountId)""")
    suspend fun switchActiveAccount(accountId: String)

    @Query("UPDATE accounts SET isActive = 0")
    suspend fun logoutAll()
    


    @Query("UPDATE accounts SET is2FAEnabled = :isEnabled WHERE id = :accountId")
    suspend fun update2FA(accountId: String, isEnabled: Boolean)

    @Query("UPDATE accounts SET username = :username, displayName = :displayName, bio = :bio, profilePicUrl = :profilePicUrl, customStatus = :customStatus, dateOfBirth = :dateOfBirth, socialMedia = :socialMedia WHERE id = :accountId")
    suspend fun updateProfile(accountId: String, username: String, displayName: String, bio: String, profilePicUrl: String, customStatus: String, dateOfBirth: String, socialMedia: String)

    @Query("UPDATE accounts SET profilePicUrl = :url WHERE id = :uid AND profilePicUrl != :url")
    suspend fun syncAvatar(uid: String, url: String)

    @Query("UPDATE accounts SET username = :username, displayName = :displayName, bio = :bio, customStatus = :customStatus, dateOfBirth = :dateOfBirth, socialMedia = :socialMedia WHERE id = :accountId")
    suspend fun updateProfileFields(accountId: String, username: String, displayName: String, bio: String, customStatus: String, dateOfBirth: String, socialMedia: String)

    @Query("UPDATE accounts SET phoneNumber = :phone WHERE id = :uid AND phoneNumber != :phone")
    suspend fun syncAuthPhone(uid: String, phone: String)

    @Query("""UPDATE accounts SET username = :username, displayName = :displayName
        WHERE id = :id AND isActive = 1 AND username = :oldUsername AND displayName = :oldDisplayName""")
    suspend fun restoreDirectoryProfile(id: String, oldUsername: String, oldDisplayName: String, username: String, displayName: String)

    @Query("DELETE FROM accounts WHERE id = :accountId")
    suspend fun deleteAccount(accountId: String)
}

@Dao
interface ChatDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun rememberMembership(member: GroupMember)

    @Query("DELETE FROM group_members WHERE userId = :uid AND chatId = :chatId")
    suspend fun forgetMembership(uid: String, chatId: String)


    @Query("SELECT chatId FROM group_members WHERE userId = :uid AND canReadMessages = 1")
    fun memberships(uid: String): Flow<List<String>>

    @Query("SELECT * FROM chats ORDER BY lastMessageTimestamp DESC")
    fun getAllChats(): Flow<List<Chat>>

    @Query("SELECT * FROM chats WHERE id = :chatId LIMIT 1")
    suspend fun getChatById(chatId: String): Chat?

    @Query("UPDATE chats SET lastMessage = :preview, lastMessageTimestamp = :time, lastMessageSenderName = :sender WHERE id = :chatId AND lastMessageTimestamp = :deletedTime")
    suspend fun replaceDeletedPreview(chatId: String, deletedTime: Long, preview: String, time: Long, sender: String?)

    @Query("SELECT * FROM chats WHERE (title LIKE '%' || :query || '%' OR lastMessage LIKE '%' || :query || '%') ORDER BY lastMessageTimestamp DESC")
    fun searchChats(query: String): Flow<List<Chat>>

    @Query("SELECT * FROM chats WHERE isChannel = 1 AND title LIKE '%' || :query || '%' ORDER BY lastMessageTimestamp DESC")
    fun searchChannels(query: String): Flow<List<Chat>>

    @Query("SELECT * FROM chats WHERE isGroup = 1 AND title LIKE '%' || :query || '%' ORDER BY lastMessageTimestamp DESC")
    fun searchGroups(query: String): Flow<List<Chat>>

    @Query("SELECT * FROM chats WHERE (isChannel = 1 OR isGroup = 1) AND title LIKE '%' || :query || '%' ORDER BY lastMessageTimestamp DESC")
    fun searchPublicCommunities(query: String): Flow<List<Chat>>

    @Query("SELECT * FROM chats WHERE isBot = 1 AND (title LIKE '%' || :query || '%' OR id LIKE '%' || :query || '%') ORDER BY lastMessageTimestamp DESC")
    fun searchBots(query: String): Flow<List<Chat>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChat(chat: Chat)

    @Query("UPDATE chats SET pinnedMessageId = :messageId WHERE id = :chatId")
    suspend fun updatePinnedMessage(chatId: String, messageId: String?)

    @Query("UPDATE chats SET isBlocked = :isBlocked WHERE id = :chatId")
    suspend fun updateBlockedStatus(chatId: String, isBlocked: Boolean)
    
    @Query("UPDATE chats SET isArchived = :isArchived WHERE id = :chatId")
    suspend fun updateArchiveStatus(chatId: String, isArchived: Boolean)
    
    @Query("UPDATE chats SET isMuted = :isMuted WHERE id = :chatId")
    suspend fun updateMuteStatus(chatId: String, isMuted: Boolean)

    @Query("UPDATE chats SET isPinned = :isPinned, pinnedTimestamp = :pinnedTimestamp WHERE id = :chatId")
    suspend fun updateChatPinStatus(chatId: String, isPinned: Boolean, pinnedTimestamp: Long)

    @Query("UPDATE chats SET isContact = :isContact WHERE id = :chatId")
    suspend fun updateContactStatus(chatId: String, isContact: Boolean)

    @Query("UPDATE chats SET isActionMenuDismissed = :isDismissed WHERE id = :chatId")
    suspend fun updateActionMenuDismissed(chatId: String, isDismissed: Boolean)

    @Query("UPDATE chats SET title = :title WHERE id = :chatId")
    suspend fun updateChatTitle(chatId: String, title: String)

    @Query("UPDATE chats SET linkedDiscussionGroupId = :groupId WHERE id = :channelId")
    suspend fun updateLinkedDiscussionGroup(channelId: String, groupId: String?)

    @Query("UPDATE chats SET linkedChannelId = :channelId WHERE id = :groupId")
    suspend fun updateLinkedChannelId(groupId: String, channelId: String?)

    @Query("DELETE FROM chats WHERE id = :chatId")
    suspend fun deleteChat(chatId: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE chatId = 'saved_messages' AND senderId = :uid ORDER BY timestamp DESC LIMIT 1")
    fun latestSavedMessage(uid: String): Flow<Message?>


    @Query("SELECT * FROM messages WHERE chatId = :chatId AND senderId != 'system_sync' ORDER BY timestamp ASC")
    fun getMessagesForChat(chatId: String): Flow<List<Message>>

    @Query("SELECT * FROM (SELECT * FROM messages WHERE chatId = :chatId AND senderId != 'system_sync' ORDER BY timestamp DESC LIMIT :limit) ORDER BY timestamp ASC")
    fun getRecentMessagesForChat(chatId: String, limit: Int): Flow<List<Message>>

    @Query("SELECT * FROM messages WHERE chatId = :chatId AND senderId != 'system_sync' ORDER BY timestamp DESC LIMIT :limit OFFSET :offset")
    suspend fun getMessagesPage(chatId: String, limit: Int, offset: Int): List<Message>

    @Query("SELECT COUNT(*) FROM messages WHERE chatId = :chatId AND senderId != 'system_sync'")
    fun getMessageCountForChat(chatId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: Message)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(messages: List<Message>)

    @Query("SELECT * FROM messages WHERE chatId = :chatId AND senderId != 'system_sync' ORDER BY timestamp ASC")
    suspend fun getCachedMessagesForChatSync(chatId: String): List<Message>

    @Query("SELECT COUNT(*) FROM messages WHERE senderId != 'system_sync'")
    fun observeTotalCachedMessageCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM messages WHERE senderId != 'system_sync'")
    suspend fun getTotalCachedMessageCount(): Int

    @Query("DELETE FROM messages WHERE chatId = :chatId AND id NOT IN (SELECT id FROM messages WHERE chatId = :chatId AND senderId != 'system_sync' ORDER BY timestamp DESC LIMIT :keepLimit)")
    suspend fun trimChatMessageCache(chatId: String, keepLimit: Int)

    @Query("DELETE FROM messages")
    suspend fun clearAllCachedMessages()

    @Query("UPDATE messages SET reaction = :reaction WHERE id = :messageId")
    suspend fun updateReaction(messageId: String, reaction: String)

    @Query("UPDATE messages SET isDelivered = :isDelivered WHERE id = :messageId")
    suspend fun updateMessageDelivery(messageId: String, isDelivered: Boolean)
    @Update
    suspend fun updateMessage(message: Message)
    
    @Query("SELECT * FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: String): Message?

    @Query("SELECT * FROM messages WHERE id = :messageId LIMIT 1")
    fun observeMessageById(messageId: String): Flow<Message?>

    @Query("UPDATE messages SET commentCount = :count WHERE id = :messageId")
    suspend fun updateCommentCount(messageId: String, count: Int)

    @Query("UPDATE messages SET mirroredGroupMessageId = :mirroredId WHERE id = :messageId")
    suspend fun updateMirroredGroupMessageId(messageId: String, mirroredId: String?)
    
    @Query("UPDATE messages SET isRead = 1 WHERE chatId = :chatId AND senderId != :myUserId")
    suspend fun markAsRead(chatId: String, myUserId: String)
    
    @Query("UPDATE messages SET isPinned = :isPinned WHERE id = :messageId")
    suspend fun updatePinStatus(messageId: String, isPinned: Boolean)

    @Query("SELECT COUNT(*) FROM messages WHERE isDelivered = 0")
    fun getUndeliveredMessagesCount(): Flow<Int>

    @Query("SELECT * FROM messages WHERE isDelivered = 0 ORDER BY timestamp DESC")
    fun getUndeliveredMessages(): Flow<List<Message>>

    @Query("DELETE FROM messages WHERE id = :messageId")
    suspend fun deleteMessage(messageId: String)

    @Query("SELECT id FROM messages WHERE chatId = :chatId AND isDelivered = 1")
    suspend fun deliveredIds(chatId: String): List<String>

    @Query("DELETE FROM messages WHERE chatId = :chatId AND isDelivered = 1 AND id IN (:ids)")
    suspend fun removeDelivered(chatId: String, ids: List<String>)

    @Query("SELECT * FROM messages WHERE chatId = :chatId AND senderId != 'system_sync' ORDER BY timestamp DESC LIMIT 1")
    suspend fun latestMessage(chatId: String): Message?

    @Query("DELETE FROM messages WHERE expiresAt IS NOT NULL AND expiresAt <= :currentTime")
    suspend fun deleteExpiredMessages(currentTime: Long)

    @Query("DELETE FROM messages WHERE chatId = :chatId")
    suspend fun clearHistory(chatId: String)

    @Query("DELETE FROM messages WHERE senderId = 'system_sync'")
    suspend fun deleteSystemSyncMessages()
}

@Dao
interface GroupMemberDao {
    @Query("SELECT * FROM group_members")
    fun getAllGroupMembers(): Flow<List<GroupMember>>

    @Query("SELECT * FROM group_members WHERE chatId = :chatId")
    fun getGroupMembers(chatId: String): Flow<List<GroupMember>>

    @Query("SELECT * FROM group_members WHERE chatId = :chatId AND userId = :userId LIMIT 1")
    suspend fun getGroupMemberSync(chatId: String, userId: String): GroupMember?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroupMember(member: GroupMember)

    @Query("UPDATE group_members SET isAdmin = :isAdmin WHERE chatId = :chatId AND userId = :userId")
    suspend fun updateAdminStatus(chatId: String, userId: String, isAdmin: Boolean)

    @Query("DELETE FROM group_members WHERE chatId = :chatId AND userId = :userId")
    suspend fun removeMember(chatId: String, userId: String)

    @Query("SELECT chatId FROM group_members WHERE userId = :userId AND role = 'creator'")
    fun getCreatorChatIds(userId: String): Flow<List<String>>

    @Query("SELECT COUNT(*) > 0 FROM group_members WHERE chatId = :chatId AND userId = :userId AND role = 'creator'")
    suspend fun isUserCreatorOfChat(chatId: String, userId: String): Boolean
}

@Dao
interface GroupInviteLinkDao {
    @Query("SELECT * FROM group_invite_links WHERE chatId = :chatId ORDER BY isPrimary DESC, createdAt DESC")
    fun getInviteLinksForChat(chatId: String): Flow<List<GroupInviteLinkEntity>>

    @Query("SELECT * FROM group_invite_links WHERE chatId = :chatId ORDER BY isPrimary DESC, createdAt DESC")
    suspend fun getInviteLinksForChatSync(chatId: String): List<GroupInviteLinkEntity>

    @Query("SELECT * FROM group_invite_links")
    fun getAllInviteLinks(): Flow<List<GroupInviteLinkEntity>>

    @Query("SELECT * FROM group_invite_links WHERE url = :url LIMIT 1")
    suspend fun getInviteLinkByUrl(url: String): GroupInviteLinkEntity?

    @Query("SELECT * FROM group_invite_links WHERE id = :id LIMIT 1")
    suspend fun getInviteLinkById(id: String): GroupInviteLinkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInviteLink(link: GroupInviteLinkEntity)

    @Query("UPDATE group_invite_links SET isRevoked = 1 WHERE id = :linkId")
    suspend fun revokeInviteLink(linkId: String)

    @Query("UPDATE group_invite_links SET isRevoked = 1, isPrimary = 0 WHERE chatId = :chatId AND isPrimary = 1")
    suspend fun revokePrimaryLinks(chatId: String)

    @Query("UPDATE group_invite_links SET usageCount = usageCount + 1 WHERE id = :linkId")
    suspend fun incrementUsageCount(linkId: String)
}

@Dao
interface GroupJoinRequestDao {
    @Query("SELECT * FROM group_join_requests WHERE chatId = :chatId AND status = 'PENDING' ORDER BY requestedAt DESC")
    fun getPendingJoinRequests(chatId: String): Flow<List<GroupJoinRequestEntity>>

    @Query("SELECT * FROM group_join_requests WHERE status = 'PENDING' ORDER BY requestedAt DESC")
    fun getAllPendingJoinRequests(): Flow<List<GroupJoinRequestEntity>>

    @Query("SELECT * FROM group_join_requests WHERE chatId = :chatId AND userId = :userId AND status = 'PENDING' LIMIT 1")
    suspend fun getPendingRequestForUser(chatId: String, userId: String): GroupJoinRequestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJoinRequest(request: GroupJoinRequestEntity)

    @Query("UPDATE group_join_requests SET status = :status WHERE id = :requestId")
    suspend fun updateJoinRequestStatus(requestId: String, status: String)
}

@Dao
interface UserPrivacyRuleDao {
    @Query("SELECT * FROM user_privacy_rules")
    fun getAllPrivacyRules(): Flow<List<UserPrivacyRuleEntity>>

    @Query("SELECT * FROM user_privacy_rules WHERE userId = :userId LIMIT 1")
    suspend fun getPrivacyRuleSync(userId: String): UserPrivacyRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrivacyRule(rule: UserPrivacyRuleEntity)
}

@Dao
interface DraftDao {
    // An upgrade must not reassign a prior account's drafts on the next login.
    @Query("UPDATE OR IGNORE drafts SET chatId = :prefix || chatId WHERE chatId NOT LIKE 'account:%'")
    suspend fun ownLegacyDrafts(prefix: String)

    @Query("SELECT * FROM drafts WHERE chatId = :chatId")
    suspend fun getDraft(chatId: String): Draft?

    @Query("SELECT * FROM drafts")
    fun getAllDrafts(): Flow<List<Draft>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDraft(draft: Draft)

    @Query("DELETE FROM drafts WHERE chatId = :chatId")
    suspend fun clearDraft(chatId: String)
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts")
    fun getAllContacts(): Flow<List<Contact>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContact(contact: Contact)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContacts(contacts: List<Contact>)

    @Query("DELETE FROM contacts WHERE id = :contactId")
    suspend fun deleteContact(contactId: String)
}

@Entity(tableName = "payment_transactions")
data class PaymentTransaction(
    @PrimaryKey val id: String,
    val botId: String,
    val userId: String,
    val provider: String,
    val amount: Long,
    val currency: String,
    val status: String, // e.g. "pending", "completed", "failed"
    val timestamp: Long = System.currentTimeMillis()
)

@Dao
interface PaymentTransactionDao {
    @Query("SELECT * FROM payment_transactions WHERE botId = :botId ORDER BY timestamp DESC")
    fun getTransactionsForBot(botId: String): Flow<List<PaymentTransaction>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: PaymentTransaction)
    
    @Query("UPDATE payment_transactions SET status = :status WHERE id = :transactionId")
    suspend fun updateTransactionStatus(transactionId: String, status: String)
}

@Entity(tableName = "queued_messages")
data class QueuedMessage(
    @PrimaryKey val id: String,
    val chatId: String,
    val senderId: String,
    val text: String,
    val audioPath: String? = null,
    val mediaPath: String? = null,
    val mediaType: String? = null,
    val documentData: String? = null,
    val locationData: String? = null,
    val replyToMessageId: String? = null,
    val replyToMessageText: String? = null,
    val replyAuthorName: String? = null,
    val replySourceChatId: String? = null,
    val replySourceChatTitle: String? = null,
    val replyIsFragmentQuote: Boolean = false,
    val isForwarded: Boolean = false,
    val forwardOriginalSenderId: String? = null,
    val forwardOriginalSenderName: String? = null,
    val forwardHideSender: Boolean = false,
    val expiresIn: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val status: String = "QUEUED", // "QUEUED", "SYNCING", "FAILED", "SENT"
    val retryCount: Int = 0,
    val lastAttemptTimestamp: Long = 0L,
    val errorMessage: String? = null
)

@Dao
interface QueuedMessageDao {
    @Query("SELECT * FROM queued_messages ORDER BY createdAt ASC")
    fun getAllQueuedMessages(): Flow<List<QueuedMessage>>

    @Query("SELECT * FROM queued_messages WHERE chatId = :chatId ORDER BY createdAt ASC")
    fun getQueuedMessagesForChat(chatId: String): Flow<List<QueuedMessage>>

    @Query("SELECT * FROM queued_messages ORDER BY createdAt ASC")
    suspend fun getPendingQueueList(): List<QueuedMessage>

    @Query("SELECT * FROM queued_messages WHERE id = :id LIMIT 1")
    suspend fun getQueuedMessageById(id: String): QueuedMessage?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueuedMessage(message: QueuedMessage)

    @Update
    suspend fun updateQueuedMessage(message: QueuedMessage)

    @Query("UPDATE queued_messages SET status = :status, retryCount = :retryCount, lastAttemptTimestamp = :lastAttempt, errorMessage = :error WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: String, retryCount: Int, lastAttempt: Long, error: String?)

    @Query("DELETE FROM queued_messages WHERE id = :id")
    suspend fun deleteQueuedMessage(id: String)

    @Query("DELETE FROM queued_messages WHERE chatId = :chatId")
    suspend fun clearQueueForChat(chatId: String)

    @Query("SELECT COUNT(*) FROM queued_messages")
    fun getQueuedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM queued_messages WHERE chatId = :chatId")
    fun getQueuedCountForChat(chatId: String): Flow<Int>
}

@androidx.room.TypeConverters(BotConverters::class)
@Database(
    entities = [
        CustomBotEntity::class,
        UserAccount::class,
        Chat::class,
        Message::class,
        GroupMember::class,
        Draft::class,
        Contact::class,
        PaymentTransaction::class,
        QueuedMessage::class,
        UserRatingEntity::class,
        GroupInviteLinkEntity::class,
        GroupJoinRequestEntity::class,
        UserPrivacyRuleEntity::class,
        ChannelPostCommentEntity::class
    ],
    version = 34,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun botDao(): BotDao
    abstract fun userDao(): UserDao
    abstract fun chatDao(): ChatDao
    abstract fun messageDao(): MessageDao
    abstract fun groupMemberDao(): GroupMemberDao
    abstract fun draftDao(): DraftDao
    abstract fun contactDao(): ContactDao
    abstract fun paymentTransactionDao(): PaymentTransactionDao
    abstract fun queuedMessageDao(): QueuedMessageDao
    abstract fun userRatingDao(): UserRatingDao
    abstract fun groupInviteLinkDao(): GroupInviteLinkDao
    abstract fun groupJoinRequestDao(): GroupJoinRequestDao
    abstract fun userPrivacyRuleDao(): UserPrivacyRuleDao
    abstract fun channelPostCommentDao(): ChannelPostCommentDao
}

class MessengerRepository(
    val botDao: BotDao,
    private val userDao: UserDao, 
    private val chatDao: ChatDao,
    private val messageDao: MessageDao,
    private val groupMemberDao: GroupMemberDao,
    private val draftDao: DraftDao,
    private val contactDao: ContactDao,
    private val paymentTransactionDao: PaymentTransactionDao,
    private val queuedMessageDao: QueuedMessageDao,
    private val sharedPrefs: android.content.SharedPreferences,
    val webSocketManager: com.example.data.WebSocketManager,
    private val groupInviteLinkDao: GroupInviteLinkDao? = null,
    private val groupJoinRequestDao: GroupJoinRequestDao? = null,
    private val userPrivacyRuleDao: UserPrivacyRuleDao? = null,
    private val channelPostCommentDao: ChannelPostCommentDao? = null
) {

    fun getAllQueuedMessages(): Flow<List<QueuedMessage>> = queuedMessageDao.getAllQueuedMessages()
    fun getQueuedMessagesForChat(chatId: String): Flow<List<QueuedMessage>> = queuedMessageDao.getQueuedMessagesForChat(chatId)
    fun getQueuedCount(): Flow<Int> = queuedMessageDao.getQueuedCount()
    fun getQueuedCountForChat(chatId: String): Flow<Int> = queuedMessageDao.getQueuedCountForChat(chatId)
    suspend fun insertQueuedMessage(message: QueuedMessage) = queuedMessageDao.insertQueuedMessage(message)
    suspend fun updateQueuedMessage(message: QueuedMessage) = queuedMessageDao.updateQueuedMessage(message)
    suspend fun updateQueuedSyncStatus(id: String, status: String, retryCount: Int, lastAttempt: Long, error: String?) = 
        queuedMessageDao.updateSyncStatus(id, status, retryCount, lastAttempt, error)
    suspend fun deleteQueuedMessage(id: String) = queuedMessageDao.deleteQueuedMessage(id)
    suspend fun getPendingQueueList(): List<QueuedMessage> = queuedMessageDao.getPendingQueueList()
    suspend fun getQueuedMessageById(id: String): QueuedMessage? = queuedMessageDao.getQueuedMessageById(id)
    suspend fun clearQueueForChat(chatId: String) = queuedMessageDao.clearQueueForChat(chatId)

    suspend fun insertPaymentTransaction(transaction: PaymentTransaction) = paymentTransactionDao.insertTransaction(transaction)
    suspend fun updatePaymentTransactionStatus(transactionId: String, status: String) = paymentTransactionDao.updateTransactionStatus(transactionId, status)
    fun getPaymentTransactions(botId: String) = paymentTransactionDao.getTransactionsForBot(botId)

    var currentActiveChatId: String? = null

    val activeAccountFlow: Flow<UserAccount?> = userDao.getActiveAccount().map { it?.copy(sessionToken = it.sessionToken?.let { token -> CryptoManager.decrypt(token) }) }

    val allAccounts: Flow<List<UserAccount>> = userDao.getAllAccounts().map { list -> list.map { it.copy(sessionToken = it.sessionToken?.let { token -> CryptoManager.decrypt(token) }) } }
    val allChats: Flow<List<Chat>> = chatDao.getAllChats()
    val allDrafts: Flow<List<Draft>> = draftDao.getAllDrafts()
    suspend fun ownLegacyDrafts(uid: String) = draftDao.ownLegacyDrafts(draftPrefix(uid))
    fun memberships(uid: String) = chatDao.memberships(uid)
    val allContacts: Flow<List<Contact>> = contactDao.getAllContacts().map { list ->
        list.map { it.copy(name = CryptoManager.decrypt(it.name),
            phoneNumber = it.phoneNumber?.let(CryptoManager::decrypt), note = CryptoManager.decrypt(it.note)) }
    }
    val undeliveredMessagesCount: Flow<Int> = messageDao.getUndeliveredMessagesCount()
    val undeliveredMessages: Flow<List<Message>> = messageDao.getUndeliveredMessages()

    fun searchAccounts(query: String): Flow<List<UserAccount>> = userDao.searchAccounts(query)

    internal fun lastDirectorySync(id: String): String? = sharedPrefs.getString("directory_sync_$id", null)

    internal suspend fun finishDirectorySync(id: String, oldUsername: String, oldName: String, profile: DirectoryProfile) {
        sharedPrefs.edit().putString("directory_sync_$id", profile.identity).apply()
        if (oldUsername != profile.username || oldName != profile.displayName) {
            // Only touch public fields, and don't overwrite edits made while the transaction was running.
            userDao.restoreDirectoryProfile(id, oldUsername, oldName, profile.username, profile.displayName)
        }
    }

    suspend fun searchAccountsSync(query: String): List<UserAccount> = userDao.searchAccountsSync(query)
    fun searchChats(query: String): Flow<List<Chat>> = chatDao.searchChats(query)
    fun searchChannels(query: String): Flow<List<Chat>> = chatDao.searchChannels(query)
    fun searchGroups(query: String): Flow<List<Chat>> = chatDao.searchGroups(query)
    fun searchPublicCommunities(query: String): Flow<List<Chat>> = chatDao.searchPublicCommunities(query)
    fun searchBots(query: String): Flow<List<Chat>> = chatDao.searchBots(query)
    fun searchCustomBots(query: String): Flow<List<CustomBotEntity>> = botDao.searchCustomBots(query)


    init {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            webSocketManager.connect()
            webSocketManager.events.collect { event ->
                when (event) {
                    is InboundEvent.NewMessage -> {
                        // Assuming no current active chat info here, pass null
                        handleNewMessage(event, currentActiveChatId)
                    }
                    is InboundEvent.ReadReceipt -> {
                        // Handle read receipt
                    }
                    is InboundEvent.UserTyping -> {
                        // Handle typing
                    }
                    is InboundEvent.PresenceUpdate -> {
                        // Handled in AppViewModel
                    }
                }
            }
        }
    }

    fun getTheme(): String? = sharedPrefs.getString("app_theme", null)
    
    fun saveTheme(theme: String) {
        sharedPrefs.edit().putString("app_theme", theme).apply()
    }

    fun getDarkThemeEnabled(): Boolean = sharedPrefs.getBoolean("dark_theme", true)
    fun saveDarkThemeEnabled(enabled: Boolean) = sharedPrefs.edit().putBoolean("dark_theme", enabled).apply()

    suspend fun handleNewMessage(event: InboundEvent.NewMessage, currentActiveChatId: String?) {
        // Save the message encrypted at rest in Room cache
        val message = Message(
            id = event.messageId,
            chatId = event.chatId,
            senderId = event.senderId,
            text = event.text,
            timestamp = event.timestamp,
            isDelivered = true
        )
        insertMessage(message)

        // Update the chat
        val chat = chatDao.getChatById(event.chatId)
        if (chat != null) {
            val unreadIncrement = if (currentActiveChatId != event.chatId) 1 else 0
            val updatedChat = chat.copy(
                lastMessage = event.text,
                lastMessageTimestamp = event.timestamp,
                unreadCount = chat.unreadCount + unreadIncrement
            )
            chatDao.insertChat(updatedChat)
        }
    }
    
    suspend fun markChatAsRead(chatId: String) {
        val chat = chatDao.getChatById(chatId)
        if (chat != null) {
            chatDao.insertChat(chat.copy(unreadCount = 0))
        }
    }

    fun getAutoThemeSwitcherEnabled(): Boolean = sharedPrefs.getBoolean("auto_theme", false)
    fun saveAutoThemeSwitcherEnabled(enabled: Boolean) = sharedPrefs.edit().putBoolean("auto_theme", enabled).apply()

    fun getCustomPrimaryColor(): Long? = if (sharedPrefs.contains("custom_primary")) sharedPrefs.getLong("custom_primary", 0L) else null
    fun saveCustomPrimaryColor(color: Long) = sharedPrefs.edit().putLong("custom_primary", color).apply()
    
    fun getCustomSecondaryColor(): Long? = if (sharedPrefs.contains("custom_secondary")) sharedPrefs.getLong("custom_secondary", 0L) else null
    fun saveCustomSecondaryColor(color: Long) = sharedPrefs.edit().putLong("custom_secondary", color).apply()

    fun getFavoriteThemes(): Set<String> = sharedPrefs.getStringSet("favorite_themes", emptySet()) ?: emptySet()
    fun saveFavoriteThemes(themes: Set<String>) = sharedPrefs.edit().putStringSet("favorite_themes", themes).apply()

    fun getBatterySaverEnabled(): Boolean = sharedPrefs.getBoolean("battery_saver", false)
    fun saveBatterySaverEnabled(enabled: Boolean) = sharedPrefs.edit().putBoolean("battery_saver", enabled).apply()

    fun getQrSnowflakesEnabled(): Boolean = sharedPrefs.getBoolean("qr_snowflakes", false)
    fun saveQrSnowflakesEnabled(enabled: Boolean) = sharedPrefs.edit().putBoolean("qr_snowflakes", enabled).apply()

    fun getThemeOpacity(): Float = sharedPrefs.getFloat("theme_opacity", 1.0f)
    fun saveThemeOpacity(opacity: Float) = sharedPrefs.edit().putFloat("theme_opacity", opacity).apply()

    fun getChatFoldersJson(): String? = sharedPrefs.getString("chat_folders_json", null)
    fun saveChatFoldersJson(json: String) = sharedPrefs.edit().putString("chat_folders_json", json).apply()

    fun getChatTagsEnabled(): Boolean = sharedPrefs.getBoolean("chat_tags_enabled", true)
    fun saveChatTagsEnabled(enabled: Boolean) = sharedPrefs.edit().putBoolean("chat_tags_enabled", enabled).apply()

    private fun encryptMessageForCache(message: Message): Message {
        return message.copy(
            text = CryptoManager.encrypt(message.text),
            audioPath = message.audioPath?.let { CryptoManager.encrypt(it) },
            mediaPath = message.mediaPath?.let { CryptoManager.encrypt(it) },
            documentData = message.documentData?.let { CryptoManager.encrypt(it) }
        )
    }

    private fun decryptMessageFromCache(message: Message): Message {
        return message.copy(
            text = CryptoManager.decrypt(message.text),
            audioPath = message.audioPath?.let { CryptoManager.decrypt(it) },
            mediaPath = message.mediaPath?.let { CryptoManager.decrypt(it) },
            documentData = message.documentData?.let { CryptoManager.decrypt(it) }
        )
    }

    fun latestSavedMessage(uid: String): Flow<Message?> =
        messageDao.latestSavedMessage(uid).map { it?.let(::decryptMessageFromCache) }

    fun getMessages(chatId: String): Flow<List<Message>> =
        messageDao.getMessagesForChat(chatId).map { list -> list.map(::decryptMessageFromCache) }

    fun getPagedMessages(chatId: String, limit: Int): Flow<List<Message>> =
        messageDao.getRecentMessagesForChat(chatId, limit).map { list -> list.map(::decryptMessageFromCache) }

    fun getMessageCountForChat(chatId: String): Flow<Int> = messageDao.getMessageCountForChat(chatId)

    suspend fun getMessagesPage(chatId: String, limit: Int, offset: Int): List<Message> =
        messageDao.getMessagesPage(chatId, limit, offset).map(::decryptMessageFromCache)

    suspend fun getCachedMessagesSync(chatId: String): List<Message> =
        messageDao.getCachedMessagesForChatSync(chatId).map(::decryptMessageFromCache)

    fun observeTotalCachedMessageCount(): Flow<Int> = messageDao.observeTotalCachedMessageCount()

    suspend fun getTotalCachedMessageCount(): Int = messageDao.getTotalCachedMessageCount()

    suspend fun cacheMessages(messages: List<Message>, maxPerChat: Int = 0) {
        if (messages.isEmpty()) return
        messageDao.insertMessages(messages.map(::encryptMessageForCache))
        if (maxPerChat > 0) {
            messages.map { it.chatId }.distinct().forEach { chatId ->
                if (chatId.isNotBlank()) {
                    messageDao.trimChatMessageCache(chatId, maxPerChat)
                }
            }
        }
    }

    suspend fun trimChatCache(chatId: String, maxPerChat: Int) {
        if (maxPerChat > 0 && chatId.isNotBlank()) {
            messageDao.trimChatMessageCache(chatId, maxPerChat)
        }
    }

    suspend fun clearAllCachedMessages() {
        messageDao.clearAllCachedMessages()
    }
    
    suspend fun getDraft(chatId: String) = draftDao.getDraft(chatId)

    suspend fun checkPhoneNumberExists(phoneNumber: String): Boolean = userDao.checkPhoneNumberExists(phoneNumber)

    private fun UserAccount.forStorage() = copy(sessionToken = sessionToken?.let { CryptoManager.encrypt(it) })

    suspend fun insertAccount(account: UserAccount) = userDao.insertAccount(account.forStorage())
    suspend fun activateAccount(account: UserAccount) = userDao.activateAccount(account.forStorage())
    suspend fun switchActiveAccount(accountId: String) = userDao.switchActiveAccount(accountId)
    

    suspend fun logoutAll() = userDao.logoutAll()
    suspend fun update2FA(accountId: String, isEnabled: Boolean) = userDao.update2FA(accountId, isEnabled)
    suspend fun updateProfile(accountId: String, username: String, displayName: String, bio: String, profilePicUrl: String, customStatus: String, dateOfBirth: String, socialMedia: String) = userDao.updateProfile(accountId, username, displayName, bio, profilePicUrl, customStatus, dateOfBirth, socialMedia)
    suspend fun syncAvatar(uid: String, url: String) = userDao.syncAvatar(uid, url)
    suspend fun updateProfileFields(accountId: String, username: String, displayName: String, bio: String, customStatus: String, dateOfBirth: String, socialMedia: String) =
        userDao.updateProfileFields(accountId, username, displayName, bio, customStatus, dateOfBirth, socialMedia)
    suspend fun syncAuthPhone(uid: String, phone: String) = userDao.syncAuthPhone(uid, phone)
    suspend fun insertChat(chat: Chat) = chatDao.insertChat(chat)
    suspend fun updateBlockedStatus(chatId: String, isBlocked: Boolean) = chatDao.updateBlockedStatus(chatId, isBlocked)
    suspend fun updateArchiveStatus(chatId: String, isArchived: Boolean) = chatDao.updateArchiveStatus(chatId, isArchived)
    suspend fun updateMuteStatus(chatId: String, isMuted: Boolean) = chatDao.updateMuteStatus(chatId, isMuted)
    suspend fun updateChatPinStatus(chatId: String, isPinned: Boolean, pinnedTimestamp: Long) = chatDao.updateChatPinStatus(chatId, isPinned, pinnedTimestamp)
    suspend fun updateChatTitle(chatId: String, title: String) = chatDao.updateChatTitle(chatId, title)
    suspend fun updateContactStatus(chatId: String, isContact: Boolean) = chatDao.updateContactStatus(chatId, isContact)
    suspend fun updateActionMenuDismissed(chatId: String, isDismissed: Boolean) = chatDao.updateActionMenuDismissed(chatId, isDismissed)
    suspend fun insertMessage(message: Message) = messageDao.insertMessage(encryptMessageForCache(message))
    
    suspend fun insertMessageAndUpdateChat(message: Message, plainText: String, senderName: String? = null) {
        insertMessage(message)
        val chat = chatDao.getChatById(message.chatId)
        val isIncomingBotMessage = message.senderId.startsWith("bot_", ignoreCase = true)
        val isUserViewingChat = com.example.notifications.InAppNotificationManager.isAppInForeground.value &&
            com.example.notifications.InAppNotificationManager.currentActiveChatId.value == message.chatId
        val nextUnread = if (chat != null) {
            if (isIncomingBotMessage && !isUserViewingChat) chat.unreadCount + 1 else chat.unreadCount
        } else {
            0
        }
        if (chat != null) {
            chatDao.insertChat(
                chat.copy(
                    lastMessage = plainText,
                    lastMessageTimestamp = message.timestamp,
                    lastMessageSenderName = senderName,
                    unreadCount = nextUnread
                )
            )
            if (isIncomingBotMessage && !chat.isMuted) {
                com.example.notifications.InAppNotificationManager.notifyIncomingMessageIfEligible(
                    chatId = chat.id,
                    senderId = message.senderId,
                    senderName = senderName?.takeIf { it.isNotBlank() } ?: chat.title,
                    text = plainText,
                    messageId = message.id,
                    timestamp = message.timestamp,
                    chatTitle = chat.title,
                    senderAvatarUrl = message.senderAvatarUrl,
                    isGroup = chat.isGroup,
                    isChannel = chat.isChannel,
                    isBot = chat.isBot || isIncomingBotMessage
                )
            }
        }
    }

    suspend fun updateReaction(messageId: String, reaction: String) = messageDao.updateReaction(messageId, reaction)
    suspend fun updateDraft(chatId: String, draft: String?) {
        if (draft.isNullOrBlank()) {
            draftDao.clearDraft(chatId)
        } else {
            draftDao.insertDraft(com.example.ui.Draft(chatId, draft))
        }
    }
    suspend fun updatePinnedMessage(chatId: String, messageId: String?) = chatDao.updatePinnedMessage(chatId, messageId)
    suspend fun updatePinStatus(messageId: String, isPinned: Boolean) = messageDao.updatePinStatus(messageId, isPinned)
    suspend fun updateMessageDelivery(messageId: String, isDelivered: Boolean) = messageDao.updateMessageDelivery(messageId, isDelivered)
    suspend fun updateMessage(message: Message) = messageDao.updateMessage(message)
    suspend fun updateMessageEncrypted(message: Message) = messageDao.insertMessage(
        message.copy(
            text = CryptoManager.encrypt(message.text),
            audioPath = message.audioPath?.let { CryptoManager.encrypt(it) },
            mediaPath = message.mediaPath?.let { CryptoManager.encrypt(it) },
            documentData = message.documentData?.let { CryptoManager.encrypt(it) }
        )
    )
    suspend fun getMessageById(messageId: String): Message? = messageDao.getMessageById(messageId)
    suspend fun getChatById(chatId: String): Chat? = chatDao.getChatById(chatId)

    suspend fun markAsRead(chatId: String, myUserId: String) {
        messageDao.markAsRead(chatId, myUserId)
        val chat = chatDao.getChatById(chatId)
        if (chat != null) {
            chatDao.insertChat(chat.copy(unreadCount = 0))
        }
    }

    fun getAllGroupMembers(): Flow<List<GroupMember>> = groupMemberDao.getAllGroupMembers()
    fun getGroupMembers(chatId: String) = groupMemberDao.getGroupMembers(chatId)
    suspend fun getGroupMemberSync(chatId: String, userId: String) = groupMemberDao.getGroupMemberSync(chatId, userId)
    suspend fun insertGroupMember(member: GroupMember) = groupMemberDao.insertGroupMember(member)
    suspend fun updateAdminStatus(chatId: String, userId: String, isAdmin: Boolean) = groupMemberDao.updateAdminStatus(chatId, userId, isAdmin)
    suspend fun removeMember(chatId: String, userId: String) = groupMemberDao.removeMember(chatId, userId)
    fun getCreatorChatIds(userId: String): Flow<List<String>> = groupMemberDao.getCreatorChatIds(userId)
    suspend fun isUserCreatorOfChat(chatId: String, userId: String): Boolean = groupMemberDao.isUserCreatorOfChat(chatId, userId)

    // Group Invite Links
    fun getInviteLinksForChat(chatId: String): Flow<List<GroupInviteLinkEntity>> =
        groupInviteLinkDao?.getInviteLinksForChat(chatId) ?: flowOf(emptyList())
    suspend fun getInviteLinksForChatSync(chatId: String): List<GroupInviteLinkEntity> =
        groupInviteLinkDao?.getInviteLinksForChatSync(chatId) ?: emptyList()
    fun getAllInviteLinks(): Flow<List<GroupInviteLinkEntity>> =
        groupInviteLinkDao?.getAllInviteLinks() ?: flowOf(emptyList())
    suspend fun getInviteLinkByUrl(url: String): GroupInviteLinkEntity? =
        groupInviteLinkDao?.getInviteLinkByUrl(url)
    suspend fun getInviteLinkById(id: String): GroupInviteLinkEntity? =
        groupInviteLinkDao?.getInviteLinkById(id)
    suspend fun insertInviteLink(link: GroupInviteLinkEntity) {
        groupInviteLinkDao?.insertInviteLink(link)
    }
    suspend fun revokeInviteLink(linkId: String) {
        groupInviteLinkDao?.revokeInviteLink(linkId)
    }
    suspend fun revokePrimaryLinks(chatId: String) {
        groupInviteLinkDao?.revokePrimaryLinks(chatId)
    }
    suspend fun incrementInviteUsageCount(linkId: String) {
        groupInviteLinkDao?.incrementUsageCount(linkId)
    }

    // Group Join Requests
    fun getPendingJoinRequests(chatId: String): Flow<List<GroupJoinRequestEntity>> =
        groupJoinRequestDao?.getPendingJoinRequests(chatId) ?: flowOf(emptyList())
    fun getAllPendingJoinRequests(): Flow<List<GroupJoinRequestEntity>> =
        groupJoinRequestDao?.getAllPendingJoinRequests() ?: flowOf(emptyList())
    suspend fun getPendingRequestForUser(chatId: String, userId: String): GroupJoinRequestEntity? =
        groupJoinRequestDao?.getPendingRequestForUser(chatId, userId)
    suspend fun insertJoinRequest(request: GroupJoinRequestEntity) {
        groupJoinRequestDao?.insertJoinRequest(request)
    }
    suspend fun updateJoinRequestStatus(requestId: String, status: String) {
        groupJoinRequestDao?.updateJoinRequestStatus(requestId, status)
    }

    // User Privacy Rules
    fun getAllPrivacyRules(): Flow<List<UserPrivacyRuleEntity>> =
        userPrivacyRuleDao?.getAllPrivacyRules() ?: flowOf(emptyList())
    suspend fun getPrivacyRuleSync(userId: String): UserPrivacyRuleEntity? =
        userPrivacyRuleDao?.getPrivacyRuleSync(userId)
    suspend fun upsertPrivacyRule(rule: UserPrivacyRuleEntity) {
        userPrivacyRuleDao?.upsertPrivacyRule(rule)
    }

    suspend fun updateLinkedDiscussionGroup(channelId: String, groupId: String?) =
        chatDao.updateLinkedDiscussionGroup(channelId, groupId)

    suspend fun updateLinkedChannelId(groupId: String, channelId: String?) =
        chatDao.updateLinkedChannelId(groupId, channelId)

    fun observeMessageById(messageId: String): Flow<Message?> =
        messageDao.observeMessageById(messageId).map { msg ->
            msg?.copy(
                text = CryptoManager.decrypt(msg.text),
                audioPath = msg.audioPath?.let { p -> CryptoManager.decrypt(p) },
                mediaPath = msg.mediaPath?.let { p -> CryptoManager.decrypt(p) },
                documentData = msg.documentData?.let { p -> CryptoManager.decrypt(p) }
            )
        }

    suspend fun getDecryptedMessageById(messageId: String): Message? =
        messageDao.getMessageById(messageId)?.let { msg ->
            msg.copy(
                text = CryptoManager.decrypt(msg.text),
                audioPath = msg.audioPath?.let { p -> CryptoManager.decrypt(p) },
                mediaPath = msg.mediaPath?.let { p -> CryptoManager.decrypt(p) },
                documentData = msg.documentData?.let { p -> CryptoManager.decrypt(p) }
            )
        }

    suspend fun updateMessageCommentCount(messageId: String, count: Int) =
        messageDao.updateCommentCount(messageId, count)

    suspend fun updateMirroredGroupMessageId(messageId: String, mirroredId: String?) =
        messageDao.updateMirroredGroupMessageId(messageId, mirroredId)

    // Channel Post Comments
    fun observeCommentsForPost(channelId: String, postId: String): Flow<List<ChannelPostCommentEntity>> =
        channelPostCommentDao?.observeCommentsForPost(channelId, postId) ?: flowOf(emptyList())

    fun observeCommentCountsForChannel(channelId: String): Flow<Map<String, Int>> =
        (channelPostCommentDao?.observeCommentCountsForChannel(channelId) ?: flowOf(emptyList()))
            .map { rows -> rows.associate { it.postId to it.commentCount } }

    suspend fun getCommentsForPostSync(channelId: String, postId: String): List<ChannelPostCommentEntity> =
        channelPostCommentDao?.getCommentsForPostSync(channelId, postId) ?: emptyList()

    suspend fun getCommentCountSync(channelId: String, postId: String): Int =
        channelPostCommentDao?.getCommentCountSync(channelId, postId) ?: 0

    suspend fun insertPostComment(comment: ChannelPostCommentEntity) {
        channelPostCommentDao?.insertComment(comment)
    }

    suspend fun deleteMessage(messageId: String) = messageDao.deleteMessage(messageId)
    suspend fun deleteSystemSyncMessages() = messageDao.deleteSystemSyncMessages()
    suspend fun deleteExpiredMessages(time: Long) = messageDao.deleteExpiredMessages(time)
    suspend fun clearHistory(chatId: String) = messageDao.clearHistory(chatId)
    suspend fun deleteChat(chatId: String) {
        messageDao.clearHistory(chatId)
        chatDao.deleteChat(chatId)
    }
    suspend fun deleteAccount(accountId: String) = userDao.deleteAccount(accountId)
    suspend fun insertContact(contact: Contact) = contactDao.insertContact(contact.copy(
        name = CryptoManager.encrypt(contact.name), phoneNumber = contact.phoneNumber?.let(CryptoManager::encrypt),
        note = CryptoManager.encrypt(contact.note)
    ))
    suspend fun deleteContact(contactId: String) = contactDao.deleteContact(contactId)

    suspend fun setPeerContact(owner: String, peer: String, name: String, added: Boolean, note: String = "") {
        require(owner.isNotBlank() && peer.isNotBlank() && owner != peer)
        val key = peerContactPrefix(owner) + peer
        val chatId = com.example.data.repository.FirestoreChatRepositoryImpl.getDirectChatId(owner, peer)
        if (added) {
            require(name.isNotBlank() && name.trim().length <= 128 && note.length <= 128)
            insertContact(Contact(key, name.trim(), null, isRegistered = true, note = note.trim()))
        } else {
            deleteContact(key)
        }
        chatDao.updateContactStatus(chatId, added)
        chatDao.updateActionMenuDismissed(chatId, true)
    }
}

// Keep the single Room primary key unique across accounts on a shared device.
private fun peerContactPrefix(owner: String) = "peer:${owner.length}:$owner:"

internal fun localContactKey(owner: String, id: String) = "phone:${owner.length}:$owner:$id"

internal fun contactsForAccount(contacts: List<Contact>, owner: String?): List<Contact> {
    val prefix = owner?.let(::peerContactPrefix)
    val localPrefix = owner?.let { localContactKey(it, "") }
    return contacts.mapNotNull { contact ->
        when {
            contact.id.startsWith("phone:") -> contact.takeIf { localPrefix != null && it.id.startsWith(localPrefix) }
            !contact.id.startsWith("peer:") -> contact
            prefix != null && contact.id.startsWith(prefix) -> contact.copy(id = contact.id.removePrefix(prefix))
            else -> null
        }
    }
}


internal fun draftPrefix(uid: String) = "account:${uid.length}:$uid:"
