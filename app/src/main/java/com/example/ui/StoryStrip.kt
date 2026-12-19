package com.example.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.story.StoryRecord
import com.example.ui.vip.rememberFeedStories
import com.example.ui.vip.rememberVipPreferences
import com.google.firebase.firestore.DocumentSnapshot

internal fun storyGroups(stories: List<StoryRecord>) = stories.sortedBy { it.createdAt }
    .groupBy { it.authorKey() }.values.sortedWith(
        compareBy<List<StoryRecord>> { group -> group.all { it.isViewed } }
            .thenByDescending { it.last().createdAt }
    )

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StoryStrip(
    stories: List<StoryRecord>,
    uid: String,
    ownerAvatar: String?,
    streams: Map<String, LiveStreamSession>,
    settings: StorySettings,
    onCreate: () -> Unit,
    onLive: (String) -> Unit,
    onStoryClick: (StoryRecord) -> Unit
) {
    val groups = remember(stories) { storyGroups(stories).associateBy { it.first().authorKey() } }
    val live = streams.values.filter { it.isLive }.associateBy { "profile:${it.hostUserId}" }
    val vip = rememberFeedStories().groupBy { "profile:${it.getString("owner")}" }
    val mine = "profile:$uid"
    val authors = (listOf(mine) + live.keys + groups.keys + vip.keys).distinct().filterNot { it in settings.hidden }
    var join by remember { mutableStateOf<String?>(null) }
    var legacy by remember { mutableStateOf<DocumentSnapshot?>(null) }
    LazyRow(Modifier.fillMaxWidth().testTag("story_strip"), contentPadding = PaddingValues(8.dp, 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items(authors, key = { it }) { author ->
            val own = author == mine
            val group = groups[author].orEmpty()
            val first = group.firstOrNull { !it.isViewed } ?: group.firstOrNull()
            val stream = live[author]
            val extras = vip[author].orEmpty()
            val name = if (own) "Моя история" else first?.ownerName ?: stream?.hostDisplayName
                ?: extras.firstOrNull()?.getString("name").orEmpty()
            val avatar = if (own) ownerAvatar else first?.ownerAvatar ?: stream?.hostAvatarUrl
            var menu by remember { mutableStateOf(false) }
            fun openLive() {
                if (own) onLive(uid) else join = author
            }
            Column(Modifier.width(74.dp).testTag("story_$author").combinedClickable(
                onLongClick = { menu = true },
                onClick = {
                    when {
                        stream != null -> openLive()
                        first != null -> onStoryClick(first)
                        extras.isNotEmpty() -> legacy = extras.first()
                        own -> onCreate()
                    }
                }
            ), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    StoryAvatar(avatar, name, Modifier.size(54.dp))
                    if (group.isNotEmpty() || stream != null || extras.isNotEmpty()) Canvas(Modifier.fillMaxSize()) {
                        val count = group.size.coerceIn(1, 48)
                        val step = 360f / count
                        val width = 2.4.dp.toPx()
                        val gap = if (count > 1) minOf(6f, step * .42f) else 0f
                        val fresh = Brush.linearGradient(listOf(Color(0xFF30BFFF), Color(0xFF31DD82)))
                        val read = Brush.linearGradient(listOf(Color(0xFF9095A2), Color(0xFF808693)))
                        val air = Brush.linearGradient(listOf(Color(0xFFFF508B), Color(0xFFE53848)))
                        repeat(count) { i ->
                            drawArc(when {
                                stream != null -> air
                                group.getOrNull(i)?.isViewed == true -> read
                                else -> fresh
                            }, -90f + i * step + gap / 2, step - gap, false, Offset(width, width),
                                Size(size.width - 2 * width, size.height - 2 * width),
                                style = Stroke(width, cap = StrokeCap.Round))
                        }
                    }
                    if (stream != null) Text("ЭФИР", Modifier.align(Alignment.BottomCenter)
                        .background(Color(0xFFEE3464), RoundedCornerShape(8.dp)).padding(horizontal = 5.dp),
                        color = Color.White, fontSize = 9.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
                    if (own) Box(Modifier.align(if (stream != null) Alignment.TopEnd else Alignment.BottomEnd).size(24.dp)
                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                        .background(storyBlue, CircleShape)
                        .clip(CircleShape).clickable(onClick = onCreate), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, "Добавить историю", Modifier.size(16.dp), tint = Color.White)
                    }
                    DropdownMenu(menu, { menu = false }) {
                        if (own) DropdownMenuItem({ Text("Добавить историю") }, { menu = false; onCreate() })
                        if (first != null) DropdownMenuItem({ Text("Посмотреть истории") }, { menu = false; onStoryClick(first) })
                        if (stream != null) DropdownMenuItem({ Text("Прямой эфир") }, { menu = false; openLive() })
                        extras.forEachIndexed { i, doc ->
                            DropdownMenuItem({ Text("VIP-история ${i + 1}") }, { menu = false; legacy = doc })
                        }
                        if (!own) {
                            val enabled = author in settings.owners
                            DropdownMenuItem({ Text(if (enabled) "Не уведомлять об историях" else "Уведомлять об историях") },
                                { menu = false; settings.notify(author, !enabled) })
                            DropdownMenuItem({ Text("Скрыть истории") }, { menu = false; settings.hide(author, true) })
                        }
                    }
                }
                Text(name, color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    live[join]?.let { session ->
        JoinStreamConfirmationDialog(session.hostDisplayName, session.hostAvatarUrl, session.title,
            session.viewerCount, session.commentPriceStars, { join = null; onLive(session.hostUserId) }, { join = null })
    }
    legacy?.let { com.example.ui.vip.StoryDetails(it, rememberVipPreferences()) { legacy = null } }
}

@Composable
internal fun StoryAvatar(url: String?, name: String, modifier: Modifier) {
    Box(modifier.clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF62C8FF), Color(0xFF5266D5)))),
        contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = Color.White)
        if (!url.isNullOrBlank()) AsyncImage(url, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}
