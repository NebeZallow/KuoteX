package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.AvatarStorageManager
import com.example.data.EntityType
import com.example.data.ProfilePhotos
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.ui.channel.ChannelCustomizationManager
import com.example.ui.contacts.rememberContactPhoto

@Composable
internal fun rememberAccountPhotos(
    uid: String,
    current: String? = null,
    album: ProfilePhotos.Album = ProfilePhotos.Album.AVATAR,
    thumbnail: Boolean = false
): List<String> = key(uid, album, thumbnail, LocalActiveAccount.current?.id) {
    val context = LocalContext.current
    val owner = LocalActiveAccount.current?.id == uid
    val cached = remember(current, owner) {
        if (owner && album == ProfilePhotos.Album.AVATAR) AvatarStorageManager.getUserAvatarList(context, uid, current)
        else emptyList()
    }
    val photos by remember(uid, album, thumbnail) {
        ProfilePhotos.observeAlbum(uid, album, if (thumbnail) 1 else 30)
    }.collectAsStateWithLifecycle(initialValue = null)
    remember(photos, cached) {
        val urls = photos?.takeUnless { it.isEmpty() && owner } ?: cached
        urls.map { ProfilePhotos.model(context, it) }
    }
}

@Composable
internal fun rememberChatPhoto(chatId: String, isGroup: Boolean, current: String?): String? = key(chatId, isGroup, LocalActiveAccount.current?.id) {
    val context = LocalContext.current
    val remote by remember { ProfilePhotos.observeChat(chatId) }
        .collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(remote) {
        remote?.takeIf { it.isNotBlank() }?.let { ChannelCustomizationManager.updateAvatar(chatId, it) }
    }
    remember(current, remote) {
        if (remote == "") null
        else AvatarStorageManager.getAvatar(context, if (isGroup) EntityType.GROUP else EntityType.CHANNEL,
            chatId, remote ?: current).ifBlank { null }
    }
}

@Composable
internal fun rememberChatAvatar(chat: Chat): String? {
    if (chat.isBot || chat.isSecret || chat.id == "saved_messages") return null
    if (chat.isGroup || chat.isChannel) {
        val current = remember(chat.id) { ChannelCustomizationManager.getCustomization(chat.id).avatarUrl }
        return rememberChatPhoto(chat.id, chat.isGroup && !chat.isChannel, current)
    }
    val account = LocalActiveAccount.current ?: return null
    val uid = if (chat.id.startsWith("direct_")) {
        FirestoreChatRepositoryImpl.resolveOtherUserId(chat.id, account.id) ?: return null
    } else chat.id
    val localAvatar = if (chat.isContact) rememberContactPhoto(uid) else null
    return localAvatar ?: rememberAccountPhotos(uid, thumbnail = true).firstOrNull()
}

@Composable
internal fun ProfileInitials(name: String, modifier: Modifier = Modifier, large: Boolean = false) {
    Box(
        modifier.background(remember(name) { portraitBrush(name) }),
        contentAlignment = Alignment.Center
    ) {
        Text(name.trim().take(1).uppercase().ifEmpty { "?" }, color = Color.White,
            fontSize = if (large) 54.sp else 18.sp)
    }
}

@Composable
internal fun ProfilePublications(photos: List<String>, archive: Boolean = false) {
    var selected by remember(photos) { mutableIntStateOf(-1) }
    if (selected in photos.indices) {
        AvatarViewerDialog(avatars = photos, initialPage = selected, onDismiss = { selected = -1 })
    }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (archive || photos.isEmpty()) {
            Text(if (archive) "Архив пуст" else "Публикаций пока нет",
                Modifier.align(Alignment.CenterHorizontally).padding(vertical = 24.dp),
                color = Color.LightGray, style = MaterialTheme.typography.bodyMedium)
        } else {
            photos.chunked(3).forEachIndexed { row, items ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items.forEachIndexed { col, photo ->
                        AsyncImage(model = photo, contentDescription = "Публикация", contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).aspectRatio(1f).clickable { selected = row * 3 + col })
                    }
                    repeat(3 - items.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
internal fun rememberAvatarVideos(owner: String): Map<String, String> =
    key(owner, LocalActiveAccount.current?.id) {
        val context = LocalContext.current
        val videos by remember { ProfilePhotos.avatarVideos(owner) }
            .collectAsStateWithLifecycle(initialValue = emptyMap())
        videos.mapKeys { ProfilePhotos.model(context, it.key) }
    }
