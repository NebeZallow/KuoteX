package com.example.ui.botapi

import com.example.ui.Chat
import com.example.ui.GroupMember
import com.example.ui.Message
import com.example.ui.UserAccount
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

data class BotInlineResult(
    val id: String,
    val title: String,
    val description: String? = null,
    val messageText: String = "",
    val gameShortName: String? = null
)

data class BotInlineAnswer(
    val results: List<BotInlineResult>,
    val cacheTimeSeconds: Int = 300
)

internal object BotUpdates {
    private val updateId = AtomicLong(System.currentTimeMillis() / 1000)

    fun message(chat: Chat, message: Message, senderUsername: String?, reply: Message?): JSONObject {
        val chatJson = chat(chat)
        val body = messageBody(chatJson, chat.isChannel, message, senderUsername)
        reply?.let { body.put("reply_to_message", messageBody(chatJson, false, it, null)) }
        val key = if (chat.isChannel) "channel_post" else "message"
        return update(key, body)
    }

    fun inlineQuery(
        id: String,
        query: String,
        offset: String,
        chatType: String,
        user: JSONObject,
        location: Pair<Double, Double>? = null
    ) =
        update("inline_query", JSONObject().apply {
            put("id", id)
            put("from", user)
            put("query", query)
            put("offset", offset)
            put("chat_type", chatType)
            if (location != null) {
                put("location", JSONObject().apply {
                    put("latitude", location.first)
                    put("longitude", location.second)
                })
            }
        })

    fun chosenInlineResult(resultId: String, query: String, user: JSONObject, inlineMessageId: String?) =
        update("chosen_inline_result", JSONObject().apply {
            put("result_id", resultId)
            put("from", user)
            put("query", query)
            inlineMessageId?.takeIf { it.isNotBlank() }?.let { put("inline_message_id", it) }
        })

    fun callbackQuery(queryId: String, data: String, user: JSONObject, chat: Chat, message: Message) =
        update("callback_query", JSONObject().apply {
            put("id", queryId)
            put("from", user)
            put("chat_instance", chatId(chat).toString())
            put("data", data)
            put("message", messageBody(this@BotUpdates.chat(chat), chat.isChannel, message, null))
        })

    fun membership(
        bot: CustomBot,
        chat: Chat,
        oldMember: GroupMember?,
        newMember: GroupMember?,
        actor: UserAccount?
    ): JSONObject {
        return update("my_chat_member", JSONObject().apply {
            put("chat", chat(chat))
            put("date", System.currentTimeMillis() / 1000)
            put("from", user(actor?.id.orEmpty(), actor?.username, actor?.displayName.orEmpty()))
            put("old_chat_member", chatMember(bot, oldMember))
            put("new_chat_member", chatMember(bot, newMember))
        })
    }

    fun user(id: String, username: String?, name: String): JSONObject {
        val botId = id.takeIf { it.startsWith("bot_") }?.removePrefix("bot_")
        val bot = botId?.let { BotRegistry.getBot(it) }
        return JSONObject().apply {
            put("id", (bot as? CustomBot)?.numericId?.takeIf { it > 0 } ?: numericId(id))
            put("is_bot", botId != null)
            put("first_name", name.ifBlank { bot?.name ?: username.orEmpty().ifBlank { id } })
            (username ?: (bot as? CustomBot)?.getPrimaryUsername())?.removePrefix("@")
                ?.takeIf { it.isNotBlank() }?.let { put("username", it) }
        }
    }

    fun readInlineResults(reply: String, queryId: String): List<BotInlineResult>? =
        readInlineAnswer(reply, queryId)?.results

    fun readInlineAnswer(reply: String, queryId: String): BotInlineAnswer? {
        val packet = parseResponse(reply) ?: return null
        if (packet.optString("method") != "answerInlineQuery") return null
        val answerId = packet.optString("inline_query_id")
        if (answerId.isNotBlank() && answerId != queryId) return null
        val cacheTime = packet.optInt("cache_time", 300).coerceIn(0, 300)
        val entries = packet.optJSONArray("results") ?: return null
        val results = (0 until entries.length().coerceAtMost(50)).mapNotNull { i ->
            val entry = entries.optJSONObject(i) ?: return@mapNotNull null
            val id = entry.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val game = entry.optString("game_short_name").takeIf { it.isNotBlank() }
            val title = entry.optString("title").takeIf { it.isNotBlank() } ?: game ?: return@mapNotNull null
            val text = entry.optJSONObject("input_message_content")?.optString("message_text").orEmpty()
            if (game == null && text.isBlank()) return@mapNotNull null
            BotInlineResult(id, title, entry.optString("description").takeIf { it.isNotBlank() }, text, game)
        }.distinctBy { it.id }
        return BotInlineAnswer(results = results, cacheTimeSeconds = cacheTime)
    }

    fun parseResponse(response: String): JSONObject? = runCatching { JSONObject(response) }.getOrNull()

    fun nextQueryId(): String = UUID.randomUUID().toString()

    fun chatId(chat: Chat): Long = numericId(chat.id).let { id ->
        if (chat.isChannel || chat.isGroup) -kotlin.math.abs(id) else id
    }

    fun messageId(id: String): Int = (id.hashCode() and Int.MAX_VALUE).coerceAtLeast(1)

    private fun numericId(value: String): Long = value.toLongOrNull()
        ?.takeIf { it != 0L && it != Long.MIN_VALUE }
        ?: ((UUID.nameUUIDFromBytes(value.toByteArray(Charsets.UTF_8)).mostSignificantBits ushr 12) + 1)

    private fun update(key: String, body: JSONObject): JSONObject = JSONObject()
        .put("update_id", updateId.incrementAndGet()).put(key, body)

    private fun chat(chat: Chat): JSONObject = JSONObject().apply {
        put("id", chatId(chat))
        put("type", when {
            chat.isChannel -> "channel"
            chat.isGroup -> "supergroup"
            else -> "private"
        })
        if (chat.isGroup || chat.isChannel) put("title", chat.title)
    }

    private fun chatMember(bot: CustomBot, member: GroupMember?): JSONObject {
        return JSONObject().apply {
            put("status", member?.let {
                when {
                    it.role == "creator" -> "creator"
                    it.isBotAdmin -> "administrator"
                    else -> "member"
                }
            } ?: "left")
            put("user", JSONObject().apply {
                put("id", bot.numericId.takeIf { it > 0 } ?: numericId(bot.id))
                put("is_bot", true)
                put("first_name", bot.name)
                put("username", bot.getPrimaryUsername())
            })
            if (member?.isBotAdmin == true) {
                put("can_post_messages", member.canPostMessages)
                put("can_edit_messages", member.canEditMessages)
                put("can_delete_messages", member.canDeleteMessages)
                put("can_change_info", member.canChangeChannelInfo)
                put("can_invite_users", member.canManageInvites)
                put("can_promote_members", member.canAddAdmins)
            }
        }
    }

    private fun messageBody(chat: JSONObject, isChannel: Boolean, message: Message, senderUsername: String?): JSONObject =
        JSONObject().apply {
            put("message_id", messageId(message.id))
            put("date", message.timestamp / 1000)
            put("chat", chat)
            if (isChannel) {
                put("sender_chat", chat)
            } else {
                put("from", user(message.senderId, senderUsername, message.senderDisplayName.orEmpty()))
            }
            if (message.text.isNotBlank()) put("text", message.text)
            put("chat_id", message.chatId)
        }
}
