package com.example.ui.audio

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Formats the slim Telegram-style profile track strip label.
 * Example: "The Subways - Rock'n'Roll Queen.mp3" or just "Rock'n'Roll Queen.mp3" if artist is unknown.
 */
fun formatProfileMusicLabel(track: ProfilePlaylistTrack): String {
    val title = track.displayTitle.trim()
    val artist = track.artist.trim()
    return if (artist.isNotEmpty() && artist != "<unknown>" && !title.equals(artist, ignoreCase = true)) {
        "$artist - $title"
    } else {
        title
    }
}

/**
 * Slim dark Telegram-style audio bar displayed directly under the profile header.
 * - Tap the bar to immediately play/toggle the displayed song in the background audio engine.
 * - Tap the chevron (`>`) to open the full profile playlist modal sheet.
 * - Shows animated equalizer bars while playing, or a crisp music note icon when idle/paused.
 */
@Composable
fun ProfileMusicBar(
    tracks: List<ProfilePlaylistTrack>,
    controller: ChatAudioPlayerController,
    onOpenPlaylist: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (tracks.isEmpty()) return
    val state by controller.state.collectAsStateWithLifecycle()

    // Display the actively playing profile track if one is in the profile playlist; otherwise the first track.
    val activeTrack = tracks.firstOrNull { track ->
        val itemId = state.activeMessageId ?: return@firstOrNull false
        itemId == "profile_${track.id}" ||
            itemId == track.id ||
            (track.localUri.isNotBlank() && state.activeItem?.localUri == track.localUri) ||
            (track.sourceUrl.isNotBlank() && state.activeItem?.sourceUrl == track.sourceUrl)
    } ?: tracks.first()

    val isThisPlaying = state.isPlaying && (
        state.activeMessageId == "profile_${activeTrack.id}" ||
            state.activeMessageId == activeTrack.id ||
            (activeTrack.localUri.isNotBlank() && state.activeItem?.localUri == activeTrack.localUri) ||
            (activeTrack.sourceUrl.isNotBlank() && state.activeItem?.sourceUrl == activeTrack.sourceUrl)
        )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF1D2332))
            .testTag("profile_music_bar")
    ) {
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.6.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable {
                    val playlistItems = tracks.map { it.toChatAudioItem() }
                    val targetItem = playlistItems.firstOrNull { it.messageId == "profile_${activeTrack.id}" }
                        ?: activeTrack.toChatAudioItem()
                    controller.playOrToggle(targetItem, playlistItems)
                }
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isThisPlaying) {
                ProfileEqualizerGlyph(
                    color = Color(0xFF6EA0FF),
                    modifier = Modifier.size(width = 18.dp, height = 16.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.MusicNote,
                    contentDescription = "Трек в профиле",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(Modifier.width(10.dp))

            Text(
                text = formatProfileMusicLabel(activeTrack),
                color = if (isThisPlaying) Color.White else Color.White.copy(alpha = 0.90f),
                fontSize = 14.sp,
                fontWeight = if (isThisPlaying) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = onOpenPlaylist,
                modifier = Modifier.testTag("profile_music_bar_open_playlist")
            ) {
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Открыть плейлист профиля",
                    tint = Color.White.copy(alpha = 0.62f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.6.dp)
    }
}

@Composable
private fun ProfileEqualizerGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "profile_eq")
    val bar1 by transition.animateFloat(
        initialValue = 0.30f,
        targetValue = 1.00f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq_1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq_2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq_3"
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(bar1, bar2, bar3).forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((14f * fraction).dp.coerceAtLeast(3.dp))
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}
