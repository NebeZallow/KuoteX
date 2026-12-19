package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddReaction
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import java.util.UUID

/**
 * Full-screen story editor used by both a personal profile and a channel.
 * The media picker deliberately lives here so the caller can open it from a
 * profile icon, a channel header, or the stories row without duplicating state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryComposerSheet(
    viewModel: AppViewModel,
    ownerId: String,
    ownerType: String = "profile",
    ownerName: String,
    ownerAvatar: String? = null,
    canPublish: Boolean = true,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val account by viewModel.activeAccount.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val isOwner = account?.id == ownerId
    val mayPublish = isOwner || (ownerType == "channel" && canPublish)
    var mediaUri by rememberSaveable(ownerId) { mutableStateOf<Uri?>(null) }
    var mediaType by rememberSaveable(ownerId) { mutableStateOf("text") }
    var musicUri by rememberSaveable(ownerId) { mutableStateOf<Uri?>(null) }
    var caption by rememberSaveable(ownerId) { mutableStateOf("") }
    var privacy by rememberSaveable(ownerId) { mutableStateOf(TelegramStoryAudience.EVERYONE) }
    var durationHours by rememberSaveable(ownerId) { mutableStateOf(24) }
    var oneView by rememberSaveable(ownerId) { mutableStateOf(false) }
    var allowScreenshots by rememberSaveable(ownerId) { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showDuration by remember { mutableStateOf(false) }
    var showCaption by remember { mutableStateOf(false) }
    var showStickers by remember { mutableStateOf(false) }
    var showSelectedAudience by remember { mutableStateOf(false) }
    val stickers = remember { mutableStateListOf<String>() }
    val selectedAudienceIds = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) {
            mediaUri = picked
            mediaType = context.contentResolver.getType(picked)?.let { if (it.startsWith("video/")) "video" else "photo" } ?: "photo"
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { picked -> musicUri = picked }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (ownerType == "channel") "История канала" else "Новая история") },
            navigationIcon = { IconButton(onClick = onDismiss, enabled = !busy) { Icon(Icons.Filled.Close, "Закрыть") } },
            actions = {
                TextButton(enabled = mayPublish && !busy && (mediaUri != null || caption.isNotBlank()), onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        val uploadedUrl = try {
                            mediaUri?.let { uri ->
                                withContext(Dispatchers.IO) {
                                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                                    val path = "stories/$ownerId/${UUID.randomUUID()}"
                                    val ref = FirebaseStorage.getInstance().reference.child(path)
                                    ref.putFile(uri, StorageMetadata.Builder().setContentType(mime).build()).await()
                                    ref.downloadUrl.await().toString()
                                }
                            }.orEmpty()
                        } catch (t: Throwable) {
                            error = t.message ?: "Не удалось загрузить медиа"
                            busy = false
                            null
                        }
                        val uploadedMusicUrl = try {
                            musicUri?.let { uri ->
                                withContext(Dispatchers.IO) {
                                    val ref = FirebaseStorage.getInstance().reference.child("stories/$ownerId/${UUID.randomUUID()}_music")
                                    ref.putFile(uri, StorageMetadata.Builder().setContentType("audio/*").build()).await()
                                    ref.downloadUrl.await().toString()
                                }
                            }
                        } catch (_: Throwable) { null }
                        if (uploadedUrl != null) {
                            viewModel.publishStory(
                                ownerId = ownerId,
                                ownerType = ownerType,
                                ownerName = ownerName,
                                ownerAvatar = ownerAvatar ?: account?.profilePicUrl.orEmpty(),
                                mediaUrl = uploadedUrl,
                                mediaType = mediaType,
                                caption = caption.trim(),
                                privacy = privacy.name.lowercase(),
                                durationHours = durationHours,
                                allowScreenshots = allowScreenshots,
                                stickers = stickers.toList(),
                                musicUrl = uploadedMusicUrl,
                                oneView = oneView,
                                audienceUserIds = when (privacy) {
                                    TelegramStoryAudience.CONTACTS, TelegramStoryAudience.CLOSE_FRIENDS -> contacts.filter { it.isRegistered }.map { it.id }
                                    TelegramStoryAudience.SELECTED -> selectedAudienceIds.toList()
                                    else -> emptyList()
                                }
                            ) { result ->
                                busy = false
                                result.onSuccess { onDismiss() }.onFailure { error = it.message ?: "Не удалось опубликовать историю" }
                            }
                        }
                    }
                }) { if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Опубликовать") }
            }
        )
    }) { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TelegramStoryPreview(mediaUri, ownerName, caption, stickers, oneView) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StoryQuickAction(Icons.Filled.Image, "Медиа") { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
                StoryQuickAction(Icons.Filled.AddReaction, "Стикеры") { showStickers = true }
                StoryQuickAction(Icons.Filled.MusicNote, if (musicUri == null) "Музыка" else "Выбрана") { audioPicker.launch("audio/*") }
                StoryQuickAction(Icons.Filled.Send, "Текст") { showCaption = true }
            }
            StorySettingRow(Icons.Filled.Image, "Кто увидит", privacy.title) { showPrivacy = true }
            StorySettingRow(Icons.Filled.Schedule, "Срок хранения", if (oneView) "Однократный просмотр" else "$durationHours ч") { showDuration = true }
            StorySettingRow(Icons.Filled.Visibility, "Скриншоты", if (allowScreenshots) "Разрешены" else "Запрещены") { allowScreenshots = !allowScreenshots }
            if (ownerType == "channel") Text(
                if (canPublish) "Публикация будет размещена в профиле канала и доступна подписчикам по настройкам приватности."
                else "Публикация историй канала доступна администраторам с правом публикации и активным Premium.",
                style = MaterialTheme.typography.bodySmall
            )
            else Text("История исчезнет после выбранного срока и появится в вашем профиле.", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    if (showPrivacy) StoryAudienceSheet(privacy, {
        privacy = it
        showPrivacy = false
        if (it == TelegramStoryAudience.SELECTED) showSelectedAudience = true
    }, { showPrivacy = false })
    if (showCaption) StoryCaptionDialog(caption, { caption = it; showCaption = false }, { showCaption = false })
    if (showStickers) StoryStickerDialog(stickers, { showStickers = false })
    if (showDuration) StoryDurationSheet(durationHours, oneView, { durationHours = it; oneView = false; showDuration = false }, { oneView = true; showDuration = false }, { showDuration = false })
    if (showSelectedAudience) AlertDialog(
        onDismissRequest = { showSelectedAudience = false },
        title = { Text("Кто увидит историю") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val candidates = contacts.filter { it.isRegistered }.take(40)
                if (candidates.isEmpty()) Text("Сначала добавьте зарегистрированных пользователей в контакты.")
                candidates.forEach { contact ->
                    Row(Modifier.fillMaxWidth().clickable {
                        if (selectedAudienceIds.contains(contact.id)) selectedAudienceIds.remove(contact.id) else selectedAudienceIds.add(contact.id)
                    }, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(selectedAudienceIds.contains(contact.id), null)
                        Text(contact.name.ifBlank { contact.phoneNumber ?: contact.id }, Modifier.padding(start = 6.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = selectedAudienceIds.isNotEmpty(), onClick = { showSelectedAudience = false }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = { showSelectedAudience = false }) { Text("Отмена") } }
    )
}

@Composable
private fun TelegramStoryPreview(uri: Uri?, ownerName: String, caption: String, stickers: List<String>, oneView: Boolean, onPick: () -> Unit) {
    // Reuse the editor canvas from the generic composer while keeping a stable public API.
    StoryPreviewCanvas(uri, ownerName, caption, stickers, oneView, onPick)
}

@Composable
private fun StoryQuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally, modifier = Modifier.padding(6.dp).clickable(onClick = onClick)) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
