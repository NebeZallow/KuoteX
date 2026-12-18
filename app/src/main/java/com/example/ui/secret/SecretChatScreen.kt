package com.example.ui.secret

import android.app.Activity
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.data.secret.SecretCipher
import com.example.data.secret.SecretMessage
import com.example.data.secret.SecretSession
import com.example.ui.AppViewModel
import com.example.ui.ProfileScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun SecureWindow() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()?.window
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val alreadySet = ((window?.attributes?.flags ?: 0) and flag) != 0
        window?.addFlags(flag)
        onDispose { if (!alreadySet) window?.clearFlags(flag) }
    }
}

@Composable
internal fun SecretChatScreen(viewModel: AppViewModel, navController: NavController, id: String) {
    SecureWindow()
    val inbox by viewModel.secretInbox.collectAsStateWithLifecycle()
    val owner by viewModel.signedInUid.collectAsStateWithLifecycle()
    val session = inbox.sessions.firstOrNull { it.id == id && it.owner == owner }
    val back = { navController.popBackStack(); Unit }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            if (session == null) {
                IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    when {
                        inbox.failed -> Text("Нет доступа к секретным чатам. Проверьте подключение и настройки сервера.")
                        inbox.loading -> CircularProgressIndicator()
                        else -> Text("Чат завершён или недоступен для этого аккаунта.", textAlign = TextAlign.Center)
                    }
                }
            } else key(session.owner, id, session.initiatorKey, session.recipientKey) {
                SecretConversation(viewModel, navController, session, back)
            }
        }
    }
}

