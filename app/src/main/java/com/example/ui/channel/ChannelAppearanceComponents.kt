package com.example.ui.channel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Telegram-style circular color swatch supporting solid, 2-tone diagonal split,
 * and 3-tone rotated center diamond variants.
 */
@Composable
fun MultiToneColorSwatch(
    scheme: MessageColorScheme,
    selected: Boolean,
    isDarkSurface: Boolean,
    size: Dp = 40.dp,
    onClick: () -> Unit
) {
    val ringColor = if (selected) Color(0xFF9F6BFF) else Color.Transparent
    val innerBorder = if (isDarkSurface) Color(0xFF1A1D24) else Color.White

    Box(
        modifier = Modifier
            .size(size + 8.dp)
            .clip(CircleShape)
            .border(width = if (selected) 2.5.dp else 0.dp, color = ringColor, shape = CircleShape)
            .clickable(onClick = onClick)
            .padding(4.dp)
            .testTag("message_color_swatch_${scheme.id}"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .border(1.dp, innerBorder.copy(alpha = 0.25f), CircleShape)
        ) {
            val w = this.size.width
            val h = this.size.height
            when {
                scheme.isThreeTone && scheme.stripeColors.size >= 3 -> {
                    val topColor = scheme.stripeColors[0]
                    val bottomColor = scheme.stripeColors[1]
                    val centerColor = scheme.stripeColors[2]
                    val topPath = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(w, 0f)
                        lineTo(0f, h)
                        close()
                    }
                    val bottomPath = Path().apply {
                        moveTo(w, 0f)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(topPath, color = topColor)
                    drawPath(bottomPath, color = bottomColor)
                    val cx = w / 2f
                    val cy = h / 2f
                    val r = w * 0.24f
                    val diamond = Path().apply {
                        moveTo(cx, cy - r)
                        lineTo(cx + r, cy)
                        lineTo(cx, cy + r)
                        lineTo(cx - r, cy)
                        close()
                    }
                    drawPath(diamond, color = centerColor)
                }
                scheme.stripeColors.size >= 2 -> {
                    val topPath = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(w, 0f)
                        lineTo(0f, h)
                        close()
                    }
                    val bottomPath = Path().apply {
                        moveTo(w, 0f)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    drawPath(topPath, color = scheme.stripeColors[0])
                    drawPath(bottomPath, color = scheme.stripeColors[1])
                }
                else -> {
                    drawRect(color = scheme.accentColor)
                }
            }
        }
    }
}

/**
 * Swatch for the 16-color Profile Header 2-row selector.
 */
@Composable
fun ProfileHeaderColorSwatch(
    scheme: ProfileHeaderColorScheme,
    selected: Boolean,
    size: Dp = 36.dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size + 6.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 2.5.dp else 0.dp,
                color = if (selected) Color(0xFF9F6BFF) else Color.Transparent,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(3.dp)
            .testTag("profile_color_swatch_${scheme.id}"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
        ) {
            val w = this.size.width
            val h = this.size.height
            if (scheme.isTwoTone) {
                val topPath = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(w, 0f)
                    lineTo(0f, h)
                    close()
                }
                val bottomPath = Path().apply {
                    moveTo(w, 0f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(topPath, color = scheme.primaryColor)
                drawPath(bottomPath, color = scheme.secondaryColor)
            } else {
                drawRect(color = scheme.primaryColor)
            }
        }
    }
}

/**
 * Vertical quote accent bar supporting 1-tone solid or 2-/3-tone diagonal Telegram stripes.
 */
@Composable
fun StripedQuoteAccentBar(
    stripeColors: List<Color>,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .width(3.5.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(2.dp))
    ) {
        if (stripeColors.size <= 1) {
            drawRect(color = stripeColors.firstOrNull() ?: Color(0xFF3E95EA))
        } else {
            val stripeH = 8.dp.toPx()
            val totalH = size.height
            var y = -stripeH
            var idx = 0
            while (y < totalH + stripeH) {
                val color = stripeColors[idx % stripeColors.size]
                val path = Path().apply {
                    moveTo(0f, y)
                    lineTo(size.width, y - size.width * 0.8f)
                    lineTo(size.width, y - size.width * 0.8f + stripeH)
                    lineTo(0f, y + stripeH)
                    close()
                }
                drawPath(path, color = color)
                y += stripeH
                idx++
            }
        }
    }
}

/**
 * Deterministic scattered pattern of a chosen background emoji (used in Profile Card & Quote Watermark).
 */
