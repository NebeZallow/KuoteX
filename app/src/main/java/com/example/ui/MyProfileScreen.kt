package com.example.ui
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.automirrored.filled.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import android.widget.Toast
import com.example.data.ProfilePhotos
import com.example.data.EntityType
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.testTag
import com.example.ui.components.LiquidGlassNameBubble
import com.example.ui.components.SpringProfileHeader
import com.example.ui.components.rememberSpringProfileHeaderState
import com.example.ui.navigation.AppDestinations
import com.example.ui.rating.UserRatingBottomSheet
import com.example.ui.rating.UserRatingLevelStatusRow

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MyProfileScreen(viewModel: AppViewModel, navController: NavController) {
    val activeAccount = LocalActiveAccount.current ?: return
    val vipOptions = com.example.ui.vip.rememberVipPreferences()
    val phone = currentAccountPhone(activeAccount.id)
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val myStories by viewModel.myStories.collectAsStateWithLifecycle()
    val isQrSnowflakesEnabled by viewModel.isQrSnowflakesEnabled.collectAsState()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    
    val listState = rememberLazyListState()
    val headerState = rememberSpringProfileHeaderState(listState = listState)
    val scope = rememberCoroutineScope()

    val videos = rememberAvatarVideos(activeAccount.id)
    val userAvatarsList = rememberAccountPhotos(activeAccount.id, activeAccount.profilePicUrl)
    val publications = rememberAccountPhotos(activeAccount.id, album = ProfilePhotos.Album.PUBLICATION)
    val actualAvatarCount = userAvatarsList.size.coerceAtLeast(1)
    val avatarPagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { actualAvatarCount }
    )
    val currentAvatarIndex = avatarPagerState.currentPage.coerceIn(0, actualAvatarCount - 1)

    val progress by viewModel.photoProgress.collectAsStateWithLifecycle()
    val uploadStatusText = progress[activeAccount.id].orEmpty()
    val isUploadingAvatars = uploadStatusText.isNotEmpty()
    LaunchedEffect(userAvatarsList.firstOrNull()) { avatarPagerState.scrollToPage(0) }

    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris -> viewModel.publishPhotos(activeAccount.id, uris) }

    var showEditDateDialog by remember(activeAccount.id) { mutableStateOf(false) }
    var showEditBioDialog by remember(activeAccount.id) { mutableStateOf(false) }
    var showAvatarViewer by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showAddPublicationSheet by androidx.compose.runtime.saveable.rememberSaveable(activeAccount.id) { mutableStateOf(false) }
    var showStoryComposer by androidx.compose.runtime.saveable.rememberSaveable(activeAccount.id) { mutableStateOf(false) }
    var showStoryArchive by remember { mutableStateOf(false) }
    var selectedProfileStory by remember { mutableStateOf<com.example.data.story.StoryRecord?>(null) }
    var showRatingSheet by remember { mutableStateOf(false) }
    var showProfilePlaylistSheet by remember { mutableStateOf(false) }
    val profileAudioPlayer = com.example.ui.audio.rememberChatAudioPlayerController(chatId = "my_profile")
    val profilePlaylistTracks by com.example.ui.audio.ProfilePlaylistStore.tracks.collectAsStateWithLifecycle()
    LaunchedEffect(activeAccount.id) {
        com.example.ui.audio.ProfilePlaylistStore.ensureLoaded(context, activeAccount.id)
    }

    val ownRatingState by remember(activeAccount.id) {
        viewModel.observeUserRating(userId = activeAccount.id, isOwnProfile = true)
    }.collectAsStateWithLifecycle(
        initialValue = viewModel.getUserRatingState(activeAccount.id, isOwnProfile = true)
    )

    val pinnedGiftsMap by com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.pinnedGiftsMap.collectAsState()
    val catalogGifts by com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.catalogGifts.collectAsState()

    LaunchedEffect(activeAccount.id) {
        com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.observePinnedGifts(activeAccount.id).collect {}
    }

    val userPinnedDocs = pinnedGiftsMap[activeAccount.id] ?: emptyList()
    val displayedPinnedGifts = remember(userPinnedDocs, catalogGifts) {
        userPinnedDocs.filter { it.isPinnedToHeader }.sortedBy { it.pinOrderIndex }.map { doc ->
            val catalog = catalogGifts.find { it.catalogGiftId == doc.catalogGiftId }
            com.example.ui.gifts.PinnedGift.fromUserGift(doc, catalog)
        }
    }
    var selectedGiftForDetail by remember(activeAccount.id) { mutableStateOf<com.example.ui.gifts.PinnedGift?>(null) }
    
    var selectedTab by remember { mutableStateOf(0) }

    if (showAvatarViewer && userAvatarsList.isNotEmpty()) {
        AvatarViewerDialog(
            avatars = userAvatarsList,
            initialPage = currentAvatarIndex,
            onDismiss = { showAvatarViewer = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(headerState.nestedScrollConnection)
        ) {
            SpringProfileHeader(
                state = headerState,
                backgroundColor = MaterialTheme.colorScheme.background,
                collapsedTopBarColor = Color(0xFF102639).copy(alpha = 0.96f),
                heroBottomGradientColor = Color(0xFF102639),
                avatarCount = actualAvatarCount,
                currentAvatarIndex = currentAvatarIndex,
                avatarContent = { _, _ ->
                    HorizontalPager(
                        state = avatarPagerState,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = actualAvatarCount > 1
                    ) { page ->
                        val photo = userAvatarsList.getOrNull(page)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (photo != null) showAvatarViewer = true
                                }
                        ) {
                            val video = vipOptions?.get("avatar").orEmpty()
                            val uploadedVideo = photo?.let { videos[it] }
                            if (uploadedVideo != null && page == currentAvatarIndex) {
                                com.example.ui.vip.VipVideo(uploadedVideo, Modifier.fillMaxSize())
                            } else if (page == 0 && video.isNotBlank()) {
                                com.example.ui.vip.VipVideo(video, Modifier.fillMaxSize())
                            } else if (photo == null) {
                                ProfileInitials(activeAccount.displayName, Modifier.fillMaxSize(), large = true)
                            } else AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .allowHardware(false)
                                    .data(photo)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Аватар профиля",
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
                                color = Color(0xFF166FB2),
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
                                        text = uploadStatusText,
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
                            .testTag("my_profile_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White)
                    }
                },
                topBarActions = {
                    IconButton(
                        onClick = { showStoryComposer = true },
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                            .testTag("my_profile_new_story_button")
                    ) {
                        Icon(Icons.Filled.AddCircleOutline, contentDescription = "Новая история", tint = Color.White)
                    }
                    IconButton(
                        onClick = { showQrDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                            .testTag("my_profile_qr_button")
                    ) {
                        Icon(Icons.Filled.QrCode, contentDescription = "QR-код", tint = Color.White)
                    }
                    var showMoreMenu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(
                            onClick = { showMoreMenu = true },
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                                .testTag("my_profile_more_button")
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Опции", tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Изменить профиль") },
                                onClick = {
                                    showMoreMenu = false
                                    navController.navigate("settings/profile")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Новая история") },
                                onClick = {
                                    showMoreMenu = false
                                    showStoryComposer = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Плейлист профиля") },
                                onClick = {
                                    showMoreMenu = false
                                    showProfilePlaylistSheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Архив историй") },
                                onClick = { showMoreMenu = false; showStoryArchive = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Изменить цвет профиля") },
                                onClick = { showMoreMenu = false }
                            )
                            DropdownMenuItem(
                                text = { Text("Изменить имя") },
                                onClick = { showMoreMenu = false }
                            )
                            DropdownMenuItem(
                                text = { Text("Копировать ссылку") },
                                onClick = {
                                    clipboardManager.setText(AnnotatedString("tg://resolve?domain=${activeAccount.username}"))
                                    showMoreMenu = false
                                }
                            )
                        }
                    }
                },
                titleContent = { expandFraction, avatarCollapseFraction ->
                    val isLive = viewModel.isUserStreaming(activeAccount.id)
                    val activeStream = viewModel.getActiveStream(activeAccount.id)
                    val presence = rememberPresence(activeAccount.id)
                    val statusLabel = activeAccount.customStatus.ifBlank { presence?.label.orEmpty() }
                    val isCompactTopBar = avatarCollapseFraction > 0.55f

                    Column(
                        horizontalAlignment = if (expandFraction > 0.5f) Alignment.Start else Alignment.CenterHorizontally
                    ) {
                        LiquidGlassNameBubble(
                            name = listOf(activeAccount.displayName, vipOptions?.badge(), vipOptions?.get("motif"))
                                .filterNot { it.isNullOrBlank() }.joinToString(" "),
                            accentColor = vipOptions?.let { Color(com.example.ui.vip.vipColors[it.color()]) } ?: MaterialTheme.colorScheme.primary,
                            isCompact = isCompactTopBar,
                            testTag = "my_profile_name_bubble"
                        )

                        if (isLive && !isCompactTopBar) {
                            Spacer(Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .background(Color(0xFFE91E63), RoundedCornerShape(percent = 50))
                                    .clickable { navController.navigate("broadcast") }
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(Color.White, CircleShape)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "🔴 В ЭФИРЕ • LIVE (👁 ${activeStream?.viewerCount ?: 1})",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(Modifier.height(if (isCompactTopBar) 2.dp else 4.dp))
                        UserRatingLevelStatusRow(
                            level = ownRatingState.level,
                            statusText = statusLabel,
                            isOnline = presence?.online == true && activeAccount.customStatus.isBlank(),
                            isSolidShield = true,
                            statusColor = if (expandFraction > 0.5f || isCompactTopBar) Color.White
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = { showRatingSheet = true },
                            testTag = "my_profile_rating_badge"
                        )
                    }
                },
                actionsContent = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelegramProfileButton(
                            icon = Icons.Filled.AddAPhoto,
                            text = "Выбрать фото",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("my_profile_action_pick_photo"),
                            onClick = {
                                photoPickerLauncher.launch(
                                    androidx.activity.result.PickVisualMediaRequest(
                                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                    )
                                )
                            }
                        )
                        TelegramProfileButton(
                            icon = Icons.Filled.Edit,
                            text = "Изменить",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("my_profile_action_edit"),
                            onClick = { navController.navigate("settings/profile") }
                        )
                        TelegramProfileButton(
                            icon = Icons.Filled.Settings,
                            text = "Настройки",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("my_profile_action_settings"),
                            onClick = { navController.navigate("settings") }
                        )
                    }
                }
            )

            com.example.ui.audio.ProfileMusicBar(
                tracks = profilePlaylistTracks,
                controller = profileAudioPlayer,
                onOpenPlaylist = { showProfilePlaylistSheet = true }
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                // Distinct visual separation between Header and Pinned Gifts
                item {
                    Spacer(modifier = Modifier.height(10.dp))
                }

            item { StoryAlbums(viewModel, navController, activeAccount.id, "profile") }

                // Pinned Exclusive Gifts in Profile Section
            item {
                com.example.ui.gifts.PinnedGiftsHeader(
                    gifts = displayedPinnedGifts,
                    onGiftClick = { gift ->
                        selectedGiftForDetail = gift
                    },
                    onAddGiftClick = {
                        navController.navigate(AppDestinations.giftsMarketplace(activeAccount.id, activeAccount.displayName))
                    }
                )
            }

            item {
                Spacer(modifier = Modifier.height(14.dp))
            }

            // User Information Section (Solid, Opaque, Elevated Card with distinct border and padding)
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        InfoItem(
                            title = phone.ifBlank { "Добавить номер" },
                            subtitle = "Телефон",
                            onClick = { navController.navigateSafe(AppDestinations.CHANGE_PHONE) },
                            menuItems = { closeMenu ->
                                if (phone.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text("Копировать номер") },
                                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                        onClick = {
                                            closeMenu()
                                            clipboardManager.setText(AnnotatedString(phone))
                                            // Android 13+ shows its own clipboard confirmation.
                                            if (android.os.Build.VERSION.SDK_INT < 33) {
                                                Toast.makeText(context, "Номер скопирован", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(if (phone.isBlank()) "Добавить номер" else "Изменить номер") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (phone.isBlank()) Icons.Default.Add else Icons.Default.Edit,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        closeMenu()
                                        navController.navigateSafe(AppDestinations.CHANGE_PHONE)
                                    }
                                )
                            }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        InfoItem(
                            title = activeAccount.bio.ifBlank { "Добавить описание" },
                            subtitle = "О себе",
                            onClick = { showEditBioDialog = true },
                            menuItems = { closeMenu ->
                                DropdownMenuItem(text = { Text("Копировать") }, onClick = { clipboardManager.setText(AnnotatedString(activeAccount.bio)); closeMenu() })
                                DropdownMenuItem(text = { Text("Изменить") }, onClick = { showEditBioDialog = true; closeMenu() })
                            }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        InfoItem(
                            title = if (activeAccount.username.startsWith("@")) activeAccount.username else "@${activeAccount.username}",
                            subtitle = "Имя пользователя",
                            onClick = { navController.navigateSafe("settings/profile") },
                            menuItems = { closeMenu ->
                                DropdownMenuItem(text = { Text("Копировать") }, onClick = { clipboardManager.setText(AnnotatedString(activeAccount.username)); closeMenu() })
                            }
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        InfoItem(
                            title = formatBirthDateWithAge(activeAccount.dateOfBirth),
                            subtitle = "День рождения",
                            onClick = { showEditDateDialog = true },
                            menuItems = { closeMenu ->
                                if (activeAccount.dateOfBirth.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text("Копировать") },
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(activeAccount.dateOfBirth))
                                            closeMenu()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Изменить дату") },
                                    onClick = {
                                        showEditDateDialog = true
                                        closeMenu()
                                    }
                                )
                                if (activeAccount.dateOfBirth.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text("Удалить", color = Color.Red) },
                                        onClick = {
                                            viewModel.updateProfile(
                                                id = activeAccount.id,
                                                username = activeAccount.username,
                                                displayName = activeAccount.displayName,
                                                bio = activeAccount.bio,
                                                customStatus = activeAccount.customStatus,
                                                dateOfBirth = "",
                                                socialMedia = activeAccount.socialMedia
                                            )
                                            closeMenu()
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
            }

            // Tabs (matching Screenshot 4: Pill-styled tabs)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Start
                ) {
                    Surface(
                        onClick = { selectedTab = 0 },
                        shape = RoundedCornerShape(20.dp),
                        color = if (selectedTab == 0) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                    ) {
                        Text(
                            text = "Публикации",
                            color = if (selectedTab == 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        onClick = { selectedTab = 1 },
                        shape = RoundedCornerShape(20.dp),
                        color = if (selectedTab == 1) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                    ) {
                        Text(
                            text = "Архив публикаций",
                            color = if (selectedTab == 1) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                        )
                    }
                }
            }
            
                item { ProfilePublications(publications, archive = selectedTab == 1) }
        }
        }

        // Floating Pill Button "[ 📷 Добавить ]"
        Button(
            enabled = !isUploadingAvatars,
            onClick = { showAddPublicationSheet = true },
            shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
                .height(48.dp)
                .testTag("my_profile_add_publication_button")
        ) {
            Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
            Text("Добавить", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }

        // Dialogs
        if (showStoryComposer) {
            StoryComposerSheet(
                viewModel = viewModel,
                ownerId = activeAccount.id,
                ownerName = activeAccount.displayName,
                onLive = { showStoryComposer = false; navController.navigateSafe("broadcast") },
            onDismiss = { showStoryComposer = false }
            )
        }
        if (showStoryArchive) {
            StoryArchiveSheet(
                viewModel = viewModel,
                onOpen = { selectedProfileStory = it; showStoryArchive = false },
                onDismiss = { showStoryArchive = false }
            )
        }
        selectedProfileStory?.let { selected ->
            val ownerStories = myStories.sortedBy { it.createdAt }
            StoryViewerScreen(
                stories = ownerStories.ifEmpty { listOf(selected) },
                initialIndex = ownerStories.indexOfFirst { it.id == selected.id }.coerceAtLeast(0),
                isOwner = true,
                onDismiss = { selectedProfileStory = null },
                onViewed = { storyPrefs(context, activeAccount.id).edit().putStringSet("viewed",
                storyPrefs(context, activeAccount.id).getStringSet("viewed", emptySet()).orEmpty() + it.id).apply() },
                onReact = { story, emoji -> viewModel.reactToStory(story.id, emoji) },
                onArchive = { viewModel.archiveStory(it.id); selectedProfileStory = null },
                onDelete = { viewModel.deleteStory(it.id); selectedProfileStory = null }
            )
        }
        if (selectedGiftForDetail != null) {
            com.example.ui.gifts.PinnedGiftDetailBottomSheet(
                gift = selectedGiftForDetail,
                onDismiss = { selectedGiftForDetail = null },
                onUpgradeClick = { gift ->
                    scope.launch {
                        val result = com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.upgradeUserGiftAtomic(
                            userId = activeAccount.id,
                            userGiftId = gift.id,
                            upgradeCostStars = 50L
                        )
                        if (result.isSuccess) {
                            android.widget.Toast.makeText(context, "Уровень подарка повышен! ⭐", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            android.widget.Toast.makeText(context, "Ошибка повышения: ${result.exceptionOrNull()?.message}", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onUnpinClick = { gift ->
                    com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.unpinUserGift(activeAccount.id, gift.id)
                    android.widget.Toast.makeText(context, "Подарок откреплен от профиля", android.widget.Toast.LENGTH_SHORT).show()
                },
                onExchangeForStarsClick = { gift ->
                    val res = com.example.data.ecosystem.KuoteXEcosystemFirestoreManager.exchangeUserGiftForStars(
                        userId = activeAccount.id,
                        userGiftId = gift.id,
                        catalogGiftId = gift.catalogGiftId
                    )
                    val credited = res.getOrNull() ?: 0L
                    android.widget.Toast.makeText(context, "Подарок обменян на +$credited ⭐", android.widget.Toast.LENGTH_SHORT).show()
                },
                onSendGiftBack = { gift ->
                    val resolvedName = com.example.ui.gifts.SenderIdentityResolver.resolveSenderName(
                        rawSenderId = gift.senderId,
                        storedSenderName = gift.senderName,
                        isAnonymous = gift.isAnonymous,
                        chats = chats,
                        activeAccount = activeAccount
                    )
                    navController.navigate(AppDestinations.giftsMarketplace(gift.senderId, resolvedName))
                },
                chats = chats,
                activeAccount = activeAccount
            )
        }

        if (showRatingSheet) {
            UserRatingBottomSheet(
                userName = activeAccount.displayName,
                isOwnProfile = true,
                ratingState = ownRatingState,
                onDismiss = { showRatingSheet = false }
            )
        }

        if (showProfilePlaylistSheet) {
            com.example.ui.audio.CompactAudioPlayerSheet(
                controller = profileAudioPlayer,
                onDismiss = { showProfilePlaylistSheet = false },
                accountId = activeAccount.id,
                onForwardTrack = null,
                showJumpToChat = false
            )
        }

    var pendingPublication by androidx.compose.runtime.saveable.rememberSaveable(activeAccount.id) { mutableStateOf<String?>(null) }
    if (pendingPublication != null) {
        AlertDialog(
            onDismissRequest = { pendingPublication = null },
            title = { Text("Опубликовать фото в профиле?") },
            text = {
                Column {
                    AsyncImage(model = pendingPublication, contentDescription = "Предпросмотр",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp))
                    Text("Видимость снимка зависит от настройки «Фотографии профиля».")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingPublication?.let {
                        viewModel.publishPhotos(activeAccount.id, listOf(android.net.Uri.parse(it)), ProfilePhotos.Album.PUBLICATION)
                    }
                    selectedTab = 0
                    pendingPublication = null
                }, enabled = !isUploadingAvatars) { Text("Опубликовать") }
            },
            dismissButton = { TextButton(onClick = { pendingPublication = null }) { Text("Отмена") } }
        )
    }
    if (showAddPublicationSheet) {
        val pickMedia = androidx.activity.compose.rememberLauncherForActivityResult(
            contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            pendingPublication = uri?.toString()
            showAddPublicationSheet = false
        }
        var cameraUri by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
        val takePicture = androidx.activity.compose.rememberLauncherForActivityResult(
            contract = androidx.activity.result.contract.ActivityResultContracts.TakePicture()
        ) { saved ->
            if (saved) pendingPublication = cameraUri
            showAddPublicationSheet = false
        }
        fun openCamera() {
            val file = java.io.File.createTempFile("publication_", ".jpg", context.cacheDir)
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            cameraUri = uri.toString()
            takePicture.launch(uri)
        }
            val cameraPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
            ) { isGranted ->
                if (isGranted) {
                    openCamera()
                } else {
                    // Permission denied
                    showAddPublicationSheet = false
                }
            }
            val broadcastPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
            ) { permissions ->
                if (permissions[android.Manifest.permission.CAMERA] == true) {
                    showAddPublicationSheet = false
                    navController.navigate("broadcast")
                } else {
                    showAddPublicationSheet = false
                }
            }
            
            ModalBottomSheet(
                onDismissRequest = { showAddPublicationSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                Column(Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
                    Text(
                        text = "Создать",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(16.dp)
                    )
                    
                    androidx.compose.material3.ListItem(
                        headlineContent = { Text("Выбрать из галереи") },
                        leadingContent = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable {
                            pickMedia.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    )
                    androidx.compose.material3.ListItem(
                        headlineContent = { Text("Сделать фото") },
                        leadingContent = { Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable {
                            val permissionCheck = androidx.core.content.ContextCompat.checkSelfPermission(
                                context,
                                android.Manifest.permission.CAMERA
                            )
                            if (permissionCheck == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                openCamera()
                            } else {
                                cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                            }
                        }
                    )
                    androidx.compose.material3.ListItem(
                        headlineContent = { Text("Трансляция") },
                        leadingContent = { Icon(Icons.Filled.LiveTv, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable {
                            val cameraCheck = androidx.core.content.ContextCompat.checkSelfPermission(
                                context,
                                android.Manifest.permission.CAMERA
                            )
                            val audioCheck = androidx.core.content.ContextCompat.checkSelfPermission(
                                context,
                                android.Manifest.permission.RECORD_AUDIO
                            )
                            if (cameraCheck == android.content.pm.PackageManager.PERMISSION_GRANTED && audioCheck == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                showAddPublicationSheet = false
                                navController.navigate("broadcast")
                            } else {
                                broadcastPermissionLauncher.launch(
                                    arrayOf(
                                        android.Manifest.permission.CAMERA,
                                        android.Manifest.permission.RECORD_AUDIO
                                    )
                                )
                            }
                        }
                    )
                }
            }
        }

        var showScannerFullScreen by remember { mutableStateOf(false) }

        if (showScannerFullScreen) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { showScannerFullScreen = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                com.example.ui.qr.QrCodeScannerView(
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize(),
                    onContactAdded = {
                        showScannerFullScreen = false
                    },
                    onCloseScanner = {
                        showScannerFullScreen = false
                    }
                )
            }
        }

        if (showQrDialog) {
            ModalBottomSheet(
                onDismissRequest = { showQrDialog = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ) {
                Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f)) {
                    // Iridescent Gradient
                    val infiniteTransition = rememberInfiniteTransition()
                    val gradientOffset by infiniteTransition.animateFloat(
                        initialValue = 0f,
                        targetValue = 1000f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(10000, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse
                        )
                    )
                    Box(
                        modifier = Modifier.fillMaxSize().background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFE0C3FC).copy(alpha = 0.5f),
                                    Color(0xFF8EC5FC).copy(alpha = 0.5f),
                                    Color(0xFFE0C3FC).copy(alpha = 0.5f)
                                ),
                                start = Offset(gradientOffset, gradientOffset),
                                end = Offset(gradientOffset + 500f, gradientOffset + 500f)
                            )
                        )
                    )
                    
                    if (isQrSnowflakesEnabled) {
                        val snowflakes = remember { List(30) { com.example.ui.Snowflake() } }
                        var dt by remember { mutableStateOf(0f) }
                        var lastTime by remember { mutableStateOf(0L) }
                        LaunchedEffect(Unit) {
                            while (true) {
                                androidx.compose.runtime.withFrameNanos { time ->
                                    if (lastTime != 0L) {
                                        dt = (time - lastTime) / 1_000_000_000f
                                    }
                                    lastTime = time
                                }
                            }
                        }
                        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                            val currentDt = dt
                            snowflakes.forEach { flake ->
                                flake.update(size.width, size.height, currentDt)
                                drawCircle(
                                    color = Color.White.copy(alpha = flake.alpha),
                                    center = Offset(flake.x, flake.y),
                                    radius = flake.radius
                                )
                            }
                        }
                    }
                    
                    Column(modifier = Modifier.fillMaxSize()) {

                var selectedThemeIndex by remember { mutableStateOf(0) }
                val themes = listOf(
                    Triple(Color.White, Color(0xFF1E88E5), Color(0xFFE3F2FD)), // Blue
                    Triple(Color(0xFF202020), Color(0xFFFF9800), Color(0xFF3E2723)), // Orange/Dark
                    Triple(Color(0xFF101010), Color(0xFFE91E63), Color(0xFF4A148C)), // Pink/Purple
                    Triple(Color(0xFF002200), Color(0xFF00E676), Color(0xFF1B5E20)), // Green
                    Triple(Color.White, Color(0xFF673AB7), Color(0xFFEDE7F6))  // Purple/Light
                )
                val currentTheme = themes[selectedThemeIndex]
                
                val qrBitmap = remember(activeAccount.username, currentTheme) {
                    com.example.utils.generateQrCode(
                        text = "tg://resolve?domain=${activeAccount.username}",
                        fgColor = android.graphics.Color.argb(
                            (currentTheme.second.alpha * 255).toInt(),
                            (currentTheme.second.red * 255).toInt(),
                            (currentTheme.second.green * 255).toInt(),
                            (currentTheme.second.blue * 255).toInt()
                        ),
                        bgColor = android.graphics.Color.argb(
                            (currentTheme.first.alpha * 255).toInt(),
                            (currentTheme.first.red * 255).toInt(),
                            (currentTheme.first.green * 255).toInt(),
                            (currentTheme.first.blue * 255).toInt()
                        )
                    )
                }
                val cleanUsername = activeAccount.username.removePrefix("@")
                val displayUsername = "@$cleanUsername"

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                            // QR Code Card (adaptive padding, fits gracefully on all screen heights)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.82f)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(currentTheme.third)
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (userAvatarsList.isNotEmpty()) {
                                        coil.compose.AsyncImage(
                                    model = userAvatarsList.first(),
                                            contentDescription = null,
                                            modifier = Modifier.size(54.dp).clip(CircleShape).border(2.dp, currentTheme.first, CircleShape),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier.size(54.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).border(2.dp, currentTheme.first, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                activeAccount.displayName.take(1).uppercase(),
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                style = MaterialTheme.typography.titleLarge
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    qrBitmap?.let { bmp ->
                                        androidx.compose.foundation.Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "QR Code",
                                            modifier = Modifier
                                                .size(175.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        displayUsername,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = currentTheme.second
                                    )
                                }
                            }

                            Spacer(Modifier.height(16.dp))

                            // Controls Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("QR-код", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                
                                IconButton(onClick = { 
                                    showQrDialog = false
                                    showScannerFullScreen = true 
                                }) {
                                    Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan QR", tint = MaterialTheme.colorScheme.primary)
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            // Theme selector
                            androidx.compose.foundation.lazy.LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(themes.size) { index ->
                                    val theme = themes[index]
                                    val isSelected = selectedThemeIndex == index
                                    Box(
                                        modifier = Modifier
                                            .size(58.dp, 70.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(theme.third)
                                            .border(
                                                width = if (isSelected) 2.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.5f),
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { selectedThemeIndex = index },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Filled.QrCode, 
                                            contentDescription = null, 
                                            tint = theme.second,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(20.dp))

                            // Action buttons: Copy & Share
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        val clip = android.content.ClipData.newPlainText("Profile Link", "https://t.me/$cleanUsername")
                                        clipboard.setPrimaryClip(clip)
                                        Toast.makeText(context, "Ссылка @$cleanUsername скопирована!", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Копировать", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }

                                Button(
                                    onClick = {
                                        val sendIntent = android.content.Intent().apply {
                                            action = android.content.Intent.ACTION_SEND
                                            putExtra(android.content.Intent.EXTRA_TEXT, "https://t.me/$cleanUsername")
                                            type = "text/plain"
                                        }
                                        val shareIntent = android.content.Intent.createChooser(sendIntent, "Поделиться профилем")
                                        context.startActivity(shareIntent)
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Поделиться", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            
                            Spacer(Modifier.height(20.dp))
                        }
                    }
                }
            }
        }
        
        if (showEditDateDialog) {
            BirthdayPickerDialog(
                initialDate = activeAccount.dateOfBirth,
                onDateSaved = { newDate ->
                    viewModel.updateProfile(
                        id = activeAccount.id,
                        username = activeAccount.username,
                        displayName = activeAccount.displayName,
                        bio = activeAccount.bio,
                        customStatus = activeAccount.customStatus,
                        dateOfBirth = newDate,
                        socialMedia = activeAccount.socialMedia
                    )
                    showEditDateDialog = false
                    Toast.makeText(context, "Дата рождения сохранена: $newDate", Toast.LENGTH_SHORT).show()
                },
                onDateDeleted = {
                    viewModel.updateProfile(
                        id = activeAccount.id,
                        username = activeAccount.username,
                        displayName = activeAccount.displayName,
                        bio = activeAccount.bio,
                        customStatus = activeAccount.customStatus,
                        dateOfBirth = "",
                        socialMedia = activeAccount.socialMedia
                    )
                    showEditDateDialog = false
                    Toast.makeText(context, "Дата рождения удалена", Toast.LENGTH_SHORT).show()
                },
                onDismiss = { showEditDateDialog = false }
            )
        }
        if (showEditBioDialog) {
            var bioInput by remember(activeAccount.id) { mutableStateOf(activeAccount.bio) }
            AlertDialog(
                onDismissRequest = { showEditBioDialog = false },
                title = { Text("О себе") },
                text = {
                    OutlinedTextField(
                        value = bioInput,
                        onValueChange = { bioInput = it },
                        label = { Text("Краткая информация") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        viewModel.updateProfile(
                            activeAccount.id,
                            activeAccount.username,
                            activeAccount.displayName,
                            bioInput,
                            activeAccount.customStatus
                        )
                        showEditBioDialog = false
                    }) { Text("Сохранить") }
                },
                dismissButton = {
                    TextButton(onClick = { showEditBioDialog = false }) { Text("Отмена") }
                }
            )
        }
    }
}

@Composable
fun TelegramProfileButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(64.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = text,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun ProfileActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(vertical = 12.dp)
    ) {
        Icon(icon, contentDescription = text, tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InfoItem(
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    menuItems: @Composable (closeMenu: () -> Unit) -> Unit = {}
) {
    var showMenu by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick ?: { showMenu = true },
                onLongClick = { showMenu = true }
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (onClick == null) {
                Icon(
                    imageVector = if (showMenu) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        
        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
            shape = RoundedCornerShape(16.dp)
        ) {
            menuItems { showMenu = false }
        }
    }
}
