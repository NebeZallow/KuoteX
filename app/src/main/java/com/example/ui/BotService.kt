package com.example.ui

import com.example.api.BotUpdateClient
import com.example.data.MessengerRepository
import com.example.ui.botapi.Bot
import com.example.ui.botapi.BotCommand
import com.example.ui.botapi.BotCommandInvocation
import com.example.ui.botapi.BotInlineResult
import com.example.ui.botapi.BotMessagePublisher
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.BotUpdates
import com.example.ui.botapi.CustomBot
import com.example.ui.botapi.isBotAdmin
import com.example.ui.botapi.memberFor
import com.example.ui.UserAccount
import com.example.ui.channel.ChannelPostCommentEntity
import com.example.utils.MessageSanitizer
import java.util.Locale
import kotlinx.coroutines.flow.firstOrNull

object BotService {
    fun commandSuggestions(
        members: List<GroupMember>,
        isChannel: Boolean,
        isAdmin: Boolean,
        languageCode: String = Locale.getDefault().language
    ): List<BotCommand> = memberBots(members).flatMap { (bot, member) ->
        if (isChannel && (!member.isBotAdmin || !member.canPostMessages)) return@flatMap emptyList()
        if (!isChannel && bot is CustomBot && !bot.allowGroups) return@flatMap emptyList()
        val username = (bot as? CustomBot)?.getPrimaryUsername() ?: bot.id
        bot.chatCommands(isAdmin, languageCode).map { command ->
            BotCommand("/${command.command.removePrefix("/")}@$username", command.description)
        }
    }

    suspend fun handleMessage(
        message: Message,
        chat: Chat,
        repository: MessengerRepository,
        senderUsername: String? = null,
        replyTo: Message? = null,
        discussionComment: ChannelPostCommentEntity? = null
    ) {
        val cleanMessage = message.copy(text = MessageSanitizer.sanitize(message.text))
        val publisher = BotMessagePublisher(repository, chat, cleanMessage, discussionComment)
        val invocation = BotCommandInvocation.parse(cleanMessage.text)
        val addressedBot = invocation?.username?.let { BotRegistry.getBot(it) }
        val senderIsBot = cleanMessage.senderId.startsWith("bot_", ignoreCase = true)

        if (chat.isBot && discussionComment == null) {
            val bot = BotRegistry.getBot(chat.id) ?: return
            if (invocation?.username != null && addressedBot != bot) return
            if (bot is CustomBot && !bot.canUserInteract(message.senderId, senderUsername)) {
                bot.sendReply("⛔ Доступ к этому боту ограничен владельцем.", chat.id, repository)
                return
            }
            dispatch(bot, cleanMessage, chat, repository, senderUsername, replyTo, publisher, true, false, true)
            return
        }
        if (!chat.isGroup && !chat.isChannel) return

        val members = repository.getGroupMembers(chat.id).firstOrNull().orEmpty()
        val channelMembers = discussionComment?.channelId?.let {
            if (it == chat.id) members else repository.getGroupMembers(it).firstOrNull().orEmpty()
        }.orEmpty()
        val isSenderAdmin = members.any { it.userId == message.senderId && it.isBotAdmin }
        val replyBot = replyTo?.senderId?.takeIf { it.startsWith("bot_", ignoreCase = true) }
            ?.let { BotRegistry.getBot(it.substring(4)) }
        val candidates = BotRegistry.getAllBots().filter { bot ->
            val custom = bot as? CustomBot
            val member = members.memberFor(bot)
            val channelAdmin = channelMembers.memberFor(bot)?.isBotAdmin == true
            when {
                senderIsBot && (custom == null || !custom.readExtendedConfig().botToBotMode) -> false
                cleanMessage.senderId.equals("bot_${bot.id}", ignoreCase = true) -> false
                custom != null && !custom.canUserInteract(message.senderId, senderUsername) -> false
                chat.isChannel && discussionComment == null -> member?.isBotAdmin == true
                channelAdmin -> true
                custom?.allowGroups == false -> false
                member != null -> true
                else -> custom?.readExtendedConfig()?.guestChatMode == true && custom.matchesMention(cleanMessage.text)
            }
        }
        val bareCommandMatches = invocation?.takeIf { it.username == null }?.let { command ->
            candidates.filter { bot ->
                bot.chatCommands(isSenderAdmin).any { it.command.removePrefix("/").equals(command.name, ignoreCase = true) }
            }.takeIf { it.size == 1 }.orEmpty()
        }.orEmpty()
        for (bot in candidates) {
            if (invocation?.username != null && addressedBot != bot) continue
            val custom = bot as? CustomBot
            val isMentioned = custom?.matchesMention(cleanMessage.text) ?: Regex(
                "(?<![a-z0-9_@])@${Regex.escape(bot.id)}(?![a-z0-9_])", RegexOption.IGNORE_CASE
            ).containsMatchIn(cleanMessage.text)
            val isExplicitCommand = invocation?.username != null && addressedBot == bot
            val isOwnCommand = isExplicitCommand || bot in bareCommandMatches || (bot == replyBot && invocation != null)
            val isTrigger = bot == replyBot || isMentioned || isOwnCommand
            val isAdmin = members.memberFor(bot)?.isBotAdmin == true || channelMembers.memberFor(bot)?.isBotAdmin == true
            val canReadAll = isAdmin || custom?.privacyModeEnabled == false
            if (canReadAll || isTrigger) {
                val receiveAll = if (chat.isChannel && discussionComment == null) isAdmin else canReadAll
                dispatch(bot, cleanMessage, chat, repository, senderUsername, replyTo, publisher, isTrigger, isSenderAdmin, receiveAll)
            }
        }
    }

