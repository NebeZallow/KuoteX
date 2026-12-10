package com.example.ui.bot

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotGameItem
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

@Composable
fun BfGamesScreen(bot: CustomBot, onOpenGame: (String?) -> Unit) {
    val botsVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val games = remember(bot, botsVersion) { bot.games.toList() }
    val inlineEnabled = remember(bot, botsVersion) { bot.isInlineEnabled }
    var pendingDelete by rememberSaveable(bot.id) { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Filled.SportsEsports, null, Modifier.size(56.dp), tint = BfPalette.BlueLight)
                Text("Games", color = BfPalette.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
        item {
            BfCard {
                BfToggleRow(
                    title = "Inline Mode",
                    subtitle = "Inline Mode must be enabled for users to send and play your games from any chat.",
                    checked = inlineEnabled,
                    onCheckedChange = { enabled -> BotRegistry.updateCustomBot(bot.id) { it.isInlineEnabled = enabled } }
                )
            }
        }
        item {
            MiniAppHeading("My Games")
            BfCard {
                BfNavigationRow(
                    icon = Icons.Filled.AddCircleOutline,
                    title = "Create a New Game",
                    titleColor = BfPalette.BlueLight,
                    onClick = { onOpenGame(null) }
                )
            }
        }
        items(games, key = { it.shortName }) { game ->
            BfMediaLinkRow(
                title = game.title,
                shareUrl = game.shareUrl(bot.id),
                cover = game.coverMediaUri,
                optionsLabel = "Game options",
                onEdit = { onOpenGame(game.shortName) },
                onDelete = { pendingDelete = game.shortName },
                thumbnailModifier = Modifier.size(width = 72.dp, height = 40.5.dp),
                placeholderIcon = { Icon(Icons.Filled.SportsEsports, null, tint = BfPalette.BlueLight, modifier = Modifier.size(22.dp)) }
            )
        }
    }
    val shortNameToDelete = pendingDelete
    if (shortNameToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = BfPalette.Card,
            title = { Text("Are you sure?", color = BfPalette.TextPrimary) },
            text = { Text("Are you sure you want to delete this game?", color = BfPalette.TextPrimary) },
            confirmButton = {
                TextButton(onClick = {
                    BotRegistry.updateCustomBot(bot.id) { target ->
                        target.games.removeAll { it.shortName.equals(shortNameToDelete, ignoreCase = true) }
                    }
                    pendingDelete = null
                }) { Text("Delete", color = BfPalette.Red) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Отмена", color = BfPalette.BlueLight) } }
        )
    }
}

@Composable
fun BfGameEditorScreen(bot: CustomBot, shortName: String?, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = remember(bot.id, shortName) { bot.games.firstOrNull { it.shortName.equals(shortName, ignoreCase = true) } }
    val isNew = shortName == null
    var gameName by rememberSaveable(bot.id, shortName) { mutableStateOf(existing?.shortName ?: shortName.orEmpty()) }
    var title by rememberSaveable(bot.id, shortName) { mutableStateOf(existing?.title.orEmpty()) }
    var description by rememberSaveable(bot.id, shortName) { mutableStateOf(existing?.description.orEmpty()) }
    var url by rememberSaveable(bot.id, shortName) { mutableStateOf(existing?.gameUrl.orEmpty()) }
    var cover by rememberSaveable(bot.id, shortName) { mutableStateOf(existing?.coverMediaUri) }
    var saving by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { cover = it.toString() }
    }
    val prefix = BotGameItem.shareUrlPrefix(bot.id).removePrefix("https://")

    MiniAppEditor(if (isNew) "New Game" else "Edit Game", if (isNew) "Create" else "Save", saving, onSave = save@{
        val savedName = shortName ?: gameName.trim().lowercase(Locale.ROOT)
        val savedUrl = BotFatherProtocol.validateGameUrl(url)
        val savedTitle = title.trim()
        val inputError = when {
            isNew && !BotFatherProtocol.validateShortName(savedName) -> "Use 3–30 Latin letters, digits, or underscores for the short name."
            savedTitle.length !in 1..64 -> "Game title must be 1–64 characters."
            savedUrl == null -> "Enter a valid HTTPS game URL."
            else -> null
        }
        if (inputError != null || savedUrl == null) {
            Toast.makeText(context, inputError ?: "Enter a valid HTTPS game URL.", Toast.LENGTH_LONG).show()
            return@save
        }
        val selectedCover = cover
        val savedDescription = description.trim()
        saving = true
        scope.launch {
            try {
                val storedCover = storeGameCover(context, selectedCover, existing?.coverMediaUri)
                var error: String? = "The bot is unavailable."
                BotRegistry.updateCustomBot(bot.id) { target ->
                    val index = target.games.indexOfFirst { it.shortName.equals(savedName, ignoreCase = true) }
                    error = when {
                        isNew && index >= 0 -> "This short name is already in use."
                        !isNew && index < 0 -> "This game has been deleted."
                        else -> {
                            val item = BotGameItem(
                                shortName = savedName,
                                title = savedTitle,
                                description = savedDescription,
                                coverMediaUri = storedCover,
                                gameUrl = savedUrl,
                                createdAt = target.games.getOrNull(index)?.createdAt ?: System.currentTimeMillis()
                            )
                            if (index < 0) target.games.add(item) else target.games[index] = item
                            null
                        }
                    }
                }
                val saveError = error
                if (saveError == null) {
                    if (storedCover != selectedCover && storedCover?.startsWith("file:") == true) {
                        Toast.makeText(context, "Cover saved on this device. It could not be uploaded.", Toast.LENGTH_LONG).show()
                    }
                    onSaved()
                } else {
                    if (storedCover != selectedCover && storedCover?.startsWith("file:") == true) {
                        Uri.parse(storedCover).path?.let { File(it).delete() }
                    }
                    Toast.makeText(context, saveError, Toast.LENGTH_SHORT).show()
                }
            } catch (_: IOException) {
                Toast.makeText(context, "Could not save the cover.", Toast.LENGTH_SHORT).show()
            } finally {
                saving = false
            }
        }
    }) {
        BfCard {
            BoxWithConstraints {
                val prefixWidth = maxWidth * 0.7f
                MiniAppField(
                    value = gameName,
                    onChange = { gameName = it },
                    placeholder = "Short Name",
                    keyboardType = KeyboardType.Ascii,
                    prefix = {
                        Text(prefix, Modifier.widthIn(max = prefixWidth), color = BfPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    readOnly = !isNew
                )
            }
        }
        MiniAppHeading("Metadata")
        BfCard {
            MiniAppMetadataPreview(title, description, cover, onRemove = { cover = null }) {
                picker.launch(arrayOf("image/*"))
            }
            BfDivider()
            MiniAppField(title, { title = it.take(64) }, "Title")
            BfDivider()
            MiniAppField(description, { description = it.take(256) }, "Description", singleLine = false)
            BfDivider()
            MiniAppField(url, { url = it }, "Game URL", keyboardType = KeyboardType.Uri)
        }
    }
}

private suspend fun storeGameCover(context: Context, source: String?, previous: String?): String? {
    val localCover = storePickedMedia(context, source, previous)
    if (source == null || localCover == null || localCover == source) return localCover
    val localUri = Uri.parse(localCover)

    return withContext(Dispatchers.IO) {
        try {
            val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return@withContext localCover
            val storage = FirebaseStorage.getInstance().reference.child("users/$userId/game_covers/${UUID.randomUUID()}")
            val metadata = StorageMetadata.Builder().apply {
                context.contentResolver.getType(Uri.parse(source))?.let { setContentType(it) }
            }.build()
            val upload = storage.putFile(localUri, metadata)
            val hostedUrl = try {
                withTimeoutOrNull(15_000L) {
                    upload.await()
                    storage.downloadUrl.await().takeIf { it.scheme == "https" }?.toString()
                }
            } finally {
                if (!upload.isComplete) upload.cancel()
            }
            if (hostedUrl == null) {
                localCover
            } else {
                localUri.path?.let { File(it).delete() }
                hostedUrl
            }
        } catch (cancelled: CancellationException) {
            localUri.path?.let { File(it).delete() }
            throw cancelled
        } catch (_: Exception) {
            localCover
        }
    }
}

@Composable
fun BfPaymentsScreen(bot: CustomBot) {
    val context = LocalContext.current
    val providers = listOf("Stripe", "YooKassa", "Smart Glocal", "Payme", "Click", "SberPay")
    var selectedProvider by remember { mutableStateOf<String?>(null) }
    var tokenInput by remember { mutableStateOf("") }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { BfSectionHeader("Payment Providers") }
        item {
            BfCard {
                providers.forEachIndexed { idx, provider ->
                    if (idx > 0) BfDivider()
                    val connected = bot.paymentProviders.containsKey(provider)
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            selectedProvider = provider
                            tokenInput = bot.paymentProviders[provider].orEmpty()
                        }.padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(provider, color = BfPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        if (connected) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = BfPalette.Green, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Connected", color = BfPalette.Green, fontSize = 12.sp)
                            }
                        } else {
                            Text("Connect", color = BfPalette.BlueLight, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
    if (selectedProvider != null) {
        AlertDialog(
            onDismissRequest = { selectedProvider = null },
            containerColor = BfPalette.Card,
            title = { Text(selectedProvider!!, color = BfPalette.TextPrimary) },
            text = { BfOutlinedField(value = tokenInput, onValueChange = { tokenInput = it }, label = "Provider Token") },
            confirmButton = {
                TextButton(onClick = {
                    val p = selectedProvider!!
                    BotRegistry.updateCustomBot(bot.id) { target ->
                        if (tokenInput.isBlank()) target.paymentProviders.remove(p) else target.paymentProviders[p] = tokenInput.trim()
                        target.paymentProviderToken = target.paymentProviders.values.firstOrNull()
                    }
                    selectedProvider = null
                    Toast.makeText(context, "Провайдер обновлён", Toast.LENGTH_SHORT).show()
                }) { Text("Save", color = BfPalette.BlueLight) }
            },
            dismissButton = { TextButton(onClick = { selectedProvider = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun BfStarsScreen(bot: CustomBot) {
    val ext = remember(bot.id, bot.extendedConfigJson) { bot.readExtendedConfig() }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BfSectionHeader("Telegram Stars")
        BfCard {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Available Balance", color = BfPalette.TextSecondary, fontSize = 13.sp)
                Text("${ext.starsBalance} ★", color = BfPalette.Orange, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Звёзды начисляются за цифровые товары и платные функции внутри ваших Mini Apps.", color = BfPalette.TextSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun BfTransferOwnershipScreen(bot: CustomBot, onTransferred: () -> Unit) {
    val context = LocalContext.current
    var targetUsername by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BfSectionHeader("Transfer Ownership")
        BfOutlinedField(value = targetUsername, onValueChange = { targetUsername = it }, label = "New Owner @username", placeholder = "@username")
        Button(
            onClick = {
                val clean = targetUsername.trim().removePrefix("@")
                if (clean.length < 3) {
                    Toast.makeText(context, "Укажите корректный username", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                BotRegistry.updateCustomBot(bot.id) { it.ownerUsername = "@$clean" }
                Toast.makeText(context, "Владелец обновлён: @$clean", Toast.LENGTH_SHORT).show()
                onTransferred()
            },
            enabled = targetUsername.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
        ) {
            Text("Transfer Bot", color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}
