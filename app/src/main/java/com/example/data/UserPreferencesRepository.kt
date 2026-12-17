package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_prefs")

class UserPreferencesRepository(private val dataStore: DataStore<Preferences>) {

    internal suspend fun claimContactPrompt(owner: String, chatId: String): Boolean {
        val key = booleanPreferencesKey("contact_notice:${owner.length}:$owner:$chatId")
        var first = false
        dataStore.edit { prefs ->
            if (prefs[key] != true) {
                prefs[key] = true
                first = true
            }
        }
        return first
    }

    private fun hiddenKey(chatId: String, owner: String) =
        stringSetPreferencesKey("hidden_messages:${owner.length}:$owner:$chatId")

    internal fun hiddenMessages(chatId: String, owner: String): Flow<Map<String, Long>> =
        dataStore.data.map { prefs ->
            prefs[hiddenKey(chatId, owner)].orEmpty().associate {
                it.substringAfter(':') to it.substringBefore(':').toLong()
            }
        }

    internal suspend fun hideMessage(chatId: String, owner: String, id: String, timestamp: Long) {
        val key = hiddenKey(chatId, owner)
        dataStore.edit { it[key] = it[key].orEmpty() + "$timestamp:$id" }
    }

    companion object {
        val APP_THEME = stringPreferencesKey("app_theme")
        val IS_DARK_THEME = booleanPreferencesKey("is_dark_theme")
        val THEME_OPACITY = floatPreferencesKey("theme_opacity")
        val SESSION_TOKEN = stringPreferencesKey("session_token")
        val ACTIVE_ACCOUNT_ID = stringPreferencesKey("active_account_id")
        val LAST_SYNC_TIME = longPreferencesKey("last_sync_time")
        val BATTERY_SAVER = booleanPreferencesKey("battery_saver")

        // Offline message cache preferences & sync metadata
        val OFFLINE_MESSAGE_CACHE_ENABLED = booleanPreferencesKey("offline_message_cache_enabled")
        val MAX_CACHED_MESSAGES_PER_CHAT = intPreferencesKey("max_cached_messages_per_chat")
        val LAST_MESSAGE_CACHE_SYNC_TIME = longPreferencesKey("last_message_cache_sync_time")
        val CHAT_SYNC_TIMESTAMPS_JSON = stringPreferencesKey("chat_sync_timestamps_json")

        // Notification & FCM preferences
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val NOTIFICATION_SOUNDS_ENABLED = booleanPreferencesKey("notification_sounds_enabled")
        val MENTIONS_HIGH_PRIORITY = booleanPreferencesKey("mentions_high_priority")
        val IN_APP_BUBBLES_ENABLED = booleanPreferencesKey("in_app_bubbles_enabled")
        val FCM_REGISTRATION_TOKEN = stringPreferencesKey("fcm_registration_token")

        const val DEFAULT_MAX_CACHED_MESSAGES_PER_CHAT = 500
    }

    data class NotificationPreferences(
        val notificationsEnabled: Boolean = true,
        val soundsEnabled: Boolean = true,
        val mentionsHighPriority: Boolean = true,
        val inAppBubblesEnabled: Boolean = true,
        val fcmToken: String? = null
    )

    val appTheme: Flow<String?> = dataStore.data.map { prefs -> prefs[APP_THEME] }
    val isDarkTheme: Flow<Boolean> = dataStore.data.map { prefs -> prefs[IS_DARK_THEME] ?: true }
    val themeOpacity: Flow<Float> = dataStore.data.map { prefs -> prefs[THEME_OPACITY] ?: 1.0f }
    val sessionToken: Flow<String?> = dataStore.data.map { prefs -> prefs[SESSION_TOKEN] }
    val activeAccountId: Flow<String?> = dataStore.data.map { prefs -> prefs[ACTIVE_ACCOUNT_ID] }
    val lastSyncTime: Flow<Long> = dataStore.data.map { prefs -> prefs[LAST_SYNC_TIME] ?: 0L }
    val batterySaverEnabled: Flow<Boolean> = dataStore.data.map { prefs -> prefs[BATTERY_SAVER] ?: false }

