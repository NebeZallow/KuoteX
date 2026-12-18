package com.example.ui.secret

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.data.secret.SECRET_PREFIX
import com.example.ui.AppViewModel
import com.example.ui.ProfileInitials
import com.example.ui.navigateSafe
import com.example.ui.rememberAccountPhotos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun secretTint() = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f)
    Color(0xFF80D878) else Color(0xFF237535)

@Composable
internal fun SecretAvatar(peer: String, name: String, modifier: Modifier) {
    val photo = com.example.ui.contacts.rememberContactPhoto(peer)
        ?: rememberAccountPhotos(peer, thumbnail = true).firstOrNull()
    if (photo.isNullOrBlank()) ProfileInitials(name, modifier)
    else AsyncImage(photo, null, modifier.clip(CircleShape), contentScale = ContentScale.Crop)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SecretChatPicker(viewModel: AppViewModel, navController: NavController, onDismiss: () -> Unit) {
    val owner by viewModel.signedInUid.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    var query by remember(owner) { mutableStateOf("") }
    var selected by remember(owner) { mutableStateOf<Pair<String, String>?>(null) }
    val options = remember(owner, contacts, chats) {
        val uid = owner ?: return@remember emptyList<Pair<String, String>>()
        val names = contacts.filter { it.isRegistered && it.id != uid }.associate { it.id to it.name }.toMutableMap()
        chats.forEach { chat ->
            val peer = FirestoreChatRepositoryImpl.resolveOtherUserId(chat.id, uid) ?: return@forEach
            if (chat.isBlocked || chat.isBot || chat.isGroup || chat.isChannel) names.remove(peer)
            else if (peer != uid) names.putIfAbsent(peer, chat.title)
        }
        names.toList().sortedBy { it.second.lowercase() }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).imePadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, null, tint = secretTint())
                Spacer(Modifier.width(10.dp))
                Text("Новый секретный чат", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(16.dp))
            TextField(
                query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                shape = CircleShape, placeholder = { Text("Поиск по имени") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent)
            )
            val filtered = options.filter { it.second.contains(query.trim(), ignoreCase = true) }
            if (filtered.isEmpty()) {
                Text(if (owner == null) "Войдите в KuoteX" else if (query.isEmpty())
                    "Добавьте контакт KuoteX или начните секретный чат из профиля пользователя." else "Никого не нашли",
                    Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(Modifier.heightIn(max = 440.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                items(filtered, key = { it.first }) { peer ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { selected = peer }
                        .padding(vertical = 9.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        SecretAvatar(peer.first, peer.second, Modifier.size(44.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(peer.second, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    selected?.let { (uid, name) ->
        StartSecretChatDialog(viewModel, navController, uid, name, onStarted = onDismiss) { selected = null }
    }
}

@Composable
internal fun StartSecretChatDialog(
    viewModel: AppViewModel,
    navController: NavController,
    peerId: String,
    displayName: String,
    onStarted: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val owner by viewModel.signedInUid.collectAsStateWithLifecycle()
    val originalOwner = remember(peerId) { viewModel.activeAccount.value?.id }
    val inbox by viewModel.secretInbox.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val pending = inbox.sessions.firstOrNull { it.owner == owner && it.peer == peerId && it.pending }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Секретный чат") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (pending == null) "Хотите начать секретный чат с $displayName?"
                     else "Приглашение уже есть. Открыть секретный чат с $displayName?")
                Text("Переписка будет доступна только на тех двух устройствах, где вы начнёте чат.",
                    style = MaterialTheme.typography.bodySmall)
                if (owner == null || originalOwner != owner) Text("Войдите в свой аккаунт KuoteX")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && owner != null && owner == originalOwner && owner != peerId, onClick = {
                val uid = owner ?: return@TextButton
                busy = true
                error = null
                scope.launch {
                    try {
                        val id = pending?.id ?: viewModel.secretRepository.invite(uid, peerId)
                        if (viewModel.signedInUid.value == uid) {
                            navController.navigateSafe("chat/$SECRET_PREFIX$id")
                            onDismiss()
                            onStarted()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        error = "Не удалось начать чат. Проверьте подключение и доступ к профилю KuoteX."
                    } finally {
                        busy = false
                    }
                }
            }) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(if (pending == null) "Начать" else "Открыть")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Отмена") } }
    )
}
