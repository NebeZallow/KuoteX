package com.example.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddReaction
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/** Audience used by both personal and channel story publishing. */
enum class TelegramStoryAudience(val title: String, val description: String) {
    EVERYONE("Все", "Историю увидят все пользователи KuoteX"),
    CONTACTS("Мои контакты", "Только люди из ваших контактов"),
    CLOSE_FRIENDS("Близкие друзья", "Только список близких друзей"),
    SELECTED("Выбранные пользователи", "Можно выбрать пользователей после публикации")
}

/** UI-neutral payload. The repository is responsible for uploading media and enforcing rights. */
data class TelegramStoryDraft(
    val mediaUri: Uri?,
    val caption: String,
    val stickers: List<String>,
    val musicUri: Uri?,
    val audience: TelegramStoryAudience,
    val durationHours: Int,
    val oneView: Boolean,
    val allowScreenshots: Boolean,
    val publisherId: String? = null
)

private val storyStickerChoices = listOf("❤️", "🔥", "😂", "👏", "👍", "🎉", "😍", "🤔")

/** Telegram-like pre-publication editor for a photo or video story. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelegramStoryComposer(
    mediaUri: Uri?,
    publisherName: String,
    publisherId: String? = null,
    publisherIsChannel: Boolean = false,
    canPost: Boolean = true,
    onBack: () -> Unit,
    onPickMedia: () -> Unit = {},
    onPickMusic: () -> Unit = {},
    onPublish: (TelegramStoryDraft) -> Unit
) {
    var caption by rememberSaveable(mediaUri) { mutableStateOf("") }
    var audience by rememberSaveable(mediaUri) { mutableStateOf(TelegramStoryAudience.EVERYONE) }
    var durationHours by rememberSaveable(mediaUri) { mutableStateOf(24) }
    var oneView by rememberSaveable(mediaUri) { mutableStateOf(false) }
    var allowScreenshots by rememberSaveable(mediaUri) { mutableStateOf(true) }
    var musicUri by rememberSaveable(mediaUri) { mutableStateOf<Uri?>(null) }
    val stickers = remember(mediaUri) { mutableStateListOf<String>() }
    var showCaption by remember { mutableStateOf(false) }
    var showStickers by remember { mutableStateOf(false) }
    var showAudience by remember { mutableStateOf(false) }
    var showDuration by remember { mutableStateOf(false) }
    var publishing by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (publisherIsChannel) "Новая история канала" else "Новая история") },
                navigationIcon = { IconButton(onClick = onBack, enabled = !publishing) { Icon(Icons.Filled.ArrowBack, "Назад") } },
                actions = {
                    TextButton(
                        onClick = {
                            publishing = true
                            onPublish(TelegramStoryDraft(mediaUri, caption.trim(), stickers.toList(), musicUri,
                                audience, durationHours, oneView, allowScreenshots, publisherId))
                        },
                        enabled = canPost && !publishing && (mediaUri != null || caption.isNotBlank())
                    ) {
                        if (publishing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text("Опубликовать", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StoryPreviewCanvas(mediaUri, publisherName, caption, stickers, oneView, onPickMedia)
            if (!canPost) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text("У вас нет права публиковать истории от имени этого канала.", Modifier.padding(14.dp))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StoryEditorAction(Icons.Filled.Edit, "Текст") { showCaption = true }
                StoryEditorAction(Icons.Filled.AddReaction, "Стикер") { showStickers = true }
                StoryEditorAction(Icons.Filled.MusicNote, if (musicUri == null) "Музыка" else "Выбрана") {
                    onPickMusic()
                }
                StoryEditorAction(Icons.Filled.Brush, "Рисовать") { showCaption = true }
            }
            Divider()
            StorySettingRow(Icons.Filled.Public, "Кто увидит историю", audience.title) { showAudience = true }
            StorySettingRow(Icons.Filled.Schedule, "Срок хранения", if (oneView) "Однократный просмотр" else "$durationHours часа") { showDuration = true }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (oneView) Icons.Filled.VisibilityOff else Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("Однократный просмотр", fontWeight = FontWeight.Medium)
                    Text("Медиа нельзя сохранить или переслать", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = oneView, onCheckedChange = { oneView = it; if (it) allowScreenshots = false })
            }
            if (oneView) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.VisibilityOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Запретить скриншоты", Modifier.weight(1f).padding(start = 14.dp))
                    Switch(checked = !allowScreenshots, onCheckedChange = { allowScreenshots = !it })
                }
            }
            Text(
                if (publisherIsChannel) "История появится в профиле канала и будет видна подписчикам согласно настройкам."
                else "Истории отображаются в профиле и исчезают автоматически после выбранного срока.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }

    if (showCaption) StoryCaptionDialog(caption, { caption = it; showCaption = false }, { showCaption = false })
    if (showStickers) StoryStickerDialog(stickers, { showStickers = false })
    if (showAudience) StoryAudienceSheet(audience, { audience = it; showAudience = false }, { showAudience = false })
    if (showDuration) StoryDurationSheet(durationHours, oneView, { durationHours = it; oneView = false; showDuration = false }, { oneView = true; showDuration = false }, { showDuration = false })
}

@Composable
internal fun StoryPreviewCanvas(mediaUri: Uri?, publisherName: String, caption: String, stickers: List<String>, oneView: Boolean, onPickMedia: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(360.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF242638), Color(0xFF0D0E15))))
            .clickable(onClick = onPickMedia)
    ) {
        if (mediaUri != null) AsyncImage(mediaUri, "Медиа истории", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Image, null, Modifier.size(48.dp), tint = Color.White.copy(alpha = .8f))
            Text("Добавьте фото или видео", color = Color.White, fontWeight = FontWeight.Medium)
        }
        Row(Modifier.align(Alignment.TopStart).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = .2f)), contentAlignment = Alignment.Center) {
                Text(publisherName.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
            }
            Text(publisherName, Modifier.padding(start = 8.dp), color = Color.White, fontWeight = FontWeight.Bold)
            if (oneView) Text("  1×", color = Color.White, fontWeight = FontWeight.Bold)
        }
        if (caption.isNotBlank()) Text(caption, Modifier.align(Alignment.Center).padding(20.dp), color = Color.White,
            fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (stickers.isNotEmpty()) Text(stickers.joinToString("  "), Modifier.align(Alignment.BottomCenter).padding(18.dp), fontSize = 30.sp)
        Text("Нажмите, чтобы выбрать медиа", Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp), color = Color.White.copy(alpha = .7f), fontSize = 11.sp)
    }
}

@Composable
private fun StoryEditorAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 64.dp).clickable(onClick = onClick).padding(6.dp)) {
        Icon(icon, label, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
internal fun StorySettingRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(start = 14.dp)) { Text(title); Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        Icon(Icons.Filled.Edit, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun StoryCaptionDialog(value: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Текст истории") },
        text = { androidx.compose.material3.OutlinedTextField(text, { if (it.length <= 2000) text = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8, placeholder = { Text("Добавьте подпись") }) },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}

@Composable
internal fun StoryStickerDialog(selected: MutableList<String>, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Стикеры-реакции") },
        text = { LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { items(storyStickerChoices) { emoji -> TextButton(onClick = { if (selected.contains(emoji)) selected.remove(emoji) else selected.add(emoji) }) { Text(emoji, fontSize = 28.sp) } } } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryAudienceSheet(selected: TelegramStoryAudience, onSelected: (TelegramStoryAudience) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Кто увидит историю", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TelegramStoryAudience.entries.forEach { audience ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onSelected(audience) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (audience == TelegramStoryAudience.EVERYONE) Icons.Filled.Public else Icons.Filled.People, null)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) { Text(audience.title, fontWeight = FontWeight.Medium); Text(audience.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (audience == selected) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

/** String-based facade for profile/channel code that stores StoryPrivacy in Firestore. */
@Composable
fun StoryPrivacySheet(selected: String, onSelected: (String) -> Unit, onDismiss: () -> Unit) {
    val current = when (selected) {
        "contacts" -> TelegramStoryAudience.CONTACTS
        "close_friends" -> TelegramStoryAudience.CLOSE_FRIENDS
        "selected" -> TelegramStoryAudience.SELECTED
        else -> TelegramStoryAudience.EVERYONE
    }
    StoryAudienceSheet(current, { onSelected(it.name.lowercase()); onDismiss() }, onDismiss)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StoryDurationSheet(current: Int, oneView: Boolean, onDuration: (Int) -> Unit, onOneView: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Срок хранения", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            listOf(6, 12, 24, 48).forEach { hours -> FilterChip(selected = !oneView && current == hours, onClick = { onDuration(hours) }, label = { Text("$hours ч") }, modifier = Modifier.fillMaxWidth()) }
            FilterChip(selected = oneView, onClick = onOneView, label = { Text("Однократный просмотр") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
        }
    }
}