@Composable
private fun ColumnScope.SecretConversation(
    model: AppViewModel, nav: NavController, session: SecretSession, back: () -> Unit
) {
    val contacts by model.contacts.collectAsStateWithLifecycle()
    val chats by model.chats.collectAsStateWithLifecycle()
    val ordinary = chats.firstOrNull { model.resolvePeerIdForDirectChat(it.id) == session.peer && it.id.startsWith("direct_") }
    val title = contacts.firstOrNull { it.isRegistered && it.id == session.peer }?.name ?: ordinary?.title ?: session.peerName
    val scope = rememberCoroutineScope()
    var showKey by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }
    val draftState = remember { mutableStateOf("") }
    var closing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var cipher by remember { mutableStateOf<SecretCipher?>(null) }
    var keyError by remember { mutableStateOf(false) }
    val blocked = ordinary?.isBlocked == true
    LaunchedEffect(session.updated) { model.markSecretViewed(session.id, session.updated) }
    LaunchedEffect(blocked) {
        if (!session.pending && !blocked) {
            try {
                cipher = model.secretRepository.open(session)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                keyError = true
            }
        }
    }
    val activeCipher = cipher
    if (showKey && activeCipher != null && !blocked) {
        FingerprintScreen(title, activeCipher) { showKey = false }
        return
    }
    if (showProfile) {
        val dismiss = { showProfile = false }
        BackHandler(onBack = dismiss)
        ProfileScreen(model, ordinary?.id ?: session.peer, nav,
            returnToSecretChat = dismiss,
            onShowKey = if (activeCipher != null && !blocked) ({ showKey = true }) else null)
        return
    }
    fun submit(action: suspend () -> Unit) {
        if (busy || model.signedInUid.value != session.owner) return
        busy = true
        failure = null
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failure = "Не удалось изменить чат. Проверьте подключение и попробуйте снова."
            } finally {
                busy = false
            }
        }
    }

    if (closing) AlertDialog(
        onDismissRequest = { closing = false },
        title = { Text(if (session.pending) "Отменить приглашение?" else "Завершить секретный чат?") },
        text = { Text("Оба участника потеряют доступ к этому чату. Обычная переписка сохранится.") },
        confirmButton = {
            TextButton(onClick = {
                closing = false
                submit {
                    model.secretRepository.close(session)
                    back()
                }
            }) { Text(if (session.pending) "Отменить приглашение" else "Завершить", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { closing = false }) { Text("Назад") } }
    )

    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
        Row(Modifier.weight(1f).clickable { showProfile = true },
            verticalAlignment = Alignment.CenterVertically) {
            SecretAvatar(session.peer, title, Modifier.size(42.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, null, Modifier.size(16.dp), tint = secretTint())
                    Text(title, Modifier.padding(start = 4.dp), fontWeight = FontWeight.SemiBold,
                        color = secretTint(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(if (session.pending) "Приглашение" else "Секретный чат",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (activeCipher != null && !blocked) IconButton(onClick = { showKey = true }) {
            Icon(Icons.Filled.Key, "Ключ шифрования")
        }
        IconButton(onClick = { closing = true }, enabled = !busy) {
            Icon(Icons.Filled.Close, if (session.pending) "Отменить приглашение" else "Завершить чат")
        }
    }
    HorizontalDivider()
    failure?.let { Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error) }
    when {
        blocked || keyError || session.pending -> {
            Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(22.dp),
                contentAlignment = Alignment.Center) {
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(Icons.Filled.Lock, null, Modifier.size(38.dp), tint = secretTint())
                        Text(when {
                            blocked -> "Пользователь заблокирован"
                            keyError -> "Ключ недоступен"
                            session.canAccept -> "Приглашение в секретный чат"
                            else -> "Ожидаем подтверждения"
                        }, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Text(when {
                            blocked -> "Разблокируйте пользователя в профиле для продолжения."
                            keyError -> "Откройте чат на исходном устройстве. Если ключ изменился или утерян, начните новый чат и сверьте отпечатки."
                            session.canAccept -> "$title предлагает начать переписку со сквозным шифрованием на этом устройстве."
                            else -> "Вы сможете отправить сообщение, когда $title примет приглашение."
                        }, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!keyError && !blocked) {
                            Text("Только текст • Без пересылки", style = MaterialTheme.typography.labelLarge)
                            if (busy) CircularProgressIndicator() else {
                                if (session.canAccept) Button(onClick = { submit { model.secretRepository.accept(session) } },
                                    modifier = Modifier.fillMaxWidth()) { Text("Принять") }
                                TextButton(onClick = { closing = true }) {
                                    Text(if (session.canAccept) "Отклонить" else "Отменить приглашение")
                                }
                            }
                        }
                    }
                }
            }
        }
        activeCipher == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else -> SecretHistory(model, session, activeCipher, draftState) { showKey = true }
    }
}

@Composable
private fun ColumnScope.SecretHistory(
    model: AppViewModel, session: SecretSession, cipher: SecretCipher, draftState: MutableState<String>, onFingerprint: () -> Unit
) {
    // Deliberately no rememberSaveable, normal message composer or disk-backed draft.
    var draft by draftState
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var limit by remember { mutableLongStateOf(60L) }
    var retry by remember { mutableIntStateOf(0) }
    var loadFailed by remember(retry) { mutableStateOf(false) }
    val history = remember(cipher, limit, retry) {
        model.secretRepository.messages(session, cipher, limit).catch { loadFailed = true }
    }
    val messages by history.collectAsStateWithLifecycle(initialValue = emptyList())
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(messages.firstOrNull()?.id) {
        if (messages.isNotEmpty() && (scroll.firstVisibleItemIndex <= 1 || messages.first().mine)) scroll.scrollToItem(0)
    }
    TextButton(onClick = onFingerprint, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        Icon(Icons.Filled.VerifiedUser, null, Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Сверить ключ шифрования")
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = scroll, reverseLayout = true,
        verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(12.dp)) {
        items(messages, key = { it.id }) { message -> SecretBubble(message) }
        if (messages.size.toLong() == limit) item {
            TextButton(onClick = { limit += 60 }, modifier = Modifier.fillMaxWidth()) { Text("Загрузить предыдущие") }
        } else if (messages.isEmpty() && !loadFailed) item {
            Text("Чат создан. Переписка защищена сквозным шифрованием и доступна только на этих двух устройствах.",
                Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (loadFailed) TextButton(onClick = { retry++ }) { Text("Не удалось загрузить. Повторить") }
    if (failed) Text("Сообщение не отправлено. Попробуйте ещё раз.", Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(draft, { if (it.length <= 4096) draft = it }, Modifier.weight(1f), readOnly = sending,
            shape = RoundedCornerShape(26.dp), maxLines = 5, placeholder = { Text("Сообщение") })
        Spacer(Modifier.width(6.dp))
        FilledIconButton(enabled = !sending && !loadFailed && draft.isNotBlank(), modifier = Modifier.size(48.dp),
            onClick = {
                sending = true
                failed = false
                val text = draft.trim()
                scope.launch {
                    try {
                        model.secretRepository.send(session, cipher, text)
                        draft = ""
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        sending = false
                    }
                }
            }) {
            if (sending) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(Icons.AutoMirrored.Filled.Send, "Отправить")
        }
    }
}

@Composable
private fun SecretBubble(message: SecretMessage) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (message.mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(
            modifier = Modifier.widthIn(max = 300.dp),
            shape = RoundedCornerShape(18.dp, 18.dp, if (message.mine) 4.dp else 18.dp, if (message.mine) 18.dp else 4.dp),
            color = if (message.mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                if (message.text == null) Text("Не удалось проверить подлинность сообщения", color = MaterialTheme.colorScheme.error)
                else Text(message.text)
                Text(remember(message.time) { SimpleDateFormat("dd.MM · HH:mm", Locale.getDefault()).format(Date(message.time)) },
                    Modifier.align(Alignment.End), style = MaterialTheme.typography.labelSmall,
                    color = LocalContentColor.current.copy(alpha = .68f))
            }
        }
    }
}

@Composable
private fun FingerprintScreen(title: String, cipher: SecretCipher, back: () -> Unit) {
    BackHandler(onBack = back)
    val bytes = remember(cipher) { cipher.fingerprint }
    val colors = remember { listOf(Color.White, Color(0xFFD6E7F4), Color(0xFF309AC5), Color(0xFF2E5770)) }
    val pixels = remember(cipher) { MessageDigest.getInstance("SHA-384").digest(bytes) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
        Text("Ключ шифрования", style = MaterialTheme.typography.titleLarge)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(26.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Canvas(Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f)) {
            val side = size.width / 12f
            repeat(144) { i ->
                val index = (pixels[i / 4].toInt() ushr (i % 4 * 2)) and 3
                drawRect(colors[index], Offset(i % 12 * side, i / 12 * side), Size(side + 0.5f, side + 0.5f))
            }
        }
        Text(remember(cipher) {
            bytes.toList().chunked(8).joinToString("\n") { row ->
                row.chunked(4).joinToString("  ") { group ->
                    group.joinToString(" ") { "%02X".format(it.toInt() and 255) }
                }
            }
        }, fontFamily = FontFamily.Monospace, fontSize = 15.sp, textAlign = TextAlign.Center)
        Text("Сверьте рисунок и все цифры с собеседником ($title) лично или по другому доверенному каналу.",
            textAlign = TextAlign.Center)
        Text("Если есть различия, не отправляйте сообщения и завершите чат.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
