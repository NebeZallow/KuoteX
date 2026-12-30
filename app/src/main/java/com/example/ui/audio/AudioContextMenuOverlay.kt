package com.example.ui.audio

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.Message
import com.example.ui.videonote.ExpandedReactionPickerCard
import com.example.ui.videonote.QUICK_VIDEO_NOTE_REACTIONS

/**
 * Dedicated floating dark Telegram-style context menu overlay for voice messages and audio files.
 * Reuses the expandable reaction picker from VideoNoteContextMenuOverlay.
 */
@Composable
fun AudioContextMenuOverlay(
    message: Message,
    isMe: Boolean,
    canForward: Boolean,
    canEdit: Boolean = false,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onSaveToMusic: () -> Unit,
    onForward: () -> Unit,
    onShare: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDelete: () -> Unit,
    isInProfile: Boolean = false,
    onToggleProfileTrack: (() -> Unit)? = null,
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
            .background(Color.Black.copy(alpha = 0.38f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (expandedReactions) expandedReactions = false else onDismiss()
            }
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .testTag("audio_context_overlay"),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = expandedReactions,
            transitionSpec = {
                (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith fadeOut()
            },
            label = "audio_context_expand"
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
                        modifier = Modifier.testTag("audio_reaction_pill")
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
                                        .testTag("audio_quick_react_$emoji"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = emoji, fontSize = 22.sp)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .clickable { expandedReactions = true }
                                    .semantics { contentDescription = "Ещё реакции" }
                                    .testTag("audio_expand_reactions"),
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

                    // Action card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF232635),
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .widthIn(min = 240.dp, max = 284.dp)
                            .testTag("audio_action_card")
                    ) {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            if (isMe) {
                                val statusText = when {
                                    message.isRead -> "прочитано"
                                    message.isDelivered -> "доставлено"
                                    else -> "в очереди"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = if (message.isRead) Icons.Filled.DoneAll else Icons.Filled.Done,
                                        contentDescription = null,
                                        tint = if (message.isRead) Color(0xFF60A5FA) else Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = statusText,
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                HorizontalDivider(
                                    color = Color.White.copy(alpha = 0.08f),
                                    thickness = 0.6.dp
                                )
                            }

                            AudioMenuActionRow(
                                icon = Icons.AutoMirrored.Filled.Reply,
                                label = "Ответить",
                                testTag = "audio_action_reply",
                                onClick = {
                                    onReply()
                                    onDismiss()
                                }
                            )
                            AudioMenuActionRow(
                                icon = Icons.Filled.LibraryMusic,
                                label = "Сохранить в Музыку",
                                testTag = "audio_action_save_music",
                                onClick = {
                                    onSaveToMusic()
                                    onDismiss()
                                }
                            )
                            if (onToggleProfileTrack != null) {
                                AudioMenuActionRow(
                                    icon = if (isInProfile) Icons.Filled.DeleteOutline else Icons.Filled.PlaylistAdd,
                                    label = if (isInProfile) "Убрать из профиля" else "Сохранить в профиль",
                                    tint = if (isInProfile) Color(0xFFFF6B6B) else Color(0xFF6EA0FF),
                                    testTag = if (isInProfile) "audio_action_remove_profile" else "audio_action_save_profile",
                                    onClick = {
                                        onToggleProfileTrack()
                                        onDismiss()
                                    }
                                )
                            }
                            if (canForward) {
                                AudioMenuActionRow(
                                    icon = Icons.AutoMirrored.Filled.Forward,
                                    label = "Переслать",
                                    testTag = "audio_action_forward",
                                    onClick = {
                                        onForward()
                                        onDismiss()
                                    }
                                )
                            }
                            AudioMenuActionRow(
                                icon = Icons.Filled.Share,
                                label = "Поделиться",
                                testTag = "audio_action_share",
                                onClick = {
                                    onShare()
                                    onDismiss()
                                }
                            )
                            AudioMenuActionRow(
                                icon = Icons.Filled.PushPin,
                                label = if (message.isPinned) "Открепить" else "Закрепить",
                                testTag = "audio_action_pin",
                                onClick = {
                                    onTogglePin()
                                    onDismiss()
                                }
                            )
                            if (canEdit && onEdit != null) {
                                AudioMenuActionRow(
                                    icon = Icons.Filled.Edit,
                                    label = "Изменить",
                                    testTag = "audio_action_edit",
                                    onClick = {
                                        onEdit()
                                        onDismiss()
                                    }
                                )
                            }
                            AudioMenuActionRow(
                                icon = Icons.Filled.Delete,
                                label = "Удалить",
                                tint = Color(0xFFFF6B6B),
                                testTag = "audio_action_delete",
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

/**
 * Modular dark quick-action modal sheet opened from an audio bubble's `⋮` button
 * or the expanded compact audio player sheet's `⋮` button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioQuickActionSheet(
    item: ChatAudioItem,
    canForward: Boolean,
    showJumpToChat: Boolean,
    onSaveToMusic: () -> Unit,
    onForward: () -> Unit,
    onShare: () -> Unit,
    onShowInChat: () -> Unit,
    isInProfile: Boolean = false,
    onToggleProfileTrack: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1F2330),
        contentColor = Color.White,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.25f)) },
        modifier = Modifier.testTag("audio_quick_action_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text(
                    text = item.displayTitle,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.displayArtist,
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(
                color = Color.White.copy(alpha = 0.08f),
                modifier = Modifier.padding(vertical = 8.dp)
            )

            AudioMenuActionRow(
                icon = Icons.Filled.LibraryMusic,
                label = "Сохранить в Музыку",
                testTag = "audio_quick_save_music",
                onClick = {
                    onSaveToMusic()
                    onDismiss()
                }
            )
            if (onToggleProfileTrack != null) {
                AudioMenuActionRow(
                    icon = if (isInProfile) Icons.Filled.DeleteOutline else Icons.Filled.PlaylistAdd,
                    label = if (isInProfile) "Убрать из профиля" else "Сохранить в профиль",
                    tint = if (isInProfile) Color(0xFFFF6B6B) else Color(0xFF6EA0FF),
                    testTag = if (isInProfile) "audio_quick_remove_profile" else "audio_quick_save_profile",
                    onClick = {
                        onToggleProfileTrack()
                        onDismiss()
                    }
                )
            }
            if (canForward) {
                AudioMenuActionRow(
                    icon = Icons.AutoMirrored.Filled.Forward,
                    label = "Переслать",
                    testTag = "audio_quick_forward",
                    onClick = {
                        onForward()
                        onDismiss()
                    }
                )
            }
            AudioMenuActionRow(
                icon = Icons.Filled.Share,
                label = "Поделиться",
                testTag = "audio_quick_share",
                onClick = {
                    onShare()
                    onDismiss()
                }
            )
            if (showJumpToChat) {
                AudioMenuActionRow(
                    icon = Icons.Filled.ChatBubbleOutline,
                    label = "Показать в чате",
                    testTag = "audio_quick_show_in_chat",
                    onClick = {
                        onShowInChat()
                        onDismiss()
                    }
                )
            }
        }
    }
}

@Composable
private fun AudioMenuActionRow(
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
