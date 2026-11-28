package com.example.ui.attachments

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SheetDarkBg = Color(0xFF141519)
private val SheetCardBg = Color(0xFF1E1F26)
private val GlassPillBg = Color(0xFF20222A).copy(alpha = 0.94f)
private val AccentViolet = Color(0xFF9E7BFF)

private data class GalleryAlbumSummary(
    val name: String,
    val count: Int,
    val coverUri: String?
)

@Composable
fun GalleryAttachmentTab(
    onSendMediaUris: (uris: List<Uri>, caption: String, isHd: Boolean) -> Unit,
    onCameraPhotoUriReady: (Uri) -> Unit,
    modifier: Modifier = Modifier,
    sheetState: AttachmentSheetUiState? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var accessLevel by remember { mutableStateOf(AttachmentMediaRepository.getGalleryAccessLevel(context)) }
    var reloadCounter by remember { mutableIntStateOf(0) }
    var permissionPromptedOnce by rememberSaveable { mutableStateOf(false) }

    var galleryItems by remember { mutableStateOf<List<DeviceGalleryItem>>(emptyList()) }
    var selectedAlbum by remember { mutableStateOf("Все медиа") }
    var showAlbumMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var sendInHd by remember { mutableStateOf(false) }
    var oldestFirst by remember { mutableStateOf(false) }

    val selectedUris = remember { mutableStateListOf<Uri>() }
    var caption by remember { mutableStateOf("") }

    val galleryPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        accessLevel = AttachmentMediaRepository.getGalleryAccessLevel(context)
        reloadCounter++
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updated = AttachmentMediaRepository.getGalleryAccessLevel(context)
                if (updated != accessLevel) {
                    accessLevel = updated
                    reloadCounter++
                } else if (updated != GalleryAccessLevel.DENIED) {
                    reloadCounter++
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (accessLevel == GalleryAccessLevel.DENIED && !permissionPromptedOnce) {
            permissionPromptedOnce = true
            runCatching {
                galleryPermissionLauncher.launch(AttachmentMediaRepository.requiredGalleryPermissions())
            }
        }
    }

    LaunchedEffect(accessLevel, reloadCounter) {
        galleryItems = if (accessLevel != GalleryAccessLevel.DENIED) {
            AttachmentMediaRepository.loadRecentGalleryMedia(context, limit = 300)
        } else {
            emptyList()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        uris.forEach { uri ->
            if (!selectedUris.contains(uri)) selectedUris.add(uri)
        }
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            runCatching {
                val outFile = File(context.cacheDir, "cam_${System.currentTimeMillis()}.jpg")
                outFile.outputStream().use { stream ->
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, stream)
                }
                onCameraPhotoUriReady(Uri.fromFile(outFile))
            }
        }
    }

    val albumSummaries = remember(galleryItems) {
        val list = mutableListOf<GalleryAlbumSummary>()
        list += GalleryAlbumSummary(
            name = "Все медиа",
            count = galleryItems.size,
            coverUri = galleryItems.firstOrNull()?.uri
        )
        val videos = galleryItems.filter { it.isVideo }
        if (videos.isNotEmpty()) {
            list += GalleryAlbumSummary(
                name = "Все видео",
                count = videos.size,
                coverUri = videos.firstOrNull()?.uri
            )
        }
        galleryItems
            .groupBy { it.albumName.ifBlank { "Галерея" } }
            .entries
            .sortedByDescending { it.value.size }
            .forEach { (album, items) ->
                list += GalleryAlbumSummary(
                    name = album,
                    count = items.size,
                    coverUri = items.firstOrNull()?.uri
                )
            }
        list
    }

    val filteredItems = remember(galleryItems, selectedAlbum, oldestFirst) {
        val base = when (selectedAlbum) {
            "Все медиа" -> galleryItems
            "Все видео" -> galleryItems.filter { it.isVideo }
            else -> galleryItems.filter { it.albumName == selectedAlbum }
        }
        if (oldestFirst) base.reversed() else base
    }

    val extraSelectedUris = remember(selectedUris.toList(), filteredItems) {
        val known = filteredItems.mapTo(HashSet()) { it.uri }
        selectedUris.filter { it.toString() !in known }
    }

    val expandProgress = sheetState?.expandProgress ?: 1f
    val headerProgress = ((expandProgress - 0.15f) / 0.65f).coerceIn(0f, 1f)
    val topSafeInsetDp = sheetState?.topSafeInsetDp ?: 0.dp
    val bottomOverlayInsetDp = sheetState?.bottomCarouselInsetDp ?: 78.dp
    val gridState = rememberLazyGridState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SheetDarkBg)
            .then(sheetState?.contentNestedScrollModifier ?: Modifier)
            .testTag("gallery_attachment_tab")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(Modifier.height(lerp(22.dp, topSafeInsetDp + 62.dp, headerProgress)))
            if (accessLevel == GalleryAccessLevel.LIMITED && headerProgress < 0.85f) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF222430),
                    border = BorderStroke(0.75.dp, AccentViolet.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .graphicsLayer { alpha = (1f - headerProgress * 1.4f).coerceIn(0f, 1f) }
                        .clickable {
                            galleryPermissionLauncher.launch(AttachmentMediaRepository.requiredGalleryPermissions())
                        }
                        .testTag("gallery_limited_access_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = AccentViolet, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Доступ только к выбранным фото",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Text("Управлять", color = AccentViolet, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (accessLevel == GalleryAccessLevel.DENIED) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF1F212B),
                    border = BorderStroke(1.dp, AccentViolet.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("gallery_permission_prompt_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(AccentViolet.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = AccentViolet)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Откройте доступ к галерее",
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Чтобы видеть альбомы, фото и видео устройства прямо здесь",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    galleryPermissionLauncher.launch(AttachmentMediaRepository.requiredGalleryPermissions())
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentViolet),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("gallery_grant_permission_button")
                            ) {
                                Text("Разрешить", fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.fromParts("package", context.packageName, null)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(intent)
                                    }
                                },
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Настройки", color = Color.White, maxLines = 1)
                            }
                        }
                    }
                }
            }

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(
                    start = 4.dp,
                    end = 4.dp,
                    top = 4.dp,
                    bottom = bottomOverlayInsetDp + if (selectedUris.isNotEmpty()) 72.dp else 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.weight(1f)
            ) {
                item(key = "camera_tile") {
                    CameraTileCard(onClick = { cameraPreviewLauncher.launch(null) })
                }

                if (accessLevel == GalleryAccessLevel.DENIED || filteredItems.isEmpty()) {
                    item(key = "system_picker_tile") {
                        SystemPickerTileCard(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            }
                        )
                    }
                }

                items(extraSelectedUris, key = { "picked_${it}" }) { uri ->
                    SelectedUriGridCell(
                        uri = uri,
                        orderNumber = selectedUris.indexOf(uri) + 1,
                        onToggle = { selectedUris.remove(uri) }
                    )
                }

                items(filteredItems, key = { it.id }) { item ->
                    val parsedUri = Uri.parse(item.uri)
                    val selectedIdx = selectedUris.indexOf(parsedUri)
                    val isSelected = selectedIdx >= 0

                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(SheetCardBg)
                            .clickable {
                                if (isSelected) selectedUris.remove(parsedUri) else selectedUris.add(parsedUri)
                            }
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(item.uri)
                                .size(360)
                                .crossfade(false)
                                .build(),
                            contentDescription = item.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (item.isVideo) {
                            val sec = (item.durationMs / 1000L).toInt().coerceAtLeast(1)
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Black.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(5.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Text(
                                        text = String.format(Locale.US, "%d:%02d", sec / 60, sec % 60),
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) AccentViolet else Color.Black.copy(alpha = 0.35f))
                                .border(1.5.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Text(
                                    text = "${selectedIdx + 1}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating Telegram Fullscreen Top Bar (<- | Album Dropdown | HD + 3-dots)
        if (headerProgress > 0.01f) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = topSafeInsetDp + 8.dp, start = 12.dp, end = 12.dp)
                    .graphicsLayer {
                        alpha = headerProgress
                        translationY = (1f - headerProgress) * -28f
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = GlassPillBg,
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { sheetState?.onCollapseToPartial?.invoke() }
                            .testTag("gallery_fullscreen_back_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Свернуть галерею",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    Box {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = GlassPillBg,
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { showAlbumMenu = true }
                                .testTag("gallery_album_dropdown_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Text(
                                    text = selectedAlbum,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showAlbumMenu,
                            onDismissRequest = { showAlbumMenu = false },
                            containerColor = Color(0xFF1F2028)
                        ) {
                            albumSummaries.forEach { album ->
                                val isCurrent = album.name == selectedAlbum
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.widthIn(min = 210.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(Color(0xFF2C2E38)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (!album.coverUri.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = ImageRequest.Builder(context)
                                                            .data(album.coverUri)
                                                            .size(120)
                                                            .build(),
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(
                                                        Icons.Filled.PhotoLibrary,
                                                        contentDescription = null,
                                                        tint = Color.White.copy(alpha = 0.65f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = album.name,
                                                color = if (isCurrent) AccentViolet else Color.White,
                                                fontSize = 15.sp,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = album.count.toString(),
                                                color = Color.White.copy(alpha = 0.5f),
                                                fontSize = 13.sp
                                            )
                                        }
                                    },
                                    onClick = {
                                        selectedAlbum = album.name
                                        showAlbumMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (sendInHd) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AccentViolet.copy(alpha = 0.25f),
                            border = BorderStroke(0.75.dp, AccentViolet.copy(alpha = 0.5f))
                        ) {
                            Text(
                                "HD",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Box {
                        Surface(
                            shape = CircleShape,
                            color = GlassPillBg,
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { showMoreMenu = true }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Опции галереи", tint = Color.White)
                            }
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            containerColor = Color(0xFF23242C)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Открыть в...", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = Color.White) },
                                onClick = {
                                    showMoreMenu = false
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (sendInHd) "Отправить в SD-качестве" else "Отправить в HD-качестве",
                                        color = Color.White
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (sendInHd) Icons.Filled.Sd else Icons.Filled.Hd,
                                        contentDescription = null,
                                        tint = AccentViolet
                                    )
                                },
                                onClick = {
                                    sendInHd = !sendInHd
                                    showMoreMenu = false
                                }
                            )
                            if (accessLevel != GalleryAccessLevel.FULL) {
                                DropdownMenuItem(
                                    text = { Text("Управлять доступом к фото", color = Color.White) },
                                    leadingIcon = { Icon(Icons.Filled.Security, contentDescription = null, tint = AccentViolet) },
                                    onClick = {
                                        showMoreMenu = false
                                        galleryPermissionLauncher.launch(AttachmentMediaRepository.requiredGalleryPermissions())
                                    }
                                )
                            }
                            if (selectedUris.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Снять выделение (${selectedUris.size})", color = Color(0xFFFF7070)) },
                                    leadingIcon = { Icon(Icons.Filled.ClearAll, contentDescription = null, tint = Color(0xFFFF7070)) },
                                    onClick = {
                                        selectedUris.clear()
                                        showMoreMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Fullscreen right-edge order toggle pill matching Telegram screenshot
        if (headerProgress > 0.01f && filteredItems.isNotEmpty()) {
            Surface(
                shape = CircleShape,
                color = GlassPillBg,
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = topSafeInsetDp + 64.dp, end = 6.dp)
                    .graphicsLayer { alpha = headerProgress }
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable { oldestFirst = !oldestFirst }
                    .testTag("gallery_sort_order_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.UnfoldMore,
                        contentDescription = if (oldestFirst) "Сначала новые" else "Сначала старые",
                        tint = if (oldestFirst) AccentViolet else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Caption + Send Selection Bar
        AnimatedVisibility(
            visible = selectedUris.isNotEmpty(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 12.dp, end = 12.dp, bottom = bottomOverlayInsetDp + 4.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF23242D),
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (caption.isEmpty()) {
                            Text("Добавить подпись...", color = Color.White.copy(alpha = 0.5f), fontSize = 14.sp)
                        }
                        BasicTextField(
                            value = caption,
                            onValueChange = { caption = it },
                            textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                            cursorBrush = SolidColor(AccentViolet),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (sendInHd) AccentViolet.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { sendInHd = !sendInHd }
                    ) {
                        Text(
                            text = if (sendInHd) "HD" else "SD",
                            color = if (sendInHd) AccentViolet else Color.White.copy(alpha = 0.7f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSendMediaUris(selectedUris.toList(), caption, sendInHd)
                        },
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentViolet),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("gallery_send_selected_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("${selectedUris.size}", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraTileCard(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF232530))
            .clickable(onClick = onClick)
            .testTag("gallery_camera_tile"),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.CameraAlt, contentDescription = "Камера", tint = Color.White, modifier = Modifier.size(30.dp))
            Spacer(Modifier.height(4.dp))
            Text("Камера", color = Color.White.copy(alpha = 0.85f), fontSize = 11.5.sp)
        }
    }
}

@Composable
private fun SystemPickerTileCard(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF29253B))
            .border(1.dp, AccentViolet.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .testTag("gallery_system_picker_tile"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(6.dp)
        ) {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = "Выбрать фото и видео", tint = AccentViolet, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                "Фото / Видео",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun SelectedUriGridCell(uri: Uri, orderNumber: Int, onToggle: () -> Unit) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
            .background(SheetCardBg)
            .clickable(onClick = onToggle)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context).data(uri).size(360).crossfade(false).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(AccentViolet)
                .border(1.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("$orderNumber", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun FileAttachmentTab(
    onSendFiles: (List<DeviceFileEntry>) -> Unit,
    modifier: Modifier = Modifier,
    sheetState: AttachmentSheetUiState? = null
) {
    val context = LocalContext.current
    var recentFiles by remember { mutableStateOf<List<DeviceFileEntry>>(emptyList()) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortAlpha by remember { mutableStateOf(false) }
    var appFolderOnly by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        recentFiles = AttachmentMediaRepository.loadRecentAndAppFiles(context)
    }

    LaunchedEffect(showSearch) {
        if (showSearch) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val entries = uris.map { AttachmentMediaRepository.inspectPickedUri(context, it) }
            onSendFiles(entries)
        }
    }

    val uncompressedGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val entries = uris.map { AttachmentMediaRepository.inspectPickedUri(context, it) }
            onSendFiles(entries)
        }
    }

    val displayedFiles = remember(recentFiles, searchQuery, sortAlpha, appFolderOnly) {
        val base = recentFiles.filter { f ->
            val qMatch = searchQuery.isBlank() || f.name.contains(searchQuery, ignoreCase = true)
            val appMatch = !appFolderOnly || f.uri.contains(context.packageName, ignoreCase = true) || f.id.contains("/files/")
            qMatch && appMatch
        }
        if (sortAlpha) base.sortedBy { it.name.lowercase(Locale.getDefault()) } else base
    }

    val expandProgress = sheetState?.expandProgress ?: 1f
    val headerProgress = ((expandProgress - 0.15f) / 0.65f).coerceIn(0f, 1f)
    val partialAlpha = (1f - headerProgress * 1.45f).coerceIn(0f, 1f)
    val fullscreenAlpha = ((headerProgress - 0.2f) / 0.8f).coerceIn(0f, 1f)
    val topSafeInsetDp = sheetState?.topSafeInsetDp ?: 0.dp
    val bottomOverlayInsetDp = sheetState?.bottomCarouselInsetDp ?: 86.dp
    val listState = rememberLazyListState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SheetDarkBg)
            .then(sheetState?.contentNestedScrollModifier ?: Modifier)
            .testTag("file_attachment_tab")
    ) {
        Spacer(Modifier.height(lerp(14.dp, topSafeInsetDp + 8.dp, headerProgress)))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(lerp(56.dp, 58.dp, headerProgress))
        ) {
            if (partialAlpha > 0.01f) {
                // Partial mode compact header below drag handle
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .graphicsLayer {
                            alpha = partialAlpha
                            translationY = headerProgress * -14f
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Выберите файл",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                showSearch = true
                                sheetState?.onExpandToFullscreen?.invoke()
                            },
                            enabled = partialAlpha > 0.3f,
                            modifier = Modifier.testTag("file_partial_search_button")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Поиск файлов", tint = Color.White)
                        }
                        IconButton(
                            onClick = { sortAlpha = !sortAlpha },
                            enabled = partialAlpha > 0.3f
                        ) {
                            Icon(
                                Icons.Filled.SortByAlpha,
                                contentDescription = "Сортировка файлов А-Я",
                                tint = if (sortAlpha) AccentViolet else Color.White
                            )
                        }
                    }
                }
            }
            if (fullscreenAlpha > 0.01f) {
                // Fullscreen floating Telegram pill header (<- | "Выберите файл" or Search field | Search + Sort pill)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 12.dp, end = 12.dp, bottom = 6.dp)
                        .graphicsLayer {
                            alpha = fullscreenAlpha
                            translationY = (1f - fullscreenAlpha) * 14f
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                Surface(
                    shape = CircleShape,
                    color = GlassPillBg,
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (showSearch) {
                                showSearch = false
                                searchQuery = ""
                            } else {
                                sheetState?.onCollapseToPartial?.invoke()
                            }
                        }
                        .testTag("file_fullscreen_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                }

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = GlassPillBg,
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        if (showSearch) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (searchQuery.isEmpty()) {
                                        Text("Поиск", color = Color.White.copy(alpha = 0.45f), fontSize = 15.sp)
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                                        cursorBrush = SolidColor(AccentViolet),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(searchFocusRequester)
                                            .testTag("file_fullscreen_search_input")
                                    )
                                }
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Очистить", tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Выберите файл",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = GlassPillBg,
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                    modifier = Modifier.height(44.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        IconButton(
                            onClick = { showSearch = !showSearch },
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("file_fullscreen_search_toggle")
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "Поиск",
                                tint = if (showSearch) AccentViolet else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { sortAlpha = !sortAlpha },
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("file_fullscreen_sort_toggle")
                        ) {
                            Icon(
                                Icons.Filled.SortByAlpha,
                                contentDescription = "Сортировка",
                                tint = if (sortAlpha) AccentViolet else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = 6.dp,
                bottom = bottomOverlayInsetDp + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 3 Quick Storage Cards matching Telegram screenshot
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SheetCardBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        FileQuickRow(
                            icon = Icons.Filled.Folder,
                            badgeColor = Color(0xFF9C66FF),
                            title = "Внутреннее хранилище",
                            subtitle = "Поиск в файловой системе",
                            onClick = { openDocLauncher.launch(arrayOf("*/*")) },
                            testTag = "file_internal_storage_row"
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                        FileQuickRow(
                            icon = Icons.Filled.Storage,
                            badgeColor = Color(0xFF3E95EA),
                            title = "KuoteX",
                            subtitle = if (appFolderOnly) "Показаны только файлы приложения" else "Поиск в папке приложения",
                            onClick = { appFolderOnly = !appFolderOnly },
                            testTag = "file_app_folder_row"
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                        FileQuickRow(
                            icon = Icons.Filled.Image,
                            badgeColor = Color(0xFFF5A623),
                            title = "Галерея",
                            subtitle = "Для отправки изображений без сжатия",
                            onClick = {
                                uncompressedGalleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            testTag = "file_uncompressed_gallery_row"
                        )
                    }
                }
            }

            item {
                Text(
                    text = when {
                        appFolderOnly -> "Файлы приложения"
                        sortAlpha -> "Файлы А-Я"
                        else -> "Недавние файлы"
                    },
                    color = AccentViolet,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                )
            }

            if (displayedFiles.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SheetCardBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Локальных недавних файлов пока нет. Нажмите «Внутреннее хранилище» выше, чтобы выбрать любой файл.",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 13.5.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(displayedFiles, key = { it.id }) { file ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SheetCardBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSendFiles(listOf(file)) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (file.isImagePreview) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(file.uri)
                                        .size(140)
                                        .build(),
                                    contentDescription = file.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF282A34))
                                )
                            } else {
                                FileExtBadge(file = file)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val dateStr = if (file.lastModifiedMs > 0L) {
                                    SimpleDateFormat("dd MMM HH:mm", Locale("ru")).format(Date(file.lastModifiedMs))
                                } else {
                                    file.extension.uppercase(Locale.US)
                                }
                                Text(
                                    text = "${file.formattedSize()} • $dateStr",
                                    color = Color.White.copy(alpha = 0.55f),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileQuickRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    badgeColor: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(badgeColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Color.White.copy(alpha = 0.52f), fontSize = 12.sp)
        }
    }
}

@Composable
private fun FileExtBadge(file: DeviceFileEntry) {
    val ext = file.extension.uppercase(Locale.US).take(4)
    val badgeColor = when (file.extension.lowercase(Locale.US)) {
        "pdf" -> Color(0xFFE53935)
        "mp4", "mov", "webm" -> Color(0xFF4CAF50)
        "zip", "rar", "7z" -> Color(0xFFFFB300)
        "apk", "jgzr" -> Color(0xFFF5A623)
        else -> Color(0xFF7E57C2)
    }
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(badgeColor),
        contentAlignment = Alignment.Center
    ) {
        Text(ext, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
