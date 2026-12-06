package com.example.ui.bot

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot

@Composable
fun BfHomeScreen(
    customBots: List<CustomBot>,
    onLearnMore: () -> Unit,
    onCreateNewBot: () -> Unit,
    onSelectBot: (String) -> Unit,
    onOpenInternalBuilder: (String) -> Unit,
    onLaunchMiniApp: (botId: String, url: String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredBots = remember(customBots, searchQuery) {
        if (searchQuery.isBlank()) {
            customBots
        } else {
            val q = searchQuery.trim()
            customBots.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.id.contains(q, ignoreCase = true) ||
                    it.webApps.any { app -> app.title.contains(q, ignoreCase = true) || app.shortName.contains(q, ignoreCase = true) }
            }
        }
    }
    val allInternalApps = remember(customBots, searchQuery) {
        val q = searchQuery.trim()
        customBots.flatMap { bot ->
            bot.webApps.map { app -> bot to app }
        }.filter { (bot, app) ->
            q.isBlank() ||
                app.title.contains(q, ignoreCase = true) ||
                app.shortName.contains(q, ignoreCase = true) ||
                bot.name.contains(q, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BotFatherAvatar(size = 76.dp)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "BotFather",
                    color = BfPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp
                )
                Spacer(Modifier.height(8.dp))
                val subtitle = buildAnnotatedString {
                    append("BotFather is the one bot to rule them all. Use it to create new bot accounts, manage existing bots, and build internal Mini Apps. ")
                    withStyle(SpanStyle(color = BfPalette.BlueLight, fontWeight = FontWeight.Medium)) {
                        append("Learn more >")
                    }
                }
                Text(
                    text = subtitle,
                    color = BfPalette.TextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .clickable(onClick = onLearnMore)
                )
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = BfPalette.Card
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = BfPalette.TextSecondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text("Search", color = BfPalette.TextSecondary, fontSize = 15.sp)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            textStyle = TextStyle(color = BfPalette.TextPrimary, fontSize = 15.sp),
                            cursorBrush = SolidColor(BfPalette.BlueLight),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bf_home_search")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Очистить", tint = BfPalette.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("My bots")
                BfCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(onClick = onCreateNewBot)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("bf_create_new_bot_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.AddCircleOutline,
                            contentDescription = null,
                            tint = BfPalette.BlueLight,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(14.dp))
                        Text(
                            text = "Create a New Bot",
                            color = BfPalette.BlueLight,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    filteredBots.forEach { bot ->
                        BfDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                                .clickable { onSelectBot(bot.id) }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("bf_bot_row_${bot.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BfBotAvatarBadge(bot = bot, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bot.name,
                                    color = BfPalette.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "@${bot.id}" + if (bot.webApps.isNotEmpty()) " • ${bot.webApps.size} Mini App" else "",
                                    color = BfPalette.TextSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = BfPalette.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        if (customBots.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BfSectionHeader("Внутренние Mini Apps")
                        Text(
                            text = "+ Конструктор",
                            color = BfPalette.BlueLight,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clickable { onOpenInternalBuilder(customBots.first().id) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                    BfCard {
                        if (allInternalApps.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenInternalBuilder(customBots.first().id) }
                                    .padding(16.dp)
                            ) {
                                Text(
                                    text = "Создайте внутренний Mini App",
                                    color = BfPalette.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Магазин, запись, дашборд, квиз или свой HTML/JS — работает внутри KuoteX без внешнего сервера.",
                                    color = BfPalette.TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        } else {
                            allInternalApps.forEachIndexed { idx, (bot, app) ->
                                if (idx > 0) BfDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onLaunchMiniApp(bot.id, app.url) }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(BfPalette.Blue.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.WebAsset, contentDescription = null, tint = BfPalette.BlueLight, modifier = Modifier.size(18.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.title,
                                            color = BfPalette.TextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "t.me/${bot.id}/${app.shortName}" + if (app.isInternal) " • Внутренний" else "",
                                            color = BfPalette.TextSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        Icons.Filled.OpenInNew,
                                        contentDescription = "Открыть Mini App",
                                        tint = BfPalette.BlueLight,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BfCreateBotScreen(
    ownerUsername: String?,
    onBotCreated: (CustomBot) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var botName by remember { mutableStateOf("") }
    var aboutText by remember { mutableStateOf("") }
    var rawUsername by remember { mutableStateOf("") }
    var picUri by remember { mutableStateOf<String?>(null) }

    val (formatValid, cleanedUsername) = remember(rawUsername) {
        BotFatherProtocol.validateBotUsernameForMiniApp(rawUsername)
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val targetId = cleanedUsername ?: "newbot"
                picUri = copyPickedImageToBotStorage(context, uri, targetId, "avatar") ?: uri.toString()
            }
        }
    }

    val alreadyTaken = remember(cleanedUsername) {
        cleanedUsername != null && BotRegistry.isUsernameTaken(cleanedUsername)
    }
    val isNameValid = botName.trim().length in 1..64
    val canCreate = isNameValid && formatValid && cleanedUsername != null && !alreadyTaken

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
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
                            .background(BfPalette.Blue)
                            .clickable {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .testTag("bf_new_bot_photo_picker"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!picUri.isNullOrBlank()) {
                            AsyncImage(
                                model = picUri,
                                contentDescription = "Аватар бота",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                Icons.Filled.CameraAlt,
                                contentDescription = "Выбрать фото бота",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "New bot",
                        color = BfPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    )
                }
            }

            item {
                BfOutlinedField(
                    value = botName,
                    onValueChange = { if (it.length <= 64) botName = it },
                    label = "Bot Name",
                    placeholder = "Например, My Helper",
                    modifier = Modifier.testTag("bf_new_bot_name")
                )
            }

            item {
                BfOutlinedField(
                    value = aboutText,
                    onValueChange = { if (it.length <= 120) aboutText = it },
                    label = "About (Optional)",
                    placeholder = "Краткое описание бота",
                    singleLine = false,
                    minLines = 2
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BfOutlinedField(
                        value = rawUsername,
                        onValueChange = { rawUsername = it.replace(" ", "") },
                        label = "Username",
                        placeholder = "username_bot",
                        prefix = { Text("t.me/", color = BfPalette.TextSecondary) },
                        modifier = Modifier.testTag("bf_new_bot_username")
                    )

                    if (rawUsername.isNotBlank()) {
                        val (statusText, statusColor) = when {
                            alreadyTaken -> "Sorry, this username is already taken." to BfPalette.Red
                            formatValid && cleanedUsername != null -> "$cleanedUsername is available." to BfPalette.Green
                            else -> "Username must be 5–32 chars and end in 'bot', 'agent', 'ai', 'app' or 'game'." to BfPalette.Red
                        }
                        Text(
                            text = statusText,
                            color = statusColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    Text(
                        text = "Your bot's username cannot be changed later. It must end in 'bot', or one of the suffixes: 'agent', 'ai', 'app', 'game'.",
                        color = BfPalette.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Button(
            onClick = {
                val clean = cleanedUsername ?: return@Button
                val numericId = BotFatherProtocol.generateBotId()
                val token = BotFatherProtocol.generateTelegramToken(numericId)
                val bot = CustomBot(
                    id = clean,
                    name = botName.trim(),
                    description = aboutText.trim(),
                    category = "Custom",
                    longDescription = aboutText.trim(),
                    oauthToken = token,
                    about = aboutText.trim(),
                    botPicUri = picUri,
                    numericId = numericId,
                    ownerUsername = ownerUsername,
                    monthlyActiveUsers = 1
                )
                BotRegistry.registerCustomBot(bot)
                onBotCreated(bot)
            },
            enabled = canCreate,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("bf_create_bot_submit"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = BfPalette.Blue,
                disabledContainerColor = BfPalette.Blue.copy(alpha = 0.35f)
            )
        ) {
            Text("Create Bot", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
    }
}
