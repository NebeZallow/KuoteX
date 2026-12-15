package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import com.example.ui.components.LiquidGlassNameBubble
import com.example.ui.components.SpringProfileHeader
import com.example.ui.components.rememberSpringProfileHeaderState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.example.data.AvatarStorageManager
import com.example.data.EntityType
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
import com.example.data.ecosystem.KuoteXEcosystemFirestoreManager
import com.example.data.ecosystem.KuoteXUserGiftDoc
import com.example.ui.Chat
import com.example.ui.gifts.CollectibleGift
import com.example.ui.gifts.CollectibleGiftDetailBottomSheet
import com.example.ui.gifts.GiftLottieArt
import com.example.ui.gifts.PatternedGiftBackdrop
import com.example.ui.gifts.PinnedCollectibleBadge
import com.example.ui.gifts.PinnedGift
import com.example.ui.gifts.PinnedGiftDetailBottomSheet
import com.example.ui.gifts.PinnedGiftsHeader
import com.example.ui.gifts.SenderAvatarBadge
import com.example.ui.gifts.SenderIdentityResolver
import com.example.ui.navigation.AppDestinations
import com.example.ui.rating.UserRatingBottomSheet
import com.example.ui.rating.UserRatingLevelStatusRow
import kotlinx.coroutines.launch

