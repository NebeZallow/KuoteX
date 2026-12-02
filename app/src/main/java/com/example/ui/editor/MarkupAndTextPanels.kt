package com.example.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.roundToInt

private val AccentViolet = Color(0xFF9E7BFF)
private val FloatingPillBg = Color(0xFF1A1B1F).copy(alpha = 0.94f)

/**
 * Telegram-style Markup Top & Bottom Chrome for Draw / Stickers / Text.
 */
@Composable
fun MarkupToolChrome(
    markupSubTab: MarkupSubTab,
    canUndo: Boolean,
    activeBrushTool: BrushToolType,
    brushColor: Color,
    brushWidthNorm: Float,
    blurState: BlurRegionState,
    showQuickSwatches: Boolean,
    onUndo: () -> Unit,
    onClearAll: () -> Unit,
    onSelectSubTab: (MarkupSubTab) -> Unit,
    onSelectBrushTool: (BrushToolType) -> Unit,
    onBrushWidthChanged: (Float) -> Unit,
    onToggleQuickSwatches: () -> Unit,
    onColorSelected: (Color) -> Unit,
    onOpenFullColorPicker: () -> Unit,
    onAddShape: (EditorShapeType) -> Unit,
    onChangeBlurMode: (GradientBlurMode) -> Unit,
    onBlurIntensityChanged: (Float) -> Unit,
    onCancelMarkup: () -> Unit,
    onApplyMarkup: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showShapesDropdown by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        // Top Bar: Undo arrow & "Очистить всё"
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("editor_undo_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Отменить",
                    tint = if (canUndo) Color.White else Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(26.dp)
                )
            }

            TextButton(
                onClick = onClearAll,
                modifier = Modifier.testTag("editor_clear_all_button")
            ) {
                Text(
                    text = "Очистить всё",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Left Edge Vertical Stroke Thickness Slider (when drawing)
        if (markupSubTab == MarkupSubTab.DRAW && activeBrushTool != BrushToolType.BLUR_TOOL) {
            VerticalStrokeWidthHandle(
                strokeWidthNorm = brushWidthNorm,
                onStrokeWidthChange = onBrushWidthChanged,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 2.dp)
            )
        }

        // Bottom Markup Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Gradient Blur Sub-Selector (when Blur tool selected in Draw pill)
            AnimatedVisibility(visible = markupSubTab == MarkupSubTab.DRAW && activeBrushTool == BrushToolType.BLUR_TOOL) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        BlurModeChip(
                            label = GradientBlurMode.OFF.label,
                            icon = Icons.Filled.HorizontalRule,
                            selected = blurState.mode == GradientBlurMode.OFF,
                            onClick = { onChangeBlurMode(GradientBlurMode.OFF) }
                        )
                        BlurModeChip(
                            label = GradientBlurMode.RADIAL.label,
                            icon = Icons.Filled.BlurCircular,
                            selected = blurState.mode == GradientBlurMode.RADIAL,
                            onClick = { onChangeBlurMode(GradientBlurMode.RADIAL) }
                        )
                        BlurModeChip(
                            label = GradientBlurMode.LINEAR.label,
                            icon = Icons.Filled.BlurLinear,
                            selected = blurState.mode == GradientBlurMode.LINEAR,
                            onClick = { onChangeBlurMode(GradientBlurMode.LINEAR) }
                        )
                    }
                    if (blurState.mode != GradientBlurMode.OFF) {
                        Slider(
                            value = blurState.intensity,
                            onValueChange = onBlurIntensityChanged,
                            valueRange = 0.15f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = AccentViolet,
                                inactiveTrackColor = Color.White.copy(alpha = 0.24f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                        )
                    }
                }
            }

            // Quick 2-Row Swatch Bar OR Floating Brush Pill
            if (markupSubTab == MarkupSubTab.DRAW) {
                if (showQuickSwatches) {
                    QuickColorSwatchBar(
                        selectedColor = brushColor,
                        onColorSelected = onColorSelected,
                        onCollapse = onToggleQuickSwatches,
                        onOpenFullPicker = onOpenFullColorPicker
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = FloatingPillBg,
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .fillMaxWidth()
                            .testTag("editor_brush_pill")
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Rainbow Color Wheel Button
                            ColorWheelButton(
                                selectedColor = brushColor,
                                onClick = onToggleQuickSwatches,
                                onLongClick = onOpenFullColorPicker
                            )

                            BrushToolIcon(
                                icon = Icons.Filled.Edit,
                                description = "Ручка",
                                selected = activeBrushTool == BrushToolType.PEN,
                                onClick = { onSelectBrushTool(BrushToolType.PEN) },
                                tag = "brush_pen"
                            )
                            BrushToolIcon(
                                icon = Icons.Filled.NorthEast,
                                description = "Стрелка",
                                selected = activeBrushTool == BrushToolType.ARROW,
                                onClick = { onSelectBrushTool(BrushToolType.ARROW) },
                                tag = "brush_arrow"
                            )
                            BrushToolIcon(
                                icon = Icons.Filled.Brush,
                                description = "Маркер",
                                selected = activeBrushTool == BrushToolType.MARKER,
                                onClick = { onSelectBrushTool(BrushToolType.MARKER) },
                                tag = "brush_marker"
                            )
                            BrushToolIcon(
                                icon = Icons.Filled.AutoFixHigh,
                                description = "Неон",
                                selected = activeBrushTool == BrushToolType.NEON,
                                onClick = { onSelectBrushTool(BrushToolType.NEON) },
                                tag = "brush_neon"
                            )
                            BrushToolIcon(
                                icon = Icons.Filled.BlurCircular,
                                description = "Размытие в градиенте",
                                selected = activeBrushTool == BrushToolType.BLUR_TOOL,
                                onClick = {
                                    onSelectBrushTool(BrushToolType.BLUR_TOOL)
                                    if (blurState.mode == GradientBlurMode.OFF) {
                                        onChangeBlurMode(GradientBlurMode.RADIAL)
                                    }
                                },
                                tag = "brush_blur"
                            )
                            BrushToolIcon(
                                icon = Icons.Filled.CleaningServices,
                                description = "Ластик",
                                selected = activeBrushTool == BrushToolType.ERASER,
                                onClick = { onSelectBrushTool(BrushToolType.ERASER) },
                                tag = "brush_eraser"
                            )

                            // '+' Shape Dropdown Menu
                            Box {
                                IconButton(
                                    onClick = { showShapesDropdown = true },
                                    modifier = Modifier
                                        .size(44.dp)
                                        .testTag("brush_add_shape_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Добавить фигуру", tint = Color.White, modifier = Modifier.size(24.dp))
                                }

                                DropdownMenu(
                                    expanded = showShapesDropdown,
                                    onDismissRequest = { showShapesDropdown = false },
                                    containerColor = Color(0xFF232429)
                                ) {
                                    EditorShapeType.entries.forEach { shapeType ->
                                        val sIcon = when (shapeType) {
                                            EditorShapeType.CIRCLE -> Icons.Filled.RadioButtonUnchecked
                                            EditorShapeType.RECTANGLE -> Icons.Filled.CropSquare
                                            EditorShapeType.STAR -> Icons.Filled.StarBorder
                                            EditorShapeType.CLOUD -> Icons.Filled.ChatBubbleOutline
                                            EditorShapeType.ARROW -> Icons.Filled.NorthEast
                                        }
                                        DropdownMenuItem(
                                            text = { Text(shapeType.label, color = Color.White, fontSize = 15.sp) },
                                            leadingIcon = { Icon(sIcon, contentDescription = null, tint = Color.White) },
                                            onClick = {
                                                showShapesDropdown = false
                                                onAddShape(shapeType)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Markup Mode Bar: ✕ | РИСУНОК | СТИКЕРЫ | ТЕКСТ | ✓
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onCancelMarkup,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("markup_cancel_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Отмена", tint = Color.White, modifier = Modifier.size(24.dp))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MarkupSubTab.entries.forEach { tab ->
                        val isSelected = tab == markupSubTab
                        Text(
                            text = tab.label,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.55f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelectSubTab(tab) }
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                                .testTag("markup_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                IconButton(
                    onClick = onApplyMarkup,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("markup_confirm_button")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = "Готово", tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
fun ColorWheelButton(
    selectedColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit = onClick,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = { onLongClick() }
                )
            }
            .testTag("editor_color_wheel_button"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(32.dp)) {
            drawCircle(
                brush = Brush.sweepGradient(
                    listOf(
                        Color(0xFFFF3B30),
                        Color(0xFFFFCC00),
                        Color(0xFF34C759),
                        Color(0xFF00C7BE),
                        Color(0xFF007AFF),
                        Color(0xFFAF52DE),
                        Color(0xFFFF3B30)
                    )
                ),
                style = Stroke(width = 3.2.dp.toPx())
            )
            drawCircle(
                color = selectedColor,
                radius = (size.minDimension / 2f) - 4.5.dp.toPx()
            )
        }
    }
}

@Composable
private fun BrushToolIcon(
    icon: ImageVector,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent)
            .border(if (selected) 1.dp else 0.dp, if (selected) Color.White.copy(alpha = 0.45f) else Color.Transparent, CircleShape)
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
fun BlurModeChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) AccentViolet else Color.White,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = if (selected) AccentViolet else Color.White.copy(alpha = 0.78f),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun VerticalStrokeWidthHandle(
    strokeWidthNorm: Float,
    onStrokeWidthChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val normFrac = ((strokeWidthNorm - 0.005f) / 0.045f).coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .width(34.dp)
            .height(210.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val yFrac = 1f - (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onStrokeWidthChange(0.005f + yFrac * 0.045f)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val lineX = 4.dp.toPx()
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(lineX, 16.dp.toPx()),
                end = Offset(lineX, size.height - 16.dp.toPx()),
                strokeWidth = 2.dp.toPx()
            )
            val thumbY = (1f - normFrac) * (size.height - 32.dp.toPx()) + 16.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = 10.dp.toPx(),
                center = Offset(lineX + 2.dp.toPx(), thumbY)
            )
        }
    }
}

/**
 * Full-screen Telegram Text Overlay Editor matching screenshots 090326 / 090334.
 */
@Composable
fun TextEditorModalOverlay(
    initialText: EditorTextItem?,
    onOpenColorPicker: (Color, (Color) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSaveText: (EditorTextItem) -> Unit
) {
    var textValue by remember(initialText) { mutableStateOf(initialText?.text ?: "Ваш текст") }
    var textColor by remember(initialText) { mutableStateOf(initialText?.let { Color(it.colorArgb) } ?: Color.White) }
    var selectedFont by remember(initialText) { mutableStateOf(initialText?.fontName ?: "Mono-serif") }
    var alignment by remember(initialText) { mutableStateOf(initialText?.alignment ?: EditorTextAlignment.CENTER) }
    var bgStyle by remember(initialText) { mutableStateOf(initialText?.bgStyle ?: EditorTextBgStyle.TRANSPARENT) }
    var showFontDropdown by remember { mutableStateOf(false) }

    val availableFonts = remember {
        listOf(
            "Mono-serif", "Merriweather", "Dancing Script", "Carrois Gothic",
            "Cutive Mono", "Droid Sans", "Coming Soon", "Roboto", "Italic", "Serif", "Condensed"
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .testTag("text_editor_overlay")
    ) {
        // Top Action Bar: "Очистить" | "Готово"
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = {
                if (textValue.isEmpty()) onDismiss() else textValue = ""
            }) {
                Text("Очистить", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }

            TextButton(
                onClick = {
                    val trimmed = textValue.trim()
                    if (trimmed.isEmpty()) {
                        onDismiss()
                    } else {
                        onSaveText(
                            (initialText ?: EditorTextItem(text = trimmed)).copy(
                                text = trimmed,
                                colorArgb = textColor.toArgb(),
                                fontName = selectedFont,
                                alignment = alignment,
                                bgStyle = bgStyle
                            )
                        )
                    }
                },
                modifier = Modifier.testTag("text_editor_done_button")
            ) {
                Text("Готово", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Center Editable Dashed Box
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 28.dp)
                .border(
                    width = 1.5.dp,
                    color = Color.White.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp)
                )
        ) {
            val containerBg = when (bgStyle) {
                EditorTextBgStyle.FILLED_DARK -> Color(0xFF141519).copy(alpha = 0.78f)
                EditorTextBgStyle.FILLED_COLOR -> textColor
                EditorTextBgStyle.OUTLINE -> Color.Black.copy(alpha = 0.3f)
                EditorTextBgStyle.TRANSPARENT -> Color.Transparent
            }
            val fgColor = if (bgStyle == EditorTextBgStyle.FILLED_COLOR) {
                val lum = textColor.red * 0.299f + textColor.green * 0.587f + textColor.blue * 0.114f
                if (lum > 0.6f) Color.Black else Color.White
            } else textColor

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(containerBg)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    cursorBrush = SolidColor(AccentViolet),
                    textStyle = TextStyle(
                        color = fgColor,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = editorFontFamily(selectedFont),
                        fontStyle = if (selectedFont == "Italic") FontStyle.Italic else FontStyle.Normal,
                        textAlign = when (alignment) {
                            EditorTextAlignment.LEFT -> TextAlign.Start
                            EditorTextAlignment.CENTER -> TextAlign.Center
                            EditorTextAlignment.RIGHT -> TextAlign.End
                        }
                    )
                )
            }
        }

        // Bottom Floating Text Format Capsule (Color Wheel | Align | 'A' style | Emoji | Font Dropdown)
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = FloatingPillBg,
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ColorWheelButton(
                    selectedColor = textColor,
                    onClick = {
                        onOpenColorPicker(textColor) { chosen -> textColor = chosen }
                    }
                )

                IconButton(onClick = {
                    alignment = when (alignment) {
                        EditorTextAlignment.CENTER -> EditorTextAlignment.LEFT
                        EditorTextAlignment.LEFT -> EditorTextAlignment.RIGHT
                        EditorTextAlignment.RIGHT -> EditorTextAlignment.CENTER
                    }
                }) {
                    val alignIcon = when (alignment) {
                        EditorTextAlignment.LEFT -> Icons.AutoMirrored.Filled.FormatAlignLeft
                        EditorTextAlignment.CENTER -> Icons.Filled.FormatAlignCenter
                        EditorTextAlignment.RIGHT -> Icons.AutoMirrored.Filled.FormatAlignRight
                    }
                    Icon(alignIcon, contentDescription = "Выравнивание", tint = Color.White)
                }

                // 'A' Style Cycle Button
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when (bgStyle) {
                                EditorTextBgStyle.FILLED_DARK -> Color.White.copy(alpha = 0.18f)
                                EditorTextBgStyle.FILLED_COLOR -> AccentViolet
                                EditorTextBgStyle.OUTLINE -> Color.Black.copy(alpha = 0.45f)
                                EditorTextBgStyle.TRANSPARENT -> Color.Transparent
                            }
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .clickable {
                            bgStyle = when (bgStyle) {
                                EditorTextBgStyle.TRANSPARENT -> EditorTextBgStyle.FILLED_DARK
                                EditorTextBgStyle.FILLED_DARK -> EditorTextBgStyle.FILLED_COLOR
                                EditorTextBgStyle.FILLED_COLOR -> EditorTextBgStyle.OUTLINE
                                EditorTextBgStyle.OUTLINE -> EditorTextBgStyle.TRANSPARENT
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("A", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }

                IconButton(onClick = { textValue = "$textValue ✨" }) {
                    Icon(Icons.Filled.SentimentSatisfiedAlt, contentDescription = "Добавить эмодзи", tint = Color.White)
                }

                Box {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { showFontDropdown = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = selectedFont,
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontFamily = editorFontFamily(selectedFont),
                                maxLines = 1
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Filled.UnfoldMore, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }

                    DropdownMenu(
                        expanded = showFontDropdown,
                        onDismissRequest = { showFontDropdown = false },
                        containerColor = Color(0xFF25262C)
                    ) {
                        availableFonts.forEach { font ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = font,
                                        color = if (font == selectedFont) AccentViolet else Color.White,
                                        fontFamily = editorFontFamily(font),
                                        fontSize = 15.sp
                                    )
                                },
                                onClick = {
                                    selectedFont = font
                                    showFontDropdown = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Telegram-style Stickers / Emoji / GIF Overlay Picker Sheet (matching screenshots 090311 / 090318).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerEmojiGifBottomSheet(
    onDismiss: () -> Unit,
    onPickedSticker: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableStateOf("Стикеры") }
    var searchQuery by remember { mutableStateOf("") }

    val emojiList = remember {
        listOf(
            "😀", "😃", "😄", "😁", "😅", "😂", "🤣", "🥲",
            "🥹", "😊", "😍", "🥰", "😘", "😎", "🤩", "🥳",
            "🔥", "✨", "💯", "❤️", "💜", "🎉", "🚀", "👍",
            "👏", "🙌", "🤝", "🫶", "👑", "💎", "⚡", "🌈"
        )
    }
    val stickerList = remember {
        listOf(
            "🦊", "🐺", "🐻", "🐼", "🦁", "🐯", "🐸", "🦄",
            "🐲", "👾", "🤖", "👻", "🎭", "🎪", "🏆", "🎁",
            "💥", "💫", "🔮", "🪩", "🎧", "📸", "🎬", "🦋"
        )
    }
    val gifCards = remember {
        listOf(
            "https://media.giphy.com/media/JIX9t2j0ZTN9S/giphy.gif" to "Котик",
            "https://media.giphy.com/media/13CoXDiaCcCoyk/giphy.gif" to "Вайб",
            "https://media.giphy.com/media/3oriO0OEd9QIDdllqo/giphy.gif" to "Мяу",
            "https://media.giphy.com/media/l0MYt5jPR6QX5pnqM/giphy.gif" to "Вечеринка",
            "https://media.giphy.com/media/26ufdipQqU2lhNA4g/giphy.gif" to "Вау",
            "https://media.giphy.com/media/ICOgUNjpvO0PC/giphy.gif" to "Привет"
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1F2025),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.28f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 520.dp)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .testTag("sticker_emoji_gif_sheet")
        ) {
            // Search Bar
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF2B2C33),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text("Поиск", color = Color.White.copy(alpha = 0.5f), fontSize = 14.5.sp)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                            cursorBrush = SolidColor(AccentViolet),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            when (selectedTab) {
                "Эмодзи" -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(7),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(emojiList) { e ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF292A31))
                                    .clickable { onPickedSticker(e) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(e, fontSize = 24.sp)
                            }
                        }
                    }
                }
                "Стикеры" -> {
                    Text(
                        "Недавние",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(5),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(stickerList) { s ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF292A31))
                                    .clickable { onPickedSticker(s) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(s, fontSize = 34.sp)
                            }
                        }
                    }
                }
                else -> {
                    val filteredGifs = remember(searchQuery) {
                        if (searchQuery.isBlank()) gifCards
                        else gifCards.filter { it.second.contains(searchQuery, ignoreCase = true) }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(filteredGifs) { (url, title) ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1.15f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF292A31))
                                    .clickable { onPickedSticker("🎬 $title") },
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = url,
                                    contentDescription = title,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.Black.copy(alpha = 0.6f),
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(4.dp)
                                ) {
                                    Text(
                                        "GIF",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Bottom Tabs: Эмодзи | Стикеры | GIF
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("Эмодзи", "Стикеры", "GIF").forEach { tab ->
                    val isSelected = tab == selectedTab
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSelected) Color(0xFF33353D) else Color.Transparent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { selectedTab = tab }
                    ) {
                        Text(
                            text = tab,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.6f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
