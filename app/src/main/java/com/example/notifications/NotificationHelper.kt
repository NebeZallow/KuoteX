package com.example.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object NotificationHelper {

    const val CHANNEL_MESSAGES_ID = "messages_channel"
    const val CHANNEL_MESSAGES_NAME = "Личные и групповые сообщения"
    const val CHANNEL_MENTIONS_ID = "mentions_channel"
    const val CHANNEL_MENTIONS_NAME = "Упоминания и ответы"
    const val CHANNEL_SILENT_ID = "silent_messages_channel"
    const val CHANNEL_SILENT_NAME = "Беззвучные уведомления"

    const val KEY_TEXT_REPLY = "key_text_reply"
    const val ACTION_ADD_CONTACT = "com.example.notifications.ACTION_ADD_CONTACT"
    const val ACTION_REPLY = "com.example.notifications.ACTION_REPLY"
    const val ACTION_MARK_AS_READ = "com.example.notifications.ACTION_MARK_AS_READ"

    const val EXTRA_CHAT_ID = "extra_chat_id"
    const val EXTRA_SENDER_ID = "extra_sender_id"
    const val EXTRA_SENDER_NAME = "extra_sender_name"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val EXTRA_REPLY_TEXT = "extra_reply_text"

    private const val GROUP_KEY_MESSAGES = "com.example.notifications.MESSAGES_GROUP"
    private const val SUMMARY_NOTIFICATION_ID = 999
    private const val MAX_HISTORY_PER_CHAT = 6

    private data class ShadeMessageEntry(
        val senderId: String,
        val senderName: String,
        val text: String,
        val timestamp: Long,
        val avatarUrl: String?
    )

    private data class ActiveShadeChat(
        val title: String,
        val lastLine: String,
        val timestamp: Long
    )

    private val chatMessageHistory = ConcurrentHashMap<String, MutableList<ShadeMessageEntry>>()
    private val activeShadeChats = ConcurrentHashMap<String, ActiveShadeChat>()

    fun notificationIdForChat(chatId: String): Int =
        (chatId.hashCode() and 0x7FFFFFFF) % 100000 + 1000

    fun initNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val messagesChannel = NotificationChannel(
                CHANNEL_MESSAGES_ID,
                CHANNEL_MESSAGES_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Уведомления о новых сообщениях в чатах, ботах и группах"
                enableLights(true)
                lightColor = Color.CYAN
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 150, 100, 150)
                setShowBadge(true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setAllowBubbles(true)
                }
            }

            val mentionsChannel = NotificationChannel(
                CHANNEL_MENTIONS_ID,
                CHANNEL_MENTIONS_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Срочные уведомления об упоминаниях (@username) и ответах"
                enableLights(true)
                lightColor = Color.MAGENTA
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 250, 120, 250)
                setShowBadge(true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setAllowBubbles(true)
                }
            }

            val silentChannel = NotificationChannel(
                CHANNEL_SILENT_ID,
                CHANNEL_SILENT_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Уведомления на шторке без звука и вибрации"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setAllowBubbles(true)
                }
            }

            notificationManager.createNotificationChannels(
                listOf(messagesChannel, mentionsChannel, silentChannel)
            )
        }
    }

    fun showMessageNotification(
        context: Context,
        chatId: String,
        senderId: String,
        senderName: String,
        text: String,
        isMention: Boolean = false,
        chatTitle: String? = null,
        senderAvatarUrl: String? = null,
        isGroup: Boolean = false,
        isChannel: Boolean = false,
        isBot: Boolean = false,
        soundEnabled: Boolean = true,
        mentionsHighPriority: Boolean = true,
        timestamp: Long = System.currentTimeMillis(),
        offerContact: Boolean = false
    ): Int {
        initNotificationChannels(context)

        val notificationId = notificationIdForChat(chatId)
        val effectiveTimestamp = if (timestamp > 0L) timestamp else System.currentTimeMillis()

        // Track per-chat message history for Telegram-style MessagingStyle stacking
        val historyList = chatMessageHistory.getOrPut(chatId) { mutableListOf() }
        synchronized(historyList) {
            historyList.add(
                ShadeMessageEntry(
                    senderId = senderId,
                    senderName = senderName,
                    text = text,
                    timestamp = effectiveTimestamp,
                    avatarUrl = senderAvatarUrl
                )
            )
            while (historyList.size > MAX_HISTORY_PER_CHAT) {
                historyList.removeAt(0)
            }
        }

        val entriesSnapshot = synchronized(historyList) { historyList.toList() }

        // 1. PendingIntent to open Chat in MainActivity
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("OPEN_CHAT_ID", chatId)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 2. Direct Reply Action with RemoteInput (disabled only for read-only broadcast channels)
        val replyPendingIntent = buildReplyPendingIntent(context, chatId, senderId, senderName, notificationId)
        val replyAction = if (!isChannel) {
            val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
                .setLabel("Ответить...")
                .build()
            NotificationCompat.Action.Builder(
                android.R.drawable.ic_menu_send,
                "ОТВЕТИТЬ",
                replyPendingIntent
            )
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(true)
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                .build()
        } else {
            null
        }

        // 3. Mark As Read Action ("ОТМЕТИТЬ ПРОЧИТАННЫМ")
        val markReadPendingIntent = buildMarkReadPendingIntent(context, chatId, notificationId)
        val markReadAction = NotificationCompat.Action.Builder(
            android.R.drawable.checkbox_on_background,
            "ОТМЕТИТЬ ПРОЧИТАННЫМ",
            markReadPendingIntent
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .build()

        val isGroupOrChannel = isGroup || isChannel
        val cleanChatTitle = chatTitle?.takeIf { it.isNotBlank() }
        val displayTitle = when {
            isGroupOrChannel && cleanChatTitle != null -> cleanChatTitle
            isBot && cleanChatTitle != null -> cleanChatTitle
            else -> senderName
        }

        val largeAvatar = loadAvatarBitmap(
            context = context,
            avatarUrl = senderAvatarUrl,
            fallbackName = displayTitle,
            isGroup = isGroupOrChannel
        )

        val mePerson = Person.Builder()
            .setName("Вы")
            .setKey("me")
            .build()

        val messagingStyle = NotificationCompat.MessagingStyle(mePerson)
        if (isGroupOrChannel && cleanChatTitle != null) {
            messagingStyle.setConversationTitle(cleanChatTitle)
        }
        messagingStyle.setGroupConversation(isGroup && !isChannel)
        for (entry in entriesSnapshot) {
            val entryAvatar = loadAvatarBitmap(
                context = context,
                avatarUrl = entry.avatarUrl,
                fallbackName = entry.senderName,
                isGroup = false
            )
            val person = Person.Builder()
                .setName(entry.senderName)
                .setKey(entry.senderId)
                .setIcon(IconCompat.createWithBitmap(entryAvatar))
                .build()
            messagingStyle.addMessage(entry.text, entry.timestamp, person)
        }

        val smallIconRes = try {
            val resId = context.resources.getIdentifier("ic_notification_kuotex", "drawable", context.packageName)
            if (resId != 0) resId else android.R.drawable.ic_dialog_info
        } catch (_: Exception) {
            android.R.drawable.ic_dialog_info
        }

        val useMentionChannel = soundEnabled && isMention && mentionsHighPriority
        val channelId = when {
            !soundEnabled -> CHANNEL_SILENT_ID
            useMentionChannel -> CHANNEL_MENTIONS_ID
            else -> CHANNEL_MESSAGES_ID
        }

        val summaryPreview = if (isGroupOrChannel && cleanChatTitle != null) "$senderName: $text" else text
        activeShadeChats[chatId] = ActiveShadeChat(
            title = displayTitle,
            lastLine = summaryPreview,
            timestamp = effectiveTimestamp
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(smallIconRes)
            .setLargeIcon(largeAvatar)
            .setContentTitle(displayTitle)
            .setContentText(summaryPreview)
            .setStyle(messagingStyle)
            .setWhen(effectiveTimestamp)
            .setShowWhen(true)
            .setNumber(entriesSnapshot.size)
            .setPriority(
                when {
                    !soundEnabled -> NotificationCompat.PRIORITY_LOW
                    useMentionChannel -> NotificationCompat.PRIORITY_MAX
                    else -> NotificationCompat.PRIORITY_HIGH
                }
            )
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY_MESSAGES)
            .setContentIntent(contentPendingIntent)
            .apply {
                if (replyAction != null) addAction(replyAction)
                if (offerContact && chatId.startsWith("direct_") && !isGroup && !isChannel && !isBot) {
                    val intent = Intent(context, NotificationActionReceiver::class.java).apply {
                        action = ACTION_ADD_CONTACT
                        putExtra(EXTRA_CHAT_ID, chatId)
                        putExtra(EXTRA_SENDER_ID, senderId)
                        putExtra(EXTRA_SENDER_NAME, senderName)
                        putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                    }
                    val pending = PendingIntent.getBroadcast(context, notificationId * 10 + 3, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    addAction(NotificationCompat.Action.Builder(android.R.drawable.ic_menu_add,
                        "В КОНТАКТЫ", pending).setAuthenticationRequired(true).build())
                }
            }
            .addAction(markReadAction)
            .setColor(if (isMention) Color.rgb(255, 179, 0) else Color.rgb(0, 195, 255))

        if (soundEnabled) {
            builder.setDefaults(NotificationCompat.DEFAULT_ALL)
        } else {
            builder.setSilent(true)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setBubbleMetadata(
                NotificationCompat.BubbleMetadata.Builder(
                    contentPendingIntent,
                    IconCompat.createWithResource(context, smallIconRes)
                )
                    .setDesiredHeight(600)
                    .setAutoExpandBubble(false)
                    .setSuppressNotification(false)
                    .build()
            )
        }

        try {
            val notificationManager = NotificationManagerCompat.from(context)
            notificationManager.notify(notificationId, builder.build())
            postSummaryIfNeeded(context, notificationManager, smallIconRes, channelId, soundEnabled)
        } catch (e: SecurityException) {
            Log.e("NotificationHelper", "Permission missing for notification: ${e.message}")
        } catch (e: Exception) {
            Log.e("NotificationHelper", "Failed to show notification: ${e.message}")
        }

        return notificationId
    }

    internal fun buildReplyPendingIntent(
        context: Context,
        chatId: String,
        senderId: String,
        senderName: String,
        notificationId: Int
    ): PendingIntent {
        val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_REPLY
            putExtra(EXTRA_CHAT_ID, chatId)
            putExtra(EXTRA_SENDER_ID, senderId)
            putExtra(EXTRA_SENDER_NAME, senderName)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context, notificationId * 10 + 1, replyIntent, flags)
    }

    internal fun buildMarkReadPendingIntent(
        context: Context,
        chatId: String,
        notificationId: Int
    ): PendingIntent {
        val markReadIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_MARK_AS_READ
            putExtra(EXTRA_CHAT_ID, chatId)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        return PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 2,
            markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun postSummaryIfNeeded(
        context: Context,
        notificationManager: NotificationManagerCompat,
        smallIconRes: Int,
        channelId: String,
        soundEnabled: Boolean
    ) {
        val chats = activeShadeChats.values.sortedByDescending { it.timestamp }
        if (chats.size <= 1) return

        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle("KuoteX (${chats.size} чатов)")
        chats.take(5).forEach { entry ->
            inboxStyle.addLine("${entry.title}: ${entry.lastLine}")
        }
        val summaryBuilder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(smallIconRes)
            .setContentTitle("KuoteX")
            .setContentText("Новые сообщения в ${chats.size} чатах")
            .setStyle(inboxStyle)
            .setGroup(GROUP_KEY_MESSAGES)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(!soundEnabled)

        runCatching {
            notificationManager.notify(SUMMARY_NOTIFICATION_ID, summaryBuilder.build())
        }
    }

    private fun loadAvatarBitmap(
        context: Context,
        avatarUrl: String?,
        fallbackName: String,
        isGroup: Boolean
    ): Bitmap {
        if (!avatarUrl.isNullOrBlank()) {
            runCatching {
                when {
                    avatarUrl.startsWith("/") -> {
                        val file = File(avatarUrl)
                        if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
                    }
                    avatarUrl.startsWith("file://") -> {
                        val path = Uri.parse(avatarUrl).path
                        if (!path.isNullOrBlank()) BitmapFactory.decodeFile(path) else null
                    }
                    avatarUrl.startsWith("content://") -> {
                        context.contentResolver.openInputStream(Uri.parse(avatarUrl))?.use { stream ->
                            BitmapFactory.decodeStream(stream)
                        }
                    }
                    else -> null
                }
            }.getOrNull()?.let { decoded ->
                return cropCircularBitmap(decoded, 140)
            }
        }
        return createAvatarBitmap(name = fallbackName, isGroup = isGroup)
    }

    private fun cropCircularBitmap(source: Bitmap, size: Int): Bitmap {
        val scaled = Bitmap.createScaledBitmap(source, size, size, true)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val shader = android.graphics.BitmapShader(
            scaled,
            android.graphics.Shader.TileMode.CLAMP,
            android.graphics.Shader.TileMode.CLAMP
        )
        paint.shader = shader
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        return output
    }

    private fun createAvatarBitmap(name: String, isGroup: Boolean = false): Bitmap {
        val size = 140
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val palette = if (isGroup) {
            listOf(
                Color.rgb(41, 128, 185),
                Color.rgb(142, 68, 173),
                Color.rgb(39, 174, 96),
                Color.rgb(211, 84, 0),
                Color.rgb(192, 57, 43)
            )
        } else {
            listOf(
                Color.rgb(52, 152, 219),
                Color.rgb(155, 89, 182),
                Color.rgb(46, 204, 113),
                Color.rgb(230, 126, 34),
                Color.rgb(231, 76, 60)
            )
        }
        val bgColor = palette[(name.hashCode() and 0x7FFFFFFF) % palette.size]

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 52f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        val initials = name.trim().split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
            .joinToString("")
            .ifEmpty { if (isGroup) "G" else "U" }

        val yPos = (size / 2f - (textPaint.descent() + textPaint.ascent()) / 2)
        canvas.drawText(initials, size / 2f, yPos, textPaint)
        return bitmap
    }

    fun cancelNotification(context: Context, notificationId: Int) {
        try {
            val matchingChatIds = activeShadeChats.keys.filter { notificationIdForChat(it) == notificationId }
            matchingChatIds.forEach {
                chatMessageHistory.remove(it)
                activeShadeChats.remove(it)
            }
            val notificationManager = NotificationManagerCompat.from(context)
            notificationManager.cancel(notificationId)
            if (activeShadeChats.isEmpty()) {
                notificationManager.cancel(SUMMARY_NOTIFICATION_ID)
            }
        } catch (e: Exception) {
            Log.e("NotificationHelper", "Failed to cancel notification: ${e.message}")
        }
    }

    fun cancelChatNotifications(context: Context, chatId: String) {
        chatMessageHistory.remove(chatId)
        activeShadeChats.remove(chatId)
        val notificationId = notificationIdForChat(chatId)
        try {
            val notificationManager = NotificationManagerCompat.from(context)
            notificationManager.cancel(notificationId)
            if (activeShadeChats.isEmpty()) {
                notificationManager.cancel(SUMMARY_NOTIFICATION_ID)
            }
        } catch (e: Exception) {
            Log.e("NotificationHelper", "Failed to cancel chat notification: ${e.message}")
        }
    }

    fun cancelAllMessageNotifications(context: Context) {
        val chatIds = activeShadeChats.keys.toList()
        chatMessageHistory.clear()
        activeShadeChats.clear()
        runCatching {
            val notificationManager = NotificationManagerCompat.from(context)
            chatIds.forEach { notificationManager.cancel(notificationIdForChat(it)) }
            notificationManager.cancel(SUMMARY_NOTIFICATION_ID)
        }
    }

    internal fun clearTestState() {
        chatMessageHistory.clear()
        activeShadeChats.clear()
    }
}