@Composable
fun EmojiWatermarkScatterLayer(
    emoji: String?,
    modifier: Modifier = Modifier,
    alpha: Float = 0.2f,
    densityScale: Int = 8
) {
    if (emoji.isNullOrBlank()) return

    val placements = remember(densityScale) {
        listOf(
            Triple(0.08f, 0.14f, -14f),
            Triple(0.24f, 0.34f, 12f),
            Triple(0.16f, 0.72f, -8f),
            Triple(0.76f, 0.16f, 16f),
            Triple(0.88f, 0.38f, -18f),
            Triple(0.74f, 0.74f, 10f),
            Triple(0.38f, 0.12f, 8f),
            Triple(0.62f, 0.14f, -10f),
            Triple(0.34f, 0.82f, -12f),
            Triple(0.65f, 0.86f, 14f)
        ).take(densityScale.coerceIn(4, 10))
    }

    BoxWithConstraints(modifier = modifier.alpha(alpha)) {
        val w = maxWidth
        val h = maxHeight
        placements.forEachIndexed { index, (px, py, rot) ->
            val fontSp = if (index % 2 == 0) 15.sp else 12.sp
            Text(
                text = emoji,
                fontSize = fontSp,
                modifier = Modifier
                    .offset(x = w * px, y = h * py)
                    .graphicsLayer { rotationZ = rot }
            )
        }
    }
}

@Composable
fun WallpaperLuxuryEdgeFadeOverlay(
    fadeColor: Color,
    modifier: Modifier = Modifier,
    edgeIntensity: Float = 1f
) {
    val scale = edgeIntensity.coerceIn(0.25f, 1.25f)
    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val maxDim = kotlin.math.max(w, h).coerceAtLeast(1f)
            val verticalBrush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to fadeColor.copy(alpha = (0.88f * scale).coerceIn(0f, 0.96f)),
                    0.09f to fadeColor.copy(alpha = (0.54f * scale).coerceIn(0f, 0.90f)),
                    0.20f to fadeColor.copy(alpha = (0.16f * scale).coerceIn(0f, 0.80f)),
                    0.32f to Color.Transparent,
                    0.70f to Color.Transparent,
                    0.82f to fadeColor.copy(alpha = (0.22f * scale).coerceIn(0f, 0.80f)),
                    0.92f to fadeColor.copy(alpha = (0.62f * scale).coerceIn(0f, 0.92f)),
                    1.00f to fadeColor.copy(alpha = (0.92f * scale).coerceIn(0f, 0.98f))
                ),
                startY = 0f,
                endY = h
            )
            val horizontalBrush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to fadeColor.copy(alpha = (0.58f * scale).coerceIn(0f, 0.85f)),
                    0.07f to fadeColor.copy(alpha = (0.22f * scale).coerceIn(0f, 0.65f)),
                    0.16f to Color.Transparent,
                    0.84f to Color.Transparent,
                    0.93f to fadeColor.copy(alpha = (0.22f * scale).coerceIn(0f, 0.65f)),
                    1.00f to fadeColor.copy(alpha = (0.58f * scale).coerceIn(0f, 0.85f))
                ),
                startX = 0f,
                endX = w
            )
            val vignetteCenter = Offset(w * 0.5f, h * 0.48f)
            val vignetteBrush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to Color.Transparent,
                    0.56f to Color.Transparent,
                    0.86f to fadeColor.copy(alpha = (0.28f * scale).coerceIn(0f, 0.72f)),
                    1.00f to fadeColor.copy(alpha = (0.64f * scale).coerceIn(0f, 0.88f))
                ),
                center = vignetteCenter,
                radius = maxDim * 0.76f
            )
            onDrawBehind {
                drawRect(brush = verticalBrush)
                drawRect(brush = horizontalBrush)
                drawRect(brush = vignetteBrush)
            }
        }
    )
}

/**
 * Renders the channel chat background for both the live preview card and ChatScreen:
 * - "none": clean solid/theme canvas
 * - "custom_gallery": saved photo from gallery with optional blur, dimming scrim, and luxury 4-edge gradient fade
 * - Preset wallpaper: rich gradient + ambient depth + edge-faded Telegram vector pattern + luxury 4-edge gradient fade
 */