/**
 * Full Telegram-Style ProfileScreen for user accounts in KuoteX.
 * Matches screenshots: Hero Header image with gradient, Quick Action Buttons (Чат, Звук, Звонок, Подарок),
 * Info Card (О себе, Имя пользователя, День рождения), "Добавить в контакты",
 * Tabs row ("Подарки 💕🧸🎁", "Медиа", "Ссылки"), Grid of received gifts with sender badges,
 * and bottom floating/pinned action button "Отправить подарок".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    viewModel: AppViewModel,
    chatId: String,
    navController: NavController,
    ecosystemManager: KuoteXEcosystemFirestoreManager = KuoteXEcosystemFirestoreManager
) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val chat = chats.find { it.id == chatId } ?: Chat(
        id = chatId,
        title = if (chatId == "round") "round #TYANKA #CUTIE" else "User $chatId",
        lastMessage = "",
        isGroup = false,
        isChannel = false,
        isBot = false
    )

    val userPresences by viewModel.userPresences.collectAsStateWithLifecycle()
    val presence = userPresences[chatId]

    val pinnedGiftsMap by ecosystemManager.pinnedGiftsMap.collectAsState()
    val catalogGifts by ecosystemManager.catalogGifts.collectAsState()
    val userPinnedCollectibles by ecosystemManager.userPinnedCollectible.collectAsState()
    val collectibleMarketplace by ecosystemManager.collectibleMarketplaceGifts.collectAsState()

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    // Active pinned collectible gift next to username (e.g. Nail Bracelet #2095)
    val pinnedCollectible = userPinnedCollectibles[chatId] ?: collectibleMarketplace.find { it.ownerName == chatId || it.ownerName == chat.title }

    // Initialize sample gifts if empty and observe real-time Firestore gifts for this profile
    LaunchedEffect(chatId) {
        if (!pinnedGiftsMap.containsKey(chatId) || pinnedGiftsMap[chatId].isNullOrEmpty()) {
            ecosystemManager.initializeUserGiftsIfEmpty(chatId)
        }
        ecosystemManager.observePinnedGifts(chatId).collect {}
    }

    // User's received gifts
    val userGifts = remember(pinnedGiftsMap, catalogGifts, chatId) {
        val rawList = pinnedGiftsMap[chatId] ?: emptyList()
        if (rawList.isEmpty()) {
            // Default sample gifts matching Telegram screenshots
            listOf(
                PinnedGift(
                    id = "g_heart_1",
                    catalogGiftId = "gift_heart_box_008",
                    title = "Сердце с бантом",
                    senderName = "alex",
                    receiverId = chatId,
                    emojiIcon = "💝",
                    backdropColorHex = "#2E081E",
                    accentGlowHex = "#EC4899",
                    upgradeLevel = 2
                ),
                PinnedGift(
                    id = "g_bear_1",
                    catalogGiftId = "gift_teddy_bear_007",
                    title = "Плюшевый Мишка",
                    senderName = "Сестра.",
                    receiverId = chatId,
                    emojiIcon = "🧸",
                    backdropColorHex = "#261E14",
                    accentGlowHex = "#D97706",
                    upgradeLevel = 1
                ),
                PinnedGift(
                    id = "g_bear_2",
                    catalogGiftId = "gift_teddy_bear_007",
                    title = "Плюшевый Мишка",
                    senderName = "round_fan",
                    receiverId = chatId,
                    emojiIcon = "🧸",
                    backdropColorHex = "#261E14",
                    accentGlowHex = "#D97706",
                    upgradeLevel = 1
                ),
                PinnedGift(
                    id = "g_bear_3",
                    catalogGiftId = "gift_teddy_bear_007",
                    title = "Плюшевый Мишка",
                    senderName = "Аноним",
                    receiverId = chatId,
                    emojiIcon = "🧸",
                    backdropColorHex = "#261E14",
                    accentGlowHex = "#D97706",
                    upgradeLevel = 1
                ),
                PinnedGift(
                    id = "g_gold_1",
                    catalogGiftId = "gift_golden_present_009",
                    title = "Золотой Подарок",
                    senderName = "best_friend",
                    receiverId = chatId,
                    emojiIcon = "🎁",
                    backdropColorHex = "#2D2206",
                    accentGlowHex = "#F59E0B",
                    upgradeLevel = 3
                ),
                PinnedGift(
                    id = "g_dragon_1",
                    catalogGiftId = "gift_cyber_dragon_001",
                    title = "Cyber Dragon 2026",
                    senderName = "durov",
                    receiverId = chatId,
                    emojiIcon = "🐉",
                    backdropColorHex = "#1E1B4B",
                    accentGlowHex = "#8B5CF6",
                    upgradeLevel = 4
                )
            )
        } else {
            rawList.map { doc ->
                val catalog = catalogGifts.find { it.catalogGiftId == doc.catalogGiftId }
                PinnedGift.fromUserGift(doc, catalog)
            }
        }
    }

    // Modal & Sheet state
    var selectedGiftDetail by remember { mutableStateOf<PinnedGift?>(null) }
    var selectedCollectibleDetail by remember { mutableStateOf<CollectibleGift?>(null) }
    var showRatingSheet by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }
    val isMuted = chat.isMuted
    var isContactAdded by remember { mutableStateOf(false) }

    // Tab state (0: Подарки, 1: Медиа, 2: Ссылки)
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedGiftFilter by remember { mutableStateOf("Все подарки") }

    val activeAccount by viewModel.activeAccount.collectAsStateWithLifecycle()
    val isMe = activeAccount?.id == chatId
    val profileRatingState by remember(chatId, isMe) {
        viewModel.observeUserRating(userId = chatId, isOwnProfile = isMe)
    }.collectAsStateWithLifecycle(
        initialValue = viewModel.getUserRatingState(userId = chatId, isOwnProfile = isMe)
    )

    // Hero Avatar URLs with persistent avatar storage & Firebase uploads
    var userAvatarsList by remember(chatId) {
        mutableStateOf(
            AvatarStorageManager.getUserAvatarList(
                context = context,
                userId = chatId,
                currentAvatar = if (isMe) activeAccount?.profilePicUrl else null
            )
        )
    }

    LaunchedEffect(chatId) {
        AvatarStorageManager.avatarEvents.collect { event ->
            if (event.entityId == chatId) {
                userAvatarsList = AvatarStorageManager.getUserAvatarList(
                    context = context,
                    userId = chatId
                )
            }
        }
    }

    val actualAvatarCount = userAvatarsList.size.coerceAtLeast(1)
    val profilePagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { actualAvatarCount }
    )
    val currentAvatarIndex = profilePagerState.currentPage.coerceIn(0, actualAvatarCount - 1)

    var isUploadingAvatars by remember { mutableStateOf(false) }
    var uploadStatusText by remember { mutableStateOf("") }
    var showAvatarViewer by remember { mutableStateOf(false) }

    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                isUploadingAvatars = true
                uploadStatusText = "Загрузка фото в Firebase Storage..."
                try {
                    val uploadedUrls = AvatarStorageManager.uploadAvatarsToFirebase(
                        context = context,
                        userId = chatId,
                        sourceUris = uris,
                        onProgress = { current, total ->
                            uploadStatusText = "Загрузка в Firebase Storage: $current/$total"
                        }
                    )
                    val updatedList = AvatarStorageManager.getUserAvatarList(
                        context = context,
                        userId = chatId,
                        currentAvatar = uploadedUrls.firstOrNull()
                    )
                    userAvatarsList = updatedList
                    if (isMe && activeAccount != null) {
                        val primaryAvatar = uploadedUrls.firstOrNull() ?: activeAccount!!.profilePicUrl
                        viewModel.updateProfile(
                            id = activeAccount!!.id,
                            username = activeAccount!!.username,
                            displayName = activeAccount!!.displayName,
                            bio = activeAccount!!.bio,
                            profilePicUrl = primaryAvatar,
                            customStatus = activeAccount!!.customStatus,
                            dateOfBirth = activeAccount!!.dateOfBirth,
                            socialMedia = activeAccount!!.socialMedia
                        )
                    }
                    if (updatedList.isNotEmpty()) {
                        profilePagerState.animateScrollToPage(0)
                    }
                    android.widget.Toast.makeText(
                        context,
                        if (uris.size == 1) "Фото успешно загружено в Firebase Storage!"
                        else "Загружено ${uris.size} фото в Firebase Storage!",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                } catch (e: Exception) {
                    android.widget.Toast.makeText(context, "Ошибка сохранения: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                } finally {
                    isUploadingAvatars = false
                    uploadStatusText = ""
                }
            }
        }
    }

    val listState = rememberLazyListState()
    val headerState = rememberSpringProfileHeaderState(listState = listState)

    if (showAvatarViewer) {
        AvatarViewerDialog(
            avatars = userAvatarsList,
            initialPage = currentAvatarIndex,
            onDismiss = { showAvatarViewer = false }
        )
    }

    Scaffold(
        containerColor = Color(0xFF000000),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            // Floating "Отправить подарок" Button (exact Telegram screenshot #2 reference)
            Surface(
                color = Color(0xFF000000).copy(alpha = 0.9f),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        onClick = {
                            navController.navigate(AppDestinations.giftsMarketplace(chatId, chat.title))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("profile_send_gift_cta"),
                        shape = RoundedCornerShape(26.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC084FC))
                    ) {
                        Text(text = "🎁", fontSize = 18.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Отправить подарок ${chat.title.split(" ").firstOrNull() ?: ""}".trim(),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color.White
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding())
                .nestedScroll(headerState.nestedScrollConnection)
        ) {
            SpringProfileHeader(
                state = headerState,
                backgroundColor = Color(0xFF000000),
                collapsedTopBarColor = Color(0xFF0B0C10).copy(alpha = 0.96f),
                heroBottomGradientColor = Color(0xFF000000),
                avatarCount = actualAvatarCount,
                currentAvatarIndex = currentAvatarIndex,
                avatarContent = { _, _ ->
                    HorizontalPager(
                        state = profilePagerState,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = actualAvatarCount > 1
                    ) { page ->
                        val actualPage = page.coerceIn(0, userAvatarsList.lastIndex)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    showAvatarViewer = true
                                }
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .allowHardware(false)
                                    .data(userAvatarsList[actualPage])
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Аватар пользователя ${chat.title}",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                },
                uploadingBanner = {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isUploadingAvatars,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xFF673AB7).copy(alpha = 0.95f),
                            shadowElevation = 8.dp,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = uploadStatusText.ifBlank { "Загрузка в Firebase Storage..." },
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                },
                topBarNavigationIcon = {
                    IconButton(
                        onClick = { navController.popBackStack() },
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                            .testTag("profile_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Назад",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                },
                topBarActions = {
                    Box {
                        IconButton(
                            onClick = { showOptionsMenu = true },
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                                .testTag("profile_options_button")
                        ) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = "Опции",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        // 3-dots popup menu
                        DropdownMenu(
                            expanded = showOptionsMenu,
                            onDismissRequest = { showOptionsMenu = false },
                            modifier = Modifier.background(Color(0xFF282538))
                        ) {
                            DropdownMenuItem(
                                text = { Text("Прикрепить фото (Firebase)", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.AddAPhoto, contentDescription = null, tint = Color.LightGray) },
                                onClick = {
                                    showOptionsMenu = false
                                    photoPickerLauncher.launch(
                                        androidx.activity.result.PickVisualMediaRequest(
                                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Автоудаление", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Color.LightGray) },
                                onClick = { showOptionsMenu = false }
                            )
                            DropdownMenuItem(
                                text = { Text("Создать ярлык", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, tint = Color.LightGray) },
                                onClick = { showOptionsMenu = false }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isContactAdded) "Удалить контакт" else "Добавить контакт", color = Color.White) },
                                leadingIcon = { Icon(if (isContactAdded) Icons.Filled.PersonRemove else Icons.Filled.PersonAdd, contentDescription = null, tint = Color.LightGray) },
                                onClick = {
                                    isContactAdded = !isContactAdded
                                    showOptionsMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Отправить подарок", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.ShoppingBag, contentDescription = null, tint = Color(0xFFC084FC)) },
                                onClick = {
                                    showOptionsMenu = false
                                    scope.launch {
                                        kotlinx.coroutines.delay(30)
                                        navController.navigate(AppDestinations.giftsMarketplace(chatId, chat.title))
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Начать секретный чат", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = Color.LightGray) },
                                onClick = { showOptionsMenu = false }
                            )
                            DropdownMenuItem(
                                text = { Text("Запретить копирование", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = Color.LightGray) },
                                onClick = { showOptionsMenu = false }
                            )
                            DropdownMenuItem(
                                text = { Text("Пожаловаться", color = Color(0xFFF87171)) },
                                leadingIcon = { Icon(Icons.Filled.ReportProblem, contentDescription = null, tint = Color(0xFFF87171)) },
                                onClick = { showOptionsMenu = false }
                            )
                        }
                    }
                },
                titleContent = { expandFraction, avatarCollapseFraction ->
                    val isCompactTopBar = avatarCollapseFraction > 0.55f
                    Column(
                        horizontalAlignment = if (expandFraction > 0.5f) Alignment.Start else Alignment.CenterHorizontally
                    ) {
                        LiquidGlassNameBubble(
                            name = chat.title,
                            accentColor = Color(0xFFC084FC),
                            isCompact = isCompactTopBar,
                            testTag = "profile_name_bubble",
                            trailingContent = pinnedCollectible?.let { col ->
                                {
                                    PinnedCollectibleBadge(
                                        gift = col,
                                        onClick = { selectedCollectibleDetail = col }
                                    )
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(if (isCompactTopBar) 2.dp else 4.dp))

                        UserRatingLevelStatusRow(
                            level = profileRatingState.level,
                            statusText = if (presence?.isOnline == true) "в сети" else "был(а) недавно",
                            isSolidShield = isMe,
                            statusColor = Color.White.copy(alpha = 0.78f),
                            onClick = { showRatingSheet = true },
                            testTag = "profile_rating_badge"
                        )
                    }
                },
                actionsContent = {
                    if (isMe) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelegramProfileButton(
                                icon = Icons.Filled.AddAPhoto,
                                text = "Выбрать фото",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_pick_photo"),
                                onClick = {
                                    photoPickerLauncher.launch(
                                        androidx.activity.result.PickVisualMediaRequest(
                                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                }
                            )
                            TelegramProfileButton(
                                icon = Icons.Filled.Edit,
                                text = "Изменить",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_edit"),
                                onClick = { navController.navigate("settings/profile") }
                            )
                            TelegramProfileButton(
                                icon = Icons.Filled.Settings,
                                text = "Настройки",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_settings"),
                                onClick = { navController.navigate("settings") }
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelegramProfileButton(
                                icon = Icons.Filled.Message,
                                text = "Чат",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_chat"),
                                onClick = { navController.navigate("chat/$chatId") }
                            )
                            TelegramProfileButton(
                                icon = if (isMuted) Icons.Filled.NotificationsOff else Icons.Filled.Notifications,
                                text = if (isMuted) "Вкл. звук" else "Звук",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_mute"),
                                onClick = {
                                    val nextMuted = !isMuted
                                    viewModel.toggleMute(chatId, nextMuted)
                                    android.widget.Toast.makeText(
                                        context,
                                        if (nextMuted) "Уведомления выключены" else "Уведомления включены",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                            val profileCallManager: com.example.webrtc.CallManager = org.koin.compose.koinInject()
                            TelegramProfileButton(
                                icon = Icons.Filled.Call,
                                text = "Звонок",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_call"),
                                onClick = {
                                    profileCallManager.startOutgoingCall(
                                        chatId = chatId,
                                        peerName = chat?.title ?: chatId,
                                        peerAvatarUrl = "https://picsum.photos/seed/$chatId/400",
                                        isVideo = false
                                    )
                                }
                            )
                            TelegramProfileButton(
                                icon = Icons.Filled.Videocam,
                                text = "Видео",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_video"),
                                onClick = {
                                    profileCallManager.startOutgoingCall(
                                        chatId = chatId,
                                        peerName = chat?.title ?: chatId,
                                        peerAvatarUrl = "https://picsum.photos/seed/$chatId/400",
                                        isVideo = true
                                    )
                                }
                            )
                            TelegramProfileButton(
                                icon = Icons.Filled.ShoppingBag,
                                text = "Подарок",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_gift"),
                                onClick = {
                                    navController.navigate(AppDestinations.giftsMarketplace(chatId, chat.title))
                                }
                            )
                        }
                    }
                }
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                // Distinct visual separation between Header and User Information
                item {
                    Spacer(modifier = Modifier.height(10.dp))
                }

            // 2. USER DETAILS CARD (О себе, Имя пользователя, День рождения) - Opaque, Solid Card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1D23)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Bio / О себе
                        Column {
                            Text(
                                text = "I love programming; I’m also an animator.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Normal
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "О себе",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                        // Username / Имя пользователя
                        val username = if (chat.title.startsWith("@")) chat.title else "@roundPrisma3d"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    clipboardManager.setText(AnnotatedString(username))
                                    android.widget.Toast.makeText(context, "Имя пользователя скопировано", android.widget.Toast.LENGTH_SHORT).show()
                                },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = username,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Имя пользователя",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.Gray
                                )
                            }
                            Icon(
                                Icons.Filled.QrCode,
                                contentDescription = "QR-код",
                                tint = Color.LightGray,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.07f))

                        // Birthday / День рождения
                        Column {
                            Text(
                                text = "25 сент.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "День рождения",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray
                            )
                        }
                    }
                }
            }

            // 3. "ДОБАВИТЬ В КОНТАКТЫ" Button
            if (!isMe) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { isContactAdded = !isContactAdded },
                        color = Color(0xFF1B1D23),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (isContactAdded) Icons.Filled.PersonRemove else Icons.Filled.PersonAdd,
                                contentDescription = null,
                                tint = Color.LightGray,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = if (isContactAdded) "Удалить из контактов" else "Добавить в контакты",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // 4. CONTENT TABS: "Подарки 💕🧸🎁", "Медиа", "Ссылки"
            item {
                Spacer(modifier = Modifier.height(10.dp))
                ScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                    contentColor = Color.White,
                    edgePadding = 12.dp,
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            color = Color(0xFFC084FC),
                            height = 3.dp
                        )
                    }
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selectedTab == 0) Color(0xFF4C1D95).copy(alpha = 0.5f) else Color.Transparent
                            ) {
                                Text(
                                    text = "Подарки 💕🧸🎁",
                                    fontWeight = FontWeight.Bold,
                                    color = if (selectedTab == 0) Color(0xFFE9D5FF) else Color.Gray,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Медиа", color = if (selectedTab == 1) Color.White else Color.Gray) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Ссылки", color = if (selectedTab == 2) Color.White else Color.Gray) }
                    )
                }
            }

            // Sub-filter pills: "Все подарки" + resolved non-anonymous senders
            if (selectedTab == 0) {
                item {
                    val senderFilterOptions = remember(userGifts, chats, activeAccount) {
                        val senders = userGifts
                            .filter { !it.isAnonymous }
                            .map { g ->
                                SenderIdentityResolver.resolveSenderName(
                                    rawSenderId = g.senderId,
                                    storedSenderName = g.senderName,
                                    isAnonymous = false,
                                    chats = chats,
                                    activeAccount = activeAccount
                                )
                            }
                            .filter { it.isNotBlank() && it != "Пользователь" }
                            .distinct()
                        listOf("Все подарки") + senders
                    }

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(senderFilterOptions) { filterLabel ->
                            val isSelected = selectedGiftFilter == filterLabel
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) Color.White.copy(alpha = 0.16f) else Color(0xFF181524),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { selectedGiftFilter = filterLabel }
                            ) {
                                Text(
                                    text = filterLabel,
                                    color = if (isSelected) Color.White else Color.Gray,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // 5. GIFTS 3-COLUMN GRID (matching Telegram Gift Grid)
                item {
                    val filteredGifts = remember(userGifts, selectedGiftFilter, chats, activeAccount) {
                        if (selectedGiftFilter == "Все подарки") {
                            userGifts
                        } else {
                            userGifts.filter { g ->
                                !g.isAnonymous && SenderIdentityResolver.resolveSenderName(
                                    rawSenderId = g.senderId,
                                    storedSenderName = g.senderName,
                                    isAnonymous = false,
                                    chats = chats,
                                    activeAccount = activeAccount
                                ) == selectedGiftFilter
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        val chunkedGifts = filteredGifts.chunked(3)
                        chunkedGifts.forEach { rowGifts ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowGifts.forEach { gift ->
                                    Box(modifier = Modifier.weight(1f)) {
                                        UserGiftProfileItem(
                                            gift = gift,
                                            chats = chats,
                                            activeAccount = activeAccount,
                                            onClick = { selectedGiftDetail = gift }
                                        )
                                    }
                                }
                                // Fill empty spaces in row if count < 3
                                repeat(3 - rowGifts.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            } else {
                // Media / Links placeholder
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (selectedTab == 1) "Нет общих медиафайлов" else "Нет общих ссылок",
                            color = Color.Gray,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
        }
    }

    // Detail BottomSheet for clicked gift (allows upgrade, exchange, send-back, & viewing resolved sender)
    selectedGiftDetail?.let { gift ->
        PinnedGiftDetailBottomSheet(
            gift = gift,
            onDismiss = { selectedGiftDetail = null },
            onUpgradeClick = { g ->
                scope.launch {
                    val activeUser = com.example.data.safeCurrentFirebaseUser()?.uid
                        ?.takeIf { it.isNotBlank() }
                        ?: ecosystemManager.currentUserState.value?.userId
                        ?: "me"
                    ecosystemManager.upgradeUserGiftAtomic(activeUser, g.id)
                }
            },
            onUnpinClick = if (isMe) { g ->
                val ownerId = activeAccount?.id ?: chatId
                ecosystemManager.unpinUserGift(ownerId, g.id)
                android.widget.Toast.makeText(context, "Подарок откреплен от профиля", android.widget.Toast.LENGTH_SHORT).show()
            } else null,
            onExchangeForStarsClick = if (isMe) { g ->
                val ownerId = activeAccount?.id ?: chatId
                val res = ecosystemManager.exchangeUserGiftForStars(ownerId, g.id, g.catalogGiftId)
                val credited = res.getOrNull() ?: 0L
                android.widget.Toast.makeText(context, "Подарок обменян на +$credited ⭐", android.widget.Toast.LENGTH_SHORT).show()
            } else null,
            onSendGiftBack = { g ->
                val resolvedSender = SenderIdentityResolver.resolveSenderName(
                    rawSenderId = g.senderId,
                    storedSenderName = g.senderName,
                    isAnonymous = g.isAnonymous,
                    chats = chats,
                    activeAccount = activeAccount
                )
                navController.navigate(AppDestinations.giftsMarketplace(g.senderId, resolvedSender))
            },
            chats = chats,
            activeAccount = activeAccount
        )
    }

    // Detail BottomSheet for clicked collectible gift (allows pinning next to nickname)
    selectedCollectibleDetail?.let { col ->
        CollectibleGiftDetailBottomSheet(
            gift = col,
            isOwner = true,
            isPinned = pinnedCollectible?.id == col.id,
            onPinToggle = { c ->
                val activeUser = com.example.data.safeCurrentFirebaseUser()?.uid
                    ?.takeIf { it.isNotBlank() }
                    ?: ecosystemManager.currentUserState.value?.userId
                    ?: "me"
                val newCol = if (pinnedCollectible?.id == c.id) null else c
                ecosystemManager.pinCollectibleToUsername(activeUser, newCol)
            },
            onDismiss = { selectedCollectibleDetail = null }
        )
    }

    // Telegram-style Rating BottomSheet
    if (showRatingSheet) {
        UserRatingBottomSheet(
            userName = chat.title,
            isOwnProfile = isMe,
            ratingState = profileRatingState,
            onDismiss = { showRatingSheet = false }
        )
    }
}

/**
 * Quick action rounded button on Hero image: Чат, Звук, Звонок, Подарок
 */
