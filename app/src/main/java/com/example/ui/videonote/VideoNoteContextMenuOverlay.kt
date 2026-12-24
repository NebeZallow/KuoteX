package com.example.ui.videonote

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.Message
import com.example.ui.components.EmojiItem
import com.example.ui.components.TelegramEmojiData
import com.example.ui.media.MediaExpressionManager

val QUICK_VIDEO_NOTE_REACTIONS = listOf("❤️", "😀", "🤔", "🤝", "👍", "🤣", "🙈")
private val QUICK_SEARCH_FILTER_EMOJIS = listOf("❤️", "👍", "👎", "🎉")

internal fun filterReactionEmojis(query: String, allItems: List<EmojiItem>): List<EmojiItem> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return allItems
    return allItems.filter { item ->
        item.emoji.contains(q) ||
            item.name.lowercase().contains(q) ||
            item.keywords.any { it.lowercase().contains(q) }
    }
}

/**
 * Floating dark Telegram-style context menu overlay for circular video notes.
 * Keeps the chat and playing video note visible behind a translucent scrim.
 */
@Composable
fun VideoNoteContextMenuOverlay(
    message: Message,
    canForward: Boolean,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onSaveToDownloads: () -> Unit,
    onForward: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var expandedReactions by remember(message.id) { mutableStateOf(false) }
    val activeReactions = remember(message.reaction) {
        message.reaction.orEmpty().split(" ").filter { it.isNotBlank() }.toSet()
    }

    BackHandler {
        if (expandedReactions) expandedReactions = false else onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (expandedReactions) expandedReactions = false else onDismiss()
            }
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .testTag("video_note_context_overlay"),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = expandedReactions,
            transitionSpec = {
                (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith fadeOut()
            },
            label = "video_note_context_expand"
        ) { isExpanded ->
            if (!isExpanded) {
                Column(
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                ) {
                    // Floating quick reaction pill
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = Color(0xFF232635),
                        shadowElevation = 10.dp,
                        modifier = Modifier.testTag("video_note_reaction_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            QUICK_VIDEO_NOTE_REACTIONS.forEach { emoji ->
                                val selected = emoji in activeReactions
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) Color(0xFF3B82F6).copy(alpha = 0.32f)
                                            else Color.Transparent
                                        )
                                        .clickable {
                                            onReact(emoji)
                                            onDismiss()
                                        }
                                        .semantics { contentDescription = "Реакция $emoji" }
                                        .testTag("video_note_quick_react_$emoji"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = emoji, fontSize = 22.sp)
                                }
                            }
                            // Expand downward chevron button
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .clickable { expandedReactions = true }
                                    .semantics { contentDescription = "Ещё реакции" }
                                    .testTag("video_note_expand_reactions"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    // Action menu card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF232635),
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .widthIn(min = 236.dp, max = 276.dp)
                            .testTag("video_note_action_card")
                    ) {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            ContextMenuActionRow(
                                icon = Icons.AutoMirrored.Filled.Reply,
                                label = "Ответить",
                                testTag = "video_note_action_reply",
                                onClick = {
                                    onReply()
                                    onDismiss()
                                }
                            )
                            ContextMenuActionRow(
                                icon = Icons.Filled.Download,
                                label = "Сохранить в загрузки",
                                testTag = "video_note_action_save",
                                onClick = {
                                    onSaveToDownloads()
                                    onDismiss()
                                }
                            )
                            if (canForward) {
                                ContextMenuActionRow(
                                    icon = Icons.AutoMirrored.Filled.Forward,
                                    label = "Переслать",
                                    testTag = "video_note_action_forward",
                                    onClick = {
                                        onForward()
                                        onDismiss()
                                    }
                                )
                            }
                            ContextMenuActionRow(
                                icon = Icons.Filled.PushPin,
                                label = if (message.isPinned) "Открепить" else "Закрепить",
                                testTag = "video_note_action_pin",
                                onClick = {
                                    onTogglePin()
                                    onDismiss()
                                }
                            )
                            ContextMenuActionRow(
                                icon = Icons.Filled.Delete,
                                label = "Удалить",
                                tint = Color(0xFFFF6B6B),
                                testTag = "video_note_action_delete",
                                onClick = {
                                    onDelete()
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            } else {
                ExpandedReactionPickerCard(
                    activeReactions = activeReactions,
                    onReact = { emoji ->
                        onReact(emoji)
                        onDismiss()
                    },
                    onCollapse = { expandedReactions = false }
                )
            }
        }
    }
}

