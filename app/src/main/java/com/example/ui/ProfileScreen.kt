package com.example.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.example.data.ProfilePhotos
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
import com.example.ui.contacts.PeerContactSheet
import com.example.ui.contacts.rememberContactPhoto
import com.example.ui.secret.StartSecretChatDialog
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

private enum class ProfileDialog { Contact, Remove, Secret, Block, Report, Qr }

private fun profileLink(username: String) = "https://kuotex.me/" + username.removePrefix("@")

@Composable
private fun ProfileQrDialog(username: String, share: () -> Unit, dismiss: () -> Unit) {
    val qr = remember(username) { com.example.utils.generateQrCode(profileLink(username)) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(username) },
        text = {
            if (qr != null) {
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = "QR-код профиля $username",
                    modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(16.dp),
                )
            } else Text(profileLink(username))
        },
        confirmButton = { TextButton(onClick = share) { Text("Поделиться") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Закрыть") } },
    )
}

@Composable
private fun UserProfileField(
    value: String,
    label: String,
    onClick: (() -> Unit)? = null,
    onQrClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onQrClick != null) IconButton(onClick = onQrClick) {
            Icon(Icons.Filled.QrCode, "QR-код профиля", tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    viewModel: AppViewModel,
    chatId: String,
    navController: NavController,
    ecosystemManager: KuoteXEcosystemFirestoreManager = KuoteXEcosystemFirestoreManager,
    returnToSecretChat: (() -> Unit)? = null,
    onShowKey: (() -> Unit)? = null
) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val activeAccount by viewModel.activeAccount.collectAsStateWithLifecycle()
    val userId = viewModel.resolvePeerIdForDirectChat(chatId) ?: chatId
    val isMe = activeAccount?.id == userId
    var directoryProfile by remember(userId) { mutableStateOf<UserAccount?>(null) }
    LaunchedEffect(userId, isMe) {
        if (!isMe) directoryProfile = com.example.data.FirestoreUserDirectory.findByUid(userId)
    }
    val profile = if (isMe) activeAccount else directoryProfile
    val directChat = chats.firstOrNull {
        it.id.startsWith("direct_") &&
            com.example.data.repository.FirestoreChatRepositoryImpl.resolveOtherUserId(it.id, activeAccount?.id.orEmpty()) == userId
    }
    val directChatId = chatId.takeIf { it.startsWith("direct_") && userId != it } ?: directChat?.id
    val chat = chats.find { it.id == chatId } ?: directChat ?: Chat(
        id = chatId,
        title = profile?.displayName ?: "Пользователь",
        lastMessage = "",
        isGroup = false,
        isChannel = false,
        isBot = false
    )

    val presence = if (chat.isBot || chat.isBlocked || chat.isGroup || chat.isChannel) null
        else rememberPresence(userId, activeAccount?.id)

    val pinnedGiftsMap by ecosystemManager.pinnedGiftsMap.collectAsState()
    val catalogGifts by ecosystemManager.catalogGifts.collectAsState()
    val userPinnedCollectibles by ecosystemManager.userPinnedCollectible.collectAsState()

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val pinnedCollectible = userPinnedCollectibles[userId]
    LaunchedEffect(userId, activeAccount?.id) {
        ecosystemManager.observePinnedGifts(userId).collect {}
    }
    val userGifts = remember(pinnedGiftsMap, catalogGifts, userId, isMe) {
        pinnedGiftsMap[userId].orEmpty().filter { isMe || it.isPinnedToHeader }.map { doc ->
            val catalog = catalogGifts.find { it.catalogGiftId == doc.catalogGiftId }
            PinnedGift.fromUserGift(doc, catalog)
        }
    }

    // Modal & Sheet state
    var selectedGiftDetail by remember { mutableStateOf<PinnedGift?>(null) }
    var selectedCollectibleDetail by remember { mutableStateOf<CollectibleGift?>(null) }
    var showRatingSheet by remember { mutableStateOf(false) }
    var showProfilePlaylistSheet by remember { mutableStateOf(false) }
    val profileAudioPlayer = com.example.ui.audio.rememberChatAudioPlayerController(chatId = "profile_$userId")
    val profilePlaylistTracks by com.example.ui.audio.ProfilePlaylistStore.tracks.collectAsStateWithLifecycle()
    LaunchedEffect(activeAccount?.id, isMe) {
        if (isMe) {
            com.example.ui.audio.ProfilePlaylistStore.ensureLoaded(context, activeAccount?.id)
        }
    }
    var showOptionsMenu by remember(activeAccount?.id, userId) { mutableStateOf(false) }
    val isMuted = chat.isMuted
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val savedContact = contacts.firstOrNull { it.isRegistered && it.id == userId }
    val username = profile?.username?.takeIf { it.isNotBlank() }
    val publicName = profile?.displayName?.takeIf { it.isNotBlank() } ?: username ?: "Пользователь"
    val displayName = savedContact?.name ?: profile?.displayName?.takeIf { it.isNotBlank() } ?: chat.title
    val canManageContact = activeAccount != null && !isMe && !chat.isBot && !chat.isGroup &&
        !chat.isChannel && !chat.isSecret && userId != "saved_messages" && userId.isNotBlank() &&
        (profile != null || directChatId != null || savedContact != null)
    var dialog by rememberSaveable(activeAccount?.id, userId) { mutableStateOf<ProfileDialog?>(null) }
    val dismissDialog = { dialog = null }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    // Profiles also open by user ID from mentions and search, before a chat exists.
    fun withChat(action: (String) -> Unit) {
        if (directChatId != null) action(directChatId)
        else viewModel.openChatByUid(userId, ::message, action)
    }
    fun shareContact() {
        if (username == null) return
        // Only share the public handle. Both the local name and the note stay private.
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, profileLink(username))
        }
        context.startActivity(Intent.createChooser(intent, "Поделиться контактом"))
    }
    if (canManageContact) {
        when (dialog) {
            ProfileDialog.Contact -> PeerContactSheet(viewModel, userId, displayName, onDismiss = dismissDialog)
            ProfileDialog.Remove -> if (savedContact != null) {
                AlertDialog(
                    onDismissRequest = dismissDialog,
                    title = { Text("Удалить контакт?") },
                    text = {
                        Text("«$displayName» исчезнет из ваших контактов вместе с личной заметкой. Переписка сохранится.")
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            dismissDialog()
                            viewModel.setPeerContact(userId, savedContact.name, false, ::message)
                        }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                    },
                    dismissButton = { TextButton(onClick = dismissDialog) { Text("Отмена") } },
                )
            }
            ProfileDialog.Secret -> if (!chat.isBlocked) {
                StartSecretChatDialog(viewModel, navController, userId, displayName, onDismiss = dismissDialog)
            }
            ProfileDialog.Qr -> if (username != null) ProfileQrDialog(username, ::shareContact, dismissDialog)
            ProfileDialog.Block -> AlertDialog(
                onDismissRequest = dismissDialog,
                title = { Text(if (chat.isBlocked) "Разблокировать пользователя?" else "Заблокировать пользователя?") },
                text = { Text(displayName) },
                confirmButton = {
                    TextButton(onClick = {
                        dismissDialog()
                        withChat { id ->
                            if (chat.isBlocked) viewModel.unblockUser(id) else viewModel.blockUser(id)
                        }
                    }) { Text(if (chat.isBlocked) "Разблокировать" else "Заблокировать") }
                },
                dismissButton = { TextButton(onClick = dismissDialog) { Text("Отмена") } },
            )
            ProfileDialog.Report -> ReportMessageDialog(
                messageText = "Профиль $publicName",
                senderDisplayName = publicName,
                onDismiss = dismissDialog,
                onSubmitReport = { reason, comment ->
                    viewModel.submitContentReport(
                        messageId = "profile_$userId", chatId = chat.id, senderId = userId,
                        senderDisplayName = publicName, senderUsername = username.orEmpty(),
                        messageText = "Профиль $publicName", reasonCategory = reason, userComment = comment,
                    )
                    dismissDialog()
                    message("Жалоба отправлена")
                },
            )
            null -> Unit
        }
    }

    // Tabs follow the order of the ScrollableTabRow below.
    var selectedTab by rememberSaveable(userId) { mutableIntStateOf(1) }
    var selectedGiftFilter by remember(userId, userGifts) { mutableStateOf("Все подарки") }

    val profileRatingState by remember(userId, isMe) {
        viewModel.observeUserRating(userId = userId, isOwnProfile = isMe)
    }.collectAsStateWithLifecycle(
        initialValue = viewModel.getUserRatingState(userId = userId, isOwnProfile = isMe)
    )

    val videos = rememberAvatarVideos(userId)
    val publicAvatars = rememberAccountPhotos(userId, profile?.profilePicUrl)
    val localAvatar = if (savedContact != null) rememberContactPhoto(activeAccount?.id, userId) else null
    val userAvatarsList = if (localAvatar != null) listOf(localAvatar) + publicAvatars else publicAvatars
    val publications = rememberAccountPhotos(userId, album = ProfilePhotos.Album.PUBLICATION)
    val actualAvatarCount = userAvatarsList.size.coerceAtLeast(1)
    val profilePagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { actualAvatarCount }
    )
    val currentAvatarIndex = profilePagerState.currentPage.coerceIn(0, actualAvatarCount - 1)

    val progress by viewModel.photoProgress.collectAsStateWithLifecycle()
    val uploadStatusText = progress[userId].orEmpty()
    val isUploadingAvatars = uploadStatusText.isNotEmpty()
    var showAvatarViewer by remember(userId) { mutableStateOf(false) }
    LaunchedEffect(userAvatarsList.firstOrNull()) { profilePagerState.scrollToPage(0) }
    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris -> if (isMe) viewModel.publishPhotos(userId, uris) }

    val listState = rememberLazyListState()
    val headerState = rememberSpringProfileHeaderState(listState = listState)

    if (showAvatarViewer && userAvatarsList.isNotEmpty()) {
        AvatarViewerDialog(
            avatars = userAvatarsList,
            initialPage = currentAvatarIndex,
            onDismiss = { showAvatarViewer = false }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (selectedTab == 0 && returnToSecretChat == null) Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.9f),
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
                            navController.navigate(AppDestinations.giftsMarketplace(userId, publicName))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("profile_send_gift_cta"),
                        shape = RoundedCornerShape(26.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text(text = "🎁", fontSize = 18.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Отправить подарок ${displayName.split(" ").firstOrNull() ?: ""}".trim(),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onPrimary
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
                backgroundColor = MaterialTheme.colorScheme.background,
                collapsedTopBarColor = Color(0xFF102639).copy(alpha = 0.96f),
                heroBottomGradientColor = Color(0xFF102639),
                avatarCount = actualAvatarCount,
                currentAvatarIndex = currentAvatarIndex,
                avatarContent = { _, _ ->
                    HorizontalPager(
                        state = profilePagerState,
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
                            val uploadedVideo = photo?.let { videos[it] }
                            if (uploadedVideo != null && page == profilePagerState.currentPage) {
                                com.example.ui.vip.VipVideo(uploadedVideo, Modifier.fillMaxSize())
                            } else if (photo == null) {
                                ProfileInitials(displayName, Modifier.fillMaxSize(), large = true)
                            } else AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .allowHardware(false)
                                    .data(photo)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Аватар пользователя $displayName",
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
                        onClick = {
                            if (returnToSecretChat != null) returnToSecretChat() else navController.popBackStack()
                        },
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
                            shape = RoundedCornerShape(20.dp),
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            if (isMe) DropdownMenuItem(
                                text = { Text("Выбрать фото", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = { Icon(Icons.Filled.AddAPhoto, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                onClick = {
                                    showOptionsMenu = false
                                    photoPickerLauncher.launch(
                                        androidx.activity.result.PickVisualMediaRequest(
                                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                }
                            )
                            if (isMe) DropdownMenuItem(
                                text = { Text("Плейлист профиля", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = { Icon(Icons.Filled.LibraryMusic, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                onClick = {
                                    showOptionsMenu = false
                                    showProfilePlaylistSheet = true
                                }
                            )
                            if (canManageContact) {
                                if (username != null) DropdownMenuItem(
                                    text = { Text("Поделиться контактом", color = MaterialTheme.colorScheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Filled.Share, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = {
                                        showOptionsMenu = false
                                        shareContact()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (chat.isBlocked) "Разблокировать" else "Заблокировать", color = MaterialTheme.colorScheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Filled.Block, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = {
                                        showOptionsMenu = false
                                        dialog = ProfileDialog.Block
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (savedContact == null) "Добавить контакт" else "Изменить контакт", color = MaterialTheme.colorScheme.onSurface) },
                                    leadingIcon = { Icon(if (savedContact == null) Icons.Filled.PersonAdd else Icons.Filled.Edit, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = {
                                        showOptionsMenu = false
                                        dialog = ProfileDialog.Contact
                                    },
                                )
                                if (savedContact != null) DropdownMenuItem(
                                    text = { Text("Удалить контакт", color = MaterialTheme.colorScheme.onSurface) },
                                    leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                    onClick = {
                                        showOptionsMenu = false
                                        dialog = ProfileDialog.Remove
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Отправить подарок", color = MaterialTheme.colorScheme.onSurface) },
                                leadingIcon = { Icon(Icons.Filled.ShoppingBag, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                onClick = {
                                    showOptionsMenu = false
                                    navController.navigateSafe(AppDestinations.giftsMarketplace(userId, publicName))
                                },
                            )
                            if (canManageContact && !chat.isBlocked && returnToSecretChat == null) DropdownMenuItem(
                                text = { Text("Начать секретный чат", color = MaterialTheme.colorScheme.onSurface) },
                                modifier = Modifier.testTag("profile_secret_chat"),
                                leadingIcon = { Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                onClick = {
                                    showOptionsMenu = false
                                    dialog = ProfileDialog.Secret
                                },
                            )
                            if (canManageContact) DropdownMenuItem(
                                text = { Text("Пожаловаться", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Filled.ReportProblem, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    showOptionsMenu = false
                                    dialog = ProfileDialog.Report
                                },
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
                            name = displayName,
                            accentColor = if (returnToSecretChat == null) MaterialTheme.colorScheme.primary else Color(0xFF80D878),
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

                        if (returnToSecretChat != null) {
                        val secretColor = if (expandFraction > 0.5f || isCompactTopBar) Color(0xFF80D878) else MaterialTheme.colorScheme.tertiary
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Lock, null, Modifier.size(15.dp), tint = secretColor)
                                Text(" Секретный чат", color = secretColor, fontSize = 14.sp)
                            }
                        } else UserRatingLevelStatusRow(
                            level = profileRatingState.level,
                                statusText = if (chat.isBot) "бот" else presence?.label.orEmpty(),
                                isOnline = presence?.online == true,
                            isSolidShield = isMe,
                            statusColor = if (expandFraction > 0.5f || isCompactTopBar) Color.White
                        else MaterialTheme.colorScheme.onSurfaceVariant,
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
                    } else if (returnToSecretChat != null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TelegramProfileButton(icon = Icons.Filled.Message, text = "Чат",
                                modifier = Modifier.weight(1f), onClick = returnToSecretChat)
                            if (onShowKey != null) TelegramProfileButton(
                                icon = Icons.Filled.Lock, text = "Ключ шифрования",
                                modifier = Modifier.weight(2f), onClick = onShowKey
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
                                onClick = {
                                    withChat { id ->
                                        val previous = navController.previousBackStackEntry
                                        val fromChat = previous?.destination?.route == AppDestinations.CHAT &&
                                            previous.arguments?.getString("chatId") == id
                                        if (!fromChat || !navController.popBackStack()) {
                                            navController.navigateSafe(AppDestinations.chat(id))
                                        }
                                    }
                                }
                            )
                            TelegramProfileButton(
                                icon = if (isMuted) Icons.Filled.NotificationsOff else Icons.Filled.Notifications,
                                text = if (isMuted) "Вкл. звук" else "Звук",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_mute"),
                                onClick = {
                                    withChat { id ->
                                        viewModel.toggleMute(id, !isMuted)
                                        message(if (!isMuted) "Уведомления выключены" else "Уведомления включены")
                                    }
                                }
                            )
                            val profileCallManager: com.example.webrtc.CallManager = org.koin.compose.koinInject()
                            fun startCall(video: Boolean) {
                                if (chat.isBlocked) {
                                    message("Разблокируйте пользователя, чтобы позвонить")
                                    return
                                }
                                withChat { id ->
                                    profileCallManager.startOutgoingCall(
                                        chatId = id,
                                        peerName = displayName,
                                        peerAvatarUrl = publicAvatars.firstOrNull().orEmpty(),
                                        isVideo = video
                                    )
                                }
                            }
                            TelegramProfileButton(
                                icon = Icons.Filled.Call,
                                text = "Звонок",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_call"),
                                onClick = { startCall(false) }
                            )
                            TelegramProfileButton(
                                icon = Icons.Filled.Videocam,
                                text = "Видео",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("profile_action_video"),
                                onClick = { startCall(true) }
                            )
                        }
                    }
                }
            )

            if (isMe) {
                com.example.ui.audio.ProfileMusicBar(
                    tracks = profilePlaylistTracks,
                    controller = profileAudioPlayer,
                    onOpenPlaylist = { showProfilePlaylistSheet = true }
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (!isMe && !chat.isBlocked && !chat.isBot) item {
                StoryAlbums(viewModel, navController, userId, "profile")
                Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    StoryPreferenceRow(viewModel, "profile:$userId")
                }
            }
            // Distinct visual separation between Header and User Information
                item {
                    Spacer(modifier = Modifier.height(10.dp))
                }

                if (username != null || !savedContact?.note.isNullOrBlank() || !profile?.bio.isNullOrBlank() ||
                    !profile?.dateOfBirth.isNullOrBlank()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                profile?.bio?.takeIf { it.isNotBlank() }?.let {
                                    UserProfileField(it, "О себе")
                                }
                                if (username != null) UserProfileField(
                                    value = username,
                                    label = "Имя пользователя",
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(username))
                                        message("Имя пользователя скопировано")
                                    },
                                    onQrClick = if (canManageContact) { { dialog = ProfileDialog.Qr } } else null,
                                )
                                profile?.dateOfBirth?.takeIf { it.isNotBlank() }?.let {
                                    UserProfileField(it, "День рождения")
                                }
                                savedContact?.note?.takeIf { it.isNotBlank() }?.let {
                                    UserProfileField(it, "Заметка · видна только вам", onClick = {
                                        dialog = ProfileDialog.Contact
                                    })
                                }
                            }
                        }
                    }
                }

                if (canManageContact && savedContact == null) {
                    item {
                        Surface(
                            onClick = { dialog = ProfileDialog.Contact },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("profile_add_contact"),
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                Icon(Icons.Filled.PersonAdd, null, tint = MaterialTheme.colorScheme.primary)
                                Text("Добавить в контакты", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            item {
                Spacer(modifier = Modifier.height(10.dp))
                ScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    edgePadding = 12.dp,
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            color = MaterialTheme.colorScheme.primary,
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
                                color = if (selectedTab == 0) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                            ) {
                                Text(
                                    text = "Подарки 💕🧸🎁",
                                    fontWeight = FontWeight.Bold,
                                    color = if (selectedTab == 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Публикации", color = if (selectedTab == 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Ссылки", color = if (selectedTab == 2) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) }
                    )
                }
            }

            // Sub-filter pills: "Все подарки" + resolved non-anonymous senders
                if (selectedTab == 0 && userGifts.isEmpty()) {
                    item {
                        Text("Подарков пока нет", Modifier.fillMaxWidth().padding(32.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                } else if (selectedTab == 0) {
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
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { selectedGiftFilter = filterLabel }
                            ) {
                                Text(
                                    text = filterLabel,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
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
                } else if (selectedTab == 1) {
                    item { ProfilePublications(publications) }
                } else {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                                text = "Нет общих ссылок",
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
            isOwner = isMe,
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
            userName = displayName,
            isOwnProfile = isMe,
            ratingState = profileRatingState,
            onDismiss = { showRatingSheet = false }
        )
    }

    if (showProfilePlaylistSheet && isMe) {
        com.example.ui.audio.CompactAudioPlayerSheet(
            controller = profileAudioPlayer,
            onDismiss = { showProfilePlaylistSheet = false },
            accountId = activeAccount?.id,
            onForwardTrack = null,
            showJumpToChat = false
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
                avatarUrl = if (gift.isAnonymous || gift.senderId.isBlank()) resolvedSenderAvatar
                        else rememberAccountPhotos(gift.senderId, thumbnail = true).firstOrNull() ?: resolvedSenderAvatar,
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
