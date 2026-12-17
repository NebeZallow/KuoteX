package com.example.ui.vip

import android.content.Context

import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FirestoreClientProvider
import com.example.ui.Chat
import com.example.ui.LocalActiveAccount
import com.example.ui.Message
import com.example.ui.attachments.AttachmentTab
import com.example.ui.attachments.SoundAttachmentPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

internal const val VIP_PAYLOAD = "kuotex_vip"
internal fun vipDocument(feature: VipFeature, symbol: String = "") =
    JSONObject().put("type", VIP_PAYLOAD).put("feature", feature.name).put("symbol", symbol).toString()

internal fun parseTasks(text: String) = text.lineSequence().map { it.trim() }.filter(String::isNotEmpty).take(20).map { it.take(120) }.toList()
internal fun canTranscribe(message: Message) = SoundAttachmentPayload.fromDocumentJson(message.documentData)?.let {
    validChatObject(it.storagePath, message.chatId, "audio") && it.sizeBytes <= 10L * 1024 * 1024
} == true

internal class VipChatState(val chatId: String) {
    var tool by mutableStateOf<VipFeature?>(null)
    var menu by mutableStateOf(false)
    var selected by mutableStateOf<Message?>(null)
    var filter by mutableStateOf("")
    val translations = ChatTranslations()
    fun dismiss() { tool = null; selected = null; menu = false }
}

