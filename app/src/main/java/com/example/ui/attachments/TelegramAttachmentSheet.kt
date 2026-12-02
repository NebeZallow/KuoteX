package com.example.ui.attachments

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.Chat
import com.example.ui.channel.PollData
import kotlinx.coroutines.launch

enum class AttachmentTab(val label: String, val icon: ImageVector) {
    GALLERY("Галерея", Icons.Filled.PhotoLibrary),
    FILE("Файл", Icons.Filled.InsertDriveFile),
    LOCATION("Геопозиция", Icons.Filled.LocationOn),
    ARTICLE("Статья", Icons.Filled.Article),
    POLL("Опрос", Icons.Filled.Poll),
    CONTACT("Контакт", Icons.Filled.Person),
    MUSIC("Музыка", Icons.Filled.MusicNote),
    SOUNDS("Sounds", Icons.Filled.GraphicEq)
}

enum class AttachmentSheetDetent {
    PARTIAL,
    FULLSCREEN
}

@Immutable
data class AttachmentSheetUiState(
    val isFullscreen: Boolean,
    val expandProgress: Float,
    val topSafeInsetDp: Dp,
    val bottomCarouselInsetDp: Dp,
    val contentNestedScrollModifier: Modifier,
    val onExpandToFullscreen: () -> Unit,
    val onCollapseToPartial: () -> Unit,
    val onDismissSheet: () -> Unit
)

