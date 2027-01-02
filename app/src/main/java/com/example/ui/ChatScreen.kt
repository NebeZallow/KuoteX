package com.example.ui

import com.example.ui.vip.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.LightboxImageViewerDialog
import com.example.ui.components.LightboxMediaItem
import com.example.ui.components.extractLightboxMediaItem
import com.example.ui.components.extractMessageGroupId
import com.example.ui.components.isImageMessage
import com.example.ui.components.TelegramEmojiPickerBottomSheet
import androidx.compose.foundation.Image
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.ui.bot.BotChatDropdownMenu
import com.example.ui.bot.BotCommandDispatchBus
import com.example.ui.bot.BotFatherAvatar
import com.example.ui.bot.BotFormattedMessageText
import com.example.ui.bot.BotReportBottomSheet
import com.example.ui.bot.BotPrivacyPolicyBottomSheet
import com.example.ui.bot.BotDeleteAndBlockDialog
import com.example.ui.bot.TelegramVerifiedBadge
import com.example.ui.bot.createBotShortcut
import com.example.ui.bot.shareBotLink
import com.example.ui.bot.saveBotMediaToGallery
import com.example.ui.channel.TelegramAutoDeleteWheelBottomSheet
import java.util.Date
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import com.example.ui.channel.*
import com.example.ui.group.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import com.example.ui.media.*
import com.example.ui.components.ReplyMediaMeta
import com.example.ui.components.TelegramReplyCustomizationOverlay
import com.example.ui.components.TelegramReplyTypeIcon
import com.example.ui.components.extractReplyMediaMeta
import com.example.ui.navigation.AppDestinations
import com.example.ui.attachments.*
import coil.compose.AsyncImage
import com.example.data.BotGameLink
import com.example.data.BotGameMessage
import com.example.data.BotGameScore
import com.example.miniapp.MiniAppGameContext
import com.example.ui.botapi.BotGameItem
import com.example.ui.botapi.BotInlineResult

sealed interface ChatTimelineEntry {
    data class Single(val message: Message) : ChatTimelineEntry
    data class Album(val groupId: String, val messages: List<Message>) : ChatTimelineEntry
}

fun groupChatMessagesIntoEntries(messages: List<Message>): List<ChatTimelineEntry> {
    if (messages.isEmpty()) return emptyList()
    val result = ArrayList<ChatTimelineEntry>(messages.size)
    var index = 0
    while (index < messages.size) {
        val current = messages[index]
        val groupId = extractMessageGroupId(current)
        if (!groupId.isNullOrBlank() && isImageMessage(current)) {
            val batch = mutableListOf(current)
            var nextIdx = index + 1
            while (nextIdx < messages.size && batch.size < 10) {
                val candidate = messages[nextIdx]
                if (extractMessageGroupId(candidate) == groupId && isImageMessage(candidate)) {
                    batch.add(candidate)
                    nextIdx++
                } else {
                    break
                }
            }
            if (batch.size >= 2) {
                result.add(ChatTimelineEntry.Album(groupId = groupId, messages = batch))
            } else {
                result.add(ChatTimelineEntry.Single(current))
            }
            index = nextIdx
        } else {
            result.add(ChatTimelineEntry.Single(current))
            index++
        }
    }
    return result
}

