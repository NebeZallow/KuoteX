package com.example.ui.editor

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private val AccentViolet = Color(0xFF9E7BFF)
private val FloatingCapsuleBg = Color(0xFF1A1B20).copy(alpha = 0.94f)

/**
 * Full-Screen Telegram-style Photo & Video Media Preview and Editor Dialog.
 * Supports non-destructive Crop/Rotate/Flip, Draw (Pen/Arrow/Marker/Neon/Blur/Eraser/Shapes),
 * 3-Tab Color Picker + Eyedropper, Stickers/Emoji/GIF, Styled Text, Adjustments/RGB Curves/Gradient Blur,
 * Video Trim + Mute + Quality (SD 480 / HD), Undo, Clear All, Discard Confirmation, and Export/Send.
 */
@Composable
fun MediaPreviewAndEditorDialog(
    sources: List<MediaSourceItem>,
    initialIndex: Int,
    chatTitle: String,
    selectedIds: List<String>,
    caption: String,
    sendOptions: BatchSendOptions,
    draftMap: MutableMap<String, MediaItemDraft>,
    initialMainTab: EditorMainTab = EditorMainTab.NONE,
    onCaptionChanged: (String) -> Unit,
    onToggleSelectItem: (MediaSourceItem) -> Unit,
    onSendBatch: (List<EditedMediaAttachmentPayload>, BatchSendOptions) -> Unit,
    onDismiss: () -> Unit
) {
    if (sources.isEmpty()) {
        onDismiss()
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeStart = initialIndex.coerceIn(0, sources.size - 1)
    val pagerState = rememberPagerState(initialPage = safeStart, pageCount = { sources.size })

    val currentSource = sources[pagerState.currentPage]
    val currentDraft = draftMap[currentSource.id] ?: MediaItemDraft(source = currentSource).also {
        draftMap[currentSource.id] = it
    }

    fun updateCurrentDraft(transform: (MediaItemDraft) -> MediaItemDraft) {
        val latest = draftMap[currentSource.id] ?: MediaItemDraft(source = currentSource)
        draftMap[currentSource.id] = transform(latest)
    }

    // Active Editor State
    var mainTab by remember(initialMainTab) { mutableStateOf(initialMainTab) }
    var markupSubTab by remember { mutableStateOf(MarkupSubTab.DRAW) }
    var tuneSubTab by remember { mutableStateOf(TuneSubTab.SLIDERS) }
    var selectedCurveChannel by remember { mutableStateOf(CurveChannel.ALL) }
    var areMainControlsVisible by remember { mutableStateOf(true) }

    // Backup snapshot for Crop / Markup / Tune cancel rollback
    var stagingBaselineSnapshot by remember(initialMainTab) {
        mutableStateOf<MediaEditSnapshot?>(if (initialMainTab != EditorMainTab.NONE) currentDraft.snapshot else null)
    }

    // Markup Tool State
    var activeBrushTool by remember { mutableStateOf(BrushToolType.PEN) }
    var activeBrushColor by remember { mutableStateOf(Color(0xFFFF453A)) }
    var activeBrushWidthNorm by remember { mutableFloatStateOf(0.015f) }
    var selectedShapeId by remember { mutableStateOf<String?>(null) }
    var showQuickSwatches by remember { mutableStateOf(false) }

    // Popups & Sub-overlays
    var showFullColorPicker by remember { mutableStateOf(false) }
    var colorPickerCallback by remember { mutableStateOf<((Color) -> Unit)?>(null) }
    var colorPickerInitialColor by remember { mutableStateOf(Color(0xFFFF453A)) }
    var isEyedropperActive by remember { mutableStateOf(false) }
    var showStickerSheet by remember { mutableStateOf(false) }
    var editingTextItem by remember { mutableStateOf<EditorTextItem?>(null) }
    var showTextOverlay by remember { mutableStateOf(false) }
    var showQualityPopover by remember { mutableStateOf(false) }
    var showHdToastBanner by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }

    // Metadata + Bitmap + Video filmstrip cache for the current item
    var enrichedSource by remember(currentSource.id) { mutableStateOf(currentSource) }
    var displayBitmap by remember(currentSource.id) { mutableStateOf<Bitmap?>(null) }
    var blurredBitmap by remember(currentSource.id) { mutableStateOf<Bitmap?>(null) }
    var filmstripFrames by remember(currentSource.id) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var currentVideoPlayheadMs by remember(currentSource.id) { mutableLongStateOf(0L) }

    LaunchedEffect(currentSource.id) {
        val meta = MediaBitmapRenderer.enrichSourceMetadata(context, currentSource)
        enrichedSource = meta
        val prev = draftMap[currentSource.id]
        if (prev != null) {
            val fixedVideo = if (meta.isVideo && prev.videoState.durationMs <= 0L && meta.durationMs > 0L) {
                prev.videoState.copy(durationMs = meta.durationMs, trimEndMs = meta.durationMs)
            } else prev.videoState
            draftMap[currentSource.id] = prev.copy(source = meta, videoState = fixedVideo)
        }
        if (meta.isVideo) {
            filmstripFrames = MediaBitmapRenderer.extractVideoFilmstripThumbnails(context, meta.uri, frameCount = 10)
        } else {
            val bmp = MediaBitmapRenderer.loadDisplayBitmap(context, meta.uri, maxDimension = 1280)
            displayBitmap = bmp
            if (bmp != null) {
                blurredBitmap = MediaBitmapRenderer.createFastBlurredCopy(bmp, radius = 20)
            }
        }
    }

    LaunchedEffect(showHdToastBanner) {
        if (showHdToastBanner) {
            delay(2400)
            showHdToastBanner = false
        }
    }

    fun openColorPicker(initial: Color, onPicked: (Color) -> Unit) {
        colorPickerInitialColor = initial
        colorPickerCallback = onPicked
        showFullColorPicker = true
    }

    fun requestCancelMarkup() {
        val baseline = stagingBaselineSnapshot
        if (baseline != null && baseline != currentDraft.snapshot) {
            showDiscardDialog = true
        } else {
            mainTab = EditorMainTab.NONE
            selectedShapeId = null
        }
    }

    BackHandler {
        when {
            showTextOverlay -> showTextOverlay = false
            isEyedropperActive -> isEyedropperActive = false
            showQualityPopover -> showQualityPopover = false
            mainTab == EditorMainTab.MARKUP -> requestCancelMarkup()
            mainTab != EditorMainTab.NONE -> {
                stagingBaselineSnapshot?.let { base -> updateCurrentDraft { it.copy(snapshot = base) } }
                mainTab = EditorMainTab.NONE
            }
            else -> onDismiss()
        }
    }

    val effectiveDraft = currentDraft.copy(source = enrichedSource)
    val selectedIndexInBatch = selectedIds.indexOf(currentSource.id)
    val isCurrentSelected = selectedIndexInBatch >= 0

    Dialog(
        onDismissRequest = {
            if (mainTab == EditorMainTab.MARKUP) requestCancelMarkup() else onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("media_preview_and_editor_dialog")
        ) {
            // Central Pager across media items
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = mainTab == EditorMainTab.NONE && !isEyedropperActive,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val pageSource = sources[page]
                val pageDraft = draftMap[pageSource.id] ?: MediaItemDraft(source = pageSource)
                val isCurrentPage = page == pagerState.currentPage

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    MediaEditorCanvasViewport(
                        draft = if (isCurrentPage) effectiveDraft else pageDraft,
                        displayBitmap = if (isCurrentPage) displayBitmap else null,
                        blurredBitmap = if (isCurrentPage) blurredBitmap else null,
                        mainTab = if (isCurrentPage) mainTab else EditorMainTab.NONE,
                        markupSubTab = markupSubTab,
                        isBlurGuideVisible = isCurrentPage &&
                            ((mainTab == EditorMainTab.MARKUP && activeBrushTool == BrushToolType.BLUR_TOOL) ||
                                (mainTab == EditorMainTab.TUNE && tuneSubTab == TuneSubTab.BLUR)),
                        isEyedropperActive = isCurrentPage && isEyedropperActive,
                        activeBrushTool = activeBrushTool,
                        activeBrushColor = activeBrushColor,
                        activeBrushWidthNorm = activeBrushWidthNorm,
                        selectedShapeId = selectedShapeId,
                        onSelectShape = { selectedShapeId = it },
                        onUpdateShape = { updated ->
                            updateCurrentDraft { d ->
                                val nextList = d.snapshot.shapes.map { if (it.id == updated.id) updated else it }
                                d.pushSnapshot(d.snapshot.copy(shapes = nextList))
                            }
                        },
                        onAddStroke = { stroke ->
                            updateCurrentDraft { d ->
                                d.pushSnapshot(d.snapshot.copy(strokes = d.snapshot.strokes + stroke))
                            }
                        },
                        onUpdateBlur = { nextBlur ->
                            updateCurrentDraft { d ->
                                d.copy(snapshot = d.snapshot.copy(blur = nextBlur))
                            }
                        },
                        onUpdateCrop = { nextCrop ->
                            updateCurrentDraft { d ->
                                d.copy(snapshot = d.snapshot.copy(crop = nextCrop))
                            }
                        },
                        onMoveSticker = { id, normCenter, scale, rot ->
                            updateCurrentDraft { d ->
                                val next = d.snapshot.stickers.map {
                                    if (it.id == id) it.copy(centerNorm = normCenter, scale = scale, rotationDegrees = rot) else it
                                }
                                d.copy(snapshot = d.snapshot.copy(stickers = next))
                            }
                        },
                        onMoveText = { id, normCenter, scale, rot ->
                            updateCurrentDraft { d ->
                                val next = d.snapshot.texts.map {
                                    if (it.id == id) it.copy(centerNorm = normCenter, scale = scale, rotationDegrees = rot) else it
                                }
                                d.copy(snapshot = d.snapshot.copy(texts = next))
                            }
                        },
                        onTapTextForEdit = { txt ->
                            editingTextItem = txt
                            showTextOverlay = true
                        },
                        onEyedropperSampled = { sampled ->
                            isEyedropperActive = false
                            activeBrushColor = sampled.copy(alpha = activeBrushColor.alpha)
                            colorPickerCallback?.invoke(sampled)
                        },
                        onVideoPlaybackProgress = { _, posMs, _ ->
                            if (isCurrentPage) {
                                currentVideoPlayheadMs = posMs
                            }
                        },
                        onToggleMainControls = { areMainControlsVisible = !areMainControlsVisible }
                    )

                    // Interactive Curves Overlay during TUNE -> CURVES
                    if (isCurrentPage && mainTab == EditorMainTab.TUNE && tuneSubTab == TuneSubTab.CURVES) {
                        InteractiveCurvesCanvasOverlay(
                            curves = effectiveDraft.snapshot.tune.curves,
                            selectedChannel = selectedCurveChannel,
                            onUpdateCurves = { nextCurves ->
                                updateCurrentDraft { d ->
                                    d.copy(snapshot = d.snapshot.copy(tune = d.snapshot.tune.copy(curves = nextCurves)))
                                }
                            }
                        )
                    }
                }
            }

            // Eyedropper hint pill
            if (isEyedropperActive) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Black.copy(alpha = 0.8f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 16.dp)
                ) {
                    Text(
                        "Коснитесь фото, чтобы выбрать цвет",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // ==========================================================
            // TOP HEADER (Main Preview Mode)
            // ==========================================================
            AnimatedVisibility(
                visible = mainTab == EditorMainTab.NONE && areMainControlsVisible && !isEyedropperActive,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("editor_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Назад",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                    ) {
                        Text(
                            text = chatTitle.ifBlank { "KuoteX chat" },
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = MediaEditorMath.formatMediaMetadataLine(effectiveDraft, sendOptions),
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                    }

                    // Selection circle badge
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clickable { onToggleSelectItem(currentSource) }
                            .testTag("editor_selection_badge"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(if (isCurrentSelected) AccentViolet else Color.Black.copy(alpha = 0.35f))
                                .border(2.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCurrentSelected) {
                                Text(
                                    text = "${selectedIndexInBatch + 1}",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // ==========================================================
            // BOTTOM PREVIEW BAR (Video Trim/Mute + HD Banner + Caption + Actions + Send FAB)
            // ==========================================================
            AnimatedVisibility(
                visible = mainTab == EditorMainTab.NONE && areMainControlsVisible && !isEyedropperActive,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (enrichedSource.isVideo) {
                        VideoTrimAndMuteControls(
                            videoState = effectiveDraft.videoState,
                            currentPlayheadMs = currentVideoPlayheadMs,
                            filmstripFrames = filmstripFrames,
                            onToggleMute = {
                                updateCurrentDraft { d ->
                                    d.copy(videoState = d.videoState.copy(isMuted = !d.videoState.isMuted))
                                }
                            },
                            onTrimChanged = { startMs, endMs ->
                                updateCurrentDraft { d ->
                                    d.copy(videoState = d.videoState.copy(trimStartMs = startMs, trimEndMs = endMs))
                                }
                            }
                        )
                    }

                    AnimatedVisibility(visible = showHdToastBanner) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF1E2026).copy(alpha = 0.94f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
                            modifier = Modifier
                                .padding(horizontal = 20.dp)
                                .fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Hd, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Фотография будет в высоком разрешении.",
                                    color = Color.White,
                                    fontSize = 13.5.sp
                                )
                            }
                        }
                    }

                    // Caption Pill: "Добавить подпись..."
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = FloatingCapsuleBg,
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (caption.isEmpty()) {
                                    Text("Добавить подпись...", color = Color.White.copy(alpha = 0.55f), fontSize = 15.5.sp)
                                }
                                BasicTextField(
                                    value = caption,
                                    onValueChange = onCaptionChanged,
                                    textStyle = TextStyle(color = Color.White, fontSize = 15.5.sp),
                                    cursorBrush = SolidColor(AccentViolet),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("editor_caption_input")
                                )
                            }
                        }
                    }

                    // Bottom Action Capsule + Purple Send FAB
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = FloatingCapsuleBg,
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceAround,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 1. Crop
                                IconButton(
                                    onClick = {
                                        stagingBaselineSnapshot = effectiveDraft.snapshot
                                        mainTab = EditorMainTab.CROP
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("editor_tool_crop")
                                ) {
                                    Icon(
                                        Icons.Filled.Crop,
                                        contentDescription = "Обрезка",
                                        tint = if (effectiveDraft.snapshot.crop.isModified) AccentViolet else Color.White
                                    )
                                }

                                // 2. Draw / Brush / Stickers / Text
                                IconButton(
                                    onClick = {
                                        stagingBaselineSnapshot = effectiveDraft.snapshot
                                        markupSubTab = MarkupSubTab.DRAW
                                        mainTab = EditorMainTab.MARKUP
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("editor_tool_draw")
                                ) {
                                    Icon(
                                        Icons.Filled.Brush,
                                        contentDescription = "Рисование",
                                        tint = if (effectiveDraft.snapshot.strokes.isNotEmpty() ||
                                            effectiveDraft.snapshot.shapes.isNotEmpty() ||
                                            effectiveDraft.snapshot.texts.isNotEmpty() ||
                                            effectiveDraft.snapshot.stickers.isNotEmpty() ||
                                            effectiveDraft.snapshot.blur.isActive
                                        ) AccentViolet else Color.White
                                    )
                                }

                                // 3. Quality Toggle (HD / SD 480)
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            if (enrichedSource.isVideo) {
                                                showQualityPopover = true
                                            } else {
                                                val nextHd = !effectiveDraft.isHdPhoto
                                                updateCurrentDraft { it.copy(isHdPhoto = nextHd) }
                                                if (nextHd) showHdToastBanner = true
                                            }
                                        }
                                        .testTag("editor_tool_quality"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val isHdActive = if (enrichedSource.isVideo) effectiveDraft.videoState.isHdQuality else effectiveDraft.isHdPhoto
                                    if (enrichedSource.isVideo && !isHdActive) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = Color.Transparent,
                                            border = BorderStroke(1.5.dp, Color.White)
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            ) {
                                                Text("480", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold, lineHeight = 8.sp)
                                                Text("SD", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 10.sp)
                                            }
                                        }
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isHdActive) AccentViolet.copy(alpha = 0.28f) else Color.Transparent,
                                            border = BorderStroke(1.5.dp, if (isHdActive) AccentViolet else Color.White)
                                        ) {
                                            Text(
                                                text = "HD",
                                                color = if (isHdActive) AccentViolet else Color.White,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                // 4. Adjustments / Curves / Blur
                                IconButton(
                                    onClick = {
                                        stagingBaselineSnapshot = effectiveDraft.snapshot
                                        tuneSubTab = TuneSubTab.SLIDERS
                                        mainTab = EditorMainTab.TUNE
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("editor_tool_tune")
                                ) {
                                    Icon(
                                        Icons.Filled.Tune,
                                        contentDescription = "Коррекция",
                                        tint = if (effectiveDraft.snapshot.tune.isModified || effectiveDraft.snapshot.blur.isActive) AccentViolet else Color.White
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.width(10.dp))

                        // Purple Send FAB
                        Box {
                            FloatingActionButton(
                                onClick = {
                                    if (isExporting) return@FloatingActionButton
                                    isExporting = true
                                    scope.launch {
                                        val itemsToSend = if (selectedIds.isNotEmpty()) {
                                            selectedIds.mapNotNull { sid -> sources.find { it.id == sid } }
                                        } else {
                                            listOf(currentSource)
                                        }
                                        val groupId = if (itemsToSend.size > 1 && !sendOptions.sendWithoutGrouping) {
                                            "album_${UUID.randomUUID().toString().take(8)}"
                                        } else null

                                        val payloads = itemsToSend.mapIndexed { idx, src ->
                                            val d = draftMap[src.id] ?: MediaItemDraft(source = src)
                                            val renderedUri = if (!src.isVideo && d.snapshot.hasVisualEdits) {
                                                val maxDim = if (sendOptions.sendWithoutCompression) 3200 else if (d.isHdPhoto) 1920 else 1440
                                                MediaBitmapRenderer.renderEditedBitmapToFile(
                                                    context = context,
                                                    sourceUri = src.uri,
                                                    snapshot = d.snapshot,
                                                    maxDimension = maxDim
                                                ) ?: src.uri
                                            } else {
                                                src.uri
                                            }
                                            EditedMediaAttachmentPayload(
                                                originalUri = src.uri,
                                                renderedUri = renderedUri,
                                                displayName = src.displayName,
                                                isVideo = src.isVideo,
                                                caption = if (idx == 0) caption else "",
                                                isHd = if (src.isVideo) d.videoState.isHdQuality else d.isHdPhoto,
                                                sendWithoutCompression = sendOptions.sendWithoutCompression,
                                                hideWithSpoiler = sendOptions.hideWithSpoiler,
                                                groupId = groupId,
                                                trimStartMs = d.videoState.trimStartMs,
                                                trimEndMs = d.videoState.trimEndMs,
                                                videoMuted = d.videoState.isMuted,
                                                videoQualityLevel = d.videoState.qualityLevel,
                                                hasVisualEdits = d.hasAnyChanges
                                            )
                                        }
                                        isExporting = false
                                        onSendBatch(payloads, sendOptions)
                                    }
                                },
                                shape = CircleShape,
                                containerColor = AccentViolet,
                                contentColor = Color.White,
                                modifier = Modifier
                                    .size(54.dp)
                                    .testTag("editor_send_fab")
                            ) {
                                if (isExporting) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(22.dp)
                                    )
                                } else {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Отправить",
                                        modifier = Modifier.size(23.dp)
                                    )
                                }
                            }
                            if (selectedIds.size > 1) {
                                Surface(
                                    shape = CircleShape,
                                    color = AccentViolet,
                                    border = BorderStroke(1.5.dp, Color.Black),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .offset(x = (-4).dp, y = (-4).dp)
                                        .size(22.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("${selectedIds.size}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ==========================================================
            // ACTIVE TOOL MODES
            // ==========================================================
            if (mainTab == EditorMainTab.CROP) {
                CropToolBottomBar(
                    crop = effectiveDraft.snapshot.crop,
                    onUpdateCrop = { nextCrop ->
                        updateCurrentDraft { d -> d.copy(snapshot = d.snapshot.copy(crop = nextCrop)) }
                    },
                    onCancel = {
                        stagingBaselineSnapshot?.let { base -> updateCurrentDraft { it.copy(snapshot = base) } }
                        mainTab = EditorMainTab.NONE
                    },
                    onReset = {
                        updateCurrentDraft { d -> d.copy(snapshot = d.snapshot.copy(crop = MediaCropState())) }
                    },
                    onDone = {
                        val editedCrop = effectiveDraft.snapshot.crop
                        val baseline = stagingBaselineSnapshot
                        if (baseline != null && baseline.crop != editedCrop) {
                            updateCurrentDraft { d ->
                                val reverted = d.copy(snapshot = baseline)
                                reverted.pushSnapshot(baseline.copy(crop = editedCrop))
                            }
                        }
                        mainTab = EditorMainTab.NONE
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            if (mainTab == EditorMainTab.MARKUP && !isEyedropperActive) {
                MarkupToolChrome(
                    markupSubTab = markupSubTab,
                    canUndo = effectiveDraft.canUndo,
                    activeBrushTool = activeBrushTool,
                    brushColor = activeBrushColor,
                    brushWidthNorm = activeBrushWidthNorm,
                    blurState = effectiveDraft.snapshot.blur,
                    showQuickSwatches = showQuickSwatches,
                    onUndo = {
                        updateCurrentDraft { it.undo() }
                    },
                    onClearAll = {
                        updateCurrentDraft { it.clearAllMarkup() }
                    },
                    onSelectSubTab = { sub ->
                        markupSubTab = sub
                        when (sub) {
                            MarkupSubTab.STICKERS -> showStickerSheet = true
                            MarkupSubTab.TEXT -> {
                                editingTextItem = null
                                showTextOverlay = true
                            }
                            MarkupSubTab.DRAW -> Unit
                        }
                    },
                    onSelectBrushTool = { tool ->
                        activeBrushTool = tool
                        showQuickSwatches = false
                    },
                    onBrushWidthChanged = { activeBrushWidthNorm = it },
                    onToggleQuickSwatches = { showQuickSwatches = !showQuickSwatches },
                    onColorSelected = { activeBrushColor = it },
                    onOpenFullColorPicker = {
                        openColorPicker(activeBrushColor) { picked ->
                            activeBrushColor = picked
                        }
                    },
                    onAddShape = { type ->
                        val newShape = EditorShapeItem(
                            type = type,
                            colorArgb = activeBrushColor.toArgb(),
                            strokeWidthNorm = activeBrushWidthNorm
                        )
                        updateCurrentDraft { d ->
                            d.pushSnapshot(d.snapshot.copy(shapes = d.snapshot.shapes + newShape))
                        }
                        selectedShapeId = newShape.id
                    },
                    onChangeBlurMode = { mode ->
                        updateCurrentDraft { d ->
                            d.pushSnapshot(d.snapshot.copy(blur = d.snapshot.blur.copy(mode = mode)))
                        }
                    },
                    onBlurIntensityChanged = { intensity ->
                        updateCurrentDraft { d ->
                            d.copy(snapshot = d.snapshot.copy(blur = d.snapshot.blur.copy(intensity = intensity)))
                        }
                    },
                    onCancelMarkup = { requestCancelMarkup() },
                    onApplyMarkup = {
                        selectedShapeId = null
                        mainTab = EditorMainTab.NONE
                    }
                )
            }

            if (mainTab == EditorMainTab.TUNE) {
                TuneToolBottomBar(
                    tuneSubTab = tuneSubTab,
                    onSubTabChange = { tuneSubTab = it },
                    tune = effectiveDraft.snapshot.tune,
                    onUpdateTune = { nextTune ->
                        updateCurrentDraft { d -> d.copy(snapshot = d.snapshot.copy(tune = nextTune)) }
                    },
                    selectedCurveChannel = selectedCurveChannel,
                    onSelectCurveChannel = { selectedCurveChannel = it },
                    blur = effectiveDraft.snapshot.blur,
                    onUpdateBlur = { nextBlur ->
                        updateCurrentDraft { d -> d.copy(snapshot = d.snapshot.copy(blur = nextBlur)) }
                    },
                    onCancel = {
                        stagingBaselineSnapshot?.let { base -> updateCurrentDraft { it.copy(snapshot = base) } }
                        mainTab = EditorMainTab.NONE
                    },
                    onDone = {
                        val editedTune = effectiveDraft.snapshot.tune
                        val editedBlur = effectiveDraft.snapshot.blur
                        val baseline = stagingBaselineSnapshot
                        if (baseline != null && (baseline.tune != editedTune || baseline.blur != editedBlur)) {
                            updateCurrentDraft { d ->
                                val reverted = d.copy(snapshot = baseline)
                                reverted.pushSnapshot(baseline.copy(tune = editedTune, blur = editedBlur))
                            }
                        }
                        mainTab = EditorMainTab.NONE
                    },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            if (showQualityPopover) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.4f))
                        .clickable { showQualityPopover = false },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    VideoQualityPopoverSheet(
                        initialQuality = effectiveDraft.videoState.qualityLevel,
                        onCancel = { showQualityPopover = false },
                        onConfirm = { q ->
                            updateCurrentDraft { d ->
                                d.copy(videoState = d.videoState.copy(qualityLevel = q))
                            }
                            showQualityPopover = false
                        },
                        modifier = Modifier.clickable(enabled = false) {}
                    )
                }
            }

            if (showFullColorPicker) {
                EditorColorPickerSheet(
                    initialColor = colorPickerInitialColor,
                    supportsEyedropper = !enrichedSource.isVideo && displayBitmap != null,
                    onDismiss = { showFullColorPicker = false },
                    onRequestEyedropper = { isEyedropperActive = true },
                    onColorConfirmed = { picked ->
                        showFullColorPicker = false
                        colorPickerCallback?.invoke(picked)
                    }
                )
            }

            if (showStickerSheet) {
                StickerEmojiGifBottomSheet(
                    onDismiss = {
                        showStickerSheet = false
                        markupSubTab = MarkupSubTab.DRAW
                    },
                    onPickedSticker = { content ->
                        val item = EditorStickerItem(content = content)
                        updateCurrentDraft { d ->
                            d.pushSnapshot(d.snapshot.copy(stickers = d.snapshot.stickers + item))
                        }
                        showStickerSheet = false
                        markupSubTab = MarkupSubTab.DRAW
                    }
                )
            }

            if (showTextOverlay) {
                TextEditorModalOverlay(
                    initialText = editingTextItem,
                    onOpenColorPicker = { initCol, cb -> openColorPicker(initCol, cb) },
                    onDismiss = {
                        showTextOverlay = false
                        editingTextItem = null
                        markupSubTab = MarkupSubTab.DRAW
                    },
                    onSaveText = { saved ->
                        updateCurrentDraft { d ->
                            val exists = d.snapshot.texts.any { it.id == saved.id }
                            val updatedList = if (exists) {
                                d.snapshot.texts.map { if (it.id == saved.id) saved else it }
                            } else {
                                d.snapshot.texts + saved
                            }
                            d.pushSnapshot(d.snapshot.copy(texts = updatedList))
                        }
                        showTextOverlay = false
                        editingTextItem = null
                        markupSubTab = MarkupSubTab.DRAW
                    }
                )
            }

            if (showDiscardDialog) {
                AlertDialog(
                    onDismissRequest = { showDiscardDialog = false },
                    containerColor = Color(0xFF23242A),
                    title = {
                        Text("KuoteX", color = Color.White, fontWeight = FontWeight.Bold)
                    },
                    text = {
                        Text("Сбросить изменения", color = Color.White.copy(alpha = 0.88f), fontSize = 15.sp)
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showDiscardDialog = false
                                stagingBaselineSnapshot?.let { base -> updateCurrentDraft { it.copy(snapshot = base) } }
                                selectedShapeId = null
                                mainTab = EditorMainTab.NONE
                            },
                            modifier = Modifier.testTag("discard_confirm_ok")
                        ) {
                            Text("ОК", color = AccentViolet, fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDiscardDialog = false }) {
                            Text("Отмена", color = AccentViolet, fontWeight = FontWeight.SemiBold)
                        }
                    }
                )
            }
        }
    }
}

/**
 * Multi-item Collage Preview Screen ("< Предпросмотр" + "Перетащите для изменения порядка")
 * matching screenshot 090517.
 */
@Composable
fun MediaBatchPreviewDialog(
    selectedItems: List<MediaSourceItem>,
    chatTitle: String,
    caption: String,
    sendOptions: BatchSendOptions,
    draftMap: MutableMap<String, MediaItemDraft>,
    onReorder: (Int, Int) -> Unit,
    onCaptionChanged: (String) -> Unit,
    onSendOptionsChanged: (BatchSendOptions) -> Unit,
    onOpenItemInEditor: (Int) -> Unit,
    onSendAll: (List<EditedMediaAttachmentPayload>, BatchSendOptions) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showOverflowMenu by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            color = Color(0xFF101116),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .testTag("media_batch_preview_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header: < Предпросмотр | 3-dots
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Filled.ChevronLeft,
                            contentDescription = "Назад",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Предпросмотр",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Параметры отправки", tint = Color.White)
                        }
                        MediaBatchOptionsDropdown(
                            expanded = showOverflowMenu,
                            options = sendOptions,
                            showViewMessage = false,
                            onDismiss = { showOverflowMenu = false },
                            onViewMessage = {},
                            onOptionsChanged = onSendOptionsChanged
                        )
                    }
                }

                // Collage Card + Reorder Hint
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF1A1B22),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 460.dp)
                        ) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(if (selectedItems.size == 1) 1 else 2),
                                contentPadding = PaddingValues(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                itemsIndexed(selectedItems, key = { _, it -> it.id }) { idx, item ->
                                    val draft = draftMap[item.id]
                                    val isEdited = draft?.hasAnyChanges == true
                                    Box(
                                        modifier = Modifier
                                            .aspectRatio(if (selectedItems.size == 1) 0.78f else 0.85f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF23242D))
                                            .border(
                                                width = if (draggingIndex == idx) 2.5.dp else 0.dp,
                                                color = if (draggingIndex == idx) AccentViolet else Color.Transparent,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { onOpenItemInEditor(idx) }
                                            .pointerInput(idx, selectedItems.size) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = { draggingIndex = idx },
                                                    onDragEnd = { draggingIndex = null },
                                                    onDragCancel = { draggingIndex = null },
                                                    onDrag = { change, drag ->
                                                        change.consume()
                                                        val cur = draggingIndex ?: idx
                                                        if (drag.x > 48f && cur + 1 < selectedItems.size) {
                                                            onReorder(cur, cur + 1)
                                                            draggingIndex = cur + 1
                                                        } else if (drag.x < -48f && cur - 1 >= 0) {
                                                            onReorder(cur, cur - 1)
                                                            draggingIndex = cur - 1
                                                        }
                                                    }
                                                )
                                            }
                                    ) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context).data(item.uri).size(600).build(),
                                            contentDescription = item.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )

                                        // Numbered purple circle badge
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(AccentViolet)
                                                .border(2.dp, Color.White, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("${idx + 1}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        }

                                        if (isEdited) {
                                            Surface(
                                                shape = CircleShape,
                                                color = Color.Black.copy(alpha = 0.65f),
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(8.dp)
                                                    .size(26.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Filled.Edit, contentDescription = "Отредактировано", tint = AccentViolet, modifier = Modifier.size(14.dp))
                                                }
                                            }
                                        }

                                        if (item.isVideo) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color.Black.copy(alpha = 0.72f),
                                                modifier = Modifier
                                                    .align(Alignment.BottomStart)
                                                    .padding(8.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                ) {
                                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                                    Spacer(Modifier.width(3.dp))
                                                    val dur = draft?.videoState?.effectiveDurationMs ?: item.durationMs
                                                    Text(
                                                        MediaEditorMath.formatDurationMinSec(dur.coerceAtLeast(1000L)),
                                                        color = Color.White,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (selectedItems.size > 1) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.Black.copy(alpha = 0.72f)
                            ) {
                                Text(
                                    text = "Перетащите для изменения порядка",
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                // Bottom Caption & Send Bar
                Surface(
                    color = Color(0xFF181920),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (caption.isEmpty()) {
                                Text("Добавить подпись...", color = Color.White.copy(alpha = 0.52f), fontSize = 15.5.sp)
                            }
                            BasicTextField(
                                value = caption,
                                onValueChange = onCaptionChanged,
                                textStyle = TextStyle(color = Color.White, fontSize = 15.5.sp),
                                cursorBrush = SolidColor(AccentViolet),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Box {
                            FloatingActionButton(
                                onClick = {
                                    if (isExporting || selectedItems.isEmpty()) return@FloatingActionButton
                                    isExporting = true
                                    scope.launch {
                                        val groupId = if (selectedItems.size > 1 && !sendOptions.sendWithoutGrouping) {
                                            "album_${UUID.randomUUID().toString().take(8)}"
                                        } else null
                                        val payloads = selectedItems.mapIndexed { idx, src ->
                                            val d = draftMap[src.id] ?: MediaItemDraft(source = src)
                                            val renderedUri = if (!src.isVideo && d.snapshot.hasVisualEdits) {
                                                val maxDim = if (sendOptions.sendWithoutCompression) 3200 else if (d.isHdPhoto) 1920 else 1440
                                                MediaBitmapRenderer.renderEditedBitmapToFile(context, src.uri, d.snapshot, maxDim) ?: src.uri
                                            } else src.uri
                                            EditedMediaAttachmentPayload(
                                                originalUri = src.uri,
                                                renderedUri = renderedUri,
                                                displayName = src.displayName,
                                                isVideo = src.isVideo,
                                                caption = if (idx == 0) caption else "",
                                                isHd = if (src.isVideo) d.videoState.isHdQuality else d.isHdPhoto,
                                                sendWithoutCompression = sendOptions.sendWithoutCompression,
                                                hideWithSpoiler = sendOptions.hideWithSpoiler,
                                                groupId = groupId,
                                                trimStartMs = d.videoState.trimStartMs,
                                                trimEndMs = d.videoState.trimEndMs,
                                                videoMuted = d.videoState.isMuted,
                                                videoQualityLevel = d.videoState.qualityLevel,
                                                hasVisualEdits = d.hasAnyChanges
                                            )
                                        }
                                        isExporting = false
                                        onSendAll(payloads, sendOptions)
                                    }
                                },
                                shape = CircleShape,
                                containerColor = AccentViolet,
                                contentColor = Color.White,
                                modifier = Modifier.size(50.dp)
                            ) {
                                if (isExporting) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                } else {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Отправить")
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = AccentViolet,
                                border = BorderStroke(1.5.dp, Color(0xFF181920)),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .offset(x = (-4).dp, y = (-4).dp)
                                    .size(22.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("${selectedItems.size}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Shared 3-dot Send Options Dropdown Menu matching screenshot 090511:
 * - Просмотреть сообщение
 * - Отправить без сжатия
 * - Отправить без группировки
 * - Скрыть под спойлер
 */
@Composable
fun MediaBatchOptionsDropdown(
    expanded: Boolean,
    options: BatchSendOptions,
    showViewMessage: Boolean,
    onDismiss: () -> Unit,
    onViewMessage: () -> Unit,
    onOptionsChanged: (BatchSendOptions) -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF23242C)
    ) {
        if (showViewMessage) {
            DropdownMenuItem(
                text = { Text("Просмотреть сообщение", color = Color.White) },
                leadingIcon = { Icon(Icons.Filled.Visibility, contentDescription = null, tint = Color.White) },
                onClick = {
                    onDismiss()
                    onViewMessage()
                }
            )
        }
        DropdownMenuItem(
            text = {
                Text(
                    if (options.sendWithoutCompression) "Отправить без сжатия ✓" else "Отправить без сжатия",
                    color = if (options.sendWithoutCompression) AccentViolet else Color.White
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Filled.HighQuality,
                    contentDescription = null,
                    tint = if (options.sendWithoutCompression) AccentViolet else Color.White
                )
            },
            onClick = {
                onOptionsChanged(options.copy(sendWithoutCompression = !options.sendWithoutCompression))
                onDismiss()
            }
        )
        DropdownMenuItem(
            text = {
                Text(
                    if (options.sendWithoutGrouping) "Отправить без группировки ✓" else "Отправить без группировки",
                    color = if (options.sendWithoutGrouping) AccentViolet else Color.White
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Filled.FilterNone,
                    contentDescription = null,
                    tint = if (options.sendWithoutGrouping) AccentViolet else Color.White
                )
            },
            onClick = {
                onOptionsChanged(options.copy(sendWithoutGrouping = !options.sendWithoutGrouping))
                onDismiss()
            }
        )
        DropdownMenuItem(
            text = {
                Text(
                    if (options.hideWithSpoiler) "Скрыть под спойлер ✓" else "Скрыть под спойлер",
                    color = if (options.hideWithSpoiler) AccentViolet else Color.White
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Filled.BlurOn,
                    contentDescription = null,
                    tint = if (options.hideWithSpoiler) AccentViolet else Color.White
                )
            },
            onClick = {
                onOptionsChanged(options.copy(hideWithSpoiler = !options.hideWithSpoiler))
                onDismiss()
            }
        )
    }
}
