package com.example.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow

data class Story(
    val id: String, 
    val author: String, 
    val avatarUrl: String, 
    val mediaUrl: String, 
    val isViewed: Boolean = false,
    val isLive: Boolean = false,
    val isVerified: Boolean = false,
    val ringColors: List<Color> = emptyList()
)


/**
 * Telegram-style Compact Overlapping Avatar Group shown in TopAppBar header
 */
@Composable
fun CompactStoryAvatarGroup(
    stories: List<Story>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    val displayStories = remember(stories) {
        val nonOwn = stories.filter { it.id != "1" }
        val unviewed = nonOwn.filter { !it.isViewed }
        if (unviewed.isNotEmpty()) unviewed.take(3) else nonOwn.take(3)
    }

    if (displayStories.isEmpty()) return

    val avatarSize = 26.dp
    val overlapOffset = 14.dp
    val totalWidth = avatarSize + overlapOffset * (displayStories.size - 1).coerceAtLeast(0)

    Box(
        modifier = modifier
            .width(totalWidth)
            .height(avatarSize)
            .clip(RoundedCornerShape(15.dp))
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "Истории, нажмите чтобы показать все"
            },
        contentAlignment = Alignment.CenterStart
    ) {
        displayStories.forEachIndexed { index, story ->
            val ringColors = story.ringColors.ifEmpty {
                when (index) {
                    0 -> listOf(Color(0xFF00E5FF), Color(0xFF2979FF), Color(0xFF00E5FF))
                    1 -> listOf(Color(0xFF00E676), Color(0xFF00B0FF), Color(0xFF00E676))
                    else -> listOf(Color(0xFF7C4DFF), Color(0xFF00E5FF), Color(0xFF7C4DFF))
                }
            }
            Box(
                modifier = Modifier
                    .offset(x = overlapOffset * index)
                    .size(avatarSize)
                    .zIndex((displayStories.size - index).toFloat())
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                    .drawWithCache {
                        val brush = Brush.sweepGradient(ringColors)
                        onDrawBehind {
                            // Dark cutout ring behind for separation
                            drawCircle(
                                color = Color(0xFF18181B),
                                radius = (size.minDimension / 2f) + 1.5.dp.toPx()
                            )
                            // Colorful story ring
                            drawCircle(
                                brush = brush,
                                radius = size.minDimension / 2f,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                    }
                    .padding(2.5.dp)
            ) {
                AsyncImage(
                    model = story.avatarUrl,
                    contentDescription = story.author,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }
        }
    }
}

@Composable
fun LivePulsatingRing(
    modifier: Modifier = Modifier,
    animatePulse: Boolean = true,
    content: @Composable () -> Unit
) {
    val pulseScale = if (animatePulse) {
        val infiniteTransition = rememberInfiniteTransition(label = "live_ring")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0.98f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse"
        )
        animated
    } else {
        1f
    }

    val gradientColors = remember {
        listOf(
            Color(0xFFFF1744), // Vivid Red
            Color(0xFFFF4081), // Pink
            Color(0xFF9C27B0), // Purple
            Color(0xFF00E5FF), // Cyan
            Color(0xFFFF1744)  // Loop
        )
    }

    Box(
        modifier = modifier.graphicsLayer {
            scaleX = pulseScale
            scaleY = pulseScale
        },
        contentAlignment = Alignment.Center
    ) {
        // Rotating gradient border
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val brush = Brush.sweepGradient(
                        colors = gradientColors
                    )
                    onDrawBehind {
                        drawCircle(
                            brush = brush,
                            radius = size.minDimension / 2f,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }
                .padding(4.dp)
        ) {
            content()
        }

        // "LIVE" Badge overlay at the bottom
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = 4.dp)
                .background(
                    brush = Brush.horizontalGradient(
                        listOf(Color(0xFFE50914), Color(0xFFFF2A6D))
                    ),
                    shape = RoundedCornerShape(10.dp)
                )
                .border(1.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                .padding(horizontal = 6.dp, vertical = 1.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(Color.White, CircleShape)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = "LIVE",
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp
            )
        }
    }
}

@Composable
fun JoinStreamConfirmationDialog(
    streamerName: String,
    streamerAvatar: String,
    streamTitle: String = "Прямой эфир",
    viewerCount: Int = 120,
    priceStars: Int = 0,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable { onDismiss() }
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
                    .clickable(enabled = false) {}, // Prevent dismiss when clicking card
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Streamer Avatar with Live Pulse
                    LivePulsatingRing(modifier = Modifier.size(80.dp)) {
                        AsyncImage(
                            model = streamerAvatar.takeIf { it.isNotBlank() } ?: "https://i.pravatar.cc/150?u=streamer",
                            contentDescription = "Streamer Avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = streamerName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .background(Color(0xFFE91E63).copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(Color(0xFFE91E63), CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "ПРЯМОЙ ЭФИР • 👁 $viewerCount зрителей",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE91E63)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = streamTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (priceStars > 0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(Color(0xFFFFD700).copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(text = "⭐️ Платные сообщения: $priceStars звезд", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE6A100))
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Вы собираетесь подключиться к видеотрансляции. Желаете войти в эфир прямо сейчас?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(23.dp)
                        ) {
                            Text("Отмена")
                        }

                        Button(
                            onClick = onConfirm,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE91E63)),
                            shape = RoundedCornerShape(23.dp)
                        ) {
                            Icon(Icons.Filled.LiveTv, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Войти", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
