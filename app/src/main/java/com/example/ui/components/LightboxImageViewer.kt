package com.example.ui.components

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed as lazyRowItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shortcut
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.example.ui.Chat
import com.example.ui.Message
import com.example.ui.editor.BatchSendOptions
import com.example.ui.editor.EditedMediaAttachmentPayload
import com.example.ui.editor.EditorMainTab
import com.example.ui.editor.MediaBitmapRenderer
import com.example.ui.editor.MediaItemDraft
import com.example.ui.editor.MediaPreviewAndEditorDialog
import com.example.ui.editor.MediaSourceItem
import com.example.ui.media.MediaExpressionManager
import com.example.ui.media.StickerItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Model representing an image/video item for the Telegram-style Media Viewer.
 */
data class LightboxMediaItem(
    val messageId: String,
    val imageUrl: String,
    val senderName: String = "",
    val timestamp: Long = 0L,
    val caption: String = "",
    val fileName: String = "",
    val isMe: Boolean = false,
    val isVideo: Boolean = false,
    val videoDuration: String = "",
    val groupId: String = "",
    val isSpoiler: Boolean = false
)

private fun isSyntheticUnreachableStorageUrl(uriStr: String): Boolean {
    return uriStr.contains("neon-messenger.appspot.com", ignoreCase = true)
}

private fun isExistingLocalFileUri(uriStr: String): Boolean {
    if (uriStr.startsWith("file://")) {
        val path = runCatching { Uri.parse(uriStr).path }.getOrNull().orEmpty()
        if (path.isBlank()) return false
        val f = File(path)
        return f.exists() && f.length() > 0L
    }
    if (uriStr.startsWith("/")) {
        val f = File(uriStr)
        return f.exists() && f.length() > 0L
    }
    return false
}

/**
 * Resolves the best displayable image/video URI for a message, prioritizing persisted local files
 * (`localUri`) when present or when `uri` / `mediaPath` is an unreachable synthetic bucket URL.
 */
fun resolveBestMediaUri(mediaPath: String?, documentData: String?): String {
    var localUri = ""
    var docUri = ""
    if (!documentData.isNullOrBlank()) {
        runCatching {
            val json = JSONObject(documentData)
            localUri = json.optString("localUri", "").trim()
            docUri = json.optString("uri", "").trim()
        }
    }
    val rawPath = mediaPath?.trim().orEmpty()

    if (localUri.isNotBlank()) {
        if (isExistingLocalFileUri(localUri) || localUri.startsWith("content://")) {
            return localUri
        }
        val docIsSyntheticOrBlank = docUri.isBlank() || isSyntheticUnreachableStorageUrl(docUri)
        val rawIsSyntheticOrBlank = rawPath.isBlank() || isSyntheticUnreachableStorageUrl(rawPath)
        if (docIsSyntheticOrBlank && rawIsSyntheticOrBlank) {
            return localUri
        }
    }

    if (docUri.isNotBlank() && !isSyntheticUnreachableStorageUrl(docUri)) {
        if (!docUri.startsWith("file://") || isExistingLocalFileUri(docUri) || localUri.isBlank()) {
            return docUri
        }
    }

    if (rawPath.isNotBlank() && !isSyntheticUnreachableStorageUrl(rawPath)) {
        return rawPath
    }

    return localUri.ifBlank { docUri }.ifBlank { rawPath }
}

fun extractMessageGroupId(message: Message): String? {
    if (message.documentData.isNullOrBlank()) return null
    return runCatching {
        JSONObject(message.documentData).optString("groupId", "").trim().ifBlank { null }
    }.getOrNull()
}

/**
 * Helper function to detect if a Message contains an image or album-compatible video.
 */
fun isImageMessage(message: Message): Boolean {
    if (message.mediaType.equals("sticker", ignoreCase = true) ||
        message.mediaType.equals("gif", ignoreCase = true) ||
        message.mediaType.equals("video_note", ignoreCase = true) ||
        message.mediaType.equals("voice_note", ignoreCase = true) ||
        message.mediaType.equals("file", ignoreCase = true)
    ) {
        return false
    }

    if (!message.documentData.isNullOrBlank()) {
        try {
            val json = JSONObject(message.documentData)
            val docType = json.optString("type", "").lowercase()
            if (docType in setOf(
                    "sticker", "gif", "voice_note", "video_note",
                    "telegram_location", "telegram_live_location",
                    "telegram_article", "telegram_poll",
                    "telegram_contact", "telegram_sound",
                    "group_invite_card"
                )
            ) {
                return false
            }
            val mime = json.optString("mimeType", "").lowercase()
            val name = json.optString("name", "").lowercase()
            val uri = json.optString("localUri", "").ifBlank { json.optString("uri", "") }.lowercase()
            if (mime.startsWith("image/") || mime.startsWith("video/") ||
                name.endsWith(".jpg") || name.endsWith(".jpeg") ||
                name.endsWith(".png") || name.endsWith(".webp") ||
                name.endsWith(".bmp") || name.endsWith(".mp4") ||
                name.endsWith(".mov") || name.endsWith(".webm")
            ) {
                return true
            }
            if ((uri.startsWith("http") || uri.startsWith("file://") || uri.startsWith("content://")) &&
                (message.mediaType.equals("image", ignoreCase = true) ||
                    message.mediaType.equals("photo", ignoreCase = true) ||
                    message.mediaType.equals("video", ignoreCase = true))
            ) {
                return true
            }
        } catch (_: Exception) {}
    }

    if (message.mediaType.equals("image", ignoreCase = true) ||
        message.mediaType.equals("photo", ignoreCase = true) ||
        message.mediaType.equals("video", ignoreCase = true)
    ) {
        return true
    }

    if (!message.mediaPath.isNullOrBlank()) {
        val path = message.mediaPath.lowercase()
        if (path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") ||
            path.endsWith(".webp") || path.endsWith(".bmp") ||
            path.endsWith(".mp4") || path.endsWith(".mov") || path.endsWith(".webm")
        ) {
            return true
        }
    }

    val textLower = message.text.trim().lowercase()
    if ((textLower.startsWith("http://") || textLower.startsWith("https://")) &&
        (textLower.endsWith(".jpg") || textLower.endsWith(".jpeg") || textLower.endsWith(".png") ||
            textLower.endsWith(".webp") || textLower.contains("picsum.photos") ||
            textLower.contains("images.unsplash.com"))
    ) {
        return true
    }

    if (textLower.startsWith("📷")) {
        return true
    }

    return false
}

