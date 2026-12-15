package com.example.ui.attachments

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.media.ChatFileTransferManager
import com.example.media.ChatVideoTransferManager
import com.example.media.FileDownloadState
import com.example.ui.Message
import com.example.ui.components.LightboxMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale

internal data class ParsedFileDocument(
    val uri: String,
    val localUri: String,
    val storagePath: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val thumbBase64: String,
    val isSpoiler: Boolean
)

internal fun parseFileDocumentData(message: Message): ParsedFileDocument {
    var uri = message.mediaPath.orEmpty()
    var localUri = ""
    var storagePath = ""
    var name = "Файл"
    var sizeBytes = 0L
    var mimeType = ""
    var thumbBase64 = ""
    var isSpoiler = false

    val raw = message.documentData
    if (!raw.isNullOrBlank()) {
        runCatching {
            val json = JSONObject(raw)
            uri = json.optString("uri", uri).ifBlank { uri }
            localUri = json.optString("localUri", "")
            storagePath = json.optString("storagePath", "")
            name = json.optString("name", "").ifBlank { json.optString("fileName", "Файл") }
            sizeBytes = json.optLong("size", 0L).coerceAtLeast(0L)
            mimeType = json.optString("mimeType", "")
            thumbBase64 = json.optString("thumbBase64", "")
            isSpoiler = json.optBoolean("isSpoiler", false)
        }
    }

    val resolvedMime = ChatFileTransferManager.inferMimeType(name, mimeType)
    return ParsedFileDocument(
        uri = uri,
        localUri = localUri,
        storagePath = storagePath,
        name = name.ifBlank { "Файл" },
        sizeBytes = sizeBytes,
        mimeType = resolvedMime,
        thumbBase64 = thumbBase64,
        isSpoiler = isSpoiler
    )
}

