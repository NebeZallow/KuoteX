package com.example.ui.audio

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch

/**
 * Expanded dark Telegram-style popup audio player & profile playlist modal sheet.
 * - Shows tracks added to the user's profile playlist with album art and drag-to-reorder handles.
 * - Top-right "+" opens the device audio picker ("Выбор звука") to add songs with covers.
 * - Top-right magnifying glass expands smoothly into a live search bar.
 * - Bottom-right mode button opens the 4-mode popup menu and changes its icon to match the mode.
 * - Bottom-left "⋮" button opens the track action menu (Forward, Share, Save, Remove from Profile).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompactAudioPlayerSheet(
    controller: ChatAudioPlayerController,
    onDismiss: () -> Unit,
    onOpenMenu: (ChatAudioItem) -> Unit = {},
    accountId: String? = null,
    onForwardTrack: ((ChatAudioItem) -> Unit)? = null,
    onShowInChat: ((ChatAudioItem) -> Unit)? = null,
    canForwardItem: (ChatAudioItem) -> Boolean = { true },
    showJumpToChat: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by controller.state.collectAsStateWithLifecycle()
    val profileTracks by ProfilePlaylistStore.tracks.collectAsStateWithLifecycle()

    LaunchedEffect(accountId) {
        ProfilePlaylistStore.ensureLoaded(context, accountId)
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDevicePicker by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showModeMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(isSearchExpanded) {
        if (isSearchExpanded) {
            kotlinx.coroutines.delay(60L)
            runCatching {
                searchFocusRequester.requestFocus()
                keyboardController?.show()
            }
        } else {
            searchQuery = ""
            keyboardController?.hide()
        }
    }

    BackHandler(enabled = isSearchExpanded) {
        isSearchExpanded = false
    }

    val active = state.activeItem ?: profileTracks.firstOrNull()?.toChatAudioItem()
    val activeArtwork = active?.let { state.artworkUris[it.messageId] ?: it.artworkUri }

    // Trigger background cover art lookup for active track
    LaunchedEffect(active?.messageId, active?.localUri) {
        if (active != null && !active.isVoiceNote) {
            controller.resolveArtworkIfNeeded(active)
        }
    }

    val filteredTracks = remember(profileTracks, searchQuery) {
        filterPlaylistTracks(profileTracks, searchQuery)
    }
    val profilePlaylistItems = remember(profileTracks) {
        profileTracks.map { it.toChatAudioItem() }
    }

    // Drag-to-reorder state
    var draggingTrackId by remember { mutableStateOf<String?>(null) }
    var dragAccumulatedY by remember { mutableFloatStateOf(0f) }
    val rowHeightPx = with(LocalDensity.current) { 64.dp.toPx() }

    var isScrubbing by remember(active?.messageId) { mutableStateOf(false) }
    var scrubFraction by remember(active?.messageId) { mutableFloatStateOf(0f) }

    val isActivePlayingThis = active != null && state.activeMessageId == active.messageId
    val durationMs = if (isActivePlayingThis) {
        state.durationMs.coerceAtLeast(active?.durationMs ?: 0L)
    } else {
        active?.durationMs ?: 0L
    }
    val displayedFraction = when {
        isScrubbing -> scrubFraction
        isActivePlayingThis -> state.progress.coerceIn(0f, 1f)
        else -> 0f
    }
    val displayedPosMs = when {
        isScrubbing && durationMs > 0L -> (durationMs * scrubFraction).toLong()
        isActivePlayingThis -> state.positionMs
        else -> 0L
    }

    val sheetBg = Color(0xFF1B1F2E)
    val cardBg = Color(0xFF252A3C)
    val menuBg = Color(0xFF262B3E)
    val accentBlue = Color(0xFF6EA0FF)
    val badgeBlue = Color(0xFF7B8FE8)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = Color.White,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.24f)) },
        modifier = Modifier.testTag("compact_audio_player_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 660.dp)
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Header: "Ваш плейлист" + "+" + "🔍" OR expanded search input
            AnimatedContent(
                targetState = isSearchExpanded,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "playlist_header_search",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
            ) { searching ->
                if (!searching) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ваш плейлист",
                            color = Color.White,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 4.dp)
                        )
                        IconButton(
                            onClick = { showDevicePicker = true },
                            modifier = Modifier.testTag("playlist_add_track_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Добавить музыку с устройства",
                                tint = Color.White.copy(alpha = 0.90f),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        IconButton(
                            onClick = { isSearchExpanded = true },
                            modifier = Modifier.testTag("playlist_search_toggle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "Поиск в плейлисте",
                                tint = Color.White.copy(alpha = 0.90f),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { isSearchExpanded = false },
                            modifier = Modifier.testTag("playlist_search_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Закрыть поиск",
                                tint = Color.White.copy(alpha = 0.85f)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Поиск",
                                    color = Color.White.copy(alpha = 0.45f),
                                    fontSize = 18.sp
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                                cursorBrush = SolidColor(accentBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                                    .testTag("playlist_search_input")
                            )
                        }
                        IconButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) searchQuery = "" else isSearchExpanded = false
                            },
                            modifier = Modifier.testTag("playlist_search_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = if (searchQuery.isNotEmpty()) "Очистить" else "Закрыть поиск",
                                tint = Color.White.copy(alpha = 0.72f)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Playlist card section
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cardBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(min = 120.dp, max = 360.dp)
                    .padding(horizontal = 14.dp)
                    .testTag("playlist_tracks_card")
            ) {
                when {
                    profileTracks.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.36f),
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "В профиле пока нет музыки",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.height(10.dp))
                            TextButton(
                                onClick = { showDevicePicker = true },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("playlist_empty_add_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    tint = accentBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Добавить с устройства", color = accentBlue, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    filteredTracks.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Ничего не найдено",
                                color = Color.White.copy(alpha = 0.56f),
                                fontSize = 14.5.sp
                            )
                        }
                    }

                    else -> {
                        val canReorder = searchQuery.isBlank()
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            itemsIndexed(
                                items = filteredTracks,
                                key = { _, track -> track.id }
                            ) { idx, track ->
                                val item = remember(track) { track.toChatAudioItem() }
                                val isCurrentTrack = state.activeMessageId == item.messageId
                                val isPlayingThis = isCurrentTrack && state.isPlaying
                                val isDragging = draggingTrackId == track.id
                                val trackArtwork = state.artworkUris[item.messageId] ?: track.artworkUri

                                LaunchedEffect(track.id, track.localUri) {
                                    if (trackArtwork.isNullOrBlank() || trackArtwork.startsWith("content://media/")) {
                                        controller.resolveArtworkIfNeeded(item)
                                    }
                                }

                                val handleDragModifier = if (canReorder) {
                                    Modifier.pointerInput(track.id, profileTracks.size) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingTrackId = track.id
                                                dragAccumulatedY = 0f
                                            },
                                            onDragEnd = {
                                                draggingTrackId = null
                                                dragAccumulatedY = 0f
                                            },
                                            onDragCancel = {
                                                draggingTrackId = null
                                                dragAccumulatedY = 0f
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                dragAccumulatedY += dragAmount.y
                                                val currentList = ProfilePlaylistStore.tracks.value
                                                val currentIndex = currentList.indexOfFirst { it.id == track.id }
                                                if (currentIndex >= 0) {
                                                    val steps = (dragAccumulatedY / rowHeightPx).toInt()
                                                    if (steps != 0) {
                                                        val targetIndex = (currentIndex + steps)
                                                            .coerceIn(0, currentList.lastIndex)
                                                        if (targetIndex != currentIndex) {
                                                            ProfilePlaylistStore.moveTrack(
                                                                context,
                                                                accountId,
                                                                currentIndex,
                                                                targetIndex
                                                            )
                                                            val updatedItems = ProfilePlaylistStore.tracks.value.map { it.toChatAudioItem() }
                                                            if (state.activeItem?.messageId?.startsWith("profile_") == true) {
                                                                controller.updatePlaylist(updatedItems)
                                                            }
                                                            dragAccumulatedY -= (targetIndex - currentIndex) * rowHeightPx
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                    }
                                } else Modifier

                                PlaylistTrackRow(
                                    track = track,
                                    artworkUri = trackArtwork,
                                    isCurrent = isCurrentTrack,
                                    isPlaying = isPlayingThis,
                                    isDragging = isDragging,
                                    dragTranslationY = if (isDragging) dragAccumulatedY else 0f,
                                    badgeBlue = badgeBlue,
                                    accentBlue = accentBlue,
                                    showDragHandle = canReorder,
                                    dragHandleModifier = handleDragModifier,
                                    onClick = {
                                        controller.playOrToggle(item, profilePlaylistItems)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Divider subtly separating playlist card from player dock
            HorizontalDivider(
                color = Color.White.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            // Bottom player dock (title/artist + cover thumbnail | slider + timers | 5 controls)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 14.dp, bottom = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = active?.displayTitle ?: "Выберите трек",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("audio_sheet_active_title")
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = active?.displayArtist ?: "Плейлист профиля",
                            color = Color.White.copy(alpha = 0.56f),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Rounded-square album art thumbnail on the right
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cardBg,
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("audio_sheet_album_art")
                    ) {
                        if (!activeArtwork.isNullOrBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(activeArtwork)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = active?.displayTitle ?: "Обложка",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = accentBlue.copy(alpha = 0.72f),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Seek slider
                Slider(
                    value = displayedFraction,
                    onValueChange = { value ->
                        if (isActivePlayingThis && durationMs > 0L) {
                            isScrubbing = true
                            scrubFraction = value
                        }
                    },
                    onValueChangeFinished = {
                        if (isScrubbing) {
                            controller.seekToFraction(scrubFraction)
                            isScrubbing = false
                        }
                    },
                    enabled = active != null && durationMs > 0L,
                    colors = SliderDefaults.colors(
                        thumbColor = badgeBlue,
                        activeTrackColor = badgeBlue,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audio_sheet_slider")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatAudioTrackTimer(displayedPosMs),
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 12.sp
                    )
                    Text(
                        text = if (durationMs > 0L) formatAudioTrackTimer(durationMs) else "0:00",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(10.dp))

                // 5-control bottom bar:
                // Left: More ("⋮") action menu | Prev | Play/Pause | Next | Right: Playback Mode (changes icon!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Bottom-left: More actions menu ("⋮")
                    Box {
                        IconButton(
                            onClick = { if (active != null) showMoreMenu = true },
                            enabled = active != null,
                            modifier = Modifier.testTag("audio_sheet_more")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "Действия с треком",
                                tint = if (active != null) Color.White.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.30f),
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        if (active != null) {
                            val isInProfile = ProfilePlaylistStore.containsAudioItem(active)
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false },
                                offset = DpOffset(0.dp, (-6).dp),
                                containerColor = menuBg,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .widthIn(min = 216.dp)
                                    .testTag("audio_sheet_more_menu")
                            ) {
                                if (onForwardTrack != null && canForwardItem(active)) {
                                    DropdownMenuItem(
                                        text = { Text("Переслать", color = Color.White, fontSize = 15.sp) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.Forward,
                                                contentDescription = null,
                                                tint = Color.White.copy(alpha = 0.86f)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            onForwardTrack(active)
                                        },
                                        modifier = Modifier.testTag("audio_more_forward")
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Поделиться", color = Color.White, fontSize = 15.sp) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Share,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.86f)
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        scope.launch {
                                            val ok = shareAudioFile(context.applicationContext, active)
                                            if (!ok) {
                                                Toast.makeText(context, "Не удалось поделиться аудио", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("audio_more_share")
                                )
                                DropdownMenuItem(
                                    text = { Text("Сохранить в Музыку", color = Color.White, fontSize = 15.sp) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.LibraryMusic,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.86f)
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        scope.launch {
                                            val ok = saveAudioToMusic(context.applicationContext, active)
                                            Toast.makeText(
                                                context,
                                                if (ok) "Сохранено в Музыку/KuoteX" else "Не удалось сохранить аудио",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier.testTag("audio_more_save")
                                )
                                if (showJumpToChat && !active.messageId.startsWith("profile_") && onShowInChat != null) {
                                    DropdownMenuItem(
                                        text = { Text("Показать в чате", color = Color.White, fontSize = 15.sp) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.ChatBubbleOutline,
                                                contentDescription = null,
                                                tint = Color.White.copy(alpha = 0.86f)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            onShowInChat(active)
                                        },
                                        modifier = Modifier.testTag("audio_more_show_in_chat")
                                    )
                                }
                                if (isInProfile) {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                    DropdownMenuItem(
                                        text = { Text("Удалить из профиля", color = Color(0xFFFF6B6B), fontSize = 15.sp) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = null,
                                                tint = Color(0xFFFF6B6B)
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            ProfilePlaylistStore.removeTrack(context, accountId, active.messageId)
                                            val updatedItems = ProfilePlaylistStore.tracks.value.map { it.toChatAudioItem() }
                                            if (state.activeMessageId == active.messageId) {
                                                if (updatedItems.isNotEmpty()) {
                                                    controller.playOrToggle(updatedItems.first(), updatedItems)
                                                } else {
                                                    controller.stop()
                                                }
                                            }
                                            Toast.makeText(context, "Удалено из профиля", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.testTag("audio_more_remove_profile")
                                    )
                                } else if (!active.isVoiceNote) {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                    DropdownMenuItem(
                                        text = { Text("Добавить в профиль", color = accentBlue, fontSize = 15.sp) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.PlaylistAdd,
                                                contentDescription = null,
                                                tint = accentBlue
                                            )
                                        },
                                        onClick = {
                                            showMoreMenu = false
                                            val newTrack = ProfilePlaylistTrack.fromChatAudioItem(active)
                                            val added = ProfilePlaylistStore.addTrack(context, accountId, newTrack)
                                            Toast.makeText(
                                                context,
                                                if (added) "Добавлено в профиль" else "Трек уже в профиле",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        modifier = Modifier.testTag("audio_more_add_profile")
                                    )
                                }
                            }
                        }
                    }

                    // Previous
                    IconButton(
                        onClick = controller::skipPrevious,
                        enabled = active != null && (state.canSkipPlaylist || state.positionMs > 3000L),
                        modifier = Modifier.testTag("audio_sheet_prev")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = "Предыдущий трек",
                            tint = if (active != null && (state.canSkipPlaylist || state.positionMs > 3000L)) Color.White else Color.White.copy(alpha = 0.30f),
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    // Play / Pause
                    IconButton(
                        onClick = {
                            if (active != null) {
                                if (isActivePlayingThis) {
                                    controller.togglePlayPause()
                                } else {
                                    controller.playOrToggle(active, profilePlaylistItems.ifEmpty { listOf(active) })
                                }
                            }
                        },
                        enabled = active != null,
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("audio_sheet_play_pause")
                    ) {
                        if (isActivePlayingThis && state.isBuffering && state.positionMs == 0L) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(26.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (isActivePlayingThis && state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isActivePlayingThis && state.isPlaying) "Пауза" else "Воспроизвести",
                                tint = if (active != null) Color.White else Color.White.copy(alpha = 0.30f),
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }

                    // Next
                    IconButton(
                        onClick = controller::skipNext,
                        enabled = active != null && state.canSkipPlaylist,
                        modifier = Modifier.testTag("audio_sheet_next")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = "Следующий трек",
                            tint = if (active != null && state.canSkipPlaylist) Color.White else Color.White.copy(alpha = 0.30f),
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    // Bottom-right: Playback mode button (icon changes dynamically when mode is selected!)
                    Box {
                        val modeIcon = playbackModeIcon(state.playbackMode)
                        val isModeActive = state.playbackMode != AudioPlaybackMode.NORMAL
                        IconButton(
                            onClick = { showModeMenu = true },
                            modifier = Modifier.testTag("audio_sheet_mode_button")
                        ) {
                            Icon(
                                imageVector = modeIcon,
                                contentDescription = playbackModeLabel(state.playbackMode),
                                tint = if (isModeActive) accentBlue else Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(25.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showModeMenu,
                            onDismissRequest = { showModeMenu = false },
                            offset = DpOffset(0.dp, (-6).dp),
                            containerColor = menuBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .widthIn(min = 216.dp)
                                .testTag("audio_sheet_mode_menu")
                        ) {
                            PlaybackModeMenuItem(
                                mode = AudioPlaybackMode.REPEAT_ONE,
                                currentMode = state.playbackMode,
                                accentBlue = accentBlue,
                                testTag = "audio_mode_repeat_one",
                                onSelect = {
                                    showModeMenu = false
                                    controller.setPlaybackMode(
                                        if (state.playbackMode == AudioPlaybackMode.REPEAT_ONE) AudioPlaybackMode.NORMAL
                                        else AudioPlaybackMode.REPEAT_ONE
                                    )
                                }
                            )
                            PlaybackModeMenuItem(
                                mode = AudioPlaybackMode.REPEAT_ALL,
                                currentMode = state.playbackMode,
                                accentBlue = accentBlue,
                                testTag = "audio_mode_repeat_all",
                                onSelect = {
                                    showModeMenu = false
                                    controller.setPlaybackMode(
                                        if (state.playbackMode == AudioPlaybackMode.REPEAT_ALL) AudioPlaybackMode.NORMAL
                                        else AudioPlaybackMode.REPEAT_ALL
                                    )
                                }
                            )
                            PlaybackModeMenuItem(
                                mode = AudioPlaybackMode.SHUFFLE,
                                currentMode = state.playbackMode,
                                accentBlue = accentBlue,
                                testTag = "audio_mode_shuffle",
                                onSelect = {
                                    showModeMenu = false
                                    controller.setPlaybackMode(
                                        if (state.playbackMode == AudioPlaybackMode.SHUFFLE) AudioPlaybackMode.NORMAL
                                        else AudioPlaybackMode.SHUFFLE
                                    )
                                }
                            )
                            PlaybackModeMenuItem(
                                mode = AudioPlaybackMode.REVERSE,
                                currentMode = state.playbackMode,
                                accentBlue = accentBlue,
                                testTag = "audio_mode_reverse",
                                onSelect = {
                                    showModeMenu = false
                                    controller.setPlaybackMode(
                                        if (state.playbackMode == AudioPlaybackMode.REVERSE) AudioPlaybackMode.NORMAL
                                        else AudioPlaybackMode.REVERSE
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDevicePicker) {
        val existingIds = remember(profileTracks) { profileTracks.mapTo(hashSetOf()) { it.id } }
        val existingUris = remember(profileTracks) {
            profileTracks.mapNotNullTo(hashSetOf()) { it.localUri.takeIf { u -> u.isNotBlank() } }
        }
        DeviceAudioPickerSheet(
            existingTrackIds = existingIds,
            existingLocalUris = existingUris,
            onAddTrack = { track ->
                val added = ProfilePlaylistStore.addTrack(context, accountId, track)
                val updatedItems = ProfilePlaylistStore.tracks.value.map { it.toChatAudioItem() }
                if (state.activeItem == null || state.activeItem?.messageId?.startsWith("profile_") == true) {
                    controller.updatePlaylist(updatedItems)
                }
                Toast.makeText(
                    context,
                    if (added) "Добавлено в плейлист" else "Трек уже в плейлисте",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismiss = { showDevicePicker = false }
        )
    }
}

private fun playbackModeIcon(mode: AudioPlaybackMode): ImageVector = when (mode) {
    AudioPlaybackMode.REPEAT_ONE -> Icons.Filled.RepeatOne
    AudioPlaybackMode.REPEAT_ALL -> Icons.Filled.Repeat
    AudioPlaybackMode.SHUFFLE -> Icons.Filled.Shuffle
    AudioPlaybackMode.REVERSE -> Icons.Filled.SwapVert
    AudioPlaybackMode.NORMAL -> Icons.Filled.Repeat
}

private fun playbackModeLabel(mode: AudioPlaybackMode): String = when (mode) {
    AudioPlaybackMode.REPEAT_ONE -> "Зациклить трек"
    AudioPlaybackMode.REPEAT_ALL -> "Зациклить список"
    AudioPlaybackMode.SHUFFLE -> "Случайный порядок"
    AudioPlaybackMode.REVERSE -> "Обратный порядок"
    AudioPlaybackMode.NORMAL -> "Обычный порядок"
}

@Composable
private fun PlaybackModeMenuItem(
    mode: AudioPlaybackMode,
    currentMode: AudioPlaybackMode,
    accentBlue: Color,
    testTag: String,
    onSelect: () -> Unit
) {
    val selected = mode == currentMode
    val tint = if (selected) accentBlue else Color.White
    DropdownMenuItem(
        text = {
            Text(
                text = playbackModeLabel(mode),
                color = tint,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
        },
        leadingIcon = {
            Icon(
                imageVector = playbackModeIcon(mode),
                contentDescription = null,
                tint = if (selected) accentBlue else Color.White.copy(alpha = 0.85f)
            )
        },
        onClick = onSelect,
        modifier = Modifier.testTag(testTag)
    )
}

@Composable
private fun PlaylistTrackRow(
    track: ProfilePlaylistTrack,
    artworkUri: String?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isDragging: Boolean,
    dragTranslationY: Float,
    badgeBlue: Color,
    accentBlue: Color,
    showDragHandle: Boolean,
    dragHandleModifier: Modifier,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 4f else 0f)
            .graphicsLayer {
                translationY = dragTranslationY
                scaleX = if (isDragging) 1.02f else 1f
                scaleY = if (isDragging) 1.02f else 1f
                shadowElevation = if (isDragging) 8f else 0f
            }
            .background(if (isDragging) Color(0xFF2F354C) else Color.Transparent)
            .heightIn(min = 60.dp)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 6.dp, top = 7.dp, bottom = 7.dp)
            .testTag("playlist_track_row_${track.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(46.dp)) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(badgeBlue),
                contentAlignment = Alignment.Center
            ) {
                if (!artworkUri.isNullOrBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(artworkUri)
                            .crossfade(true)
                            .build(),
                        contentDescription = track.displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.34f))
                    )
                }
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (!track.isCached) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(Color(0xFF252A3C))
                        .padding(1.5.dp)
                        .clip(CircleShape)
                        .background(badgeBlue),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDownward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.displayTitle,
                color = if (isCurrent) accentBlue else Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = track.displayArtist,
                color = Color.White.copy(alpha = 0.56f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (showDragHandle) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(48.dp)
                    .then(dragHandleModifier)
                    .testTag("playlist_drag_handle_${track.id}"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(Color.White.copy(alpha = 0.42f))
                    )
                    Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(Color.White.copy(alpha = 0.42f))
                    )
                }
            }
        }
    }
}