/**
 * Extracts a LightboxMediaItem from a Message if it is an image/video message.
 */
fun extractLightboxMediaItem(
    message: Message,
    senderDisplayName: String? = null,
    isMe: Boolean = false
): LightboxMediaItem? {
    if (!isImageMessage(message)) return null

    var url = resolveBestMediaUri(message.mediaPath, message.documentData)
    var fileName = "Photo"
    val caption = message.text.takeIf { !it.startsWith("http") && !it.startsWith("📷") } ?: ""
    var isVideo = message.mediaType.equals("video", ignoreCase = true)
    var videoDuration = ""
    var groupId = ""
    var isSpoiler = false

    if (!message.mediaPath.isNullOrBlank()) {
        fileName = message.mediaPath.substringAfterLast("/").substringBefore("?")
        val lower = url.lowercase()
        if (lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".webm")) {
            isVideo = true
        }
    }

    if (!message.documentData.isNullOrBlank()) {
        try {
            val json = JSONObject(message.documentData)
            val name = json.optString("name", "")
            val mime = json.optString("mimeType", "").lowercase()
            groupId = json.optString("groupId", "")
            isSpoiler = json.optBoolean("isSpoiler", false)
            if (name.isNotBlank()) {
                fileName = name
            }
            if (mime.startsWith("video/") || name.lowercase().endsWith(".mp4") ||
                name.lowercase().endsWith(".mov") || name.lowercase().endsWith(".webm")
            ) {
                isVideo = true
            }
            val trimStart = json.optLong("trimStartMs", 0L)
            val trimEnd = json.optLong("trimEndMs", 0L)
            if (isVideo) {
                val durMs = (trimEnd - trimStart).takeIf { it > 0L } ?: 8000L
                val totalSec = (durMs / 1000L).coerceAtLeast(1L)
                videoDuration = String.format(Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
            }
        } catch (_: Exception) {}
    }

    if (isVideo && videoDuration.isBlank()) {
        videoDuration = "0:08"
    }

    if (url.isBlank()) {
        val textTrimmed = message.text.trim()
        url = if (textTrimmed.startsWith("http://") || textTrimmed.startsWith("https://")) {
            textTrimmed
        } else {
            "https://picsum.photos/seed/${message.id}/800"
        }
    }

    val displayName = senderDisplayName?.takeIf { it.isNotBlank() } ?: if (isMe) "Вы" else message.senderId

    return LightboxMediaItem(
        messageId = message.id,
        imageUrl = url,
        senderName = displayName,
        timestamp = message.timestamp,
        caption = if (message.text.trim().startsWith("📷")) {
            message.text.trim().removePrefix("📷").trim()
        } else {
            caption
        },
        fileName = fileName.ifBlank { if (isVideo) "video.mp4" else "photo.jpg" },
        isMe = isMe,
        isVideo = isVideo,
        videoDuration = videoDuration,
        groupId = groupId,
        isSpoiler = isSpoiler
    )
}

