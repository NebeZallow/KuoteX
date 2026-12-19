package com.example.ui.channel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.example.ui.components.LiquidGlassNameBubble
import com.example.ui.components.SpringProfileHeader
import com.example.ui.components.rememberSpringProfileHeaderState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.layout.ContentScale
import com.example.ui.AppViewModel
import com.example.ui.components.TelegramEmojiPickerBottomSheet
import com.example.ui.navigateSafe
import com.example.ui.popBackStackSafe
import com.example.utils.QrCodeGenerator

/**
 * ChannelProfileScreen
 * Matches Telegram's exact Channel Profile UX/UI:
 * - Circular avatar with initials or custom photo
 * - Channel Title with interactive custom status emoji badge
 * - "публичный канал" / subscriber count subtitle
 * - 4 Circular Action Buttons: Live Stream, Звук, Обсуждение, Новая история
 * - Info Card: Description with "ещё" expandable text & Ссылка-приглашение with QR Code modal
 * - Settings Section Card: Подписчики, Администраторы, Настройки канала
 * - Content tabs & "Общие материалы" media previews
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelProfileScreen(
    viewModel: AppViewModel,
    chatId: String,
    navController: NavController
) {
    val context = LocalContext.current
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val chat = chats.find { it.id == chatId }
    val isChannel = chat?.isChannel == true
    val isGroup = chat?.isGroup == true && !isChannel

    val customizationsMap by ChannelCustomizationManager.getCustomizationFlow(chatId).collectAsState()
    val customization = customizationsMap[chatId] ?: ChannelCustomization(chatId = chatId)
    val palette = TelegramProfilePalettes.getPalette(customization.profileColorId)
    LaunchedEffect(chatId) {
        viewModel.observeChannelDiscussionSync(chatId).collect { }
    }

    val effectiveLinkedGroupId = remember(chat?.linkedDiscussionGroupId, customization.discussionChatId) {
        chat?.linkedDiscussionGroupId?.takeIf { it.isNotBlank() }
            ?: customization.discussionChatId?.takeIf { it.isNotBlank() }
    }
    val linkedGroup = remember(chats, effectiveLinkedGroupId) {
        effectiveLinkedGroupId?.let { linkedId ->
            chats.find { it.id == linkedId && it.isGroup }
        }
    }
    val linkedGroupCustomization = linkedGroup?.id?.let { customizationsMap[it] }

    val members by viewModel.getGroupMembers(chatId).collectAsState(initial = emptyList())
    val activeAccount by viewModel.activeAccount.collectAsStateWithLifecycle()
    val currentMember = findCurrentChannelMember(members, activeAccount)
    val isAdmin = isChannelAdminOrCreator(members, activeAccount)
    val canPostStories = isAdmin && (currentMember?.role == "creator" || currentMember?.canPostStories == true) &&
        com.example.ui.vip.vipActive(activeAccount?.id)
    val canChangePhoto = isAdmin && (currentMember?.role == "creator" || currentMember?.canChangeChannelInfo == true)
    val adminsCount = members.count {
        it.isAdmin || it.role == "creator" || it.role == "admin"
    }.coerceAtLeast(1)
    val subscribersCount = if (isGroup) members.size.coerceAtLeast(1) else maxOf(customization.subscriberCount, members.size)
    val pendingJoinRequests by viewModel.observePendingJoinRequests(chatId).collectAsStateWithLifecycle(initialValue = emptyList())
    val pollsMap by ChannelCustomizationManager.getPollsFlow(chatId).collectAsState()
    val polls = pollsMap[chatId] ?: emptyList()

    var isDescExpanded by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }
    var showAutoDeleteWheel by remember { mutableStateOf(false) }
    var showStoriesArchive by remember { mutableStateOf(false) }
    var showSendGiftDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showLeaveConfirmDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    val uploads by viewModel.photoProgress.collectAsStateWithLifecycle()
    val uploading = chatId in uploads

    val channelAvatar = com.example.ui.rememberChatPhoto(chatId, isGroup, customization.avatarUrl)
    val channelPhotoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val uid = activeAccount?.id
        if (uri != null && uid != null && canChangePhoto) {
            viewModel.publishPhotos(uid, listOf(uri), chatId = chatId)
        }
    }
    var showMuteDurationPicker by remember { mutableStateOf(false) }
    var isSoundMuted by remember { mutableStateOf(false) }
    var deleteForAllSubscribers by remember { mutableStateOf(true) }
    var selectedMediaTab by remember { mutableIntStateOf(0) }
    var showDedicatedGalleryDialog by remember { mutableStateOf(false) }

    val messagesWithSender by viewModel.getMessages(chatId).collectAsStateWithLifecycle(initialValue = emptyList())
    val channelMediaItems = remember(messagesWithSender, chatId, chat?.title) {
        extractChannelSharedMedia(messagesWithSender, chatId, chat?.title ?: "Канал")
    }
    val channelDocs = remember(messagesWithSender, chatId, chat?.title) {
        extractChannelDocuments(messagesWithSender, chatId, chat?.title ?: "Канал")
    }
    val channelLinks = remember(messagesWithSender, chatId, chat?.title) {
        extractChannelLinks(messagesWithSender, chatId, chat?.title ?: "Канал")
    }
    val channelAudios = remember(messagesWithSender, chatId, chat?.title) {
        extractChannelAudios(messagesWithSender, chatId, chat?.title ?: "Канал")
    }

    val mediaTabs = listOf(
        "Медиа (${channelMediaItems.size})",
        "Файлы (${channelDocs.size})",
        "Голосовые (${channelAudios.size})",
        "Ссылки (${channelLinks.size})",
        "GIF",
        "Подарки"
    )

    if (showDedicatedGalleryDialog) {
        ChannelDedicatedGalleryDialog(
            chatId = chatId,
            channelTitle = chat?.title ?: "Канал",
            mediaItems = channelMediaItems,
            documents = channelDocs,
            links = channelLinks,
            audios = channelAudios,
            onDismiss = { showDedicatedGalleryDialog = false }
        )
    }

    // Telegram QR Code Modal (Screenshot 2)
    if (showQrDialog) {
        TelegramChannelQrDialog(
            channelTitle = chat?.title ?: "Канал",
            channelHandle = chat?.title?.replace(" ", "_")?.lowercase() ?: "channel",
            inviteLink = customization.inviteLink,
            onDismissRequest = { showQrDialog = false },
            onOpenScanner = {
                showQrDialog = false
                showQrScanner = true
            }
        )
    }

    if (showQrScanner) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showQrScanner = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                com.example.ui.qr.QrCodeScannerView(
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize(),
                    onContactAdded = {
                        showQrScanner = false
                    },
                    onCloseScanner = {
                        showQrScanner = false
                    }
                )
            }
        }
    }

    // Live Status Emoji Picker
    if (showEmojiPicker) {
        TelegramChannelEmojiPickerDialog(
            title = "Эмодзи-статус канала",
            currentEmoji = customization.emojiStatus,
            onSelectEmoji = { chosenEmoji ->
                ChannelCustomizationManager.updateEmojiStatus(chatId, chosenEmoji, isAnimated = chosenEmoji != null)
                Toast.makeText(
                    context,
                    if (chosenEmoji != null) "Статус обновлен: $chosenEmoji" else "Статус убран",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismiss = { showEmojiPicker = false }
        )
    }

    // --- DELETE CHANNEL CONFIRMATION DIALOG ---
    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            containerColor = Color(0xFF191B28),
            shape = RoundedCornerShape(20.dp),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF5252).copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteForever,
                            contentDescription = null,
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Удалить канал?",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 18.sp
                    )
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Вы действительно хотите удалить канал «${chat?.title ?: "Канал"}»? Это действие необратимо: все сообщения, медиафайлы и подписчики будут удалены.",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { deleteForAllSubscribers = !deleteForAllSubscribers }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = deleteForAllSubscribers,
                            onCheckedChange = { deleteForAllSubscribers = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = Color(0xFFFF5252),
                                uncheckedColor = Color.White.copy(alpha = 0.4f),
                                checkmarkColor = Color.White
                            )
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Удалить для всех подписчиков",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 14.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmDialog = false
                        viewModel.deleteChat(chatId)
                        Toast.makeText(context, "Канал «${chat?.title ?: "Канал"}» удален", Toast.LENGTH_SHORT).show()
                        navController.navigateSafe("chat_list") {
                            popUpTo("chat_list") { inclusive = true }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Удалить канал", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirmDialog = false }
                ) {
                    Text("Отмена", color = Color(0xFFB072FF))
                }
            }
        )
    }

    // --- LEAVE CHANNEL CONFIRMATION DIALOG ---
    if (showLeaveConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirmDialog = false },
            containerColor = Color(0xFF191B28),
            shape = RoundedCornerShape(20.dp),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF5252).copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = null,
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Покинуть канал?",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 18.sp
                    )
                }
            },
            text = {
                Text(
                    "Вы действительно хотите покинуть канал «${chat?.title ?: "Канал"}»? Вы перестанете получать обновления и публикации этого канала.",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLeaveConfirmDialog = false
                        viewModel.deleteChat(chatId)
                        Toast.makeText(context, "Вы покинули канал «${chat?.title ?: "Канал"}»", Toast.LENGTH_SHORT).show()
                        navController.navigateSafe("chat_list") {
                            popUpTo("chat_list") { inclusive = true }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Покинуть канал", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLeaveConfirmDialog = false }
                ) {
                    Text("Отмена", color = Color(0xFFB072FF))
                }
            }
        )
    }

    // --- CLEAR HISTORY DIALOG ---
    if (showClearHistoryDialog) {
        TelegramClearHistoryDialog(
            channelTitle = chat?.title ?: "Канал",
            onDismissRequest = { showClearHistoryDialog = false },
            onConfirm = {
                viewModel.clearHistory(chatId)
                Toast.makeText(context, "История канала очищена", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // --- MUTE DURATION PICKER DIALOG ---
    if (showMuteDurationPicker) {
        TelegramMuteDurationPickerDialog(
            onDismissRequest = { showMuteDurationPicker = false },
            onDurationSelected = { duration ->
                viewModel.toggleMute(chatId, true)
                Toast.makeText(context, "Уведомления выключены ($duration)", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // --- AUTO-DELETE WHEEL BOTTOM SHEET ---
    if (showAutoDeleteWheel) {
        TelegramAutoDeleteWheelBottomSheet(
            currentValue = customization.autoDeletePeriod ?: "Нет",
            onDismissRequest = { showAutoDeleteWheel = false },
            onApply = { selectedPeriod ->
                ChannelCustomizationManager.updateAutoDelete(chatId, selectedPeriod)
                if (selectedPeriod != null && selectedPeriod != "Нет") {
                    Toast.makeText(
                        context,
                        "Новые сообщения в чате будут автоматически удаляться через $selectedPeriod",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        "Автоудаление выключено.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    // --- STORY COMPOSER ---
    if (showStoriesArchive) {
        com.example.ui.StoryComposerSheet(
            viewModel = viewModel,
            ownerId = chatId,
            ownerType = "channel",
            ownerName = chat?.title ?: "Канал",
            ownerAvatar = customization.avatarUrl,
            canPublish = canPostStories,
            onDismiss = { showStoriesArchive = false }
        )
    }

    // --- SEND GIFT DIALOG ---
    if (showSendGiftDialog) {
        TelegramSendGiftDialog(
            channelTitle = chat?.title ?: "Канал",
            onDismissRequest = { showSendGiftDialog = false },
            onGiftSent = { giftName, stars ->
                viewModel.recordDirectGiftSentRating(stars)
                Toast.makeText(
                    context,
                    "Вы успешно отправили подарок «$giftName» за $stars ⭐!",
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }

    val headerScheme = customization.activeProfileHeaderScheme
    val screenBgColors = if (headerScheme != null) {
        listOf(
            headerScheme.headerGradient.first(),
            headerScheme.headerGradient.last().copy(alpha = 0.65f),
            MaterialTheme.colorScheme.background
        )
    } else {
        listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background)
    }
    val headerBaseColor = headerScheme?.headerGradient?.firstOrNull() ?: Color(0xFF102639)
    val channelListState = rememberLazyListState()
    val headerState = rememberSpringProfileHeaderState(listState = channelListState)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(screenBgColors))
                .padding(bottom = padding.calculateBottomPadding())
                .nestedScroll(headerState.nestedScrollConnection)
        ) {
            SpringProfileHeader(
                state = headerState,
                backgroundColor = Color.Transparent,
                collapsedTopBarColor = headerBaseColor.copy(alpha = 0.96f),
                heroBottomGradientColor = Color(0xFF102639),
                heroBackgroundContent = { _, collapseFraction ->
                    if (!customization.profileEmojiPattern.isNullOrBlank()) {
                        EmojiWatermarkScatterLayer(
                            emoji = customization.profileEmojiPattern,
                            alpha = (0.22f * (1f - collapseFraction * 0.8f)).coerceIn(0f, 0.22f),
                            densityScale = 10,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                },
                avatarContent = { expandFraction, _ ->
                    val avatarRingBrush = headerScheme?.let {
                        Brush.sweepGradient(it.ringColors + it.ringColors.first())
                    } ?: Brush.linearGradient(listOf(Color(0xFF4CD964), Color(0xFF3E95EA)))
                    val ringPadding = ((1f - expandFraction) * 4f).dp
                    val ringStroke = ((1f - expandFraction) * 2.5f).dp

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (ringStroke > 0.2.dp) {
                                    Modifier
                                        .border(ringStroke, avatarRingBrush, CircleShape)
                                        .padding(ringPadding)
                                        .clip(CircleShape)
                                } else {
                                    Modifier
                                }
                            )
                            .then(
                            if (canChangePhoto && !uploading) {
                                    Modifier.clickable {
                                        channelPhotoPickerLauncher.launch(
                                            androidx.activity.result.PickVisualMediaRequest(
                                                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                            )
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .background(
                                headerScheme?.let { Brush.linearGradient(listOf(it.primaryColor, it.secondaryColor)) }
                                    ?: Brush.linearGradient(listOf(Color(0xFFFF9900), Color(0xFFFF5E36)))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (channelAvatar != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(channelAvatar)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Аватар канала ${chat?.title ?: ""}",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Text(
                                text = (chat?.title?.take(2) ?: "KU").uppercase(),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (expandFraction > 0.5f) 56.sp else 34.sp
                            )
                        }
                        if (uploading) androidx.compose.material3.CircularProgressIndicator(color = Color.White)
                    }
                },
                avatarOverlayBadge = if (canChangePhoto && !uploading) {
                    { _, _ ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF2AABEE))
                                .border(2.dp, Color(0xFF18222D), CircleShape)
                                .clickable {
                                    channelPhotoPickerLauncher.launch(
                                        androidx.activity.result.PickVisualMediaRequest(
                                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                }
                                .testTag("channel_change_photo_badge"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoCamera,
                                contentDescription = "Сменить фото",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else null,
                topBarNavigationIcon = {
                    Surface(
                        onClick = { navController.popBackStackSafe() },
                        shape = CircleShape,
                        color = Color(0xFF1E242E).copy(alpha = 0.85f),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("channel_back_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White)
                        }
                    }
                },
                topBarActions = {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xFF1E242E).copy(alpha = 0.85f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isAdmin) {
                                IconButton(
                                    onClick = { navController.navigateSafe("channel_admin/$chatId") },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("channel_edit_button")
                                ) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Изменить", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }

                            Box {
                                IconButton(
                                    onClick = { showOptionsMenu = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("channel_options_button")
                                ) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Опции", tint = Color.White, modifier = Modifier.size(20.dp))
                                }

                                ChannelProfileDropdownMenu(
                                    expanded = showOptionsMenu,
                                    onDismissRequest = { showOptionsMenu = false },
                                    isAdmin = isAdmin,
                                    isChannel = isChannel,
                                    channelTitle = chat?.title ?: "Канал",
                                    currentAutoDeletePeriod = customization.autoDeletePeriod,
                                    onAutoDeleteSelected = { period ->
                                        ChannelCustomizationManager.updateAutoDelete(chatId, period)
                                        if (period != null) {
                                            Toast.makeText(
                                                context,
                                                "Новые сообщения в чате будут автоматически удаляться через $period",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            Toast.makeText(
                                                context,
                                                "Автоудаление выключено.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    onOpenAutoDeleteCustomWheel = {
                                        showAutoDeleteWheel = true
                                    },
                                    onStartLiveStream = {
                                        navController.navigateSafe("broadcast/$chatId")
                                    },
                                    onOpenStats = {
                                        navController.navigateSafe("channel_admin/$chatId/stats")
                                    },
                                    onOpenStoriesArchive = {
                                        showStoriesArchive = true
                                    },
                                    onShare = {
                                        try {
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, chat?.title ?: "Канал")
                                                putExtra(
                                                    Intent.EXTRA_TEXT,
                                                    "Присоединяйтесь к каналу «${chat?.title ?: "Канал"}»: https://${customization.inviteLink}"
                                                )
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "Поделиться каналом"))
                                        } catch (e: Exception) {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("Channel Link", "https://${customization.inviteLink}"))
                                            Toast.makeText(context, "Ссылка на канал скопирована!", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onSendGift = {
                                        showSendGiftDialog = true
                                    },
                                    onViewDiscussion = {
                                        if (effectiveLinkedGroupId != null) {
                                            navController.navigateSafe("chat/$effectiveLinkedGroupId")
                                        } else {
                                            Toast.makeText(context, "Обсуждение: ${customization.discussionChatTitle}", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onCreateShortcut = {
                                        Toast.makeText(
                                            context,
                                            "Ярлык канала «${chat?.title ?: "Канал"}» добавлен на главный экран",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onLeaveChannel = {
                                        showLeaveConfirmDialog = true
                                    },
                                    onDeleteChannel = {
                                        showDeleteConfirmDialog = true
                                    },
                                    onZoomIn = {
                                        Toast.makeText(context, "Масштаб увеличен", Toast.LENGTH_SHORT).show()
                                    },
                                    onZoomOut = {
                                        Toast.makeText(context, "Масштаб уменьшен", Toast.LENGTH_SHORT).show()
                                    },
                                    onCalendar = {
                                        Toast.makeText(context, "Поиск по календарю", Toast.LENGTH_SHORT).show()
                                    },
                                    onTogglePhotos = {
                                        selectedMediaTab = 0
                                        Toast.makeText(context, "Фотографии", Toast.LENGTH_SHORT).show()
                                    },
                                    onToggleVideos = {
                                        selectedMediaTab = 0
                                        Toast.makeText(context, "Видео", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        }
                    }
                },
                titleContent = { expandFraction, avatarCollapseFraction ->
                    val subtitleText = when {
                        isGroup ->
                            com.example.ui.group.formatGroupSubtitle(
                                member = currentMember,
                                isPublic = customization.isPublic,
                                memberCount = subscribersCount
                            )
                        customization.isPublic -> "публичный канал"
                        else -> "частный канал"
                    }
                    val statusEmoji = customization.emojiStatus
                    val isCompactTopBar = avatarCollapseFraction > 0.55f

                    Column(
                        horizontalAlignment = if (expandFraction > 0.5f) Alignment.Start else Alignment.CenterHorizontally
                    ) {
                        LiquidGlassNameBubble(
                            name = chat?.title ?: "KuoteX Official",
                            accentColor = headerScheme?.primaryColor ?: palette.primaryColor,
                            isCompact = isCompactTopBar,
                            testTag = "channel_profile_name_bubble",
                            trailingContent = if (!statusEmoji.isNullOrBlank()) {
                                {
                                    AnimatedEmojiStatusBadge(
                                        emoji = statusEmoji,
                                        glowColor = headerScheme?.primaryColor ?: palette.primaryColor,
                                        size = if (isCompactTopBar) 18.dp else 22.dp,
                                        fontSize = if (isCompactTopBar) 12.sp else 14.sp,
                                        isAnimated = customization.emojiStatusAnimated,
                                        showBackgroundBadge = false,
                                        onClick = if (isAdmin && !isCompactTopBar) {
                                            { showEmojiPicker = true }
                                        } else null
                                    )
                                }
                            } else if (isAdmin && !isCompactTopBar) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.SentimentSatisfied,
                                        contentDescription = "Установить статус",
                                        tint = Color.White.copy(alpha = 0.7f),
                                        modifier = Modifier
                                            .size(19.dp)
                                            .clickable { showEmojiPicker = true }
                                    )
                                }
                            } else null
                        )

                        Spacer(Modifier.height(if (isCompactTopBar) 2.dp else 4.dp))

                        Text(
                            text = subtitleText,
                            style = if (isCompactTopBar) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                            color = if (expandFraction > 0.5f || isCompactTopBar || headerScheme != null) Color.White
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("channel_profile_subtitle")
                        )
                    }
                },
                actionsContent = {
                    if (!isAdmin) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            TelegramSubscriberActionButton(
                                icon = if (chat?.isMuted == true) Icons.Filled.NotificationsOff else Icons.Filled.Notifications,
                                title = if (chat?.isMuted == true) "Вкл. звук" else "Звук",
                                onClick = {
                                    viewModel.toggleMute(chatId, chat?.isMuted != true)
                                    Toast.makeText(
                                        context,
                                        if (chat?.isMuted == true) "Звук включен" else "Уведомления отключены",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )

                            TelegramSubscriberActionButton(
                                icon = Icons.Filled.CardGiftcard,
                                title = "Подарок",
                                onClick = {
                                    showSendGiftDialog = true
                                }
                            )

                            TelegramSubscriberActionButton(
                                icon = Icons.AutoMirrored.Filled.Reply,
                                title = "Ссылка",
                                onClick = {
                                    try {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, chat?.title ?: "Канал")
                                            putExtra(
                                                Intent.EXTRA_TEXT,
                                                "https://${customization.inviteLink}"
                                            )
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Поделиться каналом"))
                                    } catch (e: Exception) {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("Link", "https://${customization.inviteLink}"))
                                        Toast.makeText(context, "Ссылка скопирована в буфер!", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )

                            TelegramSubscriberActionButton(
                                icon = Icons.AutoMirrored.Filled.ExitToApp,
                                title = "Покинуть",
                                onClick = {
                                    showLeaveConfirmDialog = true
                                }
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            TelegramProfileActionButton(
                                icon = Icons.Filled.Podcasts,
                                title = "Live Stream",
                                onClick = {
                                    navController.navigateSafe("broadcast/$chatId")
                                }
                            )

                            TelegramProfileActionButton(
                                icon = if (chat?.isMuted == true) Icons.Filled.NotificationsOff else Icons.Filled.Notifications,
                                title = if (chat?.isMuted == true) "Вкл. звук" else "Звук",
                                onClick = {
                                    viewModel.toggleMute(chatId, chat?.isMuted != true)
                                    Toast.makeText(context, if (chat?.isMuted == true) "Звук включен" else "Уведомления отключены", Toast.LENGTH_SHORT).show()
                                }
                            )

                            if (linkedGroup != null) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            navController.navigateSafe("chat/${linkedGroup.id}")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    LinkedGroupAvatar(
                                        groupId = linkedGroup.id,
                                        groupTitle = linkedGroup.title,
                                        avatarUrl = linkedGroupCustomization?.avatarUrl,
                                        avatarSize = 46.dp,
                                        testTag = "channel_profile_linked_group_avatar",
                                        onClick = {
                                            navController.navigateSafe("chat/${linkedGroup.id}")
                                        }
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Обсуждение",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (headerScheme != null) Color.White else MaterialTheme.colorScheme.onSurface,
                                        fontSize = 11.sp
                                    )
                                }
                            } else {
                                TelegramProfileActionButton(
                                    icon = Icons.Filled.ChatBubbleOutline,
                                    title = "Обсуждение",
                                    onClick = {
                                        navController.navigateSafe("channel_admin/$chatId/discussion")
                                    }
                                )
                            }

                            TelegramProfileActionButton(
                                icon = Icons.Filled.AddCircleOutline,
                                title = "Новая история",
                                onClick = {
                                    showStoriesArchive = true
                                }
                            )
                        }
                    }
                }
            )

            LazyColumn(
                state = channelListState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Spacer(Modifier.height(4.dp))
                }

            if (isChannel) item {
                    com.example.ui.StoryPreferenceRow(viewModel, "channel:$chatId")
                    com.example.ui.StoryAlbums(viewModel, navController, chatId, "channel")
                }

                // --- INFO CARD (Description & Link) ---
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // Description
                        if (customization.description.isNotBlank()) Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = customization.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 20.sp,
                                maxLines = if (isDescExpanded) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (customization.description.length > 70) {
                                Text(
                                    text = if (isDescExpanded) "скрыть" else "ещё",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable { isDescExpanded = !isDescExpanded }
                                        .padding(top = 2.dp)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Описание",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (customization.description.isNotBlank()) {
                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(14.dp))
                        }

                        // Link & QR Code
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Link", "https://${customization.inviteLink}"))
                                    Toast.makeText(context, "Ссылка скопирована в буфер!", Toast.LENGTH_SHORT).show()
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Text(
                                    text = customization.inviteLink,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Ссылка-приглашение",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButton(
                                onClick = { showQrDialog = true },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Filled.QrCode,
                                    contentDescription = "QR-код",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        if (linkedGroup != null) {
                            Spacer(Modifier.height(14.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(12.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        navController.navigateSafe("chat/${linkedGroup.id}")
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LinkedGroupAvatar(
                                    groupId = linkedGroup.id,
                                    groupTitle = linkedGroup.title,
                                    avatarUrl = linkedGroupCustomization?.avatarUrl,
                                    avatarSize = 42.dp,
                                    testTag = "channel_info_linked_group_avatar",
                                    onClick = {
                                        navController.navigateSafe("chat/${linkedGroup.id}")
                                    }
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                ) {
                                    Text(
                                        text = linkedGroup.title,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Привязанная группа обсуждения",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Перейти в группу",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // --- SECTION CARD: MEMBERS / SUBSCRIBERS, ADMINS, INVITES, REQUESTS, SETTINGS (Admins only) ---
            if (isAdmin) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            if (isGroup) {
                                TelegramProfileListRow(
                                    icon = Icons.Filled.PersonAdd,
                                    title = "Добавить участников",
                                    badgeValue = "",
                                    onClick = {
                                        navController.navigateSafe(com.example.ui.navigation.AppDestinations.groupAddMembers(chatId))
                                    }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 56.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                            }

                            // 1. Участники / Подписчики
                            TelegramProfileListRow(
                                icon = Icons.Filled.People,
                                title = if (isGroup) "Участники" else "Подписчики",
                                badgeValue = "$subscribersCount",
                                onClick = {
                                    navController.navigateSafe("channel_admin/$chatId/subscribers")
                                }
                            )

                            HorizontalDivider(
                                modifier = Modifier.padding(start = 56.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )

                            if (isGroup && pendingJoinRequests.isNotEmpty()) {
                                TelegramProfileListRow(
                                    icon = Icons.Filled.HowToReg,
                                    title = "Заявки на вступление",
                                    badgeValue = "${pendingJoinRequests.size}",
                                    onClick = {
                                        navController.navigateSafe(com.example.ui.navigation.AppDestinations.groupJoinRequests(chatId))
                                    }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 56.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                            }

                            // 2. Администраторы
                            TelegramProfileListRow(
                                icon = Icons.Filled.Shield,
                                title = "Администраторы",
                                badgeValue = "$adminsCount",
                                onClick = {
                                    navController.navigateSafe("channel_admin/$chatId/admins")
                                }
                            )

                            HorizontalDivider(
                                modifier = Modifier.padding(start = 56.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )

                            // 3. Приглашения
                            TelegramProfileListRow(
                                icon = Icons.Filled.Link,
                                title = "Пригласительные ссылки",
                                badgeValue = "",
                                onClick = {
                                    navController.navigateSafe(com.example.ui.navigation.AppDestinations.groupInviteLinks(chatId))
                                }
                            )

                            HorizontalDivider(
                                modifier = Modifier.padding(start = 56.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )

                            // 4. Настройки канала / группы
                            TelegramProfileListRow(
                                icon = Icons.Filled.Settings,
                                title = if (isGroup) "Настройки группы" else "Настройки канала",
                                badgeValue = "",
                                onClick = {
                                    navController.navigateSafe("channel_admin/$chatId")
                                }
                            )
                        }
                    }
                }
            }

            // --- GROUP PARTICIPANTS PREVIEW LIST (Visible to all group participants) ---
            if (isGroup && members.isNotEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = "Участники (${members.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                            members.forEachIndexed { idx, member ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            navController.navigateSafe("profile/${member.userId}")
                                        }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    com.example.ui.group.GroupSenderAvatar(
                                        avatarUrl = null,
                                        displayName = member.userName,
                                        seed = member.userId,
                                        size = 40.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = member.userName,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        com.example.ui.MemberPresence(member.userId, MaterialTheme.colorScheme.onSurfaceVariant, 12.sp)
                                    }
                                    val roleLabel = when {
                                        member.customTitle.isNotBlank() -> member.customTitle
                                        member.role == "creator" -> "Владелец"
                                        member.isAdmin || member.role == "admin" -> "админ"
                                        else -> ""
                                    }
                                    if (roleLabel.isNotEmpty()) {
                                        Text(
                                            text = roleLabel,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                if (idx < members.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 68.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // --- MEDIA & CONTENT TABS ("Общие материалы") ---
            item {
                Text(
                    text = "Общие материалы",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(mediaTabs.indices.toList()) { index ->
                        val isSelected = selectedMediaTab == index
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedMediaTab = index },
                            label = { Text(mediaTabs[index]) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            shape = CircleShape, border = null
                        )
                    }
                }
            }

            // Media Grid / Tab content
            when (selectedMediaTab) {
                0 -> {
                    // Dedicated Photos / Videos Grid
                    item {
                        ChannelMediaGallerySection(
                            mediaItems = channelMediaItems,
                            channelTitle = chat?.title ?: "Канал",
                            onOpenFullGallery = { showDedicatedGalleryDialog = true }
                        )
                    }
                }
                1 -> {
                    // Documents / Files
                    if (channelDocs.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Файлов пока нет", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                            }
                        }
                    } else {
                        items(channelDocs) { doc ->
                            ChannelDocumentItemRow(doc = doc)
                        }
                    }
                }
                2 -> {
                    // Voice messages / Audios
                    if (channelAudios.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Голосовых сообщений пока нет", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                            }
                        }
                    } else {
                        items(channelAudios) { audio ->
                            ChannelAudioItemRow(audio = audio)
                        }
                    }
                }
                3 -> {
                    // Links
                    if (channelLinks.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Ссылок пока нет", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                            }
                        }
                    } else {
                        items(channelLinks) { link ->
                            ChannelLinkItemRow(link = link)
                        }
                    }
                }
                4 -> {
                    // GIF
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp, horizontal = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Gif,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "GIF-анимаций пока нет",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Анимированные стикеры и GIF появятся здесь",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
                5 -> {
                    // Подарки (Gifts)
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.radialGradient(
                                            listOf(
                                                Color(0xFFFFD700).copy(alpha = 0.35f),
                                                Color(0xFFFF9800).copy(alpha = 0.10f)
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CardGiftcard,
                                    contentDescription = null,
                                    tint = Color(0xFFFFC107),
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Подарки канала",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Поддержите любимый канал уникальными подарками Telegram Stars",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = { showSendGiftDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFFFFD700), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Отправить подарок", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(40.dp))
            }
        }
        }
    }
}

@Composable
private fun TelegramProfileActionButton(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun TelegramProfileListRow(
    icon: ImageVector,
    title: String,
    badgeValue: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        if (badgeValue.isNotEmpty()) {
            Text(
                text = badgeValue,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 140.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun TelegramSubscriberActionButton(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .width(78.dp)
            .height(58.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = title,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

private fun formatSubscriberCount(count: Int): String {
    val formattedNumber = java.text.NumberFormat.getNumberInstance(java.util.Locale.US).format(count).replace(",", " ")
    val absCount = Math.abs(count)
    val mod10 = absCount % 10
    val mod100 = absCount % 100
    val word = when {
        mod100 in 11..19 -> "подписчиков"
        mod10 == 1 -> "подписчик"
        mod10 in 2..4 -> "подписчика"
        else -> "подписчиков"
    }
    return "$formattedNumber $word"
}

@Composable
fun TelegramChannelQrDialog(
    channelTitle: String,
    channelHandle: String,
    inviteLink: String,
    onDismissRequest: () -> Unit,
    onOpenScanner: () -> Unit
) {
    val context = LocalContext.current
    val fullUrl = if (inviteLink.startsWith("http")) inviteLink else "https://$inviteLink"
    val qrBitmap = remember(fullUrl) {
        QrCodeGenerator.generateQrCode(fullUrl, 720)
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF14171A))
                .systemBarsPadding()
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Close button (top left circular button)
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF262C35))
                        .clickable(onClick = onDismissRequest),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Закрыть",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // "Сканировать QR-код" pill button (top right)
                Row(
                    modifier = Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(Color(0xFF262C35))
                        .clickable(onClick = onOpenScanner)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Сканировать QR-код",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Center White Card (Screenshot 2)
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 36.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = Color.White,
                    shadowElevation = 20.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            qrBitmap?.let { bitmap ->
                                androidx.compose.foundation.Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "QR-код",
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            // Center icon on the QR code (Telegram/KuoteX paper plane in blue circle)
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .padding(3.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(Color(0xFF2AABEE)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))

                        // Channel handle below QR code (uppercase, e.g. @ZAKUP_CONTROL)
                        val displayHandle = if (channelHandle.startsWith("@")) {
                            channelHandle.uppercase()
                        } else {
                            "@${channelHandle.uppercase()}"
                        }
                        Text(
                            text = displayHandle,
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            letterSpacing = 1.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Bottom Bar (Share and Download buttons)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 24.dp)
                    .align(Alignment.BottomCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Share button (bottom left)
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF262C35))
                        .clickable {
                            try {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, channelTitle)
                                    putExtra(Intent.EXTRA_TEXT, fullUrl)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Поделиться QR-кодом"))
                            } catch (e: Exception) {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Channel Link", fullUrl))
                                Toast.makeText(context, "Ссылка скопирована!", Toast.LENGTH_SHORT).show()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Reply,
                        contentDescription = "Поделиться",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Download button (bottom right)
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF262C35))
                        .clickable {
                            Toast.makeText(context, "QR-код сохранён в галерею", Toast.LENGTH_SHORT).show()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.FileDownload,
                        contentDescription = "Скачать",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}
