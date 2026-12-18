package com.example.ui.contacts

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.ui.AppViewModel
import com.example.ui.Contact
import com.example.ui.ProfileInitials
import com.example.ui.rememberAccountPhotos
import com.example.ui.rememberPresence
import kotlinx.coroutines.launch

private const val MaxContactNameLength = 128
private const val MaxContactNoteLength = 128

@Composable
fun PeerContactSheet(
    viewModel: AppViewModel,
    peerId: String,
    displayName: String,
    onSaved: ((Contact) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val activeAccount by viewModel.activeAccount.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val owner = rememberSaveable(peerId) { activeAccount?.id.orEmpty() }
    if (owner.isBlank() || activeAccount?.id != owner || owner == peerId) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val context = LocalContext.current
    val existing = contacts.firstOrNull { it.isRegistered && it.id == peerId }
    val scope = rememberCoroutineScope()
    val localPhoto = if (existing != null) rememberContactPhoto(owner, peerId) else null
    var selectedPhoto by rememberSaveable(owner, peerId) { mutableStateOf<Uri?>(null) }
    var removePhoto by rememberSaveable(owner, peerId) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && existing != null && viewModel.activeAccount.value?.id == owner) {
            selectedPhoto = uri
            removePhoto = false
        }
    }
    val preview = selectedPhoto?.toString() ?: localPhoto?.takeUnless { removePhoto }
    PeerContactEditor(
        peerId = peerId,
        displayName = displayName,
        existing = existing,
        avatar = preview ?: rememberAccountPhotos(peerId, thumbnail = true).firstOrNull(),
        status = rememberPresence(peerId, owner)?.label,
        onDismiss = onDismiss,
        pickPhoto = if (existing == null) null else ({
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }),
        clearPhoto = if (preview == null) null else ({
            selectedPhoto = null
            removePhoto = true
        }),
    ) { name, note, onFailure ->
        scope.launch {
            val chosen = selectedPhoto?.takeIf { existing != null }
            val prepared = chosen?.let { prepareContactPhoto(context, it) }
            if (chosen != null && prepared == null) {
                onFailure("Не удалось прочитать фото. Выберите другое изображение.")
                return@launch
            }
            if (viewModel.activeAccount.value?.id != owner) return@launch
            viewModel.savePeerContact(peerId, name, note) { saved, message ->
                if (viewModel.activeAccount.value?.id != owner) return@savePeerContact
                if (!saved) return@savePeerContact onFailure(message)
                scope.launch finish@{
                    if (existing != null && (prepared != null || removePhoto) &&
                        !replaceContactPhoto(context, owner, peerId, prepared)
                    ) {
                        onFailure("Контакт сохранён. Не удалось изменить локальное фото.")
                        return@finish
                    }
                    if (viewModel.activeAccount.value?.id != owner) return@finish
                    if (onSaved == null) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    onSaved?.invoke(Contact(peerId, name, null, isRegistered = true, note = note))
                    onDismiss()
                }
            }
        }
    }
}