@Composable
private fun ContextMenuActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint.copy(alpha = 0.90f),
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ExpandedReactionPickerCard(
    activeReactions: Set<String>,
    onReact: (String) -> Unit,
    onCollapse: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableStateOf("recent") }

    val categories = remember { TelegramEmojiData.categories }
    val recentEmojis = remember { TelegramEmojiData.recentEmojis.toList() }
    val stickerPacks = remember { MediaExpressionManager.getActiveStickerPacks() }

    val allUniqueEmojis = remember(recentEmojis, categories) {
        buildList {
            addAll(recentEmojis)
            categories.forEach { addAll(it.emojis) }
        }.distinctBy { it.emoji }
    }

    val displayedEmojis = remember(searchQuery, selectedTab, recentEmojis, categories, allUniqueEmojis) {
        val base = when {
            searchQuery.isNotBlank() -> allUniqueEmojis
            selectedTab == "recent" -> allUniqueEmojis
            else -> categories.find { it.id == selectedTab }?.emojis ?: allUniqueEmojis
        }
        filterReactionEmojis(searchQuery, base)
    }

    val emojiRows = remember(displayedEmojis) { displayedEmojis.chunked(7) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF202330),
        shadowElevation = 14.dp,
        modifier = Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .heightIn(max = 420.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("video_note_expanded_reactions")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top category / pack icon bar
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item(key = "tab_recent") {
                    val selected = selectedTab == "recent"
                    IconButton(
                        onClick = { selectedTab = "recent" },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = "Недавние реакции",
                            tint = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                items(categories, key = { it.id }) { cat ->
                    val selected = selectedTab == cat.id
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable { selectedTab = cat.id }
                            .semantics { contentDescription = cat.title },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = cat.icon, fontSize = 20.sp)
                    }
                }
                item(key = "tab_collapse") {
                    IconButton(onClick = onCollapse) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Свернуть реакции",
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Search bar with inline quick emoji filters
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF151822),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .heightIn(min = 44.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Поиск",
                                color = Color.White.copy(alpha = 0.45f),
                                fontSize = 15.sp
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                            cursorBrush = SolidColor(Color(0xFF60A5FA)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("video_note_reaction_search")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Очистить поиск",
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else {
                        QUICK_SEARCH_FILTER_EMOJIS.forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        TelegramEmojiData.addRecent(EmojiItem(emoji))
                                        onReact(emoji)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = emoji, fontSize = 17.sp)
                            }
                        }
                    }
                }
            }

            // Scrollable emoji grid + custom app-owned packs section
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(emojiRows.size, key = { "row_$it" }) { rowIdx ->
                    val row = emojiRows[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        row.forEach { item ->
                            val isActive = item.emoji in activeReactions
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .background(
                                        if (isActive) Color(0xFF3B82F6).copy(alpha = 0.30f)
                                        else Color.Transparent
                                    )
                                    .clickable {
                                        TelegramEmojiData.addRecent(item)
                                        onReact(item.emoji)
                                    }
                                    .semantics { contentDescription = item.name.ifBlank { item.emoji } },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = item.emoji, fontSize = 24.sp)
                            }
                        }
                        repeat(7 - row.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                // Below standard emojis: app-owned sticker/reaction packs (like screenshot 6)
                if (searchQuery.isBlank() && stickerPacks.isNotEmpty()) {
                    stickerPacks.take(3).forEach { pack ->
                        item(key = "pack_header_${pack.id}") {
                            Text(
                                text = "${pack.coverEmoji} ${pack.title}",
                                color = Color.White.copy(alpha = 0.58f),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp)
                            )
                        }
                        val packRows = pack.stickers.chunked(6)
                        items(packRows.size, key = { "pack_${pack.id}_$it" }) { idx ->
                            val itemsInRow = packRows[idx]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                itemsInRow.forEach { sticker ->
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .padding(3.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(sticker.bgColorHex).copy(alpha = 0.7f))
                                            .clickable {
                                                TelegramEmojiData.addRecent(EmojiItem(sticker.emoji, sticker.label))
                                                onReact(sticker.emoji)
                                            }
                                            .semantics { contentDescription = sticker.label },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = sticker.emoji, fontSize = 22.sp)
                                    }
                                }
                                repeat(6 - itemsInRow.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                if (displayedEmojis.isEmpty()) {
                    item(key = "empty_search") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Ничего не найдено",
                                color = Color.White.copy(alpha = 0.5f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}