@Composable
private fun ProfileActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        color = Color.Black.copy(alpha = 0.45f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * Single gift item in the 3-column profile grid with sender avatar badge in the top corner.
 * Matches Screenshot 2.
 */
@Composable
private fun UserGiftProfileItem(
    gift: PinnedGift,
    chats: List<Chat>,
    activeAccount: UserAccount?,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val resolvedSenderName = remember(gift.senderId, gift.senderName, gift.isAnonymous, chats, activeAccount) {
        SenderIdentityResolver.resolveSenderName(
            rawSenderId = gift.senderId,
            storedSenderName = gift.senderName,
            isAnonymous = gift.isAnonymous,
            chats = chats,
            activeAccount = activeAccount
        )
    }
    val resolvedSenderAvatar = remember(gift.senderId, gift.senderAvatarUrl, gift.isAnonymous, chats, activeAccount) {
        SenderIdentityResolver.resolveSenderAvatar(
            rawSenderId = gift.senderId,
            storedAvatarUrl = gift.senderAvatarUrl,
            isAnonymous = gift.isAnonymous,
            context = context,
            chats = chats,
            activeAccount = activeAccount
        )
    }

    val entranceScale = remember { Animatable(0.82f) }
    val entranceAlpha = remember { Animatable(0f) }
    val entranceOffsetY = remember { Animatable(18f) }

    LaunchedEffect(gift.id) {
        kotlinx.coroutines.coroutineScope {
            launch {
                entranceScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                entranceAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                entranceOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(114.dp)
            .graphicsLayer {
                scaleX = entranceScale.value
                scaleY = entranceScale.value
                alpha = entranceAlpha.value
                translationY = entranceOffsetY.value
            }
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        color = if (gift.isCollectible) gift.parsedBackdropColor else Color(0xFF181524),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            if (gift.isCollectible) gift.parsedAccentColor.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.06f)
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (gift.isCollectible && gift.patternName.isNotBlank()) {
                PatternedGiftBackdrop(
                    backdropColor = gift.parsedBackdropColor,
                    accentColor = gift.parsedAccentColor,
                    patternName = gift.patternName,
                    modifier = Modifier.fillMaxSize(),
                    patternAlpha = 0.22f
                )
            }

            // Main Animated Gift Graphic
            GiftLottieArt(
                lottieAssetName = gift.animationAssetUrl,
                fallbackEmoji = gift.emojiIcon,
                emojiSize = 42.sp,
                accentColor = gift.parsedAccentColor,
                modifier = Modifier
                    .size(68.dp)
                    .align(Alignment.Center)
            )

            // Sender avatar / anonymous badge in top-left corner
            SenderAvatarBadge(
                senderName = resolvedSenderName,
                avatarUrl = resolvedSenderAvatar,
                isAnonymous = gift.isAnonymous,
                size = 22.dp,
                borderColor = Color.Black,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
            )

            // Collectible serial # pill in bottom-start if collectible
            if (gift.isCollectible && gift.serialNumber > 0) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                ) {
                    Text(
                        text = gift.formattedSerial,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }

            // Star level badge in bottom-right if upgraded
            if (gift.upgradeLevel > 1) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.6f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                ) {
                    Text(
                        text = "⭐${gift.upgradeLevel}",
                        color = Color(0xFFFFD54F),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}
