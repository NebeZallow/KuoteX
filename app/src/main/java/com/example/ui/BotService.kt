package com.example.ui

import com.example.data.MessengerRepository
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import com.example.utils.MessageSanitizer
import kotlinx.coroutines.flow.firstOrNull

object BotService {
    /**
     * Routes incoming messages to the appropriate Bot while enforcing
     * access restrictions, group permissions, privacy mode, and guest chat rules.
     */
    suspend fun handleMessage(
        messageText: String,
        chat: Chat,
        repository: MessengerRepository,
        senderId: String = "",
        senderUsername: String? = null,
        replyToSenderId: String? = null
    ) {
        val sanitized = MessageSanitizer.sanitize(messageText)

        // Direct message to a bot
        if (chat.isBot) {
            val bot = BotRegistry.getBot(chat.id) ?: return
            if (bot is CustomBot && !bot.canUserInteract(senderId, senderUsername)) {
                bot.sendReply("⛔ Доступ к этому боту ограничен владельцем.", chat.id, repository)
                return
            }
            bot.onMessageReceived(sanitized, chat, repository)
            return
        }

        // Group chat: evaluate privacy mode, group membership, guest chat, bot-to-bot, and access control
        if (chat.isGroup) {
            val members = repository.getGroupMembers(chat.id).firstOrNull().orEmpty()
            val isSenderBot = senderId.startsWith("bot_")
            val replyBotId = replyToSenderId?.removePrefix("bot_")

            BotRegistry.getAllBots().forEach { bot ->
                if (bot is CustomBot) {
                    val isMember = members.any { it.userId.equals(bot.id, ignoreCase = true) }
                    val isReplyToThisBot = replyBotId.equals(bot.id, ignoreCase = true)
                    if (bot.shouldRespondInGroup(sanitized, isMember, isReplyToThisBot, isSenderBot) &&
                        bot.canUserInteract(senderId, senderUsername)
                    ) {
                        bot.onMessageReceived(sanitized, chat, repository)
                    }
                } else {
                    if (sanitized.contains("@${bot.name}", ignoreCase = true) ||
                        sanitized.contains("@${bot.id}", ignoreCase = true)
                    ) {
                        bot.onMessageReceived(sanitized, chat, repository)
                    }
                }
            }
        }
    }

    suspend fun handleJoinGroup(
        botId: String,
        chat: Chat,
        repository: MessengerRepository
    ) {
        val bot = BotRegistry.getBot(botId)
        bot?.onJoinedGroup(chat, repository)
    }

    suspend fun handleLeaveGroup(
        botId: String,
        chat: Chat,
        repository: MessengerRepository
    ) {
        val bot = BotRegistry.getBot(botId)
        bot?.onLeftGroup(chat, repository)
    }
}
