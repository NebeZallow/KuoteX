package com.example.ui.botapi

import android.util.Log
import com.example.data.BotDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

object BotRegistry {
    private val bots = ConcurrentHashMap<String, Bot>()
    private val customBots = ConcurrentHashMap<String, Bot>()

    private val _botsVersion = MutableStateFlow(0)
    val botsVersion: StateFlow<Int> = _botsVersion.asStateFlow()

    private var botDao: BotDao? = null
    @Volatile
    private var isInitialized = false

    fun init(dao: BotDao) {
        if (isInitialized) return
        botDao = dao
        isInitialized = true
        loadCustomBots()
    }

    private fun bumpVersion() {
        _botsVersion.value = _botsVersion.value + 1
    }

    private fun loadCustomBots() {
        botDao?.let { dao ->
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val botsList = dao.getAllCustomBotsSync().map { it.toCustomBot() }
                    botsList.forEach { bot ->
                        bots[bot.id] = bot
                        customBots[bot.id] = bot
                    }
                    bumpVersion()
                } catch (e: Exception) {
                    Log.e("BotRegistry", "Failed to load custom bots", e)
                }
            }
        }
    }

    fun saveCustomBots() {
        bumpVersion()
        botDao?.let { dao ->
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val botsList = customBots.values.filterIsInstance<CustomBot>()
                    botsList.forEach {
                        dao.insertCustomBot(com.example.data.CustomBotEntity.fromCustomBot(it))
                    }
                } catch (e: Exception) {
                    Log.e("BotRegistry", "Failed to save custom bots", e)
                }
            }
        }
    }

    init {
        registerBot(WeatherBot())
        registerBot(ReminderBot())
        registerBot(EchoBot())
        registerBot(CryptoBot())
        registerBot(BotFather())
        registerBot(NewsBot())
        registerBot(ShopBot())
        registerBot(KuoteXVipBot())
    }

    fun registerBot(bot: Bot) {
        bots[bot.id] = bot
        bumpVersion()
    }

    fun registerCustomBot(bot: Bot) {
        bots[bot.id] = bot
        customBots[bot.id] = bot
        bumpVersion()
        saveCustomBots()
    }

    fun unregisterCustomBot(id: String) {
        val exactKey = findKeyIgnoreCase(bots, id) ?: id
        bots.remove(exactKey)
        val customKey = findKeyIgnoreCase(customBots, id) ?: id
        customBots.remove(customKey)
        bumpVersion()
        botDao?.let { dao ->
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    dao.deleteCustomBot(exactKey)
                    if (customKey != exactKey) {
                        dao.deleteCustomBot(customKey)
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
        bots[cleaned]?.let { return it }
        return bots.entries.firstOrNull { it.key.equals(cleaned, ignoreCase = true) }?.value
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
