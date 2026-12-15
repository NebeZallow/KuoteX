package com.example.ui.attachments

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.Chat
import java.util.Locale

private val TabBgDark = Color(0xFF141519)
private val TabCardDark = Color(0xFF1E1F25)
private val TabAccent = Color(0xFF9E7BFF)

class AudioPreviewController(private val player: ExoPlayer) {
    var playingTrackId by mutableStateOf<String?>(null)
        private set

    fun currentPositionFraction(): Float {
        val dur = player.duration
        if (dur <= 0L) return 0f
        return (player.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    }

    fun isActivelyPlaying(): Boolean = player.isPlaying

    fun togglePlay(track: AudioTrackItem) {
        if (playingTrackId == track.id && player.isPlaying) {
            player.pause()
            playingTrackId = null
            return
        }
        runCatching {
            player.stop()
            player.setMediaItem(MediaItem.fromUri(Uri.parse(track.uri)))
            player.prepare()
            player.play()
            playingTrackId = track.id
        }
    }

    fun stop() {
        runCatching { player.stop() }
        playingTrackId = null
    }
}

@Composable
fun rememberAudioPreviewController(): AudioPreviewController {
    val context = LocalContext.current
    val player = remember(context) {
        ExoPlayer.Builder(context).build()
    }
    val controller = remember(player) { AudioPreviewController(player) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    controller.stop()
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    return controller
}

@Composable
fun ContactAttachmentTab(
    appChats: List<Chat>,
    onSendContact: (DeviceContactEntry) -> Unit,
    modifier: Modifier = Modifier,
    sheetState: AttachmentSheetUiState? = null
) {
    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var hasContactsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        )
    }
    var contacts by remember { mutableStateOf<List<DeviceContactEntry>>(emptyList()) }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
    }

    LaunchedEffect(hasContactsPermission, appChats) {
        contacts = AttachmentMediaRepository.loadContacts(context, appChats)
    }

    val filtered = remember(contacts, search) {
        val q = search.trim().lowercase(Locale.getDefault())
        if (q.isBlank()) contacts
        else contacts.filter {
            it.name.lowercase(Locale.getDefault()).contains(q) || it.phone.contains(q)
        }
    }

    val expandProgress = sheetState?.expandProgress ?: 1f
    val headerProgress = ((expandProgress - 0.15f) / 0.65f).coerceIn(0f, 1f)
    val topSafeInsetDp = sheetState?.topSafeInsetDp ?: 0.dp
    val bottomOverlayInsetDp = sheetState?.bottomCarouselInsetDp ?: 78.dp
    val titleAlpha = (1f - headerProgress * 1.6f).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TabBgDark)
            .then(sheetState?.contentNestedScrollModifier ?: Modifier)
            .testTag("contact_attachment_tab")
    ) {
        Spacer(Modifier.height(lerp(18.dp, topSafeInsetDp + 8.dp, headerProgress)))
        if (titleAlpha > 0.01f) {
            Text(
                text = "Контакты",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .height(lerp(34.dp, 0.dp, headerProgress))
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .graphicsLayer { alpha = titleAlpha }
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = lerp(14.dp, 12.dp, headerProgress), vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (headerProgress > 0.01f) {
                Surface(
                    shape = CircleShape,
                    color = TabCardDark,
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f * headerProgress)),
                    modifier = Modifier
                        .size(lerp(0.dp, 48.dp, headerProgress))
                        .graphicsLayer {
                            alpha = headerProgress
                            scaleX = 0.7f + 0.3f * headerProgress
                            scaleY = 0.7f + 0.3f * headerProgress
                        }
                        .clip(CircleShape)
                        .clickable(enabled = headerProgress >= 0.45f) {
                            sheetState?.onCollapseToPartial?.invoke()
                        }
                        .testTag("contact_fullscreen_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                }
                Spacer(Modifier.width(lerp(0.dp, 8.dp, headerProgress)))
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Поиск контактов", color = Color.White.copy(alpha = 0.45f)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.55f)) },
                trailingIcon = if (search.isNotEmpty()) {
                    {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Очистить", tint = Color.White.copy(alpha = 0.65f))
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TabCardDark,
                    unfocusedContainerColor = TabCardDark,
                    focusedBorderColor = Color.White.copy(alpha = 0.08f * headerProgress),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.08f * headerProgress),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.weight(1f)
            )
        }

        AnimatedVisibility(visible = !hasContactsPermission) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF23242F),
                border = BorderStroke(1.dp, TabAccent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .clickable { contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS) }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Contacts, contentDescription = null, tint = TabAccent)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Открыть контакты телефона",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text("Разрешить", color = TabAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = bottomOverlayInsetDp + 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { "${it.id}_${it.phone}" }) { contact ->
                val avatarColors = listOf(Color(0xFF3E95EA), Color(0xFFE6842A), Color(0xFF47B14A), Color(0xFF9E6BFF), Color(0xFFD95B96))
                val badgeColor = avatarColors[(contact.name.hashCode() and 0x7FFFFFFF) % avatarColors.size]

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TabCardDark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSendContact(contact) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(badgeColor),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!contact.avatarUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context).data(contact.avatarUrl).crossfade(true).build(),
                                    contentDescription = contact.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = contact.name.take(1).uppercase(),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(contact.name, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(contact.phone, color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
                        }
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.35f))
                    }
                }
            }
        }
    }
}

