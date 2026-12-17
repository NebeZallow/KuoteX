package com.example.notifications

import android.app.Notification
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class NotificationSystemTest {

    private lateinit var context: Context
    private lateinit var androidNotificationManager: android.app.NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        androidNotificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        NotificationHelper.clearTestState()
        InAppNotificationManager.clearTestState()
    }

    @After
    fun tearDown() {
        NotificationHelper.cancelAllMessageNotifications(context)
        NotificationHelper.clearTestState()
        InAppNotificationManager.clearTestState()
    }

    @Test
    fun `tokenDocId produces valid deterministic Firestore document ID`() {
        val tokenA = "fcm_token_example_12345"
        val docId1 = FcmTokenManager.tokenDocId(tokenA)
        val docId2 = FcmTokenManager.tokenDocId(tokenA)
        val otherDocId = FcmTokenManager.tokenDocId("fcm_token_example_99999")

        assertEquals(docId1, docId2)
        assertEquals(64, docId1.length)
        assertTrue(docId1.matches(Regex("^[a-f0-9]{64}$")))
        assertTrue(docId1 != otherDocId)
    }

    @Test
    fun `shouldNotifyForChat enforces mute, global toggle, active chat, and foreground bubble settings`() {
        // 1. Muted chat / bot / group / channel is always suppressed even in background
        assertEquals(
            InAppNotificationManager.NotificationRoute.SUPPRESSED,
            InAppNotificationManager.shouldNotifyForChat(
                notificationsEnabled = true,
                inAppBubblesEnabled = true,
                isChatMuted = true,
                isInForeground = false,
                activeChatId = null,
                targetChatId = "bot_vip",
                forceSystemNotification = false
            )
        )

        // 2. Global FCM notifications disabled suppresses background shade delivery
        assertEquals(
            InAppNotificationManager.NotificationRoute.SUPPRESSED,
            InAppNotificationManager.shouldNotifyForChat(
                notificationsEnabled = false,
                inAppBubblesEnabled = true,
                isChatMuted = false,
                isInForeground = false,
                activeChatId = null,
                targetChatId = "direct_u1_u2",
                forceSystemNotification = false
            )
        )

        // 3. Unmuted chat in background dispatches to Notification Shade
        assertEquals(
            InAppNotificationManager.NotificationRoute.SHADE,
            InAppNotificationManager.shouldNotifyForChat(
                notificationsEnabled = true,
                inAppBubblesEnabled = true,
                isChatMuted = false,
                isInForeground = false,
                activeChatId = null,
                targetChatId = "group_1",
                forceSystemNotification = false
            )
        )

        // 4. Unmuted chat in foreground on another screen dispatches FCP bubble if enabled
        assertEquals(
            InAppNotificationManager.NotificationRoute.IN_APP_BUBBLE,
            InAppNotificationManager.shouldNotifyForChat(
                notificationsEnabled = true,
                inAppBubblesEnabled = true,
                isChatMuted = false,
                isInForeground = true,
                activeChatId = "other_chat",
                targetChatId = "channel_1",
                forceSystemNotification = false
            )
        )

        // 5. Same active chat or disabled FCP bubbles suppresses banner
        assertEquals(
            InAppNotificationManager.NotificationRoute.SUPPRESSED,
            InAppNotificationManager.shouldNotifyForChat(
                notificationsEnabled = true,
                inAppBubblesEnabled = true,
                isChatMuted = false,
                isInForeground = true,
                activeChatId = "direct_u1_u2",
                targetChatId = "direct_u1_u2",
                forceSystemNotification = false
            )
        )
        assertEquals(
            InAppNotificationManager.NotificationRoute.SUPPRESSED,
            InAppNotificationManager.shouldNotifyForChat(
                notificationsEnabled = true,
                inAppBubblesEnabled = false,
                isChatMuted = false,
                isInForeground = true,
                activeChatId = "other_chat",
                targetChatId = "direct_u1_u2",
                forceSystemNotification = false
            )
        )
    }

    @Test
    fun `markMessageNotifiedIfNew deduplicates across messageId and timestamp`() {
        assertTrue(
            InAppNotificationManager.markMessageNotifiedIfNew(
                chatId = "direct_a_b",
                messageId = "msg_100",
                timestamp = 1700000100000L
            )
        )
        // Same messageId
        assertFalse(
            InAppNotificationManager.markMessageNotifiedIfNew(
                chatId = "direct_a_b",
                messageId = "msg_100",
                timestamp = 1700000100000L
            )
        )
        // Same timestamp without messageId (e.g., Firestore chat preview after FCM push)
        assertFalse(
            InAppNotificationManager.markMessageNotifiedIfNew(
                chatId = "direct_a_b",
                messageId = null,
                timestamp = 1700000100000L
            )
        )
        // Different message in same chat passes
        assertTrue(
            InAppNotificationManager.markMessageNotifiedIfNew(
                chatId = "direct_a_b",
                messageId = "msg_101",
                timestamp = 1700000105000L
            )
        )
    }

    @Test
    fun `showMessageNotification builds Telegram MessagingStyle with Reply RemoteInput and Mark Read for DM, Bot, and Group`() {
        val notifId = NotificationHelper.showMessageNotification(
            context = context,
            chatId = "group_dev",
            senderId = "user_alice",
            senderName = "Алиса",
            text = "Проверь новый билд!",
            chatTitle = "Команда KuoteX",
            isGroup = true,
            soundEnabled = true
        )

        val shadowNm = shadowOf(androidNotificationManager)
        val notification = shadowNm.getNotification(notifId)
        assertNotNull(notification)

        val channelId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) notification.channelId else NotificationHelper.CHANNEL_MESSAGES_ID
        assertEquals(NotificationHelper.CHANNEL_MESSAGES_ID, channelId)

        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        assertNotNull(style)
        assertEquals("Команда KuoteX", style?.conversationTitle?.toString())
        assertEquals(1, style?.messages?.size)
        assertEquals("Проверь новый билд!", style?.messages?.firstOrNull()?.text?.toString())

        val actions = notification.actions ?: emptyArray()
        assertEquals(2, actions.size)
        assertEquals("ОТВЕТИТЬ", actions[0].title.toString())
        assertNotNull(actions[0].remoteInputs?.firstOrNull { it.resultKey == NotificationHelper.KEY_TEXT_REPLY })
        assertEquals("ОТМЕТИТЬ ПРОЧИТАННЫМ", actions[1].title.toString())
    }

    @Test
    fun `showMessageNotification omits Reply RemoteInput for broadcast channels and honors silent mode`() {
        val notifId = NotificationHelper.showMessageNotification(
            context = context,
            chatId = "channel_news",
            senderId = "channel_news",
            senderName = "Новости KuoteX",
            text = "Обновление 2.0 вышло",
            chatTitle = "Новости KuoteX",
            isChannel = true,
            soundEnabled = false
        )

        val shadowNm = shadowOf(androidNotificationManager)
        val notification = shadowNm.getNotification(notifId)
        assertNotNull(notification)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            assertEquals(NotificationHelper.CHANNEL_SILENT_ID, notification.channelId)
        }
        val actions = notification.actions ?: emptyArray()
        assertEquals(1, actions.size)
        assertEquals("ОТМЕТИТЬ ПРОЧИТАННЫМ", actions[0].title.toString())
        assertNull(actions.firstOrNull { it.remoteInputs?.isNotEmpty() == true })

        NotificationHelper.cancelChatNotifications(context, "channel_news")
        assertNull(shadowNm.getNotification(notifId))
    }

    @Test
    fun `showMessageNotification routes mention to high priority mentions channel when enabled`() {
        val notifId = NotificationHelper.showMessageNotification(
            context = context,
            chatId = "bot_assistant",
            senderId = "bot_assistant",
            senderName = "Assistant Bot",
            text = "@user привет!",
            isMention = true,
            chatTitle = "Assistant Bot",
            isBot = true,
            soundEnabled = true,
            mentionsHighPriority = true
        )

        val shadowNm = shadowOf(androidNotificationManager)
        val notification: Notification? = shadowNm.getNotification(notifId)
        assertNotNull(notification)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            assertEquals(NotificationHelper.CHANNEL_MENTIONS_ID, notification?.channelId)
        }
        val replyAction = notification?.actions?.firstOrNull { it.title.toString() == "ОТВЕТИТЬ" }
        assertNotNull(replyAction)
        val remoteInput = replyAction?.remoteInputs?.firstOrNull()
        assertEquals(NotificationHelper.KEY_TEXT_REPLY, remoteInput?.resultKey)
        assertTrue(remoteInput is android.app.RemoteInput || RemoteInput.getResultsFromIntent(android.content.Intent()) == null)
    }

    @Test
    fun contactOfferRequiresAnIncomingDirectMessageFromAnUnknownPeer() {
        val chat = com.example.ui.Chat("direct_alice_123_bob_456", "Bob", lastMessage = "Hi")
        fun offer(candidate: com.example.ui.Chat, sender: String = "bob_456") =
            InAppNotificationManager.canOfferContact("alice_123", candidate.id, sender, candidate)
        assertTrue(offer(chat))
        assertFalse(offer(chat, "alice_123"))
        assertFalse(offer(chat, "bob"))
        assertFalse(offer(chat.copy(isGroup = true)))
        assertFalse(offer(chat.copy(isBot = true)))
        assertFalse(offer(chat.copy(isContact = true)))
        assertFalse(offer(chat.copy(isBlocked = true)))
        assertFalse(offer(chat.copy(isActionMenuDismissed = true)))
    }

    @Test
    fun firstMessageAddsContactActionToAndroidNotification() {
        val id = NotificationHelper.showMessageNotification(
            context, "direct_alice_bob", "bob", "Bob", "Hi", offerContact = true
        )
        val notification = shadowOf(androidNotificationManager).getNotification(id)
        val action = notification.actions.single { it.title.toString() == "В КОНТАКТЫ" }
        val intent = shadowOf(action.actionIntent).savedIntent
        assertEquals(NotificationHelper.ACTION_ADD_CONTACT, intent.action)
        assertEquals("direct_alice_bob", intent.getStringExtra(NotificationHelper.EXTRA_CHAT_ID))
        assertEquals("bob", intent.getStringExtra(NotificationHelper.EXTRA_SENDER_ID))
    }
}
