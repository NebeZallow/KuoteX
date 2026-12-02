package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val SheetSurfaceBg = Color(0xFF212226)
private val ControlChipBg = Color(0xFF323338)

val EditorQuickSwatches: List<Color> = listOf(
    Color(0xFFFF453A), Color(0xFFFF9F0A), Color(0xFFFFD60A), Color(0xFF32D74B), Color(0xFF64D2FF), Color(0xFF0A84FF), Color(0xFFBF5AF2),
    Color(0xFF000000), Color(0xFFFFFFFF), Color(0xFF1C1C28), Color(0xFF4A252E), Color(0xFFD9A682), Color(0xFF7CA7FF), Color(0xFFA78BFA)
)

/**
 * Telegram-style 2-row quick color swatch capsule (`<` | 14 swatches | `+`).
 */
@Composable
fun QuickColorSwatchBar(
    selectedColor: Color,
    onColorSelected: (Color) -> Unit,
    onCollapse: () -> Unit,
    onOpenFullPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        IconButton(
            onClick = onCollapse,
            modifier = Modifier
                .size(48.dp)
                .testTag("quick_swatch_back")
        ) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Назад к кистям",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF1A1B1F).copy(alpha = 0.94f),
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
            modifier = Modifier.weight(1f)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(EditorQuickSwatches.take(7), EditorQuickSwatches.drop(7)).forEach { rowColors ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        rowColors.forEach { swatch ->
                            val isSelected = (swatch.toArgb() and 0x00FFFFFF) == (selectedColor.toArgb() and 0x00FFFFFF)
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.22f),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        onColorSelected(swatch.copy(alpha = selectedColor.alpha.coerceAtLeast(0.15f)))
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .border(1.5.dp, Color(0xFF141519), CircleShape)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        IconButton(
            onClick = onOpenFullPicker,
            modifier = Modifier
                .size(48.dp)
                .testTag("quick_swatch_open_full_picker")
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = "Открыть полную палитру",
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

/**
 * Full 3-tab Telegram Color Picker Bottom Sheet:
 * - ПАЛИТРА: 12x10 preset color matrix + grayscale top row
 * - СПЕКТР: 2D full-spectrum hue/saturation/lightness gradient + draggable white-bordered ring
 * - ШКАЛА: RGB gradient sliders (КРАСНЫЙ, ЗЕЛЁНЫЙ, СИНИЙ) + numeric inputs + #RRGGBB + Eyedropper
 * - Shared Alpha checkerboard slider + ✓ confirm button
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorColorPickerSheet(
    initialColor: Color,
    supportsEyedropper: Boolean = true,
    onDismiss: () -> Unit,
    onRequestEyedropper: () -> Unit = {},
    onColorConfirmed: (Color) -> Unit
) {
    var activeTab by remember { mutableStateOf(ColorPickerTab.PALETTE) }
    var workingColor by remember(initialColor) { mutableStateOf(initialColor) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SheetSurfaceBg,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.28f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 14.dp)
                .testTag("editor_color_picker_sheet")
        ) {
            when (activeTab) {
                ColorPickerTab.PALETTE -> PaletteGridSection(
                    selectedColor = workingColor,
                    onPick = { picked ->
                        workingColor = picked.copy(alpha = workingColor.alpha.coerceAtLeast(0.15f))
                    }
                )
                ColorPickerTab.SPECTRUM -> SpectrumCanvasSection(
                    selectedColor = workingColor,
                    onPick = { picked ->
                        workingColor = picked.copy(alpha = workingColor.alpha)
                    }
                )
                ColorPickerTab.SCALE -> RgbScaleSection(
                    selectedColor = workingColor,
                    onColorChanged = { workingColor = it }
                )
            }

            Spacer(Modifier.height(14.dp))

            // Shared Alpha / Opacity Checkerboard Slider
            AlphaCheckerboardSlider(
                color = workingColor,
                onAlphaChanged = { newAlpha ->
                    workingColor = workingColor.copy(alpha = newAlpha.coerceIn(0.05f, 1f))
                }
            )

            Spacer(Modifier.height(14.dp))

            // Bottom Tab Bar: [Eyedropper] | ПАЛИТРА | СПЕКТР | ШКАЛА | [✓]
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (supportsEyedropper) {
                    IconButton(
                        onClick = {
                            onDismiss()
                            onRequestEyedropper()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("color_picker_eyedropper_button")
                    ) {
                        Icon(
                            Icons.Filled.Colorize,
                            contentDescription = "Пипетка",
                            tint = Color.White
                        )
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ColorPickerTab.entries.forEach { tab ->
                        val isSelected = tab == activeTab
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { activeTab = tab }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .testTag("color_picker_tab_${tab.name.lowercase()}")
                        ) {
                            Text(
                                text = tab.label,
                                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.6f),
                                fontSize = 12.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(2.dp)
                                    .background(
                                        if (isSelected) Color.White else Color.Transparent,
                                        RoundedCornerShape(1.dp)
                                    )
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { onColorConfirmed(workingColor) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("color_picker_confirm_button")
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = "Применить цвет",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun PaletteGridSection(
    selectedColor: Color,
    onPick: (Color) -> Unit
) {
    val gridRows = remember {
        val cols = 12
        val grayscale = (0 until cols).map { c ->
            val v = 1f - c / (cols - 1).toFloat()
            Color(v, v, v, 1f)
        }
        val hues = floatArrayOf(195f, 220f, 260f, 295f, 340f, 4f, 22f, 38f, 52f, 66f, 84f, 118f)
        val rows = mutableListOf(grayscale)
        for (r in 0 until 9) {
            val lightness = 0.24f + (r / 8f) * 0.62f
            val saturation = 0.90f - (r / 8f) * 0.14f
            rows += hues.map { h -> hslToColor(h, saturation, lightness) }
        }
        rows
    }

    val selectedRgb = selectedColor.toArgb() and 0x00FFFFFF

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
    ) {
        gridRows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEach { cellColor ->
                    val isMatch = (cellColor.toArgb() and 0x00FFFFFF) == selectedRgb
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1.15f)
                            .background(cellColor)
                            .then(
                                if (isMatch) Modifier.border(2.dp, Color.White) else Modifier
                            )
                            .clickable { onPick(cellColor) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SpectrumCanvasSection(
    selectedColor: Color,
    onPick: (Color) -> Unit
) {
    val initialPos = remember(selectedColor) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(selectedColor.toArgb(), hsv)
        val normY = (hsv[0] / 360f).coerceIn(0f, 1f)
        val normX = (0.5f + (1f - hsv[1]) * -0.42f + (1f - hsv[2]) * 0.42f).coerceIn(0.04f, 0.96f)
        Offset(normX, normY)
    }
    var pointerNorm by remember { mutableStateOf(initialPos) }

    fun colorAt(nx: Float, ny: Float): Color {
        val x = nx.coerceIn(0f, 1f)
        val y = ny.coerceIn(0f, 1f)
        val hue = (y * 360f).coerceIn(0f, 359.9f)
        return when {
            x < 0.18f -> {
                val sat = (x / 0.18f).coerceIn(0f, 1f)
                val base = hslToColor(hue, 1f, 0.5f)
                androidx.compose.ui.graphics.lerp(Color.White, base, sat)
            }
            x > 0.82f -> {
                val dark = ((x - 0.82f) / 0.18f).coerceIn(0f, 1f)
                val base = hslToColor(hue, 1f, 0.5f)
                androidx.compose.ui.graphics.lerp(base, Color.Black, dark)
            }
            else -> {
                hslToColor(hue, 1f, 0.52f)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .clip(RoundedCornerShape(14.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val nx = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val ny = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        pointerNorm = Offset(nx, ny)
                        onPick(colorAt(nx, ny))
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        pointerNorm = Offset(nx, ny)
                        onPick(colorAt(nx, ny))
                    }
                }
        ) {
            // Vertical rainbow hue sweep
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFFF1744),
                        Color(0xFFFF9100),
                        Color(0xFFFFEA00),
                        Color(0xFF00E676),
                        Color(0xFF00E5FF),
                        Color(0xFF2979FF),
                        Color(0xFFD500F9),
                        Color(0xFFFF1744)
                    )
                )
            )
            // Left white fade
            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.00f to Color.White,
                        0.18f to Color.Transparent,
                        0.82f to Color.Transparent,
                        1.00f to Color.Black
                    )
                )
            )

            val cx = pointerNorm.x * size.width
            val cy = pointerNorm.y * size.height
            drawCircle(
                color = selectedColor.copy(alpha = 1f),
                radius = 16.dp.toPx(),
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color.White,
                radius = 16.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 3.5.dp.toPx())
            )
        }
    }
}

@Composable
private fun RgbScaleSection(
    selectedColor: Color,
    onColorChanged: (Color) -> Unit
) {
    var r by remember(selectedColor) { mutableIntStateOf((selectedColor.red * 255f).roundToInt().coerceIn(0, 255)) }
    var g by remember(selectedColor) { mutableIntStateOf((selectedColor.green * 255f).roundToInt().coerceIn(0, 255)) }
    var b by remember(selectedColor) { mutableIntStateOf((selectedColor.blue * 255f).roundToInt().coerceIn(0, 255)) }
    var hexInput by remember(selectedColor) {
        mutableStateOf(String.format("%02X%02X%02X", r, g, b))
    }

    fun emitRgb(nr: Int, ng: Int, nb: Int) {
        r = nr.coerceIn(0, 255)
        g = ng.coerceIn(0, 255)
        b = nb.coerceIn(0, 255)
        hexInput = String.format("%02X%02X%02X", r, g, b)
        onColorChanged(Color(r / 255f, g / 255f, b / 255f, selectedColor.alpha))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RgbGradientSliderRow(
            label = "КРАСНЫЙ",
            value = r,
            startColor = Color(0f, g / 255f, b / 255f),
            endColor = Color(1f, g / 255f, b / 255f),
            thumbColor = Color(r / 255f, g / 255f, b / 255f),
            onValueChange = { emitRgb(it, g, b) }
        )
        RgbGradientSliderRow(
            label = "ЗЕЛЁНЫЙ",
            value = g,
            startColor = Color(r / 255f, 0f, b / 255f),
            endColor = Color(r / 255f, 1f, b / 255f),
            thumbColor = Color(r / 255f, g / 255f, b / 255f),
            onValueChange = { emitRgb(r, it, b) }
        )
        RgbGradientSliderRow(
            label = "СИНИЙ",
            value = b,
            startColor = Color(r / 255f, g / 255f, 0f),
            endColor = Color(r / 255f, g / 255f, 1f),
            thumbColor = Color(r / 255f, g / 255f, b / 255f),
            onValueChange = { emitRgb(r, g, it) }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "КОД ЦВЕТА #",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.width(10.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ControlChipBg,
                modifier = Modifier.width(104.dp)
            ) {
                BasicTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val filtered = raw.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                        hexInput = filtered
                        if (filtered.length == 6) {
                            runCatching {
                                val parsed = android.graphics.Color.parseColor("#$filtered")
                                val nr = android.graphics.Color.red(parsed)
                                val ng = android.graphics.Color.green(parsed)
                                val nb = android.graphics.Color.blue(parsed)
                                r = nr; g = ng; b = nb
                                onColorChanged(Color(nr / 255f, ng / 255f, nb / 255f, selectedColor.alpha))
                            }
                        }
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    ),
                    cursorBrush = SolidColor(Color(0xFF9E7BFF)),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun RgbGradientSliderRow(
    label: String,
    value: Int,
    startColor: Color,
    endColor: Color,
    thumbColor: Color,
    onValueChange: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(startColor, endColor) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                onValueChange((frac * 255f).roundToInt())
                            }
                        }
                        .pointerInput(startColor, endColor) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                onValueChange((frac * 255f).roundToInt())
                            }
                        }
                ) {
                    val trackH = 12.dp.toPx()
                    val topY = (size.height - trackH) / 2f
                    drawRoundRect(
                        brush = Brush.horizontalGradient(listOf(startColor, endColor)),
                        topLeft = Offset(0f, topY),
                        size = Size(size.width, trackH),
                        cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                    )
                    val cx = (value / 255f) * size.width
                    val r = 13.dp.toPx()
                    drawCircle(color = thumbColor, radius = r, center = Offset(cx, size.height / 2f))
                    drawCircle(color = Color.White, radius = r, center = Offset(cx, size.height / 2f), style = Stroke(width = 3.dp.toPx()))
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ControlChipBg,
                modifier = Modifier.width(68.dp)
            ) {
                Text(
                    text = "$value",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun AlphaCheckerboardSlider(
    color: Color,
    onAlphaChanged: (Float) -> Unit
) {
    val opaque = color.copy(alpha = 1f)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0.05f, 1f)
                    onAlphaChanged(frac)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0.05f, 1f)
                    onAlphaChanged(frac)
                }
            }
    ) {
        val barH = 14.dp.toPx()
        val topY = (size.height - barH) / 2f
        val cellSize = barH / 2f
        val cols = (size.width / cellSize).toInt().coerceAtLeast(1)

        for (c in 0..cols) {
            for (r in 0..1) {
                val isLight = (c + r) % 2 == 0
                drawRect(
                    color = if (isLight) Color(0xFFB5B5B5) else Color(0xFF4B4B4B),
                    topLeft = Offset(c * cellSize, topY + r * cellSize),
                    size = Size(cellSize, cellSize)
                )
            }
        }

        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(opaque.copy(alpha = 0f), opaque)),
            topLeft = Offset(0f, topY),
            size = Size(size.width, barH),
            cornerRadius = CornerRadius(barH / 2f, barH / 2f)
        )

        val thumbX = color.alpha.coerceIn(0.05f, 1f) * size.width
        val r = 13.dp.toPx()
        drawCircle(color = opaque, radius = r, center = Offset(thumbX, size.height / 2f))
        drawCircle(color = Color.White, radius = r, center = Offset(thumbX, size.height / 2f), style = Stroke(width = 3.dp.toPx()))
    }
}

private fun hslToColor(h: Float, s: Float, l: Float): Color {
    val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f
    )
}