@Composable
fun Modifier.telegramMessageGestures(
    onClick: () -> Unit,
    onLongClick3s: () -> Unit,
    onDoubleClick: (() -> Unit)? = null
): Modifier {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick3s by rememberUpdatedState(onLongClick3s)
    val currentOnDoubleClick by rememberUpdatedState(onDoubleClick)

    return this.pointerInput(onDoubleClick != null) {
        detectTapGestures(
            onTap = { currentOnClick() },
            onDoubleTap = if (onDoubleClick != null) {
                { currentOnDoubleClick?.invoke() }
            } else null,
            onLongPress = { currentOnLongClick3s() }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
@androidx.compose.animation.ExperimentalSharedTransitionApi
fun ChatScreen(
    viewModel: AppViewModel,
    chatId: String,
    navController: NavController,
    onPlayBotGame: (botId: String, gameShortName: String, chatId: String?, messageId: String?, inlineMessageId: String?, gameUrl: String?, gameTitle: String?) -> Unit = { _, _, _, _, _, _, _ -> }
) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val privacyState by com.example.ui.privacy.PrivacySettingsManager.state.collectAsStateWithLifecycle()
    val showGiftIconInComposer = privacyState.rule(com.example.ui.privacy.PrivacyRuleKey.GIFTS).giftsConfig.showGiftIconInChats
    val chat = chats.find { it.id == chatId } ?: Chat(
        id = chatId,
        title = when {
            chatId == "saved_messages" -> "Избранное"
            chatId.toIntOrNull() != null -> "User $chatId"
            else -> chatId
        },
        lastMessage = "",
        isGroup = false,
        isChannel = false,
        isBot = false
    )

    com.example.analytics.TrackScreen(
        screenName = "chat_screen",
        screenClass = "ChatScreen",
        params = mapOf(
            "chat_id" to chatId,
            "is_group" to chat.isGroup,
            "is_channel" to chat.isChannel,
            "is_bot" to chat.isBot
        )
    )
    
    val timeline = androidx.lifecycle.viewmodel.compose.viewModel<ChatTimelineState>(key = "history:$chatId") {
        ChatTimelineState(viewModel.getPagedMessages(chatId))
    }
    val snapshot by timeline.messages.collectAsStateWithLifecycle()
    val loadedMessages = snapshot.orEmpty()
    val historyReady = snapshot != null
    val totalMessageCount by remember(viewModel, chatId) { viewModel.getMessageCountForChat(chatId) }
        .collectAsStateWithLifecycle(initialValue = 0)
    val isLoadingMoreMap by viewModel.isLoadingMoreMessages.collectAsStateWithLifecycle()
    val isLoadingMore = isLoadingMoreMap[chatId] == true
    val hasMoreMessages = totalMessageCount > loadedMessages.size
    val vipPrefs = rememberVipPreferences()
    val chatOwner = LocalActiveAccount.current?.id
    val vipChat = remember(chatId, chatOwner, vipPrefs) { VipChatState(chatId) }
    val vipEntry = remember(chatId, navController) { navController.currentBackStackEntry }
    LaunchedEffect(vipChat, vipEntry) {
        if (vipPrefs != null) {
            val requested = vipEntry?.savedStateHandle?.remove<String>("vipTool")
            vipChat.tool = VipFeature.entries.find { it.name == requested }
        }
    }
    val starsChat = chatId == com.example.ui.stars.STARS_BOT_ID
    val ownerPrefix = remember(starsChat, chatOwner) {
        if (starsChat && chatOwner != null) com.example.ui.botapi.starsMessagePrefix(chatOwner) else null
    }
    val messages = when {
        starsChat -> loadedMessages.filter { message -> chatOwner != null && (message.senderId == chatOwner ||
            (ownerPrefix != null && message.id.startsWith(ownerPrefix) && message.senderId == "bot_$chatId")) }
        chat.isChannel && vipPrefs?.enabled("adFree", true) == true ->
            loadedMessages.filterNot { it.senderId == "system_sponsored" && it.mediaType == "sponsored" }
        else -> loadedMessages
    }
    var starsInvoice by androidx.compose.runtime.saveable.rememberSaveable(chatId, chatOwner) { mutableStateOf<String?>(null) }
    fun openStarsWallet() {
        val wallet = AppDestinations.BUY_STARS
        if (!navController.popBackStack(wallet, false)) navController.navigate(wallet) { launchSingleTop = true }
    }
    if (starsChat && chatOwner != null) starsInvoice?.let { orderId ->
        com.example.ui.stars.StarsPaymentSheet(chatOwner, orderId, onClose = { starsInvoice = null },
            onWallet = { starsInvoice = null; openStarsWallet() })
    }
    val peerId = chatOwner?.let { com.example.data.repository.FirestoreChatRepositoryImpl.resolveOtherUserId(chatId, it) }
    val vipPeer = observeVipDocument(peerId?.takeIf(::validVipId)?.let { "vipProfiles/$it" })
    val sharedWall = observeVipDocument(if (peerId != null) "chats/$chatId/vip/wallpaper" else null)
    val protection = observeVipDocument(if (peerId != null) "chats/$chatId/vip/protection" else null)
    val privateProtection = protection["value"] == 1L || vipPrefs?.enabled("protect.$chatId") == true
    val vipRestricted = chat.isSecret || privateProtection
    
    var inputText by remember(chatId) { mutableStateOf("") }
    var draftReady by remember(chatId) { mutableStateOf(false) }
    var inlineBotResults by remember { mutableStateOf<List<Pair<com.example.ui.botapi.CustomBot, BotInlineResult>>>(emptyList()) }
    var inlineBotResultSource by remember { mutableStateOf<String?>(null) }
    var inlineBotQuery by remember { mutableStateOf("") }
    val currentSenderAccount by viewModel.activeAccount.collectAsStateWithLifecycle()
    val inlineBotRegistryVersion by com.example.ui.botapi.BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val currentInputText by androidx.compose.runtime.rememberUpdatedState(inputText)
    val inlineGeoContext = androidx.compose.ui.platform.LocalContext.current
    var inlineLocationGranted by remember {
        mutableStateOf(hasInlineLocationPermission(inlineGeoContext))
    }
    val promptedInlineGeoBots = remember { mutableStateListOf<String>() }
    val inlineLocationLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        inlineLocationGranted = grants[android.Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            hasInlineLocationPermission(inlineGeoContext)
    }

    LaunchedEffect(inputText, inlineBotRegistryVersion, currentSenderAccount?.id, inlineLocationGranted) {
        val match = Regex("^@([A-Za-z][A-Za-z0-9_]{3,31})(?:\\s+(.*))?$").matchEntire(inputText.trim())
        val account = currentSenderAccount
        if (match == null || account == null) {
            inlineBotResults = emptyList()
            inlineBotResultSource = null
            inlineBotQuery = ""
            return@LaunchedEffect
        }
        val username = match.groupValues[1]
        val query = match.groupValues.getOrElse(2) { "" }.trim()
        val bot = com.example.ui.botapi.BotRegistry.getBot(username) as? com.example.ui.botapi.CustomBot
        if (bot == null || !bot.isInlineEnabled) {
            inlineBotResults = emptyList()
            inlineBotResultSource = null
            return@LaunchedEffect
        }

        if (bot.isInlineGeoEnabled && !inlineLocationGranted && !promptedInlineGeoBots.contains(bot.id)) {
            promptedInlineGeoBots.add(bot.id)
            inlineLocationLauncher.launch(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }

        inlineBotResultSource = bot.id
        inlineBotQuery = query
        delay(250L)
        val deviceLocation = if (bot.isInlineGeoEnabled && inlineLocationGranted) {
            readInlineDeviceLocation(inlineGeoContext)
        } else null
        val webhookResults = com.example.ui.BotService.requestInlineResults(
            bot = bot,
            query = query,
            senderId = account.id,
            senderUsername = account.username,
            senderName = account.displayName,
            chatType = when {
                chat.isChannel -> "channel"
                chat.isGroup -> "group"
                else -> "private"
            },
            location = deviceLocation
        )
        if (!isActive) return@LaunchedEffect
        val results = webhookResults?.map { bot to it } ?: bot.games
            .asSequence()
            .filter { com.example.ui.botapi.BotFatherProtocol.validateGameUrl(it.gameUrl) != null }
            .filter { game ->
                query.isBlank() || game.title.contains(query, ignoreCase = true) ||
                    game.description.contains(query, ignoreCase = true) ||
                    game.shortName.contains(query, ignoreCase = true)
            }
            .take(50)
            .map { game ->
                bot to BotInlineResult(
                    id = "game:${game.shortName}",
                    title = game.title,
                    description = game.description,
                    messageText = game.title,
                    gameShortName = game.shortName
                )
            }
            .toList()
        if (inputText.trim().startsWith("@$username", ignoreCase = true)) {
            inlineBotResults = results
            inlineBotResultSource = bot.id
            inlineBotQuery = query
        }
    }

    var lastPersistedDraft by remember(chatId) { mutableStateOf<String?>(null) }

    // Load persisted draft from Room database on entering chat
    androidx.compose.runtime.LaunchedEffect(chatId) {
        val savedDraft = viewModel.getDraft(chatId, chatOwner)
        lastPersistedDraft = savedDraft?.takeIf { it.isNotBlank() }
        if (!savedDraft.isNullOrBlank() && inputText.isEmpty()) {
            inputText = savedDraft
        }
        draftReady = true
    }

    var typingSent by remember(chatId) { mutableStateOf(false) }
    var lastEdit by remember(chatId) { mutableLongStateOf(0L) }
    val onComposerEdit: (String) -> Unit = { value ->
        inputText = value
        if (chatId.startsWith("direct_")) lastEdit = android.os.SystemClock.elapsedRealtime()
    }
    LaunchedEffect(chatId, lastEdit, inputText.isBlank()) {
        if (lastEdit == 0L) return@LaunchedEffect
        if (inputText.isNotBlank()) {
            if (!typingSent) {
                viewModel.setTyping(chatId, true)
                typingSent = true
            }
            kotlinx.coroutines.delay(3000)
        }
        if (typingSent) {
            viewModel.setTyping(chatId, false)
            typingSent = false
        }
    }
    DisposableEffect(chatId) {
        onDispose {
            if (typingSent) viewModel.setTyping(chatId, false)
            // Only write to Room when the draft actually changed, avoiding main-thread/flow churn on exit
            val normalizedDraft = currentInputText.takeIf { it.isNotBlank() }
            if (draftReady && normalizedDraft != lastPersistedDraft) {
                if (normalizedDraft != null) {
                    viewModel.saveDraft(chatId, normalizedDraft, chatOwner)
                } else {
                    viewModel.clearDraft(chatId, chatOwner)
                }
                lastPersistedDraft = normalizedDraft
            }
        }
    }

    // Auto-save draft changes to Room database with debouncing
    LaunchedEffect(chatId, inputText, draftReady) {
        if (!draftReady) return@LaunchedEffect
        val normalizedDraft = inputText.takeIf { it.isNotBlank() }
        if (normalizedDraft == lastPersistedDraft) return@LaunchedEffect
        if (normalizedDraft != null) {
            kotlinx.coroutines.delay(350L)
            viewModel.saveDraft(chatId, normalizedDraft, chatOwner)
            lastPersistedDraft = normalizedDraft
        } else {
            viewModel.clearDraft(chatId, chatOwner)
            lastPersistedDraft = null
        }
    }

    val groupMembers by if (chat.isGroup || chat.isChannel) viewModel.getGroupMembers(chatId).collectAsState(initial = emptyList()) else remember { mutableStateOf(emptyList()) }
    val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
    val chatQueuedCount by viewModel.getQueuedCountForChat(chatId).collectAsStateWithLifecycle(initialValue = 0)
    val isSyncingQueue by viewModel.isSyncingQueue.collectAsStateWithLifecycle()
    val chatLastSyncTime by viewModel.observeChatLastSyncTime(chatId).collectAsStateWithLifecycle(initialValue = null)
    var replyingToMessage by remember { mutableStateOf<Message?>(null) }
    var customQuoteText by remember { mutableStateOf<String?>(null) }
    var isFragmentQuote by remember { mutableStateOf(false) }
    var replyAuthorOverride by remember { mutableStateOf<String?>(null) }
    var replySourceChatId by remember { mutableStateOf<String?>(null) }
    var replySourceChatTitle by remember { mutableStateOf<String?>(null) }
    var selectedMessageIds by remember { mutableStateOf(emptySet<String>()) }
    val isSelectionMode = selectedMessageIds.isNotEmpty()
    var showBatchDeleteDialog by remember(chatId) { mutableStateOf(false) }
    var singleDelete by remember(chatId) { mutableStateOf<Message?>(null) }
    var showReplyOptions by remember { mutableStateOf(false) }

    fun clearActiveReply() {
        replyingToMessage = null
        customQuoteText = null
        isFragmentQuote = false
        replyAuthorOverride = null
        replySourceChatId = null
        replySourceChatTitle = null
    }

    fun startInChatReply(target: Message) {
        replyingToMessage = target
        customQuoteText = null
        isFragmentQuote = false
        replyAuthorOverride = null
        replySourceChatId = null
        replySourceChatTitle = null
    }

    val globalReplyDrafts by viewModel.replyDrafts.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(globalReplyDrafts, chatId) {
        globalReplyDrafts[chatId]?.let { draft ->
            replyingToMessage = draft.message
            customQuoteText = draft.customQuoteText
            isFragmentQuote = draft.isFragmentQuote
            replyAuthorOverride = draft.authorName.takeIf { it.isNotBlank() }
            replySourceChatId = draft.sourceChatId.takeIf { it.isNotBlank() }
            replySourceChatTitle = draft.sourceChatTitle.takeIf { it.isNotBlank() }
            viewModel.setReplyDraft(chatId, null)
        }
    }

    val forwardDraftMap by viewModel.forwardDrafts.collectAsStateWithLifecycle()
    val currentForwardDraft = forwardDraftMap[chatId]
    var showForwardDraftOptions by remember { mutableStateOf(false) }
    var isSearchMode by rememberSaveable(chatId) { mutableStateOf(false) }
    var searchQuery by rememberSaveable(chatId) { mutableStateOf("") }
    var searchSender by remember { mutableStateOf("") }
    var searchMediaOnly by remember { mutableStateOf(false) }
    var showSearchFilters by remember { mutableStateOf(false) }
    var searchStartDate by remember { mutableStateOf<Long?>(null) }
    var searchEndDate by remember { mutableStateOf<Long?>(null) }
    
    val taggedMessages = if (vipPrefs != null && chatId == "saved_messages" && vipChat.filter.isNotEmpty())
        messages.filter { vipPrefs.get("tag.★${it.id}") == vipChat.filter } else messages
    val filteredMessages = if (!isSearchMode) taggedMessages else taggedMessages.filter { msg ->
        val queryMatch = searchQuery.isBlank() || msg.text.contains(searchQuery, ignoreCase = true) || msg.senderId.contains(searchQuery, ignoreCase = true)
        val senderMatch = searchSender.isBlank() || msg.senderId.contains(searchSender, ignoreCase = true)
        val mediaMatch = if (searchMediaOnly) (msg.mediaPath != null || msg.audioPath != null || msg.documentData != null) else true
        val startDateMatch = if (searchStartDate != null) msg.timestamp >= searchStartDate!! else true
        val endDateMatch = if (searchEndDate != null) msg.timestamp <= searchEndDate!! else true
        queryMatch && senderMatch && mediaMatch && startDateMatch && endDateMatch
    }
    val timelineEntries = remember(filteredMessages) {
        groupChatMessagesIntoEntries(filteredMessages)
    }
    val botGameScores = remember(messages) { messages.mapNotNull(BotGameScore::fromMessage) }

    val activeAccount = LocalActiveAccount.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    
    var showDisappearingDialog by remember { mutableStateOf(false) }
    var expiresIn by remember { mutableStateOf<Long?>(null) }
    
    var showScheduleDialog by remember { mutableStateOf(false) }
    
    var showReactionDialogFor by remember { mutableStateOf<String?>(null) }
    var messageToReport by remember { mutableStateOf<Message?>(null) }
    
    var inputMode by rememberSaveable(chatId) { mutableStateOf(com.example.ui.components.ChatInputMode.VOICE) }
    var isVoiceRecording by remember(chatId, activeAccount?.id) { mutableStateOf(false) }
    var isVoiceLocked by remember(chatId, activeAccount?.id) { mutableStateOf(false) }
    val voiceRecorder = rememberVoiceRecorder(chatId to activeAccount?.id) {
        isVoiceRecording = false
        isVoiceLocked = false
    }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var showMediaPanel by remember { mutableStateOf(false) }
    var mediaPanelInitialTab by remember { mutableStateOf(MediaPanelTab.EMOJI) }
    var isSilentBroadcast by remember { mutableStateOf(false) }
    val composerFocusRequester = remember { FocusRequester() }
    var isComposerFocused by remember { mutableStateOf(false) }
    val composerDensity = androidx.compose.ui.platform.LocalDensity.current
    val isImeOpen = WindowInsets.ime.getBottom(composerDensity) > 0
    var hadImeOpen by remember { mutableStateOf(false) }
    LaunchedEffect(isImeOpen) {
        if (isImeOpen) {
            hadImeOpen = true
        } else if (hadImeOpen) {
            hadImeOpen = false
            if (isComposerFocused) {
                focusManager.clearFocus()
                isComposerFocused = false
            }
        }
    }
    val largeEmojiEnabled by MediaExpressionManager.largeEmojiEnabled.collectAsStateWithLifecycle()
    val quickReactionEmoji by MediaExpressionManager.quickReaction.collectAsStateWithLifecycle()
    val emojiHintMode by MediaExpressionManager.emojiHintMode.collectAsStateWithLifecycle()
    val stickerPacksState by MediaExpressionManager.stickerPacks.collectAsStateWithLifecycle()
    val suggestedStickers = remember(inputText, emojiHintMode, stickerPacksState) {
        MediaExpressionManager.getSuggestedStickersForInput(inputText)
    }

    LaunchedEffect(isVoiceRecording) {
        if (isVoiceRecording) {
            recordingSeconds = 0
            while (isVoiceRecording) {
                kotlinx.coroutines.delay(1000L)
                recordingSeconds++
            }
        } else {
            recordingSeconds = 0
        }
    }

    // Notification states
    var showNotificationSubmenu by remember { mutableStateOf(false) }
    var showMuteDurationPicker by remember { mutableStateOf(false) }
    var showCustomNotificationSettings by remember { mutableStateOf(false) }
    var isSoundMuted by remember { mutableStateOf(false) }
    var selectedMuteDuration by remember { mutableStateOf("30 мин.") }

    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showLeaveChannelDialog by remember { mutableStateOf(false) }

    var showBotReportDialog by remember { mutableStateOf(false) }
    var showBotPrivacyPolicyDialog by remember { mutableStateOf(false) }
    var showBotDeleteAndBlockDialog by remember { mutableStateOf(false) }
    var showBotAutoDeleteDialog by remember { mutableStateOf(false) }
    var botAutoDeletePeriod by remember { mutableStateOf<String?>(null) }
    var showBotFatherMiniApp by remember { mutableStateOf(false) }
    var isBotFatherMiniAppMinimized by remember { mutableStateOf(false) }
    var minimizedBotFatherSubBot by remember { mutableStateOf<com.example.ui.botapi.CustomBot?>(null) }
    val activeMiniAppSession by viewModel.activeMiniAppSession.collectAsStateWithLifecycle()
    val allContactsList by viewModel.contacts.collectAsStateWithLifecycle()
    // Keep personal contact aliases out of messages, quotes and forwarded metadata.
    val headerName = remember(allContactsList, peerId, chat.title) {
        allContactsList.firstOrNull { it.isRegistered && it.id == peerId }
            ?.name?.takeIf { it.isNotBlank() } ?: chat.title
    }

    // Custom notification settings states
    var notifShowText by remember { mutableStateOf(true) }
    var notifShowHistory by remember { mutableStateOf(false) }
    var notifSound by remember { mutableStateOf("По умолчанию") }
    var notifVibration by remember { mutableStateOf("По умолчанию") }
    var notifPriority by remember { mutableStateOf("Как в настройках") }
    var notifPopupEnabled by remember { mutableStateOf(false) }
    var notifCallVibration by remember { mutableStateOf("По умолчанию") }
    var notifCallRingtone by remember { mutableStateOf("По умолчанию") }
    var notifLedColor by remember { mutableStateOf(Color(0xFF00B0FF)) }

    var showVibrationPicker by remember { mutableStateOf(false) }
    var showPriorityPicker by remember { mutableStateOf(false) }
    var showSoundPicker by remember { mutableStateOf(false) }
    
    
    val presence = if (chat.isGroup || chat.isChannel || chat.isBot || chat.isBlocked) null
        else rememberPresence(chatId, chatOwner)

    val typingChats by viewModel.typingChats.collectAsState()
    val isTyping = typingChats.contains(chatId)
    
    val context = androidx.compose.ui.platform.LocalContext.current
    val chatError by viewModel.moderationAlertMessage.collectAsStateWithLifecycle()
    LaunchedEffect(chatError) {
        chatError?.let {
            android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
            viewModel.clearModerationAlert()
        }
    }

    val botsRegistryVersion by com.example.ui.botapi.BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val currentBotObj = remember(chatId, botsRegistryVersion) {
        com.example.ui.botapi.BotRegistry.getBot(chatId)
            ?: com.example.ui.botapi.BotRegistry.getCustomBots().find { it.id == chatId }
    }
    val currentCustomBot = currentBotObj as? com.example.ui.botapi.CustomBot
    val pendingBotDispatch by BotCommandDispatchBus.pendingCommand.collectAsStateWithLifecycle()
    LaunchedEffect(pendingBotDispatch, chatId, activeAccount?.id) {
        val dispatch = pendingBotDispatch
        if (dispatch != null && dispatch.first.equals(chatId, ignoreCase = true)) {
            viewModel.sendMessage(chatId, activeAccount?.id ?: "", dispatch.second, null, expiresIn)
            BotCommandDispatchBus.clear()
        }
    }

    var selectedFileUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var selectedFileName by remember { mutableStateOf("") }
    var selectedFileSize by remember { mutableStateOf(0L) }
    var selectedFileMime by remember { mutableStateOf("") }
    var showFilePreviewDialog by remember { mutableStateOf(false) }

    var selectedCompressionPreset by remember { mutableStateOf(com.example.utils.ImageCompressionPreset.BALANCED_AUTO) }
    var compressionPreviewStats by remember { mutableStateOf<com.example.utils.ImageCompressionResult?>(null) }
    var isAnalyzingCompression by remember { mutableStateOf(false) }

    val uploadProgressState by viewModel.photoUploadState.collectAsState()

    androidx.compose.runtime.LaunchedEffect(selectedFileUri, selectedCompressionPreset, showFilePreviewDialog) {
        if (showFilePreviewDialog && selectedFileUri != null && selectedFileMime.startsWith("image/")) {
            isAnalyzingCompression = true
            try {
                val res = com.example.utils.ImageCompressionManager.compressImage(
                    context = context,
                    imageUri = selectedFileUri!!,
                    originalName = selectedFileName,
                    preset = selectedCompressionPreset
                )
                compressionPreviewStats = res
            } catch (e: Exception) {
                compressionPreviewStats = null
            } finally {
                isAnalyzingCompression = false
            }
        } else if (!showFilePreviewDialog) {
            compressionPreviewStats = null
        }
    }

    val filePickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri: android.net.Uri? ->
        uri?.let {
            selectedFileUri = it
            var name = "Unknown File"
            var size = 0L
            var mime = context.contentResolver.getType(it) ?: "application/octet-stream"
            context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIdx != -1) name = cursor.getString(nameIdx)
                    val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (sizeIdx != -1) size = cursor.getLong(sizeIdx)
                }
            }
            if (size > 5L * 1024 * 1024 * 1024) { // 5 GB limit
                android.widget.Toast.makeText(context, "File exceeds 5 GB limit", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                selectedFileName = name
                selectedFileSize = size
                selectedFileMime = mime
                showFilePreviewDialog = true
            }
        }
    }

    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        uri?.let {
            selectedFileUri = it
            var name = "Photo_${System.currentTimeMillis()}.jpg"
            var size = 0L
            var mime = context.contentResolver.getType(it) ?: "image/jpeg"
            context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (nameIdx != -1) name = cursor.getString(nameIdx)
                    val sizeIdx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (sizeIdx != -1) size = cursor.getLong(sizeIdx)
                }
            }
            selectedFileName = name
            selectedFileSize = size
            selectedFileMime = mime
            showFilePreviewDialog = true
        }
    }

    var lightboxInitialIndex by remember { mutableIntStateOf(0) }
    var activeLightboxItems by remember { mutableStateOf<List<LightboxMediaItem>>(emptyList()) }
    var showLightboxViewer by remember { mutableStateOf(false) }
    var activeVideoNoteToView by remember { mutableStateOf<Message?>(null) }
    var videoNoteContextMessage by remember { mutableStateOf<Message?>(null) }
    var audioContextMessage by remember { mutableStateOf<Message?>(null) }
    var audioQuickMenuTarget by remember { mutableStateOf<com.example.ui.audio.ChatAudioItem?>(null) }
    var showCompactAudioSheet by remember { mutableStateOf(false) }
    val pauseVideoNoteRef = remember { mutableStateOf<() -> Unit>({}) }
    val pauseAudioRef = remember { mutableStateOf<() -> Unit>({}) }
    val videoNotePlayer = com.example.ui.videonote.rememberVideoNotePlaybackController(
        chatId = chatId,
        onPlaybackStarted = { pauseAudioRef.value() }
    )
    val audioPlayer = com.example.ui.audio.rememberChatAudioPlayerController(
        chatId = chatId,
        onPlaybackStarted = { pauseVideoNoteRef.value() }
    )
    SideEffect {
        pauseVideoNoteRef.value = { videoNotePlayer.pause() }
        pauseAudioRef.value = { audioPlayer.pause() }
    }
    val audioPlayerState by audioPlayer.state.collectAsStateWithLifecycle()
    val profilePlaylistTracks by com.example.ui.audio.ProfilePlaylistStore.tracks.collectAsStateWithLifecycle()
    LaunchedEffect(activeAccount?.id) {
        com.example.ui.audio.ProfilePlaylistStore.ensureLoaded(context, activeAccount?.id)
    }
    val allRegisteredUsers by viewModel.registeredUsers.collectAsStateWithLifecycle()
    val peerRegisteredUser = remember(allRegisteredUsers, peerId) {
        peerId?.let { id -> allRegisteredUsers.firstOrNull { it.id == id } }
    }
    val lastIncomingPeerMessage = remember(messages, peerId, chatId) {
        if (peerId == null) null
        else messages.lastOrNull { it.senderId == peerId && it.chatId == chatId }
    }
    val isEligibleDirectPeer = chatOwner != null && peerId != null && peerId != chatOwner &&
        !chat.isGroup && !chat.isChannel && !chat.isBot && !chat.isBlocked && !chat.isSecret
    val showPeerNotInContactsCard = isEligibleDirectPeer &&
        !chat.isContact && !chat.isActionMenuDismissed && !isSearchMode && lastIncomingPeerMessage != null
    val jumpToChatMessage: (String) -> Unit = { targetId ->
        val idx = timelineEntries.indexOfFirst { entry ->
            when (entry) {
                is ChatTimelineEntry.Single -> entry.message.id == targetId
                is ChatTimelineEntry.Album -> entry.messages.any { it.id == targetId }
            }
        }
        if (idx >= 0) {
            val headerOffset = (if (hasMoreMessages && !isSearchMode) 1 else 0) +
                (if (showPeerNotInContactsCard) 1 else 0)
            coroutineScope.launch {
                listState.animateScrollToItem(idx + headerOffset)
            }
        }
    }
    val activity = remember(context) {
        var currentContext = context
        while (currentContext is android.content.ContextWrapper) {
            if (currentContext is android.app.Activity) {
                break
            }
            currentContext = currentContext.baseContext
        }
        currentContext as? android.app.Activity
    }
    
    DisposableEffect(vipRestricted, activity) {
        val wasSecure = ((activity?.window?.attributes?.flags ?: 0) and android.view.WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (vipRestricted && !wasSecure) {
            activity?.window?.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE
            )
        }
        onDispose {
            if (vipRestricted && !wasSecure) {
                activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
    
    LaunchedEffect(chatId) {
        withContext(Dispatchers.IO) {
            MediaExpressionManager.init(context)
            ChannelCustomizationManager.init(context)
        }
    }

    LaunchedEffect(chatId, activeAccount?.id, chat.unreadCount) {
        if (chat.unreadCount > 0 || !chatId.startsWith("direct_")) {
            activeAccount?.let { viewModel.markMessagesAsRead(chatId, it.id) }
        }
    }

    LaunchedEffect(chatId, chat.isChannel) {
        if (chat.isChannel) {
            viewModel.observeChannelDiscussionSync(chatId).collect { }
        }
    }

    BackHandler(enabled = isSelectionMode || isSearchMode || showMediaPanel) {
        if (isSelectionMode) {
            selectedMessageIds = emptySet()
        } else if (showMediaPanel) {
            showMediaPanel = false
        } else if (isSearchMode) {
            focusManager.clearFocus()
            keyboardController?.hide()
            isSearchMode = false
            searchQuery = ""
        }
    }
    
    var showAttachmentMenu by remember { mutableStateOf(false) }
    var showTelegramAttachmentSheet by remember { mutableStateOf(false) }
    var attachmentSheetInitialTab by remember { mutableStateOf(AttachmentTab.GALLERY) }
    
    val channelCustomizationsMap by ChannelCustomizationManager.getCustomizationFlow(chatId).collectAsState()
    val allCustomizationsMap by ChannelCustomizationManager.getAllCustomizationsFlow().collectAsState()
    val channelCustomization = channelCustomizationsMap[chatId] ?: ChannelCustomization(chatId = chatId)
    val channelMessageScheme = channelCustomization.activeMessageScheme
    val channelPollsMap by ChannelCustomizationManager.getPollsFlow(chatId).collectAsState()
    val channelPolls = channelPollsMap[chatId] ?: emptyList()
    var showCreatePollDialog by remember { mutableStateOf(false) }
    val isChannelOrGroupAdmin = com.example.ui.channel.isChannelAdminOrCreator(groupMembers, activeAccount)
    val isCopyingRestricted = privateProtection || (chat.isChannel && channelCustomization.restrictSavingContent && !isChannelOrGroupAdmin)
    VipChatProcessing(vipPrefs, chatId, messages, vipRestricted || isCopyingRestricted, vipChat.translations)
    if (vipPrefs != null && !chat.isChannel && !chat.isBot) {
        VipChatPanel(vipChat, chat, vipPrefs, messages, inputText, sharedWall, protection, vipRestricted,
            changeDraft = { inputText = it },
            send = { text, document ->
                if (vipActive(vipPrefs.uid)) viewModel.sendMessage(chatId, vipPrefs.uid, text,
                    expiresIn = expiresIn, documentData = document, sendAsIdentity = null)
            },
            react = { message, emoji -> viewModel.reactTo(message, emoji) },
            attach = { tab -> attachmentSheetInitialTab = tab; showTelegramAttachmentSheet = true })
    }
    LaunchedEffect(isCopyingRestricted) {
        if (isCopyingRestricted) { showLightboxViewer = false; activeVideoNoteToView = null }
    }
    val currentChannelMember = com.example.ui.channel.findCurrentChannelMember(groupMembers, activeAccount)
    val linkedDiscussionGroupId = remember(chat.isChannel, chat.linkedDiscussionGroupId, channelCustomization.discussionChatId) {
        if (chat.isChannel) {
            chat.linkedDiscussionGroupId?.takeIf { it.isNotBlank() }
                ?: channelCustomization.discussionChatId?.takeIf { it.isNotBlank() }
        } else null
    }
    val linkedDiscussionGroup = remember(chat.isChannel, linkedDiscussionGroupId, chats) {
        if (chat.isChannel && linkedDiscussionGroupId != null) {
            chats.find { it.id == linkedDiscussionGroupId && it.isGroup }
        } else null
    }
    val postCommentCounts by if (chat.isChannel) {
        viewModel.observeChannelPostCommentCounts(chatId).collectAsStateWithLifecycle(initialValue = emptyMap())
    } else {
        remember { mutableStateOf(emptyMap()) }
    }
    val linkedDiscussionGroupCustom = linkedDiscussionGroup?.id?.let { allCustomizationsMap[it] }
    val parentLinkedChannelCustom = remember(chat.isGroup, chat.linkedChannelId, chatId, allCustomizationsMap) {
        if (chat.isGroup) {
            allCustomizationsMap.values.firstOrNull { it.discussionChatId == chatId }
                ?: chat.linkedChannelId?.let { allCustomizationsMap[it] }
        } else null
    }
    val parentLinkedChannel = remember(parentLinkedChannelCustom, chat.linkedChannelId, chats) {
        val targetId = parentLinkedChannelCustom?.chatId ?: chat.linkedChannelId
        targetId?.let { cid -> chats.find { it.id == cid && it.isChannel } }
    }
    val allChatAudioItems = remember(messages, chat, chats, parentLinkedChannel, groupMembers, activeAccount) {
        messages.mapNotNull { msg ->
            val isChannelOrAnon = msg.senderIdentityType == "CHANNEL" || msg.senderIdentityType == "GROUP"
            val msgIsMe = msg.senderId == activeAccount?.id && !isChannelOrAnon
            val msgSenderName = if (msgIsMe) {
                "Вы"
            } else {
                resolveMessageAuthorDisplayName(
                    message = msg,
                    chat = chat,
                    allChats = chats,
                    parentLinkedChannel = parentLinkedChannel,
                    groupMembers = groupMembers,
                    activeAccount = activeAccount
                )
            }
            com.example.ui.audio.ChatAudioItem.fromMessage(
                message = msg,
                senderName = msgSenderName,
                isMe = msgIsMe,
                senderAvatarUrl = msg.senderAvatarUrl
            )
        }
    }
    val chatTrackPlaylist = remember(allChatAudioItems) {
        allChatAudioItems.filter { !it.isVoiceNote }
    }
    val chatVoicePlaylist = remember(allChatAudioItems) {
        allChatAudioItems.filter { it.isVoiceNote }
    }
    val availableSendAsIdentities by viewModel.observeAvailableSendAsIdentities(chatId)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var selectedSendAsIdentity by remember(chatId) { mutableStateOf<SendAsIdentity?>(null) }
    val activeSendAsIdentity = remember(chatId, chat.isChannel, availableSendAsIdentities, selectedSendAsIdentity) {
        availableSendAsIdentities.find {
            it.id == selectedSendAsIdentity?.id && it.type == selectedSendAsIdentity?.type
        } ?: if (chat.isChannel) {
            availableSendAsIdentities.find { it.id == chatId && it.type == "CHANNEL" }
                ?: availableSendAsIdentities.firstOrNull()
        } else {
            availableSendAsIdentities.firstOrNull()
        }
    }
    fun recordingReplyAuthor() = replyingToMessage?.let { target ->
        replyAuthorOverride?.takeIf { it.isNotBlank() } ?: resolveMessageAuthorDisplayName(
            message = target, chat = chat, allChats = chats, parentLinkedChannel = parentLinkedChannel,
            groupMembers = groupMembers, activeAccount = activeAccount
        )
    }

    val (roundCamera, startRoundVideo) = rememberRoundCamera(chatId, activeAccount?.id) { file, uid ->
        viewModel.uploadAndSendVideo(
            context = context.applicationContext,
            chatId = chatId,
            senderId = uid,
            videoUri = android.net.Uri.fromFile(file),
            fileName = file.name,
            expiresIn = expiresIn,
            roundVideo = true,
            replyToMessageId = replyingToMessage?.id,
            replyToMessageText = customQuoteText ?: replyingToMessage?.text,
            replyAuthorName = recordingReplyAuthor(),
            replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
            replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
            replyIsFragmentQuote = replyingToMessage != null && (isFragmentQuote || customQuoteText != null),
            sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null
        )
        clearActiveReply()
    }

    fun cancelVoiceRecording() {
        voiceRecorder.cancel()
        isVoiceRecording = false
        isVoiceLocked = false
        recordingSeconds = 0
    }

    fun sendVoiceRecording() {
        if (!isVoiceRecording) return
        val file = voiceRecorder.finish()
        isVoiceRecording = false
        isVoiceLocked = false
        recordingSeconds = 0
        val senderId = activeAccount?.id
        if (file == null) {
            android.widget.Toast.makeText(context, "Запись слишком короткая", android.widget.Toast.LENGTH_SHORT).show()
        } else if (senderId == null) {
            file.delete()
        } else {
            viewModel.uploadAndSendAudio(
                context = context.applicationContext,
                chatId = chatId,
                senderId = senderId,
                audioUri = android.net.Uri.fromFile(file),
                title = "Голосовое сообщение",
                fileName = file.name,
                mimeType = "audio/mp4",
                voiceNote = true,
                expiresIn = expiresIn,
                replyToMessageId = replyingToMessage?.id,
                replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                replyAuthorName = recordingReplyAuthor(),
                replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                replyIsFragmentQuote = replyingToMessage != null && (isFragmentQuote || customQuoteText != null),
                sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null
            )
            clearActiveReply()
        }
    }

    fun startMediaRecording(mode: com.example.ui.components.ChatInputMode, locked: Boolean) {
        focusManager.clearFocus()
        keyboardController?.hide()
        if (mode == com.example.ui.components.ChatInputMode.VIDEO) {
            startRoundVideo(locked)
        } else if (activeAccount?.id != null) {
            isVoiceRecording = voiceRecorder.begin()
            isVoiceLocked = isVoiceRecording && locked
        }
    }

    var showSendAsMenu by remember { mutableStateOf(false) }
    val pendingJoinRequests by if (chat.isGroup && isChannelOrGroupAdmin) {
        viewModel.observePendingJoinRequests(chatId).collectAsStateWithLifecycle(initialValue = emptyList())
    } else remember { mutableStateOf(emptyList()) }
    var invitePreviewResolution by remember { mutableStateOf<InvitePreviewResolution?>(null) }
    val channelGreetingMessages = remember(channelCustomization) {
        ChannelCustomizationManager.getEffectiveGreetingMessages(channelCustomization)
    }
    val showGreetingInChat = (chat.isChannel || chat.isGroup) && !isChannelOrGroupAdmin && !isSearchMode && channelGreetingMessages.isNotEmpty()
    LaunchedEffect(chatId, activeAccount?.id, currentChannelMember?.userId, channelGreetingMessages.size) {
        val accountId = activeAccount?.id
        if (!accountId.isNullOrBlank() && showGreetingInChat && currentChannelMember != null) {
            ChannelCustomizationManager.consumeGreetingMessagesForNewMember(chatId, accountId)
        }
    }

    fun launchForwardPicker(targetMsgs: List<Message>, hideSender: Boolean = false) {
        if (targetMsgs.isEmpty()) return
        focusManager.clearFocus()
        keyboardController?.hide()
        val sorted = targetMsgs.sortedBy { it.timestamp }
        val forwardItems = sorted.map { m ->
            val authorName = if (m.isForwarded && !m.forwardOriginalSenderName.isNullOrBlank()) {
                m.forwardOriginalSenderName
            } else {
                resolveMessageAuthorDisplayName(
                    message = m,
                    chat = chat,
                    allChats = chats,
                    parentLinkedChannel = parentLinkedChannel,
                    groupMembers = groupMembers,
                    activeAccount = activeAccount
                )
            }
            Pair(m, authorName)
        }
        val firstMsg = sorted.firstOrNull()
        val primarySenderName = if (firstMsg?.isForwarded == true && !firstMsg.forwardOriginalSenderName.isNullOrBlank()) {
            firstMsg.forwardOriginalSenderName
        } else if (firstMsg != null) {
            resolveMessageAuthorDisplayName(
                message = firstMsg,
                chat = chat,
                allChats = chats,
                parentLinkedChannel = parentLinkedChannel,
                groupMembers = groupMembers,
                activeAccount = activeAccount
            )
        } else {
            chat.title
        }
        val primarySenderUsername = when {
            firstMsg?.senderId == activeAccount?.id -> activeAccount?.username
            chat.id == firstMsg?.senderId -> chat.title.lowercase().replace(" ", "_")
            else -> null
        }
        val botObj = com.example.ui.botapi.BotRegistry.getBot(chat.id)
            ?: com.example.ui.botapi.BotRegistry.getCustomBots().find { it.id == chat.id }
        val customBot = botObj as? com.example.ui.botapi.CustomBot
        val firstDocAvatar = firstMsg?.documentData?.takeIf { it.isNotBlank() }?.let {
            runCatching { org.json.JSONObject(it).optString("forwardSenderAvatarUrl") }.getOrNull()
        }?.takeIf { it.isNotBlank() }
        val primaryAvatarUrl = firstDocAvatar ?: if (firstMsg?.senderId == activeAccount?.id) {
            activeAccount?.profilePicUrl?.takeIf { it.isNotBlank() }
        } else {
            firstMsg?.senderAvatarUrl?.takeIf { it.isNotBlank() } ?: customBot?.botPicUri?.takeIf { it.isNotBlank() }
        }
        val primarySenderId = when {
            firstMsg?.isForwarded == true && !firstMsg.forwardOriginalSenderId.isNullOrBlank() -> firstMsg.forwardOriginalSenderId
            firstMsg?.senderId == activeAccount?.id -> activeAccount?.id
            !firstMsg?.senderIdentityId.isNullOrBlank() -> firstMsg?.senderIdentityId
            else -> firstMsg?.senderId ?: chat.id
        }
        viewModel.openTargetChatPicker(
            TargetChatPickerSession(
                mode = "forward",
                sourceChatId = chatId,
                sourceChatTitle = chat.title,
                forwardMessages = forwardItems,
                forwardPrimarySenderId = primarySenderId,
                forwardPrimarySenderName = primarySenderName,
                forwardPrimarySenderUsername = primarySenderUsername,
                forwardPrimarySenderAvatarUrl = primaryAvatarUrl,
                forwardHideSender = hideSender
            )
        )
        navController.navigateSafe(AppDestinations.chatTargetPicker("forward"))
    }
    
    val activeTheme by viewModel.theme.collectAsStateWithLifecycle()
    val edgeSwipeOffset = remember { Animatable(0f) }
    var isNavigatingBack by remember { mutableStateOf(false) }
    val triggerSmoothBack: () -> Unit = {
        if (!isNavigatingBack) {
            isNavigatingBack = true
            focusManager.clearFocus()
            keyboardController?.hide()
            if (!navController.popBackStackSafe()) {
                isNavigatingBack = false
                coroutineScope.launch { edgeSwipeOffset.animateTo(0f) }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (activeTheme == AppTheme.DEFAULT) Modifier.background(chatBackdrop()) else Modifier)
            .graphicsLayer {
                translationX = edgeSwipeOffset.value
            }
    ) {
        com.example.ui.channel.ChannelBackgroundLayer(
            customization = channelCustomization,
            transparentWhenNone = true,
            activeTheme = activeTheme,
            modifier = Modifier.fillMaxSize()
        )
        VipWallpaper(vipPrefs?.number("wall.$chatId", -1)?.takeIf { it >= 0 }
            ?: (sharedWall["value"] as? Long)?.toInt())
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(1.dp)
                .zIndex(25f)
                .background(Color.White.copy(alpha = 0.08f))
        )
        Scaffold(
            containerColor = Color.Transparent,
        topBar = {
            if (isSelectionMode) {
                TopAppBar(
                    title = {
                        Text(
                            text = "Выбрано: ${selectedMessageIds.size}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            modifier = Modifier.semantics {
                                contentDescription = "Выбрано сообщений: ${selectedMessageIds.size}"
                            }
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { selectedMessageIds = emptySet() }) {
                            Icon(Icons.Filled.Close, contentDescription = "Отменить выбор сообщений")
                        }
                    },
                    actions = {
                        val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
                        val selectedMsgs = messages.filter { selectedMessageIds.contains(it.id) }
                        
                        // Pin/Unpin if single message selected
                        if (selectedMessageIds.size == 1) {
                            val singleMsg = selectedMsgs.firstOrNull()
                            val isPinned = singleMsg?.isPinned == true
                            IconButton(onClick = {
                                singleMsg?.let {
                                    if (it.isPinned) {
                                        viewModel.unpinMessage(chatId, it.id)
                                    } else {
                                        viewModel.pinMessage(chatId, it.id)
                                    }
                                    selectedMessageIds = emptySet()
                                }
                            }) {
                                Icon(
                                    Icons.Filled.PushPin,
                                    contentDescription = if (isPinned) "Открепить выбранное сообщение" else "Закрепить выбранное сообщение"
                                )
                            }
                        }

                        if (!isCopyingRestricted) {
                            IconButton(onClick = {
                                val combinedText = selectedMsgs.joinToString("\n\n") { it.text }
                                if (combinedText.isNotBlank()) {
                                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(combinedText))
                                    android.widget.Toast.makeText(context, "Скопировано", android.widget.Toast.LENGTH_SHORT).show()
                                }
                                selectedMessageIds = emptySet()
                            }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Копировать выбранные сообщения")
                            }
                        }
                        if (!chat.isSecret && !isCopyingRestricted) {
                            IconButton(onClick = {
                                launchForwardPicker(selectedMsgs)
                                selectedMessageIds = emptySet()
                            }) {
                                Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = "Переслать выбранные сообщения")
                            }
                        }
                        IconButton(onClick = { showBatchDeleteDialog = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Удалить выбранные сообщения", tint = MaterialTheme.colorScheme.error)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
                    )
                )
            } else if (isSearchMode) {
                TopAppBar(
                    title = {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .semantics {
                                    contentDescription = "Поле поиска сообщений в чате"
                                },
                            placeholder = { Text("Поиск по сообщениям...") },
                            singleLine = true
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { 
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            isSearchMode = false
                            searchQuery = "" 
                        }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Закрыть поиск")
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSearchFilters = true }) {
                            Icon(Icons.Filled.FilterList, contentDescription = "Фильтры поиска сообщений")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                        scrolledContainerColor = MaterialTheme.colorScheme.surface
                    )
                )
            } else {
                TopAppBar(
                title = {
                    val sharedTransitionScope = LocalSharedTransitionScope.current
                    val animatedVisibilityScope = LocalAnimatedVisibilityScope.current
                    
                    var botUsersText by remember { mutableStateOf<String?>(null) }
                    if (chat.isBot) {
                        val activeUsers by viewModel.getBotActiveUsersCount(chat.id).collectAsStateWithLifecycle(initialValue = 0)
                        if (activeUsers > 0) {
                            botUsersText = "${java.text.NumberFormat.getInstance(java.util.Locale("ru", "RU")).format(activeUsers)} пользователей"
                        } else {
                            botUsersText = "бот"
                        }
                    }

                    val subCount = groupMembers.size.coerceAtLeast(1)
                    val channelSubText = when {
                        subCount % 10 == 1 && subCount % 100 != 11 -> "$subCount подписчик"
                        subCount % 10 in 2..4 && (subCount % 100 < 10 || subCount % 100 >= 20) -> "$subCount подписчика"
                        else -> "$subCount подписчиков"
                    }
                    val groupSubText = when {
                        subCount % 10 == 1 && subCount % 100 != 11 -> "$subCount участник"
                        subCount % 10 in 2..4 && (subCount % 100 < 10 || subCount % 100 >= 20) -> "$subCount участника"
                        else -> "$subCount участников"
                    }

                    val statusText = if (chatId == "saved_messages") {
                        "сохранённые сообщения"
                    } else if (chat.isBot) {
                        botUsersText ?: "бот"
                    } else if (chat.isChannel) {
                        channelSubText
                    } else if (chat.isGroup) {
                        com.example.ui.group.formatGroupSubtitle(
                            member = currentChannelMember,
                            isPublic = channelCustomization.isPublic,
                            memberCount = subCount
                        )
                    } else {
                        if (isTyping) "печатает..." else presence?.label.orEmpty()
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                onClick = { navController.navigate("profile/${chat.id}") },
                                onClickLabel = "Открыть профиль $headerName"
                            )
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = "Чат $headerName, $statusText"
                            }
                            .padding(vertical = 4.dp)
                    ) {
                        // Avatar with shared element transition
                        var avatarModifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                        
                        if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                            with(sharedTransitionScope) {
                                avatarModifier = avatarModifier.sharedElement(
                                    state = rememberSharedContentState(key = "avatar_${chat.id}"),
                                    animatedVisibilityScope = animatedVisibilityScope
                                )
                            }
                        }
                        
                        if (chatId == "saved_messages") {
                            Box(
                                modifier = avatarModifier.background(Color(0xFFB37BFF)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bookmark,
                                    contentDescription = "Избранное",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else if (chatId.equals("botfather", ignoreCase = true)) {
                            BotFatherAvatar(
                                modifier = avatarModifier,
                                size = 40.dp
                            )
                        } else if (chat.isBot && currentCustomBot?.botPicUri.isNullOrBlank()) {
                            Box(
                                modifier = avatarModifier.background(
                                    Brush.linearGradient(listOf(Color(0xFF2AABEE), Color(0xFF1E6DE8)))
                                ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = chat.title.take(1).uppercase().ifBlank { "B" },
                                    color = Color.White,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                            }
                        } else {
                            val topBarAvatarUrl = currentCustomBot?.botPicUri?.takeIf { it.isNotBlank() }
                                ?: rememberChatAvatar(chat)
                            if (topBarAvatarUrl == null) ProfileInitials(headerName, avatarModifier)
                            else coil.compose.AsyncImage(
                                model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                                    .data(topBarAvatarUrl)
                                    .size(128)
                                    .crossfade(120)
                                    .build(),
                                contentDescription = null,
                                modifier = avatarModifier,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop
                            )
                        }
                        
                        Spacer(modifier = Modifier.width(8.dp))
                        
                        Column {
                            var titleModifier: Modifier = Modifier
                            if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                                with(sharedTransitionScope) {
                                    titleModifier = titleModifier.sharedElement(
                                        state = rememberSharedContentState(key = "title_${chat.id}"),
                                        animatedVisibilityScope = animatedVisibilityScope
                                    )
                                }
                            }
                            
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val topBarTitle = if (chat.isBot && !chatId.equals("botfather", ignoreCase = true) && currentCustomBot != null) {
                                    currentCustomBot.localizedName().takeIf { it.isNotBlank() } ?: chat.title
                                } else {
                                    headerName
                                }
                                Text(
                                    topBarTitle + (vipPeer["status"] as? String)?.let { " $it" }.orEmpty() +
                                        if (vipPeer["badge"] == true) " ✦" else "",
                                    color = (vipPeer["color"] as? Long)?.toInt()?.let { vipColors.getOrNull(it) }?.let { Color(it) } ?: Color.Unspecified,
                                    modifier = titleModifier,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    softWrap = false
                                )
                                if (chatId.equals("botfather", ignoreCase = true)) {
                                    Spacer(modifier = Modifier.width(5.dp))
                                    TelegramVerifiedBadge(size = 16.dp)
                                } else if (!channelCustomization.emojiStatus.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    AnimatedEmojiStatusBadge(
                                        emoji = channelCustomization.emojiStatus,
                                        glowColor = channelMessageScheme.accentColor,
                                        size = 20.dp,
                                        fontSize = 12.sp,
                                        onClick = {
                                            if (!chat.isChannel || isChannelOrGroupAdmin) {
                                                navController.navigate("channel_appearance/$chatId")
                                            } else {
                                                navController.navigate("profile/$chatId")
                                            }
                                        }
                                    )
                                }
                            }
                        
                            PresenceLabel(
                                text = statusText,
                                online = !isTyping && presence?.online == true,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isTyping) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = triggerSmoothBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Назад к списку чатов")
                    }
                },
                actions = {
                    if (vipPrefs != null && !chat.isBot && !chat.isChannel) {
                        IconButton({ vipChat.menu = true }) {
                            Text("✦", color = Color(0xFFAB78FF), fontSize = 25.sp, modifier = Modifier.semantics {
                                contentDescription = "Инструменты VIP"
                            })
                        }
                    }
                    if (!chat.isBot && !chat.isGroup && !chat.isChannel && chatId != "saved_messages") {
                        IconButton(onClick = { navController.navigate("call/${chat.id}?isVideo=false") }) {
                            Icon(Icons.Filled.Call, contentDescription = "Голосовой звонок")
                        }
                    }
                    
                    Box {
                        var expanded by remember { mutableStateOf(false) }
                        IconButton(onClick = { expanded = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Меню опций")
                        }
                        if (chat.isBot || chatId.equals("botfather", ignoreCase = true)) {
                            val resolvedBotUsername = if (chatId.equals("botfather", ignoreCase = true)) "@BotFather" else "@${chat.id}"
                            val resolvedBotAvatarUrl = currentCustomBot?.botPicUri?.takeIf { it.isNotBlank() }
                            BotChatDropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                botName = chat.title,
                                botUsername = resolvedBotUsername,
                                botAvatarUrl = resolvedBotAvatarUrl,
                                isMuted = chat.isMuted,
                                isSoundMuted = isSoundMuted,
                                currentAutoDeletePeriod = botAutoDeletePeriod,
                                onToggleMute = { muted ->
                                    viewModel.toggleMute(chatId, muted)
                                    android.widget.Toast.makeText(
                                        context,
                                        if (muted) "Уведомления выключены." else "Уведомления включены.",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onAutoDeleteSelected = { period ->
                                    botAutoDeletePeriod = period
                                    android.widget.Toast.makeText(
                                        context,
                                        if (period != null) "Автоудаление установлено: $period" else "Автоудаление выключено",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onOpenAutoDeleteCustomWheel = {
                                    showBotAutoDeleteDialog = true
                                },
                                onCreateShortcut = {
                                    createBotShortcut(context, chat.id, chat.title, resolvedBotUsername, resolvedBotAvatarUrl)
                                },
                                onShare = {
                                    shareBotLink(context, resolvedBotUsername, chat.title)
                                },
                                onPrivacyPolicy = {
                                    showBotPrivacyPolicyDialog = true
                                },
                                onSaveToGallery = {
                                    saveBotMediaToGallery(context, coroutineScope, resolvedBotAvatarUrl, chat.title)
                                },
                                onReport = {
                                    showBotReportDialog = true
                                },
                                onDeleteAndBlock = {
                                    showBotDeleteAndBlockDialog = true
                                },
                                onClearHistory = {
                                    showClearHistoryDialog = true
                                },
                                onSearch = {
                                    isSearchMode = true
                                }
                            )
                        } else {
                            com.example.ui.channel.ChannelChatDropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                isAdmin = isChannelOrGroupAdmin,
                                isChannel = chat.isChannel,
                                isGroup = chat.isGroup,
                                isMuted = chat.isMuted,
                                isSoundMuted = isSoundMuted,
                                channelTitle = chat.title,
                                onToggleMute = { muted ->
                                    viewModel.toggleMute(chatId, muted)
                                    android.widget.Toast.makeText(
                                        context,
                                        if (muted) "Уведомления выключены." else "Уведомления включены.",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onToggleSoundMute = {
                                    isSoundMuted = !isSoundMuted
                                    android.widget.Toast.makeText(
                                        context,
                                        if (isSoundMuted) "Уведомления будут беззвучными." else "Уведомления будут со звуком.",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onMuteForDuration = { duration ->
                                    if (duration == "custom") {
                                        showMuteDurationPicker = true
                                    } else {
                                        viewModel.toggleMute(chatId, true)
                                        android.widget.Toast.makeText(context, "Уведомления выключены на $duration.", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onOpenCustomNotificationSettings = {
                                    showCustomNotificationSettings = true
                                },
                                onSearch = {
                                    isSearchMode = true
                                },
                                onViewDiscussion = {
                                    navController.navigateSafe(
                                        com.example.ui.navigation.AppDestinations.channelDirectMessages(chat.id)
                                    )
                                },
                                onOpenBoosts = {
                                    navController.navigate("channel_boost/${chat.id}")
                                },
                                onClearHistory = {
                                    showClearHistoryDialog = true
                                },
                                onReport = {
                                    android.widget.Toast.makeText(context, "Жалоба отправлена модераторам", android.widget.Toast.LENGTH_SHORT).show()
                                },
                                onLeaveChannel = {
                                    showLeaveChannelDialog = true
                                },
                                onDeleteChannel = {
                                    viewModel.deleteChat(chatId)
                                    triggerSmoothBack()
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                        scrolledContainerColor = MaterialTheme.colorScheme.surface
                )
            )
            }
        },
        bottomBar = {
            AnimatedContent(
                targetState = isSelectionMode,
                transitionSpec = {
                    (slideInVertically(animationSpec = tween(280, easing = FastOutSlowInEasing)) { height -> height } + fadeIn(animationSpec = tween(280)))
                        .togetherWith(slideOutVertically(animationSpec = tween(200, easing = FastOutSlowInEasing)) { height -> height } + fadeOut(animationSpec = tween(200)))
                },
                label = "multimodal_bottom_bar_anim"
            ) { inSelection ->
                if (inSelection) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = 8.dp
                    ) {
                        val selMsgs = messages.filter { selectedMessageIds.contains(it.id) }
                        val singleMsg = if (selectedMessageIds.size == 1) selMsgs.firstOrNull() else null

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(bottom = 8.dp)
                        ) {
                            // Quick Emoji Reactions Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val emojis = listOf("👍", "❤️", "🔥", "😂", "👏", "😮", "🎉")
                                emojis.forEach { emoji ->
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                            .clickable {
                                                selectedMessageIds.forEach { msgId ->
                                                    messages.find { it.id == msgId }?.let { viewModel.reactTo(it, emoji) }
                                                }
                                                android.widget.Toast.makeText(context, "Реакция добавлена", android.widget.Toast.LENGTH_SHORT).show()
                                                selectedMessageIds = emptySet()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = emoji, fontSize = 18.sp)
                                    }
                                }
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                            )

                            // Main Selection Actions Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Left: Reply / Delete
                                if (selectedMessageIds.size == 1 && singleMsg != null) {
                                    TextButton(
                                        onClick = {
                                            startInChatReply(singleMsg)
                                            selectedMessageIds = emptySet()
                                        }
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Ответить")
                                    }
                                } else {
                                    TextButton(
                                        onClick = { showBatchDeleteDialog = true }
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Удалить (${selectedMessageIds.size})", color = MaterialTheme.colorScheme.error)
                                    }
                                }

                                // Right: Forward
                                if (!chat.isSecret && !isCopyingRestricted) {
                                    Button(
                                        onClick = {
                                            launchForwardPicker(selMsgs)
                                            selectedMessageIds = emptySet()
                                        },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (selectedMessageIds.size > 1) "Переслать (${selectedMessageIds.size})" else "Переслать")
                                    }
                                }
                            }
                        }
                    }
                } else if (chat.isBlocked) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Вы заблокировали этого пользователя.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    viewModel.unblockUser(chat.id)
                                    android.widget.Toast.makeText(context, "Пользователь разблокирован", android.widget.Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.testTag("chat_unblock_user_button")
                            ) {
                                Text("Разблокировать")
                            }
                        }
                    }
                } else if (chat.isChannel && !isChannelOrGroupAdmin) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                        tonalElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (currentChannelMember == null) {
                                Button(
                                    onClick = {
                                        viewModel.subscribeToChannel(chatId)
                                        android.widget.Toast.makeText(
                                            context,
                                            if (channelGreetingMessages.isNotEmpty()) {
                                                "Вы подписались на канал"
                                            } else {
                                                "Подписка оформлена"
                                            },
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics { testTag = "channel_subscribe_button" }
                                ) {
                                    Text(
                                        text = "Подписаться",
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                                    )
                                }
                            }

                            TextButton(
                                onClick = {
                                    viewModel.toggleMute(chatId, !chat.isMuted)
                                    android.widget.Toast.makeText(
                                        context,
                                        if (!chat.isMuted) "Уведомления выключены" else "Уведомления включены",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .then(androidx.compose.ui.Modifier.let { Modifier.semantics { testTag = "channel_subscriber_mute_button" } })
                            ) {
                                Icon(
                                    imageVector = if (chat.isMuted) Icons.Filled.Notifications else Icons.Filled.NotificationsOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (chat.isMuted) "Включить звук" else "Выключить звук",
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            if (linkedDiscussionGroup != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    com.example.ui.channel.LinkedGroupAvatar(
                                        groupId = linkedDiscussionGroup.id,
                                        groupTitle = linkedDiscussionGroup.title,
                                        avatarUrl = linkedDiscussionGroupCustom?.avatarUrl,
                                        avatarSize = 34.dp,
                                        testTag = "channel_subscriber_linked_group_avatar",
                                        onClick = {
                                            navController.navigate("chat/${linkedDiscussionGroup.id}")
                                        }
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            navController.navigate("chat/${linkedDiscussionGroup.id}")
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.semantics { testTag = "channel_subscriber_discuss_button" }
                                    ) {
                                        Text("Обсудить")
                                    }
                                }
                            }
                        }
                    }
                } else {
                val isBotAwaitingStart = (chat.isBot || chatId.equals("botfather", ignoreCase = true)) &&
                    historyReady && filteredMessages.isEmpty() && !isSearchMode
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding().imePadding()
                ) {
                    if (isBotAwaitingStart) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                onClick = {
                                    viewModel.sendMessage(
                                        chatId = chatId,
                                        senderId = activeAccount?.id ?: "",
                                        text = "/start",
                                        audioPath = null,
                                        expiresIn = expiresIn
                                    )
                                },
                                shape = RoundedCornerShape(50),
                                color = Color.Transparent,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .testTag("bot_empty_start_button")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 210.dp)
                                        .height(48.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color(0xFF6DA6FC),
                                                    Color(0xFF3E88F7)
                                                )
                                            )
                                        )
                                        .padding(horizontal = 32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Запустить бота",
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    } else {
                    val inlineSoundsQuery = remember(inputText) {
                        extractInlineSoundsQuery(inputText)
                    }

                    // Inline @sounds Floating Search & Preview Popup
                    AnimatedVisibility(
                        visible = inlineSoundsQuery != null && !isVoiceRecording
                    ) {
                        InlineSoundsPopup(
                            query = inlineSoundsQuery.orEmpty(),
                            onSelectSound = { sound ->
                                val replyAuthor = replyingToMessage?.let { rMsg ->
                                    replyAuthorOverride?.takeIf { it.isNotBlank() } ?: resolveMessageAuthorDisplayName(
                                        message = rMsg,
                                        chat = chat,
                                        allChats = chats,
                                        parentLinkedChannel = parentLinkedChannel,
                                        groupMembers = groupMembers,
                                        activeAccount = activeAccount
                                    )
                                }
                                val isFrag = replyingToMessage != null && (isFragmentQuote || (customQuoteText != null && customQuoteText != replyingToMessage?.text))
                                val payload = SoundAttachmentPayload(
                                    id = sound.id,
                                    title = sound.title,
                                    artist = sound.artist,
                                    durationSec = sound.durationSec,
                                    uri = sound.uri,
                                    isSoundEffect = sound.isSoundEffect,
                                    viaInlineSounds = true
                                )
                                viewModel.sendMessage(
                                    chatId = chatId,
                                    senderId = activeAccount?.id ?: "",
                                    text = "🎵 ${sound.title}",
                                    audioPath = sound.uri,
                                    expiresIn = expiresIn,
                                    documentData = payload.toDocumentJson(),
                                    replyToMessageId = replyingToMessage?.id,
                                    replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                                    sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                                    replyAuthorName = replyAuthor,
                                    replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                                    replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                                    replyIsFragmentQuote = isFrag
                                )
                                inputText = ""
                                clearActiveReply()
                            }
                        )
                    }

                    // Inline @botusername Query Popup for bots with Inline Mode enabled
                    val inlineBots = remember(botsRegistryVersion) {
                        com.example.ui.botapi.BotRegistry.getCustomBots()
                            .filterIsInstance<com.example.ui.botapi.CustomBot>()
                            .filter { it.isInlineEnabled }
                    }
                    val inlineBotState = remember(inputText, inlineBots) {
                        com.example.ui.bot.resolveInlineBotComposerState(inputText, inlineBots)
                    }
                    AnimatedVisibility(
                        visible = inlineSoundsQuery == null && inlineBotState != null && !isVoiceRecording
                    ) {
                        inlineBotState?.let { botState ->
                            com.example.ui.bot.InlineBotQueryPopup(
                                state = botState,
                                hasLocationPermission = inlineLocationGranted,
                                onRequestLocationPermission = {
                                    inlineLocationLauncher.launch(
                                        arrayOf(
                                            android.Manifest.permission.ACCESS_FINE_LOCATION,
                                            android.Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                },
                                onPickBotHandle = { handle ->
                                    inputText = "@$handle "
                                },
                                onSelectResult = { targetBot, card ->
                                    val replyAuthor = replyingToMessage?.let { rMsg ->
                                        replyAuthorOverride?.takeIf { it.isNotBlank() } ?: resolveMessageAuthorDisplayName(
                                            message = rMsg,
                                            chat = chat,
                                            allChats = chats,
                                            parentLinkedChannel = parentLinkedChannel,
                                            groupMembers = groupMembers,
                                            activeAccount = activeAccount
                                        )
                                    }
                                    val queryText = (botState as? com.example.ui.bot.InlineBotComposerState.BotQueryResults)?.query.orEmpty()
                                    viewModel.sendInlineBotResult(
                                        chatId = chatId,
                                        senderId = activeAccount?.id ?: "",
                                        bot = targetBot,
                                        resultTitle = card.title,
                                        resultBody = card.messageBody,
                                        query = queryText,
                                        isMiniApp = card.isMiniApp,
                                        replyToMessageId = replyingToMessage?.id,
                                        replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                                        replyAuthorName = replyAuthor,
                                        resultId = card.id
                                    )
                                    inputText = ""
                                    clearActiveReply()
                                }
                            )
                        }
                    }

                    // Inline Emoji-to-Sticker Hint Bar
                    AnimatedVisibility(
                        visible = inlineSoundsQuery == null && inlineBotState == null && suggestedStickers.isNotEmpty() && !isVoiceRecording
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF1A202C).copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(suggestedStickers, key = { it.second.id }) { (pack, sticker) ->
                                    StickerTileCell(
                                        sticker = sticker,
                                        onClick = {
                                            MediaExpressionManager.recordUsedSticker(pack.id, sticker)
                                            val stickerReplyAuthor = replyingToMessage?.let { rMsg ->
                                                replyAuthorOverride?.takeIf { it.isNotBlank() } ?: resolveMessageAuthorDisplayName(
                                                    message = rMsg,
                                                    chat = chat,
                                                    allChats = chats,
                                                    parentLinkedChannel = parentLinkedChannel,
                                                    groupMembers = groupMembers,
                                                    activeAccount = activeAccount
                                                )
                                            }
                                            val stickerIsFrag = replyingToMessage != null && (isFragmentQuote || (customQuoteText != null && customQuoteText != replyingToMessage?.text))
                                            viewModel.sendMessage(
                                                chatId = chatId,
                                                senderId = activeAccount?.id ?: "",
                                                text = sticker.emoji,
                                                audioPath = null,
                                                expiresIn = expiresIn,
                                                documentData = MediaExpressionManager.buildStickerDocumentData(pack.id, sticker),
                                                replyToMessageId = replyingToMessage?.id,
                                                replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                                                mediaPath = sticker.id,
                                                mediaType = "sticker",
                                                sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                                                replyAuthorName = stickerReplyAuthor,
                                                replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                                                replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                                                replyIsFragmentQuote = stickerIsFrag
                                            )
                                            inputText = ""
                                            clearActiveReply()
                                        },
                                        modifier = Modifier.size(52.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Inline "/" Bot Command Autocomplete Popup
                    val slashMenuCommands = remember(chatId, chat.isBot, chat.isGroup, isChannelOrGroupAdmin, botsRegistryVersion, inputText) {
                        val trimmed = inputText
                        val prefix = trimmed.removePrefix("/").lowercase()
                        if (!(chat.isBot || chat.isGroup || chat.isChannel) || !trimmed.startsWith("/") || trimmed.contains(" ")) {
                            emptyList()
                        } else if (chat.isGroup || chat.isChannel) {
                            com.example.ui.BotService.commandSuggestions(
                                members = groupMembers,
                                isChannel = chat.isChannel,
                                isAdmin = isChannelOrGroupAdmin
                            ).filter { command ->
                                prefix.isEmpty() || command.command.removePrefix("/").lowercase().startsWith(prefix)
                            }
                        } else {
                            val source = if (currentCustomBot != null) {
                                currentCustomBot.getEffectiveCommandsForChat(
                                    isGroup = chat.isGroup,
                                    isAdmin = isChannelOrGroupAdmin
                                ).map { com.example.ui.botapi.BotCommand(it.command, it.description) }
                            } else {
                                currentBotObj?.commands.orEmpty()
                            }
                            source.filter { cmd ->
                                prefix.isEmpty() || cmd.command.removePrefix("/").lowercase().startsWith(prefix)
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = inlineSoundsQuery == null && slashMenuCommands.isNotEmpty() && !isVoiceRecording
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .testTag("slash_commands_popup"),
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF1A202C).copy(alpha = 0.96f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                                slashMenuCommands.take(6).forEachIndexed { idx, cmd ->
                                    if (idx > 0) {
                                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.75.dp)
                                    }
                                    val formattedCmd = "/" + cmd.command.removePrefix("/")
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                inputText = ""
                                                viewModel.sendMessage(
                                                    chatId = chatId,
                                                    senderId = activeAccount?.id ?: "",
                                                    text = formattedCmd,
                                                    audioPath = null,
                                                    expiresIn = expiresIn
                                                )
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = formattedCmd,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                            fontSize = 14.sp
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = cmd.description,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = inlineBotResults.isNotEmpty() && inlineBotResultSource != null &&
                            inlineSoundsQuery == null && !isVoiceRecording
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
                                .testTag("inline_bot_results_popup"),
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF1A202C).copy(alpha = 0.97f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            Column(Modifier.fillMaxWidth().heightIn(max = 390.dp).verticalScroll(rememberScrollState())) {
                                inlineBotResults.forEachIndexed { index, (bot, result) ->
                                    if (index > 0) HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                                    val selectedGame = result.gameShortName?.let { shortName ->
                                        bot.games.firstOrNull { it.shortName.equals(shortName, ignoreCase = true) }
                                    }
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            val account = currentSenderAccount
                                            if (account == null) return@clickable
                                            if (selectedGame != null) {
                                                val payload = BotGameMessage.fromGame(bot.id, selectedGame)
                                                viewModel.sendMessage(
                                                    chatId = chatId,
                                                    senderId = account.id,
                                                    text = result.title,
                                                    documentData = payload.toJson(),
                                                    mediaType = BotGameMessage.MEDIA_TYPE,
                                                    onSaved = { sentMessage ->
                                                        coroutineScope.launch {
                                                            com.example.ui.BotService.reportInlineResultChosen(
                                                                bot = bot,
                                                                resultId = result.id,
                                                                query = inlineBotQuery,
                                                                senderId = account.id,
                                                                senderUsername = account.username,
                                                                senderName = account.displayName,
                                                                inlineMessageId = null
                                                            )
                                                        }
                                                    }
                                                )
                                            } else {
                                                val text = result.messageText.ifBlank { result.title }
                                                viewModel.sendMessage(
                                                    chatId = chatId,
                                                    senderId = account.id,
                                                    text = text,
                                                    onSaved = {
                                                        coroutineScope.launch {
                                                            com.example.ui.BotService.reportInlineResultChosen(
                                                                bot = bot,
                                                                resultId = result.id,
                                                                query = inlineBotQuery,
                                                                senderId = account.id,
                                                                senderUsername = account.username,
                                                                senderName = account.displayName
                                                            )
                                                        }
                                                    }
                                                )
                                            }
                                            inputText = ""
                                            inlineBotResults = emptyList()
                                        }.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (selectedGame?.coverMediaUri != null) {
                                            AsyncImage(
                                                model = selectedGame.coverMediaUri,
                                                contentDescription = null,
                                                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            Icon(
                                                Icons.Filled.SportsEsports,
                                                null,
                                                Modifier.size(42.dp).padding(8.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                            Text(result.title, color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                                            result.description?.takeIf { it.isNotBlank() }?.let {
                                                Text(it, color = Color.LightGray, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                                            }
                                        }
                                        Text(if (selectedGame == null) "Send" else "Play", color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }

                    com.example.ui.audio.AudioSpeedToastPill(
                        speed = audioPlayerState.speed,
                        message = audioPlayerState.speedToastText,
                        onDismiss = audioPlayer::dismissSpeedToast
                    )

                    // Unified Telegram Single-Capsule Composer (Reply/Quote/Forward strip + Input row + Send/Mic inside ONE capsule)
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        val isCompactWidth = maxWidth < 385.dp
                        val pillIconSize = if (isCompactWidth) 34.dp else 38.dp
                        val avatarSize = if (isCompactWidth) 28.dp else 32.dp
                        val actionCircleSize = if (isCompactWidth) 40.dp else 44.dp

                        var attachmentMenuExpanded by remember { mutableStateOf(false) }

                        val activeReplyAuthorName = replyingToMessage?.let { rMsg ->
                            replyAuthorOverride?.takeIf { it.isNotBlank() } ?: resolveMessageAuthorDisplayName(
                                message = rMsg,
                                chat = chat,
                                allChats = chats,
                                parentLinkedChannel = parentLinkedChannel,
                                groupMembers = groupMembers,
                                activeAccount = activeAccount
                            )
                        }
                        val activeReplyIsFragment = replyingToMessage != null &&
                            (isFragmentQuote || (customQuoteText != null && customQuoteText != replyingToMessage?.text))

                        val isBotFatherChat = chatId.equals("botfather", ignoreCase = true)
                        val miniAppMenuButton = remember(currentCustomBot, botsRegistryVersion) {
                            currentCustomBot?.miniAppMenuButtonForChat()
                        }
                        val leftMiniAppUrl = miniAppMenuButton?.url
                        val showLeftMiniAppButton = !isVoiceRecording && (isBotFatherChat || leftMiniAppUrl != null)

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                                .testTag("unified_composer_capsule"),
                            shape = RoundedCornerShape(26.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shadowElevation = 3.dp
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                AnimatedVisibility(
                                    visible = (currentForwardDraft != null || replyingToMessage != null) && !isVoiceRecording,
                                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        if (currentForwardDraft != null) {
                                            val firstForwardMsg = currentForwardDraft.messages.firstOrNull()?.first
                                            val forwardMediaMeta = remember(firstForwardMsg) {
                                                firstForwardMsg?.let { extractReplyMediaMeta(it) }
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { showForwardDraftOptions = true }
                                                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                                                    .testTag("capsule_forward_strip"),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.Forward,
                                                    contentDescription = "Переслать",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(21.dp)
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                if (!forwardMediaMeta?.thumbUrl.isNullOrBlank()) {
                                                    coil.compose.AsyncImage(
                                                        model = coil.request.ImageRequest.Builder(context)
                                                            .data(forwardMediaMeta?.thumbUrl)
                                                            .crossfade(true)
                                                            .build(),
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    val forwardHeading = remember(currentForwardDraft.messages) {
                                                        com.example.ui.audio.formatForwardHeadingForMessages(
                                                            currentForwardDraft.messages.map { it.first }
                                                        )
                                                    }
                                                    val isAudioOnlyForward = remember(currentForwardDraft.messages) {
                                                        currentForwardDraft.messages.isNotEmpty() &&
                                                            currentForwardDraft.messages.all {
                                                                com.example.ui.audio.ChatAudioItem.isAudioOrVoiceMessage(it.first)
                                                            }
                                                    }
                                                    Text(
                                                        text = forwardHeading,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val previewContent = when {
                                                        forwardMediaMeta != null -> forwardMediaMeta.summaryLabel
                                                        firstForwardMsg?.text?.isNotBlank() == true -> firstForwardMsg.text
                                                        else -> "Медиа"
                                                    }
                                                    val senderDisplayName = if (currentForwardDraft.hideSender) {
                                                        "Без имени автора"
                                                    } else {
                                                        currentForwardDraft.originalSenderName
                                                    }
                                                    Text(
                                                        text = if (isAudioOnlyForward) "От $senderDisplayName" else "$senderDisplayName: $previewContent",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { viewModel.clearForwardDraft(chatId) },
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .testTag("capsule_forward_close_button")
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Close,
                                                        contentDescription = "Убрать пересылку",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }

                                        if (currentForwardDraft != null && replyingToMessage != null) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                                                thickness = 0.7.dp
                                            )
                                        }

                                        if (replyingToMessage != null) {
                                            val replyMsg = replyingToMessage!!
                                            val replyMediaMeta = remember(replyMsg) { extractReplyMediaMeta(replyMsg) }
                                            val resolvedAuthor = activeReplyAuthorName ?: "Пользователь"
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { showReplyOptions = true }
                                                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                                                    .testTag("capsule_reply_strip"),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TelegramReplyTypeIcon(
                                                    isFragmentQuote = activeReplyIsFragment,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                if (!activeReplyIsFragment && replyMediaMeta?.isCircular == true) {
                                                    val noteThumbBitmap = remember(replyMsg.id, replyMediaMeta.thumbBase64) {
                                                        com.example.media.ChatVideoTransferManager.decodeThumbnailBitmap(
                                                            "reply_${replyMsg.id}",
                                                            replyMediaMeta.thumbBase64
                                                        )
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(0xFF23293A))
                                                            .testTag("reply_banner_video_note_thumb"),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (noteThumbBitmap != null) {
                                                            Image(
                                                                bitmap = noteThumbBitmap.asImageBitmap(),
                                                                contentDescription = replyMediaMeta.summaryLabel,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        } else {
                                                            Icon(
                                                                imageVector = Icons.Filled.Videocam,
                                                                contentDescription = replyMediaMeta.summaryLabel,
                                                                tint = Color.White.copy(alpha = 0.85f),
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                } else if (!activeReplyIsFragment && !replyMediaMeta?.thumbUrl.isNullOrBlank()) {
                                                    coil.compose.AsyncImage(
                                                        model = coil.request.ImageRequest.Builder(context)
                                                            .data(replyMediaMeta?.thumbUrl)
                                                            .crossfade(true)
                                                            .build(),
                                                        contentDescription = replyMediaMeta?.summaryLabel,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    val bannerTitle = if (activeReplyIsFragment) {
                                                        "Ответ на цитату $resolvedAuthor"
                                                    } else {
                                                        "В ответ $resolvedAuthor"
                                                    }
                                                    Text(
                                                        text = bannerTitle,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.testTag("reply_banner_author")
                                                    )
                                                    val bannerSnippet = customQuoteText
                                                        ?: replyMediaMeta?.summaryLabel
                                                        ?: replyMsg.text
                                                    Text(
                                                        text = bannerSnippet,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { clearActiveReply() },
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .testTag("reply_banner_close_button")
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Close,
                                                        contentDescription = "Убрать ответ",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }

                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                                            thickness = 0.7.dp
                                        )
                                    }
                                }

                                // Bottom Composer Row inside the SAME Capsule (adaptive to focus, IME & typing)
                                val isComposerCompact = isComposerFocused || isImeOpen || inputText.isNotEmpty() || showMediaPanel
                                val showExpandedBotLabel = !isComposerCompact
                                val isTypingText = inputText.isNotEmpty()
                                val leftButtonHorizPad by animateDpAsState(
                                    targetValue = if (showExpandedBotLabel) (if (isCompactWidth) 12.dp else 14.dp) else 0.dp,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    label = "leftMiniAppBtnHorizPad"
                                )
                                val botMenuHorizPad by animateDpAsState(
                                    targetValue = if (showExpandedBotLabel) 10.dp else 8.dp,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    label = "botMenuBtnHorizPad"
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .padding(
                                            start = if (showLeftMiniAppButton) 4.dp else if (isCompactWidth) 6.dp else 8.dp,
                                            end = if (isCompactWidth) 5.dp else 6.dp,
                                            top = 4.dp,
                                            bottom = 4.dp
                                        ),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    if ((chat.isChannel || chat.isGroup) && availableSendAsIdentities.isNotEmpty() && activeSendAsIdentity != null) {
                                        Box(
                                            modifier = Modifier
                                                .height(actionCircleSize)
                                                .padding(end = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            com.example.ui.group.SendAsAvatarButton(
                                                identity = activeSendAsIdentity,
                                                avatarSize = avatarSize,
                                                testTag = if (chat.isChannel) "channel_send_as_avatar_button" else "group_send_as_avatar_button",
                                                onClick = { showSendAsMenu = true }
                                            )
                                            SendAsIdentityMenu(
                                                expanded = showSendAsMenu,
                                                identities = availableSendAsIdentities,
                                                selectedIdentity = activeSendAsIdentity,
                                                onSelect = { identity ->
                                                    selectedSendAsIdentity = identity
                                                    showSendAsMenu = false
                                                },
                                                onDismiss = { showSendAsMenu = false }
                                            )
                                        }
                                    }

                                    if (isVoiceRecording) {
                                        com.example.ui.components.TelegramRecordingBar(
                                            mode = inputMode,
                                            recordingSeconds = recordingSeconds,
                                            onCancel = { cancelVoiceRecording() },
                                            locked = isVoiceLocked,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = actionCircleSize)
                                        )
                                    } else {
                                        if (showLeftMiniAppButton) {
                                            Surface(
                                                onClick = {
                                                    focusManager.clearFocus()
                                                    keyboardController?.hide()
                                                    if (isBotFatherChat) {
                                                        isBotFatherMiniAppMinimized = false
                                                        showBotFatherMiniApp = true
                                                    } else if (leftMiniAppUrl != null) {
                                                        viewModel.openMiniApp(chat.id, leftMiniAppUrl, sourceChatId = chat.id)
                                                    }
                                                },
                                                shape = RoundedCornerShape(actionCircleSize / 2),
                                        color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .defaultMinSize(minWidth = actionCircleSize)
                                                    .height(actionCircleSize)
                                                    .testTag("bot_left_miniapp_open_button")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = leftButtonHorizPad),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.Center
                                                ) {
                                                    com.example.ui.bot.MiniAppSquareOutlineIcon(
                                                        tint = Color.White,
                                                        size = if (isCompactWidth) 17.dp else 18.dp
                                                    )
                                                    AnimatedVisibility(
                                                        visible = showExpandedBotLabel,
                                                        enter = expandHorizontally(
                                                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                                            expandFrom = Alignment.Start
                                                        ) + fadeIn(animationSpec = tween(180)),
                                                        exit = shrinkHorizontally(
                                                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                                            shrinkTowards = Alignment.Start
                                                        ) + fadeOut(animationSpec = tween(130))
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Spacer(modifier = Modifier.width(5.dp))
                                                            Text(
                                                                text = if (isBotFatherChat) {
                                                                    "Open"
                                                                } else {
                                                                    miniAppMenuButton?.title ?: "Open"
                                                                },
                                                                color = Color.White,
                                                                fontSize = if (isCompactWidth) 13.5.sp else 14.sp,
                                                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(2.dp))
                                        }

                                        // Keyboard / Media Panel Toggle
                                        IconButton(
                                            onClick = {
                                                if (showMediaPanel) {
                                                    showMediaPanel = false
                                                    composerFocusRequester.requestFocus()
                                                    keyboardController?.show()
                                                } else {
                                                    focusManager.clearFocus()
                                                    keyboardController?.hide()
                                                    mediaPanelInitialTab = MediaPanelTab.EMOJI
                                                    showMediaPanel = true
                                                }
                                            },
                                            modifier = Modifier
                                                .size(width = pillIconSize, height = actionCircleSize)
                                                .testTag("toggle_media_panel_button")
                                        ) {
                                            Icon(
                                                imageVector = if (showMediaPanel) Icons.Outlined.Keyboard else Icons.Outlined.SentimentSatisfied,
                                                contentDescription = if (showMediaPanel) "Показать клавиатуру" else "Эмодзи, GIF и стикеры",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }

                                        val placeholderLabel = when {
                                            chat.isChannel && isSilentBroadcast -> "Тихая публикация..."
                                            chat.isChannel && activeSendAsIdentity != null && activeSendAsIdentity.id != chatId ->
                                                "От имени ${activeSendAsIdentity.title}..."
                                            chat.isChannel -> "Публикация"
                                            chat.isGroup && activeSendAsIdentity?.type == "GROUP" -> "От имени группы..."
                                            chat.isGroup && activeSendAsIdentity?.type == "CHANNEL" -> "От имени ${activeSendAsIdentity.title}..."
                                            else -> "Сообщение"
                                        }

                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = actionCircleSize)
                                                .padding(horizontal = if (isCompactWidth) 4.dp else 6.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (inputText.isEmpty()) {
                                                Text(
                                                    text = placeholderLabel,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                                    fontSize = if (isCompactWidth) 15.sp else 16.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            val inlineHintBot = (inlineBotState as? com.example.ui.bot.InlineBotComposerState.BotQueryResults)
                                                ?.takeIf { it.query.isEmpty() && inputText.endsWith(" ") }
                                                ?.bot
                                            val activeInlinePlaceholder = inlineHintBot?.inlinePlaceholder?.takeIf { it.isNotBlank() }
                                            val inlinePlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                            val inlinePlaceholderTransform = remember(activeInlinePlaceholder, inlinePlaceholderColor) {
                                                if (activeInlinePlaceholder == null) {
                                                    androidx.compose.ui.text.input.VisualTransformation.None
                                                } else {
                                                    androidx.compose.ui.text.input.VisualTransformation { original ->
                                                        val transformed = androidx.compose.ui.text.buildAnnotatedString {
                                                            append(original)
                                                            pushStyle(androidx.compose.ui.text.SpanStyle(color = inlinePlaceholderColor))
                                                            append(activeInlinePlaceholder)
                                                            pop()
                                                        }
                                                        val len = original.length
                                                        androidx.compose.ui.text.input.TransformedText(
                                                            transformed,
                                                            object : androidx.compose.ui.text.input.OffsetMapping {
                                                                override fun originalToTransformed(offset: Int): Int = offset.coerceIn(0, len)
                                                                override fun transformedToOriginal(offset: Int): Int = offset.coerceIn(0, len)
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                            BasicTextField(
                                                value = inputText,
                                                onValueChange = onComposerEdit,
                                                textStyle = TextStyle(
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    fontSize = if (isCompactWidth) 15.sp else 16.sp
                                                ),
                                                visualTransformation = inlinePlaceholderTransform,
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                maxLines = 6,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusRequester(composerFocusRequester)
                                                    .onFocusChanged { focusState ->
                                                        isComposerFocused = focusState.isFocused
                                                        if (focusState.isFocused && showMediaPanel) {
                                                            showMediaPanel = false
                                                        }
                                                    }
                                                    .semantics {
                                                        contentDescription = "Поле ввода сообщения"
                                                    }
                                                    .testTag("chat_message_input")
                                            )
                                        }

                                        if (chat.isChannel) {
                                            IconButton(
                                                onClick = {
                                                    isSilentBroadcast = !isSilentBroadcast
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        if (isSilentBroadcast) "Тихая публикация включена" else "Уведомления о публикации включены",
                                                        android.widget.Toast.LENGTH_SHORT
                                                    ).show()
                                                },
                                                modifier = Modifier.size(width = pillIconSize, height = actionCircleSize)
                                            ) {
                                                Icon(
                                                    imageVector = if (isSilentBroadcast) Icons.Outlined.NotificationsOff else Icons.Outlined.Notifications,
                                                    contentDescription = "Тихая публикация",
                                                    tint = if (isSilentBroadcast) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        } else {
                                            AnimatedVisibility(
                                                visible = showGiftIconInComposer && !chat.isGroup && !chat.isBot && chatId != "saved_messages" && !isTypingText,
                                                enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(tween(150)),
                                                exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut(tween(120))
                                            ) {
                                                IconButton(
                                                    onClick = {
                                                        focusManager.clearFocus()
                                                        keyboardController?.hide()
                                                        navController.navigateSafe(AppDestinations.giftsMarketplace(chat.id, chat.title))
                                                    },
                                                    modifier = Modifier
                                                        .size(width = pillIconSize, height = actionCircleSize)
                                                        .testTag("composer_gift_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.CardGiftcard,
                                                        contentDescription = "Отправить подарок",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        }

                                        AnimatedVisibility(
                                            visible = inlineSoundsQuery != null,
                                            enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(tween(150)),
                                            exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut(tween(120))
                                        ) {
                                            IconButton(
                                                onClick = { inputText = "" },
                                                modifier = Modifier
                                                    .size(width = pillIconSize, height = actionCircleSize)
                                                    .testTag("inline_sounds_clear_button")
                                            ) {
                                                Icon(
                                                    Icons.Filled.Close,
                                                    contentDescription = "Закрыть поиск звуков",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = {
                                                focusManager.clearFocus()
                                                keyboardController?.hide()
                                                attachmentSheetInitialTab = AttachmentTab.GALLERY
                                                showTelegramAttachmentSheet = true
                                            },
                                            modifier = Modifier
                                                .size(width = pillIconSize, height = actionCircleSize)
                                                .testTag("composer_attach_button")
                                        ) {
                                            Icon(
                                                Icons.Filled.AttachFile,
                                                contentDescription = "Прикрепить вложение",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }

                                        if (chat.isBot && !chatId.equals("botfather", ignoreCase = true) && leftMiniAppUrl == null) {
                                            var showBotMenu by remember { mutableStateOf(false) }
                                            Box(
                                                modifier = Modifier.height(actionCircleSize),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Surface(
                                                    onClick = { showBotMenu = true },
                                                    shape = RoundedCornerShape(18.dp),
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                                    modifier = Modifier
                                                        .height(34.dp)
                                                        .padding(end = 2.dp)
                                                        .testTag("bot_menu_pill_button")
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = botMenuHorizPad),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Menu,
                                                            contentDescription = "Меню бота",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        AnimatedVisibility(
                                                            visible = showExpandedBotLabel,
                                                            enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(tween(150)),
                                                            exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(tween(120))
                                                        ) {
                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                Spacer(Modifier.width(4.dp))
                                                                Text(
                                                                    text = "Меню",
                                                                    color = MaterialTheme.colorScheme.primary,
                                                                    fontSize = 12.sp,
                                                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                                                    maxLines = 1
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                if (showBotMenu) {
                                                    val menuCommands = remember(chatId, chat.isGroup, isChannelOrGroupAdmin, botsRegistryVersion) {
                                                        val configured = currentCustomBot?.getEffectiveCommandsForChat(
                                                            isGroup = chat.isGroup,
                                                            isAdmin = isChannelOrGroupAdmin
                                                        )?.map { com.example.ui.botapi.BotCommand(it.command, it.description) }
                                                        when {
                                                            !configured.isNullOrEmpty() -> configured
                                                            !currentBotObj?.commands.isNullOrEmpty() -> currentBotObj!!.commands
                                                            else -> listOf(
                                                                com.example.ui.botapi.BotCommand("/start", "Start bot"),
                                                                com.example.ui.botapi.BotCommand("/help", "Help")
                                                            )
                                                        }.distinctBy {
                                                            "/" + it.command.removePrefix("/").lowercase()
                                                        }
                                                    }
                                                    DropdownMenu(
                                                        expanded = showBotMenu,
                                                        onDismissRequest = { showBotMenu = false }
                                                    ) {
                                                        menuCommands.forEach { cmd ->
                                                            val formattedCmd = "/" + cmd.command.removePrefix("/")
                                                            DropdownMenuItem(
                                                                text = {
                                                                    Column {
                                                                        Text(
                                                                            text = formattedCmd,
                                                                            color = MaterialTheme.colorScheme.primary,
                                                                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                                                            fontSize = 14.sp
                                                                        )
                                                                        Text(
                                                                            text = cmd.description,
                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                            fontSize = 12.sp,
                                                                            maxLines = 1,
                                                                            overflow = TextOverflow.Ellipsis
                                                                        )
                                                                    }
                                                                },
                                                                onClick = {
                                                                    showBotMenu = false
                                                                    viewModel.sendMessage(chatId, activeAccount?.id ?: "", formattedCmd, null, expiresIn)
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(4.dp))

                                    // Circular Send / Voice-Video Button INSIDE the unified capsule
                                    AnimatedContent(
                                        targetState = inputText.isNotBlank() || currentForwardDraft != null,
                                        transitionSpec = {
                                            (scaleIn(initialScale = 0.78f, animationSpec = tween(160)) + fadeIn(tween(150)))
                                                .togetherWith(scaleOut(targetScale = 0.78f, animationSpec = tween(120)) + fadeOut(tween(110)))
                                        },
                                        label = "composer_primary_action_anim"
                                    ) { showSendAction ->
                                        if (showSendAction) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .size(actionCircleSize)
                                                    .clip(CircleShape)
                                                    .combinedClickable(
                                                        onClick = {
                                                            if (currentForwardDraft != null) {
                                                                com.example.analytics.AnalyticsTracker.logChatAction(
                                                                    action = "forward_messages",
                                                                    chatId = chatId,
                                                                    metadata = mapOf("count" to currentForwardDraft.messages.size)
                                                                )
                                                                viewModel.forwardMessages(
                                                                    targetChatId = chatId,
                                                                    senderId = activeAccount?.id ?: "",
                                                                    messagesToForward = currentForwardDraft.messages,
                                                                    hideSender = currentForwardDraft.hideSender
                                                                )
                                                                viewModel.clearForwardDraft(chatId)
                                                            }
                                                            if (inputText.isNotBlank()) {
                                                                com.example.analytics.AnalyticsTracker.logChatAction(
                                                                    action = "send_message",
                                                                    chatId = chatId,
                                                                    metadata = mapOf(
                                                                        "length" to inputText.length,
                                                                        "has_reply" to (replyingToMessage != null),
                                                                        "is_custom_quote" to (customQuoteText != null)
                                                                    )
                                                                )
                                                                viewModel.sendMessage(
                                                                    chatId = chatId,
                                                                    senderId = activeAccount?.id ?: "",
                                                                    text = inputText,
                                                                    audioPath = null,
                                                                    expiresIn = expiresIn,
                                                                    documentData = null,
                                                                    replyToMessageId = replyingToMessage?.id,
                                                                    replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                                                                    sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                                                                    replyAuthorName = activeReplyAuthorName,
                                                                    replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                                                                    replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                                                                    replyIsFragmentQuote = activeReplyIsFragment
                                                                )
                                                                inputText = ""
                                                                clearActiveReply()
                                                            }
                                                        },
                                                        onClickLabel = "Отправить сообщение",
                                                        onLongClick = {
                                                            com.example.analytics.AnalyticsTracker.logButtonClick(
                                                                buttonName = "schedule_message",
                                                                module = "chat",
                                                                metadata = mapOf("chat_id" to chatId)
                                                            )
                                                            showScheduleDialog = true
                                                        },
                                                        onLongClickLabel = "Запланировать отправку сообщения"
                                                    )
                                                    .semantics {
                                                        role = Role.Button
                                                        contentDescription = "Отправить сообщение. Долгое нажатие для отложенной отправки"
                                                    }
                                                    .testTag("chat_send_button")
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.AutoMirrored.Filled.Send,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimary,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                }
                                            }
                                        } else {
                                            if (isVoiceLocked) {
                                                FilledIconButton(
                                                    onClick = { sendVoiceRecording() },
                                                    modifier = Modifier.size(actionCircleSize).testTag("voice_note_send")
                                                ) {
                                                    Icon(Icons.AutoMirrored.Filled.Send, "Отправить голосовое сообщение")
                                                }
                                            } else {
                                                com.example.ui.components.TelegramRecordActionButton(
                                                    mode = inputMode,
                                                    isRecording = isVoiceRecording,
                                                    modifier = Modifier.size(actionCircleSize).testTag("chat_record_button"),
                                                    onToggleMode = {
                                                        inputMode = if (inputMode == com.example.ui.components.ChatInputMode.VOICE) {
                                                            com.example.ui.components.ChatInputMode.VIDEO
                                                        } else {
                                                            com.example.ui.components.ChatInputMode.VOICE
                                                        }
                                                        com.example.analytics.AnalyticsTracker.logButtonClick(
                                                            buttonName = "switch_record_mode_${inputMode.name.lowercase()}",
                                                            module = "chat",
                                                            metadata = mapOf("chat_id" to chatId)
                                                        )
                                                    },
                                                    onStartRecording = { mode -> startMediaRecording(mode, locked = false) },
                                                    onStartHandsFree = { mode -> startMediaRecording(mode, locked = true) },
                                                    onStopAndSend = { mode ->
                                                        if (mode == com.example.ui.components.ChatInputMode.VIDEO) {
                                                            if (!roundCamera.locked) roundCamera.finish()
                                                        } else if (!isVoiceLocked) {
                                                            sendVoiceRecording()
                                                        }
                                                    },
                                                    onCancelRecording = {
                                                        if (inputMode == com.example.ui.components.ChatInputMode.VIDEO) {
                                                            roundCamera.cancel()
                                                        } else {
                                                            cancelVoiceRecording()
                                                        }
                                                    },
                                                    onLockRecording = {
                                                        if (inputMode == com.example.ui.components.ChatInputMode.VIDEO) {
                                                            roundCamera.lock()
                                                        } else if (isVoiceRecording) {
                                                            isVoiceLocked = true
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Inline Telegram Emoji | GIF | Stickers Panel
                    AnimatedVisibility(
                        visible = showMediaPanel && !isVoiceRecording,
                        enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(140))
                    ) {
                        TelegramMediaPanel(
                            initialTab = mediaPanelInitialTab,
                            onEmojiSelected = { emojiItem ->
                                inputText += emojiItem.emoji
                            },
                            onBackspaceClick = {
                                if (inputText.isNotEmpty()) {
                                    val cp = Character.codePointBefore(inputText, inputText.length)
                                    inputText = inputText.dropLast(Character.charCount(cp))
                                }
                            },
                            onGifSelected = { gif ->
                                val gifReplyAuthor = replyingToMessage?.let { rMsg ->
                                    replyAuthorOverride?.takeIf { it.isNotBlank() } ?: resolveMessageAuthorDisplayName(
                                        message = rMsg,
                                        chat = chat,
                                        allChats = chats,
                                        parentLinkedChannel = parentLinkedChannel,
                                        groupMembers = groupMembers,
                                        activeAccount = activeAccount
                                    )
                                }
                                val gifIsFrag = replyingToMessage != null && (isFragmentQuote || (customQuoteText != null && customQuoteText != replyingToMessage?.text))
                                viewModel.sendMessage(
                                    chatId = chatId,
                                    senderId = activeAccount?.id ?: "",
                                    text = "🎞️ ${gif.title}",
                                    audioPath = null,
                                    expiresIn = expiresIn,
                                    documentData = GifSearchRepository.buildGifDocumentData(gif),
                                    replyToMessageId = replyingToMessage?.id,
                                    replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                                    mediaPath = gif.gifUrl,
                                    mediaType = "gif",
                                    sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                                    replyAuthorName = gifReplyAuthor,
                                    replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                                    replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                                    replyIsFragmentQuote = gifIsFrag
                                )
                                clearActiveReply()
                            },
                            onStickerSelected = { pack, sticker ->
                                val stickerReplyAuthor = replyingToMessage?.let { rMsg ->
                                    replyAuthorOverride?.takeIf { it.isNotBlank() } ?: resolveMessageAuthorDisplayName(
                                        message = rMsg,
                                        chat = chat,
                                        allChats = chats,
                                        parentLinkedChannel = parentLinkedChannel,
                                        groupMembers = groupMembers,
                                        activeAccount = activeAccount
                                    )
                                }
                                val stickerIsFrag = replyingToMessage != null && (isFragmentQuote || (customQuoteText != null && customQuoteText != replyingToMessage?.text))
                                viewModel.sendMessage(
                                    chatId = chatId,
                                    senderId = activeAccount?.id ?: "",
                                    text = sticker.emoji,
                                    audioPath = null,
                                    expiresIn = expiresIn,
                                    documentData = MediaExpressionManager.buildStickerDocumentData(pack.id, sticker),
                                    replyToMessageId = replyingToMessage?.id,
                                    replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                                    mediaPath = sticker.id,
                                    mediaType = "sticker",
                                    sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                                    replyAuthorName = stickerReplyAuthor,
                                    replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                                    replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                                    replyIsFragmentQuote = stickerIsFrag
                                )
                                clearActiveReply()
                            },
                            onOpenSettings = {
                                showMediaPanel = false
                                navController.navigate(com.example.ui.navigation.AppDestinations.SETTINGS_STICKERS_EMOJI)
                            },
                            onDismiss = { showMediaPanel = false }
                        )
                    }
                    }

                    AnimatedVisibility(
                        visible = showBotFatherMiniApp && isBotFatherMiniAppMinimized,
                        enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(140))
                    ) {
                        com.example.ui.bot.BotFatherMiniAppDockBar(
                            title = "BotFather",
                            subtitle = minimizedBotFatherSubBot?.let { "${it.name} (@${it.id})" },
                            includeNavigationBarsPadding = showMediaPanel || isBotAwaitingStart,
                            onExpand = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                isBotFatherMiniAppMinimized = false
                            },
                            onClose = {
                                showBotFatherMiniApp = false
                                isBotFatherMiniAppMinimized = false
                                minimizedBotFatherSubBot = null
                            }
                        )
                    }

                    AnimatedVisibility(
                        visible = activeMiniAppSession?.isMinimized == true && !(showBotFatherMiniApp && isBotFatherMiniAppMinimized),
                        enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(140))
                    ) {
                        activeMiniAppSession?.let { miniApp ->
                            com.example.ui.bot.BotFatherMiniAppDockBar(
                                title = miniApp.title ?: "Mini App",
                                subtitle = miniApp.subtitle,
                                includeNavigationBarsPadding = showMediaPanel || isBotAwaitingStart,
                                onExpand = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    viewModel.expandMiniApp()
                                },
                                onClose = {
                                    viewModel.closeMiniApp()
                                }
                            )
                        }
                    }
                }
            }
        }
}
    ) { padding ->
        
        if (showReplyOptions && replyingToMessage != null) {
            val rMsg = replyingToMessage!!
            val resolvedAuthor = replyAuthorOverride?.takeIf { it.isNotBlank() }
                ?: resolveMessageAuthorDisplayName(
                    message = rMsg,
                    chat = chat,
                    allChats = chats,
                    parentLinkedChannel = parentLinkedChannel,
                    groupMembers = groupMembers,
                    activeAccount = activeAccount
                )
            TelegramReplyCustomizationOverlay(
                message = rMsg,
                authorName = resolvedAuthor,
                initialCustomQuote = customQuoteText,
                channelCustomization = channelCustomization,
                onDismiss = { showReplyOptions = false },
                onApply = { selectedQuote, fragmentFlag ->
                    customQuoteText = selectedQuote
                    isFragmentQuote = fragmentFlag
                    showReplyOptions = false
                },
                onReplyInAnotherChat = { selectedQuote, fragmentFlag ->
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    showReplyOptions = false
                    val mediaMeta = extractReplyMediaMeta(rMsg)
                    val draftSourceChatId = replySourceChatId ?: chatId
                    val draftSourceChatTitle = replySourceChatTitle ?: chat.title
                    val authorIdForPicker = rMsg.senderIdentityId?.takeIf { it.isNotBlank() } ?: rMsg.senderId
                    val botObj = com.example.ui.botapi.BotRegistry.getBot(authorIdForPicker)
                        ?: com.example.ui.botapi.BotRegistry.getCustomBots().find { it.id == authorIdForPicker }
                    val customBot = botObj as? com.example.ui.botapi.CustomBot
                    val authorAvatar = rMsg.senderAvatarUrl?.takeIf { it.isNotBlank() }
                        ?: customBot?.botPicUri?.takeIf { it.isNotBlank() }
                            ?: ""

                    val draft = ReplyDraft(
                        targetChatId = "",
                        message = rMsg,
                        customQuoteText = selectedQuote,
                        isFragmentQuote = fragmentFlag,
                        authorName = resolvedAuthor,
                        authorId = authorIdForPicker,
                        authorAvatarUrl = authorAvatar,
                        sourceChatId = draftSourceChatId,
                        sourceChatTitle = draftSourceChatTitle,
                        mediaThumbUrl = mediaMeta?.thumbUrl,
                        mediaLabel = mediaMeta?.summaryLabel
                    )
                    viewModel.openTargetChatPicker(
                        TargetChatPickerSession(
                            mode = "reply",
                            sourceChatId = draftSourceChatId,
                            sourceChatTitle = draftSourceChatTitle,
                            replyDraft = draft
                        )
                    )
                    clearActiveReply()
                    navController.navigateSafe(AppDestinations.chatTargetPicker("reply"))
                },
                onRemoveReply = {
                    clearActiveReply()
                    showReplyOptions = false
                }
            )
        }
        
        if (showForwardDraftOptions && currentForwardDraft != null) {
            var tempHideSender by remember(currentForwardDraft.hideSender) { mutableStateOf(currentForwardDraft.hideSender) }
            ModalBottomSheet(
                onDismissRequest = { 
                    viewModel.updateForwardDraftHideSender(chatId, tempHideSender)
                    showForwardDraftOptions = false 
                },
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 32.dp)
                ) {
                    val count = currentForwardDraft.messages.size
                    val headingText = if (count == 1) "Переслать 1 сообщение" else "Переслать $count сообщений"
                    val senderNameForSubtitle = currentForwardDraft.originalSenderName.ifBlank { "Получатель" }
                    Text(
                        headingText,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    Text(
                        text = if (tempHideSender) "$senderNameForSubtitle не увидит, что сообщение переслано" else "$senderNameForSubtitle увидит, что сообщение переслано",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Telegram Interactive Message Preview Box
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f))
                            .padding(16.dp)
                    ) {
                        val firstMsg = currentForwardDraft.messages.firstOrNull()?.first
                        Surface(
                            shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 4.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth(0.92f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                if (!tempHideSender) {
                                    val authTargetId = currentForwardDraft.originalSenderId ?: currentForwardDraft.sourceChatId
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .padding(bottom = 4.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .then(
                                                if (authTargetId.isNotBlank()) {
                                                    Modifier.clickable {
                                                        showForwardDraftOptions = false
                                                        navController.navigate("profile/$authTargetId")
                                                    }
                                                } else Modifier
                                            )
                                            .padding(2.dp)
                                    ) {
                                        Text(
                                            "Переслано от ",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!currentForwardDraft.originalSenderAvatarUrl.isNullOrBlank()) {
                                                coil.compose.AsyncImage(
                                                    model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                                                        .data(currentForwardDraft.originalSenderAvatarUrl)
                                                        .crossfade(true)
                                                        .build(),
                                                    contentDescription = "Avatar",
                                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                                                )
                                            }
                                            val initialLetter = (currentForwardDraft.originalSenderName.take(1).ifBlank { "U" }).uppercase()
                                            Text(
                                                text = initialLetter,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp)),
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = currentForwardDraft.originalSenderName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                val textContent = when {
                                    firstMsg?.documentData != null -> "📄 Файл / Документ"
                                    firstMsg?.audioPath != null -> "🎤 Голосовое сообщение"
                                    firstMsg?.text?.isNotBlank() == true -> firstMsg.text
                                    else -> "Медиафайл"
                                }

                                Text(
                                    text = textContent,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val timeStr = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(firstMsg?.timestamp ?: System.currentTimeMillis()))
                                    Text(
                                        text = "$timeStr  ✓✓",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Menu Options Card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            // 1. Скрыть / Показать имя отправителя
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        tempHideSender = !tempHideSender
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (tempHideSender) Icons.Filled.Visibility else Icons.Filled.AccountCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    text = if (tempHideSender) "Показать имя отправителя" else "Скрыть имя отправителя",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                            // 2. Изменить получателя
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.updateForwardDraftHideSender(chatId, tempHideSender)
                                        val draftSnapshot = currentForwardDraft
                                        showForwardDraftOptions = false
                                        viewModel.clearForwardDraft(chatId)
                                        viewModel.openTargetChatPicker(
                                            TargetChatPickerSession(
                                                mode = "forward",
                                                sourceChatId = draftSnapshot.sourceChatId,
                                                sourceChatTitle = chats.find { it.id == draftSnapshot.sourceChatId }?.title ?: chat.title,
                                                forwardMessages = draftSnapshot.messages,
                                                forwardPrimarySenderId = draftSnapshot.originalSenderId,
                                                forwardPrimarySenderName = draftSnapshot.originalSenderName,
                                                forwardPrimarySenderUsername = draftSnapshot.originalSenderUsername,
                                                forwardPrimarySenderAvatarUrl = draftSnapshot.originalSenderAvatarUrl,
                                                forwardHideSender = tempHideSender
                                            )
                                        )
                                        navController.navigateSafe(AppDestinations.chatTargetPicker("forward"))
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapHoriz,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    text = "Изменить получателя",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                            // 3. Применить изменения
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.updateForwardDraftHideSender(chatId, tempHideSender)
                                        showForwardDraftOptions = false
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    text = "Применить изменения",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                            // 4. Не пересылать
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.clearForwardDraft(chatId)
                                        showForwardDraftOptions = false
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    text = "Не пересылать",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }



        if (showScheduleDialog) {
            ScheduleMessageDialog(
                onDismissRequest = { showScheduleDialog = false },
                onSchedule = { timeInMillis ->
                    showScheduleDialog = false
                    val delay = timeInMillis - System.currentTimeMillis()
                    if (delay > 0) {
                        val workRequest = androidx.work.OneTimeWorkRequestBuilder<ScheduledMessageWorker>()
                            .setInitialDelay(delay, java.util.concurrent.TimeUnit.MILLISECONDS)
                            .setInputData(
                                androidx.work.workDataOf(
                                    "text" to inputText,
                                    "chatId" to chatId,
                                    "senderId" to (activeAccount?.id ?: "")
                                )
                            )
                            .build()
                        androidx.work.WorkManager.getInstance(context).enqueue(workRequest)
                        android.widget.Toast.makeText(context, "Message scheduled", android.widget.Toast.LENGTH_SHORT).show()
                        inputText = ""
                    } else {
                        android.widget.Toast.makeText(context, "Cannot schedule in the past", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
        
        if (showFilePreviewDialog) {
            val isPhoto = selectedFileMime.startsWith("image/")
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { 
                    if (uploadProgressState !is com.example.data.UploadProgressState.Uploading && uploadProgressState !is com.example.data.UploadProgressState.Compressing) {
                        showFilePreviewDialog = false 
                    }
                },
                title = { 
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (isPhoto) Icons.Filled.PhotoLibrary else Icons.AutoMirrored.Filled.InsertDriveFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (isPhoto) "Отправить фото (Сжатие)" else "Отправить файл")
                    }
                },
                text = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally, 
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        if (isPhoto && selectedFileUri != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                coil.compose.AsyncImage(
                                    model = coil.request.ImageRequest.Builder(context)
                                        .data(compressionPreviewStats?.compressedUri ?: selectedFileUri)
                                        .size(720)
                                        .crossfade(120)
                                        .build(),
                                    contentDescription = "Selected Photo",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                )

                                // Real-time compression status chip over image
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.Black.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Bolt,
                                            contentDescription = null,
                                            tint = Color(0xFFFFD700),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        val stat = compressionPreviewStats
                                        if (isAnalyzingCompression) {
                                            Text("Оптимизация...", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                        } else if (stat != null) {
                                            Text(
                                                "${stat.compressedWidth}x${stat.compressedHeight} • ${stat.compressedSizeBytes / 1024} KB (-${String.format("%.0f", stat.compressionRatioPercent)}%)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White
                                            )
                                        } else {
                                            Text("${selectedFileSize / 1024} KB", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))

                            // Compression Quality Preset Selector
                            Text(
                                "Качество и оптимизация сжатия:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(6.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                com.example.utils.ImageCompressionPreset.values().forEach { preset ->
                                    val isSelected = selectedCompressionPreset == preset
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { selectedCompressionPreset = preset },
                                        label = {
                                            Text(
                                                when (preset) {
                                                    com.example.utils.ImageCompressionPreset.BALANCED_AUTO -> "Telegram Fast (1280p)"
                                                    com.example.utils.ImageCompressionPreset.HIGH_QUALITY -> "HD (1920p)"
                                                    com.example.utils.ImageCompressionPreset.DATA_SAVER -> "Экономия (800p)"
                                                    com.example.utils.ImageCompressionPreset.ORIGINAL -> "Оригинал"
                                                },
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        leadingIcon = if (isSelected) {
                                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(12.dp)) }
                                        } else null
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            // Compression Savings Stats Card
                            compressionPreviewStats?.let { stat ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "⚡ Экономия трафика Firebase:",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                "-${String.format("%.1f", stat.compressionRatioPercent)}%",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                                color = Color(0xFF4CAF50)
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "Исходный: ${stat.originalSizeBytes / 1024} KB (${stat.originalWidth}x${stat.originalHeight}) ➔ Сжатый: ${stat.compressedSizeBytes / 1024} KB (${stat.compressedWidth}x${stat.compressedHeight})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "Сэкономлено: ${stat.savedKilobytes} KB • Обработка за: ${stat.durationMs} мс",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                        } else {
                            val icon = if (selectedFileMime.startsWith("video/")) Icons.Filled.VideoFile
                                else if (selectedFileMime.startsWith("audio/")) Icons.Filled.AudioFile
                                else Icons.Filled.InsertDriveFile
                                
                            Icon(
                                icon,
                                contentDescription = "File Icon",
                                modifier = Modifier.size(64.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(selectedFileName, style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text("Размер: ${selectedFileSize / 1024} KB", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(12.dp))
                        }

                        // Upload progress indicator if active
                        when (val state = uploadProgressState) {
                            is com.example.data.UploadProgressState.Compressing -> {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                                Text("Сжатие изображения перед загрузкой...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(8.dp))
                            }
                            is com.example.data.UploadProgressState.Uploading -> {
                                LinearProgressIndicator(
                                    progress = { state.progress },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                )
                                Text("Загрузка в Firebase Storage (${state.bytesUploaded / 1024} / ${state.totalBytes / 1024} KB)...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(8.dp))
                            }
                            else -> {}
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = onComposerEdit,
                            label = { Text("Добавить подпись...") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val uriToSend = selectedFileUri
                            val fileNameToSend = selectedFileName
                            val captionToSend = inputText
                            val isPhotoAttachment = isPhoto && uriToSend != null
                            val isVideoAttachment = !isPhoto && uriToSend != null && (
                                selectedFileMime.startsWith("video/", ignoreCase = true) ||
                                    fileNameToSend.endsWith(".mp4", ignoreCase = true) ||
                                    fileNameToSend.endsWith(".mov", ignoreCase = true) ||
                                    fileNameToSend.endsWith(".webm", ignoreCase = true)
                                )

                            showFilePreviewDialog = false
                            inputText = ""

                            val attachmentReplyAuthor = replyingToMessage?.let { rMsg ->
                                replyAuthorOverride?.takeIf { it.isNotBlank() } ?: resolveMessageAuthorDisplayName(
                                    message = rMsg,
                                    chat = chat,
                                    allChats = chats,
                                    parentLinkedChannel = parentLinkedChannel,
                                    groupMembers = groupMembers,
                                    activeAccount = activeAccount
                                )
                            }
                            val attachmentIsFrag = replyingToMessage != null && (isFragmentQuote || (customQuoteText != null && customQuoteText != replyingToMessage?.text))

                            if (isPhotoAttachment) {
                                viewModel.uploadAndSendPhoto(
                                    context = context,
                                    chatId = chatId,
                                    senderId = activeAccount?.id ?: "",
                                    imageUri = uriToSend!!,
                                    fileName = fileNameToSend,
                                    caption = captionToSend,
                                    preset = selectedCompressionPreset,
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyingToMessage?.id,
                                    replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                                    sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                                    replyAuthorName = attachmentReplyAuthor,
                                    replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                                    replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                                    replyIsFragmentQuote = attachmentIsFrag
                                )
                            } else if (isVideoAttachment) {
                                viewModel.uploadAndSendVideo(
                                    context = context,
                                    chatId = chatId,
                                    senderId = activeAccount?.id ?: "",
                                    videoUri = uriToSend!!,
                                    fileName = fileNameToSend,
                                    caption = captionToSend,
                                    sizeBytes = selectedFileSize,
                                    mimeType = selectedFileMime.ifBlank { "video/mp4" },
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyingToMessage?.id,
                                    replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                                    sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                                    replyAuthorName = attachmentReplyAuthor,
                                    replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                                    replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                                    replyIsFragmentQuote = attachmentIsFrag
                                )
                            } else if (com.example.media.ChatFileTransferManager.isAudioMimeOrName(selectedFileMime, fileNameToSend)) {
                                viewModel.uploadAndSendAudio(
                                    context = context,
                                    chatId = chatId,
                                    senderId = activeAccount?.id ?: "",
                                    audioUri = uriToSend!!,
                                    title = fileNameToSend.substringBeforeLast('.').ifBlank { fileNameToSend },
                                    artist = "",
                                    fileName = fileNameToSend,
                                    mimeType = selectedFileMime.ifBlank { "audio/mpeg" },
                                    caption = captionToSend,
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyingToMessage?.id,
                                    replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                                    sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                                    replyAuthorName = attachmentReplyAuthor,
                                    replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                                    replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                                    replyIsFragmentQuote = attachmentIsFrag
                                )
                            } else {
                                viewModel.uploadAndSendFile(
                                    context = context,
                                    chatId = chatId,
                                    senderId = activeAccount?.id ?: "",
                                    fileUri = uriToSend!!,
                                    fileName = fileNameToSend,
                                    caption = captionToSend,
                                    sizeBytes = selectedFileSize,
                                    mimeType = selectedFileMime,
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyingToMessage?.id,
                                    replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                                    sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                                    replyAuthorName = attachmentReplyAuthor,
                                    replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                                    replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                                    replyIsFragmentQuote = attachmentIsFrag
                                )
                            }
                            clearActiveReply()
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Отправить")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showFilePreviewDialog = false }) {
                        Text("Отмена")
                    }
                }
            )
        }

        if (showLightboxViewer && activeLightboxItems.isNotEmpty()) {
            val lightboxReplyAuthor = replyingToMessage?.let { rMsg ->
                replyAuthorOverride?.takeIf { it.isNotBlank() } ?: resolveMessageAuthorDisplayName(
                    message = rMsg,
                    chat = chat,
                    allChats = chats,
                    parentLinkedChannel = parentLinkedChannel,
                    groupMembers = groupMembers,
                    activeAccount = activeAccount
                )
            }
            val lightboxIsFrag = replyingToMessage != null && (isFragmentQuote || (customQuoteText != null && customQuoteText != replyingToMessage?.text))

            LightboxImageViewerDialog(
                items = activeLightboxItems,
                initialIndex = lightboxInitialIndex,
                chatTitle = chat.title,
                chats = chats,
                savedMessagesChatId = "saved_messages",
                onDismiss = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    showLightboxViewer = false
                },
                onReply = { item ->
                    val msg = messages.find { it.id == item.messageId }
                    if (msg != null) {
                        startInChatReply(msg)
                    }
                    showLightboxViewer = false
                },
                onShowInChat = { item ->
                    showLightboxViewer = false
                    val targetEntryIndex = timelineEntries.indexOfFirst { entry ->
                        when (entry) {
                            is ChatTimelineEntry.Single -> entry.message.id == item.messageId
                            is ChatTimelineEntry.Album -> entry.messages.any { it.id == item.messageId }
                        }
                    }
                    if (targetEntryIndex != -1) {
                        val headerOffset = (if (hasMoreMessages && !isSearchMode) 1 else 0) +
                            (if (showPeerNotInContactsCard) 1 else 0)
                        coroutineScope.launch {
                            listState.animateScrollToItem(targetEntryIndex + headerOffset)
                        }
                    }
                },
                onDelete = { item ->
                    val msg = messages.find { it.id == item.messageId }
                    if (msg != null) {
                        singleDelete = msg
                    }
                    showLightboxViewer = false
                },
                onForwardItems = { targetChatId, itemsToForward ->
                    if (targetChatId == "saved_messages") {
                        viewModel.ensureSavedMessagesChat()
                    }
                    val pairs = itemsToForward.mapNotNull { item ->
                        val orig = messages.find { it.id == item.messageId } ?: return@mapNotNull null
                        val author = resolveMessageAuthorDisplayName(
                            message = orig,
                            chat = chat,
                            allChats = chats,
                            parentLinkedChannel = parentLinkedChannel,
                            groupMembers = groupMembers,
                            activeAccount = activeAccount
                        )
                        orig to author
                    }
                    if (pairs.isNotEmpty()) {
                        viewModel.forwardMessages(
                            targetChatId = targetChatId,
                            senderId = activeAccount?.id ?: "",
                            messagesToForward = pairs
                        )
                    }
                },
                onSendEditedMedia = { payloads, options ->
                    val senderIdValue = activeAccount?.id ?: ""
                    val replyIdSnapshot = replyingToMessage?.id
                    val replyTextSnapshot = customQuoteText ?: replyingToMessage?.text
                    val replySrcChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null }
                    val replySrcTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null }
                    val sendIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null

                    payloads.forEach { payload ->
                        val info = AttachmentMediaRepository.inspectPickedUri(context, payload.renderedUri)
                        if (!payload.isVideo) {
                            val preset = when {
                                payload.sendWithoutCompression || options.sendWithoutCompression -> com.example.utils.ImageCompressionPreset.ORIGINAL
                                payload.isHd -> com.example.utils.ImageCompressionPreset.HIGH_QUALITY
                                else -> com.example.utils.ImageCompressionPreset.BALANCED_AUTO
                            }
                            viewModel.uploadAndSendPhoto(
                                context = context,
                                chatId = chatId,
                                senderId = senderIdValue,
                                imageUri = payload.renderedUri,
                                fileName = payload.displayName.ifBlank { info.name },
                                caption = payload.caption,
                                preset = preset,
                                expiresIn = expiresIn,
                                replyToMessageId = replyIdSnapshot,
                                replyToMessageText = replyTextSnapshot,
                                sendAsIdentity = sendIdentity,
                                replyAuthorName = lightboxReplyAuthor,
                                replySourceChatId = replySrcChatId,
                                replySourceChatTitle = replySrcTitle,
                                replyIsFragmentQuote = lightboxIsFrag,
                                hideWithSpoiler = payload.hideWithSpoiler || options.hideWithSpoiler,
                                groupId = payload.groupId
                            )
                        } else {
                            viewModel.uploadAndSendVideo(
                                context = context,
                                chatId = chatId,
                                senderId = senderIdValue,
                                videoUri = payload.renderedUri,
                                fileName = payload.displayName.ifBlank { info.name },
                                caption = payload.caption,
                                sizeBytes = info.sizeBytes,
                                mimeType = info.mimeType.ifBlank { "video/mp4" },
                                isHd = payload.isHd,
                                trimStartMs = payload.trimStartMs,
                                trimEndMs = payload.trimEndMs,
                                videoMuted = payload.videoMuted,
                                videoQualityLevel = payload.videoQualityLevel,
                                expiresIn = expiresIn,
                                replyToMessageId = replyIdSnapshot,
                                replyToMessageText = replyTextSnapshot,
                                sendAsIdentity = sendIdentity,
                                replyAuthorName = lightboxReplyAuthor,
                                replySourceChatId = replySrcChatId,
                                replySourceChatTitle = replySrcTitle,
                                replyIsFragmentQuote = lightboxIsFrag,
                                hideWithSpoiler = payload.hideWithSpoiler || options.hideWithSpoiler,
                                groupId = payload.groupId
                            )
                        }
                    }
                    clearActiveReply()
                    showLightboxViewer = false
                }
            )
        }

        if (activeVideoNoteToView != null) {
            val vMsg = activeVideoNoteToView!!
            val senderName = if (vMsg.senderId == activeAccount?.id && vMsg.senderIdentityType != "CHANNEL" && vMsg.senderIdentityType != "GROUP") {
                "Вы"
            } else {
                resolveMessageAuthorDisplayName(
                    message = vMsg,
                    chat = chat,
                    allChats = chats,
                    parentLinkedChannel = parentLinkedChannel,
                    groupMembers = groupMembers,
                    activeAccount = activeAccount
                )
            }
            val note = remember(vMsg) { com.example.media.VideoNoteMedia.from(vMsg) }

            com.example.ui.components.FullScreenVideoPlayerDialog(
                videoUri = note.source,
                storagePath = note.storagePath,
                senderName = senderName,
                durationText = note.duration.takeIf { it.isNotBlank() },
                timestamp = vMsg.timestamp,
                isCircular = true,
                trimStartMs = note.trimStartMs,
                trimEndMs = note.trimEndMs,
                initialMuted = note.muted,
                protectContent = isCopyingRestricted,
                onDismiss = { activeVideoNoteToView = null },
                onReply = {
                    startInChatReply(vMsg)
                    activeVideoNoteToView = null
                },
                onForward = if (!chat.isSecret && !isCopyingRestricted) {
                    {
                        launchForwardPicker(listOf(vMsg))
                        activeVideoNoteToView = null
                    }
                } else null
            )
        }
        Column(modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            com.example.ui.videonote.VideoNoteTopPlayerBar(
                controller = videoNotePlayer,
                onJumpToMessage = jumpToChatMessage
            )
            com.example.ui.audio.CompactAudioTopPlayerBar(
                controller = audioPlayer,
                onJumpToMessage = jumpToChatMessage,
                onOpenExpandedPlayer = { showCompactAudioSheet = true }
            )
            val stripCallManager: com.example.webrtc.CallManager = org.koin.compose.koinInject()
            val stripActiveCall by stripCallManager.activeCallState.collectAsStateWithLifecycle()
            if (stripActiveCall != null && stripActiveCall?.displayMode == com.example.webrtc.CallDisplayMode.FLOATING_OVERLAY) {
                val activeInfo = stripActiveCall!!
                val stripText = when (activeInfo.connectionState) {
                    com.example.webrtc.CallConnectionState.CONNECTED -> formatDuration(activeInfo.durationSeconds)
                    com.example.webrtc.CallConnectionState.RINGING -> "Вызов…"
                    else -> "Подключение…"
                }
                Surface(
                    onClick = { stripCallManager.expandToFullscreen() },
                    color = Color(0xFF0E7490).copy(alpha = 0.92f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("chat_active_call_strip")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (activeInfo.isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${activeInfo.peerName} • $stripText",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Развернуть",
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = connectionStatus == ConnectionStatus.OFFLINE || chatQueuedCount > 0,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_offline_cache_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (connectionStatus == ConnectionStatus.OFFLINE) {
                                Icons.Outlined.CloudOff
                            } else {
                                Icons.Filled.Schedule
                            },
                            contentDescription = "Статус офлайн-кэша",
                            tint = if (connectionStatus == ConnectionStatus.OFFLINE) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            val titleText = when {
                                connectionStatus == ConnectionStatus.OFFLINE && totalMessageCount > 0 ->
                                    "Офлайн-режим • Кэш: $totalMessageCount сообщ."
                                connectionStatus == ConnectionStatus.OFFLINE ->
                                    "Офлайн-режим • История из локального кэша"
                                isSyncingQueue ->
                                    "Отправка отложенных сообщений ($chatQueuedCount)..."
                                else ->
                                    "Ожидает отправки: $chatQueuedCount"
                            }
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitleText = buildString {
                                if (connectionStatus == ConnectionStatus.OFFLINE && chatQueuedCount > 0) {
                                    append("В очереди на отправку: $chatQueuedCount")
                                }
                                chatLastSyncTime?.takeIf { it > 0L }?.let { ts ->
                                    if (isNotEmpty()) append(" • ")
                                    append("Синхр.: ${formatTime(ts)}")
                                }
                            }
                            if (subtitleText.isNotBlank()) {
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (connectionStatus != ConnectionStatus.OFFLINE && chatQueuedCount > 0 && !isSyncingQueue) {
                            TextButton(
                                onClick = { viewModel.retrySyncQueue() },
                                modifier = Modifier.testTag("chat_retry_sync_button")
                            ) {
                                Text("Отправить")
                            }
                        }
                    }
                }
            }
            if (isEligibleDirectPeer) {
                com.example.ui.contacts.DirectContactBanner(
                    viewModel = viewModel,
                    chat = chat,
                    ownerId = chatOwner!!,
                    peerId = peerId!!,
                    peerName = headerName,
                    expiresIn = expiresIn,
                    chatError = chatError,
                    hasIncoming = lastIncomingPeerMessage != null,
                    peerUsername = peerRegisteredUser?.username.orEmpty(),
                    lastIncomingMessageId = lastIncomingPeerMessage?.id,
                    lastIncomingMessageText = lastIncomingPeerMessage?.text,
                    onChatDeleted = triggerSmoothBack
                )
            }
            ConversationToolsBar(vipChat, vipPrefs, vipPeer, privateProtection)
            val pinnedMessagesList = remember(messages, chat.pinnedMessageId) {
                val explicitPinned = messages.filter { it.isPinned }.sortedByDescending { it.timestamp }
                if (explicitPinned.isNotEmpty()) {
                    explicitPinned
                } else {
                    chat.pinnedMessageId?.let { pid -> messages.find { it.id == pid } }?.let { listOf(it) }.orEmpty()
                }
            }
            var activePinnedIndex by remember(chatId, pinnedMessagesList.size) { mutableIntStateOf(0) }
            var showPinnedMessagesSheet by remember { mutableStateOf(false) }
            val displayedPinnedMessage = pinnedMessagesList.getOrNull(
                activePinnedIndex.coerceIn(0, (pinnedMessagesList.size - 1).coerceAtLeast(0))
            )
            val scrollToMessage: (String) -> Unit = { targetId ->
                val entryIndex = timelineEntries.indexOfFirst { entry ->
                    when (entry) {
                        is ChatTimelineEntry.Single -> entry.message.id == targetId
                        is ChatTimelineEntry.Album -> entry.messages.any { it.id == targetId }
                    }
                }
                if (entryIndex >= 0) {
                    val headerOffset = (if (hasMoreMessages && !isSearchMode) 1 else 0) +
                        (if (showPeerNotInContactsCard) 1 else 0)
                    coroutineScope.launch {
                        listState.animateScrollToItem(entryIndex + headerOffset)
                    }
                }
            }

            if (showPinnedMessagesSheet && pinnedMessagesList.isNotEmpty()) {
                ModalBottomSheet(
                    onDismissRequest = { showPinnedMessagesSheet = false },
                    containerColor = Color(0xFF171C26)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 16.dp)
                    ) {
                        Text(
                            text = "Закреплённые сообщения (${pinnedMessagesList.size})",
                            color = Color.White,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                            items(pinnedMessagesList, key = { "pin_sheet_${it.id}" }) { pinnedItem ->
                                val thumbItem = remember(pinnedItem) {
                                    extractLightboxMediaItem(pinnedItem, chat.title, isMe = false)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .clickable {
                                            showPinnedMessagesSheet = false
                                            val clickedIdx = pinnedMessagesList.indexOfFirst { it.id == pinnedItem.id }
                                            if (clickedIdx >= 0) activePinnedIndex = clickedIdx
                                            scrollToMessage(pinnedItem.id)
                                        }
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (thumbItem != null) {
                                        coil.compose.AsyncImage(
                                            model = coil.request.ImageRequest.Builder(context)
                                                .data(thumbItem.imageUrl)
                                                .crossfade(true)
                                                .build(),
                                            contentDescription = "Миниатюра закреплённого поста",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                        Spacer(Modifier.width(12.dp))
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.PushPin,
                                            contentDescription = null,
                                            tint = Color(0xFFA78BFA),
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pinnedItem.senderDisplayName?.takeIf { it.isNotBlank() } ?: chat.title,
                                            color = Color(0xFFA78BFA),
                                            fontSize = 13.sp,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = pinnedItem.text.ifBlank { "📷 Публикация" },
                                            color = Color.White.copy(alpha = 0.88f),
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = formatTime(pinnedItem.timestamp),
                                        color = Color.White.copy(alpha = 0.55f),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }



            if (chat.isGroup && isChannelOrGroupAdmin && pendingJoinRequests.isNotEmpty()) {
                GroupJoinRequestsBanner(
                    requests = pendingJoinRequests,
                    onClick = {
                        navController.navigate(com.example.ui.navigation.AppDestinations.groupJoinRequests(chatId))
                    }
                )
            }

            if (invitePreviewResolution != null) {
                val preview = invitePreviewResolution!!
                GroupInviteJoinPreviewSheet(
                    resolution = preview,
                    onJoinOrRequest = {
                        val urlToJoin = preview.link?.url ?: preview.chat?.id ?: return@GroupInviteJoinPreviewSheet
                        viewModel.joinOrRequestViaInviteLink(urlToJoin) { success, msg, joinedChatId ->
                            invitePreviewResolution = null
                            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                            if (success && joinedChatId != null) {
                                navController.navigate("chat/$joinedChatId")
                            }
                        }
                    },
                    onOpenGroup = { targetId ->
                        invitePreviewResolution = null
                        navController.navigate("chat/$targetId")
                    },
                    onDismiss = { invitePreviewResolution = null }
                )
            }

            val canScrollForward by remember { derivedStateOf { listState.canScrollForward } }
            val prevMessageCount = remember { mutableIntStateOf(0) }
            var positioned by rememberSaveable(chatId) { mutableStateOf(false) }
            
            // Smart scroll handling for initial load, new messages, and prepending paginated history
            LaunchedEffect(messages.size, timelineEntries.size) {
                if (timelineEntries.isNotEmpty()) {
                    val headerOffset = (if (hasMoreMessages && !isSearchMode) 1 else 0) +
                        (if (showPeerNotInContactsCard) 1 else 0)
                    val bottomIndex = (timelineEntries.size - 1 + headerOffset).coerceAtLeast(0)
                    if (!positioned) {
                        listState.scrollToItem(bottomIndex)
                        positioned = true
                    } else if (prevMessageCount.intValue > 0 && messages.size > prevMessageCount.intValue) {
                        val addedCount = messages.size - prevMessageCount.intValue
                        if (!listState.canScrollForward) {
                            // User is at the bottom and received a new message -> smooth scroll to bottom
                            listState.animateScrollToItem(bottomIndex)
                        } else if (listState.firstVisibleItemIndex <= 1) {
                            // Prepended older history at top -> maintain relative viewing position
                            listState.scrollToItem(listState.firstVisibleItemIndex + addedCount, listState.firstVisibleItemScrollOffset)
                        }
                    }
                }
                prevMessageCount.intValue = messages.size
            }

            // Automatic infinite scroll load when scrolling near the top of history
            LaunchedEffect(listState, hasMoreMessages, isLoadingMore, isSearchMode, positioned, historyReady) {
                if (!positioned || !historyReady) return@LaunchedEffect
                snapshotFlow { listState.firstVisibleItemIndex }
                    .collect { index ->
                        if (index <= 1 && hasMoreMessages && !isLoadingMore && !isSearchMode && messages.isNotEmpty()) {
                            viewModel.loadMoreMessages(chatId)
                        }
                    }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if ((chat.isBot || chatId.equals("botfather", ignoreCase = true)) && historyReady && filteredMessages.isEmpty() && !isSearchMode) {
                    val isBotFatherChat = chatId.equals("botfather", ignoreCase = true)
                    val description = if (isBotFatherChat) {
                        "BotFather — единый официальный бот для создания и управления ботами, Mini Apps и играми в KuoteX."
                    } else {
                        currentCustomBot?.localizedDescription()?.takeIf { it.isNotBlank() }
                            ?: currentBotObj?.longDescription?.takeIf { it.isNotBlank() }
                            ?: currentCustomBot?.localizedAbout()?.takeIf { it.isNotBlank() }
                            ?: "Что умеет этот бот?"
                    }
                    val descriptionPictureUri = currentCustomBot?.descriptionPictureUri

                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier.widthIn(max = 340.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (isBotFatherChat) {
                                    BotFatherAvatar(size = 76.dp)
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "BotFather",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        TelegramVerifiedBadge(size = 18.dp)
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                } else if (!descriptionPictureUri.isNullOrBlank()) {
                                    coil.compose.AsyncImage(
                                        model = coil.request.ImageRequest.Builder(context)
                                            .data(descriptionPictureUri)
                                            .size(720)
                                            .crossfade(120)
                                            .build(),
                                        contentDescription = "Bot description picture",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(12.dp)),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                }

                                Text(
                                    text = "Что умеет этот бот?",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(
                        top = if (displayedPinnedMessage != null) 66.dp else 8.dp,
                        bottom = 8.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    reverseLayout = false
                ) {
                    if (hasMoreMessages && !isSearchMode) {
                        item(key = "pagination_history_header", contentType = "pagination_header") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoadingMore) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                            .padding(horizontal = 14.dp, vertical = 6.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Загрузка истории...",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    FilledTonalButton(
                                        onClick = { viewModel.loadMoreMessages(chatId) },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(16.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                            contentColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.History,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        val remaining = totalMessageCount - messages.size
                                        Text(
                                            text = if (remaining > 0) "Предыдущие сообщения ($remaining)" else "Загрузить ещё",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showPeerNotInContactsCard) {
                        item(key = "peer_not_in_contacts_card", contentType = "peer_info_card") {
                            com.example.ui.contacts.PeerNotInContactsCard(
                                displayName = headerName,
                                phoneNumber = peerRegisteredUser?.phoneNumber,
                                registeredTimestamp = peerRegisteredUser?.registeredTimestamp,
                                isOfficial = peerRegisteredUser?.isAdmin == true
                            )
                        }
                    }
                    items(
                        items = timelineEntries,
                        key = { entry ->
                            when (entry) {
                                is ChatTimelineEntry.Single -> entry.message.id
                                is ChatTimelineEntry.Album -> "album_${entry.groupId}_${entry.messages.first().id}"
                            }
                        },
                        contentType = { entry ->
                            when (entry) {
                                is ChatTimelineEntry.Album -> "album"
                                is ChatTimelineEntry.Single -> {
                                    val m = entry.message
                                    when {
                                        m.senderIdentityType == "SYSTEM" || m.senderId == "system_group_event" -> "system_event"
                                        m.mediaType == "video_note" -> "video_note"
                                        else -> "message"
                                    }
                                }
                            }
                        }
                    ) { entry ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = androidx.compose.animation.core.tween(180),
                                    fadeOutSpec = androidx.compose.animation.core.tween(140),
                                    placementSpec = androidx.compose.animation.core.spring(
                                        dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                                        stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
                                    )
                                )
                        ) {
                        when (entry) {
                        is ChatTimelineEntry.Album -> {
                            val albumMessages = entry.messages
                            val firstMsg = albumMessages.first()
                            val lastMsg = albumMessages.last()
                            val isChannelOrAnonIdentity = firstMsg.senderIdentityType == "CHANNEL" || firstMsg.senderIdentityType == "GROUP"
                            val isAlbumMe = firstMsg.senderId == activeAccount?.id && !isChannelOrAnonIdentity
                            val authorTargetId = firstMsg.senderIdentityId?.takeIf { it.isNotBlank() } ?: firstMsg.senderId
                            val albumSenderName = when {
                                isChannelOrAnonIdentity || !isAlbumMe -> resolveMessageAuthorDisplayName(
                                    message = firstMsg,
                                    chat = chat,
                                    allChats = chats,
                                    parentLinkedChannel = parentLinkedChannel,
                                    groupMembers = groupMembers,
                                    activeAccount = activeAccount
                                )
                                else -> firstMsg.senderDisplayName?.takeIf { it.isNotBlank() } ?: activeAccount?.displayName
                            }
                            val albumSenderTag = firstMsg.senderCustomTag?.takeIf { it.isNotBlank() }
                                ?: if (firstMsg.senderIdentityType == "CHANNEL") "канал"
                                else if (chat.isGroup) {
                                    val member = groupMembers.find { it.userId == firstMsg.senderId }
                                    member?.customTitle?.takeIf { it.isNotBlank() } ?: if (member?.role == "creator") "Владелец" else null
                                } else null
                            val albumIds = remember(albumMessages) { albumMessages.map { it.id }.toSet() }
                            val isAlbumSelected = albumMessages.any { selectedMessageIds.contains(it.id) }
                            val resolvedAlbumComments = maxOf(
                                albumMessages.maxOfOrNull { it.commentCount } ?: 0,
                                albumMessages.maxOfOrNull { postCommentCounts[it.id] ?: 0 } ?: 0
                            )
                            val albumRepliedTarget = remember(firstMsg.replyToMessageId, messages) {
                                firstMsg.replyToMessageId?.let { tid -> messages.find { it.id == tid } }
                            }
                            val albumReplyAuthor = remember(
                                firstMsg.replyToMessageId,
                                firstMsg.replyAuthorName,
                                firstMsg.replySourceChatId,
                                firstMsg.replySourceChatTitle,
                                albumRepliedTarget,
                                chat,
                                chats,
                                parentLinkedChannel,
                                groupMembers,
                                activeAccount
                            ) {
                                resolveReplyQuoteAuthorName(
                                    message = firstMsg,
                                    repliedMessage = albumRepliedTarget,
                                    chat = chat,
                                    allChats = chats,
                                    parentLinkedChannel = parentLinkedChannel,
                                    groupMembers = groupMembers,
                                    activeAccount = activeAccount
                                )
                            }
                            val albumItems = remember(albumMessages, albumSenderName, isAlbumMe) {
                                albumMessages.mapNotNull { msg ->
                                    extractLightboxMediaItem(msg, albumSenderName, msg.senderId == activeAccount?.id)
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (isSelectionMode) {
                                            Modifier.clickable {
                                                selectedMessageIds = if (isAlbumSelected) {
                                                    selectedMessageIds - albumIds
                                                } else {
                                                    selectedMessageIds + albumIds
                                                }
                                            }
                                        } else Modifier
                                    ),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                if (isSelectionMode) {
                                    Box(
                                        modifier = Modifier
                                            .padding(end = 8.dp)
                                            .size(24.dp)
                                            .background(
                                                if (isAlbumSelected) Color(0xFF4CAF50) else Color.Transparent,
                                                CircleShape
                                            )
                                            .border(
                                                2.dp,
                                                if (isAlbumSelected) Color(0xFF4CAF50) else MaterialTheme.colorScheme.outline,
                                                CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isAlbumSelected) {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = "Выбрано",
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                                if (chat.isGroup && !isAlbumMe && !isSelectionMode) {
                                    GroupSenderAvatar(
                                        avatarUrl = firstMsg.senderAvatarUrl,
                                        displayName = albumSenderName ?: "U",
                                        seed = authorTargetId,
                                        size = 34.dp,
                                        onClick = {
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            navController.navigate("profile/$authorTargetId")
                                        }
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    GroupedMediaAlbumBubble(
                                        messages = albumMessages,
                                        mediaItems = albumItems,
                                        senderName = albumSenderName,
                                        senderCustomTag = albumSenderTag,
                                        senderEmojiStatus = if (chat.isChannel && firstMsg.senderIdentityType == "CHANNEL") channelCustomization.emojiStatus else firstMsg.senderEmojiStatus,
                                        replyAuthorName = albumReplyAuthor,
                                        isGroupChat = chat.isGroup,
                                        showSenderHeader = chat.isGroup || (
                                            chat.isChannel && (
                                                firstMsg.senderIdentityType == "PERSONAL" ||
                                                    (firstMsg.senderIdentityType == "CHANNEL" &&
                                                        !firstMsg.senderIdentityId.isNullOrBlank() &&
                                                        firstMsg.senderIdentityId != chatId)
                                                )
                                            ),
                                        isMe = isAlbumMe,
                                        isSelectionMode = isSelectionMode,
                                        selectedMessageIds = selectedMessageIds,
                                        channelAccentScheme = if (chat.isChannel) channelMessageScheme else null,
                                        channelBgEmoji = if (chat.isChannel) channelCustomization.messageEmojiPattern else null,
                                        showChannelCommentFooter = chat.isChannel && !linkedDiscussionGroupId.isNullOrBlank(),
                                        commentCount = resolvedAlbumComments,
                                        onTileClick = { clickedItem ->
                                            if (isSelectionMode) {
                                                val tileId = clickedItem.messageId
                                                selectedMessageIds = if (selectedMessageIds.contains(tileId)) {
                                                    selectedMessageIds - tileId
                                                } else {
                                                    selectedMessageIds + tileId
                                                }
                                            } else {
                                                val allChatImages = messages.mapNotNull { msg ->
                                                    val msgSender = if (msg.senderId == activeAccount?.id && msg.senderIdentityType != "CHANNEL" && msg.senderIdentityType != "GROUP") {
                                                        "Вы"
                                                    } else {
                                                        resolveMessageAuthorDisplayName(
                                                            message = msg,
                                                            chat = chat,
                                                            allChats = chats,
                                                            parentLinkedChannel = parentLinkedChannel,
                                                            groupMembers = groupMembers,
                                                            activeAccount = activeAccount
                                                        )
                                                    }
                                                    extractLightboxMediaItem(msg, msgSender, msg.senderId == activeAccount?.id)
                                                }
                                                val clickedIndex = allChatImages.indexOfFirst { it.messageId == clickedItem.messageId }.coerceAtLeast(0)
                                                activeLightboxItems = if (allChatImages.isNotEmpty()) allChatImages else albumItems
                                                lightboxInitialIndex = clickedIndex
                                                showLightboxViewer = !isCopyingRestricted
                                            }
                                        },
                                        onBubbleClick = {
                                            if (isSelectionMode) {
                                                selectedMessageIds = if (isAlbumSelected) selectedMessageIds - albumIds else selectedMessageIds + albumIds
                                            } else {
                                                showReactionDialogFor = firstMsg.id
                                            }
                                        },
                                        onLongClick = {
                                            selectedMessageIds = if (isSelectionMode) {
                                                if (isAlbumSelected) selectedMessageIds - albumIds else selectedMessageIds + albumIds
                                            } else {
                                                albumIds
                                            }
                                        },
                                        onDoubleClick = {
                                            if (!isSelectionMode) {
                                                viewModel.reactTo(lastMsg, quickReactionEmoji)
                                            }
                                        },
                                        onCommentClick = {
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            navController.navigateSafe(
                                                com.example.ui.navigation.AppDestinations.channelPostComments(chatId, lastMsg.id)
                                            )
                                        },
                                        onReplyQuoteClick = firstMsg.replyToMessageId?.let { replyId ->
                                            {
                                                val srcChat = firstMsg.replySourceChatId?.takeIf { it.isNotBlank() }
                                                if (srcChat != null && srcChat != firstMsg.chatId) {
                                                    navController.navigateSafe(AppDestinations.chat(srcChat))
                                                } else {
                                                    scrollToMessage(replyId)
                                                }
                                            }
                                        },
                                        onAuthorClick = { authorId ->
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            val resolvedId = if (authorId == firstMsg.senderId) authorTargetId else authorId
                                            navController.navigate("profile/$resolvedId")
                                        }
                                    )
                                }
                            }
                        }
                        is ChatTimelineEntry.Single -> {
                        val message = entry.message
                        if (message.senderIdentityType == "SYSTEM" || message.senderId == "system_group_event") {
                            GroupSystemEventPill(text = message.text)
                        } else {
                        val isChannelOrAnonIdentity = message.senderIdentityType == "CHANNEL" || message.senderIdentityType == "GROUP"
                        val isMe = message.senderId == activeAccount?.id && !isChannelOrAnonIdentity
                        var senderName: String? = null
                        var senderStatus: String? = null
                        var senderCustomTag: String? = message.senderCustomTag
                        var senderEmoji: String? = message.senderEmojiStatus
                        var senderAvatarUrl: String? = message.senderAvatarUrl
                        var isBot = false
                        val authorTargetId = message.senderIdentityId?.takeIf { it.isNotBlank() } ?: message.senderId

                        if (isChannelOrAnonIdentity) {
                            senderName = resolveMessageAuthorDisplayName(
                                message = message,
                                chat = chat,
                                allChats = chats,
                                parentLinkedChannel = parentLinkedChannel,
                                groupMembers = groupMembers,
                                activeAccount = activeAccount
                            )
                            if (senderCustomTag.isNullOrBlank() && message.senderIdentityType == "CHANNEL") {
                                senderCustomTag = "канал"
                            }
                        } else if (!isMe) {
                            if (chat.isGroup) {
                                val member = groupMembers.find { it.userId == message.senderId }
                                senderName = resolveMessageAuthorDisplayName(
                                    message = message,
                                    chat = chat,
                                    allChats = chats,
                                    parentLinkedChannel = parentLinkedChannel,
                                    groupMembers = groupMembers,
                                    activeAccount = activeAccount
                                )
                                isBot = message.senderId.startsWith("bot_")
                                if (senderCustomTag.isNullOrBlank()) {
                                    senderCustomTag = member?.customTitle?.takeIf { it.isNotBlank() }
                                        ?: if (member?.role == "creator") "Владелец" else null
                                }
                            } else {
                                if (chat.isBot) {
                                    senderName = chat.title
                                    isBot = true
                                } else {
                                    senderName = chat.title
                                }
                            }
                        } else {
                            senderName = message.senderDisplayName?.takeIf { it.isNotBlank() } ?: activeAccount?.displayName
                            senderStatus = activeAccount?.customStatus
                            if (chat.isGroup && senderCustomTag.isNullOrBlank()) {
                                val member = groupMembers.find { it.userId == message.senderId }
                                senderCustomTag = member?.customTitle?.takeIf { it.isNotBlank() }
                                    ?: if (member?.role == "creator") "Владелец" else null
                            }
                        }
                        val isSelected = selectedMessageIds.contains(message.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isSelectionMode) {
                                        Modifier.clickable {
                                            selectedMessageIds = if (isSelected) {
                                                selectedMessageIds - message.id
                                            } else {
                                                selectedMessageIds + message.id
                                            }
                                        }
                                    } else Modifier
                                ),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            if (isSelectionMode) {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .size(24.dp)
                                        .background(
                                            if (isSelected) Color(0xFF4CAF50) else Color.Transparent,
                                            CircleShape
                                        )
                                        .border(
                                            2.dp,
                                            if (isSelected) Color(0xFF4CAF50) else MaterialTheme.colorScheme.outline,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = "Выбрано",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            if (chat.isGroup && !isMe && !isSelectionMode) {
                                GroupSenderAvatar(
                                    avatarUrl = senderAvatarUrl,
                                    displayName = senderName ?: "U",
                                    seed = authorTargetId,
                                    size = 34.dp,
                                    onClick = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                        navController.navigate("profile/$authorTargetId")
                                    }
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                val matchedPoll = remember(message.id, channelPolls, message.documentData, message.text) {
                                    val fromDoc = if (message.documentData?.contains("\"type\":\"telegram_poll\"") == true) {
                                        val pollId = runCatching {
                                            org.json.JSONObject(message.documentData).optString("pollId")
                                        }.getOrNull()
                                        val existing = pollId?.let { id -> channelPolls.find { it.id == id } }
                                        if (existing != null) {
                                            existing
                                        } else {
                                            val decoded = PollJsonCodec.fromDocumentJson(message.documentData)
                                            if (decoded != null) {
                                                ChannelCustomizationManager.registerExternalPollIfMissing(chatId, decoded)
                                            }
                                            decoded
                                        }
                                    } else null

                                    fromDoc ?: if (message.text.startsWith("📊 [Опрос]")) {
                                        val q = message.text.removePrefix("📊 [Опрос]").trim()
                                        channelPolls.find { it.question == q }
                                    } else {
                                        channelPolls.find { it.id == message.id }
                                    }
                                }

                                val suggestedPayload = remember(message.id, message.documentData) {
                                    com.example.ui.channel.SuggestedPostPayload.fromJson(message.documentData)
                                }

                                if (matchedPoll != null) {
                                    PollMessageView(
                                        poll = matchedPoll,
                                        chatId = chatId,
                                        onVote = { optIndex ->
                                            ChannelCustomizationManager.votePoll(chatId, matchedPoll.id, optIndex, matchedPoll.isMultipleChoice)
                                        },
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                } else if (suggestedPayload != null) {
                                    com.example.ui.channel.SuggestedPostMessageCard(
                                        payload = suggestedPayload,
                                        isMe = isMe,
                                        isAdminView = isChannelOrGroupAdmin,
                                        onAcceptPublishNow = {
                                            viewModel.acceptSuggestedPost(context, chatId, message, false)
                                        },
                                        onScheduleForRequestedTime = {
                                            viewModel.acceptSuggestedPost(context, chatId, message, true)
                                        },
                                        onDeclineRefund = {
                                            viewModel.declineSuggestedPost(chatId, message)
                                        },
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                } else {
                                    val resolvedCommentCount = maxOf(
                                        message.commentCount,
                                        postCommentCounts[message.id] ?: 0
                                    )
                                    val repliedTargetMessage = remember(message.replyToMessageId, messages) {
                                        message.replyToMessageId?.let { targetId ->
                                            messages.find { it.id == targetId }
                                        }
                                    }
                                    val replyQuoteAuthorName = remember(
                                        message.replyToMessageId,
                                        message.replyAuthorName,
                                        message.replySourceChatId,
                                        message.replySourceChatTitle,
                                        repliedTargetMessage,
                                        chat,
                                        chats,
                                        parentLinkedChannel,
                                        groupMembers,
                                        activeAccount
                                    ) {
                                        resolveReplyQuoteAuthorName(
                                            message = message,
                                            repliedMessage = repliedTargetMessage,
                                            chat = chat,
                                            allChats = chats,
                                            parentLinkedChannel = parentLinkedChannel,
                                            groupMembers = groupMembers,
                                            activeAccount = activeAccount
                                        )
                                    }
                                    MessageBubble(
                                        vipTranslation = if (vipRestricted || vipPrefs == null) null else vipChat.translations.lines[message.id],
                                        savedTag = if (chatId == "saved_messages") vipPrefs?.get("tag.★${message.id}") else null,
                                        restrictSharing = isCopyingRestricted,
                                        senderName = senderName,
                                        senderStatus = senderStatus,
                                        senderCustomTag = senderCustomTag,
                                        senderEmojiStatus = if (chat.isChannel && message.senderIdentityType == "CHANNEL") channelCustomization.emojiStatus else senderEmoji,
                                        replyAuthorName = replyQuoteAuthorName,
                                        isGroupChat = chat.isGroup,
                                        showSenderHeader = chat.isGroup || (
                                            chat.isChannel && (
                                                message.senderIdentityType == "PERSONAL" ||
                                                    (message.senderIdentityType == "CHANNEL" &&
                                                        !message.senderIdentityId.isNullOrBlank() &&
                                                        message.senderIdentityId != chatId)
                                                )
                                            ),
                                        isBot = isBot,
                                        isSelectionMode = isSelectionMode,
                                        isSelected = isSelected,
                                        largeEmojiEnabled = largeEmojiEnabled,
                                        channelAccentScheme = if (chat.isChannel) channelMessageScheme else null,
                                        channelBgEmoji = if (chat.isChannel) channelCustomization.messageEmojiPattern else null,
                                        showChannelCommentFooter = chat.isChannel && !linkedDiscussionGroupId.isNullOrBlank(),
                                        commentCount = resolvedCommentCount,
                                        onCommentClick = {
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            navController.navigateSafe(
                                                com.example.ui.navigation.AppDestinations.channelPostComments(chatId, message.id)
                                            )
                                        },
                                        onReplyQuoteClick = message.replyToMessageId?.let { replyId ->
                                            {
                                                val srcChat = message.replySourceChatId?.takeIf { it.isNotBlank() }
                                                if (srcChat != null && srcChat != message.chatId) {
                                                    navController.navigateSafe(AppDestinations.chat(srcChat))
                                                } else {
                                                    scrollToMessage(replyId)
                                                }
                                            }
                                        },
                                        message = message, 
                                        isMe = isMe,
                                        onClick = {
                                            if (isSelectionMode) {
                                                selectedMessageIds = if (isSelected) selectedMessageIds - message.id else selectedMessageIds + message.id
                                            } else if (com.example.ui.audio.ChatAudioItem.isAudioOrVoiceMessage(message)) {
                                                audioContextMessage = message
                                            } else {
                                                showReactionDialogFor = message.id
                                            }
                                        },
                                        onDoubleClick = {
                                            if (!isSelectionMode) {
                                                viewModel.reactTo(message, quickReactionEmoji)
                                            }
                                        },
                                        onLongClick3s = {
                                            if (isSelectionMode) {
                                                selectedMessageIds = if (isSelected) selectedMessageIds - message.id else selectedMessageIds + message.id
                                            } else if (com.example.ui.audio.ChatAudioItem.isAudioOrVoiceMessage(message)) {
                                                audioContextMessage = message
                                            } else {
                                                selectedMessageIds = setOf(message.id)
                                            }
                                        },
                                        onAuthorClick = { authorId ->
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            val resolvedId = if (authorId == message.senderId) authorTargetId else authorId
                                            navController.navigate("profile/$resolvedId")
                                        },
                                        onContactChat = { uid ->
                                            if (uid == peerId) {
                                                navController.navigateSafe(AppDestinations.profile(chatId))
                                            } else if (uid == chatOwner) {
                                                navController.navigateSafe(AppDestinations.MY_PROFILE)
                                            } else {
                                                // A forwarded card must resolve through the public directory.
                                                viewModel.openChatByUid(uid, viewModel::setModerationAlert) { id ->
                                                    if (viewModel.signedInUid.value == chatOwner) {
                                                        navController.navigateSafe(AppDestinations.chat(id))
                                                    }
                                                }
                                            }
                                        },
                                        onOpenInviteUrl = { rawInviteUrl ->
                                            viewModel.resolveInviteLinkForPreview(rawInviteUrl) { resolution ->
                                                invitePreviewResolution = resolution
                                            }
                                        },
                                        onButtonClick = { buttonText ->
                                            if (starsChat && buttonText == "stars:wallet") {
                                                openStarsWallet()
                                            } else if (starsChat && buttonText.startsWith("stars:open:")) {
                                                starsInvoice = buttonText.substringAfterLast(':')
                                            } else if (buttonText.startsWith("Sandbox::")) {
                                                val botId = buttonText.substringAfter("::")
                                                navController.navigate("sandbox/$botId")
                                            } else if (buttonText.startsWith("Dashboard::")) {
                                                val botId = buttonText.substringAfter("::")
                                                navController.navigate("dashboard/$botId")
                                            } else if (buttonText.startsWith("switch_inline::")) {
                                                inputText = buttonText.removePrefix("switch_inline::")
                                            } else {
                                                val isBotMsg = message.senderId.startsWith("bot_") ||
                                                    message.senderIdentityId?.startsWith("bot_") == true
                                                if (chat.isBot || chat.id == "botfather" || isBotMsg) {
                                                    viewModel.handleInlineButtonClick(chatId, buttonText, message.id)
                                                } else {
                                                    viewModel.sendMessage(chatId, activeAccount?.id ?: "", buttonText, null, expiresIn)
                                                }
                                            }
                                        },
                                        onImageClick = { clickedItem ->
                                            val allChatImages = messages.mapNotNull { msg ->
                                                val msgSender = if (msg.senderId == activeAccount?.id && msg.senderIdentityType != "CHANNEL" && msg.senderIdentityType != "GROUP") {
                                                    "Вы"
                                                } else {
                                                    resolveMessageAuthorDisplayName(
                                                        message = msg,
                                                        chat = chat,
                                                        allChats = chats,
                                                        parentLinkedChannel = parentLinkedChannel,
                                                        groupMembers = groupMembers,
                                                        activeAccount = activeAccount
                                                    )
                                                }
                                                extractLightboxMediaItem(msg, msgSender, msg.senderId == activeAccount?.id)
                                            }
                                            val existingIdx = allChatImages.indexOfFirst { it.messageId == clickedItem.messageId }
                                            if (existingIdx >= 0) {
                                                activeLightboxItems = allChatImages
                                                lightboxInitialIndex = existingIdx
                                            } else {
                                                activeLightboxItems = listOf(clickedItem)
                                                lightboxInitialIndex = 0
                                            }
                                            showLightboxViewer = !isCopyingRestricted
                                        },
                                        onCommandClick = { clickedCmd ->
                                            viewModel.sendMessage(chatId, activeAccount?.id ?: "", clickedCmd, null, expiresIn)
                                        },
                                        onBotLinkClick = { clickedUrl ->
                                            if (chatId == "kuotex_vip_bot" && clickedUrl.startsWith("https://t.me/")) {
                                                runCatching {
                                                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                                        android.net.Uri.parse(clickedUrl)))
                                                }.onFailure {
                                                    android.widget.Toast.makeText(context, "Не удалось открыть Telegram", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                                return@MessageBubble
                                            }
                                            if (clickedUrl.startsWith("internal://", ignoreCase = true)) {
                                                val targetBotId = clickedUrl.removePrefix("internal://").substringBefore("/").ifBlank { chat.id }
                                                viewModel.openMiniApp(targetBotId, clickedUrl, sourceChatId = chatId)
                                                return@MessageBubble
                                            }
                                            val gameLink = BotGameLink.parse(clickedUrl)
                                            val gameBot = gameLink?.let { com.example.ui.botapi.BotRegistry.getBot(it.botUsername) }
                                                as? com.example.ui.botapi.CustomBot
                                            val linkedGame = gameLink?.let { parsedLink ->
                                                gameBot?.games?.firstOrNull {
                                                    it.shortName.equals(parsedLink.gameShortName, ignoreCase = true)
                                                }
                                            }
                                            if (gameBot != null && linkedGame != null &&
                                                com.example.ui.botapi.BotFatherProtocol.validateGameUrl(linkedGame.gameUrl) != null
                                            ) {
                                                onPlayBotGame(gameBot.id, linkedGame.shortName, chatId, null, null, linkedGame.gameUrl, linkedGame.title)
                                                return@MessageBubble
                                            }
                                            val link = com.example.data.MiniAppLink.parse(clickedUrl)
                                            val targetBot = link?.let { com.example.ui.botapi.BotRegistry.getBot(it.botUsername) }
                                            if (link != null && targetBot != null) {
                                                val target = (targetBot as? com.example.ui.botapi.CustomBot)?.let { link.resolve(it) }
                                                if (target != null) {
                                                    viewModel.openMiniApp(targetBot.id, target.url, target.directLinkId, chatId)
                                                    return@MessageBubble
                                                }
                                                viewModel.addBot(Chat(id = targetBot.id, title = targetBot.name, isBot = true, lastMessage = ""))
                                                navController.navigateSafe(AppDestinations.chat(targetBot.id))
                                                return@MessageBubble
                                            }
                                            runCatching {
                                                val intent = android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                    android.net.Uri.parse(clickedUrl)
                                                )
                                                context.startActivity(intent)
                                            }.onFailure {
                                                android.widget.Toast.makeText(context, "Не удалось открыть ссылку", android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onOpenVideoNote = {
                                            activeVideoNoteToView = message
                                        },
                                        videoNotePlaybackController = videoNotePlayer,
                                        audioPlayerController = audioPlayer,
                                        audioTrackPlaylist = chatTrackPlaylist,
                                        audioVoicePlaylist = chatVoicePlaylist,
                                        forwardedSenderAvatarUrl = remember(message.id, message.isForwarded, message.forwardOriginalSenderId, message.senderAvatarUrl, message.documentData, activeAccount, chats) {
                                            if (message.isForwarded && !message.forwardHideSender) {
                                                com.example.ui.audio.resolveForwardedSenderAvatarUrl(
                                                    message = message,
                                                    activeAccount = activeAccount,
                                                    allChats = chats
                                                )
                                            } else null
                                        },
                                        onAudioMoreClick = { audioItem ->
                                            audioQuickMenuTarget = audioItem
                                        },
                                        onAudioLongClick = {
                                            if (!isSelectionMode) {
                                                audioContextMessage = message
                                            }
                                        },
                                        onVideoNoteLongClick = {
                                            if (!isSelectionMode) {
                                                videoNoteContextMessage = message
                                            }
                                        },
                                        onVideoNoteSwipeReply = {
                                            startInChatReply(message)
                                        },
                                        onVideoNoteReactionClick = { emoji ->
                                            viewModel.reactTo(message, emoji)
                                        },
                                        onPlayBotGame = { game, messageId ->
                                            onPlayBotGame(
                                                game.botId,
                                                game.game.shortName,
                                                chatId,
                                                messageId,
                                                game.inlineMessageId,
                                                game.game.gameUrl,
                                                game.game.title
                                            )
                                        },
                                        gameScores = botGameScores
                                    )
                                }
                            }
                        }
                        }
                        }
                    }
                    }
                    }

                        if (showGreetingInChat) {
                            item(key = "channel_welcome_header") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = Color(0xFF1A2029).copy(alpha = 0.88f)
                                    ) {
                                        Text(
                                            text = "Приветствие канала",
                                            color = Color(0xFFECEFF4),
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                            items(channelGreetingMessages, key = { "welcome_${it.id}" }) { greetingMsg ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics { testTag = "chat_channel_greeting_bubble_${greetingMsg.id}" }
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(
                                            topStart = 18.dp,
                                            topEnd = 18.dp,
                                            bottomEnd = 18.dp,
                                            bottomStart = 6.dp
                                        ),
                                        color = Color(0xFF1B212C),
                                        modifier = Modifier.widthIn(min = 160.dp, max = 315.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Text(
                                                    text = chat.title,
                                                    color = Color(0xFFED9E45),
                                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                                    fontSize = 14.sp
                                                )
                                                val emojiStatus = channelCustomization.emojiStatus
                                                if (!emojiStatus.isNullOrBlank()) {
                                                    Text(text = emojiStatus, fontSize = 13.sp)
                                                }
                                            }
                                            if (!greetingMsg.mediaPath.isNullOrBlank()) {
                                                Spacer(Modifier.height(6.dp))
                                                coil.compose.AsyncImage(
                                                    model = coil.request.ImageRequest.Builder(context)
                                                        .data(greetingMsg.mediaPath)
                                                        .crossfade(true)
                                                        .build(),
                                                    contentDescription = "Изображение приветствия",
                                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 120.dp, max = 210.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                )
                                            }
                                            if (greetingMsg.text.isNotBlank()) {
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = greetingMsg.text,
                                                    color = Color(0xFFECEFF4),
                                                    fontSize = 15.5.sp,
                                                    lineHeight = 20.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                }
                
                androidx.compose.animation.AnimatedVisibility(
                    visible = canScrollForward,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                    enter = androidx.compose.animation.scaleIn(),
                    exit = androidx.compose.animation.scaleOut()
                ) {
                    FloatingActionButton(
                        onClick = { 
                            coroutineScope.launch { 
                                val targetBottom = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                                if (listState.layoutInfo.totalItemsCount > 0) {
                                    listState.animateScrollToItem(targetBottom)
                                }
                            } 
                        },
                        modifier = Modifier.size(48.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Scroll to bottom")
                    }
                }

                // Telegram-style floating top pinned message pill ("пузырь сверху")
                if (displayedPinnedMessage != null) {
                    val pinnedThumbItem = remember(displayedPinnedMessage) {
                        extractLightboxMediaItem(displayedPinnedMessage, chat.title, isMe = false)
                    }
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable {
                                scrollToMessage(displayedPinnedMessage.id)
                                if (pinnedMessagesList.size > 1) {
                                    activePinnedIndex = (activePinnedIndex + 1) % pinnedMessagesList.size
                                }
                            }
                            .testTag("chat_pinned_post_banner"),
                        shape = RoundedCornerShape(22.dp),
                        color = Color(0xFF1A1F2B).copy(alpha = 0.80f),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.09f)),
                        shadowElevation = 6.dp,
                        tonalElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (pinnedThumbItem != null) {
                                coil.compose.AsyncImage(
                                    model = coil.request.ImageRequest.Builder(context)
                                        .data(pinnedThumbItem.imageUrl)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = "Миниатюра закреплённого сообщения",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Spacer(Modifier.width(10.dp))
                            } else {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(28.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(0xFFA78BFA))
                                )
                                Spacer(Modifier.width(10.dp))
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 4.dp)
                            ) {
                                Text(
                                    text = "Закреплённое сообщение",
                                    color = Color(0xFFA78BFA),
                                    fontSize = 13.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = displayedPinnedMessage.text.ifBlank { "📷 Публикация" },
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButton(
                                onClick = {
                                    if (pinnedMessagesList.size > 1) {
                                        showPinnedMessagesSheet = true
                                    } else {
                                        scrollToMessage(displayedPinnedMessage.id)
                                    }
                                },
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("chat_pinned_list_button")
                            ) {
                                Icon(
                                    imageVector = if (pinnedMessagesList.size > 1) Icons.AutoMirrored.Filled.FormatListBulleted else Icons.Filled.PushPin,
                                    contentDescription = "Закреплённые сообщения",
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
                }
            }
        }
        
        
        if (showSearchFilters) {
            AlertDialog(
                onDismissRequest = { showSearchFilters = false },
                title = { Text("Search Filters") },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = searchSender,
                            onValueChange = { searchSender = it },
                            label = { Text("Sender ID/Name") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = searchMediaOnly,
                                onCheckedChange = { searchMediaOnly = it }
                            )
                            Text("Has Media (Photos/Voice/Files)")
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { searchStartDate = if (searchStartDate == null) System.currentTimeMillis() - 86400000L * 7 else null }) {
                                Text(if (searchStartDate == null) "Start: 7 Days Ago" else "Clear Start")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { searchEndDate = if (searchEndDate == null) System.currentTimeMillis() else null }) {
                                Text(if (searchEndDate == null) "End: Now" else "Clear End")
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSearchFilters = false }) { Text("Apply") }
                }
            )
        }
        
        if (showDisappearingDialog) {
            AlertDialog(
                onDismissRequest = { showDisappearingDialog = false },
                title = { Text("Disappearing Messages") },
                text = {
                    Column {
                        Text("Set a timer for new messages to disappear automatically.")
                        Spacer(Modifier.height(8.dp))
                        val options = listOf(
                            "10 Seconds" to 10_000L,
                            "1 Minute" to 60_000L,
                            "1 Hour" to 3_600_000L,
                            "1 Day" to 86_400_000L,
                            "1 Week" to 604_800_000L
                        )
                        options.forEach { (label, duration) ->
                            TextButton(onClick = { 
                                expiresIn = duration
                                showDisappearingDialog = false
                            }) { Text(label) }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { 
                        expiresIn = null
                        showDisappearingDialog = false
                    }) { Text("Off") }
                }
            )
        }
        
        if (showReactionDialogFor != null) {
            val selectedMessage = messages.find { it.id == showReactionDialogFor }
            AlertDialog(
                onDismissRequest = { showReactionDialogFor = null },
                title = { Text("Действия с сообщением") },
                text = {
                    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        if (vipPrefs != null && selectedMessage != null && !chat.isChannel && !chat.isBot) {
                            MessageTools(vipChat, selectedMessage, vipRestricted) { showReactionDialogFor = null }
                        }
                        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                            val emojis = listOf("👍", "❤️", "😂", "😮", "😢", "🔥")
                            for (emoji in emojis) {
                                Text(
                                    text = emoji,
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .combinedClickable(onClick = {
                                            selectedMessage?.let { viewModel.reactTo(it, emoji) }
                                            showReactionDialogFor = null
                                        }),
                                    style = LocalTextStyle.current.copy(fontSize = androidx.compose.ui.unit.TextUnit(24f, androidx.compose.ui.unit.TextUnitType.Sp))
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
                        
                        // Reply
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedMessage?.let { startInChatReply(it) }
                                    showReactionDialogFor = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text("Ответить", style = MaterialTheme.typography.bodyLarge)
                        }
                        
                        // Copy
                        if (!isCopyingRestricted) Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedMessage?.let {
                                        clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(it.text))
                                    }
                                    android.widget.Toast.makeText(context, "Текст скопирован", android.widget.Toast.LENGTH_SHORT).show()
                                    showReactionDialogFor = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Text("Копировать", style = MaterialTheme.typography.bodyLarge)
                        }

                        // Copy link
                        if (!isCopyingRestricted) Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString("https://neon.im/c/${chatId}/${showReactionDialogFor}"))
                                    android.widget.Toast.makeText(context, "Ссылка скопирована", android.widget.Toast.LENGTH_SHORT).show()
                                    showReactionDialogFor = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Link, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Text("Копировать ссылку", style = MaterialTheme.typography.bodyLarge)
                        }

                        // Forward
                        if (!chat.isSecret && !isCopyingRestricted) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedMessage?.let {
                                            launchForwardPicker(listOf(it))
                                        }
                                        showReactionDialogFor = null
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(12.dp))
                                Text("Переслать", style = MaterialTheme.typography.bodyLarge)
                            }
                        }

                        // Select (Telegram style)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedMessageIds = setOf(showReactionDialogFor!!)
                                    showReactionDialogFor = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.CheckCircleOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Text("Выбрать", style = MaterialTheme.typography.bodyLarge)
                        }

                        // Pin/Unpin
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (selectedMessage?.isPinned == true) {
                                        viewModel.unpinMessage(chatId, showReactionDialogFor!!)
                                    } else {
                                        viewModel.pinMessage(chatId, showReactionDialogFor!!)
                                    }
                                    showReactionDialogFor = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.PushPin, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Text(if (selectedMessage?.isPinned == true) "Открепить сообщение" else "Закрепить сообщение", style = MaterialTheme.typography.bodyLarge)
                        }

                        // Report message (Telegram moderation feature)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    messageToReport = selectedMessage
                                    showReactionDialogFor = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.ReportProblem, contentDescription = "Пожаловаться", tint = Color(0xFFFF5252))
                            Spacer(Modifier.width(12.dp))
                            Text("Пожаловаться", color = Color(0xFFFF5252), style = MaterialTheme.typography.bodyLarge)
                        }

                        // Delete
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    singleDelete = selectedMessage
                                    showReactionDialogFor = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(12.dp))
                            Text("Удалить сообщение", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                },
                confirmButton = {}
            )
        }

        if (messageToReport != null) {
            val targetMsg = messageToReport!!
            val msgSenderName = resolveMessageAuthorDisplayName(
                message = targetMsg,
                chat = chat,
                allChats = chats,
                parentLinkedChannel = parentLinkedChannel,
                groupMembers = groupMembers,
                activeAccount = activeAccount
            )
            val registeredUsers by viewModel.registeredUsers.collectAsStateWithLifecycle()
            val msgSenderUsername = when {
                activeAccount != null && targetMsg.senderId == activeAccount.id -> activeAccount.username
                currentCustomBot != null && targetMsg.senderId == currentCustomBot.id -> "@${currentCustomBot.getPrimaryUsername()}"
                targetMsg.senderId == "botfather" -> "@BotFather"
                else -> registeredUsers.find { it.id == targetMsg.senderId }?.username.orEmpty()
            }

            ReportMessageDialog(
                messageText = targetMsg.text,
                senderDisplayName = msgSenderName,
                onDismiss = { messageToReport = null },
                onSubmitReport = { reasonCategory, userComment ->
                    viewModel.submitContentReport(
                        messageId = targetMsg.id,
                        chatId = chatId,
                        senderId = targetMsg.senderId,
                        senderDisplayName = msgSenderName,
                        senderUsername = msgSenderUsername,
                        messageText = targetMsg.text,
                        reasonCategory = reasonCategory,
                        userComment = userComment
                    )
                    android.widget.Toast.makeText(
                        context,
                        "Жалоба отправлена в панель администратора. Спасибо!",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    messageToReport = null
                }
            )
        }

    if (showBatchDeleteDialog || singleDelete != null) {
        val targets = singleDelete?.let { listOf(it) } ?: messages.filter { it.id in selectedMessageIds }
        val remote = chatId.startsWith("direct_") || chatId.startsWith("group_")
        val explanation = when {
            !remote -> "Удалить выбранные сообщения с этого устройства?"
            targets.all { it.senderId == chatOwner } -> "Сообщения будут удалены у всех участников чата."
            targets.none { it.senderId == chatOwner } -> "Сообщения будут удалены только у вас на этом устройстве."
            else -> "Ваши сообщения будут удалены у всех участников, а чужие — только у вас на этом устройстве."
        }
        val dismiss = {
            singleDelete = null
            showBatchDeleteDialog = false
        }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(if (targets.size == 1) "Удалить сообщение?" else "Удалить сообщения (${targets.size})?") },
            text = { Text(explanation) },
            confirmButton = {
                TextButton(enabled = targets.isNotEmpty(), onClick = {
                    viewModel.deleteMessages(targets)
                    selectedMessageIds = emptySet()
                    dismiss()
                }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } }
        )
    }

        if (showClearHistoryDialog) {
            com.example.ui.channel.TelegramClearHistoryDialog(
                channelTitle = chat.title,
                onDismissRequest = { showClearHistoryDialog = false },
                onConfirm = {
                    showClearHistoryDialog = false
                    viewModel.clearHistory(chatId)
                    android.widget.Toast.makeText(context, "История очищена", android.widget.Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (showLeaveChannelDialog) {
            com.example.ui.channel.TelegramLeaveDiscussionDialog(
                chatTitle = chat.title,
                isChannel = chat.isChannel,
                onDismissRequest = { showLeaveChannelDialog = false },
                onConfirm = {
                    showLeaveChannelDialog = false
                    viewModel.deleteChat(chatId)
                    triggerSmoothBack()
                    android.widget.Toast.makeText(context, "Вы покинули чат", android.widget.Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (showBotReportDialog) {
            BotReportBottomSheet(
                botName = chat.title,
                botUsername = "@${chat.id}",
                onDismissRequest = { showBotReportDialog = false },
                onSubmitReport = { reasonCategory, userComment, shouldBlock ->
                    viewModel.submitContentReport(
                        messageId = "bot_${chat.id}_${System.currentTimeMillis()}",
                        chatId = chat.id,
                        senderId = chat.id,
                        senderDisplayName = chat.title,
                        senderUsername = "@${chat.id}",
                        messageText = "[Жалоба на чат бота]: ${chat.title}",
                        reasonCategory = reasonCategory,
                        userComment = userComment
                    )
                    if (shouldBlock) {
                        viewModel.blockUser(chat.id)
                        viewModel.deleteChat(chat.id)
                        triggerSmoothBack()
                    }
                    android.widget.Toast.makeText(context, "Жалоба отправлена модераторам", android.widget.Toast.LENGTH_SHORT).show()
                    showBotReportDialog = false
                }
            )
        }

        if (showBotPrivacyPolicyDialog) {
            BotPrivacyPolicyBottomSheet(
                botName = chat.title,
                botUsername = if (chatId.equals("botfather", ignoreCase = true)) "@BotFather" else "@${chat.id}",
                privacyPolicyUrl = currentCustomBot?.privacyPolicyUrl,
                onDismissRequest = { showBotPrivacyPolicyDialog = false }
            )
        }

        if (showBotDeleteAndBlockDialog) {
            BotDeleteAndBlockDialog(
                botName = chat.title,
                botUsername = "@${chat.id}",
                onDismissRequest = { showBotDeleteAndBlockDialog = false },
                onConfirm = {
                    viewModel.blockUser(chat.id)
                    viewModel.deleteChat(chat.id)
                    android.widget.Toast.makeText(context, "Бот ${chat.title} заблокирован", android.widget.Toast.LENGTH_SHORT).show()
                    triggerSmoothBack()
                }
            )
        }

        if (showBotAutoDeleteDialog) {
            TelegramAutoDeleteWheelBottomSheet(
                currentValue = botAutoDeletePeriod,
                onDismissRequest = { showBotAutoDeleteDialog = false },
                onApply = { period ->
                    botAutoDeletePeriod = period
                    android.widget.Toast.makeText(
                        context,
                        if (period != null) "Автоудаление установлено: $period" else "Автоудаление выключено",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }

        // BotFather Mini App sheet is mounted above Scaffold in root Box to support full-screen transitions & bottom-dock minimization.

        // --- Notifications: Duration Picker Bottom Sheet ---
        if (showMuteDurationPicker) {
            val durationOptions = remember {
                listOf(
                    "30 мин.", "1 час", "2 часа", "3 часа", "8 часов",
                    "1 день", "2 дня", "3 дня", "4 дня", "5 дней", "6 дней",
                    "1 нед.", "2 нед.", "3 нед.",
                    "1 месяц", "2 месяца", "3 месяца", "6 месяцев", "1 год"
                )
            }
            ModalBottomSheet(
                onDismissRequest = { 
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    showMuteDurationPicker = false 
                },
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 32.dp)
                ) {
                    Text(
                        "Выключить уведомления на...",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                    ) {
                        items(durationOptions) { duration ->
                            val isSelected = selectedMuteDuration == duration
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                        else Color.Transparent
                                    )
                                    .clickable { selectedMuteDuration = duration }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { selectedMuteDuration = duration },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = duration,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            viewModel.toggleMute(chatId, true)
                            showMuteDurationPicker = false
                            android.widget.Toast.makeText(context, "Уведомления выключены на $selectedMuteDuration.", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Подтвердить", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    }
                }
            }
        }

        // --- Notifications: Custom Notification Settings Screen / BottomSheet ---
        if (showCustomNotificationSettings) {
            ModalBottomSheet(
                onDismissRequest = { 
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    showCustomNotificationSettings = false 
                },
                modifier = Modifier.fillMaxHeight(0.92f),
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { showCustomNotificationSettings = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = chat.title.take(1).uppercase(),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = chat.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                            )
                            Text(
                                text = "Особые уведомления",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 16.dp)
                    ) {
                        // Section: Основные
                        item {
                            Text(
                                text = "Основные",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Показывать текст", style = MaterialTheme.typography.bodyLarge)
                                Switch(
                                    checked = notifShowText,
                                    onCheckedChange = { notifShowText = it }
                                )
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("История", style = MaterialTheme.typography.bodyLarge)
                                Switch(
                                    checked = notifShowHistory,
                                    onCheckedChange = { notifShowHistory = it }
                                )
                            }
                        }
                        item {
                            ListItem(
                                headlineContent = { Text("Звук") },
                                supportingContent = { Text(notifSound, color = MaterialTheme.colorScheme.primary) },
                                modifier = Modifier.clickable { showSoundPicker = true }
                            )
                        }
                        item {
                            ListItem(
                                headlineContent = { Text("Вибросигнал") },
                                supportingContent = { Text(notifVibration, color = MaterialTheme.colorScheme.primary) },
                                modifier = Modifier.clickable { showVibrationPicker = true }
                            )
                        }
                        item {
                            ListItem(
                                headlineContent = { Text("Приоритет") },
                                supportingContent = { Text(notifPriority, color = MaterialTheme.colorScheme.primary) },
                                modifier = Modifier.clickable { showPriorityPicker = true }
                            )
                        }
                        item {
                            Text(
                                text = "Уведомления с максимальным приоритетом будут срабатывать, даже когда устройство в режиме «Не беспокоить».",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }

                        // Section: Всплывающие уведомления
                        item {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Всплывающие уведомления",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { notifPopupEnabled = true }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = notifPopupEnabled,
                                    onClick = { notifPopupEnabled = true }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Включены", style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { notifPopupEnabled = false }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = !notifPopupEnabled,
                                    onClick = { notifPopupEnabled = false }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Отключены", style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        item {
                            Text(
                                text = "Новые сообщения от этого контакта будут всплывать поверх экрана, когда Вы не в приложении.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }

                        // Section: Звонки
                        if (!chat.isChannel && !chat.isGroup) {
                            item {
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "Звонки",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                )
                            }
                            item {
                                ListItem(
                                    headlineContent = { Text("Вибросигнал") },
                                    supportingContent = { Text(notifCallVibration, color = MaterialTheme.colorScheme.primary) },
                                    modifier = Modifier.clickable { showVibrationPicker = true }
                                )
                            }
                            item {
                                ListItem(
                                    headlineContent = { Text("Рингтон") },
                                    supportingContent = { Text(notifCallRingtone, color = MaterialTheme.colorScheme.primary) },
                                    modifier = Modifier.clickable { showSoundPicker = true }
                                )
                            }
                            item {
                                Text(
                                    text = "Вы можете настроить рингтон, который используется, когда этот контакт звонит Вам в мессенджере.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Section: Светодиод
                        item {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Светодиод",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            )
                        }
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Цвет", style = MaterialTheme.typography.bodyLarge)
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .background(notifLedColor, CircleShape)
                                )
                            }
                        }
                        item {
                            Text(
                                text = "Маленький мерцающий индикатор на некоторых устройствах, используемый для уведомления о новых сообщениях.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }

                        // Section: Сбросить настройки
                        item {
                            Spacer(modifier = Modifier.height(20.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        notifShowText = true
                                        notifShowHistory = false
                                        notifSound = "По умолчанию"
                                        notifVibration = "По умолчанию"
                                        notifPriority = "Как в настройках"
                                        notifPopupEnabled = false
                                        notifCallVibration = "По умолчанию"
                                        notifCallRingtone = "По умолчанию"
                                        android.widget.Toast.makeText(context, "Настройки сброшены", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(vertical = 12.dp, horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Сбросить настройки",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                                )
                            }
                            Spacer(modifier = Modifier.height(32.dp))
                        }
                    }
                }
            }
        }

        // Sub-dialog: Вибросигнал
        if (showVibrationPicker) {
            val vibOptions = listOf("По умолчанию", "Короткий", "Долгий", "Откл.")
            AlertDialog(
                onDismissRequest = { showVibrationPicker = false },
                title = { Text("Вибросигнал") },
                text = {
                    Column {
                        vibOptions.forEach { opt ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        notifVibration = opt
                                        notifCallVibration = opt
                                        showVibrationPicker = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = notifVibration == opt,
                                    onClick = {
                                        notifVibration = opt
                                        notifCallVibration = opt
                                        showVibrationPicker = false
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(opt, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showVibrationPicker = false }) {
                        Text("Отмена")
                    }
                }
            )
        }

        // Sub-dialog: Приоритет
        if (showPriorityPicker) {
            val priorityOptions = listOf("Как в настройках", "Низкий", "Средний", "Высокий", "Срочный")
            AlertDialog(
                onDismissRequest = { showPriorityPicker = false },
                title = { Text("Приоритет") },
                text = {
                    Column {
                        priorityOptions.forEach { opt ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        notifPriority = opt
                                        showPriorityPicker = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = notifPriority == opt,
                                    onClick = {
                                        notifPriority = opt
                                        showPriorityPicker = false
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(opt, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showPriorityPicker = false }) {
                        Text("Отмена")
                    }
                }
            )
        }

        // Sub-dialog: Звук уведомлений
        if (showSoundPicker) {
            val soundOptions = listOf(
                "Без звука", "По умолчанию", "Beckon", "Bell", "Bell Interest",
                "Boiling", "Bubble", "Celesta", "Chess", "Clockwork",
                "Consonance", "Copper", "Delay", "Digital Decoder", "Doorbell",
                "Ecoin", "Flash", "Flute", "Frog Fun", "Grainy"
            )
            AlertDialog(
                onDismissRequest = { showSoundPicker = false },
                title = { Text("Звук уведомлений") },
                text = {
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                        items(soundOptions) { sound ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        notifSound = sound
                                        notifCallRingtone = sound
                                        showSoundPicker = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = notifSound == sound,
                                    onClick = {
                                        notifSound = sound
                                        notifCallRingtone = sound
                                        showSoundPicker = false
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(sound, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showSoundPicker = false }) {
                        Text("Отмена")
                    }
                }
            )
        }

        if (showTelegramAttachmentSheet || showCreatePollDialog) {
            val activeSheetTab = if (showCreatePollDialog) AttachmentTab.POLL else attachmentSheetInitialTab
            val replyAuthorResolved = replyingToMessage?.let { rMsg ->
                replyAuthorOverride?.takeIf { it.isNotBlank() } ?: resolveMessageAuthorDisplayName(
                    message = rMsg,
                    chat = chat,
                    allChats = chats,
                    parentLinkedChannel = parentLinkedChannel,
                    groupMembers = groupMembers,
                    activeAccount = activeAccount
                )
            }
            val replyIsFragResolved = replyingToMessage != null && (isFragmentQuote || (customQuoteText != null && customQuoteText != replyingToMessage?.text))

            TelegramAttachmentSheet(
                chatId = chatId,
                creatorId = activeAccount?.id ?: "",
                creatorName = activeAccount?.displayName ?: "Вы",
                appChats = chats,
                initialTab = activeSheetTab,
                chatTitle = chat.title,
                onDismiss = {
                    showTelegramAttachmentSheet = false
                    showCreatePollDialog = false
                },
                onSendEditedMedia = { payloads, options ->
                    val senderIdValue = activeAccount?.id ?: ""
                    val replyIdSnapshot = replyingToMessage?.id
                    val replyTextSnapshot = customQuoteText ?: replyingToMessage?.text
                    val replySrcChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null }
                    val replySrcTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null }
                    val sendIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null

                    payloads.forEach { payload ->
                        val info = AttachmentMediaRepository.inspectPickedUri(context, payload.renderedUri)
                        if (!payload.isVideo) {
                            if (payload.sendWithoutCompression || options.sendWithoutCompression) {
                                viewModel.uploadAndSendFile(
                                    context = context,
                                    chatId = chatId,
                                    senderId = senderIdValue,
                                    fileUri = payload.renderedUri,
                                    fileName = payload.displayName.ifBlank { info.name },
                                    caption = payload.caption,
                                    sizeBytes = info.sizeBytes,
                                    mimeType = info.mimeType.ifBlank { "image/jpeg" },
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyIdSnapshot,
                                    replyToMessageText = replyTextSnapshot,
                                    sendAsIdentity = sendIdentity,
                                    replyAuthorName = replyAuthorResolved,
                                    replySourceChatId = replySrcChatId,
                                    replySourceChatTitle = replySrcTitle,
                                    replyIsFragmentQuote = replyIsFragResolved,
                                    hideWithSpoiler = payload.hideWithSpoiler || options.hideWithSpoiler,
                                    groupId = payload.groupId
                                )
                            } else {
                                val preset = if (payload.isHd) {
                                    com.example.utils.ImageCompressionPreset.HIGH_QUALITY
                                } else {
                                    com.example.utils.ImageCompressionPreset.BALANCED_AUTO
                                }
                                viewModel.uploadAndSendPhoto(
                                    context = context,
                                    chatId = chatId,
                                    senderId = senderIdValue,
                                    imageUri = payload.renderedUri,
                                    fileName = payload.displayName.ifBlank { info.name },
                                    caption = payload.caption,
                                    preset = preset,
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyIdSnapshot,
                                    replyToMessageText = replyTextSnapshot,
                                    sendAsIdentity = sendIdentity,
                                    replyAuthorName = replyAuthorResolved,
                                    replySourceChatId = replySrcChatId,
                                    replySourceChatTitle = replySrcTitle,
                                    replyIsFragmentQuote = replyIsFragResolved,
                                    hideWithSpoiler = payload.hideWithSpoiler || options.hideWithSpoiler,
                                    groupId = payload.groupId
                                )
                            }
                        } else {
                            viewModel.uploadAndSendVideo(
                                context = context,
                                chatId = chatId,
                                senderId = senderIdValue,
                                videoUri = payload.renderedUri,
                                fileName = payload.displayName.ifBlank { info.name },
                                caption = payload.caption,
                                sizeBytes = info.sizeBytes,
                                mimeType = info.mimeType.ifBlank { "video/mp4" },
                                isHd = payload.isHd,
                                trimStartMs = payload.trimStartMs,
                                trimEndMs = payload.trimEndMs,
                                videoMuted = payload.videoMuted,
                                videoQualityLevel = payload.videoQualityLevel,
                                expiresIn = expiresIn,
                                replyToMessageId = replyIdSnapshot,
                                replyToMessageText = replyTextSnapshot,
                                sendAsIdentity = sendIdentity,
                                replyAuthorName = replyAuthorResolved,
                                replySourceChatId = replySrcChatId,
                                replySourceChatTitle = replySrcTitle,
                                replyIsFragmentQuote = replyIsFragResolved,
                                hideWithSpoiler = payload.hideWithSpoiler || options.hideWithSpoiler,
                                groupId = payload.groupId
                            )
                        }
                    }
                    clearActiveReply()
                },
                onSendGalleryMedia = { uris, caption, isHd ->
                    val preset = if (isHd) com.example.utils.ImageCompressionPreset.HIGH_QUALITY else com.example.utils.ImageCompressionPreset.BALANCED_AUTO
                    val galleryGroupId = if (uris.size > 1) java.util.UUID.randomUUID().toString() else null
                    val senderIdValue = activeAccount?.id ?: ""
                    val replyIdSnapshot = replyingToMessage?.id
                    val replyTextSnapshot = customQuoteText ?: replyingToMessage?.text
                    val replySrcChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null }
                    val replySrcTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null }
                    val sendIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null

                    uris.forEachIndexed { idx, uri ->
                        val info = AttachmentMediaRepository.inspectPickedUri(context, uri)
                        val itemCaption = if (idx == 0) caption else ""
                        if (info.mimeType.startsWith("image/")) {
                            viewModel.uploadAndSendPhoto(
                                context = context,
                                chatId = chatId,
                                senderId = senderIdValue,
                                imageUri = uri,
                                fileName = info.name,
                                caption = itemCaption,
                                preset = preset,
                                expiresIn = expiresIn,
                                replyToMessageId = replyIdSnapshot,
                                replyToMessageText = replyTextSnapshot,
                                sendAsIdentity = sendIdentity,
                                replyAuthorName = replyAuthorResolved,
                                replySourceChatId = replySrcChatId,
                                replySourceChatTitle = replySrcTitle,
                                replyIsFragmentQuote = replyIsFragResolved,
                                groupId = galleryGroupId
                            )
                        } else {
                            val isVid = info.mimeType.startsWith("video/") ||
                                info.name.endsWith(".mp4", ignoreCase = true) ||
                                info.name.endsWith(".mov", ignoreCase = true) ||
                                info.name.endsWith(".webm", ignoreCase = true)
                            if (isVid) {
                                viewModel.uploadAndSendVideo(
                                    context = context,
                                    chatId = chatId,
                                    senderId = senderIdValue,
                                    videoUri = uri,
                                    fileName = info.name,
                                    caption = itemCaption,
                                    sizeBytes = info.sizeBytes,
                                    mimeType = info.mimeType.ifBlank { "video/mp4" },
                                    isHd = isHd,
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyIdSnapshot,
                                    replyToMessageText = replyTextSnapshot,
                                    sendAsIdentity = sendIdentity,
                                    replyAuthorName = replyAuthorResolved,
                                    replySourceChatId = replySrcChatId,
                                    replySourceChatTitle = replySrcTitle,
                                    replyIsFragmentQuote = replyIsFragResolved,
                                    groupId = galleryGroupId
                                )
                            } else if (com.example.media.ChatFileTransferManager.isAudioMimeOrName(info.mimeType, info.name)) {
                                viewModel.uploadAndSendAudio(
                                    context = context,
                                    chatId = chatId,
                                    senderId = senderIdValue,
                                    audioUri = uri,
                                    title = info.name.substringBeforeLast('.').ifBlank { info.name },
                                    artist = "",
                                    fileName = info.name,
                                    mimeType = info.mimeType.ifBlank { "audio/mpeg" },
                                    caption = itemCaption,
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyIdSnapshot,
                                    replyToMessageText = replyTextSnapshot,
                                    sendAsIdentity = sendIdentity,
                                    replyAuthorName = replyAuthorResolved,
                                    replySourceChatId = replySrcChatId,
                                    replySourceChatTitle = replySrcTitle,
                                    replyIsFragmentQuote = replyIsFragResolved
                                )
                            } else {
                                viewModel.uploadAndSendFile(
                                    context = context,
                                    chatId = chatId,
                                    senderId = senderIdValue,
                                    fileUri = uri,
                                    fileName = info.name,
                                    caption = itemCaption,
                                    sizeBytes = info.sizeBytes,
                                    mimeType = info.mimeType,
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyIdSnapshot,
                                    replyToMessageText = replyTextSnapshot,
                                    sendAsIdentity = sendIdentity,
                                    replyAuthorName = replyAuthorResolved,
                                    replySourceChatId = replySrcChatId,
                                    replySourceChatTitle = replySrcTitle,
                                    replyIsFragmentQuote = replyIsFragResolved,
                                    groupId = galleryGroupId
                                )
                            }
                        }
                    }
                    clearActiveReply()
                },
                onCameraPhotoReady = { uri ->
                    val info = AttachmentMediaRepository.inspectPickedUri(context, uri)
                    viewModel.uploadAndSendPhoto(
                        context = context,
                        chatId = chatId,
                        senderId = activeAccount?.id ?: "",
                        imageUri = uri,
                        fileName = info.name,
                        caption = "",
                        preset = com.example.utils.ImageCompressionPreset.BALANCED_AUTO,
                        expiresIn = expiresIn,
                        replyToMessageId = replyingToMessage?.id,
                        replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                        sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                        replyAuthorName = replyAuthorResolved,
                        replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                        replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                        replyIsFragmentQuote = replyIsFragResolved
                    )
                    clearActiveReply()
                },
                onSendFiles = { files ->
                    val senderIdValue = activeAccount?.id ?: ""
                    val replyIdSnapshot = replyingToMessage?.id
                    val replyTextSnapshot = customQuoteText ?: replyingToMessage?.text
                    val replySrcChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null }
                    val replySrcTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null }
                    val sendIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null

                    files.forEach { file ->
                        val pickedUri = android.net.Uri.parse(file.uri)
                        when {
                            com.example.media.ChatFileTransferManager.isVideoMimeOrName(file.mimeType, file.name) -> {
                                viewModel.uploadAndSendVideo(
                                    context = context,
                                    chatId = chatId,
                                    senderId = senderIdValue,
                                    videoUri = pickedUri,
                                    fileName = file.name,
                                    sizeBytes = file.sizeBytes,
                                    mimeType = file.mimeType.ifBlank { "video/mp4" },
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyIdSnapshot,
                                    replyToMessageText = replyTextSnapshot,
                                    sendAsIdentity = sendIdentity,
                                    replyAuthorName = replyAuthorResolved,
                                    replySourceChatId = replySrcChatId,
                                    replySourceChatTitle = replySrcTitle,
                                    replyIsFragmentQuote = replyIsFragResolved
                                )
                            }
                            com.example.media.ChatFileTransferManager.isAudioMimeOrName(file.mimeType, file.name) -> {
                                viewModel.uploadAndSendAudio(
                                    context = context,
                                    chatId = chatId,
                                    senderId = senderIdValue,
                                    audioUri = pickedUri,
                                    title = file.name.substringBeforeLast('.').ifBlank { file.name },
                                    artist = "",
                                    fileName = file.name,
                                    mimeType = file.mimeType.ifBlank { "audio/mpeg" },
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyIdSnapshot,
                                    replyToMessageText = replyTextSnapshot,
                                    sendAsIdentity = sendIdentity,
                                    replyAuthorName = replyAuthorResolved,
                                    replySourceChatId = replySrcChatId,
                                    replySourceChatTitle = replySrcTitle,
                                    replyIsFragmentQuote = replyIsFragResolved
                                )
                            }
                            else -> {
                                viewModel.uploadAndSendFile(
                                    context = context,
                                    chatId = chatId,
                                    senderId = senderIdValue,
                                    fileUri = pickedUri,
                                    fileName = file.name,
                                    sizeBytes = file.sizeBytes,
                                    mimeType = file.mimeType,
                                    expiresIn = expiresIn,
                                    replyToMessageId = replyIdSnapshot,
                                    replyToMessageText = replyTextSnapshot,
                                    sendAsIdentity = sendIdentity,
                                    replyAuthorName = replyAuthorResolved,
                                    replySourceChatId = replySrcChatId,
                                    replySourceChatTitle = replySrcTitle,
                                    replyIsFragmentQuote = replyIsFragResolved
                                )
                            }
                        }
                    }
                    clearActiveReply()
                },
                onSendLocation = { loc ->
                    val labelText = if (loc.isLive) {
                        "📍 Трансляция геопозиции (${loc.liveDurationMinutes} мин): ${loc.address}"
                    } else {
                        "📍 ${loc.address}"
                    }
                    viewModel.sendMessage(
                        chatId = chatId,
                        senderId = activeAccount?.id ?: "",
                        text = labelText,
                        audioPath = null,
                        expiresIn = expiresIn,
                        documentData = loc.toDocumentJson(),
                        replyToMessageId = replyingToMessage?.id,
                        replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                        sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                        replyAuthorName = replyAuthorResolved,
                        replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                        replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                        replyIsFragmentQuote = replyIsFragResolved
                    )
                    clearActiveReply()
                },
                onSendArticle = { draft ->
                    viewModel.sendMessage(
                        chatId = chatId,
                        senderId = activeAccount?.id ?: "",
                        text = "📰 ${draft.title.ifBlank { draft.subtitle.ifBlank { "Статья" } }}",
                        audioPath = null,
                        expiresIn = expiresIn,
                        documentData = draft.toDocumentJson(),
                        replyToMessageId = replyingToMessage?.id,
                        replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                        sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                        replyAuthorName = replyAuthorResolved,
                        replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                        replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                        replyIsFragmentQuote = replyIsFragResolved
                    )
                    clearActiveReply()
                },
                onSendPoll = { newPoll ->
                    ChannelCustomizationManager.createPoll(chatId, newPoll)
                    viewModel.sendMessage(
                        chatId = chatId,
                        senderId = activeAccount?.id ?: "",
                        text = "📊 [Опрос] ${newPoll.question}",
                        audioPath = null,
                        expiresIn = expiresIn,
                        documentData = PollJsonCodec.toDocumentJson(newPoll),
                        replyToMessageId = replyingToMessage?.id,
                        replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                        sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                        replyAuthorName = replyAuthorResolved,
                        replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                        replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                        replyIsFragmentQuote = replyIsFragResolved
                    )
                    clearActiveReply()
                },
                onSendContact = { contact ->
                    val payload = ContactAttachmentPayload(
                        id = contact.id,
                        name = contact.name,
                        phone = contact.phone,
                        avatarUrl = contact.avatarUrl
                    )
                    viewModel.sendMessage(
                        chatId = chatId,
                        senderId = activeAccount?.id ?: "",
                        text = "👤 Контакт: ${contact.name} (${contact.phone})",
                        audioPath = null,
                        expiresIn = expiresIn,
                        documentData = payload.toDocumentJson(),
                        replyToMessageId = replyingToMessage?.id,
                        replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                        sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                        replyAuthorName = replyAuthorResolved,
                        replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                        replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                        replyIsFragmentQuote = replyIsFragResolved
                    )
                    clearActiveReply()
                },
                onSendMusicTrack = { track ->
                    viewModel.uploadAndSendAudio(
                        context = context,
                        chatId = chatId,
                        senderId = activeAccount?.id ?: "",
                        audioUri = android.net.Uri.parse(track.uri),
                        trackId = track.id,
                        title = track.title,
                        artist = track.artist,
                        durationSec = track.durationSec,
                        fileName = track.title.ifBlank { "track" } + ".mp3",
                        mimeType = "audio/mpeg",
                        isSoundEffect = false,
                        viaInlineSounds = false,
                        caption = "🎵 ${track.title} — ${track.artist}",
                        expiresIn = expiresIn,
                        replyToMessageId = replyingToMessage?.id,
                        replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                        sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                        replyAuthorName = replyAuthorResolved,
                        replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                        replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                        replyIsFragmentQuote = replyIsFragResolved
                    )
                    clearActiveReply()
                },
                onSendSoundTrack = { sound ->
                    viewModel.uploadAndSendAudio(
                        context = context,
                        chatId = chatId,
                        senderId = activeAccount?.id ?: "",
                        audioUri = android.net.Uri.parse(sound.uri),
                        trackId = sound.id,
                        title = sound.title,
                        artist = sound.artist,
                        durationSec = sound.durationSec,
                        fileName = sound.title.ifBlank { "sound" } + ".wav",
                        mimeType = "audio/wav",
                        isSoundEffect = true,
                        viaInlineSounds = false,
                        caption = "🎵 ${sound.title}",
                        expiresIn = expiresIn,
                        replyToMessageId = replyingToMessage?.id,
                        replyToMessageText = customQuoteText ?: replyingToMessage?.text,
                        sendAsIdentity = if (chat.isGroup || chat.isChannel) activeSendAsIdentity else null,
                        replyAuthorName = replyAuthorResolved,
                        replySourceChatId = replySourceChatId ?: chatId.takeIf { replyingToMessage != null },
                        replySourceChatTitle = replySourceChatTitle ?: chat.title.takeIf { replyingToMessage != null },
                        replyIsFragmentQuote = replyIsFragResolved
                    )
                    clearActiveReply()
                }
            )
        }

        if (!isSelectionMode && !isSearchMode && !showMediaPanel && !showLightboxViewer && !isVoiceRecording) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(20.dp)
                    .zIndex(20f)
                    .pointerInput(chatId) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { _, dragAmount ->
                                val next = (edgeSwipeOffset.value + dragAmount).coerceIn(0f, 360f)
                                coroutineScope.launch {
                                    edgeSwipeOffset.snapTo(next)
                                }
                            },
                            onDragEnd = {
                                if (edgeSwipeOffset.value > 110f) {
                                    triggerSmoothBack()
                                } else {
                                    coroutineScope.launch {
                                        edgeSwipeOffset.animateTo(
                                            0f,
                                            spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                coroutineScope.launch {
                                    edgeSwipeOffset.animateTo(
                                        0f,
                                        spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    )
                                }
                            }
                        )
                    }
            )
        }
        }

        if (showBotFatherMiniApp) {
            com.example.ui.bot.BotFatherMiniAppSheet(
                ownerUsername = activeAccount?.username,
                contacts = allContactsList,
                isMinimized = isBotFatherMiniAppMinimized,
                onMinimizeChange = { isBotFatherMiniAppMinimized = it },
                onSelectedBotChanged = { minimizedBotFatherSubBot = it },
                onDismiss = {
                    showBotFatherMiniApp = false
                    isBotFatherMiniAppMinimized = false
                    minimizedBotFatherSubBot = null
                },
                onEnsureBotChat = { newBotChat -> viewModel.addBot(newBotChat) },
                onDeleteBotChat = { deletedBotId -> viewModel.deleteChat(deletedBotId) },
                onOpenBotChat = { targetBotId ->
                    navController.navigateSafe(AppDestinations.chat(targetBotId))
                },
                onOpenBotProfile = { targetBotId ->
                    val resolvedProfileId = targetBotId?.takeIf { it.isNotBlank() } ?: "botfather"
                    navController.navigateSafe(AppDestinations.profile(resolvedProfileId))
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
                    viewModel.openMiniApp(targetBotId, appUrl, sourceChatId = chatId)
                }
            )
        }
        androidx.activity.compose.BackHandler(enabled = isVoiceRecording) { cancelVoiceRecording() }
        RoundCameraOverlay(roundCamera, Modifier.zIndex(30f))
        videoNoteContextMessage?.let { contextMsg ->
            val liveMsg = messages.find { it.id == contextMsg.id } ?: contextMsg
            Box(modifier = Modifier.fillMaxSize().zIndex(28f)) {
                com.example.ui.videonote.VideoNoteContextMenuOverlay(
                    message = liveMsg,
                    canForward = !chat.isSecret && !isCopyingRestricted,
                    onReact = { emoji -> viewModel.reactTo(liveMsg, emoji) },
                    onReply = { startInChatReply(liveMsg) },
                    onSaveToDownloads = {
                        val note = com.example.media.VideoNoteMedia.from(liveMsg)
                        coroutineScope.launch {
                            val ok = com.example.media.ChatVideoTransferManager.saveVideoToDownloads(
                                context = context.applicationContext,
                                stateKey = "note_${liveMsg.id}",
                                source = note.source,
                                storagePath = note.storagePath,
                                suggestedName = "KuoteX_video_note_${liveMsg.timestamp}.mp4"
                            )
                            android.widget.Toast.makeText(
                                context,
                                if (ok) "Видеосообщение сохранено в загрузки" else "Не удалось сохранить видеосообщение",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onForward = { launchForwardPicker(listOf(liveMsg)) },
                    onTogglePin = {
                        if (liveMsg.isPinned) viewModel.unpinMessage(chatId, liveMsg.id)
                        else viewModel.pinMessage(chatId, liveMsg.id)
                    },
                    onDelete = { singleDelete = liveMsg },
                    onDismiss = { videoNoteContextMessage = null }
                )
            }
        }
        if (showCompactAudioSheet && audioPlayerState.activeItem != null) {
            com.example.ui.audio.CompactAudioPlayerSheet(
                controller = audioPlayer,
                onDismiss = { showCompactAudioSheet = false },
                onOpenMenu = { item ->
                    audioQuickMenuTarget = item
                },
                accountId = activeAccount?.id,
                canForwardItem = { item ->
                    !chat.isSecret && !isCopyingRestricted && messages.any { it.id == item.messageId }
                },
                onForwardTrack = { item ->
                    messages.find { it.id == item.messageId }?.let { msg ->
                        showCompactAudioSheet = false
                        launchForwardPicker(listOf(msg))
                    }
                },
                onShowInChat = { item ->
                    showCompactAudioSheet = false
                    jumpToChatMessage(item.messageId)
                },
                showJumpToChat = true
            )
        }
        audioQuickMenuTarget?.let { targetItem ->
            val targetMessage = messages.find { it.id == targetItem.messageId }
            val isInProfile = !targetItem.isVoiceNote && profilePlaylistTracks.any { track ->
                track.id == targetItem.messageId.removePrefix("profile_") ||
                    (targetItem.localUri.isNotBlank() && track.localUri == targetItem.localUri) ||
                    (targetItem.sourceUrl.isNotBlank() && track.sourceUrl == targetItem.sourceUrl)
            }
            com.example.ui.audio.AudioQuickActionSheet(
                item = targetItem,
                canForward = targetMessage != null && !chat.isSecret && !isCopyingRestricted,
                showJumpToChat = showCompactAudioSheet,
                isInProfile = isInProfile,
                onToggleProfileTrack = if (!targetItem.isVoiceNote) {
                    {
                        if (isInProfile) {
                            com.example.ui.audio.ProfilePlaylistStore.removeTrack(
                                context,
                                activeAccount?.id,
                                targetItem.messageId
                            )
                            android.widget.Toast.makeText(context, "Убрано из профиля", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            val newTrack = com.example.ui.audio.ProfilePlaylistTrack.fromChatAudioItem(targetItem)
                            val added = com.example.ui.audio.ProfilePlaylistStore.addTrack(
                                context,
                                activeAccount?.id,
                                newTrack
                            )
                            android.widget.Toast.makeText(
                                context,
                                if (added) "Сохранено в профиль" else "Трек уже в профиле",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                } else null,
                onSaveToMusic = {
                    coroutineScope.launch {
                        val saved = com.example.ui.audio.saveAudioToMusic(context.applicationContext, targetItem)
                        android.widget.Toast.makeText(
                            context,
                            if (saved) "Сохранено в Музыку/KuoteX" else "Не удалось сохранить аудио",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onForward = {
                    if (targetMessage != null) {
                        showCompactAudioSheet = false
                        launchForwardPicker(listOf(targetMessage))
                    }
                },
                onShare = {
                    coroutineScope.launch {
                        val ok = com.example.ui.audio.shareAudioFile(context.applicationContext, targetItem)
                        if (!ok) {
                            android.widget.Toast.makeText(context, "Не удалось поделиться аудио", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onShowInChat = {
                    showCompactAudioSheet = false
                    jumpToChatMessage(targetItem.messageId)
                },
                onDismiss = { audioQuickMenuTarget = null }
            )
        }
        audioContextMessage?.let { contextMsg ->
            val liveMsg = messages.find { it.id == contextMsg.id } ?: contextMsg
            val isChannelOrAnon = liveMsg.senderIdentityType == "CHANNEL" || liveMsg.senderIdentityType == "GROUP"
            val liveIsMe = liveMsg.senderId == activeAccount?.id && !isChannelOrAnon
            val liveSenderName = if (liveIsMe) "Вы" else resolveMessageAuthorDisplayName(
                message = liveMsg,
                chat = chat,
                allChats = chats,
                parentLinkedChannel = parentLinkedChannel,
                groupMembers = groupMembers,
                activeAccount = activeAccount
            )
            val audioItem = com.example.ui.audio.ChatAudioItem.fromMessage(
                message = liveMsg,
                senderName = liveSenderName,
                isMe = liveIsMe,
                senderAvatarUrl = liveMsg.senderAvatarUrl
            )
            val isCtxInProfile = audioItem != null && !audioItem.isVoiceNote && profilePlaylistTracks.any { track ->
                track.id == audioItem.messageId.removePrefix("profile_") ||
                    (audioItem.localUri.isNotBlank() && track.localUri == audioItem.localUri) ||
                    (audioItem.sourceUrl.isNotBlank() && track.sourceUrl == audioItem.sourceUrl)
            }
            Box(modifier = Modifier.fillMaxSize().zIndex(28f)) {
                com.example.ui.audio.AudioContextMenuOverlay(
                    message = liveMsg,
                    isMe = liveIsMe,
                    canForward = !chat.isSecret && !isCopyingRestricted,
                    isInProfile = isCtxInProfile,
                    onToggleProfileTrack = if (audioItem != null && !audioItem.isVoiceNote) {
                        {
                            if (isCtxInProfile) {
                                com.example.ui.audio.ProfilePlaylistStore.removeTrack(
                                    context,
                                    activeAccount?.id,
                                    audioItem.messageId
                                )
                                android.widget.Toast.makeText(context, "Убрано из профиля", android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                val newTrack = com.example.ui.audio.ProfilePlaylistTrack.fromChatAudioItem(audioItem)
                                val added = com.example.ui.audio.ProfilePlaylistStore.addTrack(
                                    context,
                                    activeAccount?.id,
                                    newTrack
                                )
                                android.widget.Toast.makeText(
                                    context,
                                    if (added) "Сохранено в профиль" else "Трек уже в профиле",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    } else null,
                    onReact = { emoji -> viewModel.reactTo(liveMsg, emoji) },
                    onReply = { startInChatReply(liveMsg) },
                    onSaveToMusic = {
                        if (audioItem != null) {
                            coroutineScope.launch {
                                val saved = com.example.ui.audio.saveAudioToMusic(context.applicationContext, audioItem)
                                android.widget.Toast.makeText(
                                    context,
                                    if (saved) "Сохранено в Музыку/KuoteX" else "Не удалось сохранить аудио",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onForward = { launchForwardPicker(listOf(liveMsg)) },
                    onShare = {
                        if (audioItem != null) {
                            coroutineScope.launch {
                                val ok = com.example.ui.audio.shareAudioFile(context.applicationContext, audioItem)
                                if (!ok) {
                                    android.widget.Toast.makeText(context, "Не удалось поделиться аудио", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    onTogglePin = {
                        if (liveMsg.isPinned) viewModel.unpinMessage(chatId, liveMsg.id)
                        else viewModel.pinMessage(chatId, liveMsg.id)
                    },
                    onDelete = { singleDelete = liveMsg },
                    onDismiss = { audioContextMessage = null }
                )
            }
        }

    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun MessageBubble(
    message: Message, 
    isMe: Boolean, 
    senderName: String? = null, 
    senderStatus: String? = null, 
    senderCustomTag: String? = null,
    senderEmojiStatus: String? = null,
    replyAuthorName: String? = null,
    isGroupChat: Boolean = false,
    showSenderHeader: Boolean = isGroupChat,
    isBot: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    largeEmojiEnabled: Boolean = true,
    channelAccentScheme: com.example.ui.channel.MessageColorScheme? = null,
    channelBgEmoji: String? = null,
    showChannelCommentFooter: Boolean = false,
    commentCount: Int = 0,
    onCommentClick: (() -> Unit)? = null,
    onReplyQuoteClick: (() -> Unit)? = null,
    onClick: () -> Unit, 
    onLongClick3s: () -> Unit, 
    onDoubleClick: (() -> Unit)? = null,
    onAuthorClick: ((String) -> Unit)? = null,
    onOpenInviteUrl: ((String) -> Unit)? = null,
    onButtonClick: ((String) -> Unit)? = null,
    onImageClick: ((LightboxMediaItem) -> Unit)? = null,
    onCommandClick: ((String) -> Unit)? = null,
    onBotLinkClick: ((String) -> Unit)? = null,
    onOpenVideoNote: (() -> Unit)? = null,
    videoNotePlaybackController: com.example.ui.videonote.VideoNotePlaybackController? = null,
    audioPlayerController: com.example.ui.audio.ChatAudioPlayerController? = null,
    audioTrackPlaylist: List<com.example.ui.audio.ChatAudioItem> = emptyList(),
    audioVoicePlaylist: List<com.example.ui.audio.ChatAudioItem> = emptyList(),
    forwardedSenderAvatarUrl: String? = null,
    onAudioMoreClick: ((com.example.ui.audio.ChatAudioItem) -> Unit)? = null,
    onAudioLongClick: (() -> Unit)? = null,
    onVideoNoteLongClick: (() -> Unit)? = null,
    onVideoNoteSwipeReply: (() -> Unit)? = null,
    onVideoNoteReactionClick: ((String) -> Unit)? = null,
    onPlayBotGame: ((BotGameMessage, String) -> Unit)? = null,
    gameScores: List<BotGameScore> = emptyList(),
    vipTranslation: String? = null,
    savedTag: String? = null,
    restrictSharing: Boolean = false,
    onContactChat: ((String) -> Unit)? = null
) {
    val gamePayload = remember(message.documentData, message.mediaType) { BotGameMessage.fromMessage(message) }
    if (gamePayload != null) {
        val trustedGame = remember(gamePayload.botId, gamePayload.game.shortName, gamePayload.game.gameUrl) {
            val bot = com.example.ui.botapi.BotRegistry.getBot(gamePayload.botId) as? com.example.ui.botapi.CustomBot
            bot?.takeIf { it.isInlineEnabled }?.games?.firstOrNull { game ->
                game.shortName.equals(gamePayload.game.shortName, ignoreCase = true) &&
                    game.gameUrl == gamePayload.game.gameUrl &&
                    com.example.ui.botapi.BotFatherProtocol.validateGameUrl(game.gameUrl) != null
            }
        }
        val topScores = remember(gameScores, gamePayload.botId, gamePayload.game.shortName) {
            gameScores.filter { it.botId.equals(gamePayload.botId, ignoreCase = true) &&
                it.gameShortName.equals(gamePayload.game.shortName, ignoreCase = true)
            }.groupBy { it.playerId }
                .mapNotNull { (_, playerScores) -> playerScores.maxByOrNull { it.score } }
                .sortedByDescending { it.score }
                .take(3)
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                .then(
                    if (isSelectionMode) Modifier.clickable(onClick = onClick)
                    else Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick3s)
                ),
            horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
        ) {
            Surface(
                color = if (isMe) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.widthIn(max = 340.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                    if (senderName != null && !isMe) {
                        Text(senderName, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                    }
                    if (!gamePayload.game.coverMediaUri.isNullOrBlank()) {
                        AsyncImage(
                            model = gamePayload.game.coverMediaUri,
                            contentDescription = gamePayload.game.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
                        )
                    } else {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF273B4E)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.SportsEsports, null, Modifier.size(48.dp), tint = Color(0xFF56A9F5))
                        }
                    }
                    Text(
                        gamePayload.game.title,
                        Modifier.padding(top = 8.dp),
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (gamePayload.game.description.isNotBlank()) {
                        Text(gamePayload.game.description, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (topScores.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text("Top scores", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        topScores.forEachIndexed { index, score ->
                            Text("${index + 1}. ${score.playerName} — ${score.score}")
                        }
                    }
                    androidx.compose.material3.Button(
                        onClick = { onPlayBotGame?.invoke(gamePayload, message.id) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        enabled = onPlayBotGame != null && trustedGame != null
                    ) {
                        Icon(Icons.Filled.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Play")
                    }
                    Text(
                        formatTime(message.timestamp),
                        Modifier.align(Alignment.End),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }
    val stickerPayload = remember(message) {
        MediaExpressionManager.parseStickerFromMessage(message)
    }
    if (stickerPayload != null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .telegramMessageGestures(
                    onClick = onClick,
                    onLongClick3s = onLongClick3s,
                    onDoubleClick = onDoubleClick
                ),
            horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
        ) {
            if (senderName != null && !isMe) {
                Text(
                    text = senderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            StickerBubbleArtwork(
                payload = stickerPayload,
                size = 156.dp
            )
            if (!message.reaction.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF232936),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(message.reaction, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.45f),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        formatTime(message.timestamp),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    if (isMe) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = if (message.isRead || message.isDelivered) Icons.Filled.DoneAll else Icons.Filled.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = if (message.isRead) Color(0xFF4CAF50) else Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
        return
    }

    if (com.example.media.VideoNoteMedia.matches(message)) {
        val note = remember(message) { com.example.media.VideoNoteMedia.from(message) }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
        ) {
            if (senderName != null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 2.dp, start = if(isMe) 0.dp else 8.dp, end = if(isMe) 8.dp else 0.dp)) {
                    if (isBot) {
                        Icon(Icons.Filled.SmartToy, contentDescription = "Bot", modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                    }
                    Column(horizontalAlignment = if (isMe) Alignment.End else Alignment.Start) {
                        Text(senderName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        if (senderStatus != null && senderStatus.isNotEmpty()) {
                            Text(senderStatus, style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            com.example.ui.components.TelegramRoundVideoBubble(
                messageId = message.id,
                source = note.source,
                storagePath = note.storagePath,
                thumbnail = note.thumbnail,
                durationText = note.duration,
                timestamp = message.timestamp,
                isMe = isMe,
                isDelivered = message.isDelivered,
                isRead = message.isRead,
                isSelectionMode = isSelectionMode,
                isSelected = isSelected,
                isPinned = message.isPinned,
                reaction = message.reaction,
                senderName = senderName.orEmpty(),
                trimStartMs = note.trimStartMs,
                trimEndMs = note.trimEndMs,
                defaultMuted = note.muted,
                playbackController = videoNotePlaybackController,
                onToggleSelect = onClick,
                onOpenViewer = onOpenVideoNote,
                onLongClick = onVideoNoteLongClick ?: onLongClick3s,
                onSwipeReply = onVideoNoteSwipeReply,
                onReactionClick = onVideoNoteReactionClick
            )
        }
        return
    }

    val lightboxItem = remember(message, senderName, isMe) {
        extractLightboxMediaItem(message, senderName, isMe)
    }

    val messageAccessibilityDescription = remember(message, senderName, isMe, lightboxItem) {
        buildString {
            if (isMe) append("Вы: ") else if (!senderName.isNullOrBlank()) append("$senderName: ")
            if (message.isPinned) append("Закрепленное сообщение. ")
            if (message.isForwarded && !message.forwardOriginalSenderName.isNullOrBlank()) {
                append("Переслано от ${message.forwardOriginalSenderName}. ")
            }
            if (message.replyToMessageText != null) {
                append("В ответ на: ${message.replyToMessageText}. ")
            }
            if (lightboxItem != null) {
                append(if (lightboxItem.isVideo) "Видео" else "Фотография")
                if (lightboxItem.caption.isNotBlank()) append(": ${lightboxItem.caption}")
                append(". ")
            } else if (message.documentData != null) {
                try {
                    val json = org.json.JSONObject(message.documentData)
                    val type = json.optString("type")
                    val name = json.optString("name", "Файл")
                    val size = json.optLong("size", 0L)
                    if (type == "voice_note") {
                        append("Голосовое сообщение. ")
                    } else if (type == "video_note") {
                        append("Видеосообщение. ")
                    } else if (type == "telegram_location" || type == "telegram_live_location") {
                        append("Геопозиция. ")
                    } else if (type == "telegram_article") {
                        append("Статья. ")
                    } else if (type == "telegram_contact") {
                        append("Контакт. ")
                    } else if (type == "telegram_sound") {
                        append("Аудио. ")
                    } else {
                        append("Файл $name, ${size / 1024} КБ. ")
                    }
                } catch (_: Exception) {
                    append("Файл. ")
                }
            } else if (message.audioPath != null) {
                append("Аудиосообщение: ${message.text}. ")
            } else if (message.text.isNotBlank()) {
                append("${message.text}. ")
            }
            if (!message.reaction.isNullOrBlank()) {
                append("Реакция: ${message.reaction}. ")
            }
            append("Время: ${formatTime(message.timestamp)}. ")
            if (message.expiresAt != null) {
                append("Исчезающее. ")
            }
            if (isMe) {
                if (message.isRead) append("Прочитано.")
                else if (message.isDelivered) append("Доставлено.")
                else append("В очереди.")
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
    ) {
        if (senderName != null && !isGroupChat) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 2.dp, start = if(isMe) 0.dp else 8.dp, end = if(isMe) 8.dp else 0.dp)) {
                if (isBot) {
                    Icon(Icons.Filled.SmartToy, contentDescription = "Бот", modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(4.dp))
                }
                Column(horizontalAlignment = if (isMe) Alignment.End else Alignment.Start) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            senderName,
                            style = MaterialTheme.typography.labelSmall,
                            color = channelAccentScheme?.accentColor ?: MaterialTheme.colorScheme.primary
                        )
                        if (!senderEmojiStatus.isNullOrBlank()) {
                            Spacer(Modifier.width(4.dp))
                            Text(senderEmojiStatus, fontSize = 11.sp)
                        }
                    }
                    if (senderStatus != null && senderStatus.isNotEmpty()) {
                        Text(senderStatus, style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .semantics(mergeDescendants = true) {
                    contentDescription = messageAccessibilityDescription
                    if (isSelectionMode) {
                        selected = isSelected
                        role = Role.Checkbox
                    }
                }
                .background(
                    if (isMe) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    messageShape(isMe)
                )
                .telegramMessageGestures(
                    onClick = if (lightboxItem != null) {
                        {
                            if (isSelectionMode) {
                                onClick()
                            } else {
                                onImageClick?.invoke(lightboxItem)
                            }
                            Unit
                        }
                    } else onClick,
                    onLongClick3s = onLongClick3s,
                    onDoubleClick = onDoubleClick
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (!channelBgEmoji.isNullOrBlank()) {
                com.example.ui.channel.EmojiWatermarkScatterLayer(
                    emoji = channelBgEmoji,
                    alpha = 0.16f,
                    densityScale = 5,
                    modifier = Modifier.matchParentSize()
                )
            }
            Column {
                if (showSenderHeader && senderName != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clickable(enabled = onAuthorClick != null) {
                                    onAuthorClick?.invoke(message.senderIdentityId ?: message.senderId)
                                }
                        ) {
                            Text(
                                text = senderName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else Color(0xFFFF8A50),
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            if (!senderEmojiStatus.isNullOrBlank()) {
                                Spacer(Modifier.width(4.dp))
                                Text(text = senderEmojiStatus, fontSize = 12.sp)
                            }
                        }
                        if (!senderCustomTag.isNullOrBlank()) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = senderCustomTag,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                maxLines = 1
                            )
                        }
                    }
                }
                // Telegram-style Forwarded Message Header (suppressed for channel-authored discussion posts)
                val isChannelAuthoredMirror = isGroupChat &&
                    message.senderIdentityType == "CHANNEL" &&
                    !message.forwardOriginalSenderId.isNullOrBlank() &&
                    message.forwardOriginalSenderId == message.senderIdentityId
                if (message.isForwarded && !isChannelAuthoredMirror && !message.forwardHideSender && !message.forwardOriginalSenderName.isNullOrBlank()) {
                    val authorId = message.forwardOriginalSenderId?.takeIf { it.isNotBlank() } ?: message.chatId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (authorId.isNotBlank() && onAuthorClick != null) {
                                    Modifier.clickable { onAuthorClick(authorId) }
                                } else Modifier
                            )
                            .padding(horizontal = 2.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Переслано от ",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(3.dp))
                        val fwdContext = androidx.compose.ui.platform.LocalContext.current
                        val fwdModel = remember(forwardedSenderAvatarUrl) {
                            forwardedSenderAvatarUrl?.takeIf { it.isNotBlank() }?.let {
                                com.example.data.ProfilePhotos.model(fwdContext, it)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isMe) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.25f)
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                )
                                .testTag("forwarded_sender_avatar"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (fwdModel != null) {
                                AsyncImage(
                                    model = coil.request.ImageRequest.Builder(fwdContext)
                                        .data(fwdModel)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = message.forwardOriginalSenderName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                val initialLetter = (message.forwardOriginalSenderName.take(1).ifBlank { "U" }).uppercase()
                                Text(
                                    text = initialLetter,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                    color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = message.forwardOriginalSenderName,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                            ),
                            color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }

                if (message.replyToMessageText != null) {
                    Surface(
                        color = channelAccentScheme?.quoteBackgroundDark ?: MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (onReplyQuoteClick != null) {
                                    Modifier.clickable(onClick = onReplyQuoteClick)
                                } else Modifier
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .height(IntrinsicSize.Min)
                                .padding(horizontal = 6.dp, vertical = 5.dp)
                        ) {
                            if (channelAccentScheme != null) {
                                com.example.ui.channel.StripedQuoteAccentBar(
                                    stripeColors = channelAccentScheme.stripeColors
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .width(3.5.dp)
                                        .fillMaxHeight()
                                        .background(if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = replyAuthorName?.takeIf { it.isNotBlank() }
                                            ?: if (channelAccentScheme != null && !senderName.isNullOrBlank()) senderName else "Ответ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = channelAccentScheme?.accentColor ?: if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (message.replyIsFragmentQuote) {
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Filled.FormatQuote,
                                            contentDescription = "Цитата",
                                            tint = (channelAccentScheme?.accentColor ?: if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary).copy(alpha = 0.85f),
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = message.replyToMessageText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = (if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.85f),
                                    maxLines = if (message.replyIsFragmentQuote) 4 else 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (!savedTag.isNullOrBlank()) Text(savedTag, fontSize = 12.sp)
                if (message.documentData?.startsWith("{\"type\":\"kuotex_vip\"") == true) {
                    VipMessage(message, !isSelectionMode)
                } else if (lightboxItem != null) {
                    val isSpoilerPhoto = remember(message.documentData, lightboxItem.isSpoiler) {
                        lightboxItem.isSpoiler || runCatching {
                            org.json.JSONObject(message.documentData ?: "").optBoolean("isSpoiler", false)
                        }.getOrDefault(false)
                    }
                    var spoilerRevealed by remember(message.id) { mutableStateOf(false) }

                    // High-quality Lightbox Photo/Video Message with Telegram Selection, Spoiler Overlay and Viewer
                    Column(modifier = Modifier.widthIn(min = 180.dp, max = 280.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 150.dp, max = 240.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF1D2430))
                                .clickable {
                                    if (isSelectionMode) {
                                        onClick()
                                    } else if (isSpoilerPhoto && !spoilerRevealed) {
                                        spoilerRevealed = true
                                    } else {
                                        onImageClick?.invoke(lightboxItem)
                                    }
                                }
                        ) {
                            ChatMediaTileContent(
                                item = lightboxItem,
                                isSpoilerHidden = isSpoilerPhoto && !spoilerRevealed,
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                onToggleRevealSpoiler = { spoilerRevealed = true },
                                modifier = Modifier.fillMaxSize()
                            )
                            if (!(isSpoilerPhoto && !spoilerRevealed) && !isSelectionMode && !lightboxItem.isVideo) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.45f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.ZoomIn,
                                        contentDescription = "Zoom",
                                        tint = Color.White,
                                        modifier = Modifier.padding(5.dp)
                                    )
                                }
                            }
                        }

                        if (lightboxItem.caption.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = lightboxItem.caption,
                                color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                } else if (message.documentData?.contains("\"type\":\"group_invite_card\"") == true) {
                    GroupInviteMessageCard(
                        documentData = message.documentData,
                        isMe = isMe,
                        onOpenInviteUrl = { inviteUrl -> onOpenInviteUrl?.invoke(inviteUrl) }
                    )
                } else if (LocationAttachmentPayload.fromDocumentJson(message.documentData) != null) {
                    val locPayload = remember(message.documentData) {
                        LocationAttachmentPayload.fromDocumentJson(message.documentData)!!
                    }
                    LocationMessageBubbleContent(payload = locPayload, isMe = isMe)
                } else if (ArticleDraftPayload.fromDocumentJson(message.documentData) != null) {
                    val articlePayload = remember(message.documentData) {
                        ArticleDraftPayload.fromDocumentJson(message.documentData)!!
                    }
                    ArticleMessageBubbleContent(payload = articlePayload, isMe = isMe)
                } else if (ContactAttachmentPayload.fromDocumentJson(message.documentData) != null) {
                    val contactPayload = remember(message.documentData) {
                        ContactAttachmentPayload.fromDocumentJson(message.documentData)!!
                    }
                    ContactMessageBubbleContent(
                        payload = contactPayload,
                        isMe = isMe,
                        onContactChat = onContactChat,
                        isSelectionMode = isSelectionMode
                    )
                } else if (com.example.ui.audio.ChatAudioItem.isAudioOrVoiceMessage(message) && audioPlayerController != null) {
                    val audioItem = remember(message, senderName, isMe) {
                        com.example.ui.audio.ChatAudioItem.fromMessage(
                            message = message,
                            senderName = senderName.orEmpty(),
                            isMe = isMe,
                            senderAvatarUrl = message.senderAvatarUrl
                        )
                    }
                    if (audioItem != null) {
                        Column {
                            if (audioItem.isVoiceNote) {
                                com.example.ui.audio.VoiceMessageBubbleContent(
                                    item = audioItem,
                                    playlist = if (audioVoicePlaylist.isNotEmpty()) audioVoicePlaylist else listOf(audioItem),
                                    controller = audioPlayerController,
                                    isMe = isMe,
                                    isSelectionMode = isSelectionMode,
                                    onSelectionClick = onClick
                                )
                            } else {
                                com.example.ui.audio.AudioFileBubbleContent(
                                    item = audioItem,
                                    playlist = if (audioTrackPlaylist.isNotEmpty()) audioTrackPlaylist else listOf(audioItem),
                                    controller = audioPlayerController,
                                    isMe = isMe,
                                    isSelectionMode = isSelectionMode,
                                    onSelectionClick = onClick,
                                    onMoreClick = { onAudioMoreClick?.invoke(audioItem) }
                                )
                            }
                            if (message.text.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = vipTranslation ?: message.text,
                                    color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                } else if (SoundAttachmentPayload.fromDocumentJson(message.documentData) != null) {
                    val soundPayload = remember(message.documentData) {
                        SoundAttachmentPayload.fromDocumentJson(message.documentData)!!
                    }
                    SoundMessageBubbleContent(payload = soundPayload, isMe = isMe)
                } else if (message.documentData != null && restrictSharing) {
                    Text("🔒 " + message.text.ifBlank { "Вложение защищено" })
                } else if (message.documentData != null) {
                    com.example.ui.attachments.FileMessageBubbleContent(
                        message = message,
                        senderName = senderName,
                        isMe = isMe,
                        isSelectionMode = isSelectionMode,
                        onSelectionClick = onClick,
                        onOpenInMediaViewer = { item ->
                            onImageClick?.invoke(item)
                        }
                    )
                } else if (message.audioPath != null) {
                    val fallbackSoundPayload = remember(message.id, message.audioPath, message.text, message.mediaPath) {
                        val rawAudio = message.audioPath.orEmpty()
                        val rawName = rawAudio.substringAfterLast('/').substringBefore('?').ifBlank { "Аудиозапись.mp3" }
                        SoundAttachmentPayload(
                            id = message.id,
                            title = message.text.removePrefix("🎵").trim().ifBlank { rawName.substringBeforeLast('.') },
                            artist = "Аудиозапись",
                            durationSec = 10,
                            uri = rawAudio,
                            isSoundEffect = false,
                            viaInlineSounds = false,
                            fileName = rawName
                        )
                    }
                    SoundMessageBubbleContent(payload = fallbackSoundPayload, isMe = isMe)
                } else {
                    val hasInviteLink = remember(message.text) {
                        message.text.contains("t.me/+", ignoreCase = true)
                    }
                    val pureEmojiCount = remember(message.text, largeEmojiEnabled) {
                        if (largeEmojiEnabled) MediaExpressionManager.countPureEmojis(message.text) else 0
                    }
                    Column {
                        if (pureEmojiCount in 1..3) {
                            val emojiSize = when (pureEmojiCount) {
                                1 -> 44.sp
                                2 -> 38.sp
                                else -> 32.sp
                            }
                            Text(
                                text = message.text.trim(),
                                fontSize = emojiSize,
                                lineHeight = emojiSize * 1.15f
                            )
                        } else if (onCommandClick != null && onBotLinkClick != null &&
                            (isBot || message.senderId.equals("botfather", ignoreCase = true) ||
                                message.senderId.startsWith("bot_") || com.example.data.MiniAppLink.isPresentIn(message.text))
                        ) {
                            BotFormattedMessageText(
                                text = message.text,
                                textColor = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                linkColor = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                isMe = isMe,
                                onCommandClick = onCommandClick,
                                onLinkClick = onBotLinkClick
                            )
                        } else {
                            Text(vipTranslation ?: message.text, color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                        }
                        if (hasInviteLink && onOpenInviteUrl != null) {
                            val extractedUrl = remember(message.text) {
                                Regex("(https?://)?t\\.me/\\+[A-Za-z0-9_-]+")
                                    .find(message.text)?.value ?: message.text.trim()
                            }
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { onOpenInviteUrl(extractedUrl) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("Открыть приглашение", fontSize = 12.sp)
                            }
                        }
                    }
                }
                
                if (!message.reaction.isNullOrBlank()) {
                    Box(modifier = Modifier.offset(y = 8.dp).background(Color.DarkGray, CircleShape).padding(4.dp)) {
                        Text(message.reaction)
                    }
                }
                
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.align(Alignment.End)) {
                    val metaTint = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    if (message.senderIdentityType == "CHANNEL") {
                        Icon(
                            imageVector = Icons.Outlined.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = metaTint
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "${maxOf(1, message.commentCount + 1)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = metaTint
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    if (message.isPinned) {
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = "Закреплено",
                            modifier = Modifier.size(12.dp),
                            tint = metaTint
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        formatTime(message.timestamp), 
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), 
                        color = metaTint
                    )
                    if (message.expiresAt != null) {
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Filled.Timer, contentDescription = "Disappearing", modifier = Modifier.size(12.dp), tint = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=0.7f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha=0.7f))
                    }
                    if (isMe) {
                        Spacer(Modifier.width(4.dp))
                        if (message.isRead) {
                            Icon(Icons.Filled.DoneAll, contentDescription = "Прочитано", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.tertiary)
                        } else if (message.isDelivered) {
                            Icon(Icons.Filled.DoneAll, contentDescription = "Доставлено", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=0.7f))
                        } else {
                            Icon(Icons.Filled.Schedule, contentDescription = "В очереди", modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha=0.7f))
                        }
                    }
                }

                if (showChannelCommentFooter && onCommentClick != null) {
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(
                        color = (if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.16f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                            .clickable(onClick = onCommentClick)
                            .padding(top = 6.dp, bottom = 2.dp)
                            .testTag("post_comment_footer_${message.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val footerTint = channelAccentScheme?.accentColor
                            ?: if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = "Прокомментировать",
                            tint = footerTint,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = com.example.ui.channel.formatCommentsFooterLabel(commentCount),
                            color = footerTint,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = footerTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        
        if (!message.buttonsData.isNullOrEmpty()) {
            Spacer(Modifier.height(4.dp))
            val buttonsData = message.buttonsData
            if (buttonsData.startsWith("{")) {
                var markup: com.example.botapi.InlineKeyboardMarkup? = null
                try {
                    val adapter = com.example.botapi.BotApiMoshi.moshi.adapter(com.example.botapi.InlineKeyboardMarkup::class.java)
                    markup = adapter.fromJson(buttonsData)
                } catch (e: Exception) {
                    // Fallback in case of parse error
                }
                
                if (markup != null) {
                    com.example.ui.botapi.InlineKeyboardRenderer(
                        markup = markup,
                        onCallbackQuery = { onButtonClick?.invoke(it) },
                        onOpenUrl = onBotLinkClick,
                        onSwitchInline = { queryText -> onButtonClick?.invoke("switch_inline::$queryText") }
                    )
                }
            } else {
                val buttons = buttonsData.split("||")
                InlineButtonGrid(
                    buttons = buttons,
                    onButtonClick = { onButtonClick?.invoke(it) },
                    onReorderComplete = { newOrder -> 
                        // Update layout
                    },
                    horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start
                )
            }
        }
    }
}

@Composable
private fun ChatMediaTileContent(
    item: LightboxMediaItem,
    isSpoilerHidden: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleRevealSpoiler: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(
        modifier = modifier.background(Color(0xFF1D2430)),
        contentAlignment = Alignment.Center
    ) {
        if (item.isVideo) {
            val tileScope = rememberCoroutineScope()
            val downloadStates by com.example.media.ChatVideoTransferManager.downloadStates.collectAsStateWithLifecycle()
            val dlState = downloadStates[item.messageId]
            val isLocallyAvailable = remember(item.messageId, item.imageUrl, item.storagePath, dlState) {
                dlState is com.example.media.VideoDownloadState.Ready ||
                    com.example.media.ChatVideoTransferManager.findExistingLocalOrCachedFile(
                        context = context,
                        videoUrl = item.imageUrl,
                        storagePath = item.storagePath
                    ) != null
            }

            val videoThumbBitmap by produceState<android.graphics.Bitmap?>(
                initialValue = com.example.media.ChatVideoTransferManager.decodeThumbnailBitmap(
                    item.messageId,
                    item.thumbBase64
                ),
                item.messageId,
                item.imageUrl,
                item.thumbBase64,
                isLocallyAvailable
            ) {
                if (value == null) {
                    value = com.example.media.ChatVideoTransferManager.extractFrameBitmap(
                        context = context,
                        cacheKey = item.messageId,
                        source = item.imageUrl,
                        storagePath = item.storagePath,
                        thumbBase64 = item.thumbBase64
                    )
                }
            }

            if (videoThumbBitmap != null) {
                Image(
                    bitmap = videoThumbBitmap!!.asImageBitmap(),
                    contentDescription = item.caption.ifBlank { "Видео" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF1F2837), Color(0xFF283447), Color(0xFF1A222E))
                            )
                        )
                )
            }

            if (!isSpoilerHidden) {
                // Center Play or live Download progress overlay
                when (val currentDl = dlState) {
                    is com.example.media.VideoDownloadState.Downloading -> {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.62f),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    progress = { currentDl.progress.coerceIn(0.05f, 1f) },
                                    color = Color.White,
                                    trackColor = Color.White.copy(alpha = 0.25f),
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(34.dp)
                                )
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Загрузка и воспроизведение",
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    else -> {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.56f),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Воспроизвести видео",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }

                // Top-left Telegram-style Video Pill: "1:42 🔇" when cached OR "↓ 1:42 • 12.4 МБ" when remote
                val durationLabel = item.videoDuration.ifBlank {
                    (dlState as? com.example.media.VideoDownloadState.Ready)?.durationMs?.let {
                        com.example.media.ChatVideoTransferManager.formatDurationMs(it)
                    }.orEmpty()
                }
                val sizeLabel = remember(item.sizeBytes) {
                    com.example.media.ChatVideoTransferManager.formatFileSize(item.sizeBytes)
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Black.copy(alpha = 0.58f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clickable(
                            enabled = !isLocallyAvailable &&
                                dlState !is com.example.media.VideoDownloadState.Downloading &&
                                !isSelectionMode
                        ) {
                            tileScope.launch {
                                com.example.media.ChatVideoTransferManager.ensureVideoCached(
                                    context = context,
                                    stateKey = item.messageId,
                                    videoUrl = item.imageUrl,
                                    storagePath = item.storagePath
                                )
                            }
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        if (!isLocallyAvailable) {
                            Icon(
                                imageVector = Icons.Filled.ArrowDownward,
                                contentDescription = "Скачать видео",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        if (durationLabel.isNotBlank()) {
                            Text(
                                text = durationLabel,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                            )
                        }
                        if (isLocallyAvailable) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeMute,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(13.dp)
                            )
                        } else if (sizeLabel.isNotBlank()) {
                            Text(
                                text = sizeLabel,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        } else {
            var loadState by remember(item.imageUrl) {
                mutableStateOf<coil.compose.AsyncImagePainter.State>(coil.compose.AsyncImagePainter.State.Empty)
            }
            val modelData: Any = remember(item.imageUrl) {
                if (item.imageUrl.startsWith("/")) java.io.File(item.imageUrl) else item.imageUrl
            }
            coil.compose.AsyncImage(
                model = remember(modelData, context) {
                    coil.request.ImageRequest.Builder(context)
                        .data(modelData)
                        .size(720)
                        .crossfade(120)
                        .build()
                },
                contentDescription = item.caption.ifBlank { "Shared photo" },
                onState = { loadState = it },
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            when (loadState) {
                is coil.compose.AsyncImagePainter.State.Loading -> {
                    CircularProgressIndicator(
                        color = Color.White.copy(alpha = 0.7f),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp)
                    )
                }
                is coil.compose.AsyncImagePainter.State.Error -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BrokenImage,
                            contentDescription = "Не удалось загрузить фото",
                            tint = Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = "Фото недоступно",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                else -> Unit
            }
        }

        if (isSpoilerHidden) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF1F222C).copy(alpha = 0.96f),
                                Color(0xFF2D2742).copy(alpha = 0.96f),
                                Color(0xFF181A22).copy(alpha = 0.96f)
                            )
                        )
                    )
                    .clickable(onClick = onToggleRevealSpoiler),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(8.dp)
                ) {
                    Icon(
                        Icons.Filled.VisibilityOff,
                        contentDescription = "Спойлер",
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(24.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black.copy(alpha = 0.5f)
                    ) {
                        Text(
                            text = "Спойлер",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        } else if (isSelectionMode) {
            Surface(
                shape = CircleShape,
                color = if (isSelected) Color(0xFF4CAF50) else Color.Black.copy(alpha = 0.5f),
                border = BorderStroke(2.dp, if (isSelected) Color(0xFF4CAF50) else Color.White.copy(alpha = 0.85f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
            ) {
                if (isSelected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Выбрано",
                        tint = Color.White,
                        modifier = Modifier.padding(3.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun GroupedMediaAlbumBubble(
    messages: List<Message>,
    mediaItems: List<LightboxMediaItem>,
    senderName: String?,
    senderCustomTag: String?,
    senderEmojiStatus: String?,
    replyAuthorName: String?,
    isGroupChat: Boolean,
    showSenderHeader: Boolean,
    isMe: Boolean,
    isSelectionMode: Boolean,
    selectedMessageIds: Set<String>,
    channelAccentScheme: com.example.ui.channel.MessageColorScheme? = null,
    channelBgEmoji: String? = null,
    showChannelCommentFooter: Boolean = false,
    commentCount: Int = 0,
    onTileClick: (LightboxMediaItem) -> Unit,
    onBubbleClick: () -> Unit,
    onLongClick: () -> Unit,
    onDoubleClick: () -> Unit,
    onCommentClick: (() -> Unit)? = null,
    onReplyQuoteClick: (() -> Unit)? = null,
    onAuthorClick: ((String) -> Unit)? = null
) {
    val firstMsg = messages.firstOrNull() ?: return
    val lastMsg = messages.lastOrNull() ?: firstMsg
    val revealedSpoilerIds = remember { mutableStateMapOf<String, Boolean>() }

    val albumCaption = remember(messages) {
        messages.mapNotNull { msg ->
            msg.text.trim().takeIf { t ->
                t.isNotBlank() && !t.startsWith("📷") && !t.startsWith("http://") && !t.startsWith("https://")
            }
        }.distinct().joinToString("\n")
    }

    val bubbleBg = if (isMe) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    val primaryTextColor = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val metaTint = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)

    @Composable
    fun AlbumTile(item: LightboxMediaItem, modifier: Modifier) {
        val isTileSelected = selectedMessageIds.contains(item.messageId)
        val isSpoilerHidden = item.isSpoiler && revealedSpoilerIds[item.messageId] != true
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(4.dp))
                .telegramMessageGestures(
                    onClick = {
                        if (isSelectionMode) {
                            onTileClick(item)
                        } else if (isSpoilerHidden) {
                            revealedSpoilerIds[item.messageId] = true
                        } else {
                            onTileClick(item)
                        }
                    },
                    onLongClick3s = onLongClick,
                    onDoubleClick = onDoubleClick
                )
                .testTag("album_tile_${item.messageId}")
        ) {
            ChatMediaTileContent(
                item = item,
                isSpoilerHidden = isSpoilerHidden,
                isSelectionMode = isSelectionMode,
                isSelected = isTileSelected,
                onToggleRevealSpoiler = { revealedSpoilerIds[item.messageId] = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
    ) {
        if (senderName != null && !isGroupChat && !showSenderHeader) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 2.dp, start = if (isMe) 0.dp else 8.dp, end = if (isMe) 8.dp else 0.dp)
            ) {
                Text(
                    senderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = channelAccentScheme?.accentColor ?: MaterialTheme.colorScheme.primary
                )
                if (!senderEmojiStatus.isNullOrBlank()) {
                    Spacer(Modifier.width(4.dp))
                    Text(senderEmojiStatus, fontSize = 11.sp)
                }
            }
        }

        Box(
            modifier = Modifier
                .widthIn(min = 230.dp, max = 310.dp)
                .background(
                    bubbleBg,
                messageShape(isMe)
                )
                .telegramMessageGestures(
                    onClick = onBubbleClick,
                    onLongClick3s = onLongClick,
                    onDoubleClick = onDoubleClick
                )
                .padding(6.dp)
                .testTag("grouped_album_bubble_${firstMsg.id}")
        ) {
            if (!channelBgEmoji.isNullOrBlank()) {
                com.example.ui.channel.EmojiWatermarkScatterLayer(
                    emoji = channelBgEmoji,
                    alpha = 0.14f,
                    densityScale = 5,
                    modifier = Modifier.matchParentSize()
                )
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                if (showSenderHeader && senderName != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clickable(enabled = onAuthorClick != null) {
                                    onAuthorClick?.invoke(firstMsg.senderIdentityId ?: firstMsg.senderId)
                                }
                        ) {
                            Text(
                                text = senderName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else (channelAccentScheme?.accentColor ?: Color(0xFFFF8A50)),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!senderEmojiStatus.isNullOrBlank()) {
                                Spacer(Modifier.width(4.dp))
                                Text(text = senderEmojiStatus, fontSize = 12.sp)
                            }
                        }
                        if (!senderCustomTag.isNullOrBlank()) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = senderCustomTag,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = metaTint,
                                maxLines = 1
                            )
                        }
                    }
                }

                val isChannelAuthoredMirror = isGroupChat &&
                    firstMsg.senderIdentityType == "CHANNEL" &&
                    !firstMsg.forwardOriginalSenderId.isNullOrBlank() &&
                    firstMsg.forwardOriginalSenderId == firstMsg.senderIdentityId
                if (firstMsg.isForwarded && !isChannelAuthoredMirror && !firstMsg.forwardHideSender && !firstMsg.forwardOriginalSenderName.isNullOrBlank()) {
                    val fAuthorId = firstMsg.forwardOriginalSenderId?.takeIf { it.isNotBlank() } ?: firstMsg.chatId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .then(if (fAuthorId.isNotBlank() && onAuthorClick != null) Modifier.clickable { onAuthorClick(fAuthorId) } else Modifier)
                    ) {
                        Text(
                            text = "Переслано от ",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = metaTint
                        )
                        Text(
                            text = firstMsg.forwardOriginalSenderName,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                            ),
                            color = if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (firstMsg.replyToMessageText != null) {
                    Surface(
                        color = channelAccentScheme?.quoteBackgroundDark ?: MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .then(if (onReplyQuoteClick != null) Modifier.clickable(onClick = onReplyQuoteClick) else Modifier)
                    ) {
                        Row(
                            modifier = Modifier
                                .height(IntrinsicSize.Min)
                                .padding(horizontal = 6.dp, vertical = 5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(channelAccentScheme?.accentColor ?: MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = replyAuthorName?.takeIf { it.isNotBlank() } ?: "Ответ",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = channelAccentScheme?.accentColor ?: MaterialTheme.colorScheme.primary,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = firstMsg.replyToMessageText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = primaryTextColor.copy(alpha = 0.85f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Collage grid matching Telegram screenshots (2dp inner dividers)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    val count = mediaItems.size
                    when {
                        count == 2 -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(185.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                AlbumTile(mediaItems[0], Modifier.weight(1f).fillMaxHeight())
                                AlbumTile(mediaItems[1], Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                        count == 3 -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(225.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                AlbumTile(mediaItems[0], Modifier.weight(1.25f).fillMaxHeight())
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    AlbumTile(mediaItems[1], Modifier.fillMaxWidth().weight(1f))
                                    AlbumTile(mediaItems[2], Modifier.fillMaxWidth().weight(1f))
                                }
                            }
                        }
                        count == 4 -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                AlbumTile(mediaItems[0], Modifier.fillMaxWidth().height(152.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(104.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    AlbumTile(mediaItems[1], Modifier.weight(1f).fillMaxHeight())
                                    AlbumTile(mediaItems[2], Modifier.weight(1f).fillMaxHeight())
                                    AlbumTile(mediaItems[3], Modifier.weight(1f).fillMaxHeight())
                                }
                            }
                        }
                        count >= 5 -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(142.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    AlbumTile(mediaItems[0], Modifier.weight(1f).fillMaxHeight())
                                    AlbumTile(mediaItems[1], Modifier.weight(1f).fillMaxHeight())
                                }
                                mediaItems.drop(2).chunked(3).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(100.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        rowItems.forEach { item ->
                                            AlbumTile(item, Modifier.weight(1f).fillMaxHeight())
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            mediaItems.firstOrNull()?.let { singleItem ->
                                AlbumTile(singleItem, Modifier.fillMaxWidth().height(200.dp))
                            }
                        }
                    }

                    // Floating pill timestamp inside collage bottom-right if there is no text caption
                    if (albumCaption.isBlank() && !showChannelCommentFooter) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Black.copy(alpha = 0.56f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                if (firstMsg.senderIdentityType == "CHANNEL") {
                                    Icon(
                                        imageVector = Icons.Outlined.Visibility,
                                        contentDescription = null,
                                        modifier = Modifier.size(11.dp),
                                        tint = Color.White.copy(alpha = 0.85f)
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        text = "${maxOf(1, lastMsg.commentCount + 1)}",
                                        fontSize = 10.sp,
                                        color = Color.White.copy(alpha = 0.9f)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(
                                    text = formatTime(lastMsg.timestamp),
                                    fontSize = 10.sp,
                                    color = Color.White
                                )
                                if (isMe) {
                                    Spacer(Modifier.width(3.dp))
                                    Icon(
                                        imageVector = if (lastMsg.isDelivered || lastMsg.isRead) Icons.Filled.DoneAll else Icons.Filled.Schedule,
                                        contentDescription = null,
                                        tint = if (lastMsg.isRead) Color(0xFF4CAF50) else Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (albumCaption.isNotBlank()) {
                    Text(
                        text = albumCaption,
                        color = primaryTextColor,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                    )
                }

                if (albumCaption.isNotBlank() || showChannelCommentFooter) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        if (firstMsg.senderIdentityType == "CHANNEL") {
                            Icon(
                                imageVector = Icons.Outlined.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = metaTint
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "${maxOf(1, lastMsg.commentCount + 1)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = metaTint
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = formatTime(lastMsg.timestamp),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = metaTint
                        )
                        if (isMe) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = if (lastMsg.isDelivered || lastMsg.isRead) Icons.Filled.DoneAll else Icons.Filled.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = if (lastMsg.isRead) Color(0xFF4CAF50) else metaTint
                            )
                        }
                    }
                }

                if (showChannelCommentFooter && onCommentClick != null) {
                    Spacer(Modifier.height(4.dp))
                    HorizontalDivider(
                        color = (if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.16f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                            .clickable(onClick = onCommentClick)
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .testTag("album_comment_footer_${lastMsg.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val footerTint = channelAccentScheme?.accentColor
                            ?: if (isMe) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = "Прокомментировать",
                            tint = footerTint,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = com.example.ui.channel.formatCommentsFooterLabel(commentCount),
                            color = footerTint,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = footerTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}


fun formatTime(timestamp: Long): String {
    return com.example.utils.ChatDateTimeFormatter.formatMessageTime(timestamp)
}

/**
 * ReportMessageDialog
 *
 * Material 3 Dialog presenting predefined Telegram-style complaint categories
 * and an optional custom message description for submitting content moderation reports.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportMessageDialog(
    messageText: String,
    senderDisplayName: String,
    onDismiss: () -> Unit,
    onSubmitReport: (reasonCategory: String, userComment: String) -> Unit
) {
    val reportCategories = listOf(
        "Спам и реклама",
        "Оскорбления и угрозы",
        "Неприемлемый контент (18+)",
        "Мошенничество / Фишинг",
        "Другое"
    )

    var selectedCategoryIndex by remember { mutableIntStateOf(0) }
    var userComment by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF5252).copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.ReportProblem,
                        contentDescription = null,
                        tint = Color(0xFFFF5252),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "Пожаловаться",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                    Text(
                        "Сообщение от: $senderDisplayName",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Quoted snippet of reported message
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(28.dp)
                                .background(Color(0xFFFF5252), RoundedCornerShape(2.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (messageText.isBlank()) "«Медиа/вложение»" else "«${messageText.take(90)}${if (messageText.length > 90) "..." else ""}»",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2
                        )
                    }
                }

                Text(
                    "Укажите причину нарушения:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // Selectable Category chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    reportCategories.forEachIndexed { index, category ->
                        val isSelected = selectedCategoryIndex == index
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedCategoryIndex = index },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) Color(0xFFFF5252).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) Color(0xFFFF5252) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = category,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected) Color(0xFFFF5252) else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (isSelected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal
                                )
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { selectedCategoryIndex = index },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = Color(0xFFFF5252)
                                    )
                                )
                            }
                        }
                    }
                }

                // Optional comment field
                OutlinedTextField(
                    value = userComment,
                    onValueChange = { userComment = it },
                    label = { Text("Комментарий (необязательно)") },
                    placeholder = { Text("Опишите подробности нарушения...") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    minLines = 2,
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFFFF5252),
                        focusedLabelColor = Color(0xFFFF5252)
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmitReport(reportCategories[selectedCategoryIndex], userComment.trim())
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Отправить жалобу", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Отмена")
            }
        }
    )
}

private fun hasInlineLocationPermission(context: android.content.Context): Boolean {
    return androidx.core.content.ContextCompat.checkSelfPermission(
        context,
        android.Manifest.permission.ACCESS_FINE_LOCATION
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
        androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
}

@android.annotation.SuppressLint("MissingPermission")
private fun readInlineDeviceLocation(context: android.content.Context): Pair<Double, Double>? {
    if (!hasInlineLocationPermission(context)) return null
    val manager = context.getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager
        ?: return null
    return try {
        val providers = listOf(
            android.location.LocationManager.GPS_PROVIDER,
            android.location.LocationManager.NETWORK_PROVIDER,
            android.location.LocationManager.PASSIVE_PROVIDER
        )
        val best = providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
        best?.let { it.latitude to it.longitude }
    } catch (_: SecurityException) {
        null
    } catch (_: Exception) {
        null
    }
}
