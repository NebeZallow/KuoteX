package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.story.StoryRecord

/** Feed row for persisted profile and channel stories. */
@Composable
fun StoryStrip(
    stories: List<StoryRecord>,
    showCreate: Boolean = false,
    ownerName: String = "Моя история",
    ownerAvatar: String? = null,
    onCreate: () -> Unit = {},
    onStoryClick: (StoryRecord) -> Unit
) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (showCreate) item(key = "create_story") {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(70.dp).clickable(onClick = onCreate)) {
                StoryAvatarRing(ownerAvatar, ownerName, viewed = false, showAdd = true)
                Text(ownerName, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        items(stories, key = { it.id }) { story ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(70.dp).clickable { onStoryClick(story) }) {
                StoryAvatarRing(story.ownerAvatar, story.ownerName, viewed = story.isViewed)
                Text(story.ownerName.ifBlank { "История" }, fontSize = 11.sp, fontWeight = if (!story.isViewed) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun StoryAvatarRing(avatar: String?, name: String, viewed: Boolean, showAdd: Boolean = false) {
    val ring = if (viewed) Brush.linearGradient(listOf(Color(0xFF666975), Color(0xFF4D505B)))
    else Brush.sweepGradient(listOf(Color(0xFF7C4DFF), Color(0xFF00E5FF), Color(0xFF00E676), Color(0xFF7C4DFF)))
    androidx.compose.foundation.layout.Box(
        Modifier.size(68.dp).border(3.dp, ring, CircleShape).padding(3.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center
    ) {
        if (!avatar.isNullOrBlank()) AsyncImage(avatar, name, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else Text(name.take(1).uppercase(), fontWeight = FontWeight.Bold)
        if (showAdd) {
            androidx.compose.foundation.layout.Box(Modifier.size(21.dp).align(Alignment.BottomEnd).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Add, "Добавить историю", tint = Color.White, modifier = Modifier.size(15.dp))
            }
        }
    }
}