@Composable
internal fun VipChatPanel(
    state: VipChatState, chat: Chat, prefs: VipPreferences, messages: List<Message>, draft: String,
    sharedWall: Map<String, Any>, protection: Map<String, Any>, restricted: Boolean,
    changeDraft: (String) -> Unit, send: (String, String) -> Unit, react: (Message, String) -> Unit,
    attach: (AttachmentTab) -> Unit
) {
    val privateChat = !chat.isGroup && !chat.isBot && !chat.isChannel && chat.id != "saved_messages"
    val available = VipFeature.entries.filter { f ->
        when (f) {
            VipFeature.Files -> true
            VipFeature.Tags -> chat.id == "saved_messages"
            VipFeature.Protect, VipFeature.Wallpaper -> privateChat
            VipFeature.Transcript, VipFeature.Translate, VipFeature.Assistant -> !restricted
            VipFeature.Business -> privateChat
            else -> f.isChatTool
        }
    }
    if (state.menu) {
        VipSheet("Инструменты VIP", state::dismiss) {
            available.forEach { f ->
                Row(Modifier.fillMaxWidth().clickable { state.menu = false; state.tool = f }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(f.icon, null, tint = f.tint)
                    Spacer(Modifier.width(12.dp))
                    Text(f.title)
                }
            }
        }
    }
    val tool = state.tool ?: return
    if (tool !in available) {
        LaunchedEffect(tool) { state.dismiss() }
        return
    }
    if (tool == VipFeature.Format || tool == VipFeature.Files) {
        LaunchedEffect(tool) {
            attach(if (tool == VipFeature.Format) AttachmentTab.ARTICLE else AttachmentTab.FILE)
            state.dismiss()
        }
        return
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember(tool) { mutableStateOf(false) }
    var error by remember(tool) { mutableStateOf("") }
    fun runAction(failure: String, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                check(vipActive(prefs.uid))
                work()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = failure }
            finally { busy = false }
        }
    }
    VipSheet(tool.title, state::dismiss) {
        val target = state.selected
        if (tool in listOf(VipFeature.Tags, VipFeature.Reactions, VipFeature.Transcript) && target == null) {
            val candidates = messages.asReversed().filter { tool != VipFeature.Transcript || canTranscribe(it) }.take(40)
            Text(if (tool == VipFeature.Transcript) "Выберите аудиовложение из облака до 10 МБ." else "Выберите сообщение.")
            if (candidates.isEmpty()) Text("Подходящих сообщений пока нет.")
            candidates.forEach { msg ->
                OutlinedButton({ state.selected = msg }, Modifier.fillMaxWidth()) {
                    Text(msg.text.ifBlank { SoundAttachmentPayload.fromDocumentJson(msg.documentData)?.title ?: "Вложение" }, maxLines = 2)
                }
            }
        } else when (tool) {
            VipFeature.Tags -> if (target != null) {
                Text(target.text, maxLines = 2)
                (vipTags + "").forEach { tag ->
                    VipChoice(tag.ifBlank { "Без тега" }, prefs.get("tag.★${target.id}") == tag) {
                        prefs.save("tag.★${target.id}", tag.ifBlank { null })
                        state.dismiss()
                    }
                }
            }
            VipFeature.Reactions -> if (target != null) {
                Text("До трёх реакций. Повторное нажатие снимает реакцию.")
                Text(messages.find { it.id == target.id }?.reaction.orEmpty(), fontSize = 26.sp)
                listOf(vipEffects, vipEmoji, vipStickers, listOf("👍","💯","😂","😲","🤝","💜")).forEach { row ->
                    SymbolRow(row) { icon -> react(messages.find { it.id == target.id } ?: target, icon) }
                }
            }
            VipFeature.Transcript -> if (target != null) {
                var result by remember(target.id) { mutableStateOf("") }
                Text("Для распознавания выбранная аудиозапись будет передана в Google Gemini. Остальные сообщения не отправляются.")
                Button({ runAction("Расшифровка недоступна. Проверьте доступ к файлу и Firebase AI.") {
                    result = VipIntelligence.transcribe(target)
                } }, enabled = !busy) { Text("Передать аудио и расшифровать") }
                if (result.isNotBlank()) {
                    androidx.compose.foundation.text.selection.SelectionContainer { Text(result) }
                    OutlinedButton({ changeDraft(result); state.dismiss() }) { Text("Вставить в черновик") }
                }
            }
            VipFeature.Translate -> {
                Text("Для перевода последние 12 текстовых сообщений и новые сообщения этого чата передаются в ${GeminiApi.destination}, пока открыт чат. Участники видят оригинал.")
                listOf("Русский", "English", "Español", "Deutsch", "Français").forEach { lang ->
                    VipChoice(lang, state.translations.language == lang) { state.translations.reset(lang); state.dismiss() }
                }
                TextButton({ state.translations.reset(); state.dismiss() }) { Text("Показывать оригинал") }
            }
            VipFeature.Assistant -> {
                var body by rememberSaveable { mutableStateOf(draft) }
                var result by remember { mutableStateOf("") }
                OutlinedTextField(body, { body = it.take(4096); result = "" }, Modifier.fillMaxWidth(),
                    label = { Text("Черновик") }, enabled = !busy, maxLines = 6)
                Text("При выборе стиля только этот текст отправится в ${GeminiApi.destination}.")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Кратко", "Деловой", "Дружелюбный", "Исправить ошибки").forEach { style ->
                        AssistChip(onClick = { runAction("Не удалось обработать текст. Проверьте подключение и повторите попытку.") {
                            result = VipIntelligence.rewrite(body, style)
                        } }, label = { Text(style) }, enabled = !busy && body.isNotBlank())
                    }
                }
                if (result.isNotBlank()) {
                    Text(result)
                    Button({ changeDraft(result); state.dismiss() }) { Text("Применить к черновику") }
                }
            }
            VipFeature.Business -> {
                var any = false
                listOf("hello" to "Приветствие", "away" to "Нет на месте", "reply" to "Быстрый ответ",
                    "hours" to "Часы работы", "address" to "Адрес").forEach { (key, label) ->
                    val value = prefs.get(key)
                    if (value.isNotBlank()) {
                        any = true
                        Text(label, fontWeight = FontWeight.Bold)
                        OutlinedButton({ changeDraft(listOf(draft, value).filter { it.isNotBlank() }.joinToString("\n")); state.dismiss() }) { Text(value) }
                    }
                }
                if (!any) Text("Сохраните шаблоны в «Настройки → KuoteX VIP → KuoteX для бизнеса».")
            }
            VipFeature.Tasks -> {
                var text by rememberSaveable { mutableStateOf("") }
                val items = parseTasks(text)
                val valid = items.isNotEmpty() && text.lineSequence().count { it.isNotBlank() } <= 20 &&
                    text.lines().all { it.trim().length <= 120 }
                Text("До 20 строк по 120 знаков. В личном облачном чате отметки видны обоим участникам.")
                OutlinedTextField(text, { text = it.take(2500) }, Modifier.fillMaxWidth(), label = { Text("По одной задаче на строку") },
                    minLines = 4, maxLines = 9, isError = text.isNotBlank() && !valid)
                Button({ send(items.joinToString("\n"), vipDocument(tool)); state.dismiss() }, enabled = valid) {
                    Text("Отправить список · ${items.size}")
                }
            }
            VipFeature.Stickers, VipFeature.Emoji, VipFeature.Effects -> {
                val symbols = when (tool) {
                    VipFeature.Stickers -> vipStickers
                    VipFeature.Emoji -> vipEmoji
                    else -> vipEffects
                }
                var chosen by rememberSaveable { mutableStateOf(symbols.first()) }
                var body by rememberSaveable { mutableStateOf(draft) }
                key(chosen) { AnimatedSymbol(chosen, tool == VipFeature.Stickers) }
                SymbolRow(symbols) { chosen = it }
                if (tool == VipFeature.Effects) OutlinedTextField(body, { body = it.take(2000) },
                    Modifier.fillMaxWidth(), label = { Text("Сообщение") }, maxLines = 4)
                Button({
                    send(if (tool == VipFeature.Effects) body else chosen, vipDocument(tool, chosen))
                    state.dismiss()
                }, enabled = tool != VipFeature.Effects || body.isNotBlank()) { Text("Отправить") }
            }
            VipFeature.Protect -> {
                val shared = chat.id.startsWith("direct_")
                val locked = if (shared) protection["value"] == 1L else prefs.enabled("protect.${chat.id}")
                val owned = !shared || protection.isEmpty() || protection["owner"] == prefs.uid
                Text(tool.instructions)
                if (!owned) Text("Отключить защиту может только включивший её собеседник.")
                Button({ runAction("Не удалось изменить защиту. Проверьте соединение.") {
                    if (shared) saveSharedSetting(chat.id, prefs.uid, "protection", if (locked) null else 1)
                    else prefs.save("protect.${chat.id}", !locked)
                    state.dismiss()
                } }, enabled = !busy && owned) { Text(if (locked) "Отключить защиту" else "Защитить чат") }
            }
            VipFeature.Wallpaper -> {
                val local = "wall.${chat.id}"
                var index by rememberSaveable { mutableIntStateOf(prefs.number(local, (sharedWall["value"] as? Long)?.toInt() ?: 0)) }
                Box(Modifier.fillMaxWidth().height(130.dp).background(Color(vipColors[index]), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center) { Text("${chat.title}  ✦", color = Color.White) }
                VipPalette(index) { index = it }
                Button({ prefs.save(local, index); state.dismiss() }) { Text("Только для меня") }
                if (chat.id.startsWith("direct_")) {
                    OutlinedButton({ runAction("Не удалось синхронизировать обои.") {
                        saveSharedSetting(chat.id, prefs.uid, "wallpaper", index)
                        prefs.save(local, null)
                        state.dismiss()
                    } }, enabled = !busy) { Text("Для обоих участников") }
                    if (sharedWall["owner"] == prefs.uid) TextButton({ runAction("Не удалось сбросить фон.") {
                        saveSharedSetting(chat.id, prefs.uid, "wallpaper", null)
                        state.dismiss()
                    } }) { Text("Убрать общие обои") }
                }
                TextButton({ prefs.save(local, null); state.dismiss() }) { Text("Сбросить личный фон") }
            }
            else -> Unit
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun AnimatedSymbol(symbol: String, big: Boolean) {
    var replay by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(symbol, replay) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(1900, easing = LinearEasing))
    }
    Box(Modifier.size(if (big) 158.dp else 100.dp).clickable(onClickLabel = "Повторить эффект") { replay++ }) {
        VipBurst(symbol, progress.value, big)
    }
}

