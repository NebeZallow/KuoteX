package com.example.ui.botapi

import com.example.data.BotGameMessage
import com.example.data.MessengerRepository
import com.example.ui.Chat
import com.example.ui.GroupMember
import com.example.ui.Message
import com.example.ui.channel.ChannelCustomizationManager
import com.example.ui.channel.ChannelDiscussionFirestoreSync
import com.example.ui.channel.ChannelPostCommentEntity
import com.example.utils.MessageSanitizer
import java.util.UUID
import kotlinx.coroutines.flow.firstOrNull
import org.json.JSONObject

internal class BotMessagePublisher(
    private val repository: MessengerRepository,
    private val chat: Chat,
    private val inbound: Message,
    private val discussionComment: ChannelPostCommentEntity?
) {
    suspend fun publishWebhookReply(bot: CustomBot, response: String) {
        if (response.isBlank()) return
        val payload = BotUpdates.parseResponse(response)
        if (payload == null) {
            publish(bot, response)
            return
        }
        if (payload.optString("method").isBlank()) {
            val text = payload.optString("text")
            if (text.isNotBlank()) publish(bot, text, payload.optJSONObject("reply_markup")?.toString())
            return
        }
        val target = payload.optString("chat_id")
        if (target.isNotBlank() && target != chat.id && target != BotUpdates.chatId(chat).toString()) return
        val markup = payload.optJSONObject("reply_markup")?.toString()
        when (payload.optString("method")) {
            "sendGame" -> {
                val game = bot.games.firstOrNull {
                    it.shortName.equals(payload.optString("game_short_name"), ignoreCase = true)
                } ?: return
                publish(bot, game.title, markup, BotGameMessage.fromGame(bot.id, game))
            }
            "sendMessage", "" -> {
                val text = payload.optString("text")
                if (text.isNotBlank()) publish(bot, text, markup)
            }
        }
    }

    suspend fun publish(bot: CustomBot, text: String, buttonsData: String? = null, game: BotGameMessage? = null) {
        if (!canPublish(bot)) return
        val cleanText = MessageSanitizer.sanitize(text).take(4096)
        if (cleanText.isBlank()) return
        val msg = Message(
            id = UUID.randomUUID().toString(),
            chatId = chat.id,
            senderId = "bot_${bot.id}",
            senderIdentityId = "bot_${bot.id}",
            senderDisplayName = bot.name,
            senderAvatarUrl = bot.botPicUri,
            text = cleanText,
            replyToMessageId = inbound.id.takeIf { discussionComment == null || discussionComment.mirroredGroupReplyId != null },
            replyToMessageText = inbound.text.take(90),
            isDelivered = true,
            mediaType = BotGameMessage.MEDIA_TYPE.takeIf { game != null },
            documentData = game?.toJson(),
            buttonsData = buttonsData
        )
        if (discussionComment != null) {
            publishComment(msg, discussionComment, bot)
        } else {
            repository.insertMessageAndUpdateChat(msg, cleanText, bot.name)
            if (chat.isChannel) mirrorChannelPost(msg, bot)
        }
    }

    private suspend fun canPublish(bot: CustomBot): Boolean {
        if (!chat.isGroup && !chat.isChannel) return chat.isBot && chat.id.equals(bot.id, ignoreCase = true)
        val member = repository.getGroupMembers(chat.id).firstOrNull().orEmpty().memberFor(bot)
        if (chat.isChannel) return member != null && member.isBotAdmin && member.canPostMessages
        if (member?.canSendMessages == true && bot.allowGroups) return true
        if (member == null && bot.allowGroups && bot.readExtendedConfig().guestChatMode &&
            discussionComment == null && bot.matchesMention(inbound.text)
        ) return true
        val channelId = discussionComment?.channelId ?: return false
        val channelMember = repository.getGroupMembers(channelId).firstOrNull().orEmpty().memberFor(bot)
        return member != null && channelMember?.isBotAdmin == true
    }

    private suspend fun publishComment(msg: Message, parentComment: ChannelPostCommentEntity, bot: CustomBot) {
        val groupId = parentComment.mirroredGroupId
        if (groupId != null && groupId == chat.id) {
            repository.insertMessageAndUpdateChat(msg, msg.text, bot.name)
            ChannelDiscussionFirestoreSync.syncMirroredGroupMessage(groupId, msg, msg.text)
        }
        val comment = ChannelPostCommentEntity(
            id = msg.id,
            channelId = parentComment.channelId,
            postId = parentComment.postId,
            senderId = msg.senderId,
            senderName = bot.name,
            senderAvatarUrl = bot.botPicUri,
            text = msg.text,
            mediaType = msg.mediaType,
            documentData = msg.documentData,
            replyToCommentId = parentComment.id,
            replyToAuthorName = parentComment.senderName,
            replyToSnippet = parentComment.text.take(80),
            mirroredGroupId = groupId,
            mirroredGroupPostId = parentComment.mirroredGroupPostId,
            mirroredGroupReplyId = msg.id.takeIf { groupId == chat.id }
        )
        repository.insertPostComment(comment)
        val count = repository.getCommentCountSync(comment.channelId, comment.postId)
        val post = repository.getMessageById(comment.postId)
        val newCount = maxOf((post?.commentCount ?: 0) + 1, count)
        repository.updateMessageCommentCount(comment.postId, newCount)
        ChannelDiscussionFirestoreSync.syncPostComment(comment, newCount, comment.mirroredGroupPostId)
    }

    private suspend fun mirrorChannelPost(msg: Message, bot: CustomBot) {
        val groupId = chat.linkedDiscussionGroupId?.takeIf { it.isNotBlank() }
            ?: ChannelCustomizationManager.getCustomization(chat.id).discussionChatId ?: return
        val group = repository.getChatById(groupId)?.takeIf { it.isGroup && !it.isChannel } ?: return
        val mirror = msg.copy(id = UUID.randomUUID().toString(), chatId = group.id, isPinned = true,
            replyToMessageId = null, replyToMessageText = null)
        repository.insertMessageAndUpdateChat(mirror, mirror.text, bot.name)
        repository.updatePinnedMessage(group.id, mirror.id)
        repository.updateMirroredGroupMessageId(msg.id, mirror.id)
        ChannelDiscussionFirestoreSync.syncMirroredGroupMessage(group.id, mirror, mirror.text)
    }
}

internal val GroupMember.isBotAdmin: Boolean
    get() = role == "creator" || role == "admin" || isAdmin

internal fun List<GroupMember>.memberFor(bot: Bot): GroupMember? = firstOrNull {
    it.userId.equals(bot.id, ignoreCase = true) || it.userId.equals("bot_${bot.id}", ignoreCase = true)
}
