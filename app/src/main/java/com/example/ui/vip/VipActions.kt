package com.example.ui.vip

import kotlinx.coroutines.tasks.await

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavController
import com.example.ui.AppViewModel
import com.example.ui.LocalActiveAccount
import com.example.ui.navigation.AppDestinations
import com.example.ui.privacy.PrivacyRuleKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VipSheet(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            body()
            TextButton(onClick = close, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Закрыть") }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun VipChoice(label: String, selected: Boolean, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = click)
        .padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(label)
    }
}

@Composable
internal fun VipToggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, change)
    }
}

@Composable
internal fun VipPalette(selected: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        vipColors.forEachIndexed { i, color ->
            Box(Modifier.size(44.dp).background(Color(color), CircleShape).clip(CircleShape)
                .clickable(onClickLabel = "Цвет ${i+1}") { select(i) }, contentAlignment = Alignment.Center) {
                if (selected == i) Text("✓", color = Color.White, fontSize = 20.sp)
            }
        }
    }
}

@Composable
internal fun SymbolRow(items: List<String>, choose: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceEvenly) {
        items.forEach { emoji ->
            Box(Modifier.size(48.dp).clip(CircleShape).clickable { choose(emoji) }, contentAlignment = Alignment.Center) {
                Text(emoji, fontSize = 26.sp)
            }
        }
    }
}

