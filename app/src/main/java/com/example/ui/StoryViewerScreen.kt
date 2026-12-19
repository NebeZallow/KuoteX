package com.example.ui

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil.compose.AsyncImage
import com.example.data.story.StoryRecord
import com.example.ui.components.VideoPlayerView
import kotlinx.coroutines.delay
import kotlin.math.abs

internal val storyBackground = Brush.verticalGradient(listOf(Color(0xFF89939E), Color(0xFF426B7A)))
internal val storyBlue = Color(0xFF239FF4)
internal val storyShade = Brush.verticalGradient(listOf(Color.Black.copy(.4f), Color.Transparent,
    Color.Transparent, Color.Black.copy(.44f)))

internal fun storyTime(created: Long, now: Long): String {
    val minutes = (now - created).coerceAtLeast(0) / 60000
    return when {
        minutes < 1 -> "только что"
        minutes < 60 -> "$minutes мин. назад"
        minutes < 1440 -> "${minutes / 60} ч. назад"
        else -> android.text.format.DateFormat.format("dd.MM, HH:mm", created).toString()
    }
}

@Composable
internal fun StoryViewerScreen(
    stories: List<StoryRecord>,
    initialIndex: Int = 0,
    isOwner: Boolean = false,
    onDismiss: () -> Unit,
    onViewed: (StoryRecord) -> Unit = {},
    onReact: (StoryRecord, String) -> Unit = { _, _ -> },
    onReply: (StoryRecord, String) -> Unit = { _, _ -> },
    onOpenOwner: (StoryRecord) -> Unit = {},
    onArchive: (StoryRecord) -> Unit = {},
    onDelete: (StoryRecord) -> Unit = {},
    settings: StorySettings? = null,
    onOpenReply: (() -> Unit)? = null,
    onReport: (StoryRecord, String) -> Unit = { _, _ -> }
) {
    if (stories.isEmpty()) return
    var index by rememberSaveable(stories.map { it.id }) { mutableIntStateOf(initialIndex.coerceIn(stories.indices)) }
    val story = stories[index.coerceIn(stories.indices)]
    val group = stories.filter { it.authorKey() == story.authorKey() }
    val position = group.indexOf(story)
    fun move(next: Boolean, author: Boolean = false) {
        val step = if (next) 1 else -1
        var target = index + step
        while (target in stories.indices && (author && stories[target].authorKey() == story.authorKey() ||
            !isOwner && stories[target].oneView && settings?.viewed?.contains(stories[target].id) == true)) target += step
        if (target in stories.indices) index = target else if (next) onDismiss()
    }
    Dialog(onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false,
        securePolicy = if (story.oneView || !story.allowScreenshots) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)) {
        key(story.id) {
            val video = story.mediaType == "video"
            val context = LocalContext.current
            val focus = LocalFocusManager.current
            val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
            var reply by rememberSaveable { mutableStateOf("") }
            var focused by remember { mutableStateOf(false) }
            var held by remember { mutableStateOf(false) }
            var menu by remember { mutableStateOf(false) }
            var privacyInfo by remember { mutableStateOf(false) }
            var report by remember { mutableStateOf(false) }
            var delete by remember { mutableStateOf(false) }
            var reactions by remember { mutableStateOf(false) }
            var muted by remember { mutableStateOf(false) }
            var drag by remember { mutableStateOf(Offset.Zero) }
            var loaded by remember { mutableStateOf(story.mediaUrl.isBlank()) }
            var failed by remember { mutableStateOf(false) }
            val reactionKey = "reaction_${story.id}"
            var reaction by remember { mutableStateOf(settings?.prefs?.getString(reactionKey, story.viewerReaction).orEmpty()) }
            val paused = onOpenReply != null || held || privacyInfo || drag != Offset.Zero || focused || menu || delete || report || reactions ||
                !lifecycle.isAtLeast(Lifecycle.State.RESUMED)
            var elapsed by remember { mutableLongStateOf(0L) }
            val displayTime = if (story.oneView) 5000L else 7500L
            var videoProgress by remember { mutableFloatStateOf(0f) }
            val advance by rememberUpdatedState({ move(true) })
            fun react(value: String) {
                reaction = if (reaction == value) "" else value
                settings?.prefs?.edit()?.putString(reactionKey, reaction)?.apply()
                onReact(story, reaction)
                reactions = false
            }
            fun send() {
                if (reply.isNotBlank()) {
                    onReply(story, reply.trim())
                    reply = ""
                    focus.clearFocus()
                }
            }
            LaunchedEffect(loaded) { if (loaded) onViewed(story) }
            LaunchedEffect(paused, loaded) {
                if (paused || !loaded || video) return@LaunchedEffect
                // Reading time is independent of the system animator duration scale.
                val start = android.os.SystemClock.elapsedRealtime() - elapsed
                while (elapsed < displayTime) {
                    delay(33L)
                    elapsed = (android.os.SystemClock.elapsedRealtime() - start).coerceAtMost(displayTime)
                }
                advance()
            }
            if (!isOwner && !story.showOnProfile) LaunchedEffect(story.expiresAt) {
                delay((story.expiresAt - System.currentTimeMillis()).coerceAtLeast(0))
                advance()
            }
            story.musicUrl?.let { url ->
                val audio = remember { MediaPlayer() }
                var ready by remember { mutableStateOf(false) }
                DisposableEffect(audio) {
                    runCatching {
                        audio.setDataSource(context, Uri.parse(url))
                        audio.isLooping = true
                        audio.setOnPreparedListener { ready = true }
                        audio.prepareAsync()
                    }
                    onDispose { audio.release() }
                }
                LaunchedEffect(ready, paused, loaded, muted) {
                    if (ready) runCatching { if (paused || !loaded || muted) audio.pause() else audio.start() }
                }
            }
            Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().imePadding()) {
                Box(Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                    translationY = drag.y.coerceAtLeast(0f)
                    translationX = drag.x * .2f
                }.clip(RoundedCornerShape(14.dp)).background(storyBackground).testTag("story_viewer")) {
                    if (video && story.mediaUrl.isNotBlank()) {
                        VideoPlayerView(story.mediaUrl, Modifier.fillMaxSize(), isLooping = false, showControls = false,
                            isMuted = muted, externalIsPlaying = !paused, onPlaybackEnded = { advance() },
                            onErrorChanged = { error, _ -> failed = error },
                            onPlayerStateChanged = { playing, pos, duration ->
                                if (playing) loaded = true
                                if (duration > 0) videoProgress = (pos.toFloat() / duration).coerceIn(0f, 1f)
                            })
                    } else if (story.mediaUrl.isNotBlank()) {
                        AsyncImage(story.mediaUrl, story.ownerName, Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                            onSuccess = { loaded = true }, onError = { failed = true })
                    }
                    if (failed) Text("Не удалось открыть историю", Modifier.align(Alignment.Center), color = Color.White)
                    else if (!loaded && !video) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                    Box(Modifier.fillMaxSize().background(storyShade)
                        .pointerInput(Unit) {
                            detectDragGestures(onDragEnd = {
                                when {
                                    drag.y > 80.dp.toPx() -> onDismiss()
                                    abs(drag.x) > 48.dp.toPx() -> move(drag.x < 0, true)
                                }
                                drag = Offset.Zero
                            }, onDragCancel = { drag = Offset.Zero }) { change, amount ->
                                change.consume()
                                drag += amount
                            }
                        }.pointerInput(focused, reactions) {
                            detectTapGestures(
                                onPress = { held = true; try { tryAwaitRelease() } finally { held = false } },
                                onLongPress = {},
                                onTap = {
                                    if (focused || reactions) { focus.clearFocus(); reactions = false }
                                    else move(it.x >= size.width * .32f)
                                }
                            )
                        })
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            group.forEachIndexed { i, _ ->
                                LinearProgressIndicator(progress = { when {
                                    i < position -> 1f
                                    i > position -> 0f
                                    video -> videoProgress
                                    else -> elapsed.toFloat() / displayTime
                                } }, Modifier.weight(1f).height(2.dp), color = Color.White, trackColor = Color.White.copy(.35f))
                            }
                        }
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            StoryAvatar(story.ownerAvatar, story.ownerName, Modifier.size(36.dp))
                            Column(Modifier.weight(1f).clickable { onOpenOwner(story) }.padding(start = 9.dp)) {
                                Text(story.ownerName, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(storyTime(story.createdAt, System.currentTimeMillis()), color = Color.White.copy(.82f), fontSize = 12.sp)
                            }
                            if (video || story.musicUrl != null) IconButton({ muted = !muted }) {
                                Icon(if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, "Звук", tint = Color.White)
                            }
                            if (story.privacy != "everyone") Box {
                                IconButton({ privacyInfo = true }) {
                                    Icon(Icons.Default.Group, "Ограниченная аудитория", Modifier.size(28.dp)
                                        .background(when (story.privacy) {
                                            "close_friends" -> Color(0xFF61B44B)
                                            "selected" -> Color(0xFFFFA02B)
                                            else -> Color(0xFFAC64E5)
                                        }, androidx.compose.foundation.shape.CircleShape).padding(5.dp), tint = Color.White)
                                }
                                DropdownMenu(privacyInfo, { privacyInfo = false }) {
                                    Text(when (story.privacy) {
                                        "close_friends" -> "Только для близких друзей"
                                        "selected" -> "Только для выбранных пользователей"
                                        else -> "Только для контактов автора"
                                    }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                }
                            }
                            Box {
                                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "Настройки истории", tint = Color.White) }
                                DropdownMenu(menu, { menu = false }) {
                                    if (isOwner) {
                                        DropdownMenuItem({ Text("В архив") }, { menu = false; onArchive(story) })
                                        DropdownMenuItem({ Text("Удалить") }, { menu = false; delete = true })
                                    } else if (settings != null) {
                                        val enabled = story.authorKey() in settings.owners
                                        DropdownMenuItem({ Text(if (enabled) "Не уведомлять об историях" else "Уведомлять об историях") },
                                            { menu = false; settings.notify(story.authorKey(), !enabled) },
                                            leadingIcon = { Icon(if (enabled) Icons.Default.NotificationsOff else Icons.Default.Notifications, null) })
                                        DropdownMenuItem({ Text("Скрыть истории") }, {
                                            settings.hide(story.authorKey(), true); menu = false; onDismiss()
                                        }, leadingIcon = { Icon(Icons.Default.VisibilityOff, null) })
                                        DropdownMenuItem({ Text("Пожаловаться") }, { menu = false; report = true },
                                            leadingIcon = { Icon(Icons.Default.Flag, null) })
                                    }
                                    DropdownMenuItem({ Text("Закрыть") }, onDismiss)
                                }
                            }
                        }
                    }
                    Column(Modifier.align(if (story.mediaUrl.isEmpty()) Alignment.Center else Alignment.BottomStart)
                        .padding(18.dp)) {
                        if (story.stickers.isNotEmpty()) Text(story.stickers.joinToString(" "), fontSize = 28.sp)
                        if (story.caption.isNotBlank()) Text(story.caption, color = Color.White,
                            fontSize = if (story.mediaUrl.isEmpty()) 24.sp else 16.sp, maxLines = 10, overflow = TextOverflow.Ellipsis)
                        if (story.oneView) Text("Однократный просмотр", color = Color.White.copy(.8f), fontSize = 12.sp)
                    }
                    if (onOpenReply != null) Row(Modifier.align(Alignment.BottomCenter).padding(8.dp)
                        .fillMaxWidth().background(Color(0xEE252629), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = Color.White)
                        Text("Ответ отправлен", Modifier.weight(1f).padding(start = 8.dp), color = Color.White, fontSize = 14.sp)
                        TextButton(onOpenReply) { Text("Открыть чат", color = storyBlue) }
                    }
                    if (reactions) Row(Modifier.align(Alignment.BottomEnd).padding(8.dp)
                        .background(Color(0xEE22242A), RoundedCornerShape(32.dp))) {
                        listOf("❤️", "🔥", "😂", "👏", "👍").forEach { emoji ->
                            Text(emoji, Modifier.clickable { react(emoji) }.padding(10.dp), fontSize = 26.sp)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (isOwner || story.ownerType == "channel") {
                        Text("Просмотры  ${story.viewersCount}     Реакции  ${story.reactionsCount}",
                            Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
                    } else BasicTextField(reply, { reply = it.take(2048) }, Modifier.weight(1f)
                        .onFocusChanged { focused = it.isFocused }.background(Color(0xFF23272B), RoundedCornerShape(26.dp))
                        .padding(horizontal = 18.dp, vertical = 12.dp), maxLines = 3, cursorBrush = SolidColor(storyBlue),
                        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { send() }),
                        decorationBox = { inner -> Box {
                            if (reply.isEmpty()) Text("Ответить сообщением…", color = Color(0xFF969BA0), fontSize = 15.sp)
                            inner()
                        } })
                    if (isOwner) IconButton(onDismiss) { Icon(Icons.Default.Close, "Закрыть", tint = Color.White) }
                    else if (reply.isNotBlank()) IconButton({ send() }) { Icon(Icons.Default.Send, "Отправить", tint = storyBlue) }
                    else Box(Modifier.size(48.dp).pointerInput(reaction) {
                        detectTapGestures(onTap = { react("❤️") }, onLongPress = { reactions = true })
                    }, contentAlignment = Alignment.Center) {
                        if (reaction.isNotEmpty() && reaction != "❤️") Text(reaction, fontSize = 23.sp)
                        else Icon(if (reaction.isEmpty()) Icons.Default.FavoriteBorder else Icons.Default.Favorite,
                            "Нравится", tint = if (reaction.isEmpty()) Color.White else Color(0xFFFF414D))
                    }
                }
            }
            if (delete) AlertDialog({ delete = false }, title = { Text("Удалить историю?") },
                confirmButton = { TextButton({ delete = false; onDelete(story) }) { Text("Удалить") } },
                dismissButton = { TextButton({ delete = false }) { Text("Отмена") } })
            if (report) AlertDialog({ report = false }, title = { Text("Что не так с этой историей?") },
                text = { Column {
                    listOf("Спам", "Насилие", "Оскорбления", "Мошенничество", "Другой контент").forEach { reason ->
                        TextButton({ report = false; onReport(story, reason) }) { Text(reason) }
                    }
                } }, confirmButton = { TextButton({ report = false }) { Text("Отмена") } })
        }
    }
}
