package com.example.ui.vip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FirestoreClientProvider
import com.example.ui.LocalActiveAccount
import com.example.ui.botapi.vipDate
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private fun storyBrush(index: Int) = Brush.linearGradient(listOf(Color(vipColors[index.coerceIn(0, 5)]), Color(0xFF393679)))

@Composable
internal fun StoryComposer(prefs: VipPreferences, name: String) {
    var text by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableIntStateOf(3) }
    var hours by rememberSaveable { mutableIntStateOf(24) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    VipToggle("Смотреть инкогнито", prefs.enabled("incognito")) { prefs.save("incognito", it) }
    Text("Текстовая история", fontWeight = FontWeight.Bold)
    Box(Modifier.fillMaxWidth().height(152.dp).background(storyBrush(color), RoundedCornerShape(20.dp)).padding(18.dp),
        contentAlignment = Alignment.Center) {
        Text(text.ifBlank { "Ваш текст" }, color = Color.White, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis)
    }
    VipPalette(color) { color = it }
    OutlinedTextField(text, { text = it.take(2048) }, label = { Text("Текст · ${text.length}/2048") }, maxLines = 5,
        modifier = Modifier.fillMaxWidth())
    val validLink = link.isEmpty() || (link.startsWith("https://") && !android.net.Uri.parse(link).host.isNullOrBlank() && !link.any { it.isWhitespace() })
    OutlinedTextField(link, { link = it.trim().take(400) }, label = { Text("Ссылка https://") },
        isError = !validLink, singleLine = true, modifier = Modifier.fillMaxWidth())
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(6, 12, 24, 48).forEach { duration ->
            FilterChip(selected = duration == hours, onClick = { hours = duration }, label = { Text("$duration ч") })
        }
    }
    Text("Историю увидят все вошедшие пользователи KuoteX. Срок показа — $hours ч.", style = MaterialTheme.typography.bodySmall)
    Button(onClick = {
        busy = true
        scope.launch {
            try {
                check(vipActive(prefs.uid))
                FirestoreClientProvider.getFirestore().collection("vipStories").add(mapOf(
                    "owner" to prefs.uid, "name" to name.take(100), "text" to text.trim(), "link" to link,
                    "color" to color, "created" to FieldValue.serverTimestamp(),
                    "until" to System.currentTimeMillis() + hours * 3600000L
                )).await()
                text = ""
                link = ""
                notice = "История опубликована"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = "История не опубликована. Проверьте подключение и доступ к Firestore." }
            finally { busy = false }
        }
    }, enabled = !busy && text.isNotBlank() && validLink) { Text(if (busy) "Публикация…" else "Опубликовать") }
    if (notice.isNotEmpty()) Text(notice)
    val db = remember { FirestoreClientProvider.getFirestoreOrNull() }
    var history by remember { mutableStateOf(emptyList<DocumentSnapshot>()) }
    DisposableEffect(prefs.uid) {
        val listener = db?.collection("vipStories")?.whereEqualTo("owner", prefs.uid)?.addSnapshotListener { snapshot, _ ->
            history = snapshot?.documents.orEmpty().sortedByDescending { it.getLong("until") }.take(20)
        }
        onDispose { listener?.remove() }
    }
    if (history.isNotEmpty()) Text("Мои истории", fontWeight = FontWeight.Bold)
    history.forEach { story -> key(story.id) {
        var opened by remember { mutableStateOf(false) }
        TextButton({ opened = true }) { Text(story.getString("text").orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (opened) StoryDetails(story, prefs) { opened = false }
    } }
}

@Composable
internal fun rememberFeedStories(): List<DocumentSnapshot> {
    val uid = LocalActiveAccount.current?.id ?: return emptyList()
    var feed by remember(uid) { mutableStateOf(emptyList<DocumentSnapshot>()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(uid) { while (true) { delay(30000); now = System.currentTimeMillis() } }
    DisposableEffect(uid, now / 300000L) {
        val listener = FirestoreClientProvider.getFirestoreOrNull()?.collection("vipStories")
            ?.whereGreaterThan("until", System.currentTimeMillis() + 310000L)
            ?.orderBy("until", Query.Direction.DESCENDING)?.limit(60)
            ?.addSnapshotListener { snap, error ->
                if (error == null) feed = snap?.documents.orEmpty().sortedByDescending { it.getTimestamp("created") }
            }
        onDispose { listener?.remove() }
    }
    return feed.filter { (it.getLong("until") ?: 0L) > now }
}

@Composable
internal fun StoryTile(story: DocumentSnapshot) {
    val prefs = rememberVipPreferences()
    var open by remember(story.id) { mutableStateOf(false) }
    val author = story.getString("name").orEmpty()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp).clickable { open = true }) {
        Box(Modifier.size(58.dp).clip(CircleShape).background(storyBrush(story.getLong("color")?.toInt() ?: 0)),
            contentAlignment = Alignment.Center) {
            Text(author.take(2), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
        Text(author, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
    }
    if (open) StoryDetails(story, prefs) { open = false }
}

@Composable
internal fun StoryDetails(story: DocumentSnapshot, prefs: VipPreferences?, close: () -> Unit) {
    val user = LocalActiveAccount.current ?: return
    val mine = user.id == story.getString("owner")
    val uri = LocalUriHandler.current
    val until = story.getLong("until") ?: 0L
    var viewers by remember { mutableStateOf(emptyList<String>()) }
    val hidden = prefs?.enabled("incognito") == true
    DisposableEffect(story.id, mine, hidden) {
        val views = story.reference.collection("views")
        val listener = if (mine) views.addSnapshotListener { snap, _ ->
            viewers = snap?.documents.orEmpty().mapNotNull { it.getString("name") }
        } else null
        if (!mine && !hidden && until > System.currentTimeMillis()) {
            views.document(user.id).set(mapOf("name" to user.displayName.take(100), "time" to FieldValue.serverTimestamp()))
        }
        onDispose { listener?.remove() }
    }
    LaunchedEffect(story.id) { if (!mine) { delay((until - System.currentTimeMillis()).coerceAtLeast(0)); close() } }
    VipSheet(story.getString("name").orEmpty(), close) {
        Text(story.getString("text").orEmpty(), Modifier.fillMaxWidth()
            .background(storyBrush(story.getLong("color")?.toInt() ?: 0), RoundedCornerShape(18.dp)).padding(28.dp),
            color = Color.White, textAlign = TextAlign.Center, fontSize = 20.sp, lineHeight = 28.sp)
        story.getString("link")?.takeIf { it.startsWith("https://") }?.let { url ->
            TextButton({ runCatching { uri.openUri(url) } }) { Text(url) }
        }
        Text("Срок показа до ${vipDate(until)}")
        if (mine) {
            Text("Просмотры · ${viewers.size}", fontWeight = FontWeight.Bold)
            Text(viewers.joinToString())
            TextButton({ story.reference.delete().addOnSuccessListener { close() } }) { Text("Удалить историю") }
        }
    }
}