@Composable
internal fun VipMessage(message: Message, allowInteraction: Boolean) {
    val data = remember(message.documentData) { runCatching { JSONObject(message.documentData.orEmpty()) }.getOrNull() }
    val feature = data?.optString("feature")
    if (feature == VipFeature.Tasks.name) {
        CheckList(message, allowInteraction)
    } else {
        val symbol = data?.optString("symbol").orEmpty()
        if (symbol in vipEffects || symbol in vipEmoji || symbol in vipStickers) AnimatedSymbol(symbol, feature == VipFeature.Stickers.name)
        if (message.text != symbol) Text(message.text)
    }
}

@Composable
private fun CheckList(message: Message, allowInteraction: Boolean) {
    val uid = LocalActiveAccount.current?.id ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val items = remember(message.text) { parseTasks(message.text) }
    val remote = message.chatId.startsWith("direct_") && validVipId(message.id)
    val path = if (remote) "chats/${message.chatId}/checklists/${message.id}" else null
    val data = observeVipDocument(path)
    val local = remember(uid) { context.getSharedPreferences("tasks_$uid", Context.MODE_PRIVATE) }
    var localMask by remember(uid, message.id) { mutableIntStateOf(local.getInt(message.id, 0)) }
    val mask = (if (remote) (data["mask"] as? Number)?.toInt() ?: 0 else localMask) and ((1 shl items.size) - 1)
    var pending by remember { mutableStateOf(false) }
    Text("Задачи  ·  ${Integer.bitCount(mask)}/${items.size}", fontWeight = FontWeight.Bold)
    items.forEachIndexed { index, text ->
        val bit = 1 shl index
        val done = mask and bit != 0
        Row(Modifier.clickable(enabled = allowInteraction && !pending) {
            if (path == null) {
                localMask = mask xor bit
                local.edit().putInt(message.id, localMask).apply()
            } else {
                pending = true
                scope.launch {
                    try {
                        val db = FirestoreClientProvider.getFirestore()
                        val doc = db.document(path)
                        db.runTransaction { tx ->
                            val old = tx.get(doc).getLong("mask")?.toInt() ?: 0
                            tx.set(doc, mapOf("mask" to (old xor bit)))
                            true
                        }.await()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { Toast.makeText(context, "Не удалось обновить список", Toast.LENGTH_SHORT).show() }
                    finally { pending = false }
                }
            }
        }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(done, onCheckedChange = null)
            Spacer(Modifier.width(6.dp))
            Text(text, textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
        }
    }
}
