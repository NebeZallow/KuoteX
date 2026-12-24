package com.example.ui.audio

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch

/**
 * Telegram-style "Выбор звука" modal sheet allowing the user to search device audio,
 * preview tracks, inspect embedded album covers, and add tracks to their profile playlist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceAudioPickerSheet(
    existingTrackIds: Set<String>,
    existingLocalUris: Set<String>,
    onAddTrack: (ProfilePlaylistTrack) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var searchQuery by remember { mutableStateOf("") }
    var deviceTracks by remember { mutableStateOf<List<ProfilePlaylistTrack>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var hasPermission by remember {
        mutableStateOf(AudioArtworkLoader.hasDeviceAudioPermission(context))
    }

    // Isolated lightweight preview player inside the picker
    var previewingId by remember { mutableStateOf<String?>(null) }
    var previewPlayer by remember { mutableStateOf<ExoPlayer?>(null) }

    fun stopPreview() {
        previewPlayer?.let { p ->
            runCatching {
                p.stop()
                p.release()
            }
        }
        previewPlayer = null
        previewingId = null
        ActiveAudioCoordinator.release("device_audio_picker_preview")
    }

    fun togglePreview(track: ProfilePlaylistTrack) {
        if (previewingId == track.id) {
            stopPreview()
            return
        }
        stopPreview()
        val uriStr = track.localUri.ifBlank { track.sourceUrl }
        val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return
        ActiveAudioCoordinator.claim("device_audio_picker_preview") { stopPreview() }
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val exo = ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(attrs, true)
            setMediaItem(MediaItem.fromUri(uri))
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        previewingId = null
                    }
                }
            })
            prepare()
            playWhenReady = true
        }
        previewPlayer = exo
        previewingId = track.id
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    val safPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            var addedCount = 0
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val track = AudioArtworkLoader.extractTrackFromPickedUri(context, uri)
                onAddTrack(track)
                addedCount++
            }
            if (addedCount > 0) {
                stopPreview()
                onDismiss()
            }
        }
    }

    LaunchedEffect(hasPermission, searchQuery) {
        if (!hasPermission) {
            deviceTracks = emptyList()
            return@LaunchedEffect
        }
        isLoading = true
        deviceTracks = AudioArtworkLoader.loadDeviceAudioTracks(context, searchQuery)
        isLoading = false
    }

    val sheetBg = Color(0xFF1B1F2E)
    val cardBg = Color(0xFF252A3C)
    val accentBlue = Color(0xFF6EA0FF)
    val badgeBlue = Color(0xFF7B8FE8)

    ModalBottomSheet(
        onDismissRequest = {
            stopPreview()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = Color.White,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.24f)) },
        modifier = Modifier.testTag("device_audio_picker_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Выбор звука",
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { safPickerLauncher.launch(arrayOf("audio/*")) },
                    modifier = Modifier.testTag("device_picker_saf_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AudioFile,
                        contentDescription = "Выбрать аудиофайл",
                        tint = accentBlue
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Rounded pill search bar
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = cardBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.50f),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Поиск",
                                color = Color.White.copy(alpha = 0.45f),
                                fontSize = 16.sp
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                            cursorBrush = SolidColor(accentBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("device_audio_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.testTag("device_audio_search_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Очистить поиск",
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Device music card section
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cardBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Музыка на устройстве",
                            color = accentBlue,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (hasPermission && deviceTracks.isNotEmpty()) {
                            Text(
                                text = "${deviceTracks.size}",
                                color = Color.White.copy(alpha = 0.42f),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                    }

                    when {
                        !hasPermission -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = badgeBlue.copy(alpha = 0.18f),
                                    modifier = Modifier.size(64.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Filled.MusicNote,
                                            contentDescription = null,
                                            tint = accentBlue,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Откройте доступ к музыке на устройстве, чтобы добавлять треки с обложками в плейлист.",
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 14.sp
                                )
                                Spacer(Modifier.height(16.dp))
                                Button(
                                    onClick = {
                                        permLauncher.launch(AudioArtworkLoader.requiredDeviceAudioPermission())
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = accentBlue),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("device_audio_grant_permission")
                                ) {
                                    Text("Разрешить доступ", fontWeight = FontWeight.SemiBold, color = Color(0xFF0E1420))
                                }
                                Spacer(Modifier.height(8.dp))
                                TextButton(
                                    onClick = { safPickerLauncher.launch(arrayOf("audio/*")) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("device_audio_open_documents")
                                ) {
                                    Text("Выбрать файл вручную", color = accentBlue)
                                }
                            }
                        }

                        isLoading -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = accentBlue, strokeWidth = 2.5.dp)
                            }
                        }

                        deviceTracks.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.35f),
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = if (searchQuery.isNotBlank()) "Треки не найдены" else "На устройстве нет аудиофайлов",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 14.5.sp
                                )
                                Spacer(Modifier.height(12.dp))
                                TextButton(
                                    onClick = { safPickerLauncher.launch(arrayOf("audio/*")) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Выбрать файл вручную", color = accentBlue)
                                }
                            }
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 14.dp)
                            ) {
                                itemsIndexed(
                                    items = deviceTracks,
                                    key = { _, item -> item.id }
                                ) { idx, track ->
                                    val isAdded = track.id in existingTrackIds ||
                                        (track.localUri.isNotBlank() && track.localUri in existingLocalUris)
                                    DeviceAudioTrackRow(
                                        track = track,
                                        isPlaying = previewingId == track.id,
                                        isAdded = isAdded,
                                        badgeBlue = badgeBlue,
                                        accentBlue = accentBlue,
                                        onPlayToggle = { togglePreview(track) },
                                        onSelect = {
                                            if (isAdded) {
                                                Toast.makeText(context, "Трек уже в плейлисте", Toast.LENGTH_SHORT).show()
                                                return@DeviceAudioTrackRow
                                            }
                                            scope.launch {
                                                val resolvedArt = AudioArtworkLoader.resolveAndCacheArtworkForUri(
                                                    context = context,
                                                    keySeed = track.id,
                                                    localUri = track.localUri.takeIf { it.isNotBlank() },
                                                    existingArtworkUri = track.artworkUri
                                                )
                                                val finalTrack = if (!resolvedArt.isNullOrBlank()) {
                                                    track.copy(artworkUri = resolvedArt)
                                                } else track
                                                onAddTrack(finalTrack)
                                                stopPreview()
                                                onDismiss()
                                            }
                                        }
                                    )
                                    if (idx < deviceTracks.lastIndex) {
                                        HorizontalDivider(
                                            color = Color.White.copy(alpha = 0.06f),
                                            modifier = Modifier.padding(start = 74.dp, end = 16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun DeviceAudioTrackRow(
    track: ProfilePlaylistTrack,
    isPlaying: Boolean,
    isAdded: Boolean,
    badgeBlue: Color,
    accentBlue: Color,
    onPlayToggle: () -> Unit,
    onSelect: () -> Unit
) {
    val context = LocalContext.current
    var resolvedArtwork by remember(track.id, track.artworkUri) { mutableStateOf(track.artworkUri) }

    LaunchedEffect(track.id, track.localUri) {
        if (resolvedArtwork.isNullOrBlank() || resolvedArtwork?.startsWith("content://media/") == true) {
            val cached = AudioArtworkLoader.resolveAndCacheArtworkForUri(
                context = context,
                keySeed = track.id,
                localUri = track.localUri.takeIf { it.isNotBlank() },
                existingArtworkUri = track.artworkUri
            )
            if (!cached.isNullOrBlank()) {
                resolvedArtwork = cached
            }
        }
    }

    val subtitle = buildString {
        append(track.displayArtist)
        if (track.durationMs > 0L) {
            append(" • ")
            append(formatAudioTrackTimer(track.durationMs))
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 7.dp)
            .testTag("device_track_row_${track.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(46.dp)
                .clip(CircleShape)
                .background(badgeBlue)
                .clickable(onClick = onPlayToggle)
                .testTag("device_track_play_${track.id}"),
            contentAlignment = Alignment.Center
        ) {
            if (!resolvedArtwork.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(resolvedArtwork)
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
                contentDescription = if (isPlaying) "Пауза" else "Прослушать",
                tint = Color.White,
                modifier = Modifier.size(23.dp)
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.displayTitle,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.56f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isAdded) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Уже добавлен",
                tint = accentBlue,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(20.dp)
            )
        }
    }
}
