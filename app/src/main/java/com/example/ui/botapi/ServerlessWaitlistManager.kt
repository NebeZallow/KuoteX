package com.example.ui.botapi

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.config.FirebaseRemoteConfigManager
import com.example.data.FirestoreClientProvider
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.data.safeAuthStateFlow
import com.example.data.safeCurrentFirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

data class ServerlessWaitlistEntryState(
    val botId: String,
    val botName: String,
    val userId: String = "",
    val miniAppKey: String,
    val miniAppTitle: String,
    val miniAppUrl: String = "",
    val status: String = "WAITLIST", // "WAITLIST" | "ACTIVE"
    val registeredAtMillis: Long = System.currentTimeMillis(),
    val activatedAtMillis: Long = 0L
)

data class ServerlessGlobalState(
    val isRemoteConfigReleased: Boolean = false,
    val isFirestoreReleased: Boolean = false,
    val releaseNotes: String = "",
    val isSyncing: Boolean = false,
    val lastError: String? = null,
    val entriesByBotId: Map<String, ServerlessWaitlistEntryState> = emptyMap()
) {
    val isReleased: Boolean get() = isRemoteConfigReleased || isFirestoreReleased

    fun entryFor(botId: String): ServerlessWaitlistEntryState? =
        entriesByBotId[botId.trim().lowercase()]
}

/**
 * Manages Serverless Mini App waitlist registrations and instant auto-activation
 * the moment Serverless is released via Firebase Remote Config (`feature_serverless_enabled`)
 * or Firestore (`/app_releases/serverless`).
 */
object ServerlessWaitlistManager {
    private const val TAG = "ServerlessWaitlistMgr"
    private const val PREFS_NAME = "serverless_waitlist_prefs"
    private const val KEY_ENTRIES_JSON = "waitlist_entries_json"
    private const val COLLECTION_USERS = "users"
    private const val SUBCOLLECTION_WAITLIST = "serverless_waitlist"
    private const val COLLECTION_APP_RELEASES = "app_releases"
    private const val DOC_RELEASE_SERVERLESS = "serverless"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(ServerlessGlobalState())
    val state: StateFlow<ServerlessGlobalState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var isInitialized = false
    private var releaseListener: ListenerRegistration? = null
    private var waitlistListener: ListenerRegistration? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        if (isInitialized) return
        isInitialized = true

        loadFromLocalCache()

        val initialRcReleased = FirebaseRemoteConfigManager.configState.value.isServerlessEnabled
        _state.update { it.copy(isRemoteConfigReleased = initialRcReleased) }
        if (initialRcReleased) {
            reconcileWithReleasedState()
        }

        scope.launch {
            FirebaseRemoteConfigManager.configState
                .distinctUntilChangedBy { it.isServerlessEnabled }
                .collect { cfg ->
                    _state.update { it.copy(isRemoteConfigReleased = cfg.isServerlessEnabled) }
                    if (cfg.isServerlessEnabled) {
                        reconcileWithReleasedState()
                    }
                }
        }

