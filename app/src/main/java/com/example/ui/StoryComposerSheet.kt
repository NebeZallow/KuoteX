package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.ui.components.VideoPlayerView
import com.example.ui.editor.*
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.UUID

internal fun storyAudience(privacy: TelegramStoryAudience, registered: Set<String>, close: Set<String>,
                           selected: Set<String>): List<String> = when (privacy) {
    TelegramStoryAudience.EVERYONE -> emptySet()
    TelegramStoryAudience.CONTACTS -> registered
    TelegramStoryAudience.CLOSE_FRIENDS -> close.intersect(registered)
    TelegramStoryAudience.SELECTED -> selected.intersect(registered)
}.toList()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryComposerSheet(
    viewModel: AppViewModel,
    ownerId: String,
    ownerType: String = "profile",
    ownerName: String,
    ownerAvatar: String? = null,
    canPublish: Boolean = true,
    onLive: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val account by viewModel.activeAccount.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val registered = contacts.filter { it.isRegistered && it.id != account?.id }.distinctBy { it.id }
    val avatar = if (ownerType == "profile") ownerAvatar ?: account?.profilePicUrl else ownerAvatar
    val mayPublish = if (ownerType == "profile") account?.id == ownerId else canPublish
    val prefs = remember(account?.id) { storyPrefs(context, account?.id.orEmpty()) }
    val draftKey = "draft:$ownerType:$ownerId"
    var mediaUri by rememberSaveable(ownerId) { mutableStateOf<Uri?>(null) }
    var video by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var music by rememberSaveable { mutableStateOf<Uri?>(null) }
    var caption by rememberSaveable { mutableStateOf("") }
    var privacy by rememberSaveable { mutableStateOf(TelegramStoryAudience.CONTACTS) }
    var duration by rememberSaveable { mutableIntStateOf(24) }
    var once by rememberSaveable { mutableStateOf(false) }
    var pin by rememberSaveable { mutableStateOf(false) }
    var album by rememberSaveable { mutableStateOf("") }
    var albumDialog by remember { mutableStateOf(false) }
    var screenshots by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var publish by rememberSaveable { mutableStateOf(false) }
    var showDuration by remember { mutableStateOf(false) }
    var showStickers by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var audiencePicker by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<EditorMainTab?>(null) }
    val stickers = rememberSaveable { arrayListOf<String>() }
    val shownStickers = remember { mutableStateListOf<String>().apply { addAll(stickers) } }
    var close by remember(prefs) { mutableStateOf(prefs.getStringSet("close", emptySet()).orEmpty().toSet()) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val recipients = storyAudience(privacy, registered.map { it.id }.toSet(), close, selected)
    val scope = rememberCoroutineScope()
    fun media(uri: Uri, isVideo: Boolean) {
        mediaUri = uri
        video = isVideo
        editing = true
        error = null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            media(uri, context.contentResolver.getType(uri)?.startsWith("video/") == true)
        }
    }
    fun gallery() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    val collage = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { photos ->
        if (photos.size >= 2) scope.launch {
            try {
                media(storyCollage(context, photos), false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                android.widget.Toast.makeText(context, "Не удалось собрать коллаж", android.widget.Toast.LENGTH_SHORT).show()
            }
        } else if (photos.size == 1) media(photos.first(), false)
    }
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            music = uri
        }
    }
    fun back() {
        if (busy) return
        when {
            publish -> publish = false
            editing && (mediaUri != null || caption.isNotBlank() || shownStickers.isNotEmpty()) -> discard = true
            editing -> editing = false
            else -> onDismiss()
        }
    }
    fun storeDraft() {
        val json = org.json.JSONObject().put("uri", mediaUri?.toString()).put("video", video)
            .put("caption", caption).put("music", music?.toString()).put("stickers", org.json.JSONArray(shownStickers))
            .put("privacy", privacy.name).put("selected", org.json.JSONArray(selected))
            .put("pin", pin).put("album", album).put("duration", duration).put("once", once).put("screenshots", screenshots)
        prefs.edit().putString(draftKey, json.toString()).apply()
    }
    LaunchedEffect(prefs, draftKey) {
        if (!editing) prefs.getString(draftKey, null)?.let { raw ->
            runCatching {
                val json = org.json.JSONObject(raw)
                fun strings(key: String) = json.getJSONArray(key).let { list -> List(list.length()) { list.getString(it) } }
                mediaUri = json.optString("uri").takeIf { it.isNotBlank() }?.let(Uri::parse)
                video = json.getBoolean("video")
                music = json.optString("music").takeIf { it.isNotBlank() }?.let(Uri::parse)
                caption = json.getString("caption")
                privacy = TelegramStoryAudience.valueOf(json.getString("privacy"))
                selected = strings("selected").toSet()
                shownStickers.clear()
                shownStickers.addAll(strings("stickers"))
                pin = json.optBoolean("pin")
                album = json.optString("album")
                duration = json.getInt("duration")
                once = json.getBoolean("once")
                screenshots = json.getBoolean("screenshots")
                editing = true
            }
        }
    }
    val audienceError = when {
        !mayPublish -> "Нет права на публикацию"
        privacy != TelegramStoryAudience.EVERYONE && recipients.isEmpty() -> "Выберите получателей истории"
        recipients.size > 500 -> "Выберите не более 500 получателей"
        else -> null
    }
    fun submit() {
        if (busy || audienceError != null) return
        busy = true
        error = null
        val audience = privacy.name.lowercase()
        val targets = recipients
        scope.launch {
            val refs = mutableListOf<com.google.firebase.storage.StorageReference>()
            suspend fun upload(uri: Uri, fallback: String): String {
                val ref = FirebaseStorage.getInstance().reference.child("stories/$ownerId/${UUID.randomUUID()}")
                val mime = context.contentResolver.getType(uri) ?: fallback
                ref.putFile(uri, StorageMetadata.Builder().setContentType(mime).build()).await()
                refs.add(ref)
                return ref.downloadUrl.await().toString()
            }
            try {
                val url = mediaUri?.let { source ->
                    if (video) upload(source, "video/mp4")
                    else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val jpeg = com.example.data.ProfilePhotos.prepareJpeg(context, source)
                        com.example.data.RailwayPhotos.uploadJpegs(
                            account?.id.orEmpty(), "image", null, listOf(jpeg)
                        ).single()
                    }
                }.orEmpty()
                val sound = music?.let { upload(it, "audio/mpeg") }
                viewModel.publishStory(ownerId, ownerType, ownerName, avatar.orEmpty(), url,
                    if (mediaUri == null) "text" else if (video) "video" else "photo", caption.trim(),
                    audience, duration, screenshots && !once, targets, shownStickers.toList(), sound, once, pin && !once, if (pin && !once) album else "") { result ->
                    busy = false
                    result.onSuccess { prefs.edit().remove(draftKey).apply(); onDismiss() }
                        .onFailure { error = "Не удалось опубликовать историю. Проверьте подключение и права доступа." }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                refs.forEach { it.delete() }
                error = "Не удалось загрузить медиа. Проверьте подключение или выберите файл заново."
                busy = false
            }
        }
    }

    Dialog(::back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().imePadding()) {
            if (!editing) StoryCamera(::media, ::gallery, { editing = true }, {
                collage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, onLive, ::back)
            else {
                Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(14.dp)).background(storyBackground)) {
                    mediaUri?.let { uri ->
                        if (video) VideoPlayerView(uri.toString(), Modifier.fillMaxSize(), showControls = false,
                            externalIsPlaying = !publish && editor == null && !discard, isMuted = music != null)
                        else AsyncImage(uri, "Предпросмотр", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                    Box(Modifier.fillMaxSize().background(storyShade))
                    Row(Modifier.fillMaxWidth().padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(::back) { Icon(Icons.Default.ArrowBack, "Назад", tint = Color.White) }
                        Text("Новая история", Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.SemiBold)
                        IconButton({ storeDraft(); onDismiss() }) { Icon(Icons.Default.Save, "Сохранить черновик", tint = Color.White) }
                    }
                    if (shownStickers.isNotEmpty()) Text(shownStickers.joinToString(" "),
                        Modifier.align(Alignment.Center).padding(16.dp), fontSize = 34.sp)
                    Row(Modifier.align(Alignment.BottomCenter).padding(10.dp).fillMaxWidth()
                        .background(Color.Black.copy(.32f), RoundedCornerShape(24.dp)).padding(start = 14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(caption, { caption = it.take(2048) }, Modifier.weight(1f).padding(vertical = 10.dp),
                            textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(storyBlue),
                            maxLines = 5, decorationBox = { inner -> Box {
                                if (caption.isEmpty()) Text("Добавить подпись…", color = Color.White.copy(.75f))
                                inner()
                            } })
                        Box {
                            TextButton({ showDuration = true }) { Text(if (once) "1×" else "$duration ч", color = Color.White) }
                            DropdownMenu(showDuration, { showDuration = false }) {
                                listOf(6, 12, 24, 48).forEach { hours ->
                                    DropdownMenuItem({ Text("$hours ч") }, { once = false; duration = hours; showDuration = false },
                                        trailingIcon = { if (!once && duration == hours) Icon(Icons.Default.Check, null) })
                                }
                                DropdownMenuItem({ Text("Однократный просмотр") }, { once = true; showDuration = false })
                            }
                        }
                        IconButton(::gallery) { Icon(Icons.Default.Image, "Галерея", tint = Color.White) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    IconButton({ if (mediaUri == null) gallery() else editor = EditorMainTab.MARKUP }) {
                        Icon(Icons.Default.Brush, "Рисунок и текст", tint = Color.White)
                    }
                    IconButton({ showStickers = true }) { Icon(Icons.Default.AddReaction, "Стикеры", tint = Color.White) }
                    IconButton({ if (music != null) music = null else audio.launch(arrayOf("audio/*")) }) {
                        Icon(Icons.Default.MusicNote, if (music != null) "Убрать звук" else "Добавить звук",
                            tint = if (music != null) storyBlue else Color.White)
                    }
                    IconButton({ if (mediaUri == null) gallery() else editor = EditorMainTab.TUNE }) {
                        Icon(Icons.Default.Tune, "Коррекция", tint = Color.White)
                    }
                    Button({ publish = true }, enabled = mediaUri != null || caption.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = storyBlue)) { Text("Далее ›") }
                }
            }
        }
        if (showStickers) StoryStickerDialog(shownStickers) {
            stickers.clear(); stickers.addAll(shownStickers); showStickers = false
        }
        if (discard) AlertDialog({ discard = false }, title = { Text("Сбросить изменения?") },
            confirmButton = { TextButton({ prefs.edit().remove(draftKey).apply(); onDismiss() }) { Text("Сбросить", color = Color.Red) } },
            dismissButton = { TextButton({ storeDraft(); onDismiss() }) { Text("Оставить черновик") } })
        editor?.let { tab ->
            val uri = mediaUri ?: return@let
            val source = remember(uri) { MediaSourceItem(uri.toString(), uri, if (video) "story.mp4" else "story.jpg", video) }
            MediaPreviewAndEditorDialog(listOf(source), 0, "Новая история", listOf(source.id), caption,
                BatchSendOptions(), remember { mutableStateMapOf() }, initialMainTab = tab,
                onCaptionChanged = { caption = it.take(2048) }, onToggleSelectItem = {},
                onSendBatch = { items, _ -> items.firstOrNull()?.let { media(it.renderedUri, it.isVideo) }; editor = null },
                onDismiss = { editor = null })
        }
        if (publish) ModalBottomSheet(
            onDismissRequest = { if (!busy) publish = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF202022), contentColor = Color.White,
            dragHandle = null
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text("Опубликовать от имени", color = storyBlue, fontSize = 14.sp)
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        StoryAvatar(avatar, ownerName, Modifier.size(42.dp))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(ownerName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            Text(if (ownerType == "channel") "Канал" else "Личный аккаунт", color = Color.LightGray, fontSize = 13.sp)
                        }
                    }
                    HorizontalDivider(color = Color.Black.copy(.35f))
                    Text("Кто увидит эту историю", Modifier.padding(vertical = 12.dp), color = storyBlue, fontSize = 14.sp)
                    TelegramStoryAudience.entries.forEach { item ->
                        val custom = item == TelegramStoryAudience.CLOSE_FRIENDS || item == TelegramStoryAudience.SELECTED
                        Row(Modifier.fillMaxWidth().testTag("audience_${item.name}").clickable(enabled = !busy) {
                            privacy = item
                            if (custom) audiencePicker = true
                        }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(privacy == item, null, colors = RadioButtonDefaults.colors(
                                selectedColor = storyBlue, unselectedColor = Color.Gray))
                            val icon = when (item) {
                                TelegramStoryAudience.EVERYONE -> Icons.Default.Public
                                TelegramStoryAudience.CONTACTS -> Icons.Default.Person
                                TelegramStoryAudience.CLOSE_FRIENDS -> Icons.Default.Star
                                TelegramStoryAudience.SELECTED -> Icons.Default.Group
                            }
                            Icon(icon, null, Modifier.padding(horizontal = 12.dp).size(38.dp)
                                .background(listOf(storyBlue, Color(0xFFAB64E5), Color(0xFF6ABD41), Color(0xFFFFA02B))[item.ordinal],
                                    CircleShape).padding(8.dp), tint = Color.White)
                            Column {
                                Text(item.title)
                                Text(if (custom) {
                                    if (privacy == item && recipients.isNotEmpty()) "Выбрано: ${recipients.size} ›" else "Выбрать ›"
                                } else item.description, color = if (custom) storyBlue else Color.LightGray, fontSize = 12.sp)
                            }
                        }
                    }
                    if (!once) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Разрешить снимки экрана", Modifier.weight(1f))
                        Switch(screenshots, { screenshots = it }, enabled = !busy)
                    }
                    if (!once) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Оставить в профиле", Modifier.weight(1f))
                        Switch(pin, { pin = it }, enabled = !busy)
                    }
                    if (pin && !once) Row(Modifier.fillMaxWidth().clickable(enabled = !busy) {
                        albumDialog = true
                    }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Альбом", Modifier.weight(1f))
                        Text(album.ifBlank { "Все истории" }, color = storyBlue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(if (pin && !once) "Через $duration ч история исчезнет из ленты, но останется в профиле для выбранной аудитории."
                        else "История будет доступна $duration ч, затем перейдёт в архив.",
                        color = Color.LightGray, fontSize = 13.sp)
                    (audienceError ?: error)?.let { Text(it, color = Color(0xFFFF9595)) }
                }
                Button(::submit, Modifier.fillMaxWidth().padding(top = 14.dp).height(50.dp),
                    enabled = audienceError == null && !busy, colors = ButtonDefaults.buttonColors(containerColor = storyBlue)) {
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text("Опубликовать историю", color = Color.White)
                }
            }
        }
        if (albumDialog) {
            var name by remember { mutableStateOf(album) }
            AlertDialog({ albumDialog = false }, title = { Text("Альбом историй") },
                text = { OutlinedTextField(name, { name = it.take(48) }, singleLine = true, placeholder = { Text("Все истории") }) },
                confirmButton = { TextButton({ album = name.trim(); albumDialog = false }) { Text("Сохранить") } },
                dismissButton = { TextButton({ albumDialog = false }) { Text("Отмена") } })
        }
        if (audiencePicker) {
            val friends = privacy == TelegramStoryAudience.CLOSE_FRIENDS
            var choice by remember { mutableStateOf((if (friends) close else selected).intersect(registered.map { it.id }.toSet())) }
            var query by remember { mutableStateOf("") }
            Dialog({ audiencePicker = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Column(Modifier.fillMaxSize().background(Color(0xFF202022)).systemBarsPadding().imePadding().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ audiencePicker = false }) { Icon(Icons.Default.ArrowBack, "Назад", tint = Color.White) }
                        Text(privacy.title, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("Поиск") }, colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                    if (registered.isEmpty()) Text("Добавьте пользователей KuoteX в контакты", color = Color.LightGray)
                    LazyColumn(Modifier.weight(1f)) {
                        items(registered.filter { it.name.contains(query, true) }, key = { it.id }) { contact ->
                            Row(Modifier.fillMaxWidth().clickable {
                                choice = if (contact.id in choice) choice - contact.id else choice + contact.id
                            }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(contact.id in choice, null)
                                Text(contact.name, Modifier.padding(start = 12.dp), color = Color.White)
                            }
                        }
                    }
                    Button({
                        if (friends) {
                            close = choice
                            prefs.edit().putStringSet("close", choice).apply()
                        } else selected = choice
                        audiencePicker = false
                    }, Modifier.fillMaxWidth(), enabled = choice.size <= 500,
                        colors = ButtonDefaults.buttonColors(containerColor = storyBlue)) {
                        Text("Сохранить список · ${choice.size}")
                    }
                }
            }
        }
    }
}