@Composable
fun ChannelWallpaperCanvas(
    wallpaperId: String,
    customUri: String?,
    blurRadiusDp: Float,
    dimAlpha: Float,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    edgeFadeEnabled: Boolean = true
) {
    val context = LocalContext.current
    val preset = remember(wallpaperId) { TelegramWallpapers.getPreset(wallpaperId) }
    val fadeBaseColor = if (isDark) Color(0xFF070A10) else Color(0xFFD5EBD6)

    Box(
        modifier = modifier
            .background(fadeBaseColor)
    ) {
        if (wallpaperId == "custom_gallery" && !customUri.isNullOrBlank()) {
            val blurModifier = if (blurRadiusDp > 0.5f) {
                Modifier.blur(blurRadiusDp.dp)
            } else {
                Modifier
            }
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(customUri)
                    .crossfade(120)
                    .build(),
                contentDescription = "Обои канала из галереи",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(blurModifier)
            )
            if (dimAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimAlpha.coerceIn(0f, 0.85f)))
                )
            }
        } else {
            val gradient = if (isDark) preset.previewGradient else preset.lightGradient
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(gradient))
            )

            // Ambient luxury radial highlights matching the wallpaper tone (cached)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val minDim = kotlin.math.min(w, h).coerceAtLeast(1f)
                        val accentTop = gradient.firstOrNull() ?: Color(0xFF1D283A)
                        val accentBottom = gradient.lastOrNull() ?: Color(0xFF0E1522)
                        val center1 = Offset(w * 0.24f, h * 0.28f)
                        val radius1 = minDim * 0.72f
                        val brush1 = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.045f else 0.18f),
                                accentTop.copy(alpha = 0.0f)
                            ),
                            center = center1,
                            radius = radius1
                        )
                        val center2 = Offset(w * 0.78f, h * 0.70f)
                        val radius2 = minDim * 0.78f
                        val brush2 = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF7C5CFF).copy(alpha = if (isDark) 0.06f else 0.08f),
                                accentBottom.copy(alpha = 0.0f)
                            ),
                            center = center2,
                            radius = radius2
                        )
                        onDrawBehind {
                            drawCircle(brush = brush1, center = center1, radius = radius1)
                            drawCircle(brush = brush2, center = center2, radius = radius2)
                        }
                    }
            )

            if (preset.patternType != "none") {
                val baseAlpha = if (isDark) 0.055f else 0.11f
                val baseColor = if (isDark) Color.White else Color(0xFF2D5937)
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (blurRadiusDp > 0.5f) Modifier.blur((blurRadiusDp * 0.5f).dp) else Modifier)
                ) {
                    val stepX = 64.dp.toPx()
                    val stepY = 64.dp.toPx()
                    var row = 0
                    var y = stepY * 0.5f
                    while (y < size.height) {
                        var col = 0
                        var x = stepX * 0.45f + (if (row % 2 == 1) stepX * 0.48f else 0f)
                        val normY = (y / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val edgeY = (minOf(normY, 1f - normY) / 0.22f).coerceIn(0.15f, 1f)
                        while (x < size.width) {
                            val normX = (x / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                            val edgeX = (minOf(normX, 1f - normX) / 0.14f).coerceIn(0.20f, 1f)
                            val cellTint = baseColor.copy(alpha = baseAlpha * edgeX * edgeY)

                            when (preset.patternType) {
                                "cyber_grid", "matrix" -> {
                                    // Subtle glowing nodes & fine crosshairs (instead of harsh boxes)
                                    val r = 2.2f
                                    drawCircle(color = cellTint.copy(alpha = cellTint.alpha * 1.35f), radius = r, center = Offset(x, y))
                                    if ((row + col) % 2 == 0) {
                                        drawLine(
                                            color = cellTint.copy(alpha = cellTint.alpha * 0.6f),
                                            start = Offset(x - 10f, y),
                                            end = Offset(x + 10f, y),
                                            strokeWidth = 1.1f
                                        )
                                        drawLine(
                                            color = cellTint.copy(alpha = cellTint.alpha * 0.6f),
                                            start = Offset(x, y - 10f),
                                            end = Offset(x, y + 10f),
                                            strokeWidth = 1.1f
                                        )
                                    }
                                }
                                "hearts" -> {
                                    drawCircle(color = cellTint, radius = 8f, center = Offset(x - 4.5f, y), style = Stroke(width = 1.3f))
                                    drawCircle(color = cellTint, radius = 8f, center = Offset(x + 4.5f, y), style = Stroke(width = 1.3f))
                                }
                                "stars", "aurora" -> {
                                    val r = 9.5f
                                    for (i in 0 until 4) {
                                        val angle = i * (PI / 4.0)
                                        drawLine(
                                            color = cellTint,
                                            start = Offset(x - (cos(angle) * r).toFloat(), y - (sin(angle) * r).toFloat()),
                                            end = Offset(x + (cos(angle) * r).toFloat(), y + (sin(angle) * r).toFloat()),
                                            strokeWidth = 1.3f
                                        )
                                    }
                                }
                                else -> {
                                    // Refined Telegram doodle accents: delicate sparkles, soft rings, and subtle waves
                                    when ((row * 3 + col) % 4) {
                                        0 -> drawCircle(
                                            color = cellTint,
                                            radius = 9f,
                                            center = Offset(x, y),
                                            style = Stroke(width = 1.3f)
                                        )
                                        1 -> {
                                            val diamondR = 7.5f
                                            val diamond = Path().apply {
                                                moveTo(x, y - diamondR)
                                                lineTo(x + diamondR * 0.65f, y)
                                                lineTo(x, y + diamondR)
                                                lineTo(x - diamondR * 0.65f, y)
                                                close()
                                            }
                                            drawPath(diamond, color = cellTint, style = Stroke(width = 1.25f))
                                        }
                                        2 -> drawCircle(
                                            color = cellTint.copy(alpha = cellTint.alpha * 1.4f),
                                            radius = 2.6f,
                                            center = Offset(x, y)
                                        )
                                        else -> {
                                            val arcPath = Path().apply {
                                                moveTo(x - 10f, y + 3f)
                                                quadraticTo(x, y - 7f, x + 10f, y + 3f)
                                            }
                                            drawPath(arcPath, color = cellTint, style = Stroke(width = 1.3f))
                                        }
                                    }
                                }
                            }
                            x += stepX
                            col++
                        }
                        y += stepY
                        row++
                    }
                }
            }

            if (isDark && preset.patternType != "none" && dimAlpha > 0.05f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = (dimAlpha * 0.45f).coerceIn(0f, 0.5f)))
                )
            }
        }

        if (edgeFadeEnabled) {
            WallpaperLuxuryEdgeFadeOverlay(
                fadeColor = fadeBaseColor,
                modifier = Modifier.fillMaxSize(),
                edgeIntensity = 1f
            )
        }
    }
}