    val notificationsEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[NOTIFICATIONS_ENABLED] ?: true
    }

    val notificationSoundsEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[NOTIFICATION_SOUNDS_ENABLED] ?: true
    }

    val mentionsHighPriorityEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[MENTIONS_HIGH_PRIORITY] ?: true
    }

    val inAppBubblesEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[IN_APP_BUBBLES_ENABLED] ?: true
    }

    val fcmRegistrationToken: Flow<String?> = dataStore.data.map { prefs ->
        prefs[FCM_REGISTRATION_TOKEN]
    }

    val notificationPreferences: Flow<NotificationPreferences> = dataStore.data.map { prefs ->
        NotificationPreferences(
            notificationsEnabled = prefs[NOTIFICATIONS_ENABLED] ?: true,
            soundsEnabled = prefs[NOTIFICATION_SOUNDS_ENABLED] ?: true,
            mentionsHighPriority = prefs[MENTIONS_HIGH_PRIORITY] ?: true,
            inAppBubblesEnabled = prefs[IN_APP_BUBBLES_ENABLED] ?: true,
            fcmToken = prefs[FCM_REGISTRATION_TOKEN]
        )
    }

    val offlineMessageCacheEnabled: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[OFFLINE_MESSAGE_CACHE_ENABLED] ?: true
    }

    val maxCachedMessagesPerChat: Flow<Int> = dataStore.data.map { prefs ->
        prefs[MAX_CACHED_MESSAGES_PER_CHAT] ?: DEFAULT_MAX_CACHED_MESSAGES_PER_CHAT
    }

    val lastMessageCacheSyncTime: Flow<Long> = dataStore.data.map { prefs ->
        prefs[LAST_MESSAGE_CACHE_SYNC_TIME] ?: 0L
    }

    val chatSyncTimestamps: Flow<Map<String, Long>> = dataStore.data.map { prefs ->
        parseSyncTimestampsJson(prefs[CHAT_SYNC_TIMESTAMPS_JSON])
    }

    fun observeChatLastSyncTime(chatId: String): Flow<Long?> = chatSyncTimestamps.map { it[chatId] }

    suspend fun saveAppTheme(theme: String) {
        dataStore.edit { prefs -> prefs[APP_THEME] = theme }
    }

    suspend fun saveDarkTheme(isDark: Boolean) {
        dataStore.edit { prefs -> prefs[IS_DARK_THEME] = isDark }
    }

    suspend fun saveThemeOpacity(opacity: Float) {
        dataStore.edit { prefs -> prefs[THEME_OPACITY] = opacity }
    }
    
    suspend fun saveSessionToken(token: String?) {
        dataStore.edit { prefs -> 
            if (token == null) prefs.remove(SESSION_TOKEN)
            else prefs[SESSION_TOKEN] = token 
        }
    }
    
    suspend fun saveActiveAccountId(accountId: String?) {
        dataStore.edit { prefs -> 
            if (accountId == null) prefs.remove(ACTIVE_ACCOUNT_ID)
            else prefs[ACTIVE_ACCOUNT_ID] = accountId 
        }
    }
    
    suspend fun saveLastSyncTime(time: Long) {
        dataStore.edit { prefs -> prefs[LAST_SYNC_TIME] = time }
    }
    
    suspend fun saveBatterySaverEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[BATTERY_SAVER] = enabled }
    }

    suspend fun saveNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun saveNotificationSoundsEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[NOTIFICATION_SOUNDS_ENABLED] = enabled }
    }

    suspend fun saveMentionsHighPriorityEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[MENTIONS_HIGH_PRIORITY] = enabled }
    }

    suspend fun saveInAppBubblesEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[IN_APP_BUBBLES_ENABLED] = enabled }
    }

    suspend fun saveFcmRegistrationToken(token: String?) {
        dataStore.edit { prefs ->
            if (token.isNullOrBlank()) prefs.remove(FCM_REGISTRATION_TOKEN)
            else prefs[FCM_REGISTRATION_TOKEN] = token
        }
    }

    suspend fun saveOfflineMessageCacheEnabled(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[OFFLINE_MESSAGE_CACHE_ENABLED] = enabled }
    }

    suspend fun saveMaxCachedMessagesPerChat(limit: Int) {
        dataStore.edit { prefs -> prefs[MAX_CACHED_MESSAGES_PER_CHAT] = limit }
    }

    suspend fun recordChatCacheSync(chatId: String, timestamp: Long = System.currentTimeMillis()) {
        if (chatId.isBlank()) return
        dataStore.edit { prefs ->
            val currentMap = parseSyncTimestampsJson(prefs[CHAT_SYNC_TIMESTAMPS_JSON]).toMutableMap()
            currentMap[chatId] = timestamp
            prefs[CHAT_SYNC_TIMESTAMPS_JSON] = serializeSyncTimestampsJson(currentMap)
            prefs[LAST_MESSAGE_CACHE_SYNC_TIME] = timestamp
        }
    }

    suspend fun clearChatCacheSyncMetadata(chatId: String? = null) {
        dataStore.edit { prefs ->
            if (chatId == null) {
                prefs.remove(CHAT_SYNC_TIMESTAMPS_JSON)
                prefs.remove(LAST_MESSAGE_CACHE_SYNC_TIME)
            } else {
                val currentMap = parseSyncTimestampsJson(prefs[CHAT_SYNC_TIMESTAMPS_JSON]).toMutableMap()
                currentMap.remove(chatId)
                prefs[CHAT_SYNC_TIMESTAMPS_JSON] = serializeSyncTimestampsJson(currentMap)
            }
        }
    }

    private fun parseSyncTimestampsJson(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val json = JSONObject(raw)
            val result = mutableMapOf<String, Long>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = json.optLong(key, 0L)
                if (value > 0L) {
                    result[key] = value
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun serializeSyncTimestampsJson(map: Map<String, Long>): String {
        val json = JSONObject()
        for ((k, v) in map) {
            json.put(k, v)
        }
        return json.toString()
    }
}