    private data class CachedInlineAnswer(
        val results: List<com.example.ui.botapi.BotInlineResult>,
        val expiresAtMs: Long
    )

    private val inlineAnswerCache = java.util.concurrent.ConcurrentHashMap<String, CachedInlineAnswer>()

    suspend fun requestInlineResults(
        bot: CustomBot,
        query: String,
        senderId: String,
        senderUsername: String? = null,
        senderName: String = "",
        chatType: String = "private",
        offset: String = "",
        location: Pair<Double, Double>? = null
    ): List<BotInlineResult>? {
        if (!bot.isInlineEnabled || !bot.canUserInteract(senderId, senderUsername)) return emptyList()
        val effectiveLocation = location.takeIf { bot.isInlineGeoEnabled }
        val cacheKey = "${bot.id.lowercase()}|$query|$offset|$chatType|${effectiveLocation != null}"
        val now = System.currentTimeMillis()
        inlineAnswerCache[cacheKey]?.let { cached ->
            if (cached.expiresAtMs > now) return cached.results
            inlineAnswerCache.remove(cacheKey)
        }
        val queryId = BotUpdates.nextQueryId()
        val user = BotUpdates.user(senderId, senderUsername, senderName)
        val update = BotUpdates.inlineQuery(queryId, query, offset, chatType, user, effectiveLocation)
        val answer = BotUpdateClient.deliver(bot, update) ?: return null
        val parsed = BotUpdates.readInlineAnswer(answer, queryId) ?: return null
        if (parsed.cacheTimeSeconds > 0) {
            inlineAnswerCache[cacheKey] = CachedInlineAnswer(
                results = parsed.results,
                expiresAtMs = now + parsed.cacheTimeSeconds * 1000L
            )
        }
        return parsed.results
    }

    suspend fun reportInlineResultChosen(
        bot: CustomBot,
        resultId: String,
        query: String,
        senderId: String,
        senderUsername: String? = null,
        senderName: String = "",
        inlineMessageId: String? = null
    ) {
        if (!bot.isInlineEnabled || !bot.canUserInteract(senderId, senderUsername)) return
        val label = bot.effectiveInlineFeedbackLabel()
        val percent = label.removeSuffix("%").trim().toDoubleOrNull()
            ?: bot.inlineFeedbackPercent.toDouble()
        val clamped = percent.coerceIn(0.0, 100.0)
        if (clamped <= 0.0 || kotlin.random.Random.nextDouble(100.0) >= clamped) return
        bot.logs.add(
            com.example.ui.botapi.LogEntry(
                message = "chosen_inline_result [prob=$label]: query='$query', result_id='$resultId'"
            )
        )
        val user = BotUpdates.user(senderId, senderUsername, senderName)
        BotUpdateClient.deliver(bot, BotUpdates.chosenInlineResult(resultId, query, user, inlineMessageId))
    }