/**
 * Reusable ChatScreen background layer honoring "none", preset wallpapers, and custom gallery images.
 * When [transparentWhenNone] is true, leaves the underlying app wallpaper visible and applies only a
 * smooth luxury edge gradient fade framing the chat canvas.
 */
@Composable
fun ChannelBackgroundLayer(
    customization: ChannelCustomization,
    modifier: Modifier = Modifier,
    transparentWhenNone: Boolean = false,
    activeTheme: com.example.ui.AppTheme = com.example.ui.AppTheme.DEFAULT
) {
    if (customization.chatWallpaperId == "none" && customization.wallpaperCustomUri.isNullOrBlank()) {
        if (transparentWhenNone) {
            Box(modifier = modifier) {
                when (activeTheme) {
                    com.example.ui.AppTheme.NEON_SNOWFLAKES -> com.example.ui.NeonSnowflakesBackground(isStatic = true, opacity = 1f)
                    com.example.ui.AppTheme.NEON_CHERRY_BLOSSOM -> com.example.ui.NeonCherryBlossomBackground(isStatic = true, opacity = 1f)
                    com.example.ui.AppTheme.NEON_CONFETTI -> com.example.ui.NeonConfettiBackground(isStatic = true, opacity = 1f)
                    com.example.ui.AppTheme.NEON_MOON -> com.example.ui.NeonMoonBackground(opacity = 1f)
                    com.example.ui.AppTheme.NEON_ROOM_FOG -> com.example.ui.NeonRoomFogBackground(opacity = 1f)
                    com.example.ui.AppTheme.DEFAULT -> com.example.ui.ElegantDarkBackground(opacity = 1f)
                }
                WallpaperLuxuryEdgeFadeOverlay(
                    fadeColor = Color(0xFF070A10),
                    modifier = Modifier.fillMaxSize(),
                    edgeIntensity = 0.72f
                )
            }
        } else {
            Box(
                modifier = modifier.background(MaterialTheme.colorScheme.background)
            )
        }
    } else {
        ChannelWallpaperCanvas(
            wallpaperId = customization.chatWallpaperId,
            customUri = customization.wallpaperCustomUri,
            blurRadiusDp = customization.wallpaperBlur,
            dimAlpha = customization.wallpaperDim,
            isDark = true,
            modifier = modifier,
            edgeFadeEnabled = true
        )
    }
}