@Composable
internal fun PeerContactEditor(
    peerId: String,
    displayName: String,
    existing: Contact?,
    avatar: String?,
    status: String?,
    onDismiss: () -> Unit,
    pickPhoto: (() -> Unit)? = null,
    clearPhoto: (() -> Unit)? = null,
    onSave: (String, String, (String) -> Unit) -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val nameParts = remember(peerId) { existing?.name?.split(' ', limit = 2).orEmpty() }
    var firstName by rememberSaveable(peerId) {
        mutableStateOf((nameParts.firstOrNull() ?: displayName).take(MaxContactNameLength).dropLastWhile { it.isHighSurrogate() })
    }
    var lastName by rememberSaveable(peerId) { mutableStateOf(nameParts.getOrNull(1).orEmpty()) }
    var note by rememberSaveable(peerId) { mutableStateOf(existing?.note.orEmpty()) }
    var error by rememberSaveable(peerId) { mutableStateOf<String?>(null) }
    var saving by remember(peerId) { mutableStateOf(false) }

    val fullName = listOf(firstName.trim(), lastName.trim()).filter(String::isNotBlank).joinToString(" ")
    val canSave = firstName.isNotBlank() && fullName.length <= MaxContactNameLength && !saving

    fun save() {
        if (!canSave || saving) return
        saving = true
        error = null
        keyboard?.hide()
        onSave(fullName, note.trim()) { message ->
            saving = false
            error = message
        }
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val scheme = MaterialTheme.colorScheme
        val fieldColors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        )
        Surface(modifier = Modifier.fillMaxSize(), color = scheme.surface) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(color = scheme.surfaceContainerHigh, shape = CircleShape) {
                        IconButton(enabled = !saving, onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                    }
                    Text(
                        if (existing == null) "Новый контакт" else "Изменить контакт",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(color = scheme.surfaceVariant, shape = CircleShape) {
                        TextButton(onClick = ::save, enabled = canSave, modifier = Modifier.testTag("peer_contact_save")) {
                            if (saving) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text(if (existing == null) "Создать" else "Сохранить")
                            }
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = scheme.surfaceContainer,
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(Modifier.size(60.dp).clip(CircleShape)) {
                                    ProfileInitials(displayName, Modifier.fillMaxSize())
                                    if (avatar != null) {
                                        AsyncImage(
                                            model = avatar, contentDescription = null, contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                Column {
                                    Text(displayName, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOfNotNull("Номер скрыт", status).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                            TextField(
                                value = firstName,
                                onValueChange = { if (it.length <= MaxContactNameLength && '\n' !in it) firstName = it },
                                modifier = Modifier.fillMaxWidth().testTag("peer_contact_name")
                                    .semantics { contentDescription = "Имя" },
                                enabled = !saving,
                                placeholder = { Text("Имя") },
                                singleLine = true,
                                isError = fullName.length > MaxContactNameLength,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                                colors = fieldColors,
                            )
                            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = scheme.outlineVariant)
                            TextField(
                                value = lastName,
                                onValueChange = { if (it.length <= MaxContactNameLength && '\n' !in it) lastName = it },
                                modifier = Modifier.fillMaxWidth().testTag("peer_contact_last_name")
                                    .semantics { contentDescription = "Фамилия" },
                                enabled = !saving,
                                placeholder = { Text("Фамилия (необязательно)") },
                                singleLine = true,
                                isError = fullName.length > MaxContactNameLength,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                                colors = fieldColors,
                            )
                            if (fullName.length > MaxContactNameLength) {
                                Text("Имя и фамилия вместе могут содержать до 128 символов.", Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodySmall, color = scheme.error)
                            }
                        }
                    }
                    Text(
                        "Контакт сохранится в KuoteX. Ваш номер не будет отправлен собеседнику.",
                        Modifier.padding(horizontal = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = scheme.surfaceContainer,
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        TextField(
                            value = note,
                            onValueChange = { if (it.length <= MaxContactNoteLength) note = it },
                            modifier = Modifier.fillMaxWidth().testTag("peer_contact_note")
                                .semantics { contentDescription = "Заметка" },
                            enabled = !saving,
                            placeholder = { Text("Заметка") },
                            trailingIcon = {
                                if (note.isNotEmpty()) Text(
                                    (MaxContactNoteLength - note.length).toString(),
                                    Modifier.padding(horizontal = 8.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            },
                            maxLines = 3,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { save() }),
                            colors = fieldColors,
                        )
                    }
                    Text(
                        "Заметку видите только вы.",
                        Modifier.padding(horizontal = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    if (existing != null && pickPhoto != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = scheme.surfaceContainer,
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Column {
                                TextButton(
                                    onClick = pickPhoto,
                                    enabled = !saving,
                                    modifier = Modifier.fillMaxWidth().testTag("peer_contact_pick_photo"),
                                ) {
                                    Icon(Icons.Filled.AddAPhoto, null, modifier = Modifier.padding(horizontal = 12.dp))
                                    Text("Установить фото контакта", modifier = Modifier.weight(1f))
                                }
                                if (clearPhoto != null) {
                                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                    TextButton(
                                        onClick = clearPhoto,
                                        enabled = !saving,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Вернуть фото профиля") }
                                }
                            }
                        }
                        Text(
                            "Это фото будет видно только вам на этом устройстве.",
                            Modifier.padding(horizontal = 12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    error?.let {
                        HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                        Text(it, Modifier.padding(horizontal = 12.dp), color = scheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
