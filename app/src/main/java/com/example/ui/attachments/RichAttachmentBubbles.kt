package com.example.ui.attachments

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

data class ContactAttachmentPayload(
    val id: String,
    val name: String,
    val phone: String,
    val avatarUrl: String? = null,
    // Device address-book IDs and KuoteX user IDs have different namespaces.
    val isKuoteXProfile: Boolean = false
) {
    fun toDocumentJson(): String = JSONObject().apply {
        put("type", "telegram_contact")
        put("id", id)
        put("name", name)
        put("phone", phone)
        if (!avatarUrl.isNullOrBlank()) put("avatarUrl", avatarUrl)
        if (isKuoteXProfile) put("kuotexProfile", true)
    }.toString()

    companion object {
        fun fromDocumentJson(raw: String?): ContactAttachmentPayload? {
            if (raw.isNullOrBlank() || !raw.contains("\"type\":\"telegram_contact\"")) return null
            return try {
                val j = JSONObject(raw)
                if (j.optString("type") != "telegram_contact") return null
                ContactAttachmentPayload(
                    id = j.optString("id", ""),
                    name = j.optString("name", "Контакт"),
                    phone = j.optString("phone", ""),
                avatarUrl = j.optString("avatarUrl", "").takeIf { it.isNotBlank() },
                isKuoteXProfile = j.optBoolean("kuotexProfile", false)
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class SoundAttachmentPayload(
    val id: String,
    val title: String,
    val artist: String,
    val durationSec: Int,
    val uri: String,
    val isSoundEffect: Boolean,
    val viaInlineSounds: Boolean,
    val storagePath: String = "",
    val localUri: String = "",
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val mimeType: String = "audio/mpeg"
) {
    fun toDocumentJson(): String = JSONObject().apply {
        put("type", "telegram_sound")
        put("trackId", id)
        put("title", title)
        put("artist", artist)
        put("durationSec", durationSec)
        put("uri", uri)
        if (localUri.isNotBlank()) put("localUri", localUri)
        if (storagePath.isNotBlank()) put("storagePath", storagePath)
        if (fileName.isNotBlank()) put("fileName", fileName)
        if (sizeBytes > 0L) put("size", sizeBytes)
        if (mimeType.isNotBlank()) put("mimeType", mimeType)
        put("isSoundEffect", isSoundEffect)
        put("viaInlineSounds", viaInlineSounds)
    }.toString()

    companion object {
        fun fromDocumentJson(raw: String?): SoundAttachmentPayload? {
            if (raw.isNullOrBlank() || !raw.contains("\"type\":\"telegram_sound\"")) return null
            return try {
                val j = JSONObject(raw)
                if (j.optString("type") != "telegram_sound") return null
                SoundAttachmentPayload(
                    id = j.optString("trackId", ""),
                    title = j.optString("title", "Аудио"),
                    artist = j.optString("artist", ""),
                    durationSec = j.optInt("durationSec", 2),
                    uri = j.optString("uri", ""),
                    isSoundEffect = j.optBoolean("isSoundEffect", false),
                    viaInlineSounds = j.optBoolean("viaInlineSounds", false),
                    storagePath = j.optString("storagePath", ""),
                    localUri = j.optString("localUri", ""),
                    fileName = j.optString("fileName", "").ifBlank { j.optString("name", "") },
                    sizeBytes = j.optLong("size", 0L).coerceAtLeast(0L),
                    mimeType = j.optString("mimeType", "audio/mpeg").ifBlank { "audio/mpeg" }
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

@Composable
fun LocationMessageBubbleContent(
    payload: LocationAttachmentPayload,
    isMe: Boolean
) {
    val context = LocalContext.current
    Column(modifier = Modifier.widthIn(min = 210.dp, max = 270.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(138.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    runCatching {
                        val geoUri = Uri.parse(
                            "geo:${payload.latitude},${payload.longitude}?q=${payload.latitude},${payload.longitude}(${Uri.encode(payload.address)})"
                        )
                        context.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
                    }
                }
        ) {
            InteractiveOsmMapViewport(
                centerLat = payload.latitude,
                centerLon = payload.longitude,
                userLat = payload.latitude,
                userLon = payload.longitude,
                showUserDot = false,
                zoom = 15,
                layer = payload.mapLayer,
                onCenterChanged = null,
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
            ) {
                Text(
                    text = if (payload.isLive) "Live • ${payload.liveDurationMinutes} мин" else payload.mapLayer.label,
                    color = if (payload.isLive) Color(0xFF4CAF50) else Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (payload.isLive) "Трансляция геопозиции" else "Геопозиция",
            color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
        Text(
            text = payload.address.ifBlank {
                String.format(Locale.US, "%.4f, %.4f", payload.latitude, payload.longitude)
            },
            color = (if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.85f),
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ContactMessageBubbleContent(
    payload: ContactAttachmentPayload,
    isMe: Boolean,
    onContactChat: ((String) -> Unit)? = null,
    isSelectionMode: Boolean = false
) {
    val context = LocalContext.current
    val canOpenChat = !isSelectionMode && payload.isKuoteXProfile &&
        payload.id.length in 1..128 && payload.id.all { it.isLetterOrDigit() || it == '-' || it == '_' }
    Row(
        modifier = Modifier
            .widthIn(min = 190.dp, max = 260.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = !isSelectionMode && payload.phone.isNotBlank(), onClickLabel = "Позвонить") {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", payload.phone, null)))
                }
            }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(if (isMe) Color.White.copy(alpha = 0.22f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            if (!payload.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(payload.avatarUrl).crossfade(true).build(),
                    contentDescription = payload.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = payload.name.take(1).uppercase(),
                    color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = payload.name,
                color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = payload.phone.ifBlank { "Контакт" },
                color = (if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.85f),
                fontSize = 12.5.sp
            )
        }
        if (canOpenChat && onContactChat != null) {
            IconButton(onClick = { onContactChat(payload.id) }) {
                Icon(
                    Icons.Filled.Chat,
                    contentDescription = "Открыть контакт в KuoteX",
                    tint = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun SoundMessageBubbleContent(
    payload: SoundAttachmentPayload,
    isMe: Boolean
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val controller = rememberAudioPreviewController()
    val downloadStates by com.example.media.ChatFileTransferManager.downloadStates.collectAsState()
    val stateKey = remember(payload.id, payload.uri) {
        payload.id.ifBlank { payload.uri }
    }
    val downloadState = downloadStates[stateKey]
    val isDownloading = downloadState is com.example.media.FileDownloadState.Downloading
    var cachedFile by remember(payload.id, payload.uri, payload.localUri, payload.storagePath) {
        mutableStateOf(
            com.example.media.ChatFileTransferManager.findExistingLocalOrCachedFile(
                context = context,
                fileUrl = payload.uri,
                localUri = payload.localUri,
                storagePath = payload.storagePath,
                fileName = payload.fileName.ifBlank { "${payload.title}.mp3" }
            )
        )
    }
    LaunchedEffect(downloadState) {
        if (downloadState is com.example.media.FileDownloadState.Ready) {
            cachedFile = downloadState.localFile
        }
    }

    val isPlaying = controller.playingTrackId == payload.id
    var playbackFraction by remember(payload.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            playbackFraction = controller.currentPositionFraction()
            kotlinx.coroutines.delay(150L)
        }
        playbackFraction = 0f
    }

    fun resolveTrackAndPlay() {
        if (isPlaying) {
            controller.stop()
            return
        }
        if (isDownloading) return

        val readyFile = cachedFile
        if (readyFile != null && readyFile.exists()) {
            controller.togglePlay(
                AudioTrackItem(
                    id = payload.id,
                    title = payload.title,
                    artist = payload.artist,
                    durationSec = payload.durationSec,
                    uri = Uri.fromFile(readyFile).toString(),
                    isSoundEffect = payload.isSoundEffect
                )
            )
            return
        }

        coroutineScope.launch {
            val file = com.example.media.ChatFileTransferManager.ensureFileCached(
                context = context,
                stateKey = stateKey,
                fileUrl = payload.uri,
                localUri = payload.localUri,
                storagePath = payload.storagePath,
                fileName = payload.fileName.ifBlank { "${payload.title}.mp3" }
            )
            val playableUri = if (file != null && file.exists()) {
                cachedFile = file
                Uri.fromFile(file).toString()
            } else {
                com.example.media.ChatVideoTransferManager.resolvePlayableHttpOrStorageUrl(
                    videoUrl = payload.uri,
                    storagePath = payload.storagePath
                ) ?: payload.uri
            }
            if (playableUri.isNotBlank()) {
                controller.togglePlay(
                    AudioTrackItem(
                        id = payload.id,
                        title = payload.title,
                        artist = payload.artist,
                        durationSec = payload.durationSec,
                        uri = playableUri,
                        isSoundEffect = payload.isSoundEffect
                    )
                )
            } else {
                android.widget.Toast.makeText(context, "Аудиофайл недоступен", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    val trackMeta = remember(payload) {
        AudioTrackItem(
            id = payload.id,
            title = payload.title,
            artist = payload.artist,
            durationSec = payload.durationSec,
            uri = payload.uri,
            isSoundEffect = payload.isSoundEffect
        )
    }

    Column(modifier = Modifier.widthIn(min = 210.dp, max = 272.dp)) {
        if (payload.viaInlineSounds) {
            Text(
                text = "via @sounds",
                color = if (isMe) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f) else Color(0xFF9E7BFF),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { resolveTrackAndPlay() }
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (isMe) Color.White.copy(alpha = 0.24f) else Color(0xFF9E7BFF)),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isDownloading -> {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = payload.title.ifBlank { payload.fileName.ifBlank { "Аудио" } },
                    color = if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sizeLabel = com.example.media.ChatFileTransferManager.formatFileSize(payload.sizeBytes)
                val subtitle = listOfNotNull(
                    payload.artist.takeIf { it.isNotBlank() },
                    trackMeta.formattedDuration(),
                    sizeLabel.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                Text(
                    text = if (isDownloading) "Загрузка аудио..." else subtitle,
                    color = (if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isPlaying) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { playbackFraction },
                        color = if (isMe) Color.White else Color(0xFF9E7BFF),
                        trackColor = (if (isMe) Color.White else Color(0xFF9E7BFF)).copy(alpha = 0.22f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
            IconButton(
                onClick = {
                    coroutineScope.launch {
                        val file = cachedFile ?: com.example.media.ChatFileTransferManager.ensureFileCached(
                            context = context,
                            stateKey = stateKey,
                            fileUrl = payload.uri,
                            localUri = payload.localUri,
                            storagePath = payload.storagePath,
                            fileName = payload.fileName.ifBlank { "${payload.title}.mp3" }
                        )
                        if (file != null && file.exists()) {
                            cachedFile = file
                            val opened = com.example.media.ChatFileTransferManager.openFileInSystemViewer(
                                context = context,
                                file = file,
                                mimeType = payload.mimeType
                            )
                            if (!opened) {
                                android.widget.Toast.makeText(context, "Нет приложения для открытия аудио", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            android.widget.Toast.makeText(context, "Не удалось скачать аудиофайл", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.OpenInNew,
                    contentDescription = "Открыть аудио в другом приложении",
                    tint = (if (isMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.75f),
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
fun ArticleMessageBubbleContent(
    payload: ArticleDraftPayload,
    isMe: Boolean
) {
    var showReader by remember { mutableStateOf(false) }

    if (showReader) {
        ArticleReaderDialog(article = payload, onDismiss = { showReader = false })
    }

    val mediaCount = remember(payload) { payload.blocks.count { it is ArticleBlock.MediaBlock } }
    val tableCount = remember(payload) { payload.blocks.count { it is ArticleBlock.TableBlock } }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isMe) Color.Black.copy(alpha = 0.2f) else Color(0xFF1D1F28),
        border = BorderStroke(0.75.dp, Color(0xFF9E7BFF).copy(alpha = 0.35f)),
        modifier = Modifier
            .widthIn(min = 210.dp, max = 280.dp)
            .clickable { showReader = true }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Article, contentDescription = null, tint = Color(0xFF9E7BFF), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Статья", color = Color(0xFF9E7BFF), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                if (payload.isSilentBroadcast) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(12.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = payload.title.ifBlank { payload.subtitle.ifBlank { "Без названия" } },
                color = Color.White,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (payload.subtitle.isNotBlank() && payload.title.isNotBlank()) {
                Text(
                    text = payload.subtitle,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = payload.buildPlainTextSummary(),
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 12.5.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (mediaCount > 0 || tableCount > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = buildString {
                        if (mediaCount > 0) append("📎 Вложений: $mediaCount ")
                        if (tableCount > 0) append("📊 Таблиц: $tableCount")
                    }.trim(),
                    color = Color(0xFF9E7BFF),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Открыть статью →",
                color = Color(0xFF9E7BFF),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun ArticleReaderDialog(
    article: ArticleDraftPayload,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            color = Color(0xFF141519),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Закрыть статью", tint = Color.White)
                    }
                    Text("Просмотр статьи", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (article.title.isNotBlank()) {
                        item {
                            Text(article.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (article.subtitle.isNotBlank()) {
                        item {
                            Text(article.subtitle, color = Color.White.copy(alpha = 0.78f), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    items(article.blocks, key = { it.id }) { block ->
                        when (block) {
                            is ArticleBlock.Paragraph -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (block.isQuote) {
                                                Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(Color(0xFF1E1F26))
                                                    .padding(10.dp)
                                            } else Modifier
                                        )
                                ) {
                                    if (block.isQuote) {
                                        Box(modifier = Modifier.width(3.dp).height(22.dp).background(Color(0xFF9E7BFF)))
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = block.text,
                                        color = Color.White.copy(alpha = 0.92f),
                                        fontSize = 15.sp,
                                        lineHeight = 22.sp,
                                        fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
                                        fontStyle = if (block.isItalic) FontStyle.Italic else FontStyle.Normal
                                    )
                                }
                            }
                            is ArticleBlock.Heading -> {
                                Text(block.text, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            }
                            is ArticleBlock.ListBlock -> {
                                var expanded by remember(block.id) { mutableStateOf(!block.isCollapsed) }
                                Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF1D1E25)) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (block.style == ArticleListStyle.COLLAPSIBLE) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                                    contentDescription = null,
                                                    tint = Color(0xFF9E7BFF)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(block.collapsibleTitle, color = Color(0xFF9E7BFF), fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        AnimatedVisibility(visible = expanded || block.style != ArticleListStyle.COLLAPSIBLE) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                block.items.forEachIndexed { idx, txt ->
                                                    val prefix = when (block.style) {
                                                        ArticleListStyle.NUMBERED -> "${idx + 1}. "
                                                        ArticleListStyle.CHECKLIST -> if (block.checkedIndices.contains(idx)) "☑ " else "☐ "
                                                        else -> "• "
                                                    }
                                                    Text(prefix + txt, color = Color.White.copy(alpha = 0.9f), fontSize = 14.5.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            is ArticleBlock.TableBlock -> {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF1D1E25),
                                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f))
                                ) {
                                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        block.rows.forEachIndexed { rIdx, row ->
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                row.forEach { cell ->
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .background(if (rIdx == 0) Color(0xFF282A36) else Color(0xFF22232B), RoundedCornerShape(4.dp))
                                                            .padding(6.dp)
                                                    ) {
                                                        Text(
                                                            cell.ifBlank { "—" },
                                                            color = Color.White,
                                                            fontSize = 13.sp,
                                                            fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            is ArticleBlock.LatexBlock -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFF211F2D),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Σ  ${block.formula}",
                                        color = Color(0xFFD6C4FF),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 15.sp,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                            is ArticleBlock.MediaBlock -> {
                                if (block.mediaKind == "photo" || block.mediaKind == "video") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(210.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.Black),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context).data(Uri.parse(block.uri)).crossfade(true).build(),
                                            contentDescription = block.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (block.mediaKind == "video") {
                                            Icon(Icons.Filled.PlayCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
                                        }
                                    }
                                } else {
                                    Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF1D1E25)) {
                                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.InsertDriveFile, contentDescription = null, tint = Color(0xFF3E95EA))
                                            Spacer(Modifier.width(10.dp))
                                            Text(block.title, color = Color.White, fontSize = 14.sp)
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