        scope.launch {
            safeAuthStateFlow()
                .onStart { emit(safeCurrentFirebaseUser()) }
                .distinctUntilChangedBy { it?.uid }
                .collect { user ->
                    detachFirestoreListeners()
                    if (user != null) {
                        attachFirestoreListeners(user.uid)
                        pushPendingLocalEntriesToFirestore(user.uid)
                    }
                }
        }
    }

    fun registerWaitlist(
        bot: CustomBot,
        target: BotOidcLinkBinding,
        fallbackUserId: String = ""
    ) {
        val normalizedKey = bot.id.trim().lowercase()
        val now = System.currentTimeMillis()
        val uid = safeCurrentFirebaseUser()?.uid?.takeIf { it.isNotBlank() }
            ?: fallbackUserId.trim()
        val releasedNow = _state.value.isReleased

        val cleanBotName = bot.name.trim().ifBlank { bot.id }.take(120)
        val cleanMiniKey = target.miniAppKey.trim().ifBlank { "main_app" }.take(128)
        val cleanMiniTitle = target.miniAppTitle.trim().ifBlank { "Mini App" }.take(160)
        val cleanMiniUrl = target.miniAppUrl.ifBlank { target.url }.trim().take(500)

        val nextEntry = ServerlessWaitlistEntryState(
            botId = bot.id,
            botName = cleanBotName,
            userId = uid,
            miniAppKey = cleanMiniKey,
            miniAppTitle = cleanMiniTitle,
            miniAppUrl = cleanMiniUrl,
            status = if (releasedNow) "ACTIVE" else "WAITLIST",
            registeredAtMillis = now,
            activatedAtMillis = if (releasedNow) now else 0L
        )

        updateLocalEntry(normalizedKey, nextEntry)

        BotRegistry.updateCustomBot(bot.id) { targetBot ->
            val ext = targetBot.readExtendedConfig()
            val updatedServerless = ext.serverlessConfig.copy(
                waitlistRegistered = true,
                waitlistRegisteredAt = ext.serverlessConfig.waitlistRegisteredAt.takeIf { it > 0L } ?: now,
                registeredUserId = uid.ifBlank { ext.serverlessConfig.registeredUserId },
                boundMiniAppKey = cleanMiniKey,
                boundMiniAppTitle = cleanMiniTitle,
                boundMiniAppUrl = cleanMiniUrl,
                autoActivatedOnRelease = releasedNow,
                instantActivatedAt = if (releasedNow) now else 0L
            )
            targetBot.writeExtendedConfig(
                ext.copy(
                    serverlessEnabled = releasedNow || ext.serverlessEnabled,
                    serverlessConfig = updatedServerless
                )
            )
            if (releasedNow) {
                provisionStarterHandlerIfNeeded(targetBot, cleanMiniTitle, cleanMiniUrl)
            }
            targetBot.logs.add(
                LogEntry(
                    message = if (releasedNow) {
                        "Serverless instantly activated for Mini App '$cleanMiniTitle'"
                    } else {
                        "Serverless waitlist application submitted for Mini App '$cleanMiniTitle'"
                    }
                )
            )
        }

        if (uid.isNotBlank()) {
            scope.launch {
                upsertFirestoreEntry(uid, nextEntry, isActivation = releasedNow)
            }
        }
    }

    fun updateBoundMiniApp(bot: CustomBot, target: BotOidcLinkBinding) {
        val normalizedKey = bot.id.trim().lowercase()
        val existing = _state.value.entriesByBotId[normalizedKey]
        val uid = safeCurrentFirebaseUser()?.uid?.takeIf { it.isNotBlank() }
            ?: existing?.userId
            ?: bot.readExtendedConfig().serverlessConfig.registeredUserId
        val releasedNow = _state.value.isReleased
        val now = System.currentTimeMillis()

        val cleanBotName = bot.name.trim().ifBlank { bot.id }.take(120)
        val cleanMiniKey = target.miniAppKey.trim().ifBlank { "main_app" }.take(128)
        val cleanMiniTitle = target.miniAppTitle.trim().ifBlank { "Mini App" }.take(160)
        val cleanMiniUrl = target.miniAppUrl.ifBlank { target.url }.trim().take(500)

        val updatedEntry = (existing ?: ServerlessWaitlistEntryState(
            botId = bot.id,
            botName = cleanBotName,
            userId = uid,
            miniAppKey = cleanMiniKey,
            miniAppTitle = cleanMiniTitle,
            miniAppUrl = cleanMiniUrl,
            status = if (releasedNow) "ACTIVE" else "WAITLIST",
            registeredAtMillis = now
        )).copy(
            botName = cleanBotName,
            userId = uid,
            miniAppKey = cleanMiniKey,
            miniAppTitle = cleanMiniTitle,
            miniAppUrl = cleanMiniUrl,
            status = if (releasedNow) "ACTIVE" else existing?.status ?: "WAITLIST",
            activatedAtMillis = if (releasedNow) (existing?.activatedAtMillis?.takeIf { it > 0L } ?: now) else 0L
        )

        updateLocalEntry(normalizedKey, updatedEntry)

        BotRegistry.updateCustomBot(bot.id) { targetBot ->
            val ext = targetBot.readExtendedConfig()
            val updatedServerless = ext.serverlessConfig.copy(
                waitlistRegistered = true,
                boundMiniAppKey = cleanMiniKey,
                boundMiniAppTitle = cleanMiniTitle,
                boundMiniAppUrl = cleanMiniUrl
            )
            targetBot.writeExtendedConfig(ext.copy(serverlessConfig = updatedServerless))
        }

        if (uid.isNotBlank()) {
            scope.launch {
                upsertFirestoreEntry(uid, updatedEntry, isActivation = releasedNow)
            }
        }
    }

    fun cancelWaitlist(botId: String) {
        val normalizedKey = botId.trim().lowercase()
        val uid = safeCurrentFirebaseUser()?.uid?.takeIf { it.isNotBlank() }
            ?: _state.value.entriesByBotId[normalizedKey]?.userId.orEmpty()

        removeLocalEntry(normalizedKey)

        BotRegistry.updateCustomBot(botId) { targetBot ->
            val ext = targetBot.readExtendedConfig()
            targetBot.writeExtendedConfig(
                ext.copy(
                    serverlessConfig = ext.serverlessConfig.copy(
                        waitlistRegistered = false,
                        waitlistRegisteredAt = 0L,
                        boundMiniAppKey = "",
                        boundMiniAppTitle = "",
                        boundMiniAppUrl = "",
                        autoActivatedOnRelease = false,
                        instantActivatedAt = 0L
                    )
                )
            )
        }

        if (uid.isNotBlank()) {
            scope.launch {
                deleteFirestoreEntry(uid, botId)
            }
        }
    }

    /**
     * Reconciles all bots in [BotRegistry] against waitlist registrations and the global release flag.
     * When Serverless is released (`isReleased == true`), every bot with a registered waitlist entry
     * receives instant access without requiring user action or app restart.
     */
    fun reconcileWithReleasedState() {
        val snapshot = _state.value
        val released = snapshot.isReleased
        val customBots = BotRegistry.getCustomBots().filterIsInstance<CustomBot>()
        if (customBots.isEmpty()) return

        val now = System.currentTimeMillis()
        val uid = safeCurrentFirebaseUser()?.uid.orEmpty()

        customBots.forEach { bot ->
            val key = bot.id.trim().lowercase()
            val ext = bot.readExtendedConfig()
            val cachedEntry = snapshot.entriesByBotId[key]

            val isRegistered = ext.serverlessConfig.waitlistRegistered || cachedEntry != null
            if (!isRegistered) return@forEach

            val effectiveKey = cachedEntry?.miniAppKey?.ifBlank { ext.serverlessConfig.boundMiniAppKey }
                ?: ext.serverlessConfig.boundMiniAppKey.ifBlank { "main_app" }
            val effectiveTitle = cachedEntry?.miniAppTitle?.ifBlank { ext.serverlessConfig.boundMiniAppTitle }
                ?: ext.serverlessConfig.boundMiniAppTitle.ifBlank { "Mini App" }
            val effectiveUrl = cachedEntry?.miniAppUrl?.ifBlank { ext.serverlessConfig.boundMiniAppUrl }
                ?: ext.serverlessConfig.boundMiniAppUrl

            if (cachedEntry == null) {
                val synthesized = ServerlessWaitlistEntryState(
                    botId = bot.id,
                    botName = bot.name.trim().ifBlank { bot.id }.take(120),
                    userId = uid.ifBlank { ext.serverlessConfig.registeredUserId },
                    miniAppKey = effectiveKey,
                    miniAppTitle = effectiveTitle,
                    miniAppUrl = effectiveUrl,
                    status = if (released) "ACTIVE" else "WAITLIST",
                    registeredAtMillis = ext.serverlessConfig.waitlistRegisteredAt.takeIf { it > 0L } ?: now,
                    activatedAtMillis = if (released) now else 0L
                )
                updateLocalEntry(key, synthesized)
            }

            if (released && (!ext.serverlessEnabled || !ext.serverlessConfig.autoActivatedOnRelease)) {
                BotRegistry.updateCustomBot(bot.id) { targetBot ->
                    val currentExt = targetBot.readExtendedConfig()
                    val activatedCfg = currentExt.serverlessConfig.copy(
                        waitlistRegistered = true,
                        waitlistRegisteredAt = currentExt.serverlessConfig.waitlistRegisteredAt.takeIf { it > 0L }
                            ?: (cachedEntry?.registeredAtMillis ?: now),
                        registeredUserId = uid.ifBlank { currentExt.serverlessConfig.registeredUserId },
                        boundMiniAppKey = effectiveKey,
                        boundMiniAppTitle = effectiveTitle,
                        boundMiniAppUrl = effectiveUrl,
                        autoActivatedOnRelease = true,
                        instantActivatedAt = currentExt.serverlessConfig.instantActivatedAt.takeIf { it > 0L } ?: now
                    )
                    targetBot.writeExtendedConfig(
                        currentExt.copy(
                            serverlessEnabled = true,
                            serverlessConfig = activatedCfg
                        )
                    )
                    provisionStarterHandlerIfNeeded(targetBot, effectiveTitle, effectiveUrl)
                    targetBot.logs.add(
                        LogEntry(message = "Serverless auto-activated immediately upon release for '$effectiveTitle'")
                    )
                }

                val updatedEntry = ServerlessWaitlistEntryState(
                    botId = bot.id,
                    botName = bot.name.trim().ifBlank { bot.id }.take(120),
                    userId = uid.ifBlank { cachedEntry?.userId.orEmpty() },
                    miniAppKey = effectiveKey,
                    miniAppTitle = effectiveTitle,
                    miniAppUrl = effectiveUrl,
                    status = "ACTIVE",
                    registeredAtMillis = cachedEntry?.registeredAtMillis ?: ext.serverlessConfig.waitlistRegisteredAt.takeIf { it > 0L } ?: now,
                    activatedAtMillis = now
                )
                updateLocalEntry(key, updatedEntry)

                if (uid.isNotBlank() && cachedEntry?.status != "ACTIVE") {
                    scope.launch {
                        upsertFirestoreEntry(uid, updatedEntry, isActivation = true)
                    }
                }
            } else if (!ext.serverlessConfig.waitlistRegistered && cachedEntry != null) {
                BotRegistry.updateCustomBot(bot.id) { targetBot ->
                    val currentExt = targetBot.readExtendedConfig()
                    targetBot.writeExtendedConfig(
                        currentExt.copy(
                            serverlessConfig = currentExt.serverlessConfig.copy(
                                waitlistRegistered = true,
                                waitlistRegisteredAt = cachedEntry.registeredAtMillis,
                                registeredUserId = cachedEntry.userId.ifBlank { uid },
                                boundMiniAppKey = effectiveKey,
                                boundMiniAppTitle = effectiveTitle,
                                boundMiniAppUrl = effectiveUrl
                            )
                        )
                    )
                }
            }
        }
    }

    private fun attachFirestoreListeners(uid: String) {
        val db = FirestoreClientProvider.getFirestoreOrNull(appContext) ?: return

        val releaseRef = db.collection(COLLECTION_APP_RELEASES).document(DOC_RELEASE_SERVERLESS)
        releaseListener = releaseRef.addSnapshotListener { snapshot, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.GET, "$COLLECTION_APP_RELEASES/$DOC_RELEASE_SERVERLESS")
                return@addSnapshotListener
            }
            val released = snapshot != null && snapshot.exists() && (
                snapshot.getBoolean("released") == true ||
                    snapshot.getString("status").equals("RELEASED", ignoreCase = true)
                )
            val notes = snapshot?.getString("notes").orEmpty()
            _state.update { it.copy(isFirestoreReleased = released, releaseNotes = notes) }
            if (released) {
                reconcileWithReleasedState()
            }
        }

        val waitlistRef = db.collection(COLLECTION_USERS)
            .document(uid)
            .collection(SUBCOLLECTION_WAITLIST)
        waitlistListener = waitlistRef.addSnapshotListener(MetadataChanges.EXCLUDE) { querySnapshot, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.LIST, "$COLLECTION_USERS/$uid/$SUBCOLLECTION_WAITLIST")
                return@addSnapshotListener
            }
            if (querySnapshot == null) return@addSnapshotListener

            val remoteMap = linkedMapOf<String, ServerlessWaitlistEntryState>()
            for (doc in querySnapshot.documents) {
                parseWaitlistDocument(doc)?.let { parsed ->
                    remoteMap[parsed.botId.trim().lowercase()] = parsed
                }
            }

            if (remoteMap.isNotEmpty()) {
                _state.update { current ->
                    val merged = LinkedHashMap(current.entriesByBotId)
                    merged.putAll(remoteMap)
                    saveToLocalCache(merged)
                    current.copy(entriesByBotId = merged, lastError = null)
                }
            }
            reconcileWithReleasedState()
        }
    }

    private fun detachFirestoreListeners() {
        releaseListener?.remove()
        releaseListener = null
        waitlistListener?.remove()
        waitlistListener = null
    }

    private suspend fun pushPendingLocalEntriesToFirestore(uid: String) {
        val entries = _state.value.entriesByBotId.values.toList()
        for (entry in entries) {
            if (entry.userId.isBlank() || entry.userId == uid) {
                val withUid = entry.copy(userId = uid)
                upsertFirestoreEntry(uid, withUid, isActivation = _state.value.isReleased)
            }
        }
    }

    private suspend fun upsertFirestoreEntry(
        uid: String,
        entry: ServerlessWaitlistEntryState,
        isActivation: Boolean
    ) {
        val db = FirestoreClientProvider.getFirestoreOrNull(appContext) ?: return
        val docId = sanitizeFirestoreId(entry.botId)
        val docPath = "$COLLECTION_USERS/$uid/$SUBCOLLECTION_WAITLIST/$docId"
        val docRef = db.collection(COLLECTION_USERS)
            .document(uid)
            .collection(SUBCOLLECTION_WAITLIST)
            .document(docId)

        val status = if (isActivation || entry.status == "ACTIVE") "ACTIVE" else "WAITLIST"
        val botName = entry.botName.trim().ifBlank { docId }.take(120)
        val miniAppKey = entry.miniAppKey.trim().ifBlank { "main_app" }.take(128)
        val miniAppTitle = entry.miniAppTitle.trim().ifBlank { "Mini App" }.take(160)
        val miniAppUrl = entry.miniAppUrl.trim().take(500)

        val updateMap = hashMapOf<String, Any>(
            "botName" to botName,
            "miniAppKey" to miniAppKey,
            "miniAppTitle" to miniAppTitle,
            "miniAppUrl" to miniAppUrl,
            "status" to status,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (status == "ACTIVE") {
            updateMap["activatedAt"] = FieldValue.serverTimestamp()
        }

        val createMap = hashMapOf<String, Any>(
            "userId" to uid,
            "botId" to docId,
            "botName" to botName,
            "miniAppKey" to miniAppKey,
            "miniAppTitle" to miniAppTitle,
            "miniAppUrl" to miniAppUrl,
            "status" to status,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (status == "ACTIVE") {
            createMap["activatedAt"] = FieldValue.serverTimestamp()
        }

        try {
            _state.update { it.copy(isSyncing = true, lastError = null) }
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(updateMap).await()
            } else {
                docRef.set(createMap).await()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            _state.update { it.copy(lastError = e.message) }
        } finally {
            _state.update { it.copy(isSyncing = false) }
        }
    }

    private suspend fun deleteFirestoreEntry(uid: String, botId: String) {
        val db = FirestoreClientProvider.getFirestoreOrNull(appContext) ?: return
        val docId = sanitizeFirestoreId(botId)
        val docPath = "$COLLECTION_USERS/$uid/$SUBCOLLECTION_WAITLIST/$docId"
        try {
            db.collection(COLLECTION_USERS)
                .document(uid)
                .collection(SUBCOLLECTION_WAITLIST)
                .document(docId)
                .delete()
                .await()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
        }
    }

    private fun parseWaitlistDocument(doc: DocumentSnapshot): ServerlessWaitlistEntryState? {
        val botId = doc.getString("botId")?.takeIf { it.isNotBlank() } ?: doc.id
        if (botId.isBlank()) return null
        val createdTs = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time ?: System.currentTimeMillis()
        val activatedTs = doc.getTimestamp("activatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.toDate()?.time ?: 0L

        return ServerlessWaitlistEntryState(
            botId = botId,
            botName = doc.getString("botName").orEmpty().ifBlank { botId },
            userId = doc.getString("userId").orEmpty(),
            miniAppKey = doc.getString("miniAppKey").orEmpty().ifBlank { "main_app" },
            miniAppTitle = doc.getString("miniAppTitle").orEmpty().ifBlank { "Mini App" },
            miniAppUrl = doc.getString("miniAppUrl").orEmpty(),
            status = doc.getString("status").orEmpty().ifBlank { "WAITLIST" },
            registeredAtMillis = createdTs,
            activatedAtMillis = activatedTs
        )
    }

    private fun provisionStarterHandlerIfNeeded(
        bot: CustomBot,
        miniAppTitle: String,
        miniAppUrl: String
    ) {
        val current = bot.code.trim()
        val isLegacyStub = current.isBlank() || current.startsWith("fun handleMessage(msg: String)")
        if (!isLegacyStub) return

        val appRef = miniAppUrl.ifBlank { "internal://${bot.id}/main" }
        bot.code = """
            // KuoteX Serverless Cloud Function (JS ES2023)
            // Mini App: $miniAppTitle
            export async function onUpdate(update, ctx) {
              const text = update.message?.text ?? "";
              if (text === "/start") {
                return ctx.reply("🚀 $miniAppTitle готов к работе:", {
                  webAppUrl: "$appRef"
                });
              }
              return ctx.reply("Serverless (@${bot.id}): " + text);
            }
        """.trimIndent()
    }

    private fun sanitizeFirestoreId(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return cleaned.ifBlank { "bot_default" }.take(128)
    }

    private fun prefs(): SharedPreferences? =
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun updateLocalEntry(normalizedKey: String, entry: ServerlessWaitlistEntryState) {
        _state.update { current ->
            val next = LinkedHashMap(current.entriesByBotId)
            next[normalizedKey] = entry
            saveToLocalCache(next)
            current.copy(entriesByBotId = next)
        }
    }

    private fun removeLocalEntry(normalizedKey: String) {
        _state.update { current ->
            val next = LinkedHashMap(current.entriesByBotId)
            next.remove(normalizedKey)
            saveToLocalCache(next)
            current.copy(entriesByBotId = next)
        }
    }

    private fun loadFromLocalCache() {
        val raw = prefs()?.getString(KEY_ENTRIES_JSON, null) ?: return
        try {
            val array = JSONArray(raw)
            val map = linkedMapOf<String, ServerlessWaitlistEntryState>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val botId = obj.optString("botId")
                if (botId.isBlank()) continue
                map[botId.trim().lowercase()] = ServerlessWaitlistEntryState(
                    botId = botId,
                    botName = obj.optString("botName", botId),
                    userId = obj.optString("userId", ""),
                    miniAppKey = obj.optString("miniAppKey", "main_app"),
                    miniAppTitle = obj.optString("miniAppTitle", "Mini App"),
                    miniAppUrl = obj.optString("miniAppUrl", ""),
                    status = obj.optString("status", "WAITLIST"),
                    registeredAtMillis = obj.optLong("registeredAtMillis", System.currentTimeMillis()),
                    activatedAtMillis = obj.optLong("activatedAtMillis", 0L)
                )
            }
            _state.update { it.copy(entriesByBotId = map) }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load waitlist cache: ${e.message}")
        }
    }

    private fun saveToLocalCache(entries: Map<String, ServerlessWaitlistEntryState>) {
        val prefs = prefs() ?: return
        try {
            val array = JSONArray()
            entries.values.forEach { entry ->
                array.put(
                    JSONObject().apply {
                        put("botId", entry.botId)
                        put("botName", entry.botName)
                        put("userId", entry.userId)
                        put("miniAppKey", entry.miniAppKey)
                        put("miniAppTitle", entry.miniAppTitle)
                        put("miniAppUrl", entry.miniAppUrl)
                        put("status", entry.status)
                        put("registeredAtMillis", entry.registeredAtMillis)
                        put("activatedAtMillis", entry.activatedAtMillis)
                    }
                )
            }
            prefs.edit().putString(KEY_ENTRIES_JSON, array.toString()).apply()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist waitlist cache: ${e.message}")
        }
    }
}