/**
 * Full-featured Telegram Media Viewer matching Telegram Android screenshots:
 * - Top header (Back, Title + timestamp, centered pill counter "X из Y", Brush, Forward, 3-dots)
 * - 3-dots overflow actions: Сохранить в галерею, Показать все медиа, Показать в чате,
 *   Создать стикер, Ответить, Поделиться, Удалить
 * - Bottom horizontal thumbnail strip with synchronized pager selection
 * - Quick Edit mode (Brush button): "✨ Вырезать объект" sticker cutout + [Crop | Brush | Tune] + purple ✓
 * - Album Forward choice ("1 медиафайл" vs "Все N медиа") & dark target picker sheet
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LightboxImageViewerDialog(
    items: List<LightboxMediaItem>,
    initialIndex: Int = 0,
    chatTitle: String = "KuoteX chat",
    chats: List<Chat> = emptyList(),
    savedMessagesChatId: String = "",
    channelShareLink: String = "",
    onDismiss: () -> Unit,
    onReply: ((LightboxMediaItem) -> Unit)? = null,
    onShowInChat: ((LightboxMediaItem) -> Unit)? = null,
    onDelete: ((LightboxMediaItem) -> Unit)? = null,
    onForwardItems: ((targetChatId: String, itemsToForward: List<LightboxMediaItem>) -> Unit)? = null,
    onStickerCreated: ((StickerItem) -> Unit)? = null,
    onSendEditedMedia: ((List<EditedMediaAttachmentPayload>, BatchSendOptions) -> Unit)? = null
) {
    if (items.isEmpty()) {
        onDismiss()
        return
    }

    val safeInitialIndex = initialIndex.coerceIn(0, items.size - 1)
    val pagerState = rememberPagerState(initialPage = safeInitialIndex, pageCount = { items.size })
    val thumbListState = rememberLazyListState()
    val currentItem = items[pagerState.currentPage]

    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // UI state
    var areControlsVisible by remember { mutableStateOf(true) }
    var activeZoomScale by remember { mutableFloatStateOf(1f) }
    var showTopOverflowMenu by remember { mutableStateOf(false) }
    var showSharedMediaSheet by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    // Quick Edit Mode ("Brush" in top bar, screenshot 142451)
    var isQuickEditToolbarVisible by remember { mutableStateOf(false) }
    var isCuttingOutSubject by remember { mutableStateOf(false) }
    var cutoutStickerPreviewFile by remember { mutableStateOf<File?>(null) }
    var cutoutStickerLabel by remember { mutableStateOf("") }

    // Forward Flow (screenshots 142646 & 142650)
    var showForwardScopeDialog by remember { mutableStateOf(false) }
    var showForwardTargetSheet by remember { mutableStateOf(false) }
    var pendingForwardList by remember { mutableStateOf<List<LightboxMediaItem>>(emptyList()) }
    var forwardSearchQuery by remember { mutableStateOf("") }

    // Unified Editor Dialog state
    var showUnifiedEditor by remember { mutableStateOf(false) }
    var requestedEditorMainTab by remember { mutableStateOf(EditorMainTab.NONE) }
    val unifiedDraftMap = remember { mutableStateMapOf<String, MediaItemDraft>() }
    var unifiedCaption by remember(currentItem.messageId) { mutableStateOf(currentItem.caption) }
    var unifiedSendOptions by remember { mutableStateOf(BatchSendOptions()) }
    val unifiedSelectedIds = remember { mutableStateListOf<String>() }

    LaunchedEffect(pagerState.currentPage) {
        if (items.size > 1) {
            runCatching { thumbListState.animateScrollToItem(pagerState.currentPage) }
        }
    }

    val albumGroupItems = remember(currentItem, items) {
        if (currentItem.groupId.isBlank()) {
            listOf(currentItem)
        } else {
            items.filter { it.groupId == currentItem.groupId }.ifEmpty { listOf(currentItem) }
        }
    }

    fun launchEditorAtTab(tab: EditorMainTab) {
        if (!unifiedSelectedIds.contains(currentItem.messageId)) {
            unifiedSelectedIds.clear()
            unifiedSelectedIds.add(currentItem.messageId)
        }
        requestedEditorMainTab = tab
        showUnifiedEditor = true
    }

    fun triggerCutoutSticker() {
        if (currentItem.isVideo) {
            Toast.makeText(context, "Вырезка стикера доступна для фотографий", Toast.LENGTH_SHORT).show()
            return
        }
        if (isCuttingOutSubject) return
        isCuttingOutSubject = true
        coroutineScope.launch {
            val cutoutFile = MediaBitmapRenderer.createSubjectCutoutStickerFile(
                context = context,
                sourceUri = Uri.parse(currentItem.imageUrl)
            )
            isCuttingOutSubject = false
            if (cutoutFile != null && cutoutFile.exists()) {
                cutoutStickerLabel = currentItem.caption.take(24).ifBlank { "Стикер из фото" }
                cutoutStickerPreviewFile = cutoutFile
            } else {
                Toast.makeText(context, "Не удалось вырезать объект с фото", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun triggerForwardAction() {
        if (albumGroupItems.size > 1) {
            showForwardScopeDialog = true
        } else {
            pendingForwardList = listOf(currentItem)
            forwardSearchQuery = ""
            showForwardTargetSheet = true
        }
    }

    val safeDismiss = {
        focusManager.clearFocus()
        keyboardController?.hide()
        onDismiss()
    }

    BackHandler {
        when {
            cutoutStickerPreviewFile != null -> cutoutStickerPreviewFile = null
            showForwardTargetSheet -> showForwardTargetSheet = false
            showForwardScopeDialog -> showForwardScopeDialog = false
            showSharedMediaSheet -> showSharedMediaSheet = false
            isQuickEditToolbarVisible -> isQuickEditToolbarVisible = false
            else -> safeDismiss()
        }
    }

    Dialog(
        onDismissRequest = safeDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // Horizontal Pager for swiping between conversation photos/videos
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = activeZoomScale <= 1.05f && !isQuickEditToolbarVisible
            ) { page ->
                val mediaItem = items[page]
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ZoomableImagePage(
                        mediaItem = mediaItem,
                        isCurrentPage = (page == pagerState.currentPage),
                        onToggleControls = {
                            if (!isQuickEditToolbarVisible) {
                                areControlsVisible = !areControlsVisible
                            }
                        },
                        onDismiss = safeDismiss,
                        onZoomScaleChanged = { scale ->
                            if (page == pagerState.currentPage) {
                                activeZoomScale = scale
                            }
                        }
                    )

                    // Animated Subject Cutout Marquee Overlay (screenshot 142451)
                    if (page == pagerState.currentPage && (isCuttingOutSubject || isQuickEditToolbarVisible)) {
                        SubjectCutoutGuideOverlay(
                            isScanning = isCuttingOutSubject,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // TOP APP BAR + CENTERED FLOATING COUNTER PILL (Screenshot 142437)
            AnimatedVisibility(
                visible = areControlsVisible,
                enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { -it },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it },
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    if (isQuickEditToolbarVisible) {
                                        isQuickEditToolbarVisible = false
                                    } else {
                                        safeDismiss()
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("lightbox_back_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Назад",
                                    tint = Color.White
                                )
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (chatTitle.isNotBlank()) chatTitle else currentItem.senderName.ifBlank { "Фото" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val formattedDate = remember(currentItem.timestamp) {
                                    if (currentItem.timestamp > 0L) {
                                        SimpleDateFormat("сегодня в HH:mm", Locale.getDefault()).format(Date(currentItem.timestamp))
                                    } else {
                                        "сегодня"
                                    }
                                }
                                Text(
                                    text = formattedDate,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // 1. Brush icon (Quick Edit Mode / Editor)
                            if (!currentItem.isVideo) {
                                IconButton(
                                    onClick = { isQuickEditToolbarVisible = !isQuickEditToolbarVisible },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("lightbox_brush_button")
                                ) {
                                    Icon(
                                        Icons.Filled.Brush,
                                        contentDescription = "Редактировать фото",
                                        tint = if (isQuickEditToolbarVisible) Color(0xFF9E7BFF) else Color.White
                                    )
                                }
                            }

                            // 2. Forward icon
                            IconButton(
                                onClick = { triggerForwardAction() },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("lightbox_forward_button")
                            ) {
                                Icon(
                                    Icons.Filled.Shortcut,
                                    contentDescription = "Переслать",
                                    tint = Color.White
                                )
                            }

                            // 3. 3-Dots Overflow Menu (Screenshot 142441)
                            Box {
                                IconButton(
                                    onClick = { showTopOverflowMenu = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("lightbox_more_button")
                                ) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Меню", tint = Color.White)
                                }

                                DropdownMenu(
                                    expanded = showTopOverflowMenu,
                                    onDismissRequest = { showTopOverflowMenu = false },
                                    modifier = Modifier.background(Color(0xFF20222A))
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Сохранить в галерею", color = Color.White) },
                                        onClick = {
                                            showTopOverflowMenu = false
                                            coroutineScope.launch {
                                                val ok = savePhotoToDeviceGallery(
                                                    context = context,
                                                    imageUrl = currentItem.imageUrl,
                                                    fileName = currentItem.fileName
                                                )
                                                Toast.makeText(
                                                    context,
                                                    if (ok) "Фото сохранено в галерею" else "Не удалось сохранить фото",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null, tint = Color.White) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Показать все медиа", color = Color.White) },
                                        onClick = {
                                            showTopOverflowMenu = false
                                            showSharedMediaSheet = true
                                        },
                                        leadingIcon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = Color.White) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Показать в чате", color = Color.White) },
                                        onClick = {
                                            showTopOverflowMenu = false
                                            onShowInChat?.invoke(currentItem)
                                            safeDismiss()
                                        },
                                        leadingIcon = { Icon(Icons.Filled.Visibility, contentDescription = null, tint = Color.White) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Создать стикер", color = Color.White) },
                                        onClick = {
                                            showTopOverflowMenu = false
                                            triggerCutoutSticker()
                                        },
                                        leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Color.White) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Ответить", color = Color.White) },
                                        onClick = {
                                            showTopOverflowMenu = false
                                            onReply?.invoke(currentItem)
                                            safeDismiss()
                                        },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, tint = Color.White) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Поделиться", color = Color.White) },
                                        onClick = {
                                            showTopOverflowMenu = false
                                            coroutineScope.launch {
                                                sharePhotoViaFileProvider(
                                                    context = context,
                                                    imageUrl = currentItem.imageUrl,
                                                    caption = currentItem.caption
                                                )
                                            }
                                        },
                                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null, tint = Color.White) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Удалить", color = Color(0xFFFF5252)) },
                                        onClick = {
                                            showTopOverflowMenu = false
                                            showDeleteConfirmDialog = true
                                        },
                                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = Color(0xFFFF5252)) }
                                    )
                                }
                            }
                        }
                    }

                    // Centered Floating Counter Pill ("72 из 72")
                    if (items.size > 1 && !isQuickEditToolbarVisible) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Black.copy(alpha = 0.56f),
                            modifier = Modifier.testTag("lightbox_counter_pill")
                        ) {
                            Text(
                                text = "${pagerState.currentPage + 1} из ${items.size}",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // BOTTOM OVERLAY: Quick Edit Mode (Screenshot 142451) OR Thumbnail Strip + Caption (Screenshot 142437)
            AnimatedVisibility(
                visible = areControlsVisible,
                enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { it },
                exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                if (isQuickEditToolbarVisible) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // "✨ Вырезать объект" Floating Pill
                        Surface(
                            onClick = { triggerCutoutSticker() },
                            shape = RoundedCornerShape(24.dp),
                            color = Color(0xFF1E222D).copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("lightbox_cutout_subject_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                            ) {
                                if (isCuttingOutSubject) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF9E7BFF)
                                    )
                                } else {
                                    Icon(
                                        Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = if (isCuttingOutSubject) "Выделение объекта..." else "Вырезать объект",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        // Bottom Edit Dock: [Crop | Brush | Tune] + purple [✓]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                shape = RoundedCornerShape(28.dp),
                                color = Color(0xFF1A1D26).copy(alpha = 0.92f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    IconButton(
                                        onClick = { launchEditorAtTab(EditorMainTab.CROP) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("lightbox_quick_crop_button")
                                    ) {
                                        Icon(Icons.Filled.CropRotate, contentDescription = "Обрезка и поворот", tint = Color.White)
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    IconButton(
                                        onClick = { launchEditorAtTab(EditorMainTab.MARKUP) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("lightbox_quick_draw_button")
                                    ) {
                                        Icon(Icons.Filled.Brush, contentDescription = "Рисование и размытие", tint = Color.White)
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    IconButton(
                                        onClick = { launchEditorAtTab(EditorMainTab.TUNE) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("lightbox_quick_tune_button")
                                    ) {
                                        Icon(Icons.Filled.Tune, contentDescription = "Коррекция и кривые", tint = Color.White)
                                    }
                                }
                            }

                            Surface(
                                onClick = { launchEditorAtTab(EditorMainTab.NONE) },
                                shape = CircleShape,
                                color = Color(0xFF9E7BFF),
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("lightbox_quick_done_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = "Открыть редактор для отправки",
                                        tint = Color.White,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        color = Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(vertical = 8.dp)
                        ) {
                            if (currentItem.caption.isNotBlank()) {
                                Text(
                                    text = currentItem.caption,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                                )
                            }

                            // Bottom Thumbnail Strip (Screenshot 142437)
                            if (items.size > 1) {
                                LazyRow(
                                    state = thumbListState,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("lightbox_thumbnail_strip")
                                ) {
                                    lazyRowItemsIndexed(items, key = { idx, it -> "${it.messageId}_$idx" }) { idx, thumbItem ->
                                        val isActive = idx == pagerState.currentPage
                                        Box(
                                            modifier = Modifier
                                                .width(if (isActive) 54.dp else 40.dp)
                                                .height(50.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .then(
                                                    if (isActive) {
                                                        Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp))
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .clickable {
                                                    coroutineScope.launch {
                                                        pagerState.animateScrollToPage(idx)
                                                    }
                                                }
                                        ) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(context)
                                                    .data(thumbItem.imageUrl)
                                                    .crossfade(false)
                                                    .allowHardware(false)
                                                    .build(),
                                                contentDescription = thumbItem.fileName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            if (thumbItem.isVideo) {
                                                Icon(
                                                    Icons.Filled.PlayArrow,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                        .size(16.dp)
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

            // ==========================================
            // CUTOUT STICKER PREVIEW & SAVE DIALOG
            // ==========================================
            val previewCutout = cutoutStickerPreviewFile
            if (previewCutout != null) {
                AlertDialog(
                    onDismissRequest = { cutoutStickerPreviewFile = null },
                    containerColor = Color(0xFF1B1E27),
                    shape = RoundedCornerShape(22.dp),
                    title = {
                        Text(
                            text = "Стикер из фото",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(180.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color(0xFF282D3B)),
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(previewCutout)
                                        .allowHardware(false)
                                        .build(),
                                    contentDescription = "Предпросмотр стикера",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(10.dp)
                                )
                            }
                            OutlinedTextField(
                                value = cutoutStickerLabel,
                                onValueChange = { cutoutStickerLabel = it },
                                label = { Text("Название стикера", color = Color.White.copy(alpha = 0.7f)) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = Color(0xFF9E7BFF),
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val created = MediaExpressionManager.createCustomImageSticker(
                                    imagePath = previewCutout.absolutePath,
                                    label = cutoutStickerLabel.ifBlank { "Стикер из фото" }
                                )
                                onStickerCreated?.invoke(created)
                                cutoutStickerPreviewFile = null
                                isQuickEditToolbarVisible = false
                                Toast.makeText(context, "Стикер создан и добавлен в набор", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9E7BFF))
                        ) {
                            Text("Сохранить стикер", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { cutoutStickerPreviewFile = null }) {
                            Text("Отмена", color = Color.White.copy(alpha = 0.75f))
                        }
                    }
                )
            }

            // ==========================================
            // FORWARD ALBUM SCOPE DIALOG (Screenshot 142646)
            // ==========================================
            if (showForwardScopeDialog) {
                Dialog(onDismissRequest = { showForwardScopeDialog = false }) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = Color(0xFF1E222B),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lightbox_forward_scope_dialog")
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Переслать медиа",
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Вы хотите переслать...",
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 15.sp,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(18.dp))
                            TextButton(
                                onClick = {
                                    showForwardScopeDialog = false
                                    pendingForwardList = listOf(currentItem)
                                    forwardSearchQuery = ""
                                    showForwardTargetSheet = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "1 медиафайл",
                                    color = Color(0xFF4BA3E3),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            TextButton(
                                onClick = {
                                    showForwardScopeDialog = false
                                    pendingForwardList = albumGroupItems
                                    forwardSearchQuery = ""
                                    showForwardTargetSheet = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Все ${albumGroupItems.size} медиа",
                                    color = Color(0xFF4BA3E3),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            TextButton(
                                onClick = { showForwardScopeDialog = false },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Отмена",
                                    color = Color(0xFFFF5A5F),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // ==========================================
            // FORWARD TARGET CHAT PICKER SHEET (Screenshot 142650)
            // ==========================================
            if (showForwardTargetSheet) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                val filteredTargets = remember(chats, savedMessagesChatId, forwardSearchQuery) {
                    val q = forwardSearchQuery.trim().lowercase()
                    val ordered = chats
                        .filter { !it.isBlocked && !it.isArchived }
                        .sortedByDescending { it.id == savedMessagesChatId }
                    if (q.isBlank()) ordered else ordered.filter { it.title.lowercase().contains(q) }
                }
                val shareSlug = remember(channelShareLink, chatTitle) {
                    channelShareLink.ifBlank {
                        val slug = chatTitle.replace(" ", "").take(20).ifBlank { "KuoteX" }
                        "t.me/$slug"
                    }
                }

                ModalBottomSheet(
                    onDismissRequest = { showForwardTargetSheet = false },
                    sheetState = sheetState,
                    containerColor = Color(0xFF1A1D24),
                    contentColor = Color.White
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp)
                            .padding(bottom = 14.dp)
                    ) {
                        OutlinedTextField(
                            value = forwardSearchQuery,
                            onValueChange = { forwardSearchQuery = it },
                            placeholder = { Text("Искать...", color = Color.White.copy(alpha = 0.55f)) },
                            leadingIcon = {
                                Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.65f))
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color(0xFF242832),
                                unfocusedContainerColor = Color(0xFF242832),
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lightbox_forward_search")
                        )

                        Spacer(Modifier.height(14.dp))

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 160.dp, max = 340.dp)
                        ) {
                            itemsIndexed(filteredTargets, key = { _, ch -> ch.id }) { idx, targetChat ->
                                val isSaved = targetChat.id == savedMessagesChatId
                                val avatarBg = remember(targetChat.id, isSaved) {
                                    if (isSaved) Color(0xFF3390EC) else forwardAvatarColor(idx)
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            val forwardBatch = pendingForwardList.ifEmpty { listOf(currentItem) }
                                            if (onForwardItems != null) {
                                                onForwardItems(targetChat.id, forwardBatch)
                                                Toast.makeText(
                                                    context,
                                                    if (forwardBatch.size > 1) "Переслано (${forwardBatch.size}) в ${targetChat.title}" else "Переслано в ${targetChat.title}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            showForwardTargetSheet = false
                                        }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(avatarBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSaved) {
                                            Icon(
                                                Icons.Filled.Bookmark,
                                                contentDescription = "Избранное",
                                                tint = Color.White,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        } else {
                                            val initials = targetChat.title.trim()
                                                .split(" ")
                                                .filter { it.isNotBlank() }
                                                .take(2)
                                                .joinToString("") { it.take(1).uppercase() }
                                                .ifBlank { "?" }
                                            Text(
                                                text = initials,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = if (isSaved) "Избранное" else targetChat.title,
                                        color = Color.White.copy(alpha = 0.9f),
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        lineHeight = 14.sp,
                                        textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        // Bottom Link Copy Bar ("t.me/... | КОПИРОВАТЬ")
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF242832),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = shareSlug,
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(shareSlug))
                                        Toast.makeText(context, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Text(
                                        text = "КОПИРОВАТЬ",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ==========================================
            // SHARED MEDIA GALLERY SHEET ("Показать все медиа")
            // ==========================================
            if (showSharedMediaSheet) {
                SharedMediaGallerySheet(
                    items = items,
                    chatTitle = chatTitle,
                    onDismiss = { showSharedMediaSheet = false },
                    onItemClick = { clickedItem ->
                        val clickedIndex = items.indexOfFirst { it.messageId == clickedItem.messageId }.coerceAtLeast(0)
                        coroutineScope.launch {
                            pagerState.scrollToPage(clickedIndex)
                        }
                        showSharedMediaSheet = false
                    }
                )
            }

            // ==========================================
            // DELETE CONFIRMATION DIALOG (Screenshot 142712)
            // ==========================================
            if (showDeleteConfirmDialog) {
                AlertDialog(
                    onDismissRequest = { showDeleteConfirmDialog = false },
                    containerColor = Color(0xFF1F222A),
                    shape = RoundedCornerShape(22.dp),
                    title = {
                        Text(
                            text = "Удалить фотографию",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            text = "Вы точно хотите удалить эту фотографию у всех?",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 15.sp
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            showDeleteConfirmDialog = false
                            onDelete?.invoke(currentItem)
                            safeDismiss()
                        }) {
                            Text("Удалить", color = Color(0xFFFF5252), fontWeight = FontWeight.SemiBold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDeleteConfirmDialog = false }) {
                            Text("Отмена", color = Color(0xFF9E7BFF), fontWeight = FontWeight.SemiBold)
                        }
                    }
                )
            }

            // ==========================================
            // FULL PHOTO/VIDEO EDITOR DIALOG
            // ==========================================
            if (showUnifiedEditor) {
                val editorSources = remember(items) {
                    items.map { item ->
                        MediaSourceItem(
                            id = item.messageId,
                            uri = Uri.parse(item.imageUrl),
                            displayName = item.fileName.ifBlank { "media_${item.messageId}.jpg" },
                            isVideo = item.isVideo,
                            dateAddedSec = item.timestamp / 1000L
                        )
                    }
                }
                MediaPreviewAndEditorDialog(
                    sources = editorSources,
                    initialIndex = pagerState.currentPage,
                    chatTitle = chatTitle,
                    selectedIds = unifiedSelectedIds.toList(),
                    caption = unifiedCaption,
                    sendOptions = unifiedSendOptions,
                    draftMap = unifiedDraftMap,
                    initialMainTab = requestedEditorMainTab,
                    onCaptionChanged = { unifiedCaption = it },
                    onToggleSelectItem = { src ->
                        if (unifiedSelectedIds.contains(src.id)) {
                            unifiedSelectedIds.remove(src.id)
                        } else {
                            unifiedSelectedIds.add(src.id)
                        }
                    },
                    onSendBatch = { payloads, options ->
                        showUnifiedEditor = false
                        isQuickEditToolbarVisible = false
                        if (onSendEditedMedia != null) {
                            onSendEditedMedia(payloads, options)
                            safeDismiss()
                        } else {
                            Toast.makeText(context, "Медиа отредактировано", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDismiss = { showUnifiedEditor = false }
                )
            }
        }
    }
}

private fun forwardAvatarColor(index: Int): Color {
    val palette = listOf(
        Color(0xFFE59A45),
        Color(0xFF42A5F5),
        Color(0xFF7E57C2),
        Color(0xFF26A69A),
        Color(0xFFEF5350),
        Color(0xFF5C6BC0),
        Color(0xFFEC407A),
        Color(0xFF66BB6A)
    )
    return palette[index % palette.size]
}

@Composable
private fun SubjectCutoutGuideOverlay(
    isScanning: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "cutout_marquee")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 48f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dash_phase"
    )
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val rx = w * 0.14f
        val ry = h * 0.18f
        val rw = w * 0.72f
        val rh = h * 0.60f
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (isScanning) 0.95f else 0.72f),
                    Color(0xFF9E7BFF).copy(alpha = if (isScanning) 0.95f else 0.78f),
                    Color(0xFF38BDF8).copy(alpha = if (isScanning) 0.95f else 0.72f)
                )
            ),
            topLeft = Offset(rx, ry),
            size = Size(rw, rh),
            cornerRadius = CornerRadius(44.dp.toPx(), 44.dp.toPx()),
            style = Stroke(
                width = (if (isScanning) 3.dp else 2.dp).toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f), phase)
            )
        )
    }
}

/**
 * Individual Zoomable Image Page supporting pinch-to-zoom, pan, double-tap toggle zoom,
 * vertical swipe-to-dismiss gesture, and loading/error resilience so photos never appear as blank black screens.
 */