@Composable
fun TelegramAttachmentSheet(
    chatId: String,
    creatorId: String,
    creatorName: String,
    appChats: List<Chat>,
    initialTab: AttachmentTab = AttachmentTab.GALLERY,
    chatTitle: String = "KuoteX chat",
    onDismiss: () -> Unit,
    onSendGalleryMedia: (uris: List<Uri>, caption: String, isHd: Boolean) -> Unit,
    onCameraPhotoReady: (Uri) -> Unit,
    onSendEditedMedia: ((List<com.example.ui.editor.EditedMediaAttachmentPayload>, com.example.ui.editor.BatchSendOptions) -> Unit)? = null,
    onSendFiles: (List<DeviceFileEntry>) -> Unit,
    onSendLocation: (LocationAttachmentPayload) -> Unit,
    onSendArticle: (ArticleDraftPayload) -> Unit,
    onSendPoll: (PollData) -> Unit,
    onSendContact: (DeviceContactEntry) -> Unit,
    onSendMusicTrack: (AudioTrackItem) -> Unit,
    onSendSoundTrack: (AudioTrackItem) -> Unit
) {
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            val density = LocalDensity.current
            val scope = rememberCoroutineScope()
            val fullHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val minPartialPx = with(density) { 360.dp.toPx() }
            val partialHeightPx = (fullHeightPx * 0.58f)
                .coerceAtLeast(minPartialPx.coerceAtMost(fullHeightPx * 0.85f))
                .coerceAtMost(fullHeightPx * 0.78f)

            val sheetHeightPx = remember { Animatable(0f) }
            var currentDetent by remember { mutableStateOf(AttachmentSheetDetent.PARTIAL) }
            var hasOpened by remember { mutableStateOf(false) }
            var isClosing by remember { mutableStateOf(false) }
            var isActivelyDragging by remember { mutableStateOf(false) }

            val detentSpringSpec = remember {
                spring<Float>(
                    dampingRatio = 0.82f,
                    stiffness = Spring.StiffnessMediumLow
                )
            }

            LaunchedEffect(partialHeightPx, fullHeightPx) {
                if (isClosing) return@LaunchedEffect
                if (!hasOpened) {
                    hasOpened = true
                    currentDetent = AttachmentSheetDetent.PARTIAL
                    sheetHeightPx.animateTo(
                        targetValue = partialHeightPx,
                        animationSpec = detentSpringSpec
                    )
                } else if (!isActivelyDragging && !sheetHeightPx.isRunning) {
                    val target = if (currentDetent == AttachmentSheetDetent.FULLSCREEN) {
                        fullHeightPx
                    } else {
                        partialHeightPx
                    }
                    if (kotlin.math.abs(sheetHeightPx.value - target) > 1f) {
                        sheetHeightPx.animateTo(
                            targetValue = target,
                            animationSpec = detentSpringSpec
                        )
                    }
                }
            }

            fun animateDismiss(initialVelocityY: Float = 0f) {
                if (isClosing) return
                isClosing = true
                scope.launch {
                    sheetHeightPx.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 200, easing = FastOutLinearInEasing),
                        initialVelocity = (-initialVelocityY).coerceAtMost(0f)
                    )
                    onDismiss()
                }
            }

            fun animateToDetent(
                detent: AttachmentSheetDetent,
                initialVelocityPxPerSec: Float = 0f
            ) {
                if (isClosing) return
                currentDetent = detent
                val target = if (detent == AttachmentSheetDetent.FULLSCREEN) fullHeightPx else partialHeightPx
                scope.launch {
                    sheetHeightPx.animateTo(
                        targetValue = target,
                        animationSpec = detentSpringSpec,
                        initialVelocity = initialVelocityPxPerSec
                    )
                }
            }

            fun settleSheet(velocityY: Float) {
                if (isClosing) return
                isActivelyDragging = false
                val current = sheetHeightPx.value
                val dismissThreshold = partialHeightPx * 0.72f
                val expandThreshold = partialHeightPx + (fullHeightPx - partialHeightPx) * 0.28f
                val sheetVelocity = -velocityY

                when {
                    current < partialHeightPx - 2f -> {
                        if (velocityY > 750f || current < dismissThreshold) {
                            animateDismiss(velocityY)
                        } else {
                            animateToDetent(AttachmentSheetDetent.PARTIAL, sheetVelocity)
                        }
                    }
                    else -> {
                        when {
                            velocityY < -550f -> animateToDetent(AttachmentSheetDetent.FULLSCREEN, sheetVelocity)
                            velocityY > 1500f && current < partialHeightPx + (fullHeightPx - partialHeightPx) * 0.35f -> {
                                animateDismiss(velocityY)
                            }
                            velocityY > 520f -> animateToDetent(AttachmentSheetDetent.PARTIAL, sheetVelocity)
                            current >= expandThreshold -> animateToDetent(AttachmentSheetDetent.FULLSCREEN, sheetVelocity)
                            else -> animateToDetent(AttachmentSheetDetent.PARTIAL, sheetVelocity)
                        }
                    }
                }
            }

            val expandRange = (fullHeightPx - partialHeightPx).coerceAtLeast(1f)
            val expandProgress = ((sheetHeightPx.value - partialHeightPx) / expandRange).coerceIn(0f, 1f)
            val openProgress = (sheetHeightPx.value / partialHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val isFullscreen = expandProgress >= 0.65f

            BackHandler {
                if (isFullscreen) {
                    animateToDetent(AttachmentSheetDetent.PARTIAL)
                } else {
                    animateDismiss()
                }
            }

            val sheetNestedScrollConnection = remember(partialHeightPx, fullHeightPx) {
                object : NestedScrollConnection {
                    private var preFlingSettled = false

                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (source != NestedScrollSource.UserInput || isClosing) return Offset.Zero
                        val cur = sheetHeightPx.value
                        // Swiping UP (available.y < 0) expands from partial to fullscreen before list scrolls
                        if (available.y < 0f && cur < fullHeightPx - 0.5f) {
                            isActivelyDragging = true
                            val next = (cur - available.y).coerceIn(0f, fullHeightPx)
                            val consumedY = -(next - cur)
                            scope.launch { sheetHeightPx.snapTo(next) }
                            return Offset(0f, consumedY)
                        }
                        // Swiping DOWN while already below partial height continues dismissing instead of scrolling list
                        if (available.y > 0f && cur < partialHeightPx - 0.5f) {
                            isActivelyDragging = true
                            val next = (cur - available.y).coerceIn(0f, fullHeightPx)
                            val consumedY = cur - next
                            scope.launch { sheetHeightPx.snapTo(next) }
                            return Offset(0f, consumedY)
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        if (source != NestedScrollSource.UserInput || isClosing) return Offset.Zero
                        // When inner list is at top and user pulls DOWN (available.y > 0), collapse or dismiss sheet
                        if (available.y > 0f && sheetHeightPx.value > 0f) {
                            isActivelyDragging = true
                            val cur = sheetHeightPx.value
                            val next = (cur - available.y).coerceIn(0f, fullHeightPx)
                            val consumedY = cur - next
                            scope.launch { sheetHeightPx.snapTo(next) }
                            return Offset(0f, consumedY)
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (!isClosing && sheetHeightPx.value < fullHeightPx - 0.5f) {
                            preFlingSettled = true
                            settleSheet(available.y)
                            return available
                        }
                        preFlingSettled = false
                        return Velocity.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (preFlingSettled) {
                            preFlingSettled = false
                            return Velocity.Zero
                        }
                        if (!isClosing && sheetHeightPx.value < fullHeightPx - 0.5f) {
                            settleSheet(available.y)
                            return available
                        }
                        return Velocity.Zero
                    }
                }
            }

            val dragState = rememberDraggableState { deltaY ->
                if (!isClosing) {
                    isActivelyDragging = true
                    val next = (sheetHeightPx.value - deltaY).coerceIn(0f, fullHeightPx)
                    scope.launch { sheetHeightPx.snapTo(next) }
                }
            }

            val topCornerDp = (24f * (1f - expandProgress)).dp
            val statusBarTopFull = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val topSafeInsetDp = statusBarTopFull * expandProgress
            val carouselVisibility = (1f - expandProgress * 2.1f).coerceIn(0f, 1f)
            val bottomCarouselInsetDp = lerp(78.dp, 12.dp, expandProgress)

            val sheetUiState = AttachmentSheetUiState(
                isFullscreen = isFullscreen,
                expandProgress = expandProgress,
                topSafeInsetDp = topSafeInsetDp,
                bottomCarouselInsetDp = bottomCarouselInsetDp,
                contentNestedScrollModifier = Modifier.nestedScroll(sheetNestedScrollConnection),
                onExpandToFullscreen = { animateToDetent(AttachmentSheetDetent.FULLSCREEN) },
                onCollapseToPartial = { animateToDetent(AttachmentSheetDetent.PARTIAL) },
                onDismissSheet = { animateDismiss() }
            )

            // Dimmed Scrim (tap above sheet to dismiss)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f * openProgress))
                    .pointerInput(Unit) {
                        detectTapGestures { animateDismiss() }
                    }
            )

            val currentHeightDp = with(density) { sheetHeightPx.value.coerceIn(0f, fullHeightPx).toDp() }

            Surface(
                shape = RoundedCornerShape(topStart = topCornerDp, topEnd = topCornerDp),
                color = Color(0xFF141519),
                shadowElevation = 20.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(currentHeightDp)
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = dragState,
                        onDragStopped = { velocity -> settleSheet(velocity) }
                    )
                    .pointerInput(Unit) {
                        // Consume taps inside sheet so scrim doesn't dismiss when tapping empty spaces
                        detectTapGestures { }
                    }
                    .testTag("telegram_attachment_sheet")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                        label = "attach_tab_content",
                        modifier = Modifier.fillMaxSize()
                    ) { tab ->
                        when (tab) {
                            AttachmentTab.GALLERY -> GalleryAttachmentTab(
                                sheetState = sheetUiState,
                                chatTitle = chatTitle,
                                onSendMediaUris = { uris, caption, isHd ->
                                    onSendGalleryMedia(uris, caption, isHd)
                                    animateDismiss()
                                },
                                onCameraPhotoUriReady = { uri ->
                                    onCameraPhotoReady(uri)
                                    animateDismiss()
                                },
                                onSendEditedMedia = if (onSendEditedMedia != null) {
                                    { payloads, options ->
                                        onSendEditedMedia(payloads, options)
                                        animateDismiss()
                                    }
                                } else null
                            )
                            AttachmentTab.FILE -> FileAttachmentTab(
                                sheetState = sheetUiState,
                                onSendFiles = { files ->
                                    onSendFiles(files)
                                    animateDismiss()
                                }
                            )
                            AttachmentTab.LOCATION -> LocationAttachmentTab(
                                sheetState = sheetUiState,
                                onSendLocation = { loc ->
                                    onSendLocation(loc)
                                    animateDismiss()
                                }
                            )
                            AttachmentTab.ARTICLE -> ArticleAttachmentTab(
                                sheetState = sheetUiState,
                                onBack = {
                                    if (isFullscreen) animateToDetent(AttachmentSheetDetent.PARTIAL)
                                    else activeTab = AttachmentTab.GALLERY
                                },
                                onSendArticle = { draft ->
                                    onSendArticle(draft)
                                    animateDismiss()
                                }
                            )
                            AttachmentTab.POLL -> PollAttachmentTab(
                                chatId = chatId,
                                creatorId = creatorId,
                                creatorName = creatorName,
                                sheetState = sheetUiState,
                                onBack = {
                                    if (isFullscreen) animateToDetent(AttachmentSheetDetent.PARTIAL)
                                    else activeTab = AttachmentTab.GALLERY
                                },
                                onPollCreated = { poll ->
                                    onSendPoll(poll)
                                    animateDismiss()
                                }
                            )
                            AttachmentTab.CONTACT -> ContactAttachmentTab(
                                appChats = appChats,
                                sheetState = sheetUiState,
                                onSendContact = { contact ->
                                    onSendContact(contact)
                                    animateDismiss()
                                }
                            )
                            AttachmentTab.MUSIC -> MusicAttachmentTab(
                                sheetState = sheetUiState,
                                onSendTrack = { track ->
                                    onSendMusicTrack(track)
                                    animateDismiss()
                                }
                            )
                            AttachmentTab.SOUNDS -> SoundsAttachmentTab(
                                sheetState = sheetUiState,
                                onSendSound = { sound ->
                                    onSendSoundTrack(sound)
                                    animateDismiss()
                                }
                            )
                        }
                    }

                    // Drag Handle Indicator (fades out cleanly as sheet expands into fullscreen)
                    if (expandProgress < 0.92f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 4.dp)
                                .graphicsLayer { alpha = (1f - expandProgress * 1.8f).coerceIn(0f, 1f) }
                                .testTag("attachment_sheet_drag_handle"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(38.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.28f))
                            )
                        }
                    }

                    // Floating Scrollable Bottom Capsule Tab Bar (visible in partial mode, hides smoothly in fullscreen)
                    if (carouselVisibility > 0.02f) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = Color(0xFF1D1E25).copy(alpha = 0.96f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                            shadowElevation = 12.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = carouselVisibility
                                    translationY = (1f - carouselVisibility) * 80f
                                }
                                .testTag("attachment_bottom_carousel")
                        ) {
                            Row(
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AttachmentTab.entries.forEach { tab ->
                                    val isSelected = tab == activeTab
                                    Surface(
                                        shape = RoundedCornerShape(22.dp),
                                        color = if (isSelected) Color(0xFF9E7BFF).copy(alpha = 0.22f) else Color.Transparent,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(22.dp))
                                            .clickable { activeTab = tab }
                                            .testTag("attach_tab_${tab.name.lowercase()}")
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
                                        ) {
                                            Icon(
                                                imageVector = tab.icon,
                                                contentDescription = tab.label,
                                                tint = if (isSelected) Color(0xFF9E7BFF) else Color.White.copy(alpha = 0.65f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = tab.label,
                                                color = if (isSelected) Color(0xFF9E7BFF) else Color.White.copy(alpha = 0.68f),
                                                fontSize = 11.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
