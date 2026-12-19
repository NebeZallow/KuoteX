package com.example.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavController
import coil.compose.AsyncImage
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FirestoreClientProvider
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.data.story.StoryRecord
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await

internal fun storyPrefs(context: Context, uid: String) =
    context.getSharedPreferences("stories_$uid", Context.MODE_PRIVATE)

internal fun StoryRecord.authorKey() = "$ownerType:$owner"

internal fun storyRecipients(uid: String, contacts: Set<String>, chats: List<Chat>,
                             enabled: Set<String>, disabled: Set<String>): Set<String> {
    val defaults = contacts.mapTo(mutableSetOf()) { "profile:$it" }
    val excluded = mutableSetOf("profile:$uid")
    chats.forEach { chat ->
        if (chat.isChannel) {
            val key = "channel:${chat.id}"
            if (!chat.isMuted) defaults.add(key)
            if (chat.isBlocked) excluded.add(key)
        } else if (!chat.isGroup && !chat.isSecret) {
            val peer = FirestoreChatRepositoryImpl.resolveOtherUserId(chat.id, uid) ?: return@forEach
            val key = "profile:$peer"
            if (chat.isMuted) defaults.remove(key)
            if (chat.isBlocked) excluded.add(key)
        }
    }
    return (enabled + defaults - excluded - disabled).take(5000).toSet()
}

internal class StorySettings(
    val prefs: SharedPreferences, val owners: Set<String>, val hidden: Set<String>, val viewed: Set<String>
) {
    private fun change(field: String, key: String, value: Boolean) {
        val previous = prefs.getStringSet(field, emptySet()).orEmpty()
        val updated = if (value) previous + key else previous - key
        prefs.edit().putStringSet(field, updated).apply()
    }

    fun notify(key: String, enabled: Boolean) {
        change("enabled", key, enabled)
        change("disabled", key, !enabled)
    }

    fun hide(key: String, hidden: Boolean) = change("hidden", key, hidden)
    fun mark(id: String) = change("viewed", id, true)
}

@Composable
internal fun rememberStorySettings(vm: AppViewModel): StorySettings {
    val uid by vm.signedInUid.collectAsStateWithLifecycle()
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val chats by vm.chats.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember(uid) { storyPrefs(context, uid.orEmpty()) }
    var version by remember(prefs) { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> version++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return remember(prefs, contacts, chats, version) {
        fun list(field: String) = prefs.getStringSet(field, emptySet()).orEmpty()
        val owners = storyRecipients(uid.orEmpty(), contacts.filter { it.isRegistered }.map { it.id }.toSet(),
            chats, list("enabled"), list("disabled"))
        StorySettings(prefs, owners, list("hidden"), list("viewed"))
    }
}

@Composable
internal fun StorySubscriptionSync(vm: AppViewModel) {
    val uid by vm.signedInUid.collectAsStateWithLifecycle()
    val user = uid ?: return
    val settings = rememberStorySettings(vm)
    val owners = settings.owners - settings.hidden
    val context = LocalContext.current
    val feed by vm.storyFeed.collectAsStateWithLifecycle()
    val opened = remember(user) { System.currentTimeMillis() }
    val handled = remember(user) { mutableSetOf<String>() }
    LaunchedEffect(user, owners) {
        settings.prefs.edit().putStringSet("subscriptions", owners).apply()
        delay(800)
        if (vm.signedInUid.value != user) return@LaunchedEffect
        try {
            FirestoreClientProvider.getFirestoreOrNull()?.collection("storySubscriptions")
                ?.document(user)?.set(mapOf("owners" to owners.sorted()))?.await()
        } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
            android.util.Log.w("StorySubscriptions", "Cannot sync subscriptions", e)
        }
    }
    LaunchedEffect(user, feed, owners) {
        for (story in feed) {
            if (story.createdAt < opened || story.isViewed || story.authorKey() !in owners ||
                story.id in handled || story.owner == user || story.publisherId == user) continue
            com.example.notifications.showStoryAlert(context, user, story)
            handled.add(story.id)
        }
    }
}

@Composable
internal fun StoryPreferenceRow(vm: AppViewModel, author: String) {
    val settings = rememberStorySettings(vm)
    val active = author in settings.owners && author !in settings.hidden
    Surface(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (active) Icons.Default.Notifications else Icons.Default.NotificationsOff,
                    null, tint = MaterialTheme.colorScheme.primary)
                Text("Уведомления об историях", Modifier.weight(1f).padding(horizontal = 12.dp))
                Switch(active, { enabled ->
                    if (enabled) settings.hide(author, false)
                    settings.notify(author, enabled)
                })
            }
            if (author in settings.hidden) TextButton({ settings.hide(author, false) }) {
                Text("Вернуть истории в ленту")
            }
        }
    }
}

@Composable
internal fun StoryAlbums(vm: AppViewModel, nav: NavController, owner: String, type: String) {
    val user by vm.signedInUid.collectAsStateWithLifecycle()
    val uid = user ?: return
    val stories by remember(owner, type, uid) {
        vm.storyRepository.profileStories(owner, type, uid)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    if (stories.isEmpty()) return
    val settings = rememberStorySettings(vm)
    var selected by remember(owner, uid) { mutableStateOf<StoryRecord?>(null) }
    val albums = stories.groupBy { it.album }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text("Истории", color = MaterialTheme.colorScheme.primary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(albums.keys.toList(), key = { "album:$it" }) { name ->
                val frames = albums.getValue(name)
                val cover = frames.first()
                Column(Modifier.width(100.dp).clip(RoundedCornerShape(12.dp)).clickable {
                    selected = frames.lastOrNull { it.id !in settings.viewed } ?: frames.last()
                }) {
                    Box(Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(12.dp))
                        .background(storyBackground), contentAlignment = Alignment.Center) {
                        if (cover.mediaType == "photo") AsyncImage(cover.mediaUrl, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                        else Text(cover.caption.ifBlank { "▶" }, Modifier.padding(8.dp), color = Color.White, maxLines = 4)
                        Text(frames.size.toString(), Modifier.align(Alignment.TopEnd).padding(6.dp)
                            .background(Color.Black.copy(.4f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp), color = Color.White)
                    }
                    Text(name.ifBlank { "Все истории" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    selected?.let { entry ->
        StoryPlayback(vm, nav, entry, albums[entry.album].orEmpty(), settings) { selected = null }
    }
}
