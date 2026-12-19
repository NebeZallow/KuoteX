package com.example.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val AccentViolet = Color(0xFF9E7BFF)
private val StraightenerBlue = Color(0xFF4BA3E3)

/**
 * Crop Bottom Bar matching screenshots 090326 / 090334:
 * - Mirror Flip button (left) | "0,0°" + vertical tick-mark straightener ruler | 90° Rotate button (right)
 * - ОТМЕНА | СБРОС (when modified) | ГОТОВО
 */
@Composable
fun CropToolBottomBar(
    crop: MediaCropState,
    onUpdateCrop: (MediaCropState) -> Unit,
    onCancel: () -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.Black.copy(alpha = 0.88f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("crop_tool_bottom_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { onUpdateCrop(crop.copy(flipHorizontal = !crop.flipHorizontal)) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("crop_flip_button")
                ) {
                    Icon(
                        Icons.Filled.Flip,
                        contentDescription = "Отразить по горизонтали",
                        tint = if (crop.flipHorizontal) AccentViolet else Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = String.format(Locale("ru"), "%.1f°", crop.straightenerDegrees),
                        color = if (abs(crop.straightenerDegrees) > 0.05f) StraightenerBlue else Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(6.dp))
                    StraightenerTickRuler(
                        degrees = crop.straightenerDegrees,
                        onDegreesChange = { deg ->
                            val snapped = if (abs(deg) < 0.7f) 0f else deg.coerceIn(-45f, 45f)
                            onUpdateCrop(crop.copy(straightenerDegrees = snapped))
                        }
                    )
                }

                IconButton(
                    onClick = { onUpdateCrop(crop.copy(quarterTurns = (crop.quarterTurns + 1) % 4)) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("crop_rotate_90_button")
                ) {
                    Icon(
                        Icons.Filled.Rotate90DegreesCw,
                        contentDescription = "Повернуть на 90 градусов",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("crop_cancel_button")
                ) {
                    Text("ОТМЕНА", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }

                if (crop.isModified) {
                    TextButton(
                        onClick = onReset,
                        modifier = Modifier.testTag("crop_reset_button")
                    ) {
                        Text("СБРОС", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }

                TextButton(
                    onClick = onDone,
                    modifier = Modifier.testTag("crop_done_button")
                ) {
                    Text("ГОТОВО", color = AccentViolet, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun StraightenerTickRuler(
    degrees: Float,
    onDegreesChange: (Float) -> Unit
) {
    val currentDegrees by rememberUpdatedState(degrees)
    val update by rememberUpdatedState(onDegreesChange)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .testTag("straighten_ruler")
            .pointerInput(Unit) {
                var angle = 0f
                detectDragGestures(onDragStart = { angle = currentDegrees }) { change, drag ->
                    change.consume()
                    angle = (angle - drag.x * 90f / size.width.coerceAtLeast(1)).coerceIn(-45f, 45f)
                    update(angle)
                }
            }
    ) {
        val ticks = 25
        val centerIdx = ticks / 2
        val step = size.width / (ticks - 1)
        val shiftPx = -(degrees / 45f) * (size.width * 0.38f)

        for (i in 0 until ticks) {
            val x = (i * step + shiftPx).coerceIn(0f, size.width)
            val distFromCenter = abs(i - centerIdx)
            val isMajor = distFromCenter == 0
            val alpha = (1f - abs(x - size.width / 2f) / (size.width / 2f)).coerceIn(0.15f, 1f)
            val h = if (isMajor) 20.dp.toPx() else 14.dp.toPx()
            val yTop = (size.height - h) / 2f
            drawLine(
                color = if (isMajor) StraightenerBlue else Color.White.copy(alpha = 0.45f * alpha),
                start = Offset(x, yTop),
                end = Offset(x, yTop + h),
                strokeWidth = if (isMajor) 2.5.dp.toPx() else 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        // Center blue needle
        drawLine(
            color = StraightenerBlue,
            start = Offset(size.width / 2f, 2.dp.toPx()),
            end = Offset(size.width / 2f, size.height - 2.dp.toPx()),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

/**
 * Interactive Curves Overlay rendered directly over the image when Curves sub-tab is active,
 * matching screenshots 090413 / 090429 (`0.00 0.25 0.50 0.75 1.00` vertical guide columns + spline).
 */
@Composable
fun InteractiveCurvesCanvasOverlay(
    curves: CurveChannelsState,
    selectedChannel: CurveChannel,
    onUpdateCurves: (CurveChannelsState) -> Unit,
    modifier: Modifier = Modifier
) {
    val activePoints = curves.pointsFor(selectedChannel)
    val curveColor = selectedChannel.dotColor
    val latestCurves by rememberUpdatedState(curves)
    val update by rememberUpdatedState(onUpdateCurves)
    var draggedAnchorIndex by remember(selectedChannel) { mutableIntStateOf(-1) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 24.dp)
            .testTag("interactive_curves_overlay")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("curve_graph")
                .pointerInput(selectedChannel) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val index = (down.position.x * 4f / size.width.coerceAtLeast(1)).roundToInt().coerceIn(0, 4)
                        draggedAnchorIndex = index
                        fun move(y: Float) {
                            val state = latestCurves
                            val points = state.pointsFor(selectedChannel).toMutableList()
                            points[index] = (1f - y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            update(state.withChannelPoints(selectedChannel, points))
                        }
                        try {
                            move(down.position.y)
                            drag(down.id) { change ->
                                change.consume()
                                move(change.position.y)
                            }
                        } finally {
                            draggedAnchorIndex = -1
                        }
                    }
                }
        ) {
            val w = size.width
            val h = size.height

            // 5 vertical grid lines (0.00, 0.25, 0.50, 0.75, 1.00)
            for (i in 0..4) {
                val x = (i / 4f) * w
                drawLine(
                    color = Color.White.copy(alpha = 0.28f),
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Diagonal baseline reference
            drawLine(
                color = Color.White.copy(alpha = 0.25f),
                start = Offset(0f, h),
                end = Offset(w, 0f),
                strokeWidth = 1.2.dp.toPx()
            )

            // Smooth evaluated spline path
            val path = Path()
            val samples = 48
            for (i in 0..samples) {
                val xFrac = i / samples.toFloat()
                val yVal = MediaEditorMath.evaluateCurve(activePoints, xFrac)
                val px = xFrac * w
                val py = (1f - yVal) * h
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(
                path = path,
                color = curveColor,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
            )

            // 5 anchor points
            activePoints.forEachIndexed { idx, yVal ->
                val ax = (idx / 4f) * w
                val ay = (1f - yVal) * h
                if (idx == draggedAnchorIndex) {
                    drawCircle(curveColor.copy(alpha = 0.35f), 15.dp.toPx(), Offset(ax, ay))
                }
                drawCircle(color = curveColor, radius = 6.dp.toPx(), center = Offset(ax, ay))
                drawCircle(color = Color.Black.copy(alpha = 0.5f), radius = 6.dp.toPx(), center = Offset(ax, ay), style = Stroke(1.5.dp.toPx()))
            }
        }

        // Bottom X/Y live anchor values along the 5 vertical column lines (e.g. 0.00  0.25  0.73  0.75  1.00)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            activePoints.take(5).forEach { yVal ->
                Text(
                    text = String.format(Locale.US, "%.2f", yVal.coerceIn(0f, 1f)),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 11.sp
                )
            }
        }
    }
}

/**
 * Adjustments / Tune Bottom Bar matching screenshots 090356 / 090413 / 090417 / 090429:
 * - Sub-tabs: Sliders (Улучшение, Экспозиция, Контраст, Насыщенность, Теплота, Виньетка), Curves (Все/Красный/Зелёный/Синий), Blur (Откл./Радиальное/Линейное)
 * - ОТМЕНА | [Sliders] [Curves] [Blur] | ГОТОВО
 */
@Composable
fun TuneToolBottomBar(
    tuneSubTab: TuneSubTab,
    onSubTabChange: (TuneSubTab) -> Unit,
    tune: MediaTuneState,
    onUpdateTune: (MediaTuneState) -> Unit,
    selectedCurveChannel: CurveChannel,
    onSelectCurveChannel: (CurveChannel) -> Unit,
    blur: BlurRegionState,
    onUpdateBlur: (BlurRegionState) -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.Black.copy(alpha = 0.88f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("tune_tool_bottom_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            when (tuneSubTab) {
                TuneSubTab.SLIDERS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = minOf(198.dp, androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.32f))
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TuneSliderRow("Улучшение", tune.enhance, 0f..100f) {
                            onUpdateTune(tune.copy(enhance = it))
                        }
                        TuneSliderRow("Экспозиция", tune.exposure, -100f..100f) {
                            onUpdateTune(tune.copy(exposure = it))
                        }
                        TuneSliderRow("Контраст", tune.contrast, -100f..100f) {
                            onUpdateTune(tune.copy(contrast = it))
                        }
                        TuneSliderRow("Насыщенность", tune.saturation, -100f..100f) {
                            onUpdateTune(tune.copy(saturation = it))
                        }
                        TuneSliderRow("Теплота", tune.warmth, -100f..100f) {
                            onUpdateTune(tune.copy(warmth = it))
                        }
                        TuneSliderRow("Выцветание", tune.fade, 0f..100f) {
                            onUpdateTune(tune.copy(fade = it))
                        }
                        TuneSliderRow("Свет", tune.highlights, -100f..100f) {
                            onUpdateTune(tune.copy(highlights = it))
                        }
                        TuneSliderRow("Тени", tune.shadows, -100f..100f) {
                            onUpdateTune(tune.copy(shadows = it))
                        }
                        TuneSliderRow("Виньетка", tune.vignette, 0f..100f) {
                            onUpdateTune(tune.copy(vignette = it))
                        }
                        TuneSliderRow("Зернистость", tune.grain, 0f..100f) {
                            onUpdateTune(tune.copy(grain = it))
                        }
                        TuneSliderRow("Резкость", tune.sharpen, 0f..100f) {
                            onUpdateTune(tune.copy(sharpen = it))
                        }
                        Spacer(Modifier.height(4.dp))
                        TuneTintColorRow(
                            label = "Тени",
                            selectedColor = tune.shadowsTintColor,
                            onSelectColor = { onUpdateTune(tune.copy(shadowsTintColor = it)) }
                        )
                        Spacer(Modifier.height(4.dp))
                        TuneTintColorRow(
                            label = "Свет",
                            selectedColor = tune.highlightsTintColor,
                            onSelectColor = { onUpdateTune(tune.copy(highlightsTintColor = it)) }
                        )
                    }
                }
                TuneSubTab.CURVES -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CurveChannel.entries.forEach { ch ->
                            val isSelected = ch == selectedCurveChannel
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectCurveChannel(ch) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, ch.dotColor, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(ch.dotColor)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = ch.label,
                                    color = if (isSelected) Color.White else ch.dotColor.copy(alpha = 0.85f),
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
                TuneSubTab.BLUR -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            BlurModeChip(
                                label = GradientBlurMode.OFF.label,
                                icon = Icons.Filled.HorizontalRule,
                                selected = blur.mode == GradientBlurMode.OFF,
                                onClick = { onUpdateBlur(blur.copy(mode = GradientBlurMode.OFF)) }
                            )
                            BlurModeChip(
                                label = GradientBlurMode.RADIAL.label,
                                icon = Icons.Filled.BlurCircular,
                                selected = blur.mode == GradientBlurMode.RADIAL,
                                onClick = { onUpdateBlur(blur.copy(mode = GradientBlurMode.RADIAL)) }
                            )
                            BlurModeChip(
                                label = GradientBlurMode.LINEAR.label,
                                icon = Icons.Filled.BlurLinear,
                                selected = blur.mode == GradientBlurMode.LINEAR,
                                onClick = { onUpdateBlur(blur.copy(mode = GradientBlurMode.LINEAR)) }
                            )
                        }
                        if (blur.mode != GradientBlurMode.OFF) {
                            TuneSliderRow("Интенсивность", blur.intensity * 100f, 15f..100f) {
                                onUpdateBlur(blur.copy(intensity = it / 100f))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("tune_cancel_button")
                ) {
                    Text("ОТМЕНА", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = { onSubTabChange(TuneSubTab.SLIDERS) },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            Icons.Filled.Tune,
                            contentDescription = "Параметры",
                            tint = if (tuneSubTab == TuneSubTab.SLIDERS) AccentViolet else Color.White
                        )
                    }
                    IconButton(
                        onClick = { onSubTabChange(TuneSubTab.CURVES) },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            Icons.Filled.ShowChart,
                            contentDescription = "Кривые",
                            tint = if (tuneSubTab == TuneSubTab.CURVES) AccentViolet else Color.White
                        )
                    }
                    IconButton(
                        onClick = { onSubTabChange(TuneSubTab.BLUR) },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            Icons.Filled.BlurCircular,
                            contentDescription = "Размытие",
                            tint = if (tuneSubTab == TuneSubTab.BLUR) AccentViolet else Color.White
                        )
                    }
                }

                TextButton(
                    onClick = onDone,
                    modifier = Modifier.testTag("tune_done_button")
                ) {
                    Text("ГОТОВО", color = AccentViolet, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun TuneSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 14.sp,
            modifier = Modifier.width(114.dp)
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { onValueChange(it.roundToInt().toFloat()) },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.24f)
            ),
            modifier = Modifier.weight(1f).testTag("tune_$label")
                .semantics { contentDescription = label }
        )
        Text(
            value.roundToInt().toString(), color = Color.White, fontSize = 13.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.width(42.dp).clickable { onValueChange(0f.coerceIn(range)) }
        )
    }
}

private val TuneTintSwatches = listOf(
    0,
    0xFFE53935.toInt(),
    0xFFFB8C00.toInt(),
    0xFFFDD835.toInt(),
    0xFF66BB6A.toInt(),
    0xFF4DD0E1.toInt(),
    0xFF1E88E5.toInt(),
    0xFF7E57C2.toInt()
)

@Composable
private fun TuneTintColorRow(
    label: String,
    selectedColor: Int,
    onSelectColor: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 14.sp,
            modifier = Modifier.width(114.dp)
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TuneTintSwatches.forEach { argb ->
                val isSelected = selectedColor == argb
                val ringColor = if (argb == 0) Color.White else Color(argb)
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .border(2.2.dp, ringColor, CircleShape)
                        .clickable { onSelectColor(argb) },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(ringColor)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Video Trim Timeline Bar + Mute Toggle matching screenshots 090140 / 090150.
 */
@Composable
fun VideoTrimAndMuteControls(
    videoState: VideoEditState,
    currentPlayheadMs: Long,
    filmstripFrames: List<Bitmap>,
    onToggleMute: () -> Unit,
    onTrimChanged: (Long, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestVideo by rememberUpdatedState(videoState)
    val updateTrim by rememberUpdatedState(onTrimChanged)
    val totalMs = videoState.durationMs.coerceAtLeast(1L)
    val startFrac = (videoState.trimStartMs.toFloat() / totalMs).coerceIn(0f, 1f)
    val endFrac = (videoState.trimEndMs.takeIf { it > 0 } ?: totalMs).toFloat().div(totalMs).coerceIn(startFrac, 1f)
    val playFrac = (currentPlayheadMs.toFloat() / totalMs).coerceIn(startFrac, endFrac)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Left circular Mute Toggle Button
        Surface(
            shape = CircleShape,
            color = Color(0xFF1E1F24).copy(alpha = 0.88f),
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggleMute)
                .testTag("video_mute_toggle_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (videoState.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = if (videoState.isMuted) "Включить звук" else "Выключить звук",
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        // Filmstrip Timeline + Trim Handles
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF141519))
                .testTag("video_trim_timeline")
        ) {
            // Filmstrip frames row
            Row(modifier = Modifier.fillMaxSize()) {
                if (filmstripFrames.isNotEmpty()) {
                    filmstripFrames.forEach { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF282A34))
                    )
                }
            }

            // Draggable trim frame & handles overlay
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("video_trim")
                    .pointerInput(totalMs) {
                        if (totalMs <= 500L) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val start = latestVideo.trimStartMs.coerceIn(0L, totalMs - 500L)
                            val end = (latestVideo.trimEndMs.takeIf { it > 0L } ?: totalMs).coerceIn(start + 500L, totalMs)
                            val initial = down.position.x / size.width * totalMs
                            val left = abs(initial - start) <= abs(initial - end)
                            down.consume()
                            drag(down.id) { change ->
                                change.consume()
                                val time = (change.position.x / size.width * totalMs).toLong()
                                if (left) updateTrim(time.coerceIn(0L, end - 500L), end)
                                else updateTrim(start, time.coerceIn(start + 500L, totalMs))
                            }
                        }
                    }
            ) {
                val sx = startFrac * size.width
                val ex = endFrac * size.width
                val px = playFrac * size.width

                // Dim outside trimmed window
                drawRect(Color.Black.copy(alpha = 0.62f), Offset.Zero, Size(sx, size.height))
                drawRect(Color.Black.copy(alpha = 0.62f), Offset(ex, 0f), Size(size.width - ex, size.height))

                // White border around active trim window
                drawRect(
                    color = Color.White,
                    topLeft = Offset(sx, 0f),
                    size = Size((ex - sx).coerceAtLeast(8f), size.height),
                    style = Stroke(width = 2.5.dp.toPx())
                )

                // Left & Right White Handle Tabs
                val handleW = 10.dp.toPx()
                drawRect(Color.White, Offset(sx, 0f), Size(handleW, size.height))
                drawRect(Color.White, Offset(ex - handleW, 0f), Size(handleW, size.height))
                drawLine(
                    color = Color(0xFF141519),
                    start = Offset(sx + handleW / 2f, size.height * 0.28f),
                    end = Offset(sx + handleW / 2f, size.height * 0.72f),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFF141519),
                    start = Offset(ex - handleW / 2f, size.height * 0.28f),
                    end = Offset(ex - handleW / 2f, size.height * 0.72f),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Playhead line
                drawLine(
                    color = Color.White,
                    start = Offset(px, 0f),
                    end = Offset(px, size.height),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }
    }
}

/**
 * Video Quality Popover ("Небольшой размер" <-> "Высокое качество", ОТМЕНА / ГОТОВО)
 * matching screenshot 090348.
 */
@Composable
fun VideoQualityPopoverSheet(
    initialQuality: Float,
    onCancel: () -> Unit,
    onConfirm: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var quality by remember(initialQuality) { mutableFloatStateOf(initialQuality) }

    Surface(
        color = Color.Black.copy(alpha = 0.90f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("video_quality_popover")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Небольшой размер", color = Color.White, fontSize = 14.sp)
                Text("Высокое качество", color = Color.White, fontSize = 14.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "До ${VideoEditState(qualityLevel = quality).targetShortSide}p по короткой стороне",
                color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Slider(
                value = quality,
                onValueChange = { quality = it },
                valueRange = 0f..1f,
                modifier = Modifier.testTag("video_quality"),
                colors = SliderDefaults.colors(
                    thumbColor = StraightenerBlue,
                    activeTrackColor = StraightenerBlue,
                    inactiveTrackColor = StraightenerBlue.copy(alpha = 0.35f)
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onCancel) {
                    Text("ОТМЕНА", color = Color.White, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = { onConfirm(quality) }) {
                    Text("ГОТОВО", color = AccentViolet, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