    suspend fun handleCallbackQuery(
        bot: CustomBot,
        callbackData: String,
        messageId: String,
        chat: Chat,
        repository: MessengerRepository,
        senderId: String,
        senderUsername: String?,
        senderName: String
    ) {
        if (!bot.canUserInteract(senderId, senderUsername)) return
        val message = repository.getDecryptedMessageById(messageId) ?: return
        val publisher = BotMessagePublisher(repository, chat, message, null)
        if (!bot.webhookUrl.isNullOrBlank()) {
            val answer = BotUpdateClient.deliver(
                bot,
                BotUpdates.callbackQuery(BotUpdates.nextQueryId(), callbackData, BotUpdates.user(senderId, senderUsername, senderName), chat, message)
            )
            if (answer != null) {
                publisher.publishWebhookReply(bot, answer)
                return
            }
        }
        bot.onCallbackQuery(callbackData, messageId, chat, repository)
    }

    suspend fun handleJoinGroup(botId: String, chat: Chat, repository: MessengerRepository, actor: UserAccount? = null) {
        val bot = BotRegistry.getBot(botId) ?: return
        bot.onJoinedGroup(chat, repository)
        val custom = bot as? CustomBot ?: return
        val member = repository.getGroupMemberSync(chat.id, bot.id) ?: return
        BotUpdateClient.deliver(custom, BotUpdates.membership(custom, chat, null, member, actor))
    }

    suspend fun handleLeaveGroup(
        botId: String,
        chat: Chat,
        repository: MessengerRepository,
        oldMember: GroupMember? = null,
        actor: UserAccount? = null
    ) {
        val bot = BotRegistry.getBot(botId) ?: return
        bot.onLeftGroup(chat, repository)
        val custom = bot as? CustomBot ?: return
        BotUpdateClient.deliver(custom, BotUpdates.membership(
            custom,
            chat,
            oldMember ?: GroupMember(chat.id, bot.id, bot.name),
            null,
            actor
        ))
    }

    private suspend fun dispatch(
        bot: Bot,
        message: Message,
        chat: Chat,
        repository: MessengerRepository,
        senderUsername: String?,
        replyTo: Message?,
        publisher: BotMessagePublisher,
        isTrigger: Boolean,
        isSenderAdmin: Boolean,
        receiveAll: Boolean
    ) {
        if (bot !is CustomBot) {
            if (isTrigger) bot.onMessageReceived(message.text, chat, repository)
            return
        }
        if (!bot.webhookUrl.isNullOrBlank()) {
            val reply = BotUpdateClient.deliver(bot, BotUpdates.message(chat, message, senderUsername, replyTo))
            if (reply != null) {
                publisher.publishWebhookReply(bot, reply)
                return
            }
        }
        if (isTrigger || (receiveAll && !chat.isChannel && BotCommandInvocation.parse(message.text) == null)) {
            bot.handleRoutedMessage(message.text, chat, repository, isSenderAdmin) { text, markup ->
                publisher.publish(bot, text, markup)
            }
        }
    }

    private fun memberBots(members: List<GroupMember>): List<Pair<Bot, GroupMember>> =
        BotRegistry.getAllBots().mapNotNull { bot -> members.memberFor(bot)?.let { bot to it } }

    private fun Bot.chatCommands(isAdmin: Boolean, languageCode: String = Locale.getDefault().language): List<BotCommand> =
        if (this is CustomBot) {
            getEffectiveCommandsForChat(isGroup = true, isAdmin = isAdmin, languageCode = languageCode)
                .map { BotCommand(it.command, it.description) }
        } else {
            commands
        }
}