@Composable
private fun ZoomableImagePage(
    mediaItem: LightboxMediaItem,
    isCurrentPage: Boolean,
    onToggleControls: () -> Unit,
    onDismiss: () -> Unit,
    onZoomScaleChanged: (Float) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val scale = remember { Animatable(1f) }
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val dismissOffsetY = remember { Animatable(0f) }

    var isImageLoading by remember(mediaItem.imageUrl) { mutableStateOf(!mediaItem.isVideo) }
    var isImageFailed by remember(mediaItem.imageUrl) { mutableStateOf(false) }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            scale.snapTo(1f)
            offset.snapTo(Offset.Zero)
            dismissOffsetY.snapTo(0f)
            onZoomScaleChanged(1f)
        }
    }

    LaunchedEffect(scale.value) {
        onZoomScaleChanged(scale.value)
    }

    val maxScale = 5.0f
    val minScale = 1.0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onToggleControls() },
                    onDoubleTap = { tapOffset ->
                        coroutineScope.launch {
                            if (scale.value > 1.2f) {
                                launch { scale.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 400f)) }
                                launch { offset.animateTo(Offset.Zero, spring(dampingRatio = 0.8f, stiffness = 400f)) }
                            } else {
                                val targetScale = 2.5f
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val targetOffsetX = (center.x - tapOffset.x) * (targetScale - 1f)
                                val targetOffsetY = (center.y - tapOffset.y) * (targetScale - 1f)
                                val maxOffsetX = (size.width * (targetScale - 1f)) / 2f
                                val maxOffsetY = (size.height * (targetScale - 1f)) / 2f
                                val clampedOffset = Offset(
                                    x = targetOffsetX.coerceIn(-maxOffsetX, maxOffsetX),
                                    y = targetOffsetY.coerceIn(-maxOffsetY, maxOffsetY)
                                )
                                launch { scale.animateTo(targetScale, spring(dampingRatio = 0.8f, stiffness = 400f)) }
                                launch { offset.animateTo(clampedOffset, spring(dampingRatio = 0.8f, stiffness = 400f)) }
                            }
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    coroutineScope.launch {
                        val newScale = (scale.value * zoom).coerceIn(minScale, maxScale)
                        scale.snapTo(newScale)

                        if (newScale > 1.02f) {
                            val maxOffsetX = (size.width * (newScale - 1f)) / 2f
                            val maxOffsetY = (size.height * (newScale - 1f)) / 2f
                            val newOffsetX = (offset.value.x + pan.x * newScale).coerceIn(-maxOffsetX, maxOffsetX)
                            val newOffsetY = (offset.value.y + pan.y * newScale).coerceIn(-maxOffsetY, maxOffsetY)
                            offset.snapTo(Offset(newOffsetX, newOffsetY))
                        } else {
                            val newDismissY = dismissOffsetY.value + pan.y
                            dismissOffsetY.snapTo(newDismissY)
                            if (abs(newDismissY) > 220f) {
                                onDismiss()
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val backgroundAlpha = (1f - (abs(dismissOffsetY.value) / 400f).coerceIn(0f, 0.8f))

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = backgroundAlpha },
            contentAlignment = Alignment.Center
        ) {
            if (mediaItem.isVideo) {
                VideoPlayerView(
                    videoUri = mediaItem.imageUrl,
                    modifier = Modifier
                        .fillMaxSize()
                        .offset {
                            IntOffset(
                                x = offset.value.x.roundToInt(),
                                y = (offset.value.y + dismissOffsetY.value).roundToInt()
                            )
                        }
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        },
                    autoPlay = isCurrentPage,
                    isLooping = true,
                    showControls = true,
                    isCircular = false
                )
            } else {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(mediaItem.imageUrl)
                        .crossfade(true)
                        .allowHardware(false)
                        .build(),
                    contentDescription = mediaItem.caption.ifBlank { "Shared photo" },
                    onState = { state ->
                        when (state) {
                            is AsyncImagePainter.State.Loading -> {
                                isImageLoading = true
                                isImageFailed = false
                            }
                            is AsyncImagePainter.State.Success -> {
                                isImageLoading = false
                                isImageFailed = false
                            }
                            is AsyncImagePainter.State.Error -> {
                                isImageLoading = false
                                isImageFailed = true
                            }
                            else -> Unit
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .offset {
                            IntOffset(
                                x = offset.value.x.roundToInt(),
                                y = (offset.value.y + dismissOffsetY.value).roundToInt()
                            )
                        }
                        .graphicsLayer {
                            scaleX = scale.value
                            scaleY = scale.value
                        },
                    contentScale = ContentScale.Fit
                )

                if (isImageLoading) {
                    CircularProgressIndicator(
                        color = Color.White.copy(alpha = 0.85f),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(36.dp)
                    )
                } else if (isImageFailed) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            Icons.Filled.BrokenImage,
                            contentDescription = "Не удалось загрузить фото",
                            tint = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "Не удалось загрузить изображение",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

private suspend fun openImageInputStream(context: Context, imageUrl: String): InputStream? = withContext(Dispatchers.IO) {
    runCatching {
        when {
            imageUrl.startsWith("http://") || imageUrl.startsWith("https://") -> {
                URL(imageUrl).openStream()
            }
            imageUrl.startsWith("/") -> {
                val f = File(imageUrl)
                if (f.exists()) FileInputStream(f) else null
            }
            else -> {
                val parsed = Uri.parse(imageUrl)
                if (parsed.scheme == "file") {
                    val f = File(parsed.path.orEmpty())
                    if (f.exists()) FileInputStream(f) else null
                } else {
                    context.contentResolver.openInputStream(parsed)
                }
            }
        }
    }.getOrNull()
}

private suspend fun savePhotoToDeviceGallery(
    context: Context,
    imageUrl: String,
    fileName: String
): Boolean = withContext(Dispatchers.IO) {
    val cleanBaseName = fileName.substringBeforeLast(".").ifBlank { "KuoteX_${System.currentTimeMillis()}" }
    val exportName = "${cleanBaseName}_${System.currentTimeMillis()}.jpg"
    val resolver = context.contentResolver

    runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, exportName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/KuoteX")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext false

        val copied = openImageInputStream(context, imageUrl)?.use { input ->
            resolver.openOutputStream(uri)?.use { output ->
                input.copyTo(output)
                output.flush()
                true
            } ?: false
        } ?: false

        if (!copied) {
            resolver.delete(uri, null, null)
            return@withContext false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
        }
        true
    }.getOrDefault(false)
}

private suspend fun sharePhotoViaFileProvider(
    context: Context,
    imageUrl: String,
    caption: String
) {
    val shareFile = withContext(Dispatchers.IO) {
        runCatching {
            val shareDir = File(context.cacheDir, "shared_media").apply { mkdirs() }
            val outFile = File(shareDir, "share_${System.currentTimeMillis()}.jpg")
            openImageInputStream(context, imageUrl)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            if (outFile.exists() && outFile.length() > 0L) outFile else null
        }.getOrNull()
    }

    val sendIntent = if (shareFile != null) {
        val contentUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.provider", shareFile)
        }.getOrNull()
        if (contentUri != null) {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else null
    } else null

    val finalIntent = sendIntent ?: Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, caption.ifBlank { imageUrl })
    }
    context.startActivity(Intent.createChooser(finalIntent, "Поделиться фото"))
}

