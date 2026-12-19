package com.example.ui.editor

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.ui.AspectRatioFrameLayout
import coil.compose.AsyncImage
import com.example.ui.components.VideoPlayerView
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun MediaEditorCanvasViewport(
    draft: MediaItemDraft,
    displayBitmap: Bitmap?,
    mainTab: EditorMainTab,
    markupSubTab: MarkupSubTab,
    isBlurGuideVisible: Boolean,
    isEyedropperActive: Boolean,
    activeBrushTool: BrushToolType,
    activeBrushColor: Color,
    activeBrushWidthNorm: Float,
    selectedShapeId: String?,
    onSelectShape: (String?) -> Unit,
    onUpdateShape: (EditorShapeItem) -> Unit,
    onAddStroke: (BrushStrokeItem) -> Unit,
    onUpdateBlur: (BlurRegionState) -> Unit,
    onUpdateCrop: (MediaCropState) -> Unit,
    onMoveSticker: (String, Offset, Float, Float) -> Unit,
    onMoveText: (String, Offset, Float, Float) -> Unit,
    onTapTextForEdit: (EditorTextItem) -> Unit,
    onEyedropperSampled: (Color) -> Unit,
    onVideoPlaybackProgress: (Boolean, Long, Long) -> Unit,
    onToggleMainControls: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snapshot = draft.snapshot
    val crop = snapshot.crop
    val tune = snapshot.tune
    val blur = snapshot.blur

    var containerSize by remember { mutableStateOf(IntSize(1, 1)) }
    val aspectRatio = remember(displayBitmap, draft.source, crop.quarterTurns) {
        val w = displayBitmap?.width ?: draft.source.width.takeIf { it > 0 } ?: 9
        val h = displayBitmap?.height ?: draft.source.height.takeIf { it > 0 } ?: 16
        val turns = ((crop.quarterTurns % 4) + 4) % 4
        if (turns == 1 || turns == 3) h.toFloat() / w.coerceAtLeast(1) else w.toFloat() / h.coerceAtLeast(1)
    }

    val latestTransform by rememberUpdatedState(crop.copy(left = 0f, top = 0f, right = 1f, bottom = 1f))
    val latestTune by rememberUpdatedState(tune)
    val latestBlur by rememberUpdatedState(blur)
    var preview by remember(displayBitmap) { mutableStateOf(displayBitmap) }
    LaunchedEffect(displayBitmap) {
        val original = displayBitmap ?: return@LaunchedEffect
        // At most one render and one pending state, even during fast slider gestures.
        snapshotFlow { Triple(latestTransform, latestTune, latestBlur) }.conflate().collect { (transform, settings, region) ->
            preview = withContext(Dispatchers.Default) {
                MediaBitmapRenderer.renderViewport(original, transform, settings, region)
            }
        }
    }
    val videoEffect = remember(draft.source.id) { EditorVideoEffect(tune, blur) }
    if (draft.source.isVideo) SideEffect { videoEffect.update(tune, blur) }

    var eyedropperNormPos by remember { mutableStateOf<Offset?>(null) }
    var eyedropperPreviewColor by remember { mutableStateOf<Color?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it },
        contentAlignment = Alignment.Center
    ) {
        // Compute fitted media frame inside container
        val maxW = containerSize.width.toFloat().coerceAtLeast(1f)
        val maxH = containerSize.height.toFloat().coerceAtLeast(1f)
        val fitSize = remember(maxW, maxH, aspectRatio) {
            val wByH = maxH * aspectRatio
            if (wByH <= maxW) {
                Size(wByH, maxH)
            } else {
                Size(maxW, maxW / aspectRatio.coerceAtLeast(0.1f))
            }
        }
        val density = LocalDensity.current
        val frameWidthDp = with(density) { fitSize.width.toDp() }
        val frameHeightDp = with(density) { fitSize.height.toDp() }

        Box(
            modifier = Modifier
                .size(frameWidthDp, frameHeightDp)
                .clipToBounds()
                .then(
                    if (mainTab == EditorMainTab.NONE && !isEyedropperActive) {
                        Modifier.pointerInput(Unit) {
                            detectTapGestures { onToggleMainControls() }
                        }
                    } else Modifier
                )
        ) {
            // 1. Media Base Layer (Photo or Video)
            val swapped = crop.quarterTurns % 2 != 0
            val transformModifier = Modifier
                .align(Alignment.Center)
                .requiredSize(if (swapped) frameHeightDp else frameWidthDp, if (swapped) frameWidthDp else frameHeightDp)
                .graphicsLayer {
                    rotationZ = crop.quarterTurns * 90f + crop.straightenerDegrees
                    val angle = Math.toRadians(kotlin.math.abs(crop.straightenerDegrees).toDouble())
                    val zoom = (kotlin.math.cos(angle) + max(aspectRatio, 1f / aspectRatio) * kotlin.math.sin(angle)).toFloat()
                    scaleX = if (crop.flipHorizontal) -zoom else zoom
                    scaleY = zoom
                }

            if (draft.source.isVideo) {
                VideoPlayerView(
                    videoUri = draft.source.uri.toString(),
                    modifier = transformModifier,
                    videoEffect = videoEffect,
                    effectRefreshKey = tune to blur,
                    autoPlay = true,
                    isLooping = true,
                    isMuted = draft.videoState.isMuted,
                    showControls = false,
                    isCircular = false,
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT,
                    trimStartMs = draft.videoState.trimStartMs,
                    trimEndMs = draft.videoState.trimEndMs,
                    onPlayerStateChanged = { playing, pos, dur ->
                        onVideoPlaybackProgress(playing, pos, dur)
                    }
                )
            } else if (preview != null) {
                Image(
                    bitmap = requireNotNull(preview).asImageBitmap(),
                    contentDescription = draft.source.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AsyncImage(
                    model = draft.source.uri,
                    contentDescription = draft.source.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = transformModifier
                )
            }

            // 2. Non-destructive Crop dimming preview when NOT actively cropping
            if (mainTab != EditorMainTab.CROP && crop.isModified) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val l = crop.left * size.width
                    val t = crop.top * size.height
                    val r = crop.right * size.width
                    val b = crop.bottom * size.height
                    drawRect(Color.Black.copy(alpha = 0.72f), Offset.Zero, Size(size.width, t))
                    drawRect(Color.Black.copy(alpha = 0.72f), Offset(0f, b), Size(size.width, size.height - b))
                    drawRect(Color.Black.copy(alpha = 0.72f), Offset(0f, t), Size(l, b - t))
                    drawRect(Color.Black.copy(alpha = 0.72f), Offset(r, t), Size(size.width - r, b - t))
                }
            }

            // 3. Vector Drawing & Shapes Layer (with interactive Draw capture when MARKUP/DRAW)
            val activePoints = remember { mutableStateListOf<Offset>() }
            val isDrawTouchEnabled = mainTab == EditorMainTab.MARKUP &&
                markupSubTab == MarkupSubTab.DRAW &&
                !isEyedropperActive &&
                activeBrushTool != BrushToolType.BLUR_TOOL

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .then(
                        if (isDrawTouchEnabled) {
                            Modifier.pointerInput(activeBrushTool, activeBrushColor, activeBrushWidthNorm) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        onSelectShape(null)
                                        activePoints.clear()
                                        activePoints.add(
                                            Offset(
                                                (start.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                                (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            )
                                        )
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        activePoints.add(
                                            Offset(
                                                (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                                (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            )
                                        )
                                    },
                                    onDragEnd = {
                                        if (activePoints.isNotEmpty()) {
                                            onAddStroke(
                                                BrushStrokeItem(
                                                    normalizedPoints = activePoints.toList(),
                                                    colorArgb = activeBrushColor.toArgb(),
                                                    strokeWidthNorm = activeBrushWidthNorm,
                                                    toolType = activeBrushTool
                                                )
                                            )
                                            activePoints.clear()
                                        }
                                    },
                                    onDragCancel = { activePoints.clear() }
                                )
                            }
                        } else Modifier
                    )
            ) {
                snapshot.strokes.forEach { stroke ->
                    drawBrushStrokeCompose(stroke)
                }
                if (activePoints.isNotEmpty()) {
                    drawBrushStrokeCompose(
                        BrushStrokeItem(
                            normalizedPoints = activePoints.toList(),
                            colorArgb = activeBrushColor.toArgb(),
                            strokeWidthNorm = activeBrushWidthNorm,
                            toolType = activeBrushTool
                        )
                    )
                }
                snapshot.shapes.forEach { shape ->
                    drawShapeCompose(shape, isSelected = (shape.id == selectedShapeId && mainTab == EditorMainTab.MARKUP))
                }
            }

            // 4. Interactive Shape Resize / Rotate Handles
            if (mainTab == EditorMainTab.MARKUP) {
                snapshot.shapes.forEach { shape ->
                    ShapeInteractionHandles(
                        shape = shape,
                        frameSize = fitSize,
                        isSelected = shape.id == selectedShapeId,
                        onSelect = { onSelectShape(shape.id) },
                        onUpdate = onUpdateShape
                    )
                }
            }

            // 5. Placed Stickers (Draggable + Pinch-scalable)
            snapshot.stickers.forEach { sticker ->
                val latestSticker by rememberUpdatedState(sticker)
                val halfSticker = with(density) { 42.dp.toPx() }
                val pxX = sticker.centerNorm.x * fitSize.width
                val pxY = sticker.centerNorm.y * fitSize.height
                Box(
                    modifier = Modifier
                        .offset { IntOffset((pxX - halfSticker).roundToInt(), (pxY - halfSticker).roundToInt()) }
                        .size(84.dp)
                        .graphicsLayer {
                            scaleX = sticker.scale
                            scaleY = sticker.scale
                            rotationZ = sticker.rotationDegrees
                        }
                        .pointerInput(sticker.id, fitSize) {
                            detectTransformGestures { _, pan, zoom, rotation ->
                                val sticker = latestSticker
                                val dx = pan.x / fitSize.width.coerceAtLeast(1f)
                                val dy = pan.y / fitSize.height.coerceAtLeast(1f)
                                onMoveSticker(
                                    sticker.id,
                                    Offset(
                                        (sticker.centerNorm.x + dx).coerceIn(0.05f, 0.95f),
                                        (sticker.centerNorm.y + dy).coerceIn(0.05f, 0.95f)
                                    ),
                                    (sticker.scale * zoom).coerceIn(0.4f, 3.2f),
                                    sticker.rotationDegrees + rotation
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(sticker.content, fontSize = 46.sp)
                }
            }

            // 6. Placed Text Overlays (Draggable, Scalable, Tap to Re-Edit)
            snapshot.texts.forEach { txt ->
                var textSize by remember(txt.id) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
                val latestText by rememberUpdatedState(txt)
                val pxX = txt.centerNorm.x * fitSize.width
                val pxY = txt.centerNorm.y * fitSize.height
                val txtColor = Color(txt.colorArgb)
                val bgColor = when (txt.bgStyle) {
                    EditorTextBgStyle.FILLED_DARK -> Color(0xFF141519).copy(alpha = 0.78f)
                    EditorTextBgStyle.FILLED_COLOR -> txtColor
                    EditorTextBgStyle.OUTLINE -> Color.Black.copy(alpha = 0.35f)
                    EditorTextBgStyle.TRANSPARENT -> Color.Transparent
                }
                val fgColor = if (txt.bgStyle == EditorTextBgStyle.FILLED_COLOR) {
                    val lum = txtColor.red * 0.299f + txtColor.green * 0.587f + txtColor.blue * 0.114f
                    if (lum > 0.6f) Color.Black else Color.White
                } else txtColor

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = bgColor,
                    modifier = Modifier
                        .offset { IntOffset((pxX - textSize.width / 2f).roundToInt(), (pxY - textSize.height / 2f).roundToInt()) }
                        .onSizeChanged { textSize = it }
                        .graphicsLayer {
                            scaleX = txt.scale
                            scaleY = txt.scale
                            rotationZ = txt.rotationDegrees
                        }
                        .pointerInput(txt.id, fitSize) {
                            detectTapGestures { onTapTextForEdit(latestText) }
                        }
                        .pointerInput(txt.id, fitSize) {
                            detectTransformGestures { _, pan, zoom, rotation ->
                                val txt = latestText
                                val dx = pan.x / fitSize.width.coerceAtLeast(1f)
                                val dy = pan.y / fitSize.height.coerceAtLeast(1f)
                                onMoveText(
                                    txt.id,
                                    Offset(
                                        (txt.centerNorm.x + dx).coerceIn(0.05f, 0.95f),
                                        (txt.centerNorm.y + dy).coerceIn(0.05f, 0.95f)
                                    ),
                                    (txt.scale * zoom).coerceIn(0.5f, 2.8f),
                                    txt.rotationDegrees + rotation
                                )
                            }
                        }
                ) {
                    Text(
                        text = txt.text,
                        color = fgColor,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = editorFontFamily(txt.fontName),
                        fontStyle = if (txt.fontName == "Italic") FontStyle.Italic else FontStyle.Normal,
                        textAlign = when (txt.alignment) {
                            EditorTextAlignment.LEFT -> TextAlign.Start
                            EditorTextAlignment.CENTER -> TextAlign.Center
                            EditorTextAlignment.RIGHT -> TextAlign.End
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // 7. Interactive Gradient Blur Manipulator Overlay (Concentric dashed circles / Linear lines)
            if (isBlurGuideVisible && blur.mode != GradientBlurMode.OFF) {
                GradientBlurGuideOverlay(
                    blur = blur,
                    frameSize = fitSize,
                    onUpdateBlur = onUpdateBlur
                )
            }

            // 8. Interactive Crop Box with White Corner Handles
            if (mainTab == EditorMainTab.CROP) {
                InteractiveCropOverlay(
                    crop = crop,
                    frameSize = fitSize,
                    onUpdateCrop = onUpdateCrop
                )
            }

            // 9. Eyedropper Touch Sampler Overlay
            if (isEyedropperActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(displayBitmap, preview) {
                            detectTapGestures { offset ->
                                val norm = Offset(
                                    (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                    (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                )
                                val sampled = MediaBitmapRenderer.samplePixelColor(preview, norm) ?: Color.White
                                onEyedropperSampled(sampled)
                            }
                        }
                        .pointerInput(displayBitmap, preview) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    val norm = Offset(
                                        (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                        (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    )
                                    eyedropperNormPos = norm
                                    eyedropperPreviewColor = MediaBitmapRenderer.samplePixelColor(preview, norm)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val norm = Offset(
                                        (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                        (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    )
                                    eyedropperNormPos = norm
                                    eyedropperPreviewColor = MediaBitmapRenderer.samplePixelColor(preview, norm)
                                },
                                onDragEnd = {
                                    eyedropperPreviewColor?.let { onEyedropperSampled(it) }
                                    eyedropperNormPos = null
                                }
                            )
                        }
                ) {
                    val pos = eyedropperNormPos
                    val previewCol = eyedropperPreviewColor
                    if (pos != null && previewCol != null) {
                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        (pos.x * fitSize.width - 28.dp.toPx()).roundToInt(),
                                        (pos.y * fitSize.height - 76.dp.toPx()).roundToInt()
                                    )
                                }
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(previewCol)
                                .border(3.dp, Color.White, CircleShape)
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawBrushStrokeCompose(stroke: BrushStrokeItem) {
    val pts = stroke.normalizedPoints
    if (pts.isEmpty()) return
    val minDim = min(size.width, size.height)
    val widthPx = (stroke.strokeWidthNorm * minDim).coerceAtLeast(3f)
    val baseColor = Color(stroke.colorArgb)

    val path = Path().apply {
        moveTo(pts.first().x * size.width, pts.first().y * size.height)
        for (i in 1 until pts.size) {
            lineTo(pts[i].x * size.width, pts[i].y * size.height)
        }
    }

    when (stroke.toolType) {
        BrushToolType.ERASER -> {
            drawPath(
                path = path,
                color = Color.Transparent,
                style = Stroke(width = widthPx * 1.45f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                blendMode = BlendMode.Clear
            )
        }
        BrushToolType.NEON -> {
            drawPath(
                path = path,
                color = baseColor.copy(alpha = (baseColor.alpha * 0.42f).coerceIn(0.15f, 0.55f)),
                style = Stroke(width = widthPx * 2.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = path,
                color = baseColor.copy(alpha = 0.85f),
                style = Stroke(width = widthPx * 1.35f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = path,
                color = Color.White,
                style = Stroke(width = widthPx * 0.58f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        BrushToolType.MARKER -> {
            drawPath(
                path = path,
                color = baseColor.copy(alpha = (baseColor.alpha * 0.44f).coerceIn(0.12f, 0.52f)),
                style = Stroke(width = widthPx * 1.9f, cap = StrokeCap.Square, join = StrokeJoin.Round)
            )
        }
        BrushToolType.ARROW -> {
            drawPath(
                path = path,
                color = baseColor,
                style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            if (pts.size >= 2) {
                val tail = pts[max(0, pts.size - 4)]
                val tip = pts.last()
                val fx = tail.x * size.width
                val fy = tail.y * size.height
                val tx = tip.x * size.width
                val ty = tip.y * size.height
                val angle = atan2((ty - fy).toDouble(), (tx - fx).toDouble())
                val spread = Math.toRadians(28.0)
                val headLen = widthPx * 3.1f
                val p1 = Offset(tx - (headLen * cos(angle - spread)).toFloat(), ty - (headLen * sin(angle - spread)).toFloat())
                val p2 = Offset(tx - (headLen * cos(angle + spread)).toFloat(), ty - (headLen * sin(angle + spread)).toFloat())
                drawLine(baseColor, Offset(tx, ty), p1, strokeWidth = widthPx, cap = StrokeCap.Round)
                drawLine(baseColor, Offset(tx, ty), p2, strokeWidth = widthPx, cap = StrokeCap.Round)
            }
        }
        BrushToolType.PEN, BrushToolType.BLUR_TOOL -> {
            if (pts.size == 1) {
                drawCircle(baseColor, radius = widthPx / 2f, center = Offset(pts[0].x * size.width, pts[0].y * size.height))
            } else {
                drawPath(
                    path = path,
                    color = baseColor,
                    style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }
}

private fun DrawScope.drawShapeCompose(shape: EditorShapeItem, isSelected: Boolean) {
    val cx = shape.centerNorm.x * size.width
    val cy = shape.centerNorm.y * size.height
    val w = (shape.widthNorm * size.width).coerceAtLeast(24f)
    val h = (shape.heightNorm * size.height).coerceAtLeast(24f)
    val minDim = min(size.width, size.height)
    val strokePx = (shape.strokeWidthNorm * minDim).coerceAtLeast(4f)
    val color = Color(shape.colorArgb)
    val style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

    rotate(degrees = shape.rotationDegrees, pivot = Offset(cx, cy)) {
        val left = cx - w / 2f
        val top = cy - h / 2f
        when (shape.type) {
            EditorShapeType.CIRCLE -> drawOval(color = color, topLeft = Offset(left, top), size = Size(w, h), style = style)
            EditorShapeType.RECTANGLE -> drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = CornerRadius(min(w, h) * 0.14f, min(w, h) * 0.14f),
                style = style
            )
            EditorShapeType.STAR -> {
                val path = Path()
                val outer = min(w, h) / 2f
                val inner = outer * 0.44f
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outer else inner
                    val a = -PI / 2.0 + i * PI / 5.0
                    val px = cx + (cos(a) * r).toFloat()
                    val py = cy + (sin(a) * r).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                drawPath(path, color = color, style = style)
            }
            EditorShapeType.CLOUD -> {
                val path = Path().apply {
                    addOval(Rect(left, top, left + w, top + h * 0.8f))
                    moveTo(cx - w * 0.18f, top + h * 0.78f)
                    lineTo(cx - w * 0.34f, top + h)
                    lineTo(cx - w * 0.02f, top + h * 0.80f)
                }
                drawPath(path, color = color, style = style)
            }
            EditorShapeType.ARROW -> {
                val start = Offset(left, cy)
                val end = Offset(left + w, cy)
                drawLine(color, start, end, strokeWidth = strokePx, cap = StrokeCap.Round)
                val headLen = min(w, h) * 0.35f
                val spread = Math.toRadians(30.0)
                drawLine(
                    color,
                    end,
                    Offset(end.x - (headLen * cos(spread)).toFloat(), end.y - (headLen * sin(spread)).toFloat()),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color,
                    end,
                    Offset(end.x - (headLen * cos(-spread)).toFloat(), end.y - (headLen * sin(-spread)).toFloat()),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
        }
        if (isSelected) {
            drawRect(
                color = Color.White.copy(alpha = 0.55f),
                topLeft = Offset(left - 6f, top - 6f),
                size = Size(w + 12f, h + 12f),
                style = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            )
        }
    }
}

@Composable
private fun ShapeInteractionHandles(
    shape: EditorShapeItem,
    frameSize: Size,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onUpdate: (EditorShapeItem) -> Unit
) {
    val latestShape by rememberUpdatedState(shape)
    val cx = shape.centerNorm.x * frameSize.width
    val cy = shape.centerNorm.y * frameSize.height
    val w = (shape.widthNorm * frameSize.width).coerceAtLeast(24f)
    val h = (shape.heightNorm * frameSize.height).coerceAtLeast(24f)

    // Body drag / select region
    Box(
        modifier = Modifier
            .offset { IntOffset((cx - w / 2f).roundToInt(), (cy - h / 2f).roundToInt()) }
            .size(
                with(LocalDensity.current) { w.toDp() },
                with(LocalDensity.current) { h.toDp() }
            )
            .pointerInput(shape.id, frameSize) {
                detectTapGestures { onSelect() }
            }
            .pointerInput(shape.id, frameSize) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onSelect()
                    onUpdate(
                        latestShape.copy(
                            centerNorm = Offset(
                                (latestShape.centerNorm.x + dragAmount.x / frameSize.width.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f),
                                (latestShape.centerNorm.y + dragAmount.y / frameSize.height.coerceAtLeast(1f)).coerceIn(0.05f, 0.95f)
                            )
                        )
                    )
                }
            }
    )

    if (!isSelected) return

    // 4 Blue Corner Resize Handles + 1 Top Green Rotation Handle (matching screenshot 090230!)
    val corners = listOf(
        Offset(cx - w / 2f, cy - h / 2f),
        Offset(cx + w / 2f, cy - h / 2f),
        Offset(cx - w / 2f, cy + h / 2f),
        Offset(cx + w / 2f, cy + h / 2f)
    )
    corners.forEachIndexed { idx, pt ->
        val sx = if (idx % 2 == 0) -1f else 1f
        val sy = if (idx < 2) -1f else 1f
        Box(
            modifier = Modifier
                .offset { IntOffset((pt.x - 16f).roundToInt(), (pt.y - 16f).roundToInt()) }
                .size(22.dp)
                .clip(CircleShape)
                .background(Color(0xFF0A84FF))
                .border(2.dp, Color.White, CircleShape)
                .pointerInput(shape.id, idx, frameSize) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val dw = (drag.x * sx * 2f) / frameSize.width.coerceAtLeast(1f)
                        val dh = (drag.y * sy * 2f) / frameSize.height.coerceAtLeast(1f)
                        onUpdate(
                            latestShape.copy(
                                widthNorm = (latestShape.widthNorm + dw).coerceIn(0.08f, 0.95f),
                                heightNorm = (latestShape.heightNorm + dh).coerceIn(0.08f, 0.95f)
                            )
                        )
                    }
                }
        )
    }

    // Green Top Rotation Handle
    Box(
        modifier = Modifier
            .offset { IntOffset((cx - 16f).roundToInt(), (cy - h / 2f - 16f).roundToInt()) }
            .size(22.dp)
            .clip(CircleShape)
            .background(Color(0xFF32D74B))
            .border(2.dp, Color.White, CircleShape)
            .pointerInput(shape.id, frameSize) {
                detectDragGestures { change, drag ->
                    change.consume()
                    onUpdate(latestShape.copy(rotationDegrees = (latestShape.rotationDegrees + drag.x * 0.6f) % 360f))
                }
            }
    )
}

@Composable
private fun GradientBlurGuideOverlay(
    blur: BlurRegionState,
    frameSize: Size,
    onUpdateBlur: (BlurRegionState) -> Unit
) {
    val cx = blur.centerX * frameSize.width
    val cy = blur.centerY * frameSize.height
    val minDim = min(frameSize.width, frameSize.height)

    val currentBlur by rememberUpdatedState(blur)
    val updateRegion by rememberUpdatedState(onUpdateBlur)
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(blur.mode, frameSize) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val blur = currentBlur
                        val dx = pan.x / frameSize.width.coerceAtLeast(1f)
                        val dy = pan.y / frameSize.height.coerceAtLeast(1f)
                        val nextInner = (blur.innerRadius * zoom).coerceIn(0.08f, 0.45f)
                        val nextOuter = (blur.outerRadius * zoom).coerceIn(nextInner + 0.08f, 0.78f)
                        updateRegion(
                            blur.copy(
                                centerX = (blur.centerX + dx).coerceIn(0.05f, 0.95f),
                                centerY = (blur.centerY + dy).coerceIn(0.05f, 0.95f),
                                innerRadius = nextInner,
                                outerRadius = nextOuter
                            )
                        )
                    }
                }
        ) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(16f, 12f), 0f)
            if (blur.mode == GradientBlurMode.RADIAL) {
                val innerR = blur.innerRadius * minDim
                val outerR = blur.outerRadius * minDim
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = innerR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5f, pathEffect = dash)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = outerR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5f, pathEffect = dash)
                )
            } else {
                val innerHalf = blur.innerRadius * minDim * 0.8f
                val outerHalf = blur.outerRadius * minDim * 1.2f
                listOf(cy - outerHalf, cy - innerHalf, cy + innerHalf, cy + outerHalf).forEach { yLine ->
                    drawLine(
                        color = Color.White.copy(alpha = 0.82f),
                        start = Offset(0f, yLine),
                        end = Offset(size.width, yLine),
                        strokeWidth = 2.5f,
                        pathEffect = dash
                    )
                }
            }
            drawCircle(color = Color.White, radius = 14f, center = Offset(cx, cy))
        }
    }
}

@Composable
private fun InteractiveCropOverlay(
    crop: MediaCropState,
    frameSize: Size,
    onUpdateCrop: (MediaCropState) -> Unit
) {
    val l = crop.left * frameSize.width
    val t = crop.top * frameSize.height
    val r = crop.right * frameSize.width
    val b = crop.bottom * frameSize.height

    val currentCrop by rememberUpdatedState(crop)
    val updateCrop by rememberUpdatedState(onUpdateCrop)
    val halfHandle = with(LocalDensity.current) { 24.dp.toPx() }
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Dimmed outer crop mask
            drawRect(Color.Black.copy(alpha = 0.58f), Offset.Zero, Size(size.width, t))
            drawRect(Color.Black.copy(alpha = 0.58f), Offset(0f, b), Size(size.width, size.height - b))
            drawRect(Color.Black.copy(alpha = 0.58f), Offset(0f, t), Size(l, b - t))
            drawRect(Color.Black.copy(alpha = 0.58f), Offset(r, t), Size(size.width - r, b - t))

            // Crop frame & 3x3 rule-of-thirds lines
            drawRect(Color.White.copy(alpha = 0.85f), Offset(l, t), Size(r - l, b - t), style = Stroke(width = 2f))
            val thirdW = (r - l) / 3f
            val thirdH = (b - t) / 3f
            for (i in 1..2) {
                drawLine(Color.White.copy(alpha = 0.35f), Offset(l + thirdW * i, t), Offset(l + thirdW * i, b), 1.5f)
                drawLine(Color.White.copy(alpha = 0.35f), Offset(l, t + thirdH * i), Offset(r, t + thirdH * i), 1.5f)
            }

            // Crisp white L-shaped corner handles (matching screenshot 090326)
            val cornerLen = 22.dp.toPx()
            val strokeW = 4.dp.toPx()
            // Top-left
            drawLine(Color.White, Offset(l, t), Offset(l + cornerLen, t), strokeW)
            drawLine(Color.White, Offset(l, t), Offset(l, t + cornerLen), strokeW)
            // Top-right
            drawLine(Color.White, Offset(r, t), Offset(r - cornerLen, t), strokeW)
            drawLine(Color.White, Offset(r, t), Offset(r, t + cornerLen), strokeW)
            // Bottom-left
            drawLine(Color.White, Offset(l, b), Offset(l + cornerLen, b), strokeW)
            drawLine(Color.White, Offset(l, b), Offset(l, b - cornerLen), strokeW)
            // Bottom-right
            drawLine(Color.White, Offset(r, b), Offset(r - cornerLen, b), strokeW)
            drawLine(Color.White, Offset(r, b), Offset(r, b - cornerLen), strokeW)
        }

        // Corner drag zones (48.dp touch targets)
        val handleOffsets = listOf(
            Offset(l, t),
            Offset(r, t),
            Offset(l, b),
            Offset(r, b)
        )
        handleOffsets.forEachIndexed { idx, pt ->
            Box(
                modifier = Modifier
                    .offset { IntOffset((pt.x - halfHandle).roundToInt(), (pt.y - halfHandle).roundToInt()) }
                    .size(48.dp)
                    .pointerInput(idx, frameSize) {
                        detectDragGestures { change, drag ->
                            val crop = currentCrop
                            change.consume()
                            val dx = drag.x / frameSize.width.coerceAtLeast(1f)
                            val dy = drag.y / frameSize.height.coerceAtLeast(1f)
                            val next = when (idx) {
                                0 -> crop.copy(
                                    left = (crop.left + dx).coerceIn(0f, crop.right - 0.15f),
                                    top = (crop.top + dy).coerceIn(0f, crop.bottom - 0.15f)
                                )
                                1 -> crop.copy(
                                    right = (crop.right + dx).coerceIn(crop.left + 0.15f, 1f),
                                    top = (crop.top + dy).coerceIn(0f, crop.bottom - 0.15f)
                                )
                                2 -> crop.copy(
                                    left = (crop.left + dx).coerceIn(0f, crop.right - 0.15f),
                                    bottom = (crop.bottom + dy).coerceIn(crop.top + 0.15f, 1f)
                                )
                                else -> crop.copy(
                                    right = (crop.right + dx).coerceIn(crop.left + 0.15f, 1f),
                                    bottom = (crop.bottom + dy).coerceIn(crop.top + 0.15f, 1f)
                                )
                            }
                            updateCrop(next)
                        }
                    }
            )
        }
    }
}

fun editorFontFamily(name: String): FontFamily = when (name) {
    "Serif", "Merriweather" -> FontFamily.Serif
    "Mono-serif", "Cutive Mono" -> FontFamily.Monospace
    "Dancing Script", "Coming Soon" -> FontFamily.Cursive
    else -> FontFamily.SansSerif
}
