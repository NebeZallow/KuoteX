package com.example.ui.vip

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.Message

@Composable
internal fun ConversationToolsBar(state: VipChatState, prefs: VipPreferences?, peer: Map<String, Any>, isProtected: Boolean) {
    val business = listOf("address", "hours").mapNotNull { peer[it] as? String }.filter { it.isNotBlank() }
    if (business.isNotEmpty()) {
        Text(business.joinToString("  ·  "), Modifier.fillMaxWidth().padding(10.dp, 4.dp), maxLines = 2, fontSize = 12.sp)
    }
    if (isProtected) Text("🔒  Копирование и пересылка отключены", Modifier.padding(horizontal = 12.dp), fontSize = 12.sp)
    if (prefs == null) return
    if (state.chatId == "saved_messages") {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            (listOf("") + vipTags).forEach { tag ->
                FilterChip(state.filter == tag, { state.filter = tag }, { Text(tag.ifBlank { "Все" }) })
            }
        }
    }
    if (state.translations.language.isNotBlank()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(state.translations.notice.ifEmpty { "Перевод · ${state.translations.language}" }, Modifier.weight(1f), fontSize = 13.sp)
            TextButton({ state.translations.reset() }) { Text("Оригинал") }
        }
    }
}

@Composable
internal fun MessageTools(state: VipChatState, message: Message, restricted: Boolean, close: () -> Unit) {
    val tools = buildList {
        if (message.chatId == "saved_messages") add(VipFeature.Tags)
        if (!restricted && canTranscribe(message)) add(VipFeature.Transcript)
        add(VipFeature.Reactions)
    }
    tools.forEach { tool ->
        TextButton(onClick = {
            close()
            state.selected = message
            state.tool = tool
        }) {
            Icon(tool.icon, null, tint = tool.tint)
            Spacer(Modifier.width(10.dp))
            Text(tool.title)
        }
    }
}

@Composable
internal fun VipWallpaper(color: Int?) {
    if (color != null && color in vipColors.indices) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(vipColors[color]).copy(.68f),
            Color(vipColors[(color + 2) % vipColors.size]).copy(.34f)))))
    }
}