@Composable
internal fun VipFeatureAction(feature: VipFeature, vm: AppViewModel, nav: NavController, close: () -> Unit) {
    val account = LocalActiveAccount.current ?: return
    val prefs = rememberVipPreferences() ?: return
    val context = LocalContext.current
    val chats by vm.chats.collectAsState()
    fun route(path: String) {
        close()
        nav.navigate(path) { launchSingleTop = true }
    }
    fun openChat(id: String) {
        route(AppDestinations.chat(Uri.encode(id)))
        nav.currentBackStackEntry?.savedStateHandle?.set("vipTool", feature.name)
    }
    val direct = when (feature) {
        VipFeature.Limits -> AppDestinations.SETTINGS_FOLDERS
        VipFeature.Presence -> AppDestinations.privacyRule(PrivacyRuleKey.LAST_SEEN.routeKey)
        VipFeature.Paid -> AppDestinations.privacyRule(PrivacyRuleKey.MESSAGES.routeKey)
        VipFeature.Voice -> AppDestinations.privacyRule(PrivacyRuleKey.VOICE_MESSAGES.routeKey)
        else -> null
    }
    if (direct != null) {
        LaunchedEffect(feature) { route(direct) }
    } else if (feature == VipFeature.Tags || feature == VipFeature.Files) {
        LaunchedEffect(feature) { openChat("saved_messages") }
    } else if (feature.isChatTool || feature == VipFeature.Pins || feature == VipFeature.Boost) {
        var query by rememberSaveable { mutableStateOf("") }
        val matches = chats.filter { chat ->
            !chat.isBlocked && chat.title.contains(query, true) && when (feature) {
                VipFeature.Boost -> chat.isChannel
                VipFeature.Pins -> !chat.isArchived
                VipFeature.Wallpaper, VipFeature.Protect -> !chat.isChannel && !chat.isGroup && !chat.isBot && chat.id != "saved_messages"
                else -> !chat.isBot && !chat.isChannel && !(chat.isSecret && feature in listOf(VipFeature.Assistant, VipFeature.Transcript, VipFeature.Translate))
            }
        }
        VipSheet(feature.title, close) {
            OutlinedTextField(query, { query = it }, label = { Text("Найти чат") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (matches.isEmpty()) Text("Нет подходящих чатов. Проверьте поиск или создайте диалог.")
            matches.take(50).forEach { chat ->
                TextButton(onClick = {
                    when (feature) {
                        VipFeature.Boost -> route(AppDestinations.channelBoost(Uri.encode(chat.id)))
                        VipFeature.Pins -> vm.togglePinChat(chat.id) {
                            Toast.makeText(context, "Можно закрепить до $it чатов", Toast.LENGTH_LONG).show()
                        }
                        else -> openChat(chat.id)
                    }
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(chat.title, Modifier.weight(1f))
                    Text(if (feature == VipFeature.Pins) (if (chat.isPinned) "Открепить" else "Закрепить") else "→")
                }
            }
        }
    } else VipSheet(feature.title, close) {
        when (feature) {
            VipFeature.Stories -> StoryComposer(prefs, account.displayName)
            VipFeature.Business, VipFeature.Colors, VipFeature.Status, VipFeature.Badge ->
                ProfileOptions(prefs, account.displayName, account.username, feature)
            VipFeature.Download -> {
                Text("В открытом чате KuoteX заранее загрузит до трёх документов до 10 МБ каждый из Firebase Storage через безлимитный Wi-Fi.")
                VipToggle("Загружать заранее", prefs.enabled("prefetch")) { prefs.save("prefetch", it) }
            }
            VipFeature.Ads -> {
                Text(feature.instructions)
                VipToggle("Скрывать рекламу платформы", prefs.enabled("adFree", true)) { prefs.save("adFree", it) }
            }
            VipFeature.IconsStyle -> LauncherIcons(prefs)
            VipFeature.Avatar -> AvatarOptions(prefs)
            VipFeature.Folders -> {
                val folders by vm.chatFolders.collectAsState()
                Text("Стартовая вкладка", fontWeight = FontWeight.Bold)
                (listOf("all" to "Все", "personal" to "Личные", "groups" to "Группы", "channels" to "Каналы", "bots" to "Боты")
                    + folders.map { it.id to it.name }).forEach { (key, label) ->
                    VipChoice(label, prefs.get("tab", "all") == key) { prefs.save("tab", key) }
                }
                VipToggle("Новые диалоги не из контактов — в архив", prefs.enabled("archive")) {
                    prefs.save("archiveSince", System.currentTimeMillis())
                    prefs.save("archive", it)
                }
                TextButton({ route(AppDestinations.SETTINGS_FOLDERS) }) { Text("Изменить папки") }
            }
            else -> Unit
        }
    }
}

@Composable
private fun ProfileOptions(prefs: VipPreferences, name: String, username: String, feature: VipFeature) {
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().background(Color(vipColors[prefs.color()]), RoundedCornerShape(18.dp)).padding(20.dp)) {
        Text("$name  ${prefs.badge()}", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(prefs.get("motif"), Modifier.align(Alignment.CenterEnd), fontSize = 27.sp)
    }
    when (feature) {
        VipFeature.Colors -> {
            VipPalette(prefs.color()) { prefs.save("color", it) }
            Text("Фоновый эмодзи")
            SymbolRow(vipEmoji) { prefs.save("motif", it) }
            TextButton({ prefs.save("motif", null) }) { Text("Убрать фон") }
        }
        VipFeature.Status -> {
            SymbolRow(vipEmoji) { prefs.save("status", it) }
            TextButton({ prefs.save("status", null) }) { Text("Снять статус") }
        }
        VipFeature.Badge -> VipToggle("Отображать звезду", prefs.enabled("badge", true)) { prefs.save("badge", it) }
        VipFeature.Business -> {
            listOf("address" to "Адрес", "hours" to "Часы работы", "hello" to "Приветствие",
                "away" to "Нет на месте", "reply" to "Быстрый ответ").forEach { (key, label) ->
                OutlinedTextField(prefs.get(key), { prefs.save(key, it.take(160)) }, label = { Text(label) },
                    modifier = Modifier.fillMaxWidth(), maxLines = 3)
            }
            Text("Вставляйте заготовки через ✦ в личном чате. Отправку подтверждаете вы.")
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            val handle = username.trim().removePrefix("@")
            if (handle.isNotEmpty()) {
                val link = "https://kuotex.me/${Uri.encode(handle)}"
                TextButton({ clipboard.setText(androidx.compose.ui.text.AnnotatedString(link)) }) {
                    Text("Скопировать ссылку на чат · @$handle")
                }
            } else Text("Чтобы получить ссылку на чат, задайте имя пользователя в профиле.")
        }
        else -> Unit
    }
    Text("Изменения уже видны на этом устройстве. Публикация откроет цвет, статус, значок, адрес и часы работы пользователям KuoteX. Шаблоны останутся на устройстве.",
        style = MaterialTheme.typography.bodySmall)
    Button({
        scope.launch {
            saving = true
            try {
                prefs.publish()
                notice = "Профиль опубликован"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = "Сохранено на устройстве. Синхронизация недоступна." }
            finally { saving = false }
        }
    }, enabled = !saving) { Text("Опубликовать в профиле") }
    if (notice.isNotEmpty()) Text(notice)
}

internal fun changeVipIcon(context: Context, selected: Int) {
    val pm = context.packageManager
    val aliases = listOf("Default", "Night", "Violet").map { ComponentName(context.packageName, "com.example.Launcher$it") }
    val chosen = aliases[selected]
    pm.setComponentEnabledSetting(chosen, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
    aliases.filter { it != chosen }.forEach {
        pm.setComponentEnabledSetting(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
    }
}

@Composable
private fun LauncherIcons(prefs: VipPreferences) {
    val context = LocalContext.current
    Text("Изменение применяется ко всему устройству.")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf("Обычная", "Ночь", "Сирень").forEachIndexed { i, label ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable {
                runCatching { changeVipIcon(context, i) }.onSuccess { prefs.save("icon", i) }
                    .onFailure { Toast.makeText(context, "Лаунчер не поддерживает смену значка", Toast.LENGTH_SHORT).show() }
            }) {
                KxIcon(i, Modifier.size(66.dp))
                Text((if (prefs.number("icon") == i) "✓ " else "") + label)
            }
        }
    }
}

@Composable
private fun AvatarOptions(prefs: VipPreferences) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            prefs.save("avatar", uri.toString())
        }.onFailure { Toast.makeText(context, "Не удалось открыть видео", Toast.LENGTH_SHORT).show() }
    }
    Text("Без звука, по кругу. Видео остаётся на этом устройстве и видно в вашем профиле.")
    val uri = prefs.get("avatar")
    if (uri.isNotEmpty()) VipVideo(uri, Modifier.size(140.dp).clip(CircleShape))
    Button({ picker.launch(arrayOf("video/*")) }) { Text("Выбрать видео") }
    if (uri.isNotEmpty()) TextButton({ prefs.save("avatar", null) }) { Text("Вернуть фото") }
}

