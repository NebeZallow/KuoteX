package com.example.ui.bot

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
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

private val BfGamePreviewBubbleBg = Color(0xFF212E3E)
private val BfGameCoverPlaceholderBg = Color(0xFF27394D)

private enum class GamesInfoTopic {
    GAMES,
    INLINE_MODE
}

@Composable
fun BfGamesScreen(
    bot: CustomBot,
    onOpenGame: (String?) -> Unit,
    onOpenInlineSettings: () -> Unit = {}
) {
    val botsVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val games = remember(bot.id, botsVersion) { bot.games.toList() }
    val inlineEnabled = remember(bot.id, botsVersion) { bot.isInlineEnabled }
    val primaryUsername = remember(bot.id, botsVersion) { bot.getPrimaryUsername() }

    var pendingDelete by rememberSaveable(bot.id) { mutableStateOf<String?>(null) }
    var infoTopic by remember { mutableStateOf<GamesInfoTopic?>(null) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isNarrow = maxWidth < 380.dp
        val horizontalPad = if (isNarrow) 12.dp else 16.dp
        val heroIconSize = if (isNarrow) 52.dp else 56.dp

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = horizontalPad,
                    end = horizontalPad,
                    top = if (isNarrow) 12.dp else 16.dp,
                    bottom = 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (isNarrow) 14.dp else 16.dp)
            ) {
                item(key = "games_hero") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (isNarrow) 6.dp else 12.dp,
                                vertical = if (isNarrow) 8.dp else 12.dp
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SportsEsports,
                            contentDescription = "Games",
                            tint = BfSettingLinkBlue,
                            modifier = Modifier.size(heroIconSize)
                        )
                        Text(
                            text = "Games",
                            color = BfPalette.TextPrimary,
                            fontSize = if (isNarrow) 23.sp else 25.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        val heroAnnotated = remember(infoTopic) {
                            buildAnnotatedString {
                                append("You can create HTML5 games for users to play solo or to compete against each other in groups and chats. ")
                                withLink(
                                    LinkAnnotation.Clickable(
                                        tag = "games_read_more",
                                        styles = TextLinkStyles(
                                            style = SpanStyle(
                                                color = BfSettingLinkBlue,
                                                fontWeight = FontWeight.Medium
                                            )
                                        ),
                                        linkInteractionListener = { infoTopic = GamesInfoTopic.GAMES }
                                    )
                                ) {
                                    append("Read more >")
                                }
                            }
                        }
                        Text(
                            text = heroAnnotated,
                            color = BfPalette.TextSecondary,
                            fontSize = if (isNarrow) 13.5.sp else 14.sp,
                            lineHeight = if (isNarrow) 19.sp else 20.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bf_games_hero_read_more")
                        )
                    }
                }

                item(key = "games_inline_toggle") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BfCard {
                            BfSettingsSwitchRow(
                                title = "Inline Mode",
                                checked = inlineEnabled,
                                onCheckedChange = { enabled ->
                                    BotRegistry.updateCustomBot(bot.id) { target ->
                                        target.isInlineEnabled = enabled
                                    }
                                },
                                testTag = "bf_games_inline_mode_switch"
                            )
                        }
                        BfSettingsCaptionText(
                            text = "Inline mode is mandatory for HTML5 games. This lets users access your bot from any chat on Telegram by typing its username.",
                            readMoreLabel = "Read more >",
                            onReadMoreClick = { infoTopic = GamesInfoTopic.INLINE_MODE },
                            testTag = "bf_games_inline_read_more"
                        )
                    }
                }

                item(key = "games_my_games_section") {
                    AnimatedVisibility(
                        visible = inlineEnabled,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "My Games",
                                color = BfPalette.TextPrimary,
                                fontSize = if (isNarrow) 19.sp else 20.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            BfCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .clickable { onOpenGame(null) }
                                        .padding(horizontal = if (isNarrow) 14.dp else 16.dp, vertical = 12.dp)
                                        .testTag("bf_games_create_button"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AddCircleOutline,
                                        contentDescription = "Create a New Game",
                                        tint = BfSettingLinkBlue,
                                        modifier = Modifier.size(23.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = "Create a New Game",
                                        color = BfSettingLinkBlue,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (inlineEnabled) {
                    items(games, key = { it.shortName }) { game ->
                        BfGameListRow(
                            botId = bot.id,
                            game = game,
                            isNarrow = isNarrow,
                            onEdit = { onOpenGame(game.shortName) },
                            onDelete = { pendingDelete = game.shortName }
                        )
                    }
                }
            }
        }
    }

    infoTopic?.let { topic ->
        when (topic) {
            GamesInfoTopic.GAMES -> BfSettingsInfoDialog(
                title = "HTML5 Games",
                body = "Создавайте HTML5-игры для одиночного режима и соревнований в группах. После создания игры пользователи смогут запускать её прямо из чата по ссылке вида kuotex.me/${bot.id}?game=<short_name> или через инлайн-запрос @$primaryUsername.",
                onDismiss = { infoTopic = null }
            )

            GamesInfoTopic.INLINE_MODE -> BfSettingsInfoDialog(
                title = "Inline Mode для игр",
                body = "Чтобы отправлять игры в любой чат через @$primaryUsername, у бота должен быть включён Inline Mode. При отключении Inline Mode список игр сохраняется, но инлайн-вызов и меню создания игр временно скрываются.",
                onDismiss = { infoTopic = null },
                secondaryActionLabel = "Настройки Inline Mode",
                onSecondaryAction = {
                    infoTopic = null
                    onOpenInlineSettings()
                }
            )
        }
    }

    val shortNameToDelete = pendingDelete
    if (shortNameToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = BfPalette.Card,
            title = {
                Text(
                    text = "Are you sure?",
                    color = BfPalette.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to delete this game?",
                    color = BfPalette.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        BotRegistry.updateCustomBot(bot.id) { target ->
                            target.games.removeAll { it.shortName.equals(shortNameToDelete, ignoreCase = true) }
                        }
                        pendingDelete = null
                    },
                    modifier = Modifier.testTag("bf_game_confirm_delete")
                ) {
                    Text("Delete", color = BfPalette.Red, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Отмена", color = BfSettingLinkBlue)
                }
            }
        )
    }
}