/**
 * SHARED MEDIA GALLERY SHEET ("Показать все медиа" / Общие материалы)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedMediaGallerySheet(
    items: List<LightboxMediaItem>,
    chatTitle: String,
    onDismiss: () -> Unit,
    onItemClick: (LightboxMediaItem) -> Unit
) {
    var selectedFilter by remember { mutableStateOf("Общие материалы") }
    var gridColumns by remember { mutableStateOf(3) }
    var showGalleryMenu by remember { mutableStateOf(false) }
    var showCalendarView by remember { mutableStateOf(false) }
    var showStoriesArchive by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val filteredItems = remember(items, selectedFilter) {
        when (selectedFilter) {
            "Фотографии" -> items.filter { !it.isVideo }
            "Видео" -> items.filter { it.isVideo }
            else -> items
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            color = Color(0xFF0F0F0F),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    IconButton(onClick = {
                        if (showStoriesArchive || showCalendarView) {
                            showStoriesArchive = false
                            showCalendarView = false
                        } else {
                            onDismiss()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White)
                    }

                    Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            text = if (showStoriesArchive) "Архив историй" else if (showCalendarView) "Календарь" else chatTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!showStoriesArchive && !showCalendarView) {
                            Text(
                                text = "${items.size} медиафайла",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                    }

                    Box {
                        IconButton(onClick = { showGalleryMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "Опции", tint = Color.White)
                        }

                        DropdownMenu(
                            expanded = showGalleryMenu,
                            onDismissRequest = { showGalleryMenu = false },
                            modifier = Modifier.background(Color(0xFF222222))
                        ) {
                            DropdownMenuItem(
                                text = { Text("Увеличить", color = Color.White) },
                                onClick = {
                                    showGalleryMenu = false
                                    gridColumns = 2
                                },
                                leadingIcon = { Icon(Icons.Filled.ZoomIn, contentDescription = null, tint = Color.White) }
                            )
                            DropdownMenuItem(
                                text = { Text("Уменьшить", color = Color.White) },
                                onClick = {
                                    showGalleryMenu = false
                                    gridColumns = 4
                                },
                                leadingIcon = { Icon(Icons.Filled.ZoomOut, contentDescription = null, tint = Color.White) }
                            )
                            DropdownMenuItem(
                                text = { Text("Календарь", color = Color.White) },
                                onClick = {
                                    showGalleryMenu = false
                                    showCalendarView = true
                                },
                                leadingIcon = { Icon(Icons.Filled.CalendarToday, contentDescription = null, tint = Color.White) }
                            )
                            DropdownMenuItem(
                                text = { Text("Архив историй", color = Color.White) },
                                onClick = {
                                    showGalleryMenu = false
                                    showStoriesArchive = true
                                },
                                leadingIcon = { Icon(Icons.Filled.History, contentDescription = null, tint = Color.White) }
                            )
                        }
                    }
                }

                if (showStoriesArchive) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF1E1E1E),
                            modifier = Modifier.size(96.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("🏖️", fontSize = 48.sp)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "Историй пока нет...",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Загрузите новую историю — она появится здесь.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.Gray,
                            textAlign = TextAlign.Center
                        )
                    }
                } else if (showCalendarView) {
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        Text("Календарь медиа", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 12.dp))
                        val days = (1..31).toList()
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(7),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(days.size) { idx ->
                                val day = days[idx]
                                val linkedItem = items.getOrNull(idx)
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (linkedItem != null) Color(0xFF3390EC).copy(alpha = 0.25f) else Color.Transparent)
                                        .clickable(enabled = linkedItem != null) {
                                            linkedItem?.let { onItemClick(it) }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (linkedItem != null) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data(linkedItem.imageUrl)
                                                .allowHardware(false)
                                                .build(),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                                        )
                                    }
                                    Text(
                                        text = "$day",
                                        color = if (linkedItem != null) Color.White else Color.Gray,
                                        fontWeight = if (linkedItem != null) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Общие материалы", "Фотографии", "Видео").forEach { chip ->
                            val isSelected = selectedFilter == chip
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) Color(0xFF3390EC) else Color(0xFF222222),
                                modifier = Modifier.clickable { selectedFilter = chip }
                            ) {
                                Text(
                                    text = chip,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridColumns),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize().padding(horizontal = 2.dp)
                    ) {
                        itemsIndexed(filteredItems) { _, item ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .background(Color(0xFF222222))
                                    .clickable { onItemClick(item) }
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(item.imageUrl)
                                        .allowHardware(false)
                                        .build(),
                                    contentDescription = item.caption,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )

                                if (item.isVideo) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = Color.Black.copy(alpha = 0.6f),
                                        modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        ) {
                                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                            Spacer(Modifier.width(2.dp))
                                            Text(item.videoDuration.ifBlank { "0:08" }, color = Color.White, fontSize = 10.sp)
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
