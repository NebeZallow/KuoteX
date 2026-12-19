package com.example.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.data.UserPreferencesRepository
import com.example.data.dataStore
import com.example.data.safeCurrentFirebaseUser
import com.example.data.story.StoryRepository
import com.example.ui.authorKey
import com.example.ui.storyPrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await

internal suspend fun notifyStory(context: Context, data: Map<String, String>) {
    val uid = safeCurrentFirebaseUser()?.uid ?: return
    if (uid != data["recipient_id"]) return
    val id = data["story_id"] ?: return
    val story = StoryRepository().loadActive(id) ?: return
    if (data["type"] == "story_reaction") {
        val actor = data["actor_id"]?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,128}")) } ?: return
        if (actor == uid || story.ownerType != "profile" || story.owner != uid) return
        val db = com.example.data.FirestoreClientProvider.getFirestoreOrNull() ?: return
        val reaction = db.collection("stories").document(id).collection("reactions").document(actor)
            .get(com.google.firebase.firestore.Source.SERVER).await()
        val emoji = reaction.getString("emoji") ?: return
        val name = com.example.data.FirestoreUserDirectory.findByUid(actor)?.displayName ?: "Пользователь"
        postStoryAlert(context, uid, story, name, "$emoji на вашу историю", "reaction:$actor:$id:$emoji")
    } else showStoryAlert(context, uid, story)
}

private val alertsLock = Any()

internal suspend fun showStoryAlert(context: Context, uid: String, story: com.example.data.story.StoryRecord) {
    val id = story.id
    val prefs = storyPrefs(context, uid)
    if (story.expiresAt <= System.currentTimeMillis()) return
    if (safeCurrentFirebaseUser()?.uid != uid || uid == story.owner || uid == story.publisherId) return
    if (story.authorKey() !in prefs.getStringSet("subscriptions", emptySet()).orEmpty() ||
        story.authorKey() in prefs.getStringSet("disabled", emptySet()).orEmpty() ||
        story.authorKey() in prefs.getStringSet("hidden", emptySet()).orEmpty() ||
        id in prefs.getStringSet("viewed", emptySet()).orEmpty()) return
    postStoryAlert(context, uid, story, story.ownerName,
        if (story.ownerType == "channel") "Новая история в канале" else "Опубликовал(а) историю", id)
}

private suspend fun postStoryAlert(context: Context, uid: String, story: com.example.data.story.StoryRecord,
                                   title: String, body: String, eventId: String) {
    val id = story.id
    val prefs = storyPrefs(context, uid)
    val manager = context.getSystemService(NotificationManager::class.java)
    if (!manager.areNotificationsEnabled() || !UserPreferencesRepository(context.dataStore).notificationsEnabled.first()) return
    if (safeCurrentFirebaseUser()?.uid != uid) return
    // Both the live listener and FCM can deliver the same story on the same device.
    synchronized(alertsLock) {
        val previous = prefs.getString("alertIds", "").orEmpty().split(',').filter { it.isNotEmpty() }
        if (eventId in previous) return
        prefs.edit().putString("alertIds", (previous.takeLast(199) + eventId).joinToString(",")).apply()
    }
    val channel = "kuotex_stories"
    if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
        NotificationChannel(channel, "Истории", NotificationManager.IMPORTANCE_HIGH)
    )
    val intent = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra("OPEN_STORY_ID", id).setAction("com.example.STORY.$id")
    val pending = PendingIntent.getActivity(context, 0, intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val icon = com.example.R.drawable.ic_notification_kuotex
    val avatar = android.graphics.Bitmap.createBitmap(108, 108, android.graphics.Bitmap.Config.ARGB_8888)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val canvas = android.graphics.Canvas(avatar)
    paint.color = 0xFF329FE7.toInt()
    canvas.drawCircle(54f, 54f, 54f, paint)
    paint.color = android.graphics.Color.WHITE
    paint.textSize = 46f
    paint.textAlign = android.graphics.Paint.Align.CENTER
    canvas.drawText(title.take(1).uppercase(), 54f, 54f - (paint.ascent() + paint.descent()) / 2, paint)
    val notification = NotificationCompat.Builder(context, channel)
        .setLargeIcon(avatar)
        .setSmallIcon(icon)
        .setContentTitle(title)
        .setContentText(body)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setContentIntent(pending).setAutoCancel(true).setOnlyAlertOnce(true)
        .setTimeoutAfter((story.expiresAt - System.currentTimeMillis()).coerceAtLeast(1L))
        .build()
    manager.notify("stories:$uid:${story.authorKey()}", 1, notification)
}
