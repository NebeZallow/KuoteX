package com.example.ui.attachments

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun extractInlineSoundsQuery(inputText: String): String? {
    val trimmed = inputText.trimStart()
    if (!trimmed.startsWith("@sounds", ignoreCase = true)) return null
    val afterMention = trimmed.substring(7)
    if (afterMention.isNotEmpty() && !afterMention[0].isWhitespace()) return null
    return afterMention.trim()
}

@Composable
fun InlineSoundsPopup(
    query: String,
    onSelectSound: (AudioTrackItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val previewController = rememberAudioPreviewController()
    var tracks by remember { mutableStateOf<List<AudioTrackItem>>(emptyList()) }

    LaunchedEffect(query) {
        tracks = AudioCatalogRepository.loadSounds(context, query)
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF1A1B22).copy(alpha = 0.96f),
        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
        shadowElevation = 12.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .heightIn(max = 260.dp)
            .testTag("inline_sounds_popup")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = Color(0xFF9E7BFF), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "@sounds",
                        color = Color(0xFF9E7BFF),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = if (query.isBlank()) "Популярные и недавние" else "Поиск: $query",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.5.sp
                )
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            if (tracks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Звуки по запросу «$query» не найдены",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(tracks, key = { it.id }) { sound ->
                        val isPlaying = previewController.playingTrackId == sound.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    previewController.stop()
                                    onSelectSound(sound)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("inline_sound_row_${sound.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF8774E1),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { previewController.togglePlay(sound) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = if (isPlaying) "Пауза" else "Слушать",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (sound.recentLabel) {
                                        Icon(
                                            Icons.Filled.Schedule,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.55f),
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = sound.title,
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${sound.artist} • ${sound.formattedDuration()}",
                                    color = Color.White.copy(alpha = 0.52f),
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF9E7BFF).copy(alpha = 0.2f),
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        previewController.stop()
                                        onSelectSound(sound)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Отправить звук",
                                        tint = Color(0xFF9E7BFF),
                                        modifier = Modifier.size(16.dp)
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
