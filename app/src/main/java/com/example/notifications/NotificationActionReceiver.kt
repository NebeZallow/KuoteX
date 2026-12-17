package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        val chatId = intent.getStringExtra(NotificationHelper.EXTRA_CHAT_ID)?.takeIf { it.isNotBlank() } ?: return
        val notificationId = intent.getIntExtra(NotificationHelper.EXTRA_NOTIFICATION_ID, -1)

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        InAppNotificationManager.init(appContext)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    NotificationHelper.ACTION_REPLY -> {
                        val remoteInput = RemoteInput.getResultsFromIntent(intent)
                        val replyText = remoteInput?.getCharSequence(NotificationHelper.KEY_TEXT_REPLY)?.toString()
                            ?: intent.getStringExtra(NotificationHelper.EXTRA_REPLY_TEXT)

                        if (!replyText.isNullOrBlank()) {
                            InAppNotificationManager.handleQuickReply(
                                context = appContext,
                                chatId = chatId,
                                replyText = replyText,
                                transportType = "quick_reply_notification",
                                notificationId = notificationId
                            )
                        } else if (notificationId != -1) {
                            NotificationHelper.cancelNotification(appContext, notificationId)
                        }
                    }

                    NotificationHelper.ACTION_ADD_CONTACT -> {
                        val added = InAppNotificationManager.addContactFromNotification(
                            chatId, intent.getStringExtra(NotificationHelper.EXTRA_SENDER_ID).orEmpty(),
                            intent.getStringExtra(NotificationHelper.EXTRA_SENDER_NAME).orEmpty()
                        )
                        if (added && notificationId != -1) NotificationHelper.cancelNotification(appContext, notificationId)
                        kotlinx.coroutines.withContext(Dispatchers.Main) {
                            android.widget.Toast.makeText(appContext, if (added) "Контакт добавлен"
                                else "Откройте профиль собеседника, чтобы проверить контакт",
                                android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }

                    NotificationHelper.ACTION_MARK_AS_READ -> {
                        InAppNotificationManager.handleMarkAsRead(appContext, chatId)
                        if (notificationId != -1) {
                            NotificationHelper.cancelNotification(appContext, notificationId)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("NotificationReceiver", "Error processing notification action: ${e.message}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
