package com.example.ui.bot

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.botapi.BotCommand
import com.example.ui.botapi.BotCommandConfig
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotLocalization
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot

@Composable
fun BfBotDashboardScreen(
    bot: CustomBot,
    onNavigate: (BfRoute) -> Unit,
    onOpenBotChat: (String) -> Unit,
    onDeleteBotConfirmed: (CustomBot) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showToken by remember(bot.id) { mutableStateOf(false) }
    var showRevokeDialog by remember { mutableStateOf(false) }
    var deleteStep by remember { mutableIntStateOf(0) }
    val ext = bot.readExtendedConfig()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BfBotAvatarBadge(bot = bot, size = 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bot.name,
                        color = BfPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "@${bot.id}",
                        color = BfPalette.BlueLight,
                        fontSize = 13.sp
                    )
                }
                OutlinedButton(
                    onClick = { onOpenBotChat(bot.id) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BfPalette.Blue.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Чат", color = BfPalette.BlueLight, fontSize = 13.sp)
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("API Token")
                BfCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val rawToken = bot.oauthToken.orEmpty()
                        val display = when {
                            rawToken.isBlank() -> "Не выпущен"
                            showToken -> rawToken
                            else -> rawToken.take(10) + "••••••••••••••••••••"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = display,
                                color = BfPalette.TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(
                                    imageVector = if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Показать токен",
                                    tint = BfPalette.TextSecondary
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (rawToken.isNotBlank()) {
                                        clipboard.setText(AnnotatedString(rawToken))
                                        Toast.makeText(context, "Токен скопирован", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy", fontSize = 14.sp)
                            }
                            OutlinedButton(
                                onClick = { showRevokeDialog = true },
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BfPalette.Orange.copy(alpha = 0.5f))
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = BfPalette.Orange, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Revoke", color = BfPalette.Orange, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Settings")
                BfCard {
                    BfNavigationRow(Icons.Filled.Edit, BfPalette.BlueLight, "Edit Info", onClick = { onNavigate(BfRoute.EditInfo(bot.id)) })
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.Terminal,
                        BfPalette.Green,
                        "Commands",
                        trailingText = "${(bot.commands + bot.customCommands).size}",
                        onClick = { onNavigate(BfRoute.Commands(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.Apps,
                        BfPalette.Blue,
                        "Mini Apps",
                        subtitle = "Внутренние Mini Apps, Menu Button и Launch Screen",
                        trailingText = "${bot.webApps.size}",
                        onClick = { onNavigate(BfRoute.MiniApps(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(Icons.Filled.Settings, BfPalette.TextSecondary, "Bot Settings", onClick = { onNavigate(BfRoute.BotSettings(bot.id)) })
                    BfDivider()
                    BfNavigationRow(Icons.Filled.Key, BfPalette.Orange, "Login Widget", onClick = { onNavigate(BfRoute.LoginWidget(bot.id)) })
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.Cloud,
                        BfPalette.Purple,
                        "Serverless",
                        badgeText = "NEW",
                        trailingText = if (ext.serverlessEnabled) "On" else "Off",
                        onClick = { onNavigate(BfRoute.Serverless(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.SportsEsports,
                        Color(0xFFA78BFA),
                        "Games",
                        trailingText = "${bot.games.size}",
                        onClick = { onNavigate(BfRoute.Games(bot.id)) }
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Monetization")
                BfCard {
                    BfNavigationRow(Icons.Filled.CreditCard, BfPalette.Green, "Payments", onClick = { onNavigate(BfRoute.Payments(bot.id)) })
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.Star,
                        BfPalette.Orange,
                        "Telegram Stars",
                        trailingText = "${ext.starsBalance} ★",
                        onClick = { onNavigate(BfRoute.Stars(bot.id)) }
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Actions")
                BfCard {
                    BfNavigationRow(
                        icon = Icons.Filled.SwapHoriz,
                        iconTint = BfPalette.BlueLight,
                        title = "Transfer Ownership",
                        onClick = { onNavigate(BfRoute.TransferOwnership(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Filled.Delete,
                        iconTint = BfPalette.Red,
                        title = "Delete Bot",
                        titleColor = BfPalette.Red,
                        onClick = { deleteStep = 1 }
                    )
                }
            }
        }
    }

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeDialog = false },
            containerColor = BfPalette.Card,
            title = { Text("Revoke Token?", color = BfPalette.TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Старый HTTP API токен перестанет работать сразу после перевыпуска.", color = BfPalette.TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    val numId = if (bot.numericId > 0) bot.numericId else BotFatherProtocol.generateBotId()
                    val nextToken = BotFatherProtocol.generateTelegramToken(numId)
                    BotRegistry.updateCustomBot(bot.id) {
                        it.numericId = numId
                        it.oauthToken = nextToken
                    }
                    showRevokeDialog = false
                    Toast.makeText(context, "Токен перевыпущен", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Revoke", color = BfPalette.Orange, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeDialog = false }) { Text("Cancel", color = BfPalette.TextSecondary) }
            }
        )
    }

    if (deleteStep == 1) {
        AlertDialog(
            onDismissRequest = { deleteStep = 0 },
            containerColor = BfPalette.Card,
            title = { Text("Delete @${bot.id}?", color = BfPalette.TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Удаление бота сотрёт его токен, Mini Apps и настройки. Это действие нельзя отменить.", color = BfPalette.TextSecondary) },
            confirmButton = {
                TextButton(onClick = { deleteStep = 2 }) {
                    Text("Delete", color = BfPalette.Red, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteStep = 0 }) { Text("Cancel", color = BfPalette.TextSecondary) }
            }
        )
    } else if (deleteStep == 2) {
        AlertDialog(
            onDismissRequest = { deleteStep = 0 },
            containerColor = BfPalette.Card,
            title = { Text("Final Confirmation", color = BfPalette.Red, fontWeight = FontWeight.Bold) },
            text = { Text("Вы абсолютно уверены, что хотите навсегда удалить ${bot.name} (@${bot.id})?", color = BfPalette.TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    deleteStep = 0
                    onDeleteBotConfirmed(bot)
                }) {
                    Text("Yes, Delete Bot", color = BfPalette.Red, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteStep = 0 }) { Text("Cancel", color = BfPalette.TextSecondary) }
            }
        )
    }
}

@Composable
fun BfEditInfoScreen(
    bot: CustomBot,
    onUpdated: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ext = remember(bot.id, bot.extendedConfigJson) { bot.readExtendedConfig() }
    var selectedLang by remember { mutableStateOf("default") }
    var showLangMenu by remember { mutableStateOf(false) }
    var showAddLangDialog by remember { mutableStateOf(false) }

    val activeLoc = ext.localizations.find { it.languageCode == selectedLang }
    var nameInput by remember(selectedLang, bot.id) { mutableStateOf(activeLoc?.name ?: bot.name) }
    var aboutInput by remember(selectedLang, bot.id) { mutableStateOf(activeLoc?.about ?: bot.about) }
    var descInput by remember(selectedLang, bot.id) { mutableStateOf(activeLoc?.description ?: bot.description) }
    var picUri by remember(bot.id) { mutableStateOf(bot.botPicUri) }
    var welcomePicUri by remember(bot.id) { mutableStateOf(bot.descriptionPictureUri) }

    val botPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) picUri = uri.toString()
    }
    val welcomePhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) welcomePicUri = uri.toString()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(BfPalette.Card)
                            .clickable {
                                botPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (!picUri.isNullOrBlank()) {
                            AsyncImage(model = picUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            BfBotAvatarBadge(bot = bot, size = 92.dp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Set New Photo",
                        color = BfPalette.BlueLight,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        modifier = Modifier.clickable {
                            botPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BfSectionHeader("Info")
                    Box {
                        val langTitle = if (selectedLang == "default") "Default" else activeLoc?.languageName ?: selectedLang
                        Text(
                            text = "Localization: $langTitle ▾",
                            color = BfPalette.BlueLight,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clickable { showLangMenu = true }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                        DropdownMenu(expanded = showLangMenu, onDismissRequest = { showLangMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Default") },
                                onClick = { selectedLang = "default"; showLangMenu = false }
                            )
                            ext.localizations.forEach { loc ->
                                DropdownMenuItem(
                                    text = { Text(loc.languageName) },
                                    onClick = { selectedLang = loc.languageCode; showLangMenu = false }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("+ Add Localization", color = BfPalette.BlueLight) },
                                onClick = { showLangMenu = false; showAddLangDialog = true }
                            )
                        }
                    }
                }
            }

            item {
                BfOutlinedField(
                    value = nameInput,
                    onValueChange = { if (it.length <= 64) nameInput = it },
                    label = "Name"
                )
            }

            item {
                BfOutlinedField(
                    value = aboutInput,
                    onValueChange = { if (it.length <= 120) aboutInput = it },
                    label = "About",
                    singleLine = false,
                    minLines = 2
                )
            }

            item {
                BfCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                clipboard.setText(AnnotatedString("https://t.me/${bot.id}"))
                                Toast.makeText(context, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Username", color = BfPalette.TextSecondary, fontSize = 12.sp)
                            Text("t.me/${bot.id}", color = BfPalette.BlueLight, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy username", tint = BfPalette.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BfSectionHeader("Welcome message")
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF1F2B3B),
                        border = BorderStroke(0.75.dp, BfPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            if (!welcomePicUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = welcomePicUri,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Spacer(Modifier.height(10.dp))
                            }
                            Text("What can this bot do?", color = BfPalette.BlueLight, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = descInput.ifBlank { "Добавьте описание, которое пользователь увидит до запуска бота." },
                                color = BfPalette.TextPrimary,
                                fontSize = 14.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            welcomePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Set Welcome Picture")
                    }

                    BfOutlinedField(
                        value = descInput,
                        onValueChange = { if (it.length <= 512) descInput = it },
                        label = "Description",
                        singleLine = false,
                        minLines = 3
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                BotRegistry.updateCustomBot(bot.id) { target ->
                    target.botPicUri = picUri
                    target.descriptionPictureUri = welcomePicUri
                    if (selectedLang == "default") {
                        if (nameInput.isNotBlank()) target.name = nameInput.trim()
                        target.about = aboutInput.trim()
                        target.description = descInput.trim()
                        target.longDescription = descInput.trim()
                    } else {
                        val currentCfg = target.readExtendedConfig()
                        val updatedList = currentCfg.localizations.filterNot { it.languageCode == selectedLang } +
                            BotLocalization(
                                languageCode = selectedLang,
                                languageName = activeLoc?.languageName ?: selectedLang,
                                name = nameInput.trim(),
                                about = aboutInput.trim(),
                                description = descInput.trim()
                            )
                        target.writeExtendedConfig(currentCfg.copy(localizations = updatedList))
                    }
                }
                Toast.makeText(context, "Информация обновлена", Toast.LENGTH_SHORT).show()
                onUpdated()
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
        ) {
            Text("Update", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        }
    }

    if (showAddLangDialog) {
        val languages = listOf("ru" to "Русский", "en" to "English", "es" to "Español", "de" to "Deutsch", "fr" to "Français", "uk" to "Українська")
        AlertDialog(
            onDismissRequest = { showAddLangDialog = false },
            containerColor = BfPalette.Card,
            title = { Text("Add Localization", color = BfPalette.TextPrimary) },
            text = {
                Column {
                    languages.forEach { (code, label) ->
                        Text(
                            text = "$label ($code)",
                            color = BfPalette.BlueLight,
                            fontSize = 15.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val cfg = bot.readExtendedConfig()
                                    if (cfg.localizations.none { it.languageCode == code }) {
                                        BotRegistry.updateCustomBot(bot.id) {
                                            it.writeExtendedConfig(
                                                cfg.copy(localizations = cfg.localizations + BotLocalization(code, label, bot.name, bot.about, bot.description))
                                            )
                                        }
                                    }
                                    selectedLang = code
                                    showAddLangDialog = false
                                }
                                .padding(vertical = 10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddLangDialog = false }) { Text("Закрыть") }
            }
        )
    }
}

@Composable
fun BfCommandsScreen(
    bot: CustomBot,
    onEditCommand: (String?) -> Unit
) {
    val ext = bot.readExtendedConfig()
    val allCommands = remember(bot.commands, bot.customCommands, ext.commandConfigs) {
        val map = linkedMapOf<String, BotCommandConfig>()
        (bot.commands + bot.customCommands).forEach { cmd ->
            val key = cmd.command.removePrefix("/").lowercase()
            map[key] = BotCommandConfig(command = "/$key", description = cmd.description)
        }
        ext.commandConfigs.forEach { cfg ->
            val key = cfg.command.removePrefix("/").lowercase()
            map[key] = cfg.copy(command = "/$key")
        }
        map.values.toList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { BfSectionHeader("Commands") }
        item {
            BfCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEditCommand(null) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = BfPalette.BlueLight, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Add a Command", color = BfPalette.BlueLight, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }

                allCommands.forEach { cmd ->
                    BfDivider()
                    val scopeTags = buildList {
                        if (cmd.scopeDirect) add("DM")
                        if (cmd.scopeGroups) add("Groups")
                        if (cmd.scopeGroupAdmins) add("Admins")
                        if (cmd.ephemeral) add("Ephemeral")
                    }.joinToString(" • ")
                    BfNavigationRow(
                        title = cmd.command,
                        subtitle = "${cmd.description} ($scopeTags)",
                        onClick = { onEditCommand(cmd.command.removePrefix("/")) }
                    )
                }
            }
        }
    }
}

@Composable
fun BfEditCommandScreen(
    bot: CustomBot,
    existingCommandName: String?,
    onDone: () -> Unit
) {
    val ext = bot.readExtendedConfig()
    val existing = ext.commandConfigs.find { it.command.removePrefix("/").equals(existingCommandName, ignoreCase = true) }
        ?: bot.customCommands.find { it.command.removePrefix("/").equals(existingCommandName, ignoreCase = true) }
            ?.let { BotCommandConfig(it.command, it.description) }

    var cmdName by remember { mutableStateOf(existing?.command?.removePrefix("/") ?: "") }
    var cmdDesc by remember { mutableStateOf(existing?.description ?: "") }
    var scopeDirect by remember { mutableStateOf(existing?.scopeDirect ?: true) }
    var scopeGroups by remember { mutableStateOf(existing?.scopeGroups ?: true) }
    var scopeAdmins by remember { mutableStateOf(existing?.scopeGroupAdmins ?: false) }
    var ephemeral by remember { mutableStateOf(existing?.ephemeral ?: false) }

    val cleanCmd = cmdName.trim().removePrefix("/").lowercase().replace(" ", "_")
    val isValid = Regex("^[a-z0-9_]{1,32}$").matches(cleanCmd) && cmdDesc.trim().length in 2..256

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { BfSectionHeader(if (existingCommandName == null) "New command" else "Edit command") }
            item {
                BfOutlinedField(
                    value = cmdName,
                    onValueChange = { cmdName = it },
                    label = "Command",
                    placeholder = "start",
                    prefix = { Text("/", color = BfPalette.BlueLight, fontWeight = FontWeight.Bold) }
                )
            }
            item {
                BfOutlinedField(
                    value = cmdDesc,
                    onValueChange = { if (it.length <= 256) cmdDesc = it },
                    label = "Description",
                    placeholder = "Описание команды",
                    singleLine = false,
                    minLines = 2
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfSectionHeader("Scope")
                    BfCard {
                        BfToggleRow("Direct Messages", checked = scopeDirect, onCheckedChange = { scopeDirect = it })
                        BfDivider()
                        BfToggleRow("Group Chats", checked = scopeGroups, onCheckedChange = { scopeGroups = it })
                        BfDivider()
                        BfToggleRow("Group Administrators", checked = scopeAdmins, onCheckedChange = { scopeAdmins = it })
                        BfDivider()
                        BfToggleRow(
                            title = "Ephemeral Command",
                            subtitle = "Показывать подсказку только в текущем диалоге",
                            checked = ephemeral,
                            onCheckedChange = { ephemeral = it }
                        )
                    }
                }
            }
            if (existingCommandName != null) {
                item {
                    OutlinedButton(
                        onClick = {
                            BotRegistry.updateCustomBot(bot.id) { target ->
                                target.customCommands = target.customCommands.filterNot {
                                    it.command.removePrefix("/").equals(existingCommandName, ignoreCase = true)
                                }
                                val cfg = target.readExtendedConfig()
                                target.writeExtendedConfig(
                                    cfg.copy(
                                        commandConfigs = cfg.commandConfigs.filterNot {
                                            it.command.removePrefix("/").equals(existingCommandName, ignoreCase = true)
                                        }
                                    )
                                )
                            }
                            onDone()
                        },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BfPalette.Red.copy(alpha = 0.5f))
                    ) {
                        Text("Delete Command", color = BfPalette.Red)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                val formatted = "/$cleanCmd"
                val desc = cmdDesc.trim()
                BotRegistry.updateCustomBot(bot.id) { target ->
                    val nextCmds = target.customCommands.filterNot {
                        it.command.removePrefix("/").equals(cleanCmd, ignoreCase = true) ||
                            (existingCommandName != null && it.command.removePrefix("/").equals(existingCommandName, ignoreCase = true))
                    } + BotCommand(formatted, desc)
                    target.customCommands = nextCmds

                    val cfg = target.readExtendedConfig()
                    val nextConfigs = cfg.commandConfigs.filterNot {
                        it.command.removePrefix("/").equals(cleanCmd, ignoreCase = true) ||
                            (existingCommandName != null && it.command.removePrefix("/").equals(existingCommandName, ignoreCase = true))
                    } + BotCommandConfig(formatted, desc, scopeDirect, scopeGroups, scopeAdmins, ephemeral)
                    target.writeExtendedConfig(cfg.copy(commandConfigs = nextConfigs))
                }
                onDone()
            },
            enabled = isValid,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
        ) {
            Text(if (existingCommandName == null) "Add" else "Save", color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}