@Composable
fun FileMessageBubbleContent(
    message: Message,
    senderName: String?,
    isMe: Boolean,
    isSelectionMode: Boolean,
    onSelectionClick: () -> Unit,
    onOpenInMediaViewer: (LightboxMediaItem) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val parsed = remember(message.id, message.documentData, message.mediaPath) {
        parseFileDocumentData(message)
    }
    val downloadStates by ChatFileTransferManager.downloadStates.collectAsState()
    val downloadState = downloadStates[message.id]

    var cachedFile by remember(message.id, parsed.uri, parsed.localUri, parsed.storagePath) {
        mutableStateOf(
            ChatFileTransferManager.findExistingLocalOrCachedFile(
                context = context,
                fileUrl = parsed.uri,
                localUri = parsed.localUri,
                storagePath = parsed.storagePath,
                fileName = parsed.name
            )
        )
    }
    LaunchedEffect(downloadState) {
        if (downloadState is FileDownloadState.Ready) {
            cachedFile = downloadState.localFile
        }
    }

    var spoilerRevealed by remember(message.id) { mutableStateOf(false) }
    var showFileActionDialog by remember { mutableStateOf(false) }
    var activeLocalFileForDialog by remember { mutableStateOf<File?>(null) }
    var textPreviewContent by remember { mutableStateOf<String?>(null) }

    val isImageFile = remember(parsed.mimeType, parsed.name) {
        ChatFileTransferManager.isImageMimeOrName(parsed.mimeType, parsed.name)
    }
    val isVideoFile = remember(parsed.mimeType, parsed.name, message.mediaType) {
        ChatFileTransferManager.isVideoMimeOrName(parsed.mimeType, parsed.name) ||
            message.mediaType.equals("video", ignoreCase = true)
    }
    val ext = remember(parsed.name) {
        parsed.name.substringAfterLast('.', "").uppercase(Locale.US).take(5)
    }
    val isDownloading = downloadState is FileDownloadState.Downloading
    val downloadProgress = (downloadState as? FileDownloadState.Downloading)?.progress ?: 0f

    val thumbBitmap = remember(message.id, parsed.thumbBase64) {
        ChatVideoTransferManager.decodeThumbnailBitmap("file_${message.id}", parsed.thumbBase64)
    }

    fun launchDownloadAndOpen() {
        if (isDownloading) return
        coroutineScope.launch {
            val file = cachedFile ?: ChatFileTransferManager.ensureFileCached(
                context = context,
                stateKey = message.id,
                fileUrl = parsed.uri,
                localUri = parsed.localUri,
                storagePath = parsed.storagePath,
                fileName = parsed.name
            )
            if (file == null || !file.exists() || file.length() <= 0L) {
                Toast.makeText(context, "Не удалось загрузить файл", Toast.LENGTH_SHORT).show()
                return@launch
            }
            cachedFile = file
            val resolvedFileUri = Uri.fromFile(file).toString()

            if (isImageFile || isVideoFile) {
                onOpenInMediaViewer(
                    LightboxMediaItem(
                        messageId = message.id,
                        imageUrl = resolvedFileUri,
                        senderName = senderName?.takeIf { it.isNotBlank() } ?: if (isMe) "Вы" else message.senderId,
                        timestamp = message.timestamp,
                        caption = message.text,
                        fileName = parsed.name,
                        isMe = isMe,
                        isVideo = isVideoFile,
                        sizeBytes = file.length().coerceAtLeast(parsed.sizeBytes),
                        thumbBase64 = parsed.thumbBase64,
                        storagePath = parsed.storagePath
                    )
                )
            } else {
                activeLocalFileForDialog = file
                textPreviewContent = if (isTextPreviewable(parsed.mimeType, parsed.name) && file.length() <= 256 * 1024L) {
                    withContext(Dispatchers.IO) {
                        runCatching { file.readText().take(4000) }.getOrNull()
                    }
                } else {
                    null
                }
                showFileActionDialog = true
            }
        }
    }

    if (showFileActionDialog && activeLocalFileForDialog != null) {
        val localFile = activeLocalFileForDialog!!
        AlertDialog(
            onDismissRequest = { showFileActionDialog = false },
            containerColor = Color(0xFF1D2029),
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = parsed.name,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val effectiveSize = localFile.length().coerceAtLeast(parsed.sizeBytes)
                    Text(
                        text = buildString {
                            if (ext.isNotBlank()) append("$ext • ")
                            append(ChatFileTransferManager.formatFileSize(effectiveSize).ifBlank { "Документ" })
                        },
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 13.sp
                    )
                    if (!textPreviewContent.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF12141B),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                        ) {
                            Text(
                                text = textPreviewContent!!,
                                color = Color(0xFFE2E8F0),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = {
                                showFileActionDialog = false
                                val opened = ChatFileTransferManager.openFileInSystemViewer(
                                    context = context,
                                    file = localFile,
                                    mimeType = parsed.mimeType
                                )
                                if (!opened) {
                                    Toast.makeText(context, "Нет подходящего приложения для открытия", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("file_dialog_open_button")
                        ) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF64B5F6))
                            Spacer(Modifier.width(4.dp))
                            Text("Открыть", color = Color(0xFF64B5F6), maxLines = 1)
                        }
                        TextButton(
                            onClick = {
                                showFileActionDialog = false
                                coroutineScope.launch {
                                    val saved = ChatFileTransferManager.saveFileToDownloads(
                                        context = context,
                                        sourceFile = localFile,
                                        displayName = parsed.name,
                                        mimeType = parsed.mimeType
                                    )
                                    Toast.makeText(
                                        context,
                                        if (saved) "Сохранено в Загрузки/KuoteX" else "Не удалось сохранить файл",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("file_dialog_save_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF81C784))
                            Spacer(Modifier.width(4.dp))
                            Text("Сохранить", color = Color(0xFF81C784), maxLines = 1)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showFileActionDialog = false
                        ChatFileTransferManager.shareFileViaFileProvider(
                            context = context,
                            file = localFile,
                            mimeType = parsed.mimeType
                        )
                    }
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF9E7BFF))
                    Spacer(Modifier.width(4.dp))
                    Text("Поделиться", color = Color(0xFF9E7BFF))
                }
            },
            dismissButton = {
                TextButton(onClick = { showFileActionDialog = false }) {
                    Text("Закрыть", color = Color.White.copy(alpha = 0.72f))
                }
            }
        )
    }

    val badgeColor = remember(ext, isImageFile, isVideoFile) {
        when {
            isImageFile -> Color(0xFF3E8EFA)
            isVideoFile -> Color(0xFF7E57C2)
            ext == "PDF" -> Color(0xFFE53935)
            ext in setOf("ZIP", "RAR", "7Z", "TAR", "GZ") -> Color(0xFFF59E0B)
            ext in setOf("DOC", "DOCX", "TXT", "MD", "CSV") -> Color(0xFF29B6F6)
            ext == "APK" -> Color(0xFF43A047)
            else -> Color(0xFF5C6BC0)
        }
    }

    val fileIcon = remember(parsed.mimeType, isImageFile, isVideoFile, ext) {
        when {
            isImageFile -> Icons.Filled.Image
            isVideoFile -> Icons.Filled.VideoFile
            ChatFileTransferManager.isAudioMimeOrName(parsed.mimeType, parsed.name) -> Icons.Filled.AudioFile
            ext == "PDF" -> Icons.Filled.PictureAsPdf
            ext in setOf("ZIP", "RAR", "7Z") -> Icons.Filled.FolderZip
            ext in setOf("TXT", "MD", "CSV", "JSON", "DOC", "DOCX") -> Icons.Filled.Description
            else -> Icons.AutoMirrored.Filled.InsertDriveFile
        }
    }

    val isHiddenSpoiler = parsed.isSpoiler && !spoilerRevealed

    Column(modifier = Modifier.widthIn(min = 210.dp, max = 276.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (isMe) Color.Black.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f)
                )
                .clickable {
                    if (isSelectionMode) {
                        onSelectionClick()
                    } else if (isHiddenSpoiler) {
                        spoilerRevealed = true
                    } else {
                        launchDownloadAndOpen()
                    }
                }
                .padding(8.dp)
                .testTag("chat_file_bubble_${message.id}")
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(badgeColor),
                contentAlignment = Alignment.Center
            ) {
                if (!isHiddenSpoiler && thumbBitmap != null && isImageFile) {
                    Image(
                        bitmap = thumbBitmap.asImageBitmap(),
                        contentDescription = parsed.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.22f))
                    )
                }

                when {
                    isHiddenSpoiler -> {
                        Icon(
                            Icons.Filled.VisibilityOff,
                            contentDescription = "Скрытый файл",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    isDownloading -> {
                        CircularProgressIndicator(
                            progress = { downloadProgress.coerceIn(0.05f, 1f) },
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.25f),
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    cachedFile == null -> {
                        Icon(
                            Icons.Filled.Download,
                            contentDescription = "Скачать файл",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    isVideoFile -> {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = "Открыть видео",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    else -> {
                        Icon(
                            fileIcon,
                            contentDescription = parsed.name,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isHiddenSpoiler) "Скрытый файл (спойлер)" else parsed.name,
                    color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                val sizeLabel = ChatFileTransferManager.formatFileSize(
                    (cachedFile?.length() ?: parsed.sizeBytes).coerceAtLeast(0L)
                )
                val statusLabel = when {
                    isHiddenSpoiler -> "Нажмите, чтобы открыть"
                    isDownloading -> "Загрузка ${(downloadProgress * 100).toInt()}%"
                    downloadState is FileDownloadState.Error -> "Ошибка загрузки • Повторить"
                    cachedFile != null && isImageFile -> "${sizeLabel.ifBlank { ext }} • Открыть фото"
                    cachedFile != null && isVideoFile -> "${sizeLabel.ifBlank { ext }} • Смотреть видео"
                    cachedFile != null -> listOf(sizeLabel, ext).filter { it.isNotBlank() }.joinToString(" • ")
                    else -> listOf(sizeLabel, "Скачать").filter { it.isNotBlank() }.joinToString(" • ")
                }
                Text(
                    text = statusLabel,
                    color = (if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.82f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!isHiddenSpoiler && cachedFile != null && !isDownloading) {
                IconButton(
                    onClick = {
                        val file = cachedFile ?: return@IconButton
                        coroutineScope.launch {
                            val saved = ChatFileTransferManager.saveFileToDownloads(
                                context = context,
                                sourceFile = file,
                                displayName = parsed.name,
                                mimeType = parsed.mimeType
                            )
                            Toast.makeText(
                                context,
                                if (saved) "Сохранено в Загрузки/KuoteX" else "Не удалось сохранить файл",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Сохранить в Загрузки",
                        tint = (if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary).copy(alpha = 0.78f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (message.text.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = message.text,
                color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private fun isTextPreviewable(mimeType: String, fileName: String): Boolean {
    val m = mimeType.lowercase(Locale.US)
    val n = fileName.lowercase(Locale.US)
    return m.startsWith("text/") ||
        m == "application/json" ||
        n.endsWith(".txt") ||
        n.endsWith(".json") ||
        n.endsWith(".md") ||
        n.endsWith(".csv") ||
        n.endsWith(".log") ||
        n.endsWith(".xml")
}
