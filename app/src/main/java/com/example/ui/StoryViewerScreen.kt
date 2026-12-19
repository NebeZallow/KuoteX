package com.example.ui

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.story.StoryRecord
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val storyReactions = listOf("❤️", "🔥", "😂", "👏", "👍")

/** Telegram-style viewer. A story is marked viewed once the first frame is shown. */
@Composable
fun StoryViewerScreen(
    stories: List<StoryRecord>,
    initialIndex: Int = 0,
    isOwner: Boolean = false,
    onDismiss: () -> Unit,
    onViewed: (StoryRecord) -> Unit = {},
    onReact: (StoryRecord, String) -> Unit = { _, _ -> },
    onReply: (StoryRecord, String) -> Unit = { _, _ -> },
    onOpenOwner: (StoryRecord) -> Unit = {},
    onArchive: (StoryRecord) -> Unit = {},
    onDelete: (StoryRecord) -> Unit = {}
) {
    if (stories.isEmpty()) return
    var index by rememberSaveable(stories.map { it.id }) { mutableIntStateOf(initialIndex.coerceIn(stories.indices)) }
    var reply by rememberSaveable { mutableStateOf("") }
    var showReactions by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    val story = stories[index.coerceIn(stories.indices)]
    val progress = remember(story.id) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    DisposableEffect(story.id, story.musicUrl) {
        val player = story.musicUrl?.let { url ->
            runCatching {
                MediaPlayer().apply {
                    setDataSource(context, Uri.parse(url))
                    isLooping = true
                    setOnPreparedListener { it.start() }
                    prepareAsync()
                }
            }.getOrNull()
        }
        onDispose { runCatching { player?.stop() }; player?.release() }
    }
    LaunchedEffect(story.id) {
        onViewed(story)
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(if (story.oneView) 1_500 else if (story.mediaType == "video") 30_000 else 5_000))
        if (index < stories.lastIndex) index++ else onDismiss()
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (!story.mediaUrl.isNullOrBlank()) AsyncImage(story.mediaUrl, "История ${story.ownerName}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Box(Modifier.fillMaxSize().background(Color(0xFF242638)))
            Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                    stories.forEachIndexed { position, _ ->
                        LinearProgressIndicator(
                            progress = { when { position < index -> 1f; position == index -> progress.value; else -> 0f } },
                            Modifier.weight(1f).height(3.dp), color = Color.White, trackColor = Color.White.copy(alpha = .28f)
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).background(Color.White.copy(alpha = .2f), CircleShape), contentAlignment = Alignment.Center) {
                        Text(story.ownerName.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f).padding(start = 9.dp).clickable { onOpenOwner(story) }) {
                        Text(story.ownerName.ifBlank { "История" }, color = Color.White, fontWeight = FontWeight.Bold)
                        Text("только что", color = Color.White.copy(alpha = .72f), style = MaterialTheme.typography.labelSmall)
                    }
                    if (isOwner) {
                        IconButton(onClick = { showMenu = true }) { Icon(Icons.Filled.MoreVert, "Настройки истории", tint = Color.White) }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(text = { Text("В архив") }, onClick = { showMenu = false; onArchive(story) })
                            DropdownMenuItem(text = { Text("Удалить") }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { showMenu = false; askDelete = true })
                        }
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Закрыть", tint = Color.White) }
                }
                Spacer(Modifier.weight(1f))
                if (story.caption.isNotBlank()) Text(story.caption, Modifier.fillMaxWidth().padding(18.dp), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                if (story.stickers.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        story.stickers.forEach { sticker -> Text(sticker, fontSize = 28.sp) }
                    }
                }
                if (story.oneView) {
                    Text("Однократный просмотр · сохранение и скриншоты запрещены", Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.labelSmall)
                } else if (!story.allowScreenshots) {
                    Text("Скриншоты запрещены автором", Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.labelSmall)
                }
                if (showReactions) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        storyReactions.forEach { emoji -> Text(emoji, Modifier.clickable { onReact(story, emoji); showReactions = false }.padding(8.dp), fontSize = 26.sp) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(reply, { reply = it }, Modifier.weight(1f), maxLines = 2, placeholder = { Text("Ответить на историю") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { if (reply.isNotBlank()) { onReply(story, reply.trim()); reply = "" } }),
                        shape = RoundedCornerShape(22.dp))
                    IconButton(onClick = { showReactions = !showReactions }) { Text("❤️", fontSize = 23.sp) }
                    IconButton(enabled = reply.isNotBlank(), onClick = { onReply(story, reply.trim()); reply = "" }) { Icon(Icons.Filled.Send, "Отправить", tint = Color.White) }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("👁", color = Color.White.copy(alpha = .8f), fontSize = 13.sp)
                    Text(" ${story.viewersCount} просмотров", color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelSmall)
                }
            }
            Row(Modifier.fillMaxSize().padding(top = 110.dp, bottom = 210.dp).pointerInput(story.id) {
                detectTapGestures(onTap = { point ->
                    val width = size.width
                    if (point.x < width * .32f) { if (index > 0) { scope.launch { index-- } } }
                    else if (point.x > width * .68f) { if (index < stories.lastIndex) { scope.launch { index++ } } else onDismiss() }
                })
            }) { Spacer(Modifier.weight(1f)); Spacer(Modifier.weight(1f)) }
        }
    }
    if (askDelete) AlertDialog(onDismissRequest = { askDelete = false }, title = { Text("Удалить историю?") },
        text = { Text("История исчезнет у всех пользователей, которые ещё не открыли её.") },
        confirmButton = { TextButton(onClick = { askDelete = false; onDelete(story); if (stories.size == 1) onDismiss() }) { Text("Удалить", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Отмена") } })
}
