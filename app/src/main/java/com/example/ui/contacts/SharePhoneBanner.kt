package com.example.ui.contacts

import android.content.Context
import android.telephony.PhoneNumberUtils
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.FirestoreChatRepositoryImpl
import com.example.data.safeCurrentFirebaseUser
import com.example.ui.AppViewModel
import com.example.ui.Chat
import com.example.ui.attachments.ContactAttachmentPayload
import java.util.Locale

@Composable
internal fun DirectContactBanner(
    viewModel: AppViewModel,
    chat: Chat,
    ownerId: String,
    peerId: String,
    peerName: String,
    expiresIn: Long?,
    chatError: String?,
    hasIncoming: Boolean
) {
    val signedInUid by viewModel.signedInUid.collectAsStateWithLifecycle()
    if (ownerId != signedInUid || chat.id != FirestoreChatRepositoryImpl.getDirectChatId(ownerId, peerId)) return
    if (chat.isContact) {
        SharePhoneBanner(viewModel, chat.id, ownerId, peerId, peerName, expiresIn, chatError)
        return
    }
    if (chat.isActionMenuDismissed || !hasIncoming) return

    var adding by rememberSaveable(ownerId, peerId) { mutableStateOf(false) }
    if (adding) {
        PeerContactSheet(viewModel, peerId, chat.title, onDismiss = { adding = false })
    }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { adding = true }, modifier = Modifier.weight(1f)) {
                Text("Добавить в контакты")
            }
            IconButton(onClick = { viewModel.blockUser(chat.id) }) {
                Icon(Icons.Filled.Block, contentDescription = "Заблокировать", tint = MaterialTheme.colorScheme.error)
            }
            IconButton(onClick = { viewModel.dismissActionMenu(chat.id) }) {
                Icon(Icons.Filled.Close, contentDescription = "Закрыть")
            }
        }
    }
}

// Only Firebase Auth can supply this number. A local profile or an address-book
// entry may have been edited, imported, or saved by another account.
private fun verifiedPhone(ownerId: String): String? = safeCurrentFirebaseUser()
    ?.takeIf { !it.isAnonymous && it.uid == ownerId }
    ?.phoneNumber?.takeIf { it.matches(Regex("\\+[1-9][0-9]{6,14}")) }

@Composable
private fun SharePhoneBanner(
    viewModel: AppViewModel,
    chatId: String,
    ownerId: String,
    peerId: String,
    peerName: String,
    expiresIn: Long?,
    chatError: String?
) {
    val phone = verifiedPhone(ownerId) ?: return
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { context.getSharedPreferences("phone_sharing", Context.MODE_PRIVATE) }
    val key = "${ownerId.length}:$ownerId:$peerId"
    var hidden by remember(key) { mutableStateOf(prefs.getBoolean(key, false)) }
    if (hidden) return

    var confirming by remember(key, phone, peerName) { mutableStateOf(false) }
    var sending by remember(key) { mutableStateOf(false) }
    LaunchedEffect(chatError) {
        if (chatError != null) sending = false
    }
    fun hide() {
        hidden = true
        prefs.edit().putBoolean(key, true).apply()
    }
    fun share() {
        if (sending || !confirming) return
        confirming = false
        val me = viewModel.activeAccount.value
        if (me == null || me.id != ownerId || viewModel.signedInUid.value != ownerId ||
            verifiedPhone(ownerId) != phone ||
            viewModel.contacts.value.none { it.isRegistered && it.id == peerId } ||
            viewModel.chats.value.none { it.id == chatId && it.isContact && !it.isBlocked }
        ) {
            viewModel.setModerationAlert("Не удалось подтвердить номер или получателя. Откройте чат заново.")
            return
        }
        val payload = ContactAttachmentPayload(
            id = ownerId,
            name = me.displayName.ifBlank { me.username }.ifBlank { "Контакт KuoteX" },
            phone = phone,
            isKuoteXProfile = true
        )
        sending = true
        viewModel.sendMessage(
            chatId = chatId,
            senderId = ownerId,
            text = "👤 Контакт",
            expiresIn = expiresIn,
            documentData = payload.toDocumentJson(),
            onSaved = { saved ->
                sending = false
                if (saved.chatId == chatId && saved.senderId == ownerId) hide()
            }
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                modifier = Modifier.weight(1f),
                enabled = !sending,
                onClick = { confirming = true }
            ) {
                if (sending) CircularProgressIndicator(strokeWidth = 2.dp)
                else Text("Показать мой номер телефона")
            }
            IconButton(onClick = { hide() }, enabled = !sending) {
                Icon(Icons.Filled.Close, "Закрыть", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (confirming) {
        val displayPhone = remember(phone) {
            PhoneNumberUtils.formatNumber(phone, Locale.getDefault().country) ?: phone
        }
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Поделиться номером телефона?") },
            text = { Text("Хотите поделиться своим номером телефона $displayPhone с $peerName?") },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text("Отмена") }
            },
            confirmButton = {
                TextButton(onClick = { share() }) { Text("Поделиться контактом") }
            }
        )
    }
}
