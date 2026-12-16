package com.example.ui.botapi

import android.util.Log
import com.example.data.BotDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

object BotRegistry {
    private val bots = ConcurrentHashMap<String, Bot>()
    private val customBots = ConcurrentHashMap<String, Bot>()
    private val persistenceLock = Mutex()
    private val loadLock = Mutex()

    private val _botsVersion = MutableStateFlow(0)
    val botsVersion: StateFlow<Int> = _botsVersion.asStateFlow()

    private var botDao: BotDao? = null
    @Volatile
    private var isInitialized = false
    @Volatile
    private var customBotsLoaded = false

    fun init(dao: BotDao) {
        if (isInitialized) return
        botDao = dao
        isInitialized = true
        loadCustomBots()
    }

    suspend fun initAndAwait(dao: BotDao) {
        botDao = dao
        isInitialized = true
        loadCustomBotsSync(dao)
    }

    private fun bumpVersion() {
        _botsVersion.value = _botsVersion.value + 1
    }

    private fun loadCustomBots() {
        botDao?.let { dao ->
            CoroutineScope(Dispatchers.IO).launch {
                loadCustomBotsSync(dao)
            }
        }
    }

    private suspend fun loadCustomBotsSync(dao: BotDao) {
        loadLock.withLock {
            if (customBotsLoaded) return
            try {
                val botsList = dao.getAllCustomBotsSync().map { it.toCustomBot() }
                botsList.forEach { bot ->
                    if (isPaymentBot(bot.id)) return@forEach
                    bots[bot.id] = bot
                    customBots[bot.id] = bot
                }
                customBotsLoaded = true
                if (botsList.isNotEmpty()) {
                    bumpVersion()
                }
                ServerlessWaitlistManager.reconcileWithReleasedState()
            } catch (e: Exception) {
                Log.e("BotRegistry", "Failed to load custom bots", e)
            }
        }
    }

    fun saveCustomBots() {
        bumpVersion()
        botDao?.let { dao ->
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    persistenceLock.withLock {
                        val botsList = customBots.values.filterIsInstance<CustomBot>()
                        botsList.forEach {
                            dao.insertCustomBot(com.example.data.CustomBotEntity.fromCustomBot(it))
                        }
                    }
                } catch (e: Exception) {
                    Log.e("BotRegistry", "Failed to save custom bots", e)
                }
            }
        }
    }

    private fun isPaymentBot(id: String) = id.trim().removePrefix("@").lowercase() in
        setOf("kuotex_vip_bot", com.example.ui.stars.STARS_BOT_ID)

    init {
        registerBot(WeatherBot())
        registerBot(ReminderBot())
        registerBot(CryptoBot())
        registerBot(BotFather())
        registerBot(NewsBot())
        registerBot(KuoteXVipBot())
        registerBot(KuoteXStarsBot())
    }

    fun registerBot(bot: Bot) {
        if (isPaymentBot(bot.id) && bot !is KuoteXVipBot && bot !is KuoteXStarsBot) return
        bots[bot.id] = bot
        bumpVersion()
    }

    fun registerCustomBot(bot: Bot) {
        if (isPaymentBot(bot.id)) return
        bots[bot.id] = bot
        customBots[bot.id] = bot
        bumpVersion()
        saveCustomBots()
    }

    fun unregisterCustomBot(id: String) {
        if (isPaymentBot(id)) return
        val exactKey = findKeyIgnoreCase(bots, id) ?: id
        bots.remove(exactKey)
        val customKey = findKeyIgnoreCase(customBots, id) ?: id
        customBots.remove(customKey)
        bumpVersion()
        botDao?.let { dao ->
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    persistenceLock.withLock {
                        if (customBots[exactKey] == null) dao.deleteCustomBot(exactKey)
                        if (customKey != exactKey && customBots[customKey] == null) {
                            dao.deleteCustomBot(customKey)
                        }
                    }
                } catch (e: Exception) {
                    Log.e("BotRegistry", "Failed to delete custom bot", e)
                }
            }
        }
    }

    fun getCustomBots(): List<Bot> {
        return customBots.values.toList()
    }

    fun updateBotPic(id: String, newPicUri: String) {
        val existing = getBot(id) as? CustomBot
        if (existing != null) {
            existing.botPicUri = newPicUri
            bumpVersion()
            saveCustomBots()
        }
    }

    fun updateCustomBot(id: String, block: (CustomBot) -> Unit) {
        val existing = getBot(id) as? CustomBot ?: return
        block(existing)
        bumpVersion()
        saveCustomBots()
    }

    fun getBot(id: String): Bot? {
        bots[id]?.let { return it }
        val cleaned = id.removePrefix("@").trim()
        if (cleaned.isBlank()) return null
        bots[cleaned]?.let { return it }
        bots.entries.firstOrNull { it.key.equals(cleaned, ignoreCase = true) }?.value?.let { return it }
        return customBots.values
            .filterIsInstance<CustomBot>()
            .firstOrNull { bot ->
                bot.readExtendedConfig().additionalUsernames.any {
                    it.isActive && it.username.equals(cleaned, ignoreCase = true)
                }
            }
    }

    fun isUsernameTaken(username: String, excludingBotId: String? = null): Boolean {
        val cleaned = username.removePrefix("@").trim()
        if (cleaned.isBlank()) return false
        val baseConflict = bots.keys.any {
            it.equals(cleaned, ignoreCase = true) &&
                (excludingBotId == null || !it.equals(excludingBotId, ignoreCase = true))
        }
        if (baseConflict) return true
        return customBots.values.filterIsInstance<CustomBot>().any { bot ->
            val cfg = bot.readExtendedConfig()
            cfg.additionalUsernames.any { extra ->
                extra.username.equals(cleaned, ignoreCase = true) &&
                    (excludingBotId == null || !bot.id.equals(excludingBotId, ignoreCase = true))
            }
        }
    }

    fun getAllBots(): List<Bot> {
        return bots.values.toList().sortedBy { it.id }
    }

    private fun findKeyIgnoreCase(map: ConcurrentHashMap<String, Bot>, id: String): String? {
        if (map.containsKey(id)) return id
        val cleaned = id.removePrefix("@").trim()
        return map.keys.firstOrNull { it.equals(cleaned, ignoreCase = true) }
    }
}
