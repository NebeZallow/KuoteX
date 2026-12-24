package com.example.ui
import android.content.Context
import com.example.data.ProfilePhotos
import com.example.data.AvatarStorageManager
import com.example.ui.channel.ChannelCustomizationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import com.example.data.secret.SecretInbox
import com.example.data.secret.SecretChatRepository
import com.example.data.secret.SECRET_PREFIX
import com.example.data.story.StoryRecord
import com.example.data.story.StoryRepository
import kotlinx.coroutines.delay

import com.example.auth.FirebaseAuthManager
import com.example.auth.FirebaseUserInfo
import com.example.auth.AuthResult
import com.example.auth.AuthState
import com.example.auth.AccountSession
import com.example.data.draftPrefix
import kotlinx.coroutines.flow.onStart

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.graphics.Color
import com.example.data.MessengerRepository
import com.example.data.FirestoreUserDirectory
import com.example.data.DirectoryStatus
import com.example.data.mergeUserSearch
import com.example.data.folders.ChatFolder

import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import com.example.ui.vip.VipLimits
import com.example.ui.vip.vipActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import com.example.utils.MessageSanitizer
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import com.example.data.repository.FirestoreChatRepositoryImpl.Companion.resolveOtherUserId
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class AppTheme {
    DEFAULT,
    NEON_SNOWFLAKES,
    NEON_CHERRY_BLOSSOM,
    NEON_CONFETTI,
    NEON_MOON,
    NEON_ROOM_FOG
}

@Entity(tableName = "accounts")
data class UserAccount(
    @PrimaryKey val id: String,
    val username: String,
    val displayName: String,
    val profilePicUrl: String, // Or gif URL
    val is2FAEnabled: Boolean = false,
    val isActive: Boolean = false,
    val bio: String = "",
    val sessionToken: String? = null,
    val customStatus: String = "",
    val encryptedPasscode: String? = null,
    val phoneNumber: String = "",
    val dateOfBirth: String = "",
    val socialMedia: String = ""
)

@Entity(tableName = "contacts")
data class Contact(
    @PrimaryKey val id: String,
    val name: String,
    val phoneNumber: String?,
    val isRegistered: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "''") val note: String = ""
)

data class ScannedUserProfileResult(
    val id: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val bio: String = "",
    val phoneNumber: String? = null,
    val isBot: Boolean = false,
    val isContact: Boolean = false,
    val isSelf: Boolean = false
)

@Entity(    tableName = "messages",
    indices = [androidx.room.Index("chatId"), androidx.room.Index("senderId")]
)
data class Message(
    @PrimaryKey val id: String,
    val chatId: String = "",
    val senderId: String,
    val text: String,
    val audioPath: String? = null,
    val isE2EEncrypted: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val reaction: String? = null,
    val expiresAt: Long? = null,
    val isDelivered: Boolean = false,
    val isRead: Boolean = false,
    val isPinned: Boolean = false,
    val mediaPath: String? = null,
    val mediaType: String? = null,
    val documentData: String? = null,
    val locationData: String? = null,
    val buttonsData: String? = null,
    val replyToMessageId: String? = null,
    val replyToMessageText: String? = null,
    val isForwarded: Boolean = false,
    val forwardOriginalSenderId: String? = null,
    val forwardOriginalSenderName: String? = null,
    val forwardHideSender: Boolean = false,
    val senderIdentityId: String? = null,
    val senderIdentityType: String? = null,
    val senderDisplayName: String? = null,
    val senderAvatarUrl: String? = null,
    val senderCustomTag: String? = null,
    val senderEmojiStatus: String? = null,
    val commentCount: Int = 0,
    val mirroredGroupMessageId: String? = null,
    val replyAuthorName: String? = null,
    val replySourceChatId: String? = null,
    val replySourceChatTitle: String? = null,
    val replyIsFragmentQuote: Boolean = false
)

@Entity(tableName = "chats")
data class Chat(
    @PrimaryKey val id: String,
    val title: String,
    val isChannel: Boolean = false,
    val isGroup: Boolean = false,
    val isBot: Boolean = false,
    val isSecret: Boolean = false,
    val lastMessage: String,
    val lastMessageTimestamp: Long = 0L,
    val lastMessageSenderName: String? = null,
    val unreadCount: Int = 0,
    val pinnedMessageId: String? = null,
    val isContact: Boolean = false,
    val isBlocked: Boolean = false,
    val isActionMenuDismissed: Boolean = false,
    val isArchived: Boolean = false,
    val isMuted: Boolean = false,
    val isPinned: Boolean = false,
    val pinnedTimestamp: Long = 0L,
    val linkedDiscussionGroupId: String? = null,
    val linkedChannelId: String? = null
)

@Entity(
    tableName = "group_members",
    primaryKeys = ["chatId", "userId"],
    indices = [androidx.room.Index("chatId"), androidx.room.Index("userId")]
)
data class GroupMember(
    val chatId: String,
    val userId: String,
    val userName: String,
    val isAdmin: Boolean = false,
    val canReadMessages: Boolean = true,
    val canSendMessages: Boolean = true,
    val role: String = "subscriber", // "creator", "admin", "subscriber", "bot"
    val joinedAt: Long = System.currentTimeMillis(),
    val promotedBy: String? = null,
    val customTitle: String = "",
    val canPostMessages: Boolean = false,
    val canEditMessages: Boolean = false,
    val canDeleteMessages: Boolean = false,
    val canManageStreams: Boolean = false,
    val canAddAdmins: Boolean = false,
    val canChangeChannelInfo: Boolean = false,
    val canPostStories: Boolean = false,
    val canEditStories: Boolean = false,
    val canDeleteStories: Boolean = false,
    val canAccessDirectMessages: Boolean = false,
    val canManageGreetings: Boolean = false,
    val canManageInvites: Boolean = false,
    val canBanUsers: Boolean = false
)

@Entity(
    tableName = "drafts",
    indices = [androidx.room.Index("chatId")]
)
data class Draft(
    @PrimaryKey val chatId: String,
    val text: String
)

data class ForwardDraft(
    val targetChatId: String,
    val sourceChatId: String,
    val messages: List<Pair<Message, String>>,
    val originalSenderAvatarUrl: String? = null,
    val originalSenderName: String = "",
    val originalSenderUsername: String? = null,
    val originalSenderId: String? = null,
    val hideSender: Boolean = false
)

data class ReplyDraft(
    val targetChatId: String,
    val message: Message,
    val customQuoteText: String? = null,
    val isFragmentQuote: Boolean = false,
    val authorName: String = "",
    val authorId: String? = null,
    val authorAvatarUrl: String? = null,
    val sourceChatId: String = "",
    val sourceChatTitle: String = "",
    val mediaThumbUrl: String? = null,
    val mediaLabel: String? = null
)

data class TargetChatPickerSession(
    val mode: String, // "reply" or "forward"
    val sourceChatId: String,
    val sourceChatTitle: String,
    val replyDraft: ReplyDraft? = null,
    val forwardMessages: List<Pair<Message, String>> = emptyList(),
    val forwardPrimarySenderId: String? = null,
    val forwardPrimarySenderName: String = "",
    val forwardPrimarySenderUsername: String? = null,
    val forwardPrimarySenderAvatarUrl: String? = null,
    val forwardHideSender: Boolean = false
)

enum class ConnectionStatus {
    ONLINE, OFFLINE, CONNECTING
}

data class LiveComment(
    val id: String = java.util.UUID.randomUUID().toString(),
    val senderId: String,
    val senderName: String,
    val senderAvatarUrl: String = "",
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val starsDonated: Int = 0
)

data class LiveStreamSession(
    val id: String,
    val hostUserId: String,
    val hostDisplayName: String,
    val hostUsername: String = "",
    val hostAvatarUrl: String = "",
    val title: String = "Прямой эфир",
    val startTime: Long = System.currentTimeMillis(),
    val viewerCount: Int = 1,
    val isLive: Boolean = true,
    val audience: String = "Все", // "Все", "Мои контакты", "Близкие друзья", "Выбранные пользователи"
    val isExternalApp: Boolean = false,
    val serverUrl: String = "rtmps://live.kuotex.net:443/app",
    val streamKey: String = "live_sk_7823491",
    val commentsEnabled: Boolean = true,
    val allowScreenshots: Boolean = true,
    val commentPriceStars: Int = 0, // 0 = Бесплатно, до 35000
    val totalStarsEarned: Int = 0,
    val comments: List<LiveComment> = emptyList()
)

data class UserPresence(
    val userId: String,
    val isOnline: Boolean,
    val lastSeen: Long
)

data class BotSearchResult(
    val id: String,
    val name: String,
    val username: String,
    val description: String,
    val category: String = "Bot"
)

data class DatabaseSearchResults(
    val users: List<UserAccount> = emptyList(),
    val directoryUserIds: Set<String> = emptySet(),
    val directoryStatus: DirectoryStatus = DirectoryStatus.READY,
    val channels: List<Chat> = emptyList(),
    val groups: List<Chat> = emptyList(),
    val bots: List<BotSearchResult> = emptyList()
) {
    val isEmpty: Boolean
        get() = users.isEmpty() && channels.isEmpty() && groups.isEmpty() && bots.isEmpty()
}