@Composable
private fun BfGameListRow(
    botId: String,
    game: BotGameItem,
    isNarrow: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val shareUrl = remember(botId, game.shortName) { game.shareUrl(botId) }
    val thumbWidth = if (isNarrow) 58.dp else 72.dp

    BfCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .clickable(onClick = onEdit)
                .padding(start = if (isNarrow) 12.dp else 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
                .testTag("bf_game_item_${game.shortName}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(thumbWidth)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(BfPalette.HeaderPill),
                contentAlignment = Alignment.Center
            ) {
                if (game.coverMediaUri.isNullOrBlank()) {
                    Icon(
                        imageVector = Icons.Outlined.SportsEsports,
                        contentDescription = game.title,
                        tint = BfSettingLinkBlue,
                        modifier = Modifier.size(if (isNarrow) 20.dp else 22.dp)
                    )
                } else {
                    AsyncImage(
                        model = game.coverMediaUri,
                        contentDescription = game.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = if (isNarrow) 10.dp else 12.dp, end = 4.dp)
            ) {
                Text(
                    text = game.title,
                    color = BfPalette.TextPrimary,
                    fontSize = if (isNarrow) 14.5.sp else 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = shareUrl.removePrefix("https://"),
                    color = BfPalette.TextSecondary,
                    fontSize = if (isNarrow) 12.sp else 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("bf_game_options_${game.shortName}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreHoriz,
                        contentDescription = "Game options",
                        tint = BfPalette.TextSecondary
                    )
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = BfPalette.HeaderPill
                ) {
                    DropdownMenuItem(
                        text = { Text("Copy Link", color = BfPalette.TextPrimary) },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = BfPalette.TextPrimary) },
                        onClick = {
                            menuOpen = false
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText(game.title, shareUrl))
                            Toast.makeText(context, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Edit", color = BfPalette.TextPrimary) },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null, tint = BfPalette.TextPrimary) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = BfPalette.Red) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = BfPalette.Red) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun BfGameEditorScreen(
    bot: CustomBot,
    shortName: String?,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = remember(bot.id, shortName) {
        bot.games.firstOrNull { it.shortName.equals(shortName, ignoreCase = true) }
    }
    val isNew = shortName == null

    var gameName by rememberSaveable(bot.id, shortName) { mutableStateOf(existing?.shortName ?: shortName.orEmpty()) }
    var title by rememberSaveable(bot.id, shortName) { mutableStateOf(existing?.title.orEmpty()) }
    var description by rememberSaveable(bot.id, shortName) { mutableStateOf(existing?.description.orEmpty()) }
    var url by rememberSaveable(bot.id, shortName) { mutableStateOf(existing?.gameUrl.orEmpty()) }
    var cover by rememberSaveable(bot.id, shortName) { mutableStateOf(existing?.coverMediaUri) }
    var saving by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { cover = it.toString() }
    }
    val openMediaPicker: () -> Unit = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun submitGame() {
        val savedName = shortName ?: gameName.trim().lowercase(Locale.ROOT)
        val savedUrl = BotFatherProtocol.validateGameUrl(url)
        val savedTitle = title.trim()
        val inputError = when {
            isNew && !BotFatherProtocol.validateShortName(savedName) ->
                "Use 3–30 Latin letters, digits, or underscores for short_name."
            savedTitle.length !in 1..64 ->
                "Game title must be 1–64 characters."
            savedUrl == null ->
                "Enter a valid HTTPS game URL."
            else -> null
        }
        if (inputError != null || savedUrl == null) {
            Toast.makeText(context, inputError ?: "Enter a valid HTTPS game URL.", Toast.LENGTH_LONG).show()
            return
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
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isNarrow = maxWidth < 380.dp
        val horizontalPad = if (isNarrow) 12.dp else 16.dp

        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = if (isNarrow) 10.dp else 14.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(if (isNarrow) 12.dp else 14.dp)
                ) {
                    Text(
                        text = if (isNew) "New Game" else (existing?.shortName ?: shortName.orEmpty()),
                        color = BfPalette.TextPrimary,
                        fontSize = if (isNarrow) 20.sp else 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    if (isNew) {
                        BfCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "game=",
                                    color = BfPalette.TextPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Normal
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    if (gameName.isEmpty()) {
                                        Text(
                                            text = "short_name",
                                            color = BfPalette.TextSecondary.copy(alpha = 0.72f),
                                            fontSize = 15.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = gameName,
                                        onValueChange = { next ->
                                            gameName = next.filter { ch ->
                                                ch.isLetterOrDigit() || ch == '_'
                                            }.take(30)
                                        },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                                        textStyle = TextStyle(color = BfPalette.TextPrimary, fontSize = 15.5.sp),
                                        cursorBrush = SolidColor(BfSettingLinkBlue),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("bf_game_short_name_input")
                                    )
                                }
                            }
                        }
                    }

                    BfCard {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (isNarrow) 16.dp else 24.dp,
                                    vertical = if (isNarrow) 14.dp else 18.dp
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            BfGamePreviewBubble(
                                title = title,
                                description = description,
                                cover = cover,
                                isNarrow = isNarrow,
                                onPickCover = openMediaPicker
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = openMediaPicker,
                            shape = CircleShape,
                            color = BfPalette.HeaderPill,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("bf_game_pick_cover_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AddAPhoto,
                                    contentDescription = "Set Photo or GIF",
                                    tint = BfPalette.TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Set Photo or GIF",
                                    color = BfPalette.TextPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                        if (!cover.isNullOrBlank()) {
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = { cover = null },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("bf_game_remove_cover_button")
                            ) {
                                Text(
                                    text = "Remove",
                                    color = BfPalette.TextSecondary,
                                    fontSize = 13.5.sp
                                )
                            }
                        }
                    }

                    BfCard {
                        BfGameEditorInputField(
                            value = title,
                            onValueChange = { title = it.take(64) },
                            placeholder = "Title",
                            singleLine = true,
                            testTag = "bf_game_title_input"
                        )
                        BfGameCardDivider()
                        BfGameEditorInputField(
                            value = description,
                            onValueChange = { description = it.take(256) },
                            placeholder = "Description",
                            singleLine = false,
                            testTag = "bf_game_description_input"
                        )
                        BfGameCardDivider()
                        BfGameEditorInputField(
                            value = url,
                            onValueChange = { url = it },
                            placeholder = "Game URL (https://...)",
                            singleLine = true,
                            keyboardType = KeyboardType.Uri,
                            testTag = "bf_game_url_input"
                        )
                    }

                    Text(
                        text = "Upload a cover for your game, 640x360 pixels. Or a GIF, 320x180, 640x360 or 960x540 pixels.",
                        color = BfPalette.TextSecondary,
                        fontSize = if (isNarrow) 12.5.sp else 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BfPalette.Bg)
                    .padding(horizontal = horizontalPad, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Button(
                    onClick = { submitGame() },
                    enabled = !saving,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("bf_game_save_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BfSettingBlueOn,
                        contentColor = Color.White,
                        disabledContainerColor = BfSettingBlueOn.copy(alpha = 0.55f),
                        disabledContentColor = Color.White.copy(alpha = 0.8f)
                    )
                ) {
                    Text(
                        text = when {
                            saving -> "Saving…"
                            isNew -> "Create"
                            else -> "Save"
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun BfGamePreviewBubble(
    title: String,
    description: String,
    cover: String?,
    isNarrow: Boolean,
    onPickCover: () -> Unit
) {
    Surface(
        modifier = Modifier
            .widthIn(max = if (isNarrow) 264.dp else 292.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = BfGamePreviewBubbleBg
    ) {
        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(BfSettingLinkBlue)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(if (isNarrow) 10.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(BfGameCoverPlaceholderBg)
                        .clickable(onClickLabel = "Set Photo or GIF", onClick = onPickCover),
                    contentAlignment = Alignment.Center
                ) {
                    if (cover.isNullOrBlank()) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeWidth = 1.2.dp.toPx()
                            val inset = strokeWidth / 2f
                            drawRoundRect(
                                color = BfSettingLinkBlue,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - strokeWidth, size.height - strokeWidth),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                                style = Stroke(
                                    width = strokeWidth,
                                    pathEffect = PathEffect.dashPathEffect(
                                        floatArrayOf(5.dp.toPx(), 3.dp.toPx())
                                    )
                                )
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.AddAPhoto,
                            contentDescription = "Set Photo or GIF",
                            tint = BfSettingLinkBlue,
                            modifier = Modifier.size(30.dp)
                        )
                    } else {
                        AsyncImage(
                            model = cover,
                            contentDescription = "Game cover",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
                Text(
                    text = title.ifBlank { "Title" },
                    color = BfPalette.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = description.ifBlank { "Description" },
                    color = BfPalette.TextPrimary.copy(alpha = 0.92f),
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun BfGameCardDivider() {
    HorizontalDivider(
        color = Color.White.copy(alpha = 0.06f),
        thickness = 0.75.dp
    )
}

@Composable
private fun BfGameEditorInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    testTag: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                color = BfPalette.TextSecondary.copy(alpha = 0.72f),
                fontSize = 15.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            maxLines = if (singleLine) 1 else 4,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            textStyle = TextStyle(color = BfPalette.TextPrimary, fontSize = 15.5.sp),
            cursorBrush = SolidColor(BfSettingLinkBlue),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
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