@Composable
fun MusicAttachmentTab(
    onSendTrack: (AudioTrackItem) -> Unit,
    modifier: Modifier = Modifier,
    sheetState: AttachmentSheetUiState? = null
) {
    val context = LocalContext.current
    val previewController = rememberAudioPreviewController()
    var search by remember { mutableStateOf("") }
    var profileMusic by remember { mutableStateOf<List<AudioTrackItem>>(emptyList()) }
    var sharedMusic by remember { mutableStateOf<List<AudioTrackItem>>(emptyList()) }
    var showAllShared by remember { mutableStateOf(false) }

    val audioPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var hasAudioPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, audioPerm) == PackageManager.PERMISSION_GRANTED)
    }
    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPerm = granted
    }
    val deviceAudioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val info = AttachmentMediaRepository.inspectPickedUri(context, uri)
            var title = info.name.substringBeforeLast('.').ifBlank { info.name }
            var artist = "Аудиофайл"
            var durationSec = 0
            val retriever = android.media.MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.takeIf { it.isNotBlank() }?.let { title = it }
                retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.takeIf { it.isNotBlank() }?.let { artist = it }
                val durMs = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                if (durMs > 0L) durationSec = (durMs / 1000L).toInt().coerceAtLeast(1)
            }
            runCatching { retriever.release() }
            previewController.stop()
            onSendTrack(
                AudioTrackItem(
                    id = "picked_${System.currentTimeMillis()}_${uri.hashCode()}",
                    title = title,
                    artist = artist,
                    durationSec = durationSec.coerceAtLeast(1),
                    uri = uri.toString(),
                    isSoundEffect = false
                )
            )
        }
    }

    LaunchedEffect(search, hasAudioPerm) {
        val (prof, shared) = AudioCatalogRepository.loadMusicCatalog(context, search)
        profileMusic = prof
        sharedMusic = shared
    }

    val expandProgress = sheetState?.expandProgress ?: 1f
    val headerProgress = ((expandProgress - 0.15f) / 0.65f).coerceIn(0f, 1f)
    val showFullscreenHeader = headerProgress >= 0.5f
    val topSafeInsetDp = sheetState?.topSafeInsetDp ?: 0.dp
    val bottomOverlayInsetDp = sheetState?.bottomCarouselInsetDp ?: 78.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TabBgDark)
            .then(sheetState?.contentNestedScrollModifier ?: Modifier)
            .testTag("music_attachment_tab")
    ) {
        Spacer(Modifier.height(lerp(18.dp, topSafeInsetDp + 8.dp, headerProgress)))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = lerp(14.dp, 12.dp, headerProgress), vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (headerProgress > 0.01f) {
                Surface(
                    shape = CircleShape,
                    color = TabCardDark,
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f * headerProgress)),
                    modifier = Modifier
                        .size(lerp(0.dp, 48.dp, headerProgress))
                        .graphicsLayer {
                            alpha = headerProgress
                            scaleX = 0.7f + 0.3f * headerProgress
                            scaleY = 0.7f + 0.3f * headerProgress
                        }
                        .clip(CircleShape)
                        .clickable(enabled = headerProgress >= 0.45f) {
                            sheetState?.onCollapseToPartial?.invoke()
                        }
                        .testTag("music_fullscreen_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                }
                Spacer(Modifier.width(lerp(0.dp, 8.dp, headerProgress)))
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Поиск музыки", color = Color.White.copy(alpha = 0.45f)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.55f)) },
                trailingIcon = if (search.isNotEmpty()) {
                    {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Очистить", tint = Color.White.copy(alpha = 0.65f))
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TabCardDark,
                    unfocusedContainerColor = TabCardDark,
                    focusedBorderColor = Color.White.copy(alpha = 0.08f * headerProgress),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.08f * headerProgress),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.weight(1f)
            )
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = TabCardDark,
            border = BorderStroke(1.dp, TabAccent.copy(alpha = 0.3f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { deviceAudioPickerLauncher.launch(arrayOf("audio/*")) }
                .testTag("music_pick_device_audio_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.AudioFile, contentDescription = null, tint = TabAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Выбрать аудиофайл с устройства",
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TabAccent)
            }
        }

        if (!hasAudioPerm) {
            Text(
                text = "+ Показать всю медиатеку устройства",
                color = TabAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .padding(horizontal = 18.dp, vertical = 4.dp)
                    .clickable { audioPermLauncher.launch(audioPerm) }
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = bottomOverlayInsetDp + 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (profileMusic.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = TabCardDark,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Музыка в профиле", color = TabAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(8.dp))
                            profileMusic.forEachIndexed { idx, track ->
                                AudioTrackRow(
                                    track = track,
                                    isPlaying = previewController.playingTrackId == track.id,
                                    onPlayToggle = { previewController.togglePlay(track) },
                                    onSend = {
                                        previewController.stop()
                                        onSendTrack(track)
                                    }
                                )
                                if (idx < profileMusic.lastIndex) {
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                                }
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TabCardDark,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Общая музыка", color = TabAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        val showFullShared = showFullscreenHeader || showAllShared || search.isNotBlank()
                        val visibleShared = if (showFullShared) sharedMusic else sharedMusic.take(3)
                        visibleShared.forEachIndexed { idx, track ->
                            AudioTrackRow(
                                track = track,
                                isPlaying = previewController.playingTrackId == track.id,
                                onPlayToggle = { previewController.togglePlay(track) },
                                onSend = {
                                    previewController.stop()
                                    onSendTrack(track)
                                }
                            )
                            if (idx < visibleShared.lastIndex) {
                                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                            }
                        }
                        if (!showFullShared && sharedMusic.size > 3) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showAllShared = true }
                                    .padding(top = 12.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = TabAccent)
                                Spacer(Modifier.width(12.dp))
                                Text("Показать больше", color = TabAccent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SoundsAttachmentTab(
    onSendSound: (AudioTrackItem) -> Unit,
    modifier: Modifier = Modifier,
    sheetState: AttachmentSheetUiState? = null
) {
    val context = LocalContext.current
    val previewController = rememberAudioPreviewController()
    var search by remember { mutableStateOf("") }
    var sounds by remember { mutableStateOf<List<AudioTrackItem>>(emptyList()) }

    LaunchedEffect(search) {
        sounds = AudioCatalogRepository.loadSounds(context, search)
    }

    val expandProgress = sheetState?.expandProgress ?: 1f
    val headerProgress = ((expandProgress - 0.15f) / 0.65f).coerceIn(0f, 1f)
    val topSafeInsetDp = sheetState?.topSafeInsetDp ?: 0.dp
    val bottomOverlayInsetDp = sheetState?.bottomCarouselInsetDp ?: 78.dp
    val titleAlpha = (1f - headerProgress * 1.6f).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TabBgDark)
            .then(sheetState?.contentNestedScrollModifier ?: Modifier)
            .testTag("sounds_attachment_tab")
    ) {
        Spacer(Modifier.height(lerp(18.dp, topSafeInsetDp + 8.dp, headerProgress)))
        if (titleAlpha > 0.01f) {
            Text(
                text = "Sounds (@sounds)",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .height(lerp(34.dp, 0.dp, headerProgress))
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .graphicsLayer { alpha = titleAlpha }
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = lerp(14.dp, 12.dp, headerProgress), vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (headerProgress > 0.01f) {
                Surface(
                    shape = CircleShape,
                    color = TabCardDark,
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f * headerProgress)),
                    modifier = Modifier
                        .size(lerp(0.dp, 48.dp, headerProgress))
                        .graphicsLayer {
                            alpha = headerProgress
                            scaleX = 0.7f + 0.3f * headerProgress
                            scaleY = 0.7f + 0.3f * headerProgress
                        }
                        .clip(CircleShape)
                        .clickable(enabled = headerProgress >= 0.45f) {
                            sheetState?.onCollapseToPartial?.invoke()
                        }
                        .testTag("sounds_fullscreen_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                }
                Spacer(Modifier.width(lerp(0.dp, 8.dp, headerProgress)))
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Поиск звуковых эффектов...", color = Color.White.copy(alpha = 0.45f)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.55f)) },
                trailingIcon = if (search.isNotEmpty()) {
                    {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Очистить", tint = Color.White.copy(alpha = 0.65f))
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = TabCardDark,
                    unfocusedContainerColor = TabCardDark,
                    focusedBorderColor = Color.White.copy(alpha = 0.08f * headerProgress),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.08f * headerProgress),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.weight(1f)
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = bottomOverlayInsetDp + 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sounds, key = { it.id }) { sound ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = TabCardDark,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AudioTrackRow(
                        track = sound,
                        isPlaying = previewController.playingTrackId == sound.id,
                        onPlayToggle = { previewController.togglePlay(sound) },
                        onSend = {
                            previewController.stop()
                            onSendSound(sound)
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioTrackRow(
    track: AudioTrackItem,
    isPlaying: Boolean,
    onPlayToggle: () -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onSend)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(44.dp)) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(TabAccent)
                    .clickable(onClick = onPlayToggle),
                contentAlignment = Alignment.Center
            ) {
                if (!track.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context).data(track.coverUrl).crossfade(true).build(),
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        alpha = 0.55f,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Пауза" else "Прослушать",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(TabAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.ArrowDownward, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${track.artist} • ${track.formattedDuration()}",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onSend, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.Send, contentDescription = "Отправить трек", tint = TabAccent, modifier = Modifier.size(18.dp))
        }
    }
}
