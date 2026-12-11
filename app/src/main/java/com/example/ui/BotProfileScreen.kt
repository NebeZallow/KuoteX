package com.example.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.zIndex
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.AvatarStorageManager
import com.example.data.EntityType
import com.example.ui.bot.BotChatDropdownMenu
import com.example.ui.bot.BotCommandDispatchBus
import com.example.ui.bot.BotDeleteAndBlockDialog
import com.example.ui.bot.BotFatherAvatar
import com.example.ui.bot.BotFatherStudioSheet
import com.example.ui.bot.BotPrivacyPolicyBottomSheet
import com.example.ui.bot.BotReportBottomSheet
import com.example.ui.bot.TelegramVerifiedBadge
import com.example.ui.bot.createBotShortcut
import com.example.ui.bot.saveBotMediaToGallery
import com.example.ui.bot.shareBotLink
import com.example.ui.botapi.BotFather
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import com.example.ui.channel.TelegramAutoDeleteWheelBottomSheet
import com.example.ui.components.LiquidGlassNameBubble
import com.example.ui.components.SpringProfileHeader
import com.example.ui.components.rememberSpringProfileHeaderState
import com.example.ui.navigation.AppDestinations
import com.example.utils.QrCodeGenerator
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun BotProfileScreen(viewModel: AppViewModel, chatId: String, navController: NavController) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val botsRegistryVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val botObj = remember(chatId, botsRegistryVersion) {
        BotRegistry.getBot(chatId)
            ?: BotRegistry.getCustomBots().find { it.id.equals(chatId, ignoreCase = true) }
    }
    val customBot = botObj as? CustomBot
    val isBotFather = chatId.equals("botfather", ignoreCase = true) || botObj is BotFather

    val chat = chats.find { it.id == chatId } ?: Chat(
        id = chatId,
        title = botObj?.name ?: "Bot $chatId",
        lastMessage = "",
        isGroup = false,
        isChannel = false,
        isBot = true
    )

    var showMenu by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }
    var showDeleteAndBlockDialog by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showAutoDeleteDialog by remember { mutableStateOf(false) }
    var showBotFatherStudio by remember { mutableStateOf(false) }
    var isBotFatherStudioMinimized by remember { mutableStateOf(false) }
    var minimizedBotFatherSubBot by remember { mutableStateOf<CustomBot?>(null) }
    var currentAutoDeletePeriod by remember { mutableStateOf<String?>(null) }
    var selectedSharedTab by remember { mutableIntStateOf(0) }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    val rawBotPic = customBot?.botPicUri?.takeIf { it.isNotBlank() }
    var currentBotPic by remember(chat.id, rawBotPic) {
        mutableStateOf(
            if (rawBotPic != null) AvatarStorageManager.getAvatar(context, EntityType.BOT, chat.id, rawBotPic)
            else null
        )
    }

    val botPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && !isBotFather) {
            coroutineScope.launch {
                val savedPath = AvatarStorageManager.saveAvatarFromUri(context, uri, EntityType.BOT, chat.id)
                currentBotPic = savedPath
                BotRegistry.updateBotPic(chat.id, savedPath)
                Toast.makeText(context, "Фото бота обновлено", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val primaryHandle = customBot?.getPrimaryUsername() ?: customBot?.id ?: chat.id
    val botUsername = if (isBotFather) "@BotFather" else "@$primaryHandle"
    val botHandle = botUsername.removePrefix("@")
    val extraUsernames = remember(customBot, botsRegistryVersion) {
        customBot?.getOrderedUsernames()
            ?.filter { it.isActive && !it.username.equals(botHandle, ignoreCase = true) }
            .orEmpty()
    }
    val botAboutText = when {
        isBotFather -> "BotFather — единый официальный бот для создания и управления ботами, Mini Apps и HTML5-играми в KuoteX."
        !customBot?.localizedAbout().isNullOrBlank() -> customBot?.localizedAbout().orEmpty()
        !customBot?.localizedDescription().isNullOrBlank() -> customBot?.localizedDescription().orEmpty()
        !botObj?.longDescription.isNullOrBlank() -> botObj?.longDescription.orEmpty()
        else -> botObj?.description?.takeIf { it.isNotBlank() } ?: "Бот платформы KuoteX"
    }

    val activeUsers by viewModel.getBotActiveUsersCount(chatId).collectAsStateWithLifecycle(initialValue = 0)
    val mauCount = maxOf(activeUsers, customBot?.monthlyActiveUsers ?: 0)
    val subtitleText = when {
        isBotFather -> "официальный бот • Bot Platform"
        mauCount > 0 -> "${NumberFormat.getInstance(Locale("ru", "RU")).format(mauCount)} пользователей в месяц"
        else -> "бот"
    }

    val messages by viewModel.getMessages(chatId).collectAsStateWithLifecycle(initialValue = emptyList())
    val mediaItems = remember(messages) {
        messages.filter { !it.mediaPath.isNullOrBlank() }.reversed()
    }
    val extractedLinks = remember(messages) {
        val urlRegex = Regex("(https?://[^\\s]+|\\bt\\.me/[A-Za-z0-9_/?=&-]+)")
        messages.flatMap { msg ->
            urlRegex.findAll(msg.text).map { it.value }.toList()
        }.distinct().reversed()
    }
    val registeredApps = remember(customBot, botsRegistryVersion) {
        val apps = customBot?.webApps?.toList().orEmpty()
        val legacyUrl = customBot?.miniAppUrl?.takeIf { it.startsWith("https://") || it.startsWith("internal://") }
        if (apps.isEmpty() && legacyUrl != null) {
            listOf(
                com.example.ui.botapi.BotWebApp(
                    shortName = customBot?.miniAppShortName ?: "app",
                    title = customBot?.miniAppTitle ?: chat.title,
                    description = "Mini App",
                    url = legacyUrl
                )
            )
        } else {
            apps
        }
    }

    val headerState = rememberSpringProfileHeaderState(listState = listState)
    val sharedTransitionScope = LocalSharedTransitionScope.current
    val animatedVisibilityScope = LocalAnimatedVisibilityScope.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
                .nestedScroll(headerState.nestedScrollConnection)
        ) {
            SpringProfileHeader(
                state = headerState,
                backgroundColor = MaterialTheme.colorScheme.background,
                collapsedTopBarColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                heroBottomGradientColor = MaterialTheme.colorScheme.background,
                avatarContent = { _, _ ->
                    var avatarBoxModifier: Modifier = Modifier.fillMaxSize()
                    if (!isBotFather) {
                        avatarBoxModifier = avatarBoxModifier.clickable {
                            botPhotoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    }

                    if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                        with(sharedTransitionScope) {
                            avatarBoxModifier = avatarBoxModifier.sharedElement(
                                state = rememberSharedContentState(key = "avatar_${chat.id}"),
                                animatedVisibilityScope = animatedVisibilityScope
                            )
                        }
                    }

                    Box(
                        modifier = avatarBoxModifier,
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isBotFather -> {
                                BotFatherAvatar(
                                    modifier = Modifier.fillMaxSize(),
                                    size = 112.dp
                                )
                            }
                            !currentBotPic.isNullOrBlank() -> {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .allowHardware(false)
                                        .data(currentBotPic)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = "Аватар бота ${chat.title}",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            else -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(0xFF2AABEE), Color(0xFF1A56DB))
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = chat.title.take(1).uppercase().ifBlank { "B" },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 36.sp
                                    )
                                }
                            }
                        }
                    }
                },
                avatarOverlayBadge = { _, _ ->
                    if (!isBotFather) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF2AABEE))
                                .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                                .clickable {
                                    botPhotoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                                .testTag("bot_change_photo_badge"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoCamera,
                                contentDescription = "Сменить фото бота",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                topBarNavigationIcon = {
                    IconButton(
                        onClick = { navController.popBackStack() },
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color.Black.copy(alpha = 0.30f), CircleShape)
                            .testTag("bot_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White)
                    }
                },
                topBarActions = {
                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.30f), CircleShape)
                                .testTag("bot_options_button")
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Опции", tint = Color.White)
                        }
                        BotChatDropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            botName = chat.title,
                            botUsername = botUsername,
                            botAvatarUrl = currentBotPic,
                            isMuted = chat.isMuted,
                            currentAutoDeletePeriod = currentAutoDeletePeriod,
                            onToggleMute = { muted ->
                                viewModel.toggleMute(chatId, muted)
                                Toast.makeText(
                                    context,
                                    if (muted) "Уведомления выключены" else "Уведомления включены",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onAutoDeleteSelected = { period ->
                                currentAutoDeletePeriod = period
                                Toast.makeText(
                                    context,
                                    if (period != null) "Автоудаление: $period" else "Автоудаление выключено",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onOpenAutoDeleteCustomWheel = { showAutoDeleteDialog = true },
                            onCreateShortcut = {
                                createBotShortcut(context, chat.id, chat.title, botUsername, currentBotPic)
                            },
                            onShare = {
                                shareBotLink(context, botUsername, chat.title)
                            },
                            onPrivacyPolicy = {
                                showPrivacyPolicyDialog = true
                            },
                            onSaveToGallery = {
                                if (!currentBotPic.isNullOrBlank()) {
                                    saveBotMediaToGallery(context, coroutineScope, currentBotPic, chat.title)
                                } else {
                                    Toast.makeText(context, "У этого бота нет пользовательского фото", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onReport = { showReportDialog = true },
                            onDeleteAndBlock = { showDeleteAndBlockDialog = true },
                            onClearHistory = {
                                viewModel.clearHistory(chatId)
                                Toast.makeText(context, "История сообщений очищена", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                },
                titleContent = { expandFraction, avatarCollapseFraction ->
                    var titleModifier: Modifier = Modifier
                    if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                        with(sharedTransitionScope) {
                            titleModifier = titleModifier.sharedElement(
                                state = rememberSharedContentState(key = "title_${chat.id}"),
                                animatedVisibilityScope = animatedVisibilityScope
                            )
                        }
                    }

                    val isCompactTopBar = avatarCollapseFraction > 0.55f
                    Column(
                        horizontalAlignment = if (expandFraction > 0.5f) Alignment.Start else Alignment.CenterHorizontally
                    ) {
                        val displayedBotName = if (isBotFather) {
                            "BotFather"
                        } else {
                            customBot?.localizedName()?.takeIf { it.isNotBlank() } ?: chat.title
                        }
                        LiquidGlassNameBubble(
                            name = displayedBotName,
                            textModifier = titleModifier,
                            accentColor = Color(0xFF2AABEE),
                            isCompact = isCompactTopBar,
                            testTag = "bot_profile_name_bubble",
                            trailingContent = if (isBotFather) {
                                {
                                    TelegramVerifiedBadge(
                                        size = if (isCompactTopBar) 15.dp else 18.dp
                                    )
                                }
                            } else null
                        )

                        Spacer(modifier = Modifier.height(if (isCompactTopBar) 2.dp else 4.dp))

                        Text(
                            text = subtitleText,
                            style = if (isCompactTopBar) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("bot_profile_subtitle")
                        )
                    }
                },
                actionsContent = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        BotActionItem(
                            icon = Icons.Filled.ChatBubbleOutline,
                            label = "Чат",
                            onClick = { navController.navigate(AppDestinations.chat(chat.id)) }
                        )
                        AnimatedMuteActionItem(
                            isMuted = chat.isMuted,
                            onClick = { viewModel.toggleMute(chat.id, !chat.isMuted) }
                        )
                        BotActionItem(
                            icon = Icons.Filled.Share,
                            label = "Ссылка",
                            onClick = { shareBotLink(context, botUsername, chat.title) }
                        )
                        if (isBotFather) {
                            BotActionItem(
                                icon = Icons.Filled.Tune,
                                label = "Studio",
                                onClick = {
                                    isBotFatherStudioMinimized = false
                                    showBotFatherStudio = true
                                }
                            )
                        } else {
                            BotActionItem(
                                icon = Icons.Filled.RemoveCircleOutline,
                                label = "Стоп",
                                onClick = { showDeleteAndBlockDialog = true }
                            )
                        }
                    }
                }
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item { Spacer(modifier = Modifier.height(10.dp)) }

                // Telegram "About & Username" card
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Text(
                                text = botAboutText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "О себе",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (isBotFather) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Документация Bot API: core.telegram.org/bots/api",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://core.telegram.org/bots/api"))
                                            )
                                        }
                                    }
                                )
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 12.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            clipboardManager.setText(AnnotatedString("https://t.me/$botHandle"))
                                            Toast.makeText(context, "Ссылка https://t.me/$botHandle скопирована", Toast.LENGTH_SHORT).show()
                                        }
                                ) {
                                    Text(
                                        text = botUsername,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (extraUsernames.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Также: " + extraUsernames.joinToString(", ") { "@${it.username}" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Имя пользователя",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { showQrDialog = true },
                                    modifier = Modifier.testTag("bot_qr_button")
                                ) {
                                    Icon(
                                        Icons.Filled.QrCodeScanner,
                                        contentDescription = "QR-код бота",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }

                // BotFather Studio launcher CTA
                if (isBotFather) {
                    item {
                        Button(
                            onClick = {
                                isBotFatherStudioMinimized = false
                                showBotFatherStudio = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(50.dp)
                                .testTag("open_botfather_studio_btn"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2AABEE))
                        ) {
                            Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Открыть менеджер ботов", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                } else if (customBot != null) {
                    // Owner configuration summary for custom bots
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Параметры бота KuoteX",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Bot ID: ${if (customBot.numericId > 0) customBot.numericId else "—"} • Владелец: ${customBot.ownerUsername ?: "Вы"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Inline Mode: ${if (customBot.isInlineEnabled) "Вкл" else "Выкл"} • Группы: ${if (customBot.allowGroups) "Разрешены" else "Запрещены"} • Privacy Mode: ${if (customBot.privacyModeEnabled) "Вкл" else "Выкл"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!customBot.domain.isNullOrBlank()) {
                                    Text(
                                        text = "Домен: ${customBot.domain}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!customBot.privacyPolicyUrl.isNullOrBlank()) {
                                    Text(
                                        text = "Privacy Policy: ${customBot.privacyPolicyUrl}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { showPrivacyPolicyDialog = true }
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }

                // Real Shared Media / Links / Apps tabs
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val tabs = listOf(
                                "Медиа (${mediaItems.size})",
                                "Ссылки (${extractedLinks.size})",
                                "Mini Apps (${registeredApps.size})"
                            )
                            TabRow(
                                selectedTabIndex = selectedSharedTab,
                                containerColor = Color.Transparent
                            ) {
                                tabs.forEachIndexed { index, title ->
                                    Tab(
                                        selected = selectedSharedTab == index,
                                        onClick = { selectedSharedTab = index },
                                        text = {
                                            Text(
                                                text = title,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                fontSize = 12.sp
                                            )
                                        }
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            ) {
                                when (selectedSharedTab) {
                                    0 -> {
                                        if (mediaItems.isEmpty()) {
                                            Text(
                                                text = "В переписке с ботом пока нет медиафайлов.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(mediaItems.take(12), key = { it.id }) { msg ->
                                                    AsyncImage(
                                                        model = ImageRequest.Builder(context)
                                                            .data(msg.mediaPath)
                                                            .size(240)
                                                            .crossfade(true)
                                                            .build(),
                                                        contentDescription = "Медиа в чате",
                                                        modifier = Modifier
                                                            .size(92.dp)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .clickable {
                                                                navController.navigate(AppDestinations.chat(chat.id))
                                                            },
                                                        contentScale = ContentScale.Crop
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    1 -> {
                                        if (extractedLinks.isEmpty()) {
                                            Text(
                                                text = "Ссылки из сообщений появятся здесь.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                extractedLinks.take(8).forEach { rawLink ->
                                                    val fullUrl = if (rawLink.startsWith("http")) rawLink else "https://$rawLink"
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .clickable {
                                                                runCatching {
                                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fullUrl)))
                                                                }
                                                            }
                                                            .padding(vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(
                                                            Icons.Filled.Link,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            text = rawLink,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    else -> {
                                        if (registeredApps.isEmpty()) {
                                            Text(
                                                text = if (isBotFather) "Создайте Web App для своего бота через команду /newapp." else "У этого бота нет настроенных Mini Apps.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                registeredApps.forEach { app ->
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
                                                            .clickable {
                                                                navController.navigate(AppDestinations.miniApp(chat.id, app.url))
                                                            }
                                                            .padding(10.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(
                                                            Icons.Filled.WebAsset,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                        Spacer(Modifier.width(10.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(app.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                                            Text(
                                                                "t.me/${chat.id}/${app.shortName}",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        Icon(Icons.Filled.OpenInNew, contentDescription = "Открыть", modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }

                // Launch primary Mini App button if configured
                val primaryAppUrl = customBot?.primaryMiniAppForProfile()
                if (primaryAppUrl != null) {
                    val primaryAppTitle = customBot?.takeIf { it.readExtendedConfig().miniAppConfig == null }
                        ?.menuButtonText?.takeIf { it.isNotBlank() } ?: "Открыть приложение"
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Button(
                                onClick = {
                                    navController.navigate(AppDestinations.miniApp(chat.id, primaryAppUrl))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Text(
                                    text = primaryAppTitle,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Открывая это мини-приложение, Вы принимаете Условия использования мини-приложений.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }

                // Grouped Commands Section (tap dispatches command to ChatScreen via BotCommandDispatchBus)
                item {
                    val sections: List<Pair<String, List<Pair<String, String>>>> = if (isBotFather) {
                        listOf(
                            "Основные команды" to listOf(
                                "/newbot" to "создать нового бота",
                                "/mybots" to "управление вашими ботами"
                            ),
                            "Редактирование профиля" to listOf(
                                "/setname" to "изменить имя бота",
                                "/setdescription" to "изменить описание бота",
                                "/setabouttext" to "изменить текст «О себе»",
                                "/setuserpic" to "установить фото профиля",
                                "/setcommands" to "настроить список команд",
                                "/setprivacypolicy" to "указать URL политики конфиденциальности",
                                "/deletebot" to "удалить бота"
                            ),
                            "Настройки Bot API" to listOf(
                                "/token" to "получить HTTP API токен",
                                "/revoke" to "перевыпустить токен доступа",
                                "/setinline" to "включить или выключить Inline Mode",
                                "/setinlinegeo" to "запрос геолокации в Inline",
                                "/setinlinefeedback" to "настройка отчётов Inline Feedback",
                                "/setjoingroups" to "разрешить добавление в группы",
                                "/setprivacy" to "переключить Group Privacy Mode",
                                "/setdomain" to "привязать веб-домен для авторизации",
                                "/setmenubutton" to "настроить кнопку меню (Web App)"
                            ),
                            "Веб-приложения (Mini Apps)" to listOf(
                                "/myapps" to "редактировать веб-приложения",
                                "/newapp" to "создать новое веб-приложение",
                                "/listapps" to "список всех веб-приложений",
                                "/editapp" to "редактировать веб-приложение",
                                "/deleteapp" to "удалить веб-приложение"
                            ),
                            "HTML5-игры" to listOf(
                                "/mygames" to "управление играми бота",
                                "/newgame" to "создать новую игру",
                                "/listgames" to "список всех игр",
                                "/editgame" to "редактировать игру",
                                "/deletegame" to "удалить игру"
                            ),
                            "Управление диалогом" to listOf(
                                "/empty" to "очистить текущее поле",
                                "/cancel" to "отменить текущую операцию",
                                "/help" to "справка по всем командам"
                            )
                        )
                    } else {
                        val cmds = if (customBot != null) {
                            customBot.getEffectiveCommandsForChat(isGroup = false, isAdmin = true)
                                .map { ("/" + it.command.removePrefix("/")) to it.description }
                        } else {
                            botObj?.commands.orEmpty()
                                .distinctBy { "/" + it.command.removePrefix("/").lowercase() }
                                .map { ("/" + it.command.removePrefix("/")) to it.description }
                        }
                        if (cmds.isEmpty()) emptyList() else listOf("Команды бота" to cmds)
                    }

                    if (sections.isNotEmpty()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                            ) {
                                sections.forEachIndexed { sectionIndex, (sectionTitle, cmdList) ->
                                    if (sectionIndex > 0) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 10.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        )
                                    }
                                    Text(
                                        text = sectionTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(bottom = 8.dp)
                                    )
                                    cmdList.forEach { (cmd, desc) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    BotCommandDispatchBus.dispatch(chat.id, cmd)
                                                    navController.navigate(AppDestinations.chat(chat.id))
                                                }
                                                .padding(vertical = 7.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Text(
                                                text = cmd,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.width(142.dp)
                                            )
                                            Text(
                                                text = "— $desc",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(50f)
    ) {
        AnimatedVisibility(
            visible = showBotFatherStudio && isBotFatherStudioMinimized,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(animationSpec = tween(220)) { it } + fadeIn(animationSpec = tween(180)),
            exit = slideOutVertically(animationSpec = tween(180)) { it } + fadeOut(animationSpec = tween(140))
        ) {
            com.example.ui.bot.BotFatherMiniAppDockBar(
                title = "BotFather",
                subtitle = minimizedBotFatherSubBot?.let { "${it.name} (@${it.id})" },
                includeNavigationBarsPadding = true,
                onExpand = { isBotFatherStudioMinimized = false },
                onClose = {
                    showBotFatherStudio = false
                    isBotFatherStudioMinimized = false
                    minimizedBotFatherSubBot = null
                }
            )
        }
    }

    if (showBotFatherStudio) {
        val activeAcc by viewModel.activeAccount.collectAsStateWithLifecycle()
        val contactsList by viewModel.contacts.collectAsStateWithLifecycle()
        com.example.ui.bot.BotFatherMiniAppSheet(
            ownerUsername = activeAcc?.username,
            contacts = contactsList,
            isMinimized = isBotFatherStudioMinimized,
            onMinimizeChange = { isBotFatherStudioMinimized = it },
            onSelectedBotChanged = { minimizedBotFatherSubBot = it },
            onDismiss = {
                showBotFatherStudio = false
                isBotFatherStudioMinimized = false
                minimizedBotFatherSubBot = null
            },
            onEnsureBotChat = { newBotChat -> viewModel.addBot(newBotChat) },
            onDeleteBotChat = { deletedBotId -> viewModel.deleteChat(deletedBotId) },
            onOpenBotChat = { targetBotId ->
                navController.navigate(AppDestinations.chat(targetBotId))
            },
            onOpenBotProfile = { targetBotId ->
                val resolvedProfileId = targetBotId?.takeIf { it.isNotBlank() } ?: "botfather"
                if (resolvedProfileId.equals(chatId, ignoreCase = true)) {
                    isBotFatherStudioMinimized = true
                } else {
                    navController.navigate(AppDestinations.profile(resolvedProfileId))
                }
            },
            onSubmitReport = { targetBot, reason, comment ->
                val targetId = targetBot?.id ?: "botfather"
                val targetName = targetBot?.name ?: "BotFather"
                val targetHandle = targetBot?.let { "@${it.getPrimaryUsername()}" } ?: "@BotFather"
                viewModel.submitContentReport(
                    messageId = "miniapp_${targetId}_${System.currentTimeMillis()}",
                    chatId = targetId,
                    senderId = targetId,
                    senderDisplayName = targetName,
                    senderUsername = targetHandle,
                    messageText = "[Жалоба из BotFather Mini App]: ${targetBot?.description ?: "BotFather Mini App"}",
                    reasonCategory = reason,
                    userComment = comment
                )
            },
            onLaunchMiniApp = { targetBotId, appUrl ->
                navController.navigate(AppDestinations.miniApp(targetBotId, appUrl))
            }
        )
    }

    if (showReportDialog) {
        BotReportBottomSheet(
            botName = chat.title,
            botUsername = botUsername,
            onDismissRequest = { showReportDialog = false },
            onSubmitReport = { reasonCategory, userComment, shouldBlock ->
                viewModel.submitContentReport(
                    messageId = "bot_${chat.id}_${System.currentTimeMillis()}",
                    chatId = chat.id,
                    senderId = chat.id,
                    senderDisplayName = chat.title,
                    senderUsername = botUsername,
                    messageText = "[Жалоба на профиль бота]: $botAboutText",
                    reasonCategory = reasonCategory,
                    userComment = userComment
                )
                if (shouldBlock) {
                    viewModel.blockUser(chat.id)
                    viewModel.deleteChat(chat.id)
                    navController.popBackStack()
                }
                Toast.makeText(context, "Жалоба отправлена модераторам", Toast.LENGTH_SHORT).show()
                showReportDialog = false
            }
        )
    }

    if (showPrivacyPolicyDialog) {
        BotPrivacyPolicyBottomSheet(
            botName = chat.title,
            botUsername = botUsername,
            privacyPolicyUrl = customBot?.privacyPolicyUrl,
            onDismissRequest = { showPrivacyPolicyDialog = false }
        )
    }

    if (showDeleteAndBlockDialog) {
        BotDeleteAndBlockDialog(
            botName = chat.title,
            botUsername = botUsername,
            onDismissRequest = { showDeleteAndBlockDialog = false },
            onConfirm = {
                viewModel.blockUser(chat.id)
                viewModel.deleteChat(chat.id)
                Toast.makeText(context, "Бот ${chat.title} заблокирован", Toast.LENGTH_SHORT).show()
                navController.popBackStack()
            }
        )
    }

    if (showAutoDeleteDialog) {
        TelegramAutoDeleteWheelBottomSheet(
            currentValue = currentAutoDeletePeriod,
            onDismissRequest = { showAutoDeleteDialog = false },
            onApply = { period ->
                currentAutoDeletePeriod = period
                Toast.makeText(
                    context,
                    if (period != null) "Автоудаление установлено: $period" else "Автоудаление выключено",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showQrDialog) {
        var selectedThemeIndex by remember { mutableIntStateOf(0) }
        val themes = listOf(
            listOf(Color(0xFF19376D), Color(0xFF2AABEE)),
            listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)),
            listOf(Color(0xFF00C9FF), Color(0xFF92FE9D)),
            listOf(Color(0xFFFC4A1A), Color(0xFFF7B733)),
            listOf(Color(0xFF1D976C), Color(0xFF93F9B9))
        )
        val qrLink = "https://t.me/$botHandle"
        val qrBitmap = remember(qrLink) {
            QrCodeGenerator.generateQrCode(qrLink, size = 512)
        }

        ModalBottomSheet(
            onDismissRequest = { showQrDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxHeight(0.88f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 32.dp, vertical = 16.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(themes[selectedThemeIndex])),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        modifier = Modifier.size(250.dp),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (qrBitmap != null) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "QR-код бота $botUsername",
                                        modifier = Modifier.size(168.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                                if (isBotFather) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .background(Color.White, CircleShape)
                                            .padding(3.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        BotFatherAvatar(size = 36.dp)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = botUsername.uppercase(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                        }
                    }
                }

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(horizontal = 32.dp)
                ) {
                    items(themes.size) { index ->
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Brush.linearGradient(themes[index]))
                                .clickable { selectedThemeIndex = index }
                                .then(
                                    if (selectedThemeIndex == index) {
                                        Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Button(
                        onClick = {
                            shareBotLink(context, botUsername, chat.title)
                            showQrDialog = false
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Поделиться")
                    }

                    Button(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(qrLink))
                            Toast.makeText(context, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
                            showQrDialog = false
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Скопировать")
                    }
                }
            }
        }
    }
}

@Composable
fun BotActionItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp)
            .width(64.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun AnimatedMuteActionItem(isMuted: Boolean, onClick: () -> Unit) {
    val transition = updateTransition(targetState = isMuted, label = "muteTransition")
    val lineProgress by transition.animateFloat(
        transitionSpec = { tween(durationMillis = 300) },
        label = "lineProgress"
    ) { muted ->
        if (muted) 1f else 0f
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp)
            .width(64.dp)
    ) {
        Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.NotificationsNone,
                contentDescription = "Звук",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(28.dp)
            )
            val lineColor = MaterialTheme.colorScheme.onSurface
            Canvas(modifier = Modifier.matchParentSize()) {
                val strokeWidth = 2.dp.toPx()
                val startOffset = Offset(size.width * 0.8f, size.height * 0.2f)
                val endOffset = Offset(size.width * 0.2f, size.height * 0.8f)

                if (lineProgress > 0f) {
                    val currentEnd = Offset(
                        startOffset.x + (endOffset.x - startOffset.x) * lineProgress,
                        startOffset.y + (endOffset.y - startOffset.y) * lineProgress
                    )
                    drawLine(
                        color = lineColor,
                        start = startOffset,
                        end = currentEnd,
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Звук",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