@Composable
internal fun VipVideo(uri: String, modifier: Modifier) {
    key(uri) {
        AndroidView(factory = { ctx ->
            VideoView(ctx).apply {
                setOnPreparedListener { player ->
                    player.setVolume(0f, 0f)
                    player.isLooping = true
                    start()
                }
                setOnErrorListener { _, _, _ -> true }
                setVideoURI(Uri.parse(uri))
            }
        }, modifier = modifier, onRelease = { it.stopPlayback() })
    }
}

@Composable
internal fun VipManagement(uid: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    VipSheet("Оформление VIP", close) {
        Text("Можно убрать публичный цвет, статус, значок, адрес и часы работы. Личные настройки на устройстве сохранятся.")
        if (!confirm) TextButton({ confirm = true }) { Text("Снять оформление с публикации") }
        else Row {
            TextButton({
                busy = true
                scope.launch {
                    try {
                        check(com.example.data.safeCurrentFirebaseUser()?.uid == uid)
                        com.example.data.FirestoreClientProvider.getFirestore().collection("vipProfiles").document(uid).delete().await()
                        notice = "Оформление снято с публикации"
                        confirm = false
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { notice = "Не удалось снять оформление. Проверьте подключение." }
                    finally { busy = false }
                }
            }, enabled = !busy) { Text("Подтвердить удаление") }
            TextButton({ confirm = false }, enabled = !busy) { Text("Отмена") }
        }
        TextButton({
            notice = runCatching {
                changeVipIcon(context, 0)
                context.getSharedPreferences("vip_$uid", android.content.Context.MODE_PRIVATE).edit().remove("icon").apply()
                "Стандартный значок восстановлен"
            }.getOrDefault("Не удалось изменить значок")
        }) { Text("Вернуть стандартный значок приложения") }
        if (notice.isNotEmpty()) Text(notice)
    }
}