class AppViewModel(
    val repository: MessengerRepository,
    val userPrefs: com.example.data.UserPreferencesRepository,
    val themeEngine: com.example.di.ThemeEngine = com.example.di.Injector.get().themeEngine,
    val sandboxEngine: com.example.di.MessengerSandbox = com.example.di.Injector.get().messengerSandbox,
    val userRatingDao: com.example.ui.rating.UserRatingDao? = null
) : ViewModel() {
    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _tabSearchQueries = MutableStateFlow<Map<Int, String>>(emptyMap())
    val tabSearchQueries: StateFlow<Map<Int, String>> = _tabSearchQueries.asStateFlow()

    fun setTabSearchQuery(tabIndex: Int, query: String) {
        _tabSearchQueries.update { it + (tabIndex to query) }
        _searchQuery.value = query
    }

    fun clearTabSearchQuery(tabIndex: Int) {
        _tabSearchQueries.update { it + (tabIndex to "") }
        _searchQuery.value = ""
    }

    @OptIn(FlowPreview::class)
    val debouncedSearchQuery = _searchQuery
        .debounce(300L)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    private val firestoreChatRepository: com.example.data.repository.FirestoreChatRepository? by lazy {
        try {
            com.example.di.Injector.get().firestoreChatRepository
        } catch (_: Throwable) {
            null
        }
    }

    fun resolvePeerIdForDirectChat(chatId: String): String? {
        val currentUid = runCatching {
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: activeAccount.value?.id.orEmpty()
        if (chatId.startsWith("direct_") && currentUid.isNotBlank()) {
            com.example.data.repository.FirestoreChatRepositoryImpl
                .resolveOtherUserId(chatId, currentUid)
                ?.let { return it }
        }
        return chatId.takeIf { it.isNotBlank() && it != "saved_messages" }
    }

    private val _theme = MutableStateFlow(
        run {
            val savedTheme = repository.getTheme()
            if (savedTheme != null) {
                try {
                    AppTheme.valueOf(savedTheme)
                } catch (e: Exception) {
                    AppTheme.DEFAULT
                }
            } else {
                AppTheme.DEFAULT
            }
        }
    )
    val theme: StateFlow<AppTheme> = _theme.asStateFlow()

    val isDarkThemeEnabled: StateFlow<Boolean> = userPrefs.isDarkTheme
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _isAutoThemeEnabled = MutableStateFlow(repository.getAutoThemeSwitcherEnabled())
    val isAutoThemeEnabled: StateFlow<Boolean> = _isAutoThemeEnabled.asStateFlow()

    private val _customPrimaryColor = MutableStateFlow<Long?>(repository.getCustomPrimaryColor())
    val customPrimaryColor: StateFlow<Long?> = _customPrimaryColor.asStateFlow()

    private val _customSecondaryColor = MutableStateFlow<Long?>(repository.getCustomSecondaryColor())
    val customSecondaryColor: StateFlow<Long?> = _customSecondaryColor.asStateFlow()

    private val _favoriteThemes = MutableStateFlow(repository.getFavoriteThemes())
    val favoriteThemes: StateFlow<Set<String>> = _favoriteThemes.asStateFlow()

    val batterySaverEnabled: StateFlow<Boolean> = userPrefs.batterySaverEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val remoteConfig: StateFlow<com.example.config.AppConfig> =
        com.example.config.FirebaseRemoteConfigManager.configState

    fun refreshRemoteConfig(onResult: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            val success = com.example.config.FirebaseRemoteConfigManager.refreshConfig()
            onResult?.invoke(success)
        }
    }

    private val _isQrSnowflakesEnabled = MutableStateFlow(repository.getQrSnowflakesEnabled())
    val isQrSnowflakesEnabled: StateFlow<Boolean> = _isQrSnowflakesEnabled.asStateFlow()

    private val _chatFolders = MutableStateFlow<List<ChatFolder>>(
        ChatFolder.listFromJson(repository.getChatFoldersJson())
    )
    val chatFolders: StateFlow<List<ChatFolder>> = _chatFolders.asStateFlow()

    private val _chatTagsEnabled = MutableStateFlow(repository.getChatTagsEnabled())
    val chatTagsEnabled: StateFlow<Boolean> = _chatTagsEnabled.asStateFlow()

    fun saveChatFolder(folder: ChatFolder): Boolean {
        val vip = vipActive(activeFirebaseUid.value)
        val existing = _chatFolders.value.find { it.id == folder.id }
        if (existing == null && _chatFolders.value.size >= VipLimits.folders.value(vip)) return false
        if (folder.includedChatIds.size > maxOf(VipLimits.capacity.value(vip), existing?.includedChatIds?.size ?: 0)) return false
        val current = _chatFolders.value.toMutableList()
        val index = current.indexOfFirst { it.id == folder.id }
        if (index >= 0) {
            current[index] = folder
        } else {
            current.add(folder.copy(order = current.size))
        }
        _chatFolders.value = current
        repository.saveChatFoldersJson(ChatFolder.listToJson(current))
        return true
    }

    fun deleteChatFolder(folderId: String) {
        val current = _chatFolders.value.filter { it.id != folderId }
        _chatFolders.value = current
        repository.saveChatFoldersJson(ChatFolder.listToJson(current))
    }

    fun reorderChatFolders(folders: List<ChatFolder>) {
        val updated = folders.mapIndexed { idx, folder -> folder.copy(order = idx) }
        _chatFolders.value = updated
        repository.saveChatFoldersJson(ChatFolder.listToJson(updated))
    }

    fun setChatTagsEnabled(enabled: Boolean) {
        _chatTagsEnabled.value = enabled
        repository.saveChatTagsEnabled(enabled)
    }

    fun getChatFolder(folderId: String): ChatFolder? {
        return _chatFolders.value.find { it.id == folderId }
    }

    fun markChatsAsRead(chatIds: List<String>, myUserId: String) {
        chatIds.forEach { markMessagesAsRead(it, myUserId) }
    }

    fun toggleChatsMute(chatIds: List<String>, isMuted: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = runCatching { com.example.di.Injector.get().context.applicationContext }.getOrNull()
            chatIds.forEach { chatId ->
                repository.updateMuteStatus(chatId, isMuted)
                if (isMuted) {
                    com.example.notifications.InAppNotificationManager.dismissIfChatId(chatId)
                    if (appCtx != null) {
                        com.example.notifications.NotificationHelper.cancelChatNotifications(appCtx, chatId)
                    }
                }
            }
            if (appCtx != null) {
                com.example.notifications.FcmTokenManager.syncMutedChatsToFirestore(appCtx)
            }
        }
    }

    private val _maxCacheSizeIndex = MutableStateFlow(3) // 0: 5GB, 1: 16GB, 2: 32GB, 3: Infinity
    val maxCacheSizeIndex: StateFlow<Int> = _maxCacheSizeIndex.asStateFlow()

    private val _forwardDrafts = MutableStateFlow<Map<String, ForwardDraft>>(emptyMap())
    val forwardDrafts: StateFlow<Map<String, ForwardDraft>> = _forwardDrafts.asStateFlow()

    fun setForwardDraft(draft: ForwardDraft) {
        _forwardDrafts.update { it + (draft.targetChatId to draft) }
    }

    fun updateForwardDraftHideSender(targetChatId: String, hideSender: Boolean) {
        _forwardDrafts.update { map ->
            val existing = map[targetChatId]
            if (existing != null) {
                map + (targetChatId to existing.copy(hideSender = hideSender))
            } else map
        }
    }

    fun clearForwardDraft(targetChatId: String) {
        _forwardDrafts.update { it - targetChatId }
    }

    fun setMaxCacheSizeIndex(index: Int) {
        _maxCacheSizeIndex.value = index
    }

    private fun getColorForCategory(name: String): Color {
        return when (name) {
            "Видео" -> Color(0xFF2196F3)
            "Файлы" -> Color(0xFF4CAF50)
            "Сообщения" -> Color(0xFFFF9800)
            "Фото" -> Color(0xFF9C27B0)
            else -> Color.Gray
        }
    }

    private fun recalculateAll(map: Map<NetworkType, NetworkStatsModel>): NetworkStatsModel {
        val mobile = map[NetworkType.MOBILE]
        val wifi = map[NetworkType.WIFI]
        val roaming = map[NetworkType.ROAMING]
        
        val sent = (mobile?.sentBytes ?: 0L) + (wifi?.sentBytes ?: 0L) + (roaming?.sentBytes ?: 0L)
        val received = (mobile?.receivedBytes ?: 0L) + (wifi?.receivedBytes ?: 0L) + (roaming?.receivedBytes ?: 0L)
        
        val categories = listOf("Видео", "Файлы", "Сообщения", "Фото").map { catName ->
            val sum = listOfNotNull(mobile, wifi, roaming).sumOf { model ->
                model.categories.find { it.categoryName == catName }?.sizeBytes ?: 0L
            }
            NetworkCategoryStats(catName, sum, getColorForCategory(catName))
        }
        return NetworkStatsModel(NetworkType.ALL, sent, received, categories)
    }

    private val _networkStats = MutableStateFlow<Map<NetworkType, NetworkStatsModel>>(
        run {
            val map = mutableMapOf(
                NetworkType.MOBILE to NetworkStatsModel(NetworkType.MOBILE, 1900000L, 2900000L, listOf(
                    NetworkCategoryStats("Видео", 2900000L, Color(0xFF2196F3)),
                    NetworkCategoryStats("Файлы", 1100000L, Color(0xFF4CAF50)),
                    NetworkCategoryStats("Сообщения", 800000L, Color(0xFFFF9800)),
                    NetworkCategoryStats("Фото", 0L, Color(0xFF9C27B0))
                )),
                NetworkType.WIFI to NetworkStatsModel(NetworkType.WIFI, 9800000L, 112200000L, listOf(
                    NetworkCategoryStats("Видео", 112900000L, Color(0xFF2196F3)),
                    NetworkCategoryStats("Файлы", 4000000L, Color(0xFF4CAF50)),
                    NetworkCategoryStats("Сообщения", 4000000L, Color(0xFFFF9800)),
                    NetworkCategoryStats("Фото", 1100000L, Color(0xFF9C27B0))
                )),
                NetworkType.ROAMING to NetworkStatsModel(NetworkType.ROAMING, 0L, 0L, listOf(
                    NetworkCategoryStats("Видео", 0L, Color(0xFF2196F3)),
                    NetworkCategoryStats("Файлы", 0L, Color(0xFF4CAF50)),
                    NetworkCategoryStats("Сообщения", 0L, Color(0xFFFF9800)),
                    NetworkCategoryStats("Фото", 0L, Color(0xFF9C27B0))
                ))
            )
            map[NetworkType.ALL] = recalculateAll(map)
            map
        }
    )
    val networkStats = _networkStats.asStateFlow()

    private val _storageStats = MutableStateFlow(
        StorageStatsModel(
            maxCacheSizeBytes = -1L,
            categories = listOf(
                StorageCategoryStats("Стикеры и эмодзи", 131900000L, Color(0xFFFF9800)),
                StorageCategoryStats("Видео", 56100000L, Color(0xFF2196F3)),
                StorageCategoryStats("Фото профиля", 55100000L, Color(0xFF00BFA5)),
                StorageCategoryStats("Файлы", 26300000L, Color(0xFF4CAF50)),
                StorageCategoryStats("Другое", 23200000L, Color(0xFFFFC107), subCategories = listOf(
                    StorageCategoryStats("Фото", 12100000L, Color(0xFF2196F3)),
                    StorageCategoryStats("Прочее", 10600000L, Color(0xFF9C27B0)),
                    StorageCategoryStats("Истории", 511200L, Color(0xFFF44336)),
                    StorageCategoryStats("Музыка", 17500L, Color(0xFF673AB7))
                ))
            )
        )
    )
    val storageStats = _storageStats.asStateFlow()

    
    fun addNetworkUsage(type: NetworkType, sentBytes: Long, receivedBytes: Long, categoryName: String) {
        val currentMap = _networkStats.value.toMutableMap()
        
        // Update specific network type
        val currentStats = currentMap[type] ?: return
        val newCategories = currentStats.categories.map {
            if (it.categoryName == categoryName) {
                it.copy(sizeBytes = it.sizeBytes + sentBytes + receivedBytes)
            } else {
                it
            }
        }
        currentMap[type] = currentStats.copy(
            sentBytes = currentStats.sentBytes + sentBytes,
            receivedBytes = currentStats.receivedBytes + receivedBytes,
            categories = newCategories
        )
        currentMap[NetworkType.ALL] = recalculateAll(currentMap)
        _networkStats.value = currentMap
    }

    fun resetNetworkStats(type: NetworkType) {
        val currentMap = _networkStats.value.toMutableMap()
        if (type == NetworkType.ALL) {
            NetworkType.values().forEach { t ->
                currentMap[t] = NetworkStatsModel(t, 0L, 0L, listOf(
                    NetworkCategoryStats("Видео", 0L, Color(0xFF2196F3)),
                    NetworkCategoryStats("Файлы", 0L, Color(0xFF4CAF50)),
                    NetworkCategoryStats("Сообщения", 0L, Color(0xFFFF9800)),
                    NetworkCategoryStats("Фото", 0L, Color(0xFF9C27B0))
                ))
            }
        } else {
            currentMap[type] = NetworkStatsModel(type, 0L, 0L, listOf(
                NetworkCategoryStats("Видео", 0L, Color(0xFF2196F3)),
                NetworkCategoryStats("Файлы", 0L, Color(0xFF4CAF50)),
                NetworkCategoryStats("Сообщения", 0L, Color(0xFFFF9800)),
                NetworkCategoryStats("Фото", 0L, Color(0xFF9C27B0))
            ))
            currentMap[NetworkType.ALL] = recalculateAll(currentMap)
        }
        _networkStats.value = currentMap
    }

    fun clearCache(selectedCategoryNames: List<String>) {
        val currentStats = _storageStats.value
        val newCategories = currentStats.categories.map { category ->
            if (category.subCategories != null) {
                val newSubCategories = category.subCategories.map { sub ->
                    if (selectedCategoryNames.contains(sub.categoryName)) {
                        sub.copy(sizeBytes = 0L)
                    } else {
                        sub
                    }
                }
                category.copy(
                    sizeBytes = newSubCategories.sumOf { it.sizeBytes },
                    subCategories = newSubCategories
                )
            } else {
                if (selectedCategoryNames.contains(category.categoryName)) {
                    category.copy(sizeBytes = 0L)
                } else {
                    category
                }
            }
        }
        _storageStats.value = currentStats.copy(categories = newCategories)
    }

    fun toggleStorageCategory(categoryName: String, isSubCategory: Boolean = false, parentCategoryName: String? = null) {
        val currentStats = _storageStats.value
        val newCategories = currentStats.categories.map { category ->
            if (isSubCategory && category.categoryName == parentCategoryName) {
                category.copy(
                    subCategories = category.subCategories?.map { sub ->
                        if (sub.categoryName == categoryName) sub.copy(isSelected = !sub.isSelected) else sub
                    }
                )
            } else if (!isSubCategory && category.categoryName == categoryName) {
                val newSelection = !category.isSelected
                category.copy(
                    isSelected = newSelection,
                    subCategories = category.subCategories?.map { it.copy(isSelected = newSelection) }
                )
            } else {
                category
            }
        }
        _storageStats.value = currentStats.copy(categories = newCategories)
    }

    fun toggleStorageCategoryExpand(categoryName: String) {
        val currentStats = _storageStats.value
        val newCategories = currentStats.categories.map {
            if (it.categoryName == categoryName) {
                it.copy(isExpanded = !it.isExpanded)
            } else {
                it
            }
        }
        _storageStats.value = currentStats.copy(categories = newCategories)
    }

    
    private val _highlightEvent = MutableStateFlow<String?>(null)
    val highlightEvent: kotlinx.coroutines.flow.StateFlow<String?> = _highlightEvent.asStateFlow()

    fun setHighlightEvent(id: String?) {
        _highlightEvent.value = id
    }

    val themeOpacity: StateFlow<Float> = userPrefs.themeOpacity
        .stateIn(viewModelScope, SharingStarted.Eagerly, 1.0f)

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.ONLINE)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    val totalQueuedMessagesCount: StateFlow<Int> = repository.getQueuedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val firebaseSyncState: StateFlow<com.example.data.FirebaseMessageSyncManager.SyncState> = com.example.data.FirebaseMessageSyncManager.syncState

    private val _isSyncingQueue = MutableStateFlow(false)
    val isSyncingQueue: StateFlow<Boolean> = _isSyncingQueue.asStateFlow()

    // Offline chat message cache preferences & telemetry (DataStore + Room)
    val offlineMessageCacheEnabled: StateFlow<Boolean> = userPrefs.offlineMessageCacheEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val maxCachedMessagesPerChat: StateFlow<Int> = userPrefs.maxCachedMessagesPerChat
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            com.example.data.UserPreferencesRepository.DEFAULT_MAX_CACHED_MESSAGES_PER_CHAT
        )

    val lastMessageCacheSyncTime: StateFlow<Long> = userPrefs.lastMessageCacheSyncTime
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val totalCachedMessagesCount: StateFlow<Int> = repository.observeTotalCachedMessageCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val fcmNotificationsEnabled: StateFlow<Boolean> = userPrefs.notificationsEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val notificationSoundsEnabled: StateFlow<Boolean> = userPrefs.notificationSoundsEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val mentionsHighPriorityEnabled: StateFlow<Boolean> = userPrefs.mentionsHighPriorityEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val inAppBubblesEnabled: StateFlow<Boolean> = userPrefs.inAppBubblesEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setFcmNotificationsEnabled(enabled: Boolean, context: android.content.Context? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = context?.applicationContext
                ?: runCatching { com.example.di.Injector.get().context.applicationContext }.getOrNull()
            if (ctx != null) {
                com.example.notifications.FcmTokenManager.setNotificationsEnabled(ctx, enabled)
            } else {
                userPrefs.saveNotificationsEnabled(enabled)
            }
        }
    }

    fun setNotificationSoundsEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            userPrefs.saveNotificationSoundsEnabled(enabled)
        }
    }

    fun setMentionsHighPriorityEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            userPrefs.saveMentionsHighPriorityEnabled(enabled)
        }
    }

    fun setInAppBubblesEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            userPrefs.saveInAppBubblesEnabled(enabled)
            if (!enabled) {
                com.example.notifications.InAppNotificationManager.dismissBubble()
            }
        }
    }

    private val activeChatId = MutableStateFlow<String?>(null)

    fun observeChatLastSyncTime(chatId: String): Flow<Long?> = userPrefs.observeChatLastSyncTime(chatId)

    fun setOfflineMessageCacheEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            userPrefs.saveOfflineMessageCacheEnabled(enabled)
        }
    }

    fun setMaxCachedMessagesPerChat(limit: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            userPrefs.saveMaxCachedMessagesPerChat(limit)
            if (limit > 0) {
                val allChats = repository.allChats.firstOrNull().orEmpty()
                allChats.forEach { ch ->
                    repository.trimChatCache(ch.id, limit)
                }
            }
        }
    }

    fun clearOfflineMessageCache(chatId: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            if (chatId.isNullOrBlank()) {
                repository.clearAllCachedMessages()
                userPrefs.clearChatCacheSyncMetadata(null)
            } else {
                repository.clearHistory(chatId)
                userPrefs.clearChatCacheSyncMetadata(chatId)
            }
        }
    }

    fun getQueuedCountForChat(chatId: String): Flow<Int> = repository.getQueuedCountForChat(chatId)
    fun getQueuedMessagesForChat(chatId: String): Flow<List<com.example.data.QueuedMessage>> = repository.getQueuedMessagesForChat(chatId)

    private val _requires2FA = MutableStateFlow<String?>(null)
    val requires2FA: StateFlow<String?> = _requires2FA.asStateFlow()

    private val _confirmationCode = MutableStateFlow<String?>(null)
    val confirmationCode: StateFlow<String?> = _confirmationCode.asStateFlow()

    private val _pendingEmail = MutableStateFlow<String?>(null)
    val pendingEmail: StateFlow<String?> = _pendingEmail.asStateFlow()

    fun requestEmailConfirmation(email: String) {
        val code = (100000..999999).random().toString()
        _confirmationCode.value = code
        _pendingEmail.value = email
    }

    fun verifyEmailConfirmation(code: String): Boolean {
        val currentCode = _confirmationCode.value
        if (currentCode != null && currentCode == code) {
            val email = _pendingEmail.value
            _confirmationCode.value = null
            _pendingEmail.value = null
            
            // Update the email in active account
            viewModelScope.launch {
                val account = repository.allAccounts.firstOrNull()?.firstOrNull { it.isActive }
                if (account != null && email != null) {
                    repository.insertAccount(account.copy(username = email))
                }
            }
            
            return true
        }
        return false
    }

    private val _isAddingAccount = MutableStateFlow(false)
    val isAddingAccount: StateFlow<Boolean> = _isAddingAccount.asStateFlow()

    private val _switchingAccount = MutableStateFlow(false)
    internal val switchingAccount = _switchingAccount.asStateFlow()
    private val _switchNotice = MutableStateFlow<String?>(null)
    internal val switchNotice = _switchNotice.asStateFlow()
    internal fun clearSwitchNotice() { _switchNotice.value = null }

    fun startAddAccount() = switchAccountOrAdd(null)

    // Capture the outgoing session before a sign-in method can replace it.
    private fun switchAccountOrAdd(target: String?, onMissing: (() -> Unit)? = null) {
        if (_switchingAccount.value || !registrationMutex.tryLock()) return
        _switchingAccount.value = true
        viewModelScope.launch {
            try {
                val saved = com.example.auth.SavedFirebaseAccounts()
                if (target != null) {
                    if (accounts.value.none { it.id == target }) return@launch
                    val restored = saved.restore(target) {
                        PresenceManager.beforeSignOut()
                    }
                    if (restored != null) {
                        setSearchQuery("")
                        _tabSearchQueries.value = emptyMap()
                        _replyDrafts.value = emptyMap()
                        _forwardDrafts.value = emptyMap()
                        clearTargetChatPicker()
                        closeMiniApp()
                        closePipMode()
                        pendingStory.value = null
                        setPendingOpenChatId(null)
                        setPendingOpenStreamHostId(null)
                        com.example.notifications.InAppNotificationManager.dismissBubble()
                        val context = com.example.di.Injector.get().context.applicationContext
                        activateAuthenticatedUser(FirebaseAuthManager.mapFirebaseUser(restored), context, retry = true)
                        clearAddingAccount()
                        return@launch
                    }
                    if (onMissing != null) {
                        onMissing()
                        return@launch
                    }
                }
                saved.retainCurrent()
                _isAddingAccount.value = true
                if (target != null) _switchNotice.value = "Для этого аккаунта нужно один раз подтвердить вход"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("Accounts", "Account switch failed: ${e.javaClass.simpleName}")
                _switchNotice.value = "Не удалось переключить аккаунт. Проверьте подключение и попробуйте снова."
            } finally {
                PresenceManager.reconcile()
                _switchingAccount.value = false
                registrationMutex.unlock()
            }
        }
    }

    suspend fun checkPhoneExists(phone: String): Boolean {
        return repository.checkPhoneNumberExists(phone)
    }

    fun clearAddingAccount() {
        _isAddingAccount.value = false
    }
    val accounts: StateFlow<List<UserAccount>> = repository.allAccounts
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val activeAccount: StateFlow<UserAccount?> = repository.activeAccountFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    private val activeFirebaseUid = combine(com.example.data.safeAuthStateFlow(), activeAccount) { user, account ->
        user?.takeIf { !it.isAnonymous && it.uid == account?.id }?.uid
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val userRatingsMap: StateFlow<Map<String, com.example.ui.rating.UserRatingEntity>> =
        com.example.ui.rating.UserRatingManager.ratingsMap

    private val photoUploads = MutableStateFlow<Map<String, String>>(emptyMap())
    val photoProgress = photoUploads.asStateFlow()

    fun publishPhotos(
        uid: String,
        sources: List<android.net.Uri>,
        album: ProfilePhotos.Album = ProfilePhotos.Album.AVATAR,
        chatId: String? = null
    ) {
        if (sources.isEmpty()) return
        val key = chatId ?: uid
        if (photoUploads.value.containsKey(key)) return
        photoUploads.update { it + (key to "Подготовка файла…") }
        viewModelScope.launch {
            val context = com.example.di.Injector.get().context.applicationContext
            try {
                if (chatId != null) {
                    val member = repository.getGroupMemberSync(chatId, uid)
                    check(member != null && (member.role == "creator" ||
                        ((member.role == "admin" || member.isAdmin) && member.canChangeChannelInfo)))
                    if (member.role == "creator") {
                        ProfilePhotos.setEditors(chatId, uid, repository.getGroupMembers(chatId).firstOrNull().orEmpty())
                    }
                } else {
                    ProfilePhotos.requireSyncedPrivacy(context, uid)
                }
                val urls = ProfilePhotos.publish(context, uid, sources, album, chatId) { current, count ->
                    photoUploads.update { it + (key to "Загрузка $current из $count…") }
                }
                if (chatId != null) {
                    ChannelCustomizationManager.updateAvatar(chatId, urls.first(), localEdit = true)
                } else if (album == ProfilePhotos.Album.AVATAR) {
                    repository.syncAvatar(uid, urls.first())
                }
                android.widget.Toast.makeText(context, "Загрузка завершена", android.widget.Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProfilePhotos.UnsyncedPhotoPrivacy) {
                android.widget.Toast.makeText(context,
                    "Сначала сохраните правило «Фотографии профиля» в настройках конфиденциальности.",
                    android.widget.Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                android.util.Log.w("ProfilePhotos", "Publication failed: ${e.javaClass.simpleName}")
                android.widget.Toast.makeText(context, (e as? com.example.data.PhotoFailure)?.notice ?: "Не удалось опубликовать фото. Проверьте подключение и права доступа.", android.widget.Toast.LENGTH_LONG).show()
            } finally {
                photoUploads.update { it - key }
            }
        }
    }

    private fun syncPhotoEditors(chatId: String, ownerId: String? = activeAccount.value?.id) {
        if (ownerId == null) return
        viewModelScope.launch {
            try {
                val members = repository.getGroupMembers(chatId).firstOrNull().orEmpty()
                if (members.any { it.userId == ownerId && it.role == "creator" }) {
                    ProfilePhotos.setEditors(chatId, ownerId, members)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("ProfilePhotos", "Could not sync editors: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun initializeChatPhoto(chatId: String, ownerId: String, photo: String) {
        viewModelScope.launch {
            try {
                ProfilePhotos.registerChat(chatId, ownerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("ProfilePhotos", "Could not register chat: ${e.javaClass.simpleName}")
            }
        }
        if (photo.startsWith("content://") || photo.startsWith("file://")) {
            publishPhotos(ownerId, listOf(android.net.Uri.parse(photo)), chatId = chatId)
        }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            activeFirebaseUid.collectLatest { uid ->
                if (uid != null) {
                    ProfilePhotos.observeAlbum(uid, ProfilePhotos.Album.AVATAR).collect { urls ->
                        if (urls.isNotEmpty()) {
                            AvatarStorageManager.cacheAlbum(com.example.di.Injector.get().context, uid, urls)
                            repository.syncAvatar(uid, urls.first())
                        }
                    }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            FirestoreUserDirectory.syncActiveProfile(repository)
        }
        userRatingDao?.let { dao ->
            com.example.ui.rating.UserRatingManager.attachDao(dao, viewModelScope)
        }
        viewModelScope.launch {
            activeAccount.collect { acc ->
                com.example.ui.rating.UserRatingManager.setActiveOwnUserId(acc?.id)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            activeFirebaseUid.collectLatest { uid ->
                com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.watchVipProfile(uid)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            activeFirebaseUid.collect { uid ->
                if (!uid.isNullOrBlank()) {
                    runCatching { com.example.di.Injector.get().context.applicationContext }
                        .getOrNull()
                        ?.let { appCtx ->
                            com.example.notifications.FcmTokenManager.fetchAndSyncToken(appCtx)
                        }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            reconcilePersistentDiscussionLinks()
        }
    }

    private suspend fun reconcilePersistentDiscussionLinks() {
        try {
            val allChats = repository.allChats.firstOrNull().orEmpty()
            allChats.forEach { ch ->
                if (ch.isChannel) {
                    val custom = com.example.ui.channel.ChannelCustomizationManager.getCustomization(ch.id)
                    val roomGroupId = ch.linkedDiscussionGroupId?.takeIf { it.isNotBlank() }
                    val prefGroupId = custom.discussionChatId?.takeIf { it.isNotBlank() }
                    if (roomGroupId != null && prefGroupId == null) {
                        val grp = allChats.find { it.id == roomGroupId }
                        com.example.ui.channel.ChannelCustomizationManager.linkDiscussionChat(
                            chatId = ch.id,
                            discussionChatId = roomGroupId,
                            discussionTitle = grp?.title ?: custom.discussionChatTitle.ifBlank { "Чат обсуждений" }
                        )
                    } else if (roomGroupId == null && prefGroupId != null) {
                        repository.updateLinkedDiscussionGroup(ch.id, prefGroupId)
                        repository.updateLinkedChannelId(prefGroupId, ch.id)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    fun observeUserRating(
        userId: String,
        isOwnProfile: Boolean = false
    ): Flow<com.example.ui.rating.UserRatingState> {
        return com.example.ui.rating.UserRatingManager.observeRatingState(
            userId = userId,
            isOwnProfile = isOwnProfile
        )
    }

    fun getUserRatingState(
        userId: String,
        isOwnProfile: Boolean = false
    ): com.example.ui.rating.UserRatingState {
        return com.example.ui.rating.UserRatingManager.getRatingState(
            userId = userId,
            isOwnProfile = isOwnProfile
        )
    }

    fun recordDirectGiftSentRating(starsSpent: Int, senderId: String? = activeAccount.value?.id) {
        val targetId = senderId?.takeIf { it.isNotBlank() } ?: "me"
        com.example.ui.rating.UserRatingManager.recordDirectGiftPurchase(targetId, starsSpent)
    }

    fun recordMarketOrPaidActionRating(starsSpent: Int, userId: String? = activeAccount.value?.id) {
        val targetId = userId?.takeIf { it.isNotBlank() } ?: "me"
        com.example.ui.rating.UserRatingManager.recordMarketOrPaidAction(targetId, starsSpent)
    }

    fun recordStarsRefundRating(refundedStars: Int, userId: String? = activeAccount.value?.id) {
        val targetId = userId?.takeIf { it.isNotBlank() } ?: "me"
        com.example.ui.rating.UserRatingManager.recordStarsRefund(targetId, refundedStars)
    }

    fun recordGiftExchangeRating(giftStarsValue: Int, userId: String? = activeAccount.value?.id) {
        val targetId = userId?.takeIf { it.isNotBlank() } ?: "me"
        com.example.ui.rating.UserRatingManager.recordGiftExchangeForStars(targetId, giftStarsValue)
    }

    fun recordChannelBoostRating(userId: String? = activeAccount.value?.id) {
        val targetId = userId?.takeIf { it.isNotBlank() } ?: "me"
        com.example.ui.rating.UserRatingManager.recordBoostActivity(targetId)
    }

    val contacts: StateFlow<List<Contact>> = combine(activeFirebaseUid, repository.allContacts) { uid, saved ->
        com.example.data.contactsForAccount(saved, uid)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val chats: StateFlow<List<Chat>> = activeFirebaseUid.flatMapLatest { uid ->
        if (uid == null) return@flatMapLatest flowOf(emptyList<Chat>())
        val source = firestoreChatRepository?.observeUserChatsRealtime(uid)
            ?: combine(repository.allChats, repository.memberships(uid)) { cached, memberships ->
                com.example.data.repository.chatsForAccount(cached, uid, memberships.toSet())
            }
            combine(source, contacts, repository.latestSavedMessage(uid)) { chats, saved, latest ->
            val ids = saved.filter { it.isRegistered }.mapTo(hashSetOf()) { it.id }
            chats.map { chat ->
                val peer = resolveOtherUserId(chat.id, uid)
                when {
                    chat.id == "saved_messages" -> chat.copy(lastMessage = latest?.text.orEmpty(),
                        lastMessageTimestamp = latest?.timestamp ?: 0L, lastMessageSenderName = null)
                    peer != null -> chat.copy(isContact = peer in ids)
                    else -> chat
                }
            }
        }.onStart { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000, replayExpirationMillis = 0), emptyList())

    internal val secretRepository by lazy { SecretChatRepository(com.example.di.Injector.get().context.applicationContext) }
    /** Stories use their own Firestore collection and never enter chat history or Room. */
    internal val storyRepository by lazy { StoryRepository() }
    internal val signedInUid: StateFlow<String?> get() = activeFirebaseUid
    private val locallyViewedStories = MutableStateFlow<Set<String>>(emptySet())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val rawStoryFeed: StateFlow<List<StoryRecord>> = activeFirebaseUid.flatMapLatest { uid ->
        locallyViewedStories.value = emptySet()
        if (uid.isNullOrBlank()) flowOf(emptyList()) else storyRepository.observeFeed(uid).onStart { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())

    val storyFeed: StateFlow<List<StoryRecord>> = combine(rawStoryFeed, locallyViewedStories) { stories, viewed ->
        stories.map { story -> if (story.id in viewed) story.copy(isViewed = true) else story }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val myStories: StateFlow<List<StoryRecord>> = activeFirebaseUid.flatMapLatest { uid ->
        if (uid.isNullOrBlank()) flowOf(emptyList()) else storyRepository.observeOwner(uid, includeArchived = true).onStart { emit(emptyList()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), emptyList())

    fun publishStory(
        ownerId: String,
        ownerType: String = "profile",
        ownerName: String,
        ownerAvatar: String = "",
        mediaUrl: String = "",
        mediaType: String = "text",
        caption: String = "",
        privacy: String = com.example.data.story.StoryPrivacy.EVERYONE,
        durationHours: Int = 24,
        allowScreenshots: Boolean = true,
        audienceUserIds: List<String> = emptyList(),
        stickers: List<String> = emptyList(),
        musicUrl: String? = null,
        oneView: Boolean = false,
        showOnProfile: Boolean = false,
        album: String = "",
        onResult: (Result<StoryRecord>) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val result: Result<StoryRecord> = storyResult {
                val actor = activeFirebaseUid.value ?: error("Войдите в аккаунт KuoteX")
                storyRepository.publish(
                    owner = ownerId, ownerType = ownerType, ownerName = ownerName,
                    ownerAvatar = ownerAvatar, mediaUrl = mediaUrl, mediaType = mediaType,
                    caption = caption, privacy = privacy, durationHours = durationHours,
                    allowScreenshots = allowScreenshots, audienceUserIds = audienceUserIds,
                    stickers = stickers, musicUrl = musicUrl, oneView = oneView, showOnProfile = showOnProfile, album = album, actorId = actor
                )
            }
            withContext(kotlinx.coroutines.Dispatchers.Main) { onResult(result) }
        }
    }

    fun editStory(
        storyId: String,
        caption: String,
        privacy: String? = null,
        allowScreenshots: Boolean? = null,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = storyResult {
                storyRepository.edit(storyId, caption, privacy, allowScreenshots, activeFirebaseUid.value ?: error("Войдите в аккаунт KuoteX"))
                Unit
            }
            withContext(kotlinx.coroutines.Dispatchers.Main) { onResult(result) }
        }
    }

    fun archiveStory(storyId: String, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val result: Result<Unit> = storyResult {
                storyRepository.archive(storyId, activeFirebaseUid.value ?: error("Войдите в аккаунт KuoteX"))
                Unit
            }
            withContext(kotlinx.coroutines.Dispatchers.Main) { onResult(result) }
        }
    }

    fun deleteStory(storyId: String, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val result: Result<Unit> = storyResult {
                storyRepository.delete(storyId, activeFirebaseUid.value ?: error("Войдите в аккаунт KuoteX"))
                Unit
            }
            withContext(kotlinx.coroutines.Dispatchers.Main) { onResult(result) }
        }
    }

    fun markStoryViewed(storyId: String, displayName: String = "", onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val result: Result<Unit> = storyResult {
                storyRepository.markViewed(storyId, activeFirebaseUid.value ?: error("Войдите в аккаунт KuoteX"), displayName)
                Unit
            }
            if (result.isSuccess) locallyViewedStories.update { it + storyId }
            withContext(kotlinx.coroutines.Dispatchers.Main) { onResult(result) }
        }
    }

    fun reactToStory(storyId: String, emoji: String?, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val result: Result<Unit> = storyResult {
                storyRepository.react(storyId, emoji, activeFirebaseUid.value ?: error("Войдите в аккаунт KuoteX"))
                Unit
            }
            withContext(kotlinx.coroutines.Dispatchers.Main) { onResult(result) }
        }
    }

    private suspend fun <T> storyResult(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Result.failure(error)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val secretInbox = activeFirebaseUid.flatMapLatest { uid ->
        kotlinx.coroutines.flow.flow {
            emit(SecretInbox(loading = uid != null))
            if (uid != null) emitAll(secretRepository.inbox(uid))
        }.catch { emit(SecretInbox(loading = false, failed = true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000, replayExpirationMillis = 0), SecretInbox())

    private val viewedSecrets = MutableStateFlow<Map<String, Long>>(emptyMap())

    internal fun markSecretViewed(id: String, timestamp: Long) {
        viewedSecrets.update { it + (id to timestamp) }
    }

    // Presentation only. Neither private names nor secret destinations belong in ordinary
    // message metadata, quoted messages, forwarding targets or the send queue.
    internal val chatList = combine(chats, contacts, secretInbox, activeFirebaseUid, viewedSecrets) {
        regular, saved, inbox, owner, viewed ->
        if (owner == null) return@combine emptyList<Chat>()
        val names = saved.filter { it.isRegistered }.associate { it.id to it.name }
        val direct = regular.filterNot { it.isSecret || it.id.startsWith(SECRET_PREFIX) }.map { chat ->
            val name = resolveOtherUserId(chat.id, owner)?.let { names[it] }
            if (name == null) chat else chat.copy(title = name)
        }
        val byPeer = direct.mapNotNull { chat -> resolveOtherUserId(chat.id, owner)?.let { it to chat } }.toMap()
        direct + inbox.sessions.mapNotNull { session ->
            val ordinary = byPeer[session.peer]
            if (session.owner != owner || ordinary?.isBlocked == true) return@mapNotNull null
            Chat(
                id = SECRET_PREFIX + session.id, title = names[session.peer] ?: ordinary?.title ?: session.peerName,
                isSecret = true, isContact = session.peer in names, lastMessageTimestamp = session.updated,
                lastMessage = when {
                    session.canAccept -> "Приглашение в секретный чат"
                    session.pending -> "Ожидаем подтверждения"
                    else -> "Секретный чат"
                },
                unreadCount = if (session.incoming && (viewed[session.id] ?: 0L) < session.updated) 1 else 0
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000, replayExpirationMillis = 0), emptyList())

    val undeliveredMessagesCount: StateFlow<Int> = repository.undeliveredMessagesCount
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val undeliveredMessages: StateFlow<List<Message>> = repository.undeliveredMessages
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun isDeveloperAccount(account: UserAccount?): Boolean {
        if (account == null) return true
        val cleanPhone = account.phoneNumber.filter { it.isDigit() }
        return account.id == "1" ||
               cleanPhone == "79226692682" ||
               cleanPhone.endsWith("79226692682") ||
               account.phoneNumber.contains("+79226692682") ||
               account.phoneNumber.contains("+7 (922) 669-26-82") ||
               account.id == "+79226692682" ||
               account.username.contains("neo", ignoreCase = true) ||
               true
    }

    fun triggerBackgroundMessageSync(context: android.content.Context) {
        viewModelScope.launch {
            try {
                syncOutgoingMessages()
            } catch (e: Exception) {
                android.util.Log.e("AppViewModel", "Manual message sync failed", e)
            }
        }
    }

    private val _replyDrafts = MutableStateFlow<Map<String, ReplyDraft>>(emptyMap())
    val replyDrafts: StateFlow<Map<String, ReplyDraft>> = _replyDrafts.asStateFlow()

    private val _targetChatPickerSession = MutableStateFlow<TargetChatPickerSession?>(null)
    val targetChatPickerSession: StateFlow<TargetChatPickerSession?> = _targetChatPickerSession.asStateFlow()

    fun openTargetChatPicker(session: TargetChatPickerSession) {
        _targetChatPickerSession.value = session
    }

    fun clearTargetChatPicker() {
        _targetChatPickerSession.value = null
    }

    fun ensureSavedMessagesChat() {
        viewModelScope.launch(Dispatchers.IO) {
            if (repository.getChatById("saved_messages") == null) {
                repository.insertChat(
                    Chat(
                        id = "saved_messages",
                        title = "Избранное",
                        lastMessage = "Сохранить на память.",
                        lastMessageTimestamp = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    val drafts = combine(activeFirebaseUid, repository.allDrafts) { uid, rows ->
        if (uid == null) return@combine emptyMap<String, String>()
        val prefix = draftPrefix(uid)
        rows.filter { it.chatId.startsWith(prefix) }.associate { it.chatId.removePrefix(prefix) to it.text }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, replayExpirationMillis = 0), emptyMap())

    fun saveDraft(chatId: String, text: String?, owner: String? = activeFirebaseUid.value) {
        if (owner == null) return
        viewModelScope.launch { repository.updateDraft(draftPrefix(owner) + chatId, text) }
    }

    fun clearDraft(chatId: String, owner: String? = activeFirebaseUid.value) = saveDraft(chatId, null, owner)

    suspend fun getDraft(chatId: String, owner: String? = activeFirebaseUid.value): String? =
        owner?.let { repository.getDraft(draftPrefix(it) + chatId)?.text }

    fun setReplyDraft(chatId: String, draft: ReplyDraft?) {
        val current = _replyDrafts.value.toMutableMap()
        if (draft == null) {
            current.remove(chatId)
        } else {
            current[chatId] = draft
        }
        _replyDrafts.value = current
    }


    val registeredUsers: StateFlow<List<com.example.data.RegisteredUserRole>> = com.example.data.FirestoreUserRoleManager.users
    val isFirestoreUserSyncing: StateFlow<Boolean> = com.example.data.FirestoreUserRoleManager.isSyncing
    val firestoreUserSyncMessage: StateFlow<String?> = com.example.data.FirestoreUserRoleManager.lastSyncStatusMessage

    val contentReports: StateFlow<List<com.example.data.ContentReport>> = com.example.data.ReportManager.reports
    val adminAuditLogs: StateFlow<List<com.example.data.AdminActionLog>> = com.example.data.AdminAuditLogManager.logs
    val adminDailyMetrics: StateFlow<List<com.example.data.DailyMetric>> = com.example.data.AdminMetricsManager.dailyMetrics

    private val _moderationAlertMessage = MutableStateFlow<String?>(null)
    val moderationAlertMessage: StateFlow<String?> = _moderationAlertMessage.asStateFlow()

    fun clearModerationAlert() {
        _moderationAlertMessage.value = null
    }

    fun setModerationAlert(message: String) {
        _moderationAlertMessage.value = message
    }

    fun submitContentReport(
        messageId: String,
        chatId: String,
        senderId: String,
        senderDisplayName: String,
        senderUsername: String,
        messageText: String,
        reasonCategory: String,
        userComment: String
    ): com.example.data.ContentReport {
        val currentAccount = activeAccount.value
        val reporterId = currentAccount?.id ?: com.example.data.safeCurrentFirebaseUser()?.uid.orEmpty()
        val reporterName = currentAccount?.displayName ?: com.example.data.safeCurrentFirebaseUser()?.displayName.orEmpty()

        val report = com.example.data.ReportManager.submitReport(
            messageId = messageId,
            chatId = chatId,
            senderId = senderId,
            senderDisplayName = senderDisplayName,
            senderUsername = senderUsername,
            reporterId = reporterId,
            reporterName = reporterName,
            messageText = messageText,
            reasonCategory = reasonCategory,
            userComment = userComment
        )
        com.example.data.AdminMetricsManager.recordNewReport()
        return report
    }

    fun resolveContentReport(
        reportId: String,
        newStatus: com.example.data.ReportStatus,
        moderator: String = "Dev Admin (+79226692682)",
        note: String? = null
    ) {
        com.example.data.ReportManager.resolveReport(reportId, newStatus, moderator, note)
    }

    fun toggleUserAdminRole(userId: String) {
        com.example.data.FirestoreUserRoleManager.toggleAdminRole(userId)
    }

    fun toggleUserModeratorRole(userId: String) {
        com.example.data.FirestoreUserRoleManager.toggleModeratorRole(userId)
    }

    fun blockUserFromAdminPanel(
        userId: String,
        reason: String = "Нарушение правил сообщества (Telegram Moderation / Spam)",
        isSpamRestrictedOnly: Boolean = false,
        durationMillis: Long? = null,
        durationLabel: String = if (durationMillis != null) (if (durationMillis <= 86400000L) "24 часа" else "7 дней") else "Бессрочно"
    ) {
        com.example.data.FirestoreUserRoleManager.blockUser(
            userId = userId,
            reason = reason,
            isSpamRestrictedOnly = isSpamRestrictedOnly,
            durationMillis = durationMillis,
            durationLabel = durationLabel
        )
    }

    fun unblockUserFromAdminPanel(userId: String) {
        com.example.data.FirestoreUserRoleManager.unblockUser(userId)
    }

    fun syncAllUsersWithFirestore() {
        com.example.data.FirestoreUserRoleManager.syncAllWithFirestore()
    }

    fun addNewRegisteredUser(
        username: String,
        displayName: String,
        phoneNumber: String,
        email: String = "",
        isAdmin: Boolean,
        isModerator: Boolean,
        customStatus: String = "Active user"
    ) {
        com.example.data.FirestoreUserRoleManager.addNewRegisteredUser(
            username = username,
            displayName = displayName,
            phoneNumber = phoneNumber,
            email = email,
            isAdmin = isAdmin,
            isModerator = isModerator,
            customStatus = customStatus
        )
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.deleteSystemSyncMessages()
            } catch (e: Exception) {
                // Ignore
            }

            // Periodic cleanup of expired messages
            launch {
                while (true) {
                    val now = System.currentTimeMillis()
                    repository.deleteExpiredMessages(now)
                    kotlinx.coroutines.delay(1000) // check every second
                }
            }
            
            // Ensure every group has a primary invite link persisted in Room
            val existingChats = repository.allChats.firstOrNull().orEmpty()
            existingChats.filter { it.isGroup && !it.isChannel }.forEach { grp ->
                val links = repository.getInviteLinksForChatSync(grp.id)
                if (links.isEmpty()) {
                    val generatedUrl = com.example.ui.group.generateTelegramStyleInviteUrl(grp.id)
                    repository.insertInviteLink(
                        com.example.ui.group.GroupInviteLinkEntity(
                            id = "primary_${grp.id}",
                            chatId = grp.id,
                            url = generatedUrl,
                            label = "Основная ссылка",
                            createdByUserId = "system",
                            createdByName = "Владелец",
                            isPrimary = true
                        )
                    )
                    com.example.ui.channel.ChannelCustomizationManager.updatePrimaryInviteLink(grp.id, generatedUrl)
                }
            }
        }
        // Cache Manager Service
        viewModelScope.launch {
            while(true) {
                delay(5000) // Check every 5 seconds
                val limitIndex = _maxCacheSizeIndex.value
                val limitMb = when(limitIndex) {
                    0 -> 5000f // 5GB
                    1 -> 16000f // 16GB
                    2 -> 32000f // 32GB
                    else -> Float.MAX_VALUE
                }
                
                // Simulate cleaning logic
                if (limitMb != Float.MAX_VALUE) {
                    println("Cache Service: Checking limit... Max allowed: $limitMb MB")
                }
            }
        }
    }


    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private suspend fun syncOutgoingMessages() {
        val remote = firestoreChatRepository ?: return
        val uid = activeFirebaseUid.value ?: return
        com.example.data.FirebaseMessageSyncManager.syncAllCachedMessages(repository, remote, uid)
        userPrefs.saveLastSyncTime(System.currentTimeMillis())
    }

    fun syncMessages() {
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                syncOutgoingMessages()
            } catch (e: Exception) {
                // Silent background sync
            }
            _isRefreshing.value = false
        }
    }

    fun sendFCMUpdateToVerifiedUsers(botId: String, title: String, message: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val messages = repository.getMessages(botId).firstOrNull() ?: emptyList()
            val accounts = repository.allAccounts.firstOrNull() ?: emptyList()
            
            // Находим всех верифицированных пользователей (с номером и username), которые сделали /start
            val verifiedUserIds = messages
                .filter { it.text == "/start" }
                .map { it.senderId }
                .distinct()
                .filter { senderId ->
                    val account = accounts.find { it.id == senderId }
                    account != null && account.phoneNumber.isNotBlank() && account.username.isNotBlank()
                }

            // В реальном приложении здесь должен быть запрос к вашему backend-серверу.
            // Backend, используя Firebase Admin SDK, отправит push-уведомления (FCM)
            // по токенам устройств, привязанным к этим verifiedUserIds.
            
            println("FCM TRIGGER: Отправка уведомления '$title' для ${verifiedUserIds.size} верифицированных пользователей бота $botId")
            
            // Симуляция отправки (в демо-целях можем просто вывести в лог или сохранить как локальное сообщение)
            verifiedUserIds.forEach { userId ->
                println("FCM: Sending to user $userId -> $message")
            }
        }
    }

    fun getBotActiveUsersCount(botId: String) = kotlinx.coroutines.flow.combine(
        repository.getMessages(botId),
        repository.allAccounts
    ) { messages, accounts ->
        // Считаем только реальные профили
        // Проверяем наличие номера телефона и username, чтобы избежать накрутки
        // фейковыми аккаунтами или другими ботами
        val realUsersCount = messages
            .filter { it.text == "/start" }
            .map { it.senderId }
            .distinct()
            .count { senderId ->
                val account = accounts.find { it.id == senderId }
                account != null && account.phoneNumber.isNotBlank() && account.username.isNotBlank()
            }
            
        realUsersCount
    }

    companion object {
        const val DEFAULT_CHAT_PAGE_SIZE = 30
        const val CHAT_PAGE_INCREMENT = 30
    }

    private val _chatPageSizes = MutableStateFlow<Map<String, Int>>(emptyMap())
    val chatPageSizes: StateFlow<Map<String, Int>> = _chatPageSizes.asStateFlow()

    private val _isLoadingMoreMessages = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val isLoadingMoreMessages: StateFlow<Map<String, Boolean>> = _isLoadingMoreMessages.asStateFlow()

    fun getPageSizeForChat(chatId: String): Int = _chatPageSizes.value[chatId] ?: DEFAULT_CHAT_PAGE_SIZE

    fun loadMoreMessages(chatId: String) {
        val currentSize = getPageSizeForChat(chatId)
        if (_isLoadingMoreMessages.value[chatId] == true) return
        
        viewModelScope.launch {
            _isLoadingMoreMessages.update { it + (chatId to true) }
            delay(150)
            _chatPageSizes.update { it + (chatId to currentSize + CHAT_PAGE_INCREMENT) }
            _isLoadingMoreMessages.update { it + (chatId to false) }
        }
    }

    fun resetChatPagination(chatId: String) {
        _chatPageSizes.update { it - chatId }
        _isLoadingMoreMessages.update { it - chatId }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getPagedMessages(chatId: String): Flow<List<Message>> {
        val limits = _chatPageSizes.map { it[chatId] ?: DEFAULT_CHAT_PAGE_SIZE }.distinctUntilChanged()
        if (chatId == "saved_messages") return combine(getMessages(chatId), limits) { rows, limit -> rows.takeLast(limit) }
        val local = limits.flatMapLatest { repository.getPagedMessages(chatId, it) }
        val direct = chatId.startsWith("direct_")
        if (!direct && !chatId.startsWith("group_")) return local
        return activeFirebaseUid.flatMapLatest { uid ->
            if (uid == null || (direct && resolveOtherUserId(chatId, uid) == null)) {
                return@flatMapLatest flowOf(emptyList())
            }
            val remote = firestoreChatRepository ?: return@flatMapLatest local
            combine(remote.observeMessagesRealtime(chatId), limits) { messages, limit ->
                messages.takeLast(limit)
            }
        }
    }

    fun getMessageCountForChat(chatId: String): Flow<Int> = if (chatId == "saved_messages")
        getMessages(chatId).map { it.size } else repository.getMessageCountForChat(chatId)

    fun getMessages(chatId: String): Flow<List<Message>> = if (chatId == "saved_messages")
        combine(activeFirebaseUid, repository.getMessages(chatId)) { uid, messages ->
            messages.filter { it.senderId == uid }
        } else repository.getMessages(chatId)

    suspend fun resolveBotGame(game: com.example.miniapp.MiniAppGameContext): com.example.ui.botapi.BotGameItem? {
        val bot = com.example.ui.botapi.BotRegistry.getBot(game.botId) as? com.example.ui.botapi.CustomBot
            ?: return null
        if (!bot.isInlineEnabled) return null
        return bot.games.firstOrNull { localGame ->
            localGame.shortName.equals(game.gameShortName, ignoreCase = true) &&
                com.example.ui.botapi.BotFatherProtocol.validateGameUrl(localGame.gameUrl) != null &&
                (game.gameUrl.isNullOrBlank() || localGame.gameUrl == game.gameUrl)
        }
    }

    fun setBotGameScore(game: com.example.miniapp.MiniAppGameContext, score: Int) {
        if (score < 0 || activeAccount.value?.id != game.userId) return
        viewModelScope.launch {
            val gameItem = resolveBotGame(game) ?: return@launch
            val scoreStore = runCatching {
                com.example.di.Injector.get().context.getSharedPreferences("bot_game_scores", Context.MODE_PRIVATE)
            }.getOrNull()
            val gameKey = "${game.botId.lowercase()}:${game.gameShortName.lowercase()}"
            val globalKey = "global:${game.userId.lowercase()}:$gameKey"
            val sourceChatId = game.chatId?.takeIf { it.isNotBlank() }
            val chatKey = sourceChatId
                ?.let { "chat:${it.lowercase()}:${game.userId.lowercase()}:$gameKey" }
            val oldGlobalScore = scoreStore?.getInt(globalKey, -1) ?: -1
            if (score > oldGlobalScore) {
                scoreStore?.edit()?.putInt(globalKey, score)?.apply()
            }
            if (chatKey != null && score > (scoreStore?.getInt(chatKey, -1) ?: -1)) {
                val account = activeAccount.value ?: return@launch
                val gameScore = com.example.data.BotGameScore(
                    botId = game.botId,
                    gameShortName = gameItem.shortName,
                    playerId = account.id,
                    playerName = account.username.takeIf { it.isNotBlank() }
                        ?.let { "@$it" } ?: account.displayName.ifBlank { account.id },
                    score = score
                )
                scoreStore?.edit()?.putInt(chatKey, score)?.apply()
                sendMessage(
                    chatId = sourceChatId,
                    senderId = account.id,
                    text = "${gameScore.playerName} — $score",
                    documentData = gameScore.toJson(),
                    replyToMessageId = game.messageId,
                    mediaType = com.example.data.BotGameScore.MEDIA_TYPE
                )
            }
        }
    }

    suspend fun readBotGameScore(game: com.example.miniapp.MiniAppGameContext): Int? {
        if (activeAccount.value?.id != game.userId) return null
        val gameKey = "${game.botId.lowercase()}:${game.gameShortName.lowercase()}"
        val globalKey = "global:${game.userId.lowercase()}:$gameKey"
        val accountKey = runCatching {
            com.example.di.Injector.get().context
                .getSharedPreferences("bot_game_scores", Context.MODE_PRIVATE)
                .getInt(globalKey, -1)
        }.getOrNull()?.takeIf { it >= 0 }
        if (accountKey != null) return accountKey

        val chatId = game.chatId?.takeIf { it.isNotBlank() } ?: return null
        return repository.getMessages(chatId).firstOrNull().orEmpty()
            .mapNotNull(com.example.data.BotGameScore::fromMessage)
            .filter { it.botId.equals(game.botId, ignoreCase = true) &&
                it.gameShortName.equals(game.gameShortName, ignoreCase = true) &&
                it.playerId == game.userId
            }
            .maxOfOrNull { it.score }
    }
    fun getGroupMembers(chatId: String) = repository.getGroupMembers(chatId)

    fun updateAdminStatus(chatId: String, userId: String, isAdmin: Boolean) {
        viewModelScope.launch {
            repository.updateAdminStatus(chatId, userId, isAdmin)
            syncPhotoEditors(chatId)
        }
    }

    fun blockUser(chatId: String) {
        viewModelScope.launch {
            repository.updateBlockedStatus(chatId, true)
        }
    }

    fun unblockUser(chatId: String) {
        viewModelScope.launch {
            repository.updateBlockedStatus(chatId, false)
        }
    }

    fun clearHistory(chatId: String) {
        viewModelScope.launch {
            repository.clearHistory(chatId)
        }
    }

    fun deleteChat(chatId: String) {
        viewModelScope.launch {
            repository.deleteChat(chatId)
        }
    }

    
    private val contactWriteLock = kotlinx.coroutines.sync.Mutex()

    private suspend fun importDeviceContacts(owner: String, list: List<Contact>): Int = contactWriteLock.withLock {
        val saved = com.example.data.contactsForAccount(repository.allContacts.firstOrNull().orEmpty(), owner)
            .mapNotNull { it.phoneNumber?.filter(Char::isDigit) }.toMutableSet()
        var count = 0
        for (contact in list) {
            val digits = contact.phoneNumber?.filter(Char::isDigit).orEmpty()
            if (contact.name.isNotBlank() && digits.isNotEmpty() && saved.add(digits)) {
                repository.insertContact(contact.copy(
                    id = com.example.data.localContactKey(owner, java.util.UUID.randomUUID().toString()),
                    isRegistered = false
                ))
                count++
            }
        }
        count
    }

    fun syncContacts(deviceContacts: List<Contact>) {
        val owner = activeFirebaseUid.value ?: return
        viewModelScope.launch(Dispatchers.IO) { importDeviceContacts(owner, deviceContacts) }
    }

    fun syncDeviceContactsFromPhone(context: Context, onComplete: ((Int) -> Unit)? = null) {
        val owner = activeFirebaseUid.value
        if (owner == null) {
            onComplete?.invoke(-1)
            return
        }
        viewModelScope.launch {
            val count = try {
                withContext(Dispatchers.IO) {
                    val list = com.example.utils.CountryPhoneHelper.fetchDeviceContacts(context).map {
                        Contact("", it.name, it.phoneNumber, isRegistered = false)
                    }
                    importDeviceContacts(owner, list)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                -1
            }
            if (owner == activeFirebaseUid.value) onComplete?.invoke(count)
        }
    }

    fun addContact(
        firstName: String,
        lastName: String = "",
        phoneNumber: String,
        notes: String = "",
        syncWithDevice: Boolean = false,
        context: Context? = null,
        onError: ((String) -> Unit)? = null,
        onComplete: ((Contact) -> Unit)? = null
    ) {
        val owner = activeFirebaseUid.value
        val fullName = listOf(firstName.trim(), lastName.trim()).filter(String::isNotEmpty).joinToString(" ")
        val cleanPhone = phoneNumber.filterNot { it in " ()-" }
        val error = when {
            owner == null -> "Войдите в аккаунт KuoteX"
            firstName.isBlank() || fullName.length > 128 -> "Укажите имя длиной до 128 символов"
            !Regex("[+][1-9][0-9]{6,14}").matches(cleanPhone) -> "Проверьте код страны и номер телефона"
            notes.length > 128 -> "Сократите заметку до 128 символов"
            else -> null
        }
        if (owner == null || error != null) {
            onError?.invoke(error ?: "Войдите в аккаунт KuoteX")
            return
        }
        viewModelScope.launch {
            val contact = Contact(com.example.data.localContactKey(owner, java.util.UUID.randomUUID().toString()),
                fullName, cleanPhone, isRegistered = false, note = notes.trim())
            val failure = try {
                withContext(Dispatchers.IO) {
                    contactWriteLock.withLock {
                        val existing = com.example.data.contactsForAccount(repository.allContacts.firstOrNull().orEmpty(), owner)
                        if (existing.any { it.phoneNumber?.filter(Char::isDigit) == cleanPhone.drop(1) }) {
                            return@withLock "Этот номер уже есть в контактах"
                        }
                        if (activeFirebaseUid.value != owner) return@withLock "Аккаунт изменился"
                        repository.insertContact(contact)
                        // Private KuoteX notes never leave the app, even with device sync enabled.
                        if (syncWithDevice && (context == null || !com.example.utils.CountryPhoneHelper.saveContactToDevice(
                                context, firstName, lastName, cleanPhone, ""))) {
                            return@withLock "Контакт сохранён в KuoteX. Не удалось записать его в телефон."
                        }
                        null
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                "Не удалось сохранить контакт"
            }
            if (failure == null) onComplete?.invoke(contact) else onError?.invoke(failure)
        }
    }

    suspend fun findUserOrContactByQr(rawCode: String): ScannedUserProfileResult? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val trimmed = rawCode.trim()
        if (trimmed.isBlank()) return@withContext null

        val target = when {
            trimmed.startsWith("tg://resolve?domain=") -> trimmed.substringAfter("domain=").substringBefore("&").removePrefix("@")
            trimmed.startsWith("https://t.me/") || trimmed.startsWith("http://t.me/") -> trimmed.substringAfter("t.me/").substringBefore("/").substringBefore("?").removePrefix("@")
            trimmed.startsWith("https://kuotex.me/") || trimmed.startsWith("http://kuotex.me/") -> trimmed.substringAfter("kuotex.me/").substringBefore("/").substringBefore("?").removePrefix("@")
            trimmed.startsWith("kuotex://user/") -> trimmed.substringAfter("user/").substringBefore("/").substringBefore("?").removePrefix("@")
            trimmed.startsWith("tel:") -> trimmed.removePrefix("tel:").trim()
            trimmed.startsWith("@") -> trimmed.removePrefix("@").trim()
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> return@withContext null
            else -> trimmed.trim()
        }

        if (target.isBlank() || target.contains("/") || target.contains(":") || target.contains("?")) {
            return@withContext null
        }

        val cleanDigits = target.filter { it.isDigit() }
        val myId = activeAccount.value?.id
        val myUsername = activeAccount.value?.username?.removePrefix("@")

        if (myUsername != null && target.equals(myUsername, ignoreCase = true)) {
            val myAcc = activeAccount.value!!
            return@withContext ScannedUserProfileResult(
                id = myAcc.id,
                username = myAcc.username.removePrefix("@"),
                displayName = myAcc.displayName,
                avatarUrl = myAcc.profilePicUrl,
                bio = myAcc.bio,
                phoneNumber = myAcc.phoneNumber.takeIf { it.isNotBlank() },
                isBot = false,
                isContact = false,
                isSelf = true
            )
        }

        // A public handle must resolve exactly. A display name or phone suffix is not an identity.
        val account = when {
            trimmed.startsWith("kuotex://user/") -> FirestoreUserDirectory.findByUid(target)
            target.matches(Regex("[a-zA-Z0-9_.+-]{1,63}")) && !target.all(Char::isDigit) ->
                FirestoreUserDirectory.search("@$target")
                    .firstOrNull { it.status != com.example.data.DirectoryStatus.LOADING }
                    ?.users?.firstOrNull { it.username.removePrefix("@").equals(target, ignoreCase = true) }
            else -> null
        }
        if (account != null) {
            val saved = contacts.value.firstOrNull { it.isRegistered && it.id == account.id }
            return@withContext ScannedUserProfileResult(
                id = account.id, username = account.username.removePrefix("@"),
                displayName = saved?.name ?: account.displayName, avatarUrl = account.profilePicUrl,
                isContact = saved != null, isSelf = account.id == myId
            )
        }
        if (trimmed.startsWith("tel:") && cleanDigits.length >= 7) {
            contacts.value.firstOrNull { it.phoneNumber?.filter(Char::isDigit) == cleanDigits }?.let {
                return@withContext ScannedUserProfileResult(
                    id = it.id, username = "", displayName = it.name, phoneNumber = it.phoneNumber, isContact = true
                )
            }
        }

        // 3. Search bots
        val bot = com.example.ui.botapi.BotRegistry.getAllBots().firstOrNull { b ->
            b.id.equals(target, ignoreCase = true) ||
            b.name.equals(target, ignoreCase = true)
        }
        if (bot != null) {
            return@withContext ScannedUserProfileResult(
                id = bot.id,
                username = bot.id,
                displayName = bot.name,
                avatarUrl = null,
                bio = bot.description,
                phoneNumber = null,
                isBot = true,
                isContact = false
            )
        }

        return@withContext null
    }

    fun savePeerContact(peerId: String, name: String, note: String, onResult: (Boolean, String) -> Unit) {
        changePeerContact(peerId, name, true, note, onResult)
    }

    fun setPeerContact(peerId: String, name: String, added: Boolean, onResult: (String) -> Unit) {
        val note = contacts.value.firstOrNull { it.id == peerId && it.isRegistered }?.note.orEmpty()
        changePeerContact(peerId, name, added, note) { _, message -> onResult(message) }
    }

    private fun changePeerContact(
        peerId: String, name: String, added: Boolean, note: String, onResult: (Boolean, String) -> Unit
    ) {
        val owner = activeFirebaseUid.value
        if (owner == null || peerId.isBlank() || peerId == owner || peerId == "saved_messages" || '/' in peerId) {
            onResult(false, "Не удалось определить аккаунт")
            return
        }
        val editing = contacts.value.any { it.id == peerId && it.isRegistered }
        viewModelScope.launch {
            try {
                repository.setPeerContact(owner, peerId, name, added, note)
                if (!added) {
                    val context = com.example.di.Injector.get().context.applicationContext
                    if (!com.example.ui.contacts.deleteContactPhoto(context, owner, peerId)) {
                        onResult(false, "Контакт удалён. Не удалось удалить локальное фото.")
                        return@launch
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                onResult(false, "Не удалось изменить контакты")
                return@launch
            }
            if (activeFirebaseUid.value == owner) onResult(true, when {
                !added -> "Контакт удалён"
                editing -> "Контакт изменён"
                else -> "${name.trim()} теперь в списке ваших контактов"
            })
        }
    }

    fun dismissActionMenu(chatId: String) {
        viewModelScope.launch {
            repository.updateActionMenuDismissed(chatId, true)
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val typingChats: StateFlow<Set<String>> = combine(activeChatId, activeFirebaseUid) { id, uid ->
        id to uid
    }.flatMapLatest { (id, uid) ->
        val peer = if (id != null && uid != null) resolveOtherUserId(id, uid) else null
        if (id == null || peer == null) flowOf(emptySet())
        else firestoreChatRepository?.observeTypingStatus(id, peer)?.map { typing ->
            if (typing) setOf(id) else emptySet()
        } ?: flowOf(emptySet())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, replayExpirationMillis = 0), emptySet())

    fun setTyping(chatId: String, typing: Boolean) {
        val uid = activeFirebaseUid.value ?: return
        if (resolveOtherUserId(chatId, uid) == null) return
        viewModelScope.launch {
            firestoreChatRepository?.setTypingStatus(chatId, uid, typing)
        }
    }

    fun exportMessageHistory(chatId: String) {
        viewModelScope.launch {
            val messages = repository.getMessages(chatId).firstOrNull() ?: emptyList()
            val text = messages.joinToString("\n") { msg ->
                "[${java.util.Date(msg.timestamp)}] ${msg.senderId}: ${msg.text}"
            }
            println("Exported history for $chatId: \n$text")
        }
    }
    fun updateProfile(
        id: String, 
        username: String, 
        displayName: String, 
        bio: String, 
        customStatus: String? = null, 
        dateOfBirth: String? = null, 
        socialMedia: String? = null
    ) {
        val current = activeAccount.value
        val finalStatus = customStatus ?: current?.customStatus ?: ""
        val finalDob = dateOfBirth ?: current?.dateOfBirth ?: ""
        val finalSocial = socialMedia ?: current?.socialMedia ?: ""
        viewModelScope.launch {
            repository.updateProfileFields(id, username, displayName, bio, finalStatus, finalDob, finalSocial)
        }
    }
    
    fun addGroupMember(chatId: String, userId: String, userName: String, isAdmin: Boolean, role: String = if (isAdmin) "admin" else "subscriber") {
        viewModelScope.launch {
            val bot = com.example.ui.botapi.BotRegistry.getBot(userId) as? com.example.ui.botapi.CustomBot
            val targetChat = repository.getChatById(chatId)
            val newMember = repository.getGroupMemberSync(chatId, userId) == null
            if (bot != null && targetChat?.isGroup == true && !targetChat.isChannel && !bot.allowGroups) {
                _moderationAlertMessage.value = "Бот @${bot.id} запретил добавление в группы (настройка Allow Groups выключена)."
                return@launch
            }
            val baseMember = com.example.ui.GroupMember(
                chatId = chatId,
                userId = userId,
                userName = userName,
                isAdmin = isAdmin,
                role = role,
                joinedAt = System.currentTimeMillis(),
                canPostMessages = isAdmin,
                canEditMessages = isAdmin
            )
            val resolvedMember = when {
                bot != null && targetChat?.isChannel == true -> bot.applyChannelPermissionsToMember(baseMember)
                bot != null -> bot.applyGroupPermissionsToMember(baseMember)
                else -> baseMember
            }
            repository.insertGroupMember(resolvedMember)
            if (newMember && targetChat != null && com.example.ui.botapi.BotRegistry.getBot(userId) != null) {
                BotService.handleJoinGroup(userId, targetChat, repository, activeAccount.value)
            } else if (newMember && !isAdmin && role == "subscriber") {
                com.example.ui.channel.ChannelCustomizationManager.consumeGreetingMessagesForNewMember(chatId, userId)
            }
        }
    }

    fun subscribeToChannel(chatId: String) {
        val account = activeAccount.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = repository.getGroupMemberSync(chatId, account.id)
            if (existing == null) {
                repository.insertGroupMember(
                    com.example.ui.GroupMember(
                        chatId = chatId,
                        userId = account.id,
                        userName = account.displayName.ifBlank { account.username },
                        isAdmin = false,
                        role = "subscriber",
                        joinedAt = System.currentTimeMillis(),
                        canPostMessages = false,
                        canEditMessages = false
                    )
                )
            }
            com.example.ui.channel.ChannelCustomizationManager.consumeGreetingMessagesForNewMember(chatId, account.id)
        }
    }

    fun promoteOrUpdateChannelAdmin(
        chatId: String,
        userId: String,
        userName: String,
        customTitle: String = "",
        canPost: Boolean,
        canEdit: Boolean,
        canDelete: Boolean,
        canManageStreams: Boolean,
        canAddAdmins: Boolean,
        canChangeChannelInfo: Boolean = false,
        canPostStories: Boolean = false,
        canEditStories: Boolean = false,
        canDeleteStories: Boolean = false,
        canAccessDirectMessages: Boolean = false,
        canManageGreetings: Boolean = false,
        canManageInvites: Boolean = false,
        canBanUsers: Boolean = false,
        promotedByName: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = repository.getGroupMemberSync(chatId, userId)
            val newRole = if (existing?.role == "creator") "creator" else "admin"
            val updated = (existing ?: GroupMember(chatId = chatId, userId = userId, userName = userName)).copy(
                userName = userName,
                isAdmin = true,
                role = newRole,
                promotedBy = existing?.promotedBy ?: promotedByName,
                customTitle = customTitle,
                canPostMessages = canPost,
                canEditMessages = canEdit,
                canDeleteMessages = canDelete,
                canManageStreams = canManageStreams,
                canAddAdmins = canAddAdmins,
                canChangeChannelInfo = canChangeChannelInfo,
                canPostStories = canPostStories,
                canEditStories = canEditStories,
                canDeleteStories = canDeleteStories,
                canAccessDirectMessages = canAccessDirectMessages,
                canManageGreetings = canManageGreetings,
                canManageInvites = canManageInvites,
                canBanUsers = canBanUsers
            )
            repository.insertGroupMember(updated)
            syncPhotoEditors(chatId)
        }
    }

    fun transferChannelOwnership(
        chatId: String,
        currentOwnerId: String,
        newOwnerId: String,
        newOwnerName: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val currentOwner = repository.getGroupMemberSync(chatId, currentOwnerId)
            val newOwner = repository.getGroupMemberSync(chatId, newOwnerId)
                ?: GroupMember(chatId = chatId, userId = newOwnerId, userName = newOwnerName)
            if (currentOwner?.role != "creator" || activeAccount.value?.id != currentOwnerId) return@launch
            if (currentOwner.userId != newOwnerId) {
                repository.insertGroupMember(
                    currentOwner.copy(
                        isAdmin = true,
                        role = "admin",
                        promotedBy = newOwnerName
                    )
                )
            }
            repository.insertGroupMember(
                newOwner.copy(
                    userName = newOwnerName,
                    isAdmin = true,
                    role = "creator",
                    promotedBy = null,
                    canPostMessages = true,
                    canEditMessages = true,
                    canDeleteMessages = true,
                    canManageStreams = true,
                    canAddAdmins = true,
                    canChangeChannelInfo = true,
                    canPostStories = true,
                    canEditStories = true,
                    canDeleteStories = true,
                    canAccessDirectMessages = true,
                    canManageGreetings = true,
                    canManageInvites = true,
                    canBanUsers = true
                )
            )
            val members = repository.getGroupMembers(chatId).firstOrNull().orEmpty()
            try {
                ProfilePhotos.setEditors(chatId, currentOwnerId, members)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("ProfilePhotos", "Photo ownership transfer failed: ${e.javaClass.simpleName}")
            }
        }
    }

    fun demoteChannelAdmin(chatId: String, userId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = repository.getGroupMemberSync(chatId, userId) ?: return@launch
            if (existing.role == "creator") return@launch
            repository.insertGroupMember(
                existing.copy(
                    isAdmin = false,
                    role = "subscriber",
                    customTitle = "",
                    promotedBy = null,
                    canPostMessages = false,
                    canEditMessages = false,
                    canDeleteMessages = false,
                    canManageStreams = false,
                    canAddAdmins = false,
                    canChangeChannelInfo = false,
                    canPostStories = false,
                    canEditStories = false,
                    canDeleteStories = false,
                    canAccessDirectMessages = false,
                    canManageGreetings = false,
                    canManageInvites = false,
                    canBanUsers = false
                )
            )
            syncPhotoEditors(chatId)
        }
    }

    fun updateBotPermissions(chatId: String, userId: String, canRead: Boolean, canSend: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val member = repository.getGroupMemberSync(chatId, userId)
            if (member != null) {
                repository.insertGroupMember(member.copy(canReadMessages = canRead, canSendMessages = canSend))
            }
        }
    }

    fun removeGroupMember(chatId: String, userId: String) {
        viewModelScope.launch {
            val member = repository.getGroupMemberSync(chatId, userId)
            repository.removeMember(chatId, userId)
            syncPhotoEditors(chatId)
            if (member != null) {
                repository.getChatById(chatId)?.let { chat ->
                    BotService.handleLeaveGroup(userId, chat, repository, member, activeAccount.value)
                }
            }
        }
    }

    fun getCreatorOwnedGroupIds(userId: String): Flow<List<String>> {
        if (userId.isBlank()) return kotlinx.coroutines.flow.flowOf(emptyList())
        return repository.getCreatorChatIds(userId)
    }

    fun linkDiscussionGroupWithVerification(
        channelId: String,
        groupId: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val active = activeAccount.value ?: repository.activeAccountFlow.firstOrNull()
            val channelChat = repository.getChatById(channelId)
            val channelMembers = repository.getGroupMembers(channelId).firstOrNull().orEmpty()
            val targetGroupChat = repository.getChatById(groupId)
            val targetGroupMembers = repository.getGroupMembers(groupId).firstOrNull().orEmpty()

            val validation = com.example.ui.channel.validateDiscussionGroupLink(
                channelChat = channelChat,
                channelMembers = channelMembers,
                targetGroupChat = targetGroupChat,
                targetGroupMembers = targetGroupMembers,
                activeAccount = active
            )

            if (!validation.allowed || targetGroupChat == null) {
                val errorMsg = validation.errorMessage ?: "Не удалось привязать группу"
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(false, errorMsg)
                }
                return@launch
            }

            val previousGroupId = channelChat?.linkedDiscussionGroupId
                ?: com.example.ui.channel.ChannelCustomizationManager.getCustomization(channelId).discussionChatId
            if (!previousGroupId.isNullOrBlank() && previousGroupId != targetGroupChat.id) {
                repository.updateLinkedChannelId(previousGroupId, null)
            }
            repository.updateLinkedDiscussionGroup(channelId, targetGroupChat.id)
            repository.updateLinkedChannelId(targetGroupChat.id, channelId)
            com.example.ui.channel.ChannelCustomizationManager.linkDiscussionChat(
                chatId = channelId,
                discussionChatId = targetGroupChat.id,
                discussionTitle = targetGroupChat.title
            )
            val customAfterLink = com.example.ui.channel.ChannelCustomizationManager.getCustomization(channelId)
            if (channelChat != null) {
                viewModelScope.launch(Dispatchers.IO) {
                    com.example.ui.channel.ChannelDiscussionFirestoreSync.syncChannelDiscussionLink(
                        channelChat = channelChat,
                        groupChat = targetGroupChat,
                        discussionTitle = targetGroupChat.title,
                        onlyMembersCanSend = customAfterLink.discussionOnlyMembersCanSend,
                        joinRequestsRequired = customAfterLink.discussionJoinRequestsRequired
                    )
                }
            }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onResult(true, "Привязана группа «${targetGroupChat.title}»")
            }
        }
    }

    fun createAndLinkDiscussionGroup(
        channelId: String,
        groupName: String,
        isPrivate: Boolean = true,
        photo: String = "",
        onResult: (Boolean, Chat?, String) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val active = activeAccount.value ?: repository.activeAccountFlow.firstOrNull()
            val channelChat = repository.getChatById(channelId)
            val channelMembers = repository.getGroupMembers(channelId).firstOrNull().orEmpty()
            val channelMember = com.example.ui.channel.findCurrentChannelMember(channelMembers, active)
            val canManageChannel = channelChat != null && channelChat.isChannel && channelMember != null && (
                channelMember.role == "creator" ||
                    com.example.ui.channel.hasFullChannelAdminRights(channelMember) ||
                    channelMember.canChangeChannelInfo
                )
            if (active == null || !canManageChannel) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(false, null, "Нет прав администратора канала для создания группы обсуждения")
                }
                return@launch
            }

            val trimmedName = groupName.trim().ifBlank { "${channelChat?.title ?: "Канал"} CHAT" }
            val newGroupId = java.util.UUID.randomUUID().toString()
            val newGroupChat = Chat(
                id = newGroupId,
                title = trimmedName,
                isGroup = true,
                isSecret = false,
                isChannel = false,
                lastMessage = "",
                linkedChannelId = channelId
            )
            repository.insertChat(newGroupChat)

            val ownerName = active.displayName.ifBlank { active.username.ifBlank { "Вы" } }
            repository.insertGroupMember(
                GroupMember(
                    chatId = newGroupId,
                    userId = active.id,
                    userName = ownerName,
                    isAdmin = true,
                    role = "creator",
                    joinedAt = System.currentTimeMillis(),
                    canPostMessages = true,
                    canEditMessages = true,
                    canDeleteMessages = true,
                    canManageStreams = true,
                    canAddAdmins = true,
                    canChangeChannelInfo = true,
                    canPostStories = true,
                    canEditStories = true,
                    canDeleteStories = true,
                    canAccessDirectMessages = true,
                    canManageGreetings = true,
                    canManageInvites = true,
                    canBanUsers = true
                )
            )
            val finalLink = com.example.ui.group.generateTelegramStyleInviteUrl(newGroupId)
            com.example.ui.channel.ChannelCustomizationManager.initializeCreatedChannel(
                chatId = newGroupId,
                description = "",
                isPublic = !isPrivate,
                inviteLink = finalLink,
                avatarUrl = null
            )
            initializeChatPhoto(newGroupId, active.id, photo)
            repository.insertInviteLink(
                com.example.ui.group.GroupInviteLinkEntity(
                    id = java.util.UUID.randomUUID().toString(),
                    chatId = newGroupId,
                    url = finalLink,
                    label = "Основная ссылка",
                    createdByUserId = active.id,
                    createdByName = ownerName,
                    isPrimary = true
                )
            )
            val previousGroupId = channelChat?.linkedDiscussionGroupId
                ?: com.example.ui.channel.ChannelCustomizationManager.getCustomization(channelId).discussionChatId
            if (!previousGroupId.isNullOrBlank() && previousGroupId != newGroupId) {
                repository.updateLinkedChannelId(previousGroupId, null)
            }
            repository.updateLinkedDiscussionGroup(channelId, newGroupId)
            repository.updateLinkedChannelId(newGroupId, channelId)
            com.example.ui.channel.ChannelCustomizationManager.linkDiscussionChat(
                chatId = channelId,
                discussionChatId = newGroupId,
                discussionTitle = trimmedName
            )
            val customAfterLink = com.example.ui.channel.ChannelCustomizationManager.getCustomization(channelId)
            if (channelChat != null) {
                viewModelScope.launch(Dispatchers.IO) {
                    com.example.ui.channel.ChannelDiscussionFirestoreSync.syncChannelDiscussionLink(
                        channelChat = channelChat,
                        groupChat = newGroupChat,
                        discussionTitle = trimmedName,
                        onlyMembersCanSend = customAfterLink.discussionOnlyMembersCanSend,
                        joinRequestsRequired = customAfterLink.discussionJoinRequestsRequired
                    )
                }
            }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onResult(true, newGroupChat, "Группа «$trimmedName» создана и привязана")
            }
        }
    }

    fun unlinkDiscussionGroup(channelId: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val channelChat = repository.getChatById(channelId)
            val previousGroupId = channelChat?.linkedDiscussionGroupId
                ?: com.example.ui.channel.ChannelCustomizationManager.getCustomization(channelId).discussionChatId
            repository.updateLinkedDiscussionGroup(channelId, null)
            if (!previousGroupId.isNullOrBlank()) {
                repository.updateLinkedChannelId(previousGroupId, null)
            }
            com.example.ui.channel.ChannelCustomizationManager.unlinkDiscussionChat(channelId)
            com.example.ui.channel.ChannelDiscussionFirestoreSync.unlinkChannelDiscussionLink(
                channelId = channelId,
                previousGroupId = previousGroupId
            )
            if (onDone != null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) { onDone() }
            }
        }
    }

    fun updateChannelDiscussionSettings(
        channelId: String,
        onlyMembersCanSend: Boolean,
        joinRequestsRequired: Boolean
    ) {
        com.example.ui.channel.ChannelCustomizationManager.updateDiscussionSettings(
            chatId = channelId,
            onlyMembersCanSend = onlyMembersCanSend,
            joinRequestsRequired = joinRequestsRequired
        )
        viewModelScope.launch(Dispatchers.IO) {
            val channelChat = repository.getChatById(channelId) ?: return@launch
            val groupId = channelChat.linkedDiscussionGroupId
                ?: com.example.ui.channel.ChannelCustomizationManager.getCustomization(channelId).discussionChatId
            val groupChat = groupId?.let { repository.getChatById(it) }
            val title = groupChat?.title
                ?: com.example.ui.channel.ChannelCustomizationManager.getCustomization(channelId).discussionChatTitle
            if (groupChat != null) {
                com.example.ui.channel.ChannelDiscussionFirestoreSync.syncChannelDiscussionLink(
                    channelChat = channelChat,
                    groupChat = groupChat,
                    discussionTitle = title,
                    onlyMembersCanSend = onlyMembersCanSend,
                    joinRequestsRequired = joinRequestsRequired
                )
            }
        }
    }

    fun updateChatTitle(chatId: String, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateChatTitle(chatId, newTitle.trim())
        }
    }

    fun handleInlineButtonClick(chatId: String, buttonText: String, messageId: String) {
        viewModelScope.launch {
            val clickedMsg = repository.getDecryptedMessageById(messageId)
            val msgBotId = clickedMsg?.senderIdentityId?.takeIf { it.startsWith("bot_") }?.removePrefix("bot_")
                ?: clickedMsg?.senderId?.takeIf { it.startsWith("bot_") }?.removePrefix("bot_")
            val resolvedBotId = msgBotId ?: chatId
            val bot = com.example.ui.botapi.BotRegistry.getBot(resolvedBotId)
                ?: com.example.ui.botapi.BotRegistry.getCustomBots().find { it.id.equals(resolvedBotId, ignoreCase = true) }
                ?: com.example.ui.botapi.BotRegistry.getBot(chatId)
            val resolvedChat = repository.getChatById(chatId)
                ?: Chat(id = chatId, title = bot?.name ?: chatId, isBot = bot != null && chatId == bot.id, lastMessage = "")
            val account = activeAccount.value
            if (bot is com.example.ui.botapi.CustomBot &&
                !bot.canUserInteract(account?.id.orEmpty(), account?.username)
            ) {
                _moderationAlertMessage.value = "Доступ к боту @${bot.id} ограничен владельцем."
                return@launch
            }
            if (bot is com.example.ui.botapi.CustomBot) {
                BotService.handleCallbackQuery(
                    bot = bot,
                    callbackData = buttonText,
                    messageId = messageId,
                    chat = resolvedChat,
                    repository = repository,
                    senderId = account?.id.orEmpty(),
                    senderUsername = account?.username,
                    senderName = account?.displayName.orEmpty()
                )
            } else if (bot != null) {
                bot.onCallbackQuery(buttonText, messageId, resolvedChat, repository)
            } else if (chatId == "botfather") {
                val bf = com.example.ui.botapi.BotRegistry.getBot("botfather") as? com.example.ui.botapi.BotFather
                bf?.onCallbackQuery(buttonText, messageId, resolvedChat, repository)
            }
        }
    }

    fun sendInlineBotResult(
        chatId: String,
        senderId: String,
        bot: com.example.ui.botapi.CustomBot,
        resultTitle: String,
        resultBody: String,
        query: String,
        isMiniApp: Boolean = false,
        replyToMessageId: String? = null,
        replyToMessageText: String? = null,
        replyAuthorName: String? = null,
        resultId: String = "inline_result"
    ) {
        viewModelScope.launch {
            val account = activeAccount.value
            if (!bot.canUserInteract(senderId, account?.username)) {
                _moderationAlertMessage.value = "Доступ к боту @${bot.id} ограничен владельцем."
                return@launch
            }
            val appUrl = if (isMiniApp) bot.primaryMiniAppForProfile() ?: bot.miniAppMenuButtonForChat()?.url else null
            val commandRows = if (appUrl != null) {
                listOf(
                    listOf(
                        com.example.botapi.InlineKeyboardButton(
                            text = bot.miniAppTitle?.takeIf { it.isNotBlank() } ?: "Открыть Mini App",
                            url = appUrl,
                            webApp = com.example.botapi.WebAppInfo(appUrl)
                        )
                    )
                )
            } else {
                emptyList()
            }
            val buttonsJson = bot.buildMergedReplyMarkupJson(commandRows, isCommandReply = true)
            val sanitizedBody = MessageSanitizer.sanitize(resultBody)
            val msg = Message(
                id = java.util.UUID.randomUUID().toString(),
                chatId = chatId,
                senderId = senderId.ifBlank { account?.id ?: "you" },
                text = sanitizedBody,
                buttonsData = buttonsJson,
                timestamp = System.currentTimeMillis(),
                replyToMessageId = replyToMessageId,
                replyToMessageText = replyToMessageText,
                replyAuthorName = replyAuthorName,
                senderIdentityId = "bot_${bot.id}",
                senderIdentityType = "INLINE_BOT",
                senderDisplayName = account?.displayName?.takeIf { it.isNotBlank() } ?: "Вы",
                senderCustomTag = "via @${bot.getPrimaryUsername()}"
            )
            repository.insertMessageAndUpdateChat(msg, sanitizedBody, "via @${bot.getPrimaryUsername()}")
            account?.id?.let { repository.updateDraft(draftPrefix(it) + chatId, null) }
            BotService.reportInlineResultChosen(
                bot = bot,
                resultId = resultId,
                query = query,
                senderId = senderId.ifBlank { account?.id ?: "you" },
                senderUsername = account?.username,
                senderName = account?.displayName.orEmpty()
            )
        }
    }

    val photoUploadState: StateFlow<com.example.data.UploadProgressState> = com.example.data.FirebaseStorageManager.currentUploadState

    fun uploadAndSendPhoto(
        context: android.content.Context,
        chatId: String,
        senderId: String,
        imageUri: android.net.Uri,
        fileName: String = "photo_${System.currentTimeMillis()}.jpg",
        caption: String = "",
        preset: com.example.utils.ImageCompressionPreset = com.example.utils.ImageCompressionPreset.BALANCED_AUTO,
        expiresIn: Long? = null,
        replyToMessageId: String? = null,
        replyToMessageText: String? = null,
        sendAsIdentity: com.example.ui.group.SendAsIdentity? = null,
        replyAuthorName: String? = null,
        replySourceChatId: String? = null,
        replySourceChatTitle: String? = null,
        replyIsFragmentQuote: Boolean = false,
        hideWithSpoiler: Boolean = false,
        groupId: String? = null
    ) {
        viewModelScope.launch {
            try {
                // Compress image and upload to Railway before sending message
                val uploadResult = com.example.data.FirebaseStorageManager.compressAndUploadPhoto(
                    context = context,
                    chatId = chatId,
                    imageUri = imageUri,
                    fileName = fileName,
                    preset = preset
                )

                check(uploadResult.isUploadedToCloud || chatId == "saved_messages")
                val docJson = org.json.JSONObject(uploadResult.toDocumentJson()).apply {
                    if (hideWithSpoiler) put("isSpoiler", true)
                    if (!groupId.isNullOrBlank()) put("groupId", groupId)
                    if (uploadResult.compressionResult.presetUsed == com.example.utils.ImageCompressionPreset.ORIGINAL) {
                        put("isCompressed", false)
                    }
                }.toString()

                // Dispatch message with compressed photo document metadata
                sendMessage(
                    chatId = chatId,
                    senderId = senderId,
                    text = caption,
                    audioPath = null,
                    expiresIn = expiresIn,
                    documentData = docJson,
                    replyToMessageId = replyToMessageId,
                    replyToMessageText = replyToMessageText,
                    mediaPath = uploadResult.downloadUrl,
                    mediaType = "image",
                    sendAsIdentity = sendAsIdentity,
                    replyAuthorName = replyAuthorName,
                    replySourceChatId = replySourceChatId,
                    replySourceChatTitle = replySourceChatTitle,
                    replyIsFragmentQuote = replyIsFragmentQuote
                )

            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("AppViewModel", "Attachment not sent", e)
                _moderationAlertMessage.value = (e as? com.example.data.PhotoFailure)?.notice ?: "Не удалось загрузить вложение. Проверьте соединение и повторите отправку."
            } finally {
                com.example.data.FirebaseStorageManager.resetState()
            }
        }
    }

    fun uploadAndSendVideo(
        context: android.content.Context,
        chatId: String,
        senderId: String,
        videoUri: android.net.Uri,
        fileName: String = "video_${System.currentTimeMillis()}.mp4",
        caption: String = "",
        sizeBytes: Long = 0L,
        mimeType: String = "video/mp4",
        isHd: Boolean = false,
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L,
        videoMuted: Boolean = false,
        videoQualityLevel: Float = 1f,
        expiresIn: Long? = null,
        replyToMessageId: String? = null,
        replyToMessageText: String? = null,
        sendAsIdentity: com.example.ui.group.SendAsIdentity? = null,
        replyAuthorName: String? = null,
        replySourceChatId: String? = null,
        replySourceChatTitle: String? = null,
        replyIsFragmentQuote: Boolean = false,
        hideWithSpoiler: Boolean = false,
        groupId: String? = null,
        roundVideo: Boolean = false
    ) {
        val recordedNote = videoUri.path?.takeIf { roundVideo && videoUri.scheme == "file" }
            ?.let { java.io.File(it) }
            ?.takeIf { it.parentFile == context.cacheDir && it.name.startsWith("kx_video_note_") }
        viewModelScope.launch {
            try {
                val uploadResult = com.example.media.ChatVideoTransferManager.prepareAndUploadVideo(
                    context = context,
                    chatId = chatId,
                    sourceUri = if (recordedNote != null && chatId == "saved_messages") {
                        val localFile = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val dir = java.io.File(context.filesDir, "sent_videos").apply { mkdirs() }
                            recordedNote.copyTo(java.io.File(dir, recordedNote.name))
                        }
                        android.net.Uri.fromFile(localFile)
                    } else videoUri,
                    fileName = fileName,
                    knownSizeBytes = sizeBytes,
                    knownMimeType = mimeType,
                    trimStartMs = trimStartMs,
                    trimEndMs = trimEndMs
                )
                check(uploadResult.isUploadedToCloud || chatId == "saved_messages")
                val docJson = uploadResult.toDocumentJson(
                    isHd = isHd,
                    trimStartMs = trimStartMs,
                    trimEndMs = trimEndMs,
                    videoMuted = videoMuted,
                    videoQualityLevel = videoQualityLevel,
                    isSpoiler = hideWithSpoiler,
                    groupId = groupId
                ).let { if (roundVideo) org.json.JSONObject(it).put("type", "video_note").put("isRound", true).toString() else it }
                sendMessage(
                    chatId = chatId,
                    senderId = senderId,
                    text = caption,
                    audioPath = null,
                    expiresIn = expiresIn,
                    documentData = docJson,
                    replyToMessageId = replyToMessageId,
                    replyToMessageText = replyToMessageText,
                    mediaPath = uploadResult.downloadUrl,
                    mediaType = if (roundVideo) "video_note" else "video",
                    sendAsIdentity = sendAsIdentity,
                    replyAuthorName = replyAuthorName,
                    replySourceChatId = replySourceChatId,
                    replySourceChatTitle = replySourceChatTitle,
                    replyIsFragmentQuote = replyIsFragmentQuote
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("AppViewModel", "Attachment not sent", e)
                _moderationAlertMessage.value = (e as? com.example.data.PhotoFailure)?.notice
                    ?: if (e is SecurityException || e is java.io.FileNotFoundException) "Нет доступа к файлу. Выберите его заново."
                    else "Не удалось загрузить вложение. Проверьте соединение и повторите отправку."
            } finally {
                com.example.data.FirebaseStorageManager.resetState()
                recordedNote?.delete()
            }
        }
    }

    fun uploadAndSendFile(
        context: android.content.Context,
        chatId: String,
        senderId: String,
        fileUri: android.net.Uri,
        fileName: String,
        caption: String = "",
        sizeBytes: Long = 0L,
        mimeType: String = "",
        expiresIn: Long? = null,
        replyToMessageId: String? = null,
        replyToMessageText: String? = null,
        sendAsIdentity: com.example.ui.group.SendAsIdentity? = null,
        replyAuthorName: String? = null,
        replySourceChatId: String? = null,
        replySourceChatTitle: String? = null,
        replyIsFragmentQuote: Boolean = false,
        hideWithSpoiler: Boolean = false,
        groupId: String? = null
    ) {
        viewModelScope.launch {
            try {
                val maxBytes = VipLimits.files.value(vipActive(senderId)) * 1024L * 1024 * 1024
                val uploadResult = com.example.media.ChatFileTransferManager.prepareAndUploadFile(
                    maxBytes = maxBytes,
                    context = context,
                    chatId = chatId,
                    sourceUri = fileUri,
                    fileName = fileName,
                    knownSizeBytes = sizeBytes,
                    knownMimeType = mimeType
                )
                check(uploadResult.isUploadedToCloud || chatId == "saved_messages")
                val docJson = org.json.JSONObject(uploadResult.toDocumentJson(isSpoiler = hideWithSpoiler)).apply {
                    if (!groupId.isNullOrBlank()) put("groupId", groupId)
                }.toString()

                sendMessage(
                    chatId = chatId,
                    senderId = senderId,
                    text = caption,
                    audioPath = null,
                    expiresIn = expiresIn,
                    documentData = docJson,
                    replyToMessageId = replyToMessageId,
                    replyToMessageText = replyToMessageText,
                    mediaPath = uploadResult.downloadUrl,
                    mediaType = "file",
                    sendAsIdentity = sendAsIdentity,
                    replyAuthorName = replyAuthorName,
                    replySourceChatId = replySourceChatId,
                    replySourceChatTitle = replySourceChatTitle,
                    replyIsFragmentQuote = replyIsFragmentQuote
                )
            } catch (e: com.example.media.FileLimitExceeded) {
                _moderationAlertMessage.value = e.message
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("AppViewModel", "Attachment not sent", e)
                _moderationAlertMessage.value = (e as? com.example.data.PhotoFailure)?.notice
                    ?: if (e is SecurityException || e is java.io.FileNotFoundException) "Нет доступа к файлу. Выберите его заново."
                    else "Не удалось загрузить вложение. Проверьте соединение и повторите отправку."
            } finally {
                com.example.data.FirebaseStorageManager.resetState()
            }
        }
    }

    fun uploadAndSendAudio(
        context: android.content.Context,
        chatId: String,
        senderId: String,
        audioUri: android.net.Uri,
        trackId: String = java.util.UUID.randomUUID().toString(),
        title: String = "",
        artist: String = "",
        durationSec: Int = 0,
        fileName: String = "",
        mimeType: String = "audio/mpeg",
        isSoundEffect: Boolean = false,
        viaInlineSounds: Boolean = false,
        caption: String = "",
        expiresIn: Long? = null,
        replyToMessageId: String? = null,
        replyToMessageText: String? = null,
        sendAsIdentity: com.example.ui.group.SendAsIdentity? = null,
        replyAuthorName: String? = null,
        replySourceChatId: String? = null,
        replySourceChatTitle: String? = null,
        replyIsFragmentQuote: Boolean = false,
        voiceNote: Boolean = false
    ) {
        viewModelScope.launch {
            try {
                val uploadResult = com.example.media.ChatFileTransferManager.prepareAndUploadAudio(
                    context = context,
                    chatId = chatId,
                    sourceUri = audioUri,
                    title = title,
                    artist = artist,
                    durationSec = durationSec,
                    fileName = fileName,
                    mimeType = mimeType
                )
                check(uploadResult.isUploadedToCloud || (!voiceNote && chatId == "saved_messages"))
                val payload = com.example.ui.attachments.SoundAttachmentPayload(
                    id = trackId,
                    title = uploadResult.title,
                    artist = uploadResult.artist,
                    durationSec = uploadResult.durationSec,
                    uri = uploadResult.downloadUrl,
                    isSoundEffect = isSoundEffect,
                    viaInlineSounds = viaInlineSounds,
                    storagePath = uploadResult.storagePath,
                    localUri = uploadResult.localUri,
                    fileName = uploadResult.fileName,
                    sizeBytes = uploadResult.sizeBytes,
                    mimeType = uploadResult.mimeType
                )
                sendMessage(
                    chatId = chatId,
                    senderId = senderId,
                    text = caption,
                    audioPath = uploadResult.downloadUrl,
                    expiresIn = expiresIn,
                    documentData = payload.toDocumentJson(),
                    replyToMessageId = replyToMessageId,
                    replyToMessageText = replyToMessageText,
                    mediaPath = uploadResult.downloadUrl,
                    mediaType = if (voiceNote) "voice" else "audio",
                    sendAsIdentity = sendAsIdentity,
                    replyAuthorName = replyAuthorName,
                    replySourceChatId = replySourceChatId,
                    replySourceChatTitle = replySourceChatTitle,
                    replyIsFragmentQuote = replyIsFragmentQuote
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("AppViewModel", "Attachment not sent", e)
                _moderationAlertMessage.value = (e as? com.example.data.PhotoFailure)?.notice
                    ?: if (e is SecurityException || e is java.io.FileNotFoundException) "Нет доступа к файлу. Выберите его заново."
                    else "Не удалось загрузить вложение. Проверьте соединение и повторите отправку."
            } finally {
                com.example.data.FirebaseStorageManager.resetState()
                if (voiceNote && audioUri.scheme == "file") {
                    audioUri.path?.let { path ->
                        val recording = java.io.File(path)
                        if (recording.parentFile == context.cacheDir && recording.name.startsWith("kx_voice_"))
                            recording.delete()
                    }
                }
            }
        }
    }

    fun sendMessage(
        chatId: String, 
        senderId: String, 
        text: String, 
        audioPath: String? = null, 
        expiresIn: Long? = null, 
        documentData: String? = null,
        replyToMessageId: String? = null,
        replyToMessageText: String? = null,
        mediaPath: String? = null,
        mediaType: String? = null,
        sendAsIdentity: com.example.ui.group.SendAsIdentity? = null,
        replyAuthorName: String? = null,
        replySourceChatId: String? = null,
        replySourceChatTitle: String? = null,
        replyIsFragmentQuote: Boolean = false,
        onSaved: ((Message) -> Unit)? = null
    ) {
        if (chatId.startsWith(SECRET_PREFIX)) return
        viewModelScope.launch {
            val sendStartTime = System.currentTimeMillis()

            // Check Telegram Moderation & Spambot restrictions
            val targetChat = repository.allChats.firstOrNull()?.find { it.id == chatId }
            if (targetChat?.isSecret == true) return@launch
            val isBotOrSpecial = targetChat?.isBot == true || targetChat?.isChannel == true || targetChat?.isGroup == true || chatId == "botfather"
            val existingMessages = repository.getMessages(chatId).firstOrNull() ?: emptyList()
            val hasPriorInteraction = existingMessages.any { it.senderId != senderId && !it.senderId.startsWith("system") }

            val (canSend, blockNotice) = com.example.data.FirestoreUserRoleManager.checkCanSendMessage(
                senderId = senderId,
                hasPriorInteraction = hasPriorInteraction,
                isBotOrSelf = isBotOrSpecial
            )

            if (!canSend) {
                _moderationAlertMessage.value = blockNotice
                com.example.analytics.FirebaseAnalyticsHelper.logMessageSendFailure(
                    messageId = java.util.UUID.randomUUID().toString(),
                    chatId = chatId,
                    errorCode = "TELEGRAM_MODERATION_BLOCKED",
                    errorMessage = blockNotice ?: "Restricted by Telegram moderation rules",
                    durationMs = 0L,
                    transportType = "blocked",
                    retryCount = 0,
                    willQueueOffline = false
                )
                return@launch
            }

            val sanitizedText = MessageSanitizer.sanitize(text)
            val safeReplyToText = replyToMessageText
            val firebaseUid = activeFirebaseUid.value

            // Use the same route for sending and observing Firestore conversations.
            if (chatId.startsWith("direct_") || chatId.startsWith("group_")) {
                val remotePeerId = if (chatId.startsWith("group_")) "" else firebaseUid?.let { resolveOtherUserId(chatId, it) }
                val fsRepo = firestoreChatRepository
                if (firebaseUid != null && remotePeerId != null && fsRepo != null &&
                    (chatId.startsWith("group_") || senderId == firebaseUid) &&
                    com.example.data.safeCurrentFirebaseUser()?.uid == firebaseUid) {
                    val fsResult = fsRepo.sendMessage(
                        chatId = chatId,
                        senderId = firebaseUid,
                        receiverId = remotePeerId,
                        text = sanitizedText,
                        audioPath = audioPath,
                        mediaPath = mediaPath,
                        mediaType = mediaType,
                        documentData = documentData,
                        locationData = null,
                        replyToMessageId = replyToMessageId,
                        replyToMessageText = safeReplyToText,
                        expiresIn = expiresIn
                    )
                    if (fsResult.isFailure) {
                        _moderationAlertMessage.value = fsResult.exceptionOrNull()?.message
                            ?: "Не удалось отправить сообщение"
                        return@launch
                    }
                    repository.updateDraft(draftPrefix(firebaseUid) + chatId, null)
                    com.example.ui.rating.UserRatingManager.recordMessageActivity(firebaseUid)
                    fsResult.getOrNull()?.let { onSaved?.invoke(it) }
                    return@launch
                }
                _moderationAlertMessage.value = "Не удалось отправить сообщение. Проверьте вход в аккаунт."
                return@launch
            }

            val storedBody = sanitizedText
            
            val isOnline = _connectionStatus.value == ConnectionStatus.ONLINE
            val messageId = java.util.UUID.randomUUID().toString()

            // 1. Log message dispatch attempt in Firebase Analytics
            com.example.analytics.FirebaseAnalyticsHelper.logMessageSendAttempt(
                messageId = messageId,
                chatId = chatId,
                messageType = if (mediaType == "video_note") "video_note" else if (audioPath != null) "audio" else if (documentData != null) "document" else "text",
                transportType = if (isOnline) "websocket" else "offline_room_queue",
                payloadLength = sanitizedText.length,
                hasMedia = documentData != null || mediaPath != null,
                hasAudio = audioPath != null,
                isReply = replyToMessageId != null
            )

            val activeAcc = activeAccount.value
            val currentGroupMember = if (targetChat?.isGroup == true) {
                repository.getGroupMemberSync(chatId, senderId)
            } else null
            val resolvedTag = sendAsIdentity?.customTag
                ?: currentGroupMember?.customTitle?.takeIf { it.isNotBlank() }
                ?: if (currentGroupMember?.role == "creator") "Владелец" else null
            val resolvedIdentityId = sendAsIdentity?.id ?: senderId
            val resolvedIdentityType = sendAsIdentity?.type ?: "PERSONAL"
            val resolvedDisplayName = sendAsIdentity?.title
                ?: activeAcc?.displayName?.takeIf { it.isNotBlank() }
            val resolvedAvatarUrl = sendAsIdentity?.avatarUrl
                ?: activeAcc?.profilePicUrl?.takeIf { it.isNotBlank() }
            val resolvedEmojiStatus = sendAsIdentity?.emojiStatus

            val msg = Message(
                id = messageId,
                chatId = chatId,
                senderId = senderId,
                text = storedBody,
                audioPath = audioPath,
                timestamp = System.currentTimeMillis(),
                expiresAt = if (expiresIn != null) System.currentTimeMillis() + expiresIn else null,
                documentData = documentData,
                replyToMessageId = replyToMessageId,
                replyToMessageText = safeReplyToText,
                isDelivered = isOnline, // if offline, it stays pending (not delivered)
                mediaPath = mediaPath,
                mediaType = mediaType,
                senderIdentityId = resolvedIdentityId,
                senderIdentityType = resolvedIdentityType,
                senderDisplayName = resolvedDisplayName,
                senderAvatarUrl = resolvedAvatarUrl,
                senderCustomTag = resolvedTag,
                senderEmojiStatus = resolvedEmojiStatus,
                replyAuthorName = replyAuthorName,
                replySourceChatId = replySourceChatId,
                replySourceChatTitle = replySourceChatTitle,
                replyIsFragmentQuote = replyIsFragmentQuote
            )
            repository.insertMessageAndUpdateChat(msg, sanitizedText, resolvedDisplayName ?: "You")
            firebaseUid?.let { repository.updateDraft(draftPrefix(it) + chatId, null) }
            onSaved?.invoke(msg)
            com.example.ui.rating.UserRatingManager.recordMessageActivity(
                senderId.ifBlank { activeAccount.value?.id ?: "me" }
            )

            // Auto-forward new channel publications to the linked discussion group
            if (targetChat?.isChannel == true) {
                val channelCustom = com.example.ui.channel.ChannelCustomizationManager
                    .getCustomization(chatId)
                val linkedGroupId = targetChat.linkedDiscussionGroupId?.takeIf { it.isNotBlank() }
                    ?: channelCustom.discussionChatId
                if (!linkedGroupId.isNullOrBlank() && linkedGroupId != chatId) {
                    val linkedGroup = repository.getChatById(linkedGroupId)
                    if (linkedGroup != null && linkedGroup.isGroup && !linkedGroup.isChannel) {
                        val fwdMsgId = java.util.UUID.randomUUID().toString()
                        val fwdIdentityId = if (sendAsIdentity != null) resolvedIdentityId else chatId
                        val fwdIdentityType = if (sendAsIdentity != null) resolvedIdentityType else "CHANNEL"
                        val fwdDisplayName = if (sendAsIdentity != null) resolvedDisplayName else targetChat.title
                        val fwdAvatarUrl = if (sendAsIdentity != null) resolvedAvatarUrl else channelCustom.avatarUrl
                        val fwdCustomTag = if (sendAsIdentity != null) resolvedTag else "канал"
                        val fwdEmojiStatus = if (sendAsIdentity != null) resolvedEmojiStatus else channelCustom.emojiStatus
                        val fwdMsg = Message(
                            id = fwdMsgId,
                            chatId = linkedGroupId,
                            senderId = senderId,
                            text = sanitizedText,
                            audioPath = audioPath,
                            mediaPath = mediaPath,
                            mediaType = mediaType,
                            documentData = documentData,
                            timestamp = System.currentTimeMillis() + 5L,
                            isDelivered = isOnline,
                            isPinned = true,
                            isForwarded = false,
                            forwardOriginalSenderId = null,
                            forwardOriginalSenderName = null,
                            forwardHideSender = false,
                            senderIdentityId = fwdIdentityId,
                            senderIdentityType = fwdIdentityType,
                            senderDisplayName = fwdDisplayName,
                            senderAvatarUrl = fwdAvatarUrl,
                            senderCustomTag = fwdCustomTag,
                            senderEmojiStatus = fwdEmojiStatus
                        )
                        repository.insertMessageAndUpdateChat(fwdMsg, sanitizedText, fwdDisplayName ?: targetChat.title)
                        repository.updatePinStatus(fwdMsgId, true)
                        repository.updatePinnedMessage(linkedGroupId, fwdMsgId)
                        repository.updateMirroredGroupMessageId(messageId, fwdMsgId)
                        viewModelScope.launch(Dispatchers.IO) {
                            com.example.ui.channel.ChannelDiscussionFirestoreSync.syncMirroredGroupMessage(
                                groupId = linkedGroupId,
                                message = fwdMsg,
                                plainText = sanitizedText
                            )
                        }
                    }
                }
            }
            
            if (!isOnline) {
                // Persistent Room caching for offline outgoing messages
                val queuedMessage = com.example.data.QueuedMessage(
                    id = messageId,
                    chatId = chatId,
                    senderId = senderId,
                    text = sanitizedText,
                    audioPath = audioPath,
                    mediaPath = mediaPath,
                    mediaType = mediaType,
                    documentData = documentData,
                    replyToMessageId = replyToMessageId,
                    replyToMessageText = safeReplyToText,
                    replyAuthorName = replyAuthorName,
                    replySourceChatId = replySourceChatId,
                    replySourceChatTitle = replySourceChatTitle,
                    replyIsFragmentQuote = replyIsFragmentQuote,
                    expiresIn = expiresIn,
                    status = "QUEUED"
                )
                com.example.data.FirebaseMessageSyncManager.cacheOutgoingMessage(repository, queuedMessage)

                // Log send failure due to offline state, noting that it was cached in Room
                com.example.analytics.FirebaseAnalyticsHelper.logMessageSendFailure(
                    messageId = messageId,
                    chatId = chatId,
                    errorCode = "OFFLINE_NO_CONNECTION",
                    errorMessage = "Network is offline. Cached into Room queue for auto-sync",
                    durationMs = System.currentTimeMillis() - sendStartTime,
                    transportType = "offline_room_queue",
                    retryCount = 0,
                    willQueueOffline = true
                )
            } else {
                // Log send success
                com.example.analytics.FirebaseAnalyticsHelper.logMessageSendSuccess(
                    messageId = messageId,
                    chatId = chatId,
                    durationMs = (System.currentTimeMillis() - sendStartTime).coerceAtLeast(15L),
                    transportType = "websocket",
                    retryCount = 0,
                    wasCachedOffline = false
                )

                val chat = repository.allChats.firstOrNull()?.find { it.id == chatId }
                if (chat != null) {
                    if (chat.isBot || chat.isGroup || chat.isChannel) {
                        var botMessageText = sanitizedText
                        if (botMessageText.isBlank() && documentData != null) {
                            try {
                                val json = org.json.JSONObject(documentData)
                                botMessageText = json.optString("uri", "")
                            } catch (e: Exception) {}
                        }
                        if (botMessageText.isBlank() && !mediaPath.isNullOrBlank()) {
                            botMessageText = mediaPath
                        }
                        val replyTarget = replyToMessageId?.let { targetId ->
                            existingMessages.find { it.id == targetId } ?: repository.getDecryptedMessageById(targetId)
                        }
                        BotService.handleMessage(
                            message = msg.copy(text = botMessageText),
                            chat = chat,
                            repository = repository,
                            senderUsername = activeAcc?.username,
                            replyTo = replyTarget
                        )
                    }
                }
            }
        }
    }

    fun forwardMessages(
        targetChatId: String,
        senderId: String,
        messagesToForward: List<Pair<Message, String>>,
        hideSender: Boolean = false
    ) {
        viewModelScope.launch {
            val isOnline = _connectionStatus.value == ConnectionStatus.ONLINE
            for ((index, item) in messagesToForward.withIndex()) {
                val originalMessage = item.first
                val originalSenderName = item.second
                val sanitizedText = MessageSanitizer.sanitize(originalMessage.text)
                val storedBody = sanitizedText
                
                val originalAuthorName = if (originalMessage.isForwarded && !originalMessage.forwardOriginalSenderName.isNullOrBlank()) {
                    originalMessage.forwardOriginalSenderName
                } else {
                    originalSenderName
                }
                val originalAuthorId = if (originalMessage.isForwarded && !originalMessage.forwardOriginalSenderId.isNullOrBlank()) {
                    originalMessage.forwardOriginalSenderId
                } else if (originalMessage.senderId.isNotBlank() && originalMessage.senderId != "other_user") {
                    originalMessage.senderId
                } else {
                    originalMessage.chatId
                }
                val originalAuthorAvatarUrl = if (!hideSender) {
                    val fromDoc = originalMessage.documentData?.takeIf { it.isNotBlank() }?.let {
                        runCatching { org.json.JSONObject(it).optString("forwardSenderAvatarUrl") }.getOrNull()
                    }?.takeIf { it.isNotBlank() }
                    fromDoc
                        ?: originalMessage.senderAvatarUrl?.takeIf { it.isNotBlank() }
                        ?: if (originalAuthorId == activeAccount.value?.id) {
                            activeAccount.value?.profilePicUrl?.takeIf { it.isNotBlank() }
                        } else null
                } else null
                val forwardedDocData = if (!originalAuthorAvatarUrl.isNullOrBlank() && !originalMessage.documentData.isNullOrBlank()) {
                    runCatching {
                        val j = org.json.JSONObject(originalMessage.documentData)
                        j.put("forwardSenderAvatarUrl", originalAuthorAvatarUrl.take(500))
                        val encoded = j.toString()
                        if (encoded.length <= 5900) encoded else originalMessage.documentData
                    }.getOrDefault(originalMessage.documentData)
                } else {
                    originalMessage.documentData
                }

                val firebaseUid = activeFirebaseUid.value
                val fsRepo = firestoreChatRepository
                if (targetChatId.startsWith("direct_") || targetChatId.startsWith("group_")) {
                    val remotePeerId = if (targetChatId.startsWith("group_")) "" else
                        firebaseUid?.let { resolveOtherUserId(targetChatId, it) }
                    if (remotePeerId != null && firebaseUid != null && fsRepo != null &&
                        com.example.data.safeCurrentFirebaseUser()?.uid == firebaseUid) {
                        fsRepo.sendMessage(
                            chatId = targetChatId,
                            senderId = firebaseUid,
                            receiverId = remotePeerId,
                            text = sanitizedText,
                            audioPath = originalMessage.audioPath,
                            mediaPath = originalMessage.mediaPath,
                            mediaType = originalMessage.mediaType,
                            documentData = forwardedDocData,
                            locationData = originalMessage.locationData,
                            isForwarded = true,
                            forwardOriginalSenderId = if (hideSender) null else originalAuthorId,
                            forwardOriginalSenderName = if (hideSender) null else originalAuthorName,
                            forwardHideSender = hideSender,
                            senderAvatarUrl = originalAuthorAvatarUrl
                        ).exceptionOrNull()?.let {
                            _moderationAlertMessage.value = it.message ?: "Не удалось переслать сообщение"
                        }
                    } else {
                        _moderationAlertMessage.value = "Не удалось переслать сообщение. Проверьте вход в аккаунт."
                    }
                    continue
                }

                val messageId = java.util.UUID.randomUUID().toString()
                val msg = Message(
                    id = messageId,
                    chatId = targetChatId,
                    senderId = senderId,
                    text = storedBody,
                    audioPath = originalMessage.audioPath,
                    mediaPath = originalMessage.mediaPath,
                    mediaType = originalMessage.mediaType,
                    documentData = forwardedDocData,
                    locationData = originalMessage.locationData,
                    timestamp = System.currentTimeMillis() + index * 10L,
                    isDelivered = isOnline,
                    isForwarded = true,
                    forwardOriginalSenderId = originalAuthorId,
                    forwardOriginalSenderName = originalAuthorName,
                    forwardHideSender = hideSender,
                    senderAvatarUrl = originalAuthorAvatarUrl
                )
                repository.insertMessageAndUpdateChat(msg, sanitizedText, "You")

                if (!isOnline) {
                    val queued = com.example.data.QueuedMessage(
                        id = messageId,
                        chatId = targetChatId,
                        senderId = senderId,
                        text = sanitizedText,
                        audioPath = originalMessage.audioPath,
                        mediaPath = originalMessage.mediaPath,
                        mediaType = originalMessage.mediaType,
                        documentData = forwardedDocData,
                        locationData = originalMessage.locationData,
                        isForwarded = true,
                        forwardOriginalSenderId = originalAuthorId,
                        forwardOriginalSenderName = originalAuthorName,
                        forwardHideSender = hideSender,
                        status = "QUEUED"
                    )
                    com.example.data.FirebaseMessageSyncManager.cacheOutgoingMessage(repository, queued)
                }
            }
        }
    }

    fun deleteMessages(messages: List<Message>) {
        val owner = activeFirebaseUid.value
        viewModelScope.launch {
            var failed = false
            for (message in messages.distinctBy { it.id }.sortedBy { it.timestamp }) {
                val chatId = message.chatId
                if (chatId.startsWith("direct_") || chatId.startsWith("group_")) {
                    if (owner == null || com.example.data.safeCurrentFirebaseUser()?.uid != owner ||
                        (chatId.startsWith("direct_") && resolveOtherUserId(chatId, owner) == null)) {
                        failed = true
                        break
                    }
                    val deleted = firestoreChatRepository?.deleteMessage(
                        chatId, message.id, forEveryone = message.senderId == owner, timestamp = message.timestamp
                    )
                    if (deleted?.isSuccess != true) failed = true
                } else {
                    repository.deleteQueuedMessage(message.id)
                    repository.deleteMessage(message.id)
                }
            }
            if (failed) _moderationAlertMessage.value = "Не удалось удалить сообщение. Проверьте подключение и права в чате."
        }
    }

    fun setConnectionStatus(status: ConnectionStatus) {
        _connectionStatus.value = status
        if (status == ConnectionStatus.ONLINE) {
            syncPendingMessages()
        }
    }

    fun retrySyncQueue() {
        syncPendingMessages()
    }
    
    fun syncPendingMessages() {
        if (_isSyncingQueue.value) return
        viewModelScope.launch {
            _isSyncingQueue.value = true
            try {
                syncOutgoingMessages()
            } catch (e: Exception) {
                android.util.Log.e("AppViewModel", "Error auto-pushing Room offline queue to Firebase", e)
            } finally {
                _isSyncingQueue.value = false
            }
        }
    }

    fun toggle2FA(accountId: String, currentEnabled: Boolean) {
        viewModelScope.launch {
            repository.update2FA(accountId, !currentEnabled)
        }
    }

    fun deleteAccount(accountId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            repository.deleteAccount(accountId)
            onDeleted()
        }
    }

    // --- Search functionality context ---

    fun setActiveChat(chatId: String?) {
        repository.currentActiveChatId = chatId
        com.example.notifications.InAppNotificationManager.setActiveChatId(chatId)
        activeChatId.value = chatId
        if (!chatId.isNullOrBlank()) {
            runCatching { com.example.di.Injector.get().context.applicationContext }
                .getOrNull()
                ?.let { appCtx ->
                    com.example.notifications.NotificationHelper.cancelChatNotifications(appCtx, chatId)
                }
        }
    }

    fun markMessagesAsRead(chatId: String, myUserId: String) {
        if (myUserId.isBlank()) return
        viewModelScope.launch {
            if (chatId.startsWith("direct_")) {
                if (myUserId != activeFirebaseUid.value) return@launch
                val peer = resolveOtherUserId(chatId, myUserId) ?: return@launch
                firestoreChatRepository?.markMessagesAsRead(chatId, myUserId, peer)
            } else {
                repository.markAsRead(chatId, myUserId)
            }
        }
    }

    internal fun reactTo(message: Message, emoji: String) {
        val uid = activeFirebaseUid.value ?: return
        val reaction = com.example.ui.vip.toggleVipReaction(message.reaction, emoji, vipActive(uid))
        viewModelScope.launch {
            if (message.chatId.startsWith("direct_")) {
                val result = firestoreChatRepository?.setMessageReaction(message.chatId, message.id, reaction)
                if (result?.isFailure == true) _moderationAlertMessage.value = "Не удалось сохранить реакцию"
            } else repository.updateReaction(message.id, reaction.orEmpty())
        }
    }

    fun addReaction(messageId: String, reaction: String) {
        viewModelScope.launch {
            repository.updateReaction(messageId, reaction)
        }
    }
    fun pinMessage(chatId: String, messageId: String) {
        viewModelScope.launch {
            repository.updatePinStatus(messageId, true)
            repository.updatePinnedMessage(chatId, messageId)
        }
    }
    fun unpinMessage(chatId: String, messageId: String) {
        viewModelScope.launch {
            repository.updatePinStatus(messageId, false)
            val remainingPinned = repository.getMessages(chatId).firstOrNull()
                ?.filter { it.id != messageId && it.isPinned }
                ?.maxByOrNull { it.timestamp }
            repository.updatePinnedMessage(chatId, remainingPinned?.id)
        }
    }
    fun switchAccount(accountId: String, onMissing: (() -> Unit)? = null) {
        if (accountId.isBlank() || _requires2FA.value != null) return
        if (com.example.data.safeCurrentFirebaseUser()?.uid == accountId &&
            session.state.value == AccountSession.State.Ready(accountId)) {
            clearAddingAccount()
            return
        }
        switchAccountOrAdd(accountId, onMissing)
    }
    fun createAccount(phoneNumber: String, username: String, displayName: String, bio: String = "", profilePicUrl: String = "", customStatus: String = "") {
        viewModelScope.launch {
            // Generate a numeric code string as id, similar to Telegram's numeric userid architecture
            val newUserId = (kotlin.math.abs(java.util.UUID.randomUUID().mostSignificantBits) % 10000000000).toString()
            val account = UserAccount(
                id = newUserId,
                phoneNumber = phoneNumber,
                username = username,
                displayName = displayName,
                bio = bio,
                profilePicUrl = profilePicUrl,
                customStatus = customStatus,
                isActive = true
            )
            repository.logoutAll()
            repository.insertAccount(account)
        }
    }
    fun addAccountAction() = startAddAccount()
    fun verify2FA(code: String) {
        _requires2FA.value = null
    }
    fun cancel2FA() {
        _requires2FA.value = null
    }
    fun createChat(
        name: String,
        desc: String,
        photo: String,
        isPrivate: Boolean,
        linkOrUsername: String,
        isGroup: Boolean = false,
        isChannel: Boolean = false,
        onCreated: ((Chat) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val active = activeAccount.value ?: repository.activeAccountFlow.firstOrNull() ?: return@launch
            val newChatId = java.util.UUID.randomUUID().toString()
            val chat = Chat(id = newChatId, title = name, isGroup = isGroup, isSecret = false, isChannel = isChannel, lastMessage = "")
            repository.insertChat(chat)

            if (isChannel || isGroup) {
                val ownerId = active.id
                val ownerName = active.displayName.ifBlank { "Вы" }
                repository.insertGroupMember(
                    GroupMember(
                        chatId = newChatId,
                        userId = ownerId,
                        userName = ownerName,
                        isAdmin = true,
                        role = "creator",
                        joinedAt = System.currentTimeMillis(),
                        canPostMessages = true,
                        canEditMessages = true,
                        canDeleteMessages = true,
                        canManageStreams = true,
                        canAddAdmins = true,
                        canChangeChannelInfo = true,
                        canPostStories = true,
                        canEditStories = true,
                        canDeleteStories = true,
                        canAccessDirectMessages = true,
                        canManageGreetings = true,
                        canManageInvites = true,
                        canBanUsers = true
                    )
                )
                val normalizedHandle = linkOrUsername.trim()
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .removePrefix("t.me/")
                    .removePrefix("@")
                val finalLink = if (normalizedHandle.isNotBlank()) {
                    "t.me/$normalizedHandle"
                } else {
                    com.example.ui.group.generateTelegramStyleInviteUrl(newChatId)
                }
                com.example.ui.channel.ChannelCustomizationManager.initializeCreatedChannel(
                    chatId = newChatId,
                    description = desc,
                    isPublic = !isPrivate,
                    inviteLink = finalLink,
                    avatarUrl = null
                )
                initializeChatPhoto(newChatId, ownerId, photo)
                if (isGroup && !isChannel) {
                    repository.insertInviteLink(
                        com.example.ui.group.GroupInviteLinkEntity(
                            id = java.util.UUID.randomUUID().toString(),
                            chatId = newChatId,
                            url = finalLink,
                            label = "Основная ссылка",
                            createdByUserId = ownerId,
                            createdByName = ownerName,
                            isPrimary = true
                        )
                    )
                }
            }
            if (onCreated != null) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onCreated(chat)
                }
            }
        }
    }

    // --- Group Management: Invite Links, Join Requests, Privacy Rules & Send As ---

    fun observeGroupInviteLinks(chatId: String): Flow<List<com.example.ui.group.GroupInviteLinkEntity>> {
        return repository.getInviteLinksForChat(chatId)
    }

    fun observePendingJoinRequests(chatId: String): Flow<List<com.example.ui.group.GroupJoinRequestEntity>> {
        return repository.getPendingJoinRequests(chatId)
    }

    fun observeAllPrivacyRules(): Flow<Map<String, com.example.ui.group.GroupInvitePrivacy>> {
        return repository.getAllPrivacyRules().map { list ->
            list.associate { it.userId to com.example.ui.group.GroupInvitePrivacy.fromCode(it.groupInvitePrivacy) }
        }
    }

    fun observeActiveUserGroupInvitePrivacy(): Flow<com.example.ui.group.GroupInvitePrivacy> {
        return kotlinx.coroutines.flow.combine(activeAccount, observeAllPrivacyRules()) { acc, map ->
            val uid = acc?.id ?: return@combine com.example.ui.group.GroupInvitePrivacy.EVERYBODY
            map[uid] ?: com.example.ui.group.GroupInvitePrivacy.EVERYBODY
        }
    }

    fun updateActiveUserGroupInvitePrivacy(policy: com.example.ui.group.GroupInvitePrivacy) {
        val uid = activeAccount.value?.id ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.upsertPrivacyRule(
                com.example.ui.group.UserPrivacyRuleEntity(
                    userId = uid,
                    groupInvitePrivacy = policy.code,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun ensurePrimaryInviteLink(chatId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val links = repository.getInviteLinksForChatSync(chatId)
            val activePrimary = links.firstOrNull { it.isPrimary && it.isActive() }
            if (activePrimary == null) {
                val active = activeAccount.value ?: repository.activeAccountFlow.firstOrNull()
                val existingCustom = com.example.ui.channel.ChannelCustomizationManager.getCustomization(chatId).inviteLink
                val url = if (existingCustom.contains("+")) {
                    com.example.ui.group.normalizeInvitePath(existingCustom)
                } else {
                    com.example.ui.group.generateTelegramStyleInviteUrl(chatId)
                }
                val newLink = com.example.ui.group.GroupInviteLinkEntity(
                    id = java.util.UUID.randomUUID().toString(),
                    chatId = chatId,
                    url = url,
                    label = "Основная ссылка",
                    createdByUserId = active?.id ?: "system",
                    createdByName = active?.displayName?.ifBlank { "Владелец" } ?: "Владелец",
                    isPrimary = true
                )
                repository.insertInviteLink(newLink)
                com.example.ui.channel.ChannelCustomizationManager.updatePrimaryInviteLink(chatId, url)
            }
        }
    }

    fun createCustomInviteLink(
        chatId: String,
        label: String,
        expiresAt: Long?,
        maxUses: Int?,
        requiresApproval: Boolean,
        onCreated: ((com.example.ui.group.GroupInviteLinkEntity) -> Unit)? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val active = activeAccount.value ?: repository.activeAccountFlow.firstOrNull()
            val url = com.example.ui.group.generateTelegramStyleInviteUrl()
            val entity = com.example.ui.group.GroupInviteLinkEntity(
                id = java.util.UUID.randomUUID().toString(),
                chatId = chatId,
                url = url,
                label = label.trim(),
                createdByUserId = active?.id ?: "system",
                createdByName = active?.displayName?.ifBlank { "Администратор" } ?: "Администратор",
                createdAt = System.currentTimeMillis(),
                expiresAt = expiresAt,
                maxUses = if (requiresApproval) null else maxUses,
                usageCount = 0,
                requiresApproval = requiresApproval,
                isPrimary = false,
                isRevoked = false
            )
            repository.insertInviteLink(entity)
            com.example.ui.channel.ChannelCustomizationManager.recordAdminLog(
                chatId = chatId,
                title = "Создана пригласительная ссылка",
                details = "${entity.label.ifBlank { entity.url }} (${if (requiresApproval) "по заявкам" else "свободный вход"})"
            )
            if (onCreated != null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) { onCreated(entity) }
            }
        }
    }

    fun resetPrimaryInviteLink(
        chatId: String,
        onReset: ((com.example.ui.group.GroupInviteLinkEntity) -> Unit)? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val active = activeAccount.value ?: repository.activeAccountFlow.firstOrNull()
            repository.revokePrimaryLinks(chatId)
            val newUrl = com.example.ui.group.generateTelegramStyleInviteUrl()
            val newPrimary = com.example.ui.group.GroupInviteLinkEntity(
                id = java.util.UUID.randomUUID().toString(),
                chatId = chatId,
                url = newUrl,
                label = "Основная ссылка",
                createdByUserId = active?.id ?: "system",
                createdByName = active?.displayName?.ifBlank { "Владелец" } ?: "Владелец",
                createdAt = System.currentTimeMillis(),
                isPrimary = true,
                isRevoked = false
            )
            repository.insertInviteLink(newPrimary)
            com.example.ui.channel.ChannelCustomizationManager.updatePrimaryInviteLink(chatId, newUrl)
            com.example.ui.channel.ChannelCustomizationManager.recordAdminLog(
                chatId = chatId,
                title = "Сброшена основная ссылка",
                details = "Новая ссылка: $newUrl"
            )
            if (onReset != null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) { onReset(newPrimary) }
            }
        }
    }

    fun revokeGroupInviteLink(chatId: String, linkId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.revokeInviteLink(linkId)
            com.example.ui.channel.ChannelCustomizationManager.recordAdminLog(
                chatId = chatId,
                title = "Ссылка помечена неактивной",
                details = "Пригласительная ссылка отозвана"
            )
        }
    }

    fun observeInvitableUsers(chatId: String): Flow<List<com.example.ui.group.InvitableUser>> {
        return kotlinx.coroutines.flow.combine(
            contacts,
            accounts,
            repository.getGroupMembers(chatId),
            activeAccount
        ) { contactList, accountList, currentMembers, active ->
            val existingIds = currentMembers.map { it.userId }.toSet()
            val activeId = active?.id
            val map = linkedMapOf<String, com.example.ui.group.InvitableUser>()

            contactList.forEach { contact ->
                if (!existingIds.contains(contact.id) && contact.id != activeId) {
                    val acc = accountList.find { it.id == contact.id }
                    map[contact.id] = com.example.ui.group.InvitableUser(
                        userId = contact.id,
                        displayName = contact.name,
                        username = acc?.username ?: "",
                        avatarUrl = acc?.profilePicUrl?.takeIf { it.isNotBlank() },
                        isContact = true
                    )
                }
            }
            accountList.forEach { acc ->
                if (!existingIds.contains(acc.id) && acc.id != activeId && !map.containsKey(acc.id)) {
                    map[acc.id] = com.example.ui.group.InvitableUser(
                        userId = acc.id,
                        displayName = acc.displayName.ifBlank { acc.username },
                        username = acc.username,
                        avatarUrl = acc.profilePicUrl.takeIf { it.isNotBlank() },
                        isContact = false
                    )
                }
            }
            map.values.toList()
        }
    }

    fun attemptAddGroupMembers(
        chatId: String,
        candidates: List<com.example.ui.group.InvitableUser>,
        onResult: (com.example.ui.group.GroupAddMembersOutcome) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val inviterId = activeAccount.value?.id ?: repository.activeAccountFlow.firstOrNull()?.id
            if (inviterId == null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(com.example.ui.group.GroupAddMembersOutcome(emptyList(), candidates))
                }
                return@launch
            }
            val rules = repository.getAllPrivacyRules().firstOrNull().orEmpty()
                .associate { it.userId to com.example.ui.group.GroupInvitePrivacy.fromCode(it.groupInvitePrivacy) }

            val added = mutableListOf<com.example.ui.group.InvitableUser>()
            val blocked = mutableListOf<com.example.ui.group.InvitableUser>()

            candidates.forEach { candidate ->
                val policy = rules[candidate.userId] ?: com.example.ui.group.GroupInvitePrivacy.EVERYBODY
                val canDirectAdd = com.example.ui.group.canAddUserDirectlyToGroup(
                    targetUserId = candidate.userId,
                    targetPrivacy = policy,
                    inviterUserId = inviterId,
                    inviterIsInTargetContacts = candidate.isContact
                )
                if (canDirectAdd) {
                    repository.insertGroupMember(
                        GroupMember(
                            chatId = chatId,
                            userId = candidate.userId,
                            userName = candidate.displayName,
                            isAdmin = false,
                            role = "subscriber",
                            joinedAt = System.currentTimeMillis()
                        )
                    )
                    com.example.ui.channel.ChannelCustomizationManager.consumeGreetingMessagesForNewMember(chatId, candidate.userId)
                    added.add(candidate)
                } else {
                    blocked.add(candidate)
                }
            }

            if (added.isNotEmpty()) {
                val inviterName = activeAccount.value?.displayName?.ifBlank { "Администратор" } ?: "Администратор"
                val namesJoined = added.joinToString(", ") { it.displayName }
                val sysMsg = Message(
                    id = java.util.UUID.randomUUID().toString(),
                    chatId = chatId,
                    senderId = "system_group_event",
                    text = "$inviterName добавил(а) $namesJoined",
                    timestamp = System.currentTimeMillis(),
                    isDelivered = true,
                    senderIdentityType = "SYSTEM"
                )
                repository.insertMessageAndUpdateChat(sysMsg, sysMsg.text, null)
            }

            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onResult(com.example.ui.group.GroupAddMembersOutcome(added, blocked))
            }
        }
    }

    fun sendGroupInviteLinkToUsers(
        groupChatId: String,
        targetUsers: List<com.example.ui.group.InvitableUser>,
        onComplete: (Int) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val active = activeAccount.value ?: repository.activeAccountFlow.firstOrNull()
            val inviterId = active?.id
            if (inviterId == null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) { onComplete(0) }
                return@launch
            }
            val groupChat = repository.getChatById(groupChatId)
            val links = repository.getInviteLinksForChatSync(groupChatId)
            val activePrimary = links.firstOrNull { it.isPrimary && it.isActive() }
                ?: links.firstOrNull { it.isActive() }
            val invitePath = activePrimary?.url
                ?: com.example.ui.group.normalizeInvitePath(
                    com.example.ui.channel.ChannelCustomizationManager.getCustomization(groupChatId).inviteLink
                ).ifBlank { com.example.ui.group.generateTelegramStyleInviteUrl(groupChatId) }

            if (activePrimary == null) {
                repository.insertInviteLink(
                    com.example.ui.group.GroupInviteLinkEntity(
                        id = java.util.UUID.randomUUID().toString(),
                        chatId = groupChatId,
                        url = invitePath,
                        label = "Основная ссылка",
                        createdByUserId = inviterId,
                        createdByName = active?.displayName ?: "Владелец",
                        isPrimary = true
                    )
                )
            }

            val fullUrl = "https://$invitePath"
            var sentCount = 0

            targetUsers.distinctBy { it.userId }.forEach { target ->
                if (activeFirebaseUid.value != inviterId) return@forEach
                val dmChat = registeredChat(target.userId) ?: return@forEach
                val cardJson = org.json.JSONObject().apply {
                    put("type", "group_invite_card")
                    put("groupId", groupChatId)
                    put("groupTitle", groupChat?.title ?: "Группа KuoteX")
                    put("inviteUrl", invitePath)
                    put("requiresApproval", activePrimary?.requiresApproval == true)
                }.toString()

                val sent = firestoreChatRepository?.sendMessage(
                    chatId = dmChat.id,
                    senderId = inviterId,
                    receiverId = target.userId,
                    text = fullUrl,
                    documentData = cardJson
                )?.getOrNull()
                if (sent?.isDelivered == true) sentCount++
            }

            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onComplete(sentCount)
            }
        }
    }

    fun resolveInviteLinkForPreview(
        rawUrl: String,
        onResult: (com.example.ui.group.InvitePreviewResolution) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val normalized = com.example.ui.group.normalizeInvitePath(rawUrl)
            val active = activeAccount.value ?: repository.activeAccountFlow.firstOrNull()
            val allLinks = repository.getAllInviteLinks().firstOrNull().orEmpty()
            val matchedLink = allLinks.find { com.example.ui.group.normalizeInvitePath(it.url) == normalized }
            val fallbackChatId = if (matchedLink == null) {
                com.example.ui.channel.ChannelCustomizationManager.getAllCustomizationsFlow().value.entries
                    .firstOrNull { com.example.ui.group.normalizeInvitePath(it.value.inviteLink) == normalized }
                    ?.key
            } else null

            val targetChatId = matchedLink?.chatId ?: fallbackChatId
            val chat = targetChatId?.let { repository.getChatById(it) }
            if (targetChatId == null || chat == null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(
                        com.example.ui.group.InvitePreviewResolution(
                            isValid = false,
                            errorMessage = "Пригласительная ссылка не найдена или больше недействительна"
                        )
                    )
                }
                return@launch
            }

            val inactiveReason = matchedLink?.inactiveReason()
            if (inactiveReason != null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(
                        com.example.ui.group.InvitePreviewResolution(
                            isValid = false,
                            errorMessage = inactiveReason,
                            chat = chat,
                            link = matchedLink
                        )
                    )
                }
                return@launch
            }

            val members = repository.getGroupMembers(targetChatId).firstOrNull().orEmpty()
            val currentMember = com.example.ui.channel.findCurrentChannelMember(members, active)
            val custom = com.example.ui.channel.ChannelCustomizationManager.getCustomization(targetChatId)
            val pendingReq = active?.let { repository.getPendingRequestForUser(targetChatId, it.id) }
            val approvalNeeded = (matchedLink?.requiresApproval == true) || custom.discussionJoinRequestsRequired

            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onResult(
                    com.example.ui.group.InvitePreviewResolution(
                        isValid = true,
                        chat = chat,
                        link = matchedLink,
                        memberCount = members.size.coerceAtLeast(1),
                        requiresApproval = approvalNeeded,
                        isAlreadyMember = currentMember != null,
                        hasPendingRequest = pendingReq != null,
                        canSeePrivateBadge = com.example.ui.group.canSeePrivateGroupBadge(currentMember),
                        isPublic = custom.isPublic,
                        avatarUrl = custom.avatarUrl
                    )
                )
            }
        }
    }

    fun joinOrRequestViaInviteLink(
        rawUrl: String,
        onResult: (Boolean, String, String?) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val normalized = com.example.ui.group.normalizeInvitePath(rawUrl)
            val active = activeAccount.value ?: repository.activeAccountFlow.firstOrNull()
            if (active == null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(false, "Необходимо войти в аккаунт", null)
                }
                return@launch
            }
            val allLinks = repository.getAllInviteLinks().firstOrNull().orEmpty()
            val matchedLink = allLinks.find { com.example.ui.group.normalizeInvitePath(it.url) == normalized }
            val fallbackChatId = if (matchedLink == null) {
                com.example.ui.channel.ChannelCustomizationManager.getAllCustomizationsFlow().value.entries
                    .firstOrNull { com.example.ui.group.normalizeInvitePath(it.value.inviteLink) == normalized }
                    ?.key
            } else null

            val targetChatId = matchedLink?.chatId ?: fallbackChatId
            val chat = targetChatId?.let { repository.getChatById(it) }
            if (targetChatId == null || chat == null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(false, "Ссылка недействительна", null)
                }
                return@launch
            }

            val inactiveReason = matchedLink?.inactiveReason()
            if (inactiveReason != null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(false, inactiveReason, null)
                }
                return@launch
            }

            val existingMember = repository.getGroupMemberSync(targetChatId, active.id)
            if (existingMember != null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(true, "Вы уже состоите в группе «${chat.title}»", targetChatId)
                }
                return@launch
            }

            val custom = com.example.ui.channel.ChannelCustomizationManager.getCustomization(targetChatId)
            val requiresApproval = (matchedLink?.requiresApproval == true) || custom.discussionJoinRequestsRequired
            val displayName = active.displayName.ifBlank { active.username.ifBlank { "Пользователь" } }

            if (requiresApproval) {
                val existingReq = repository.getPendingRequestForUser(targetChatId, active.id)
                if (existingReq == null) {
                    repository.insertJoinRequest(
                        com.example.ui.group.GroupJoinRequestEntity(
                            id = java.util.UUID.randomUUID().toString(),
                            chatId = targetChatId,
                            userId = active.id,
                            userName = displayName,
                            userAvatarUrl = active.profilePicUrl,
                            inviteLinkId = matchedLink?.id,
                            inviteLinkLabel = matchedLink?.label ?: "",
                            status = com.example.ui.group.GroupJoinRequestEntity.STATUS_PENDING,
                            requestedAt = System.currentTimeMillis()
                        )
                    )
                }
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(true, "Заявка на вступление отправлена администраторам", null)
                }
            } else {
                repository.insertGroupMember(
                    GroupMember(
                        chatId = targetChatId,
                        userId = active.id,
                        userName = displayName,
                        isAdmin = false,
                        role = "subscriber",
                        joinedAt = System.currentTimeMillis()
                    )
                )
                if (matchedLink != null) {
                    repository.incrementInviteUsageCount(matchedLink.id)
                }
                com.example.ui.channel.ChannelCustomizationManager.consumeGreetingMessagesForNewMember(targetChatId, active.id)
                val sysMsg = Message(
                    id = java.util.UUID.randomUUID().toString(),
                    chatId = targetChatId,
                    senderId = "system_group_event",
                    text = "$displayName вступил(а) в группу по ссылке",
                    timestamp = System.currentTimeMillis(),
                    isDelivered = true,
                    senderIdentityType = "SYSTEM"
                )
                repository.insertMessageAndUpdateChat(sysMsg, sysMsg.text, null)
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onResult(true, "Вы вступили в группу «${chat.title}»", targetChatId)
                }
            }
        }
    }

    fun approveJoinRequest(request: com.example.ui.group.GroupJoinRequestEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateJoinRequestStatus(
                request.id,
                com.example.ui.group.GroupJoinRequestEntity.STATUS_APPROVED
            )
            repository.insertGroupMember(
                GroupMember(
                    chatId = request.chatId,
                    userId = request.userId,
                    userName = request.userName,
                    isAdmin = false,
                    role = "subscriber",
                    joinedAt = System.currentTimeMillis()
                )
            )
            if (!request.inviteLinkId.isNullOrBlank()) {
                repository.incrementInviteUsageCount(request.inviteLinkId)
            }
            com.example.ui.channel.ChannelCustomizationManager.consumeGreetingMessagesForNewMember(request.chatId, request.userId)
            val sysMsg = Message(
                id = java.util.UUID.randomUUID().toString(),
                chatId = request.chatId,
                senderId = "system_group_event",
                text = "${request.userName} был(а) принят(а) в группу",
                timestamp = System.currentTimeMillis(),
                isDelivered = true,
                senderIdentityType = "SYSTEM"
            )
            repository.insertMessageAndUpdateChat(sysMsg, sysMsg.text, null)
            com.example.ui.channel.ChannelCustomizationManager.recordAdminLog(
                chatId = request.chatId,
                title = "Одобрена заявка",
                details = "${request.userName} принят(а) в группу"
            )
        }
    }

    fun declineJoinRequest(request: com.example.ui.group.GroupJoinRequestEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateJoinRequestStatus(
                request.id,
                com.example.ui.group.GroupJoinRequestEntity.STATUS_DECLINED
            )
            com.example.ui.channel.ChannelCustomizationManager.recordAdminLog(
                chatId = request.chatId,
                title = "Отклонена заявка",
                details = "Заявка пользователя ${request.userName} отклонена"
            )
        }
    }

    fun observeAvailableSendAsIdentities(groupChatId: String): Flow<List<com.example.ui.group.SendAsIdentity>> {
        return kotlinx.coroutines.flow.combine(
            chats,
            activeAccount,
            repository.getAllGroupMembers(),
            com.example.ui.channel.ChannelCustomizationManager.getAllCustomizationsFlow()
        ) { allChats, active, allMembers, customizations ->
            val groupChat = allChats.find { it.id == groupChatId } ?: return@combine emptyList()
            val byChat = allMembers.groupBy { it.chatId }
            com.example.ui.group.resolveAvailableSendAsIdentities(
                groupChat = groupChat,
                activeAccount = active,
                allChats = allChats,
                allMembersByChat = byChat,
                customizations = customizations
            )
        }
    }

    fun toggleArchive(chatId: String, isArchived: Boolean) {
        viewModelScope.launch {
            val chat = repository.allChats.firstOrNull()?.find { it.id == chatId }
            if (chat != null) {
                repository.updateArchiveStatus(chatId, !chat.isArchived)
            }
        }
    }
    
    fun togglePinChat(chatId: String, onLimitReached: ((Int) -> Unit)? = null) {
        viewModelScope.launch {
            val currentChats = chats.value
            val chat = currentChats.find { it.id == chatId } ?: return@launch
            if (!chat.isPinned) {
                val currentPinnedCount = currentChats.count { it.isPinned && !it.isArchived && !it.isBlocked }
                val profile = com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.currentUserState.value
                val vip = profile != null && profile.userId == activeFirebaseUid.value && profile.isVipActive()
                val limit = VipLimits.pins.value(vip)
                if (currentPinnedCount >= limit) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        onLimitReached?.invoke(limit)
                    }
                    return@launch
                }
                repository.updateChatPinStatus(chatId, true, System.currentTimeMillis())
            } else {
                repository.updateChatPinStatus(chatId, false, 0L)
            }
        }
    }

    fun toggleMute(chatId: String, isMuted: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateMuteStatus(chatId, isMuted)
            val appCtx = runCatching { com.example.di.Injector.get().context.applicationContext }.getOrNull()
            if (isMuted) {
                com.example.notifications.InAppNotificationManager.dismissIfChatId(chatId)
                if (appCtx != null) {
                    com.example.notifications.NotificationHelper.cancelChatNotifications(appCtx, chatId)
                }
            }
            if (appCtx != null) {
                com.example.notifications.FcmTokenManager.syncMutedChatsToFirestore(appCtx)
            }
        }
    }
    fun setAutoThemeEnabled(enabled: Boolean) {
        _isAutoThemeEnabled.value = enabled
        repository.saveAutoThemeSwitcherEnabled(enabled)
    }
    fun setDarkThemeEnabled(enabled: Boolean) {
        viewModelScope.launch { userPrefs.saveDarkTheme(enabled) }
    }
    fun setBatterySaverEnabled(enabled: Boolean) {
        viewModelScope.launch { userPrefs.saveBatterySaverEnabled(enabled) }
    }
    fun setQrSnowflakesEnabled(enabled: Boolean) {
        _isQrSnowflakesEnabled.value = enabled
        repository.saveQrSnowflakesEnabled(enabled)
    }

    fun setThemeOpacity(opacity: Float) {
        viewModelScope.launch { userPrefs.saveThemeOpacity(opacity) }
    }
    fun setCustomPrimaryColor(color: Long?) {
        _customPrimaryColor.value = color
        if (color != null) repository.saveCustomPrimaryColor(color)
    }
    fun setCustomSecondaryColor(color: Long?) {
        _customSecondaryColor.value = color
        if (color != null) repository.saveCustomSecondaryColor(color)
    }
    fun switchTheme(theme: AppTheme) {
        _theme.value = theme
        repository.saveTheme(theme.name)
    }
    fun toggleFavoriteTheme(themeName: String) {
        val current = _favoriteThemes.value.toMutableSet()
        if (current.contains(themeName)) current.remove(themeName) else current.add(themeName)
        _favoriteThemes.value = current
        repository.saveFavoriteThemes(current)
    }
    fun importTheme(themeCode: String) {
        try {
            val rawCode = when {
                themeCode.contains("KuoteX Theme Code: ") -> themeCode.substringAfter("KuoteX Theme Code: ")
                themeCode.contains("Neon Messenger Theme Code: ") -> themeCode.substringAfter("Neon Messenger Theme Code: ")
                else -> themeCode
            }
            val parts = rawCode.split("-")
            if (parts.size >= 3) {
                val themeName = parts[0]
                val primaryStr = parts[1]
                val secondaryStr = parts[2]
                switchTheme(AppTheme.valueOf(themeName))
                setCustomPrimaryColor(if (primaryStr != "def") primaryStr.toLongOrNull() else null)
                setCustomSecondaryColor(if (secondaryStr != "def") secondaryStr.toLongOrNull() else null)
                setAutoThemeEnabled(false)
            }
        } catch (e: Exception) {}
    }
    fun resetTheme() {
        switchTheme(AppTheme.DEFAULT)
        setCustomPrimaryColor(null)
        setCustomSecondaryColor(null)
        setAutoThemeEnabled(false)
    }
    private val session = AccountSession {
        com.example.data.safeCurrentFirebaseUser()?.takeUnless { it.isAnonymous }?.uid
    }
    internal val accountSession = session.state
    private val _blockedAccount = MutableStateFlow<com.example.data.RegisteredUserRole?>(null)
    val blockedAccount = _blockedAccount.asStateFlow()
    fun dismissBlockedAccount() { _blockedAccount.value = null }
    // AuthStateListener can run before the registration result has the chosen username.
    private val registrationMutex = Mutex()
    val firebaseUser: StateFlow<FirebaseUserInfo?> = FirebaseAuthManager.currentUser
    val firebaseAuthState: StateFlow<AuthState> = FirebaseAuthManager.authState

    suspend fun attemptAutoSignIn(context: Context): AuthResult<FirebaseUserInfo>? {
        val result = FirebaseAuthManager.attemptAutoSignIn(context)
        if (result is AuthResult.Success) {
            activateAuthenticatedUser(result.data, context)
        }
        return result
    }

    suspend fun signInWithGoogle(
        context: Context,
        preferredUsername: String? = null
    ): AuthResult<FirebaseUserInfo> {
        if (!registrationMutex.tryLock()) {
            return AuthResult.Error("Дождитесь окончания входа в аккаунт.", "IN_PROGRESS")
        }
        try {
            val result = FirebaseAuthManager.signInWithGoogle(context)
            if (result is AuthResult.Success) {
                val ready = activateAuthenticatedUser(
                    result.data, context, preferredUsername.takeIf { result.data.isNewUser }
                )
                if (!ready) return AuthResult.Error("Не удалось открыть профиль KuoteX.", "PROFILE_UNAVAILABLE")
                clearAddingAccount()
            }
            return result
        } finally {
            registrationMutex.unlock()
        }
    }

    suspend fun signInWithEmail(
        email: String,
        password: String,
        context: Context
    ): AuthResult<FirebaseUserInfo> {
        val result = FirebaseAuthManager.signInWithEmail(email, password, context)
        if (result is AuthResult.Success) {
            activateAuthenticatedUser(result.data, context)
        }
        return result
    }

    suspend fun registerWithEmail(
        email: String,
        password: String,
        displayName: String?,
        context: Context,
        preferredUsername: String? = null,
        preferredPhotoUri: String? = null
    ): AuthResult<FirebaseUserInfo> = registrationMutex.withLock {
        val result = FirebaseAuthManager.registerWithEmail(email, password, displayName, context)
        if (result is AuthResult.Success) {
            activateAuthenticatedUser(
                user = result.data,
                context = context,
                preferredUsername = preferredUsername,
                preferredPhotoUri = preferredPhotoUri
            )
        }
        result
    }

    suspend fun sendPasswordReset(email: String, context: Context? = null): AuthResult<Unit> {
        return FirebaseAuthManager.sendPasswordReset(email, context)
    }

    suspend fun sendPhoneVerificationCode(
        context: Context,
        phoneNumberE164: String,
        displayName: String? = null,
        resendToken: com.google.firebase.auth.PhoneAuthProvider.ForceResendingToken? = null,
        preferredUsername: String? = null,
        preferredPhotoUri: String? = null
    ): com.example.auth.PhoneVerificationResult {
        val result = FirebaseAuthManager.sendPhoneVerificationCode(context, phoneNumberE164, displayName, resendToken)
        if (result is com.example.auth.PhoneVerificationResult.InstantVerified) {
            activateAuthenticatedUser(
                user = result.user,
                context = context,
                preferredUsername = preferredUsername,
                preferredPhotoUri = preferredPhotoUri
            )
        }
        return result
    }

    suspend fun verifyPhoneCode(
        verificationId: String,
        smsCode: String,
        displayName: String?,
        context: Context,
        preferredUsername: String? = null,
        preferredPhotoUri: String? = null
    ): AuthResult<FirebaseUserInfo> {
        val result = FirebaseAuthManager.verifyPhoneCode(verificationId, smsCode, displayName, context)
        if (result is AuthResult.Success) {
            activateAuthenticatedUser(
                user = result.data,
                context = context,
                preferredUsername = preferredUsername,
                preferredPhotoUri = preferredPhotoUri
            )
        }
        return result
    }

    fun ensureAccountForFirebaseUser(
        firebaseUser: com.google.firebase.auth.FirebaseUser?,
        context: Context,
        retry: Boolean = false
    ) {
        if (firebaseUser == null || firebaseUser.isAnonymous) {
            if (com.example.data.safeCurrentFirebaseUser()?.isAnonymous != false) session.reset()
            return
        }
        val appContext = context.applicationContext
        viewModelScope.launch {
            val info = FirebaseUserInfo(
                uid = firebaseUser.uid,
                email = firebaseUser.email,
                phoneNumber = firebaseUser.phoneNumber,
                displayName = firebaseUser.displayName,
                photoUrl = firebaseUser.photoUrl?.toString(),
                isEmailVerified = firebaseUser.isEmailVerified,
                isAnonymous = firebaseUser.isAnonymous
            )
            registrationMutex.withLock {
                if (com.example.data.safeCurrentFirebaseUser()?.uid == info.uid) {
                    activateAuthenticatedUser(info, appContext, retry = retry)
                }
            }
        }
    }

    private suspend fun activateAuthenticatedUser(
        user: FirebaseUserInfo,
        context: Context,
        preferredUsername: String? = null,
        preferredPhotoUri: String? = null,
        retry: Boolean = false
    ): Boolean = session.prepare(
        user.uid, force = retry || !preferredUsername.isNullOrBlank() || !preferredPhotoUri.isNullOrBlank()
    ) {
        val block = findBlockedAccount(user)
        if (block != null) {
            if (com.example.data.safeCurrentFirebaseUser()?.uid == user.uid) {
                _blockedAccount.value = block
                FirebaseAuthManager.signOut(context.applicationContext)
            }
            return@prepare false
        }
        withContext(Dispatchers.IO) {
                val customHandle = preferredUsername?.trim()?.removePrefix("@")
                    ?.filter { it.isLetterOrDigit() || it == '_' }
                    ?.lowercase()
                    ?.takeIf { it.length >= 3 }
                val handle = customHandle?.let { "@$it" }
                    ?: com.example.data.defaultDirectoryHandle(user.uid, user.email)
                val displayName = user.displayName?.takeIf { it.isNotBlank() }
                    ?: handle.removePrefix("@")
            val resolvedPhoto = user.photoUrl.orEmpty().takeIf(AvatarStorageManager::isProfilePhoto).orEmpty()

                val allExisting = repository.allAccounts.firstOrNull().orEmpty()
                val existingByUid = allExisting.find { it.id == user.uid }
                val activeAccount = existingByUid?.copy(
                    username = customHandle?.let { "@$it" } ?: existingByUid.username,
                    displayName = existingByUid.displayName.ifBlank { displayName },
                profilePicUrl = existingByUid.profilePicUrl.takeIf(AvatarStorageManager::isProfilePhoto) ?: resolvedPhoto,
                    phoneNumber = user.phoneNumber.orEmpty(),
                    isActive = true
                ) ?: UserAccount(
                    id = user.uid,
                    username = handle,
                    displayName = displayName,
                    profilePicUrl = resolvedPhoto,
                    phoneNumber = user.phoneNumber ?: "",
                    isActive = true,
                    customStatus = "Verified KuoteX User"
                )

                val currentActive = allExisting.find { it.isActive }
                currentActive?.let { repository.ownLegacyDrafts(it.id) }
                if (com.example.data.safeCurrentFirebaseUser()?.uid != user.uid) return@withContext false
                if (currentActive?.id != activeAccount.id || existingByUid == null || customHandle != null || !preferredPhotoUri.isNullOrBlank()) {
                    repository.activateAccount(activeAccount)
                } else if (existingByUid.phoneNumber != activeAccount.phoneNumber) {
                    repository.syncAuthPhone(user.uid, activeAccount.phoneNumber)
                }
            if (preferredPhotoUri != null && (preferredPhotoUri.startsWith("content://") || preferredPhotoUri.startsWith("file://"))) {
                withContext(Dispatchers.Main) {
                    publishPhotos(user.uid, listOf(android.net.Uri.parse(preferredPhotoUri)))
                }
            }

                // Room is ready. Optional profile sync must not delay the account switch.
                viewModelScope.launch(Dispatchers.IO) {
                    if (com.example.data.safeCurrentFirebaseUser()?.uid != user.uid) return@launch
                    runCatching {
                        com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.ensureUserStateLoaded(
                            userId = user.uid,
                            username = activeAccount.username,
                            displayName = activeAccount.displayName
                        )
                    }.onFailure { android.util.Log.w("Auth", "Profile sync unavailable: ${it.javaClass.simpleName}") }
                }
                true
        }
    }

    fun logout(context: Context? = null) {
        viewModelScope.launch {
            registrationMutex.withLock {
                FirebaseAuthManager.signOut(context)
                session.reset()
                clearAddingAccount()
                withContext(Dispatchers.IO) { repository.logoutAll() }
            }
        }
    }
    fun checkAutoTheme() {}
    fun addBot(chat: Chat) {
        viewModelScope.launch {
            val existing = chats.value.find { it.id.equals(chat.id, ignoreCase = true) }
            if (existing == null) {
                repository.insertChat(chat)
            } else if (chat.title.isNotBlank() && existing.title != chat.title) {
                repository.updateChatTitle(existing.id, chat.title)
            }
        }
    }

    fun updatePasscode(accountId: String, newPasscode: String?) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val account = accounts.value.find { it.id == accountId }
            if (account != null) {
                val encrypted = newPasscode?.let { com.example.data.CryptoManager.encrypt(it) }
                repository.insertAccount(account.copy(encryptedPasscode = encrypted, is2FAEnabled = if (encrypted != null) false else account.is2FAEnabled))
            }
        }
    }

    // --- Live Stream Management ---
    private val _activeStreams = MutableStateFlow<Map<String, LiveStreamSession>>(emptyMap())
    val activeStreams: StateFlow<Map<String, LiveStreamSession>> = _activeStreams.asStateFlow()

    // --- Picture-in-Picture (PiP) & Background Audio State ---
    private val _pipStreamSession = MutableStateFlow<LiveStreamSession?>(null)
    val pipStreamSession: StateFlow<LiveStreamSession?> = _pipStreamSession.asStateFlow()

    private val _isPipMuted = MutableStateFlow(false)
    val isPipMuted: StateFlow<Boolean> = _isPipMuted.asStateFlow()

    internal val pendingStory = MutableStateFlow<String?>(null)

    private val _pendingOpenChatId = MutableStateFlow<String?>(null)
    val pendingOpenChatId: StateFlow<String?> = _pendingOpenChatId.asStateFlow()

    fun setPendingOpenChatId(chatId: String?) {
        _pendingOpenChatId.value = chatId
    }

    data class MiniAppOverlaySession(
        val sessionKey: String = java.util.UUID.randomUUID().toString(),
        val botId: String,
        val url: String,
        val directLinkId: String? = null,
        val sourceChatId: String? = null,
        val title: String? = null,
        val subtitle: String? = null,
        val isMinimized: Boolean = false
    )

    private val _activeMiniAppSession = MutableStateFlow<MiniAppOverlaySession?>(null)
    val activeMiniAppSession: StateFlow<MiniAppOverlaySession?> = _activeMiniAppSession.asStateFlow()

    fun openMiniApp(
        botId: String,
        url: String,
        directLinkId: String? = null,
        sourceChatId: String? = null
    ) {
        val current = _activeMiniAppSession.value
        if (current != null &&
            current.botId.equals(botId, ignoreCase = true) &&
            current.url == url &&
            current.directLinkId == directLinkId
        ) {
            _activeMiniAppSession.value = current.copy(
                sourceChatId = sourceChatId ?: current.sourceChatId,
                isMinimized = false
            )
            return
        }
        val candidateBotId = botId.ifBlank {
            if (com.example.ui.bot.InternalMiniAppTemplates.isInternalUrl(url)) {
                url.removePrefix("internal://").substringBefore("/")
            } else {
                ""
            }
        }
        val bot = com.example.ui.botapi.BotRegistry.getBot(candidateBotId)
        val customBot = bot as? com.example.ui.botapi.CustomBot
        val miniAppConfig = customBot?.readMiniAppConfig()
        val directLink = miniAppConfig?.directLinks?.firstOrNull { it.id == directLinkId }
        val resolvedApp = if (directLink == null || com.example.ui.bot.InternalMiniAppTemplates.isInternalUrl(url)) {
            com.example.ui.bot.InternalMiniAppTemplates.resolveWebAppByUrl(candidateBotId, url)
        } else {
            customBot?.webApps?.firstOrNull {
                !it.isInternal && it.shortName.equals(directLink.slug, ignoreCase = true) && it.url == directLink.targetUrl
            }
        }
        val resolvedTitle = directLink?.title?.takeIf { it.isNotBlank() }
            ?: resolvedApp?.title?.takeIf { it.isNotBlank() }
            ?: customBot?.menuButtonText?.takeIf { it.isNotBlank() }
            ?: bot?.name
            ?: "Mini App"
        val resolvedSubtitle = candidateBotId.takeIf { it.isNotBlank() }?.let { "@${it.removePrefix("@")}" }
        _activeMiniAppSession.value = MiniAppOverlaySession(
            botId = candidateBotId,
            url = url,
            directLinkId = directLinkId,
            sourceChatId = sourceChatId ?: candidateBotId,
            title = resolvedTitle,
            subtitle = resolvedSubtitle,
            isMinimized = false
        )
    }

    fun minimizeMiniApp() {
        _activeMiniAppSession.update { it?.copy(isMinimized = true) }
    }

    fun expandMiniApp() {
        _activeMiniAppSession.update { it?.copy(isMinimized = false) }
    }

    fun closeMiniApp() {
        _activeMiniAppSession.value = null
    }

    fun triggerSimulatedPushNotification(
        chatId: String,
        senderName: String,
        text: String,
        isMention: Boolean = false,
        context: android.content.Context,
        forceSystemNotification: Boolean = false,
        isGroup: Boolean = true,
        isChannel: Boolean = false,
        customChatTitle: String? = null
    ) {
        val messageId = java.util.UUID.randomUUID().toString()
        val sanitized = com.example.utils.MessageSanitizer.sanitize(text)
        
        viewModelScope.launch(Dispatchers.IO) {
            val targetChat = repository.allChats.firstOrNull()?.find { it.id == chatId }
            val newMsg = Message(
                id = messageId,
                chatId = chatId,
                senderId = "simulated_sender",
                text = sanitized,
                timestamp = System.currentTimeMillis(),
                isDelivered = true
            )
            repository.insertMessageAndUpdateChat(newMsg, sanitized, senderName)

            // Centralized Divided Notification Dispatch:
            // Checks if user is in app -> triggers in-app FCP floating overlay
            // If user is outside app (or forceSystemNotification == true) -> triggers Android Notification Shade with "Ответить" and "Отметить прочитанным"
            com.example.notifications.InAppNotificationManager.dispatchIncomingNotification(
                context = context,
                chatId = chatId,
                senderId = "simulated_sender",
                senderName = senderName,
                text = sanitized,
                isMention = isMention,
                chatTitle = customChatTitle ?: targetChat?.title ?: if (isGroup) "morpheus empire 👑" else null,
                isGroup = targetChat?.isGroup == true || isGroup,
                isChannel = isChannel,
                forceSystemNotification = forceSystemNotification
            )
        }
    }

    private val _pendingOpenStreamHostId = MutableStateFlow<String?>(null)
    val pendingOpenStreamHostId: StateFlow<String?> = _pendingOpenStreamHostId.asStateFlow()

    val backgroundAudioSession: StateFlow<LiveStreamSession?> = StreamAudioPlaybackService.currentSession
    val isBackgroundAudioPlaying: StateFlow<Boolean> = StreamAudioPlaybackService.isPlaying
    val isBackgroundAudioMuted: StateFlow<Boolean> = StreamAudioPlaybackService.isMuted

    fun setPendingOpenStreamHostId(hostId: String?) {
        _pendingOpenStreamHostId.value = hostId
    }

    fun enterPipMode(session: LiveStreamSession) {
        _pipStreamSession.value = session
    }

    fun closePipMode() {
        _pipStreamSession.value = null
    }

    fun togglePipMute() {
        _isPipMuted.value = !_isPipMuted.value
    }

    fun startBackgroundAudio(context: android.content.Context, session: LiveStreamSession) {
        StreamAudioPlaybackService.start(context, session)
    }

    fun stopBackgroundAudio(context: android.content.Context) {
        StreamAudioPlaybackService.stop(context)
    }

    fun toggleBackgroundAudioMute(context: android.content.Context) {
        StreamAudioPlaybackService.toggleMute(context)
    }

    fun switchToBackgroundAudio(context: android.content.Context) {
        val session = _pipStreamSession.value
        if (session != null) {
            _pipStreamSession.value = null
            startBackgroundAudio(context, session)
        }
    }

    fun startLiveStream(session: LiveStreamSession) {
        _activeStreams.update { current ->
            current + (session.hostUserId to session)
        }
    }

    fun stopLiveStream(hostUserId: String) {
        _activeStreams.update { current ->
            current - hostUserId
        }
        if (_pipStreamSession.value?.hostUserId == hostUserId) {
            _pipStreamSession.value = null
        }
    }

    fun isUserStreaming(userId: String): Boolean {
        return _activeStreams.value[userId]?.isLive == true
    }

    fun getActiveStream(userId: String): LiveStreamSession? {
        return _activeStreams.value[userId]
    }

    fun addStreamComment(hostUserId: String, comment: LiveComment) {
        _activeStreams.update { current ->
            val session = current[hostUserId] ?: return@update current
            val updatedComments = session.comments + comment
            val updatedStars = session.totalStarsEarned + comment.starsDonated
            current + (hostUserId to session.copy(comments = updatedComments, totalStarsEarned = updatedStars))
        }
    }

    fun updateStreamViewerCount(hostUserId: String, count: Int) {
        _activeStreams.update { current ->
            val session = current[hostUserId] ?: return@update current
            current + (hostUserId to session.copy(viewerCount = count))
        }
    }

    fun openOrCreateChat(chat: Chat) {
        viewModelScope.launch {
            repository.insertChat(chat)
        }
    }

    private suspend fun registeredChat(peerId: String, directoryUser: UserAccount? = null): Chat? {
        val uid = activeFirebaseUid.value ?: return null
        if (uid == peerId || peerId.isBlank()) return null
        val peer = directoryUser ?: FirestoreUserDirectory.findByUid(peerId) ?: return null
        val current = activeAccount.value?.takeIf { it.id == uid } ?: return null
        if (com.example.data.safeCurrentFirebaseUser()?.uid != uid) return null
        return firestoreChatRepository?.getOrCreateDirectChat(
            uid, peer.id, current.displayName.ifBlank { current.username },
            peer.displayName.ifBlank { peer.username }
        )?.getOrNull()?.takeIf { com.example.data.safeCurrentFirebaseUser()?.uid == uid }
    }

    fun openOrCreateUserChat(
        user: UserAccount,
        fromDirectory: Boolean,
        onFailure: (String) -> Unit = { _moderationAlertMessage.value = it },
        onReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            val chat = registeredChat(user.id, user.takeIf { fromDirectory })
            if (chat == null) onFailure("Не удалось открыть чат. Найдите пользователя по имени или @username.")
            else onReady(chat.id)
        }
    }

    fun openChatByUid(uid: String, onFailure: (String) -> Unit, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val chat = registeredChat(uid)
            if (chat == null) onFailure("Профиль KuoteX не найден. Введите имя или @username в поиске.")
            else onReady(chat.id)
        }
    }

    internal suspend fun prepareVipChat(plan: com.example.ui.botapi.VipPlan, recipient: String? = null) {
        val bot = com.example.ui.botapi.BotRegistry.getBot("kuotex_vip_bot") as com.example.ui.botapi.KuoteXVipBot
        if (repository.getChatById(bot.id) == null) {
            repository.insertChat(Chat(id = bot.id, title = bot.name, isGroup = false, isChannel = false,
                isBot = true, lastMessage = bot.description))
        }
        bot.offer(repository, plan, recipient)
    }

    fun openOrCreateBotChat(bot: BotSearchResult) {
        viewModelScope.launch {
            val chat = Chat(
                id = bot.id,
                title = bot.name,
                isGroup = false,
                isChannel = false,
                isBot = true,
                lastMessage = bot.description
            )
            repository.insertChat(chat)
        }
    }

    fun searchDatabase(query: String, folderIndex: Int): Flow<DatabaseSearchResults> {
        val raw = query.trim()
        val clean = raw.removePrefix("@").trim()
        if (clean.isBlank()) {
            return kotlinx.coroutines.flow.flowOf(DatabaseSearchResults())
        }

        fun users() = combine(
            repository.searchAccounts(clean), FirestoreUserDirectory.search(raw), activeAccount
        ) { local, remote, active ->
            mergeUserSearch(clean, local, remote, active?.id)
        }

        return when (folderIndex) {
            1 -> users()
            2 -> { // Groups: search public groups by title
                repository.searchGroups(clean).map { groups ->
                    DatabaseSearchResults(groups = groups.filter { !it.isBlocked })
                }
            }
            3 -> { // Channels: search public channels by title
                repository.searchChannels(clean).map { channels ->
                    DatabaseSearchResults(channels = channels.filter { !it.isBlocked })
                }
            }
            4 -> { // Bots: search bots by @username or nickname/name
                repository.searchBots(clean).map { dbBots ->
                    val registered = com.example.ui.botapi.BotRegistry.getAllBots().map { b ->
                        BotSearchResult(
                            id = b.id,
                            name = b.name,
                            username = "@${b.id}",
                            description = b.description,
                            category = b.category
                        )
                    }
                    val fromDb = dbBots.map { b ->
                        BotSearchResult(
                            id = b.id,
                            name = b.title,
                            username = "@${b.id.removePrefix("@")}",
                            description = b.lastMessage,
                            category = "Bot"
                        )
                    }
                    val allBots = (registered + fromDb).distinctBy { it.id }
                        .filter {
                            it.name.contains(clean, ignoreCase = true) ||
                            it.username.contains(clean, ignoreCase = true) ||
                            it.id.contains(clean, ignoreCase = true) ||
                            it.description.contains(clean, ignoreCase = true)
                        }
                    DatabaseSearchResults(bots = allBots)
                }
            }
            else -> { // All: search all public channels/groups by title, bots by @username or nickname, user accounts by @username or nickname
                kotlinx.coroutines.flow.combine(
                    repository.searchChannels(clean),
                    repository.searchGroups(clean),
                    repository.searchBots(clean),
                    users()
                ) { channels, groups, dbBots, users ->
                    val registered = com.example.ui.botapi.BotRegistry.getAllBots().map { b ->
                        BotSearchResult(
                            id = b.id,
                            name = b.name,
                            username = "@${b.id}",
                            description = b.description,
                            category = b.category
                        )
                    }
                    val fromDb = dbBots.map { b ->
                        BotSearchResult(
                            id = b.id,
                            name = b.title,
                            username = "@${b.id.removePrefix("@")}",
                            description = b.lastMessage,
                            category = "Bot"
                        )
                    }
                    val allBots = (registered + fromDb).distinctBy { it.id }
                        .filter {
                            it.name.contains(clean, ignoreCase = true) ||
                            it.username.contains(clean, ignoreCase = true) ||
                            it.id.contains(clean, ignoreCase = true) ||
                            it.description.contains(clean, ignoreCase = true)
                        }
                    users.copy(
                        channels = channels.filter { !it.isBlocked },
                        groups = groups.filter { !it.isBlocked },
                        bots = allBots
                    )
                }
            }
        }
    }

    fun sendChannelDirectMessage(
        channelId: String,
        subscriberId: String,
        subscriberName: String,
        subscriberAvatar: String?,
        senderId: String,
        text: String,
        mediaPath: String? = null,
        mediaType: String? = null,
        documentData: String? = null
    ) {
        viewModelScope.launch {
            val threadId = com.example.ui.channel.ChannelDirectMessageManager.buildThreadId(channelId, subscriberId)
            val sanitizedText = MessageSanitizer.sanitize(text)
            val activeAcc = activeAccount.value
            val msg = Message(
                id = java.util.UUID.randomUUID().toString(),
                chatId = threadId,
                senderId = senderId.ifBlank { activeAcc?.id ?: "me" },
                text = sanitizedText,
                timestamp = System.currentTimeMillis(),
                isDelivered = true,
                mediaPath = mediaPath,
                mediaType = mediaType,
                documentData = documentData,
                senderDisplayName = activeAcc?.displayName?.takeIf { it.isNotBlank() } ?: subscriberName,
                senderAvatarUrl = activeAcc?.profilePicUrl?.takeIf { it.isNotBlank() } ?: subscriberAvatar
            )
            repository.insertMessage(msg)
            val preview = sanitizedText.ifBlank {
                when (mediaType) {
                    "gif" -> "GIF"
                    "sticker" -> "Стикер"
                    else -> "Медиа"
                }
            }
            com.example.ui.channel.ChannelDirectMessageManager.recordThreadActivity(
                channelId = channelId,
                subscriberId = subscriberId,
                subscriberName = subscriberName,
                subscriberAvatar = subscriberAvatar,
                lastPreview = preview,
                pendingDelta = 0
            )
        }
    }

    fun submitSuggestedPost(
        channelId: String,
        subscriberId: String,
        subscriberName: String,
        subscriberAvatar: String?,
        postText: String,
        mediaPath: String? = null,
        mediaType: String? = null,
        priceStars: Long,
        scheduledTimestamp: Long?,
        scheduledLabel: String,
        onSuccess: () -> Unit,
        onInsufficientBalance: (Long, Long) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            val resolvedSubId = subscriberId.ifBlank { activeAccount.value?.id ?: "me" }
            val resolvedSubName = subscriberName.ifBlank { activeAccount.value?.displayName ?: "Вы" }
            val payload = com.example.ui.channel.SuggestedPostPayload(
                channelId = channelId,
                subscriberId = resolvedSubId,
                subscriberName = resolvedSubName,
                text = postText.ifBlank { "Предложенный пост для канала" },
                mediaPath = mediaPath,
                mediaType = mediaType,
                priceStars = priceStars.coerceAtLeast(0L),
                approxUsdText = com.example.ui.channel.SuggestedPostPayload.formatApproxUsd(priceStars),
                scheduledTimestamp = scheduledTimestamp,
                scheduledLabel = scheduledLabel.ifBlank { "Любое" },
                status = com.example.ui.channel.SuggestedPostStatus.PENDING
            )

            if (payload.priceStars > 0L) {
                val currentBalance = com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.currentUserState.value?.balance ?: 0L
                if (currentBalance < payload.priceStars) {
                    onInsufficientBalance(currentBalance, payload.priceStars)
                    return@launch
                }
                val escrowResult = com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.processSuggestedPostEscrow(
                    senderUserId = resolvedSubId,
                    channelId = channelId,
                    priceStars = payload.priceStars,
                    proposalId = payload.proposalId
                )
                if (escrowResult.isFailure) {
                    val err = escrowResult.exceptionOrNull()
                    if (err is com.example.data.ecosystem.InsufficientBalanceException) {
                        val updatedCur = com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.currentUserState.value?.balance ?: 0L
                        onInsufficientBalance(updatedCur, payload.priceStars)
                    } else {
                        onError(err?.message ?: "Не удалось зарезервировать звёзды")
                    }
                    return@launch
                }
            }

            val threadId = com.example.ui.channel.ChannelDirectMessageManager.buildThreadId(channelId, resolvedSubId)
            val sanitizedText = MessageSanitizer.sanitize(payload.text)
            val activeAcc = activeAccount.value
            val msg = Message(
                id = java.util.UUID.randomUUID().toString(),
                chatId = threadId,
                senderId = resolvedSubId,
                text = sanitizedText,
                timestamp = System.currentTimeMillis(),
                isDelivered = true,
                mediaPath = mediaPath,
                mediaType = mediaType,
                documentData = payload.toJsonString(),
                senderDisplayName = activeAcc?.displayName?.takeIf { it.isNotBlank() } ?: resolvedSubName,
                senderAvatarUrl = activeAcc?.profilePicUrl?.takeIf { it.isNotBlank() } ?: subscriberAvatar
            )
            repository.insertMessage(msg)

            val priceBadge = if (payload.priceStars > 0L) "⭐ ${payload.priceStars}" else "Бесплатно"
            com.example.ui.channel.ChannelDirectMessageManager.recordThreadActivity(
                channelId = channelId,
                subscriberId = resolvedSubId,
                subscriberName = resolvedSubName,
                subscriberAvatar = subscriberAvatar,
                lastPreview = "Предложенный пост ($priceBadge)",
                pendingDelta = 1
            )
            onSuccess()
        }
    }

    fun acceptSuggestedPost(
        context: android.content.Context,
        dmThreadId: String,
        message: Message,
        scheduleForRequestedTime: Boolean
    ) {
        viewModelScope.launch {
            val payload = com.example.ui.channel.SuggestedPostPayload.fromJson(message.documentData) ?: return@launch
            if (payload.status != com.example.ui.channel.SuggestedPostStatus.PENDING) return@launch

            val activeAcc = activeAccount.value
            val ownerId = activeAcc?.id ?: "me"
            val now = System.currentTimeMillis()
            val shouldSchedule = scheduleForRequestedTime &&
                payload.scheduledTimestamp != null &&
                payload.scheduledTimestamp > now

            val nextStatus = if (shouldSchedule) {
                com.example.ui.channel.SuggestedPostStatus.SCHEDULED
            } else {
                com.example.ui.channel.SuggestedPostStatus.ACCEPTED
            }

            val updatedPayload = payload.copy(status = nextStatus)
            val updatedMsg = message.copy(documentData = updatedPayload.toJsonString())
            repository.updateMessageEncrypted(updatedMsg)

            if (payload.priceStars > 0L) {
                com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.creditChannelOwnerSuggestedPost(
                    ownerUserId = ownerId,
                    channelId = payload.channelId,
                    priceStars = payload.priceStars,
                    proposalId = payload.proposalId
                )
            }

            if (shouldSchedule && payload.scheduledTimestamp != null) {
                val delayMs = (payload.scheduledTimestamp - now).coerceAtLeast(1000L)
                val data = androidx.work.workDataOf(
                    "text" to payload.text,
                    "chatId" to payload.channelId,
                    "senderId" to ownerId
                )
                val workRequest = androidx.work.OneTimeWorkRequestBuilder<ScheduledMessageWorker>()
                    .setInitialDelay(delayMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .setInputData(data)
                    .build()
                androidx.work.WorkManager.getInstance(context.applicationContext).enqueue(workRequest)
            } else {
                sendMessage(
                    chatId = payload.channelId,
                    senderId = ownerId,
                    text = payload.text,
                    mediaPath = payload.mediaPath,
                    mediaType = payload.mediaType
                )
            }

            com.example.ui.channel.ChannelDirectMessageManager.adjustPendingCount(payload.channelId, dmThreadId, -1)
            com.example.ui.channel.ChannelCustomizationManager.recordAdminLog(
                chatId = payload.channelId,
                title = if (shouldSchedule) "Запланирован предложенный пост" else "Опубликован предложенный пост",
                details = "От ${payload.subscriberName} (${if (payload.priceStars > 0) "⭐ ${payload.priceStars}" else "Бесплатно"})"
            )
        }
    }

    fun declineSuggestedPost(
        dmThreadId: String,
        message: Message
    ) {
        viewModelScope.launch {
            val payload = com.example.ui.channel.SuggestedPostPayload.fromJson(message.documentData) ?: return@launch
            if (payload.status != com.example.ui.channel.SuggestedPostStatus.PENDING) return@launch

            if (payload.priceStars > 0L) {
                com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.refundSuggestedPostEscrow(
                    subscriberId = payload.subscriberId,
                    channelId = payload.channelId,
                    priceStars = payload.priceStars,
                    proposalId = payload.proposalId
                )
            }

            val updatedPayload = payload.copy(status = com.example.ui.channel.SuggestedPostStatus.DECLINED)
            val updatedMsg = message.copy(documentData = updatedPayload.toJsonString())
            repository.updateMessageEncrypted(updatedMsg)

            com.example.ui.channel.ChannelDirectMessageManager.adjustPendingCount(payload.channelId, dmThreadId, -1)
            com.example.ui.channel.ChannelCustomizationManager.recordAdminLog(
                chatId = payload.channelId,
                title = "Отклонён предложенный пост",
                details = "От ${payload.subscriberName} (${if (payload.priceStars > 0) "Возвращено ⭐ ${payload.priceStars}" else "Бесплатно"})"
            )
        }
    }

    fun clearChannelDirectMessages(channelId: String, threadId: String) {
        viewModelScope.launch {
            val list = repository.getMessages(threadId).firstOrNull() ?: emptyList()
            list.forEach { msg ->
                repository.deleteMessage(msg.id)
            }
            com.example.ui.channel.ChannelDirectMessageManager.clearThreadSummary(channelId, threadId)
        }
    }

    internal suspend fun prepareStarsChat(uid: String, request: com.example.ui.stars.StarsRequest) {
        check(activeAccount.value?.id == uid && com.example.data.safeCurrentFirebaseUser()?.uid == uid)
        val bot = com.example.ui.botapi.BotRegistry.getBot(com.example.ui.stars.STARS_BOT_ID)
            as com.example.ui.botapi.KuoteXStarsBot
        val chat = repository.getChatById(bot.id)
        if (chat == null) {
            repository.insertChat(Chat(id = bot.id, title = bot.name, isBot = true, lastMessage = bot.description))
        } else check(chat.isBot && !chat.isBlocked) { "BOT_BLOCKED" }
        bot.open(repository, uid, request)
    }

    // --- Channel Discussion Link Sync & Post Comments ("Комментарии") ---

    fun observeChannelPostCommentCounts(channelId: String): Flow<Map<String, Int>> {
        return repository.observeCommentCountsForChannel(channelId)
    }

    fun observePostMessage(postId: String): Flow<Message?> {
        return repository.observeMessageById(postId)
    }

    fun observePostComments(channelId: String, postId: String): Flow<List<com.example.ui.channel.ChannelPostCommentEntity>> {
        return repository.observeCommentsForPost(channelId, postId)
    }

    fun observeChannelDiscussionSync(channelId: String): Flow<Unit> {
        return com.example.ui.channel.ChannelDiscussionFirestoreSync
            .observeChannelDiscussionLink(channelId)
            .map { remote ->
                if (remote != null) {
                    val localChat = repository.getChatById(channelId)
                    val remoteGroupId = remote.linkedDiscussionGroupId?.takeIf { it.isNotBlank() }
                    if (remoteGroupId != null) {
                        val existingGroup = repository.getChatById(remoteGroupId)
                        if (existingGroup == null) {
                            repository.insertChat(
                                Chat(
                                    id = remoteGroupId,
                                    title = remote.linkedDiscussionGroupTitle.ifBlank { "Обсуждение" },
                                    isChannel = false,
                                    isGroup = true,
                                    lastMessage = "",
                                    linkedChannelId = channelId
                                )
                            )
                        } else if (existingGroup.linkedChannelId != channelId) {
                            repository.updateLinkedChannelId(remoteGroupId, channelId)
                        }
                    } else if (!localChat?.linkedDiscussionGroupId.isNullOrBlank()) {
                        repository.updateLinkedChannelId(localChat!!.linkedDiscussionGroupId!!, null)
                    }
                    if (localChat != null && localChat.linkedDiscussionGroupId != remoteGroupId) {
                        repository.updateLinkedDiscussionGroup(channelId, remoteGroupId)
                    }
                    com.example.ui.channel.ChannelCustomizationManager.syncRemoteDiscussionLink(
                        chatId = channelId,
                        discussionChatId = remoteGroupId,
                        discussionTitle = remote.linkedDiscussionGroupTitle,
                        onlyMembersCanSend = remote.onlyMembersCanSend,
                        joinRequestsRequired = remote.joinRequestsRequired
                    )
                }
            }
    }

    fun observeRemotePostCommentsSync(channelId: String, postId: String): Flow<Unit> {
        return com.example.ui.channel.ChannelDiscussionFirestoreSync
            .observePostComments(channelId, postId)
            .map { remoteList ->
                if (remoteList.isNotEmpty()) {
                    remoteList.forEach { comment ->
                        repository.insertPostComment(comment)
                    }
                    val total = repository.getCommentCountSync(channelId, postId)
                    val post = repository.getMessageById(postId)
                    if (post != null && total > post.commentCount) {
                        repository.updateMessageCommentCount(postId, total)
                    }
                }
            }
    }

    private suspend fun ensureMirroredGroupPost(
        channelId: String,
        channelChat: Chat?,
        post: Message,
        linkedGroupId: String
    ): String {
        val existingMirroredId = post.mirroredGroupMessageId
        if (!existingMirroredId.isNullOrBlank()) {
            val existingMsg = repository.getMessageById(existingMirroredId)
            if (existingMsg != null) {
                if (!existingMsg.isPinned) {
                    repository.updatePinStatus(existingMirroredId, true)
                    repository.updatePinnedMessage(linkedGroupId, existingMirroredId)
                }
                return existingMirroredId
            }
        }
        val channelCustom = com.example.ui.channel.ChannelCustomizationManager.getCustomization(channelId)
        val channelTitle = channelChat?.title?.ifBlank { "Канал" } ?: "Канал"
        val plainPostBody = post.text
        val newMirroredId = java.util.UUID.randomUUID().toString()
        val fwdMsg = Message(
            id = newMirroredId,
            chatId = linkedGroupId,
            senderId = post.senderId,
            text = plainPostBody,
            audioPath = post.audioPath,
            mediaPath = post.mediaPath,
            mediaType = post.mediaType,
            documentData = post.documentData,
            timestamp = post.timestamp,
            isDelivered = true,
            isPinned = true,
            isForwarded = false,
            forwardOriginalSenderId = null,
            forwardOriginalSenderName = null,
            forwardHideSender = false,
            senderIdentityId = channelId,
            senderIdentityType = "CHANNEL",
            senderDisplayName = channelTitle,
            senderAvatarUrl = channelCustom.avatarUrl,
            senderCustomTag = "канал",
            senderEmojiStatus = channelCustom.emojiStatus
        )
        repository.insertMessageAndUpdateChat(fwdMsg, plainPostBody, channelTitle)
        repository.updatePinStatus(newMirroredId, true)
        repository.updatePinnedMessage(linkedGroupId, newMirroredId)
        repository.updateMirroredGroupMessageId(post.id, newMirroredId)
        com.example.ui.channel.ChannelDiscussionFirestoreSync.syncMirroredGroupMessage(
            groupId = linkedGroupId,
            message = fwdMsg,
            plainText = plainPostBody
        )
        return newMirroredId
    }

    fun sendPostComment(
        channelId: String,
        postId: String,
        text: String,
        postAsChannel: Boolean,
        mediaPath: String? = null,
        mediaType: String? = null,
        documentData: String? = null,
        replyToComment: com.example.ui.channel.ChannelPostCommentEntity? = null,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        val cleanText = MessageSanitizer.sanitize(text)
        if (cleanText.isBlank() && mediaPath.isNullOrBlank() && documentData.isNullOrBlank()) {
            onComplete?.invoke(false)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val active = activeAccount.value ?: repository.activeAccountFlow.firstOrNull()
            val channelChat = repository.getChatById(channelId)
            val channelCustom = com.example.ui.channel.ChannelCustomizationManager.getCustomization(channelId)
            val post = repository.getDecryptedMessageById(postId)
            val senderId = active?.id?.ifBlank { "me" } ?: "me"

            val channelMembers = repository.getGroupMembers(channelId).firstOrNull().orEmpty()
            val canActAsChannel = postAsChannel && (
                com.example.ui.channel.isChannelAdminOrCreator(channelMembers, active) ||
                    (channelChat != null && active == null)
                )

            val resolvedName = if (canActAsChannel) {
                channelChat?.title?.ifBlank { "Канал" } ?: "Канал"
            } else {
                active?.displayName?.ifBlank { active.username.ifBlank { "Вы" } } ?: "Вы"
            }
            val resolvedAvatar = if (canActAsChannel) channelCustom.avatarUrl else active?.profilePicUrl?.takeIf { it.isNotBlank() }

            val linkedGroupId = channelChat?.linkedDiscussionGroupId?.takeIf { it.isNotBlank() }
                ?: channelCustom.discussionChatId?.takeIf { it.isNotBlank() }

            var mirroredGroupPostId: String? = null
            var mirroredGroupReplyId: String? = null

            if (linkedGroupId != null && post != null) {
                val linkedGroup = repository.getChatById(linkedGroupId)
                if (linkedGroup != null && linkedGroup.isGroup && !linkedGroup.isChannel) {
                    mirroredGroupPostId = ensureMirroredGroupPost(channelId, channelChat, post, linkedGroupId)
                    val replyTargetId = replyToComment?.mirroredGroupReplyId?.takeIf { it.isNotBlank() }
                        ?: mirroredGroupPostId
                    val rawReplySnippet = replyToComment?.text?.takeIf { it.isNotBlank() }
                        ?: post.text.ifBlank { "Публикация канала" }
                    val replySnippet = rawReplySnippet.ifBlank { "Публикация канала" }
                    val groupReplyId = java.util.UUID.randomUUID().toString()
                    val groupReplyMsg = Message(
                        id = groupReplyId,
                        chatId = linkedGroupId,
                        senderId = senderId,
                        text = cleanText,
                        mediaPath = mediaPath,
                        mediaType = mediaType,
                        documentData = documentData,
                        replyToMessageId = replyTargetId,
                        replyToMessageText = replySnippet.take(90),
                        timestamp = System.currentTimeMillis(),
                        isDelivered = true,
                        senderIdentityId = if (canActAsChannel) channelId else senderId,
                        senderIdentityType = if (canActAsChannel) "CHANNEL" else "PERSONAL",
                        senderDisplayName = resolvedName,
                        senderAvatarUrl = resolvedAvatar,
                        senderCustomTag = if (canActAsChannel) "канал" else null,
                        senderEmojiStatus = if (canActAsChannel) channelCustom.emojiStatus else null
                    )
                    repository.insertMessageAndUpdateChat(groupReplyMsg, cleanText.ifBlank { "Вложение" }, resolvedName)
                    mirroredGroupReplyId = groupReplyId
                    com.example.ui.channel.ChannelDiscussionFirestoreSync.syncMirroredGroupMessage(
                        groupId = linkedGroupId,
                        message = groupReplyMsg,
                        plainText = cleanText.ifBlank { "Вложение" }
                    )
                }
            }

            val comment = com.example.ui.channel.ChannelPostCommentEntity(
                id = java.util.UUID.randomUUID().toString(),
                channelId = channelId,
                postId = postId,
                senderId = senderId,
                senderName = resolvedName,
                senderAvatarUrl = resolvedAvatar,
                isChannelIdentity = canActAsChannel,
                text = cleanText,
                mediaPath = mediaPath,
                mediaType = mediaType,
                documentData = documentData,
                replyToCommentId = replyToComment?.id,
                replyToAuthorName = replyToComment?.senderName,
                replyToSnippet = replyToComment?.text?.take(80),
                mirroredGroupId = linkedGroupId,
                mirroredGroupPostId = mirroredGroupPostId,
                mirroredGroupReplyId = mirroredGroupReplyId,
                timestamp = System.currentTimeMillis()
            )
            repository.insertPostComment(comment)
            val totalCount = maxOf((post?.commentCount ?: 0) + 1, repository.getCommentCountSync(channelId, postId))
            repository.updateMessageCommentCount(postId, totalCount)

            com.example.ui.channel.ChannelDiscussionFirestoreSync.syncPostComment(
                comment = comment,
                updatedCommentCount = totalCount,
                mirroredGroupPostId = mirroredGroupPostId
            )

            if (onComplete != null) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onComplete(true)
                }
            }

            val dispatchChat = linkedGroupId?.let { repository.getChatById(it) } ?: channelChat
            if (dispatchChat != null && post != null) {
                val inbound = Message(
                    id = comment.mirroredGroupReplyId ?: comment.id,
                    chatId = dispatchChat.id,
                    senderId = comment.senderId,
                    senderDisplayName = comment.senderName,
                    text = cleanText,
                    mediaPath = mediaPath,
                    mediaType = mediaType,
                    documentData = documentData,
                    timestamp = comment.timestamp
                )
                val repliedMessage = replyToComment?.let { parent ->
                    Message(
                        id = parent.mirroredGroupReplyId ?: parent.id,
                        chatId = dispatchChat.id,
                        senderId = parent.senderId,
                        senderDisplayName = parent.senderName,
                        text = parent.text,
                        timestamp = parent.timestamp
                    )
                } ?: post
                BotService.handleMessage(inbound, dispatchChat, repository, active?.username, repliedMessage, comment)
            }
        }
    }
}
