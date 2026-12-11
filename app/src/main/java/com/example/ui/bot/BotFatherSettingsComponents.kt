package com.example.ui.bot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.Contact

val BfSettingCoralOff = Color(0xFFD96459)
val BfSettingBlueOn = Color(0xFF3E8EEB)
val BfSettingLinkBlue = Color(0xFF4A9EF8)
val BfSettingThumbDark = Color(0xFF141A23)
val BfSettingSheetBg = Color(0xFF19222E)

@Composable
fun BfSettingsPillSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    offTrackColor: Color = BfSettingCoralOff
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) BfSettingBlueOn else offTrackColor,
        animationSpec = tween(durationMillis = 160),
        label = "bf_setting_switch_track"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 3.dp,
        animationSpec = tween(durationMillis = 160),
        label = "bf_setting_switch_thumb"
    )

    Box(
        modifier = Modifier
            .size(width = 50.dp, height = 28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(trackColor)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .testTag(testTag),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(BfSettingThumbDark)
        )
    }
}

@Composable
fun BfSettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 14.dp)
        ) {
            Text(
                text = title,
                color = BfPalette.TextPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 17.sp
                )
            }
        }
        BfSettingsPillSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            testTag = testTag
        )
    }
}

@Composable
fun BfSettingsCaptionText(
    text: String,
    readMoreLabel: String? = "Read more >",
    warningPrefix: String? = null,
    onReadMoreClick: (() -> Unit)? = null,
    testTag: String = "bf_caption"
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (warningPrefix == null) {
            val annotated = remember(text, readMoreLabel, onReadMoreClick) {
                buildAnnotatedString {
                    append(text)
                    if (!readMoreLabel.isNullOrBlank() && onReadMoreClick != null) {
                        append(" ")
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = "read_more",
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = BfSettingLinkBlue,
                                        fontWeight = FontWeight.Medium
                                    )
                                ),
                                linkInteractionListener = { onReadMoreClick() }
                            )
                        ) {
                            append(readMoreLabel)
                        }
                    }
                }
            }
            Text(
                text = annotated,
                color = BfPalette.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.testTag(testTag)
            )
        } else {
            Text(
                text = text,
                color = BfPalette.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = "Предупреждение",
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier
                        .padding(top = 2.dp, end = 6.dp)
                        .size(16.dp)
                )
                val annotatedWarn = remember(warningPrefix, readMoreLabel, onReadMoreClick) {
                    buildAnnotatedString {
                        append(warningPrefix)
                        if (!readMoreLabel.isNullOrBlank() && onReadMoreClick != null) {
                            append(" ")
                            withLink(
                                LinkAnnotation.Clickable(
                                    tag = "warn_read_more",
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = BfSettingLinkBlue,
                                            fontWeight = FontWeight.Medium
                                        )
                                    ),
                                    linkInteractionListener = { onReadMoreClick() }
                                )
                            ) {
                                append(readMoreLabel)
                            }
                        }
                    }
                }
                Text(
                    text = annotatedWarn,
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.testTag(testTag)
                )
            }
        }
    }
}

@Composable
fun BfAdminRightsAccordionCardSection(
    title: String,
    allRights: List<String>,
    selectedRights: List<String>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onMasterToggle: (Boolean) -> Unit,
    onToggleRight: (String) -> Unit,
    testTagPrefix: String
) {
    val selectedSet = remember(selectedRights) { selectedRights.toSet() }
    val enabledCount = selectedSet.count { it in allRights }
    val masterChecked = enabledCount > 0

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(onClick = onToggleExpand)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("${testTagPrefix}_header"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = BfPalette.TextPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "$enabledCount/${allRights.size}",
                    color = BfPalette.TextSecondary,
                    fontSize = 14.sp
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "Свернуть права" else "Развернуть права",
                    tint = BfPalette.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            BfSettingsPillSwitch(
                checked = masterChecked,
                onCheckedChange = onMasterToggle,
                testTag = "${testTagPrefix}_master_switch"
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                allRights.forEach { right ->
                    val isChecked = right in selectedSet
                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.05f),
                        thickness = 0.75.dp,
                        modifier = Modifier.padding(start = 52.dp, end = 16.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onToggleRight(right) }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("${testTagPrefix}_right_${right.lowercase().replace(" ", "_")}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BfCircularCheckmark(checked = isChecked)
                        Spacer(Modifier.width(14.dp))
                        Text(
                            text = right,
                            color = BfPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BfCircularCheckmark(checked: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .then(
                if (checked) {
                    Modifier.background(BfSettingBlueOn)
                } else {
                    Modifier.border(1.75.dp, BfPalette.TextSecondary.copy(alpha = 0.55f), CircleShape)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Включено",
                tint = Color.White,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
fun BfSettingsInfoDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = {
            Text(
                text = title,
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Text(
                text = body,
                color = BfPalette.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("bf_settings_info_close")
            ) {
                Text("Понятно", color = BfSettingLinkBlue)
            }
        },
        dismissButton = if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
            {
                TextButton(
                    onClick = onSecondaryAction,
                    modifier = Modifier.testTag("bf_settings_info_secondary")
                ) {
                    Text(secondaryActionLabel, color = BfPalette.TextPrimary)
                }
            }
        } else null
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BfAllowedUsersBottomSheet(
    contacts: List<Contact>,
    initialSelectedIds: List<String>,
    ownerDisplayName: String,
    onDismiss: () -> Unit,
    onConfirmSelection: (List<String>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    val draftIds = remember(initialSelectedIds) {
        mutableStateListOf<String>().apply { addAll(initialSelectedIds) }
    }

    val filteredContacts = remember(contacts, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) contacts
        else contacts.filter {
            it.name.lowercase().contains(q) || (it.phoneNumber?.lowercase()?.contains(q) == true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BfSettingSheetBg,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 18.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.25f))
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Выбрать пользователей",
                color = BfPalette.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(BfPalette.Card)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Поиск",
                    tint = BfPalette.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Поиск",
                            color = BfPalette.TextSecondary,
                            fontSize = 15.sp
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = BfPalette.TextPrimary, fontSize = 15.sp),
                        cursorBrush = SolidColor(BfSettingLinkBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bf_allowed_users_search")
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "Частые контакты",
                color = BfPalette.TextSecondary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 360.dp)
            ) {
                item(key = "__owner_you__") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BfContactCircleAvatar(name = ownerDisplayName.ifBlank { "You" })
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$ownerDisplayName (Вы)",
                                color = BfPalette.TextPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "владелец бота",
                                color = BfSettingLinkBlue,
                                fontSize = 12.5.sp
                            )
                        }
                        BfCircularCheckmark(checked = true)
                    }
                }

                if (filteredContacts.isEmpty()) {
                    item(key = "__empty_contacts__") {
                        Text(
                            text = if (contacts.isEmpty()) "Дополнительные контакты пока не найдены." else "Ничего не найдено",
                            color = BfPalette.TextSecondary,
                            fontSize = 13.5.sp,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                        )
                    }
                } else {
                    items(filteredContacts, key = { it.id }) { contact ->
                        val isSelected = draftIds.contains(contact.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 58.dp)
                                .clickable {
                                    if (isSelected) draftIds.remove(contact.id) else draftIds.add(contact.id)
                                }
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                                .testTag("bf_allowed_user_${contact.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BfContactCircleAvatar(name = contact.name)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.name,
                                    color = BfPalette.TextPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "был(а) недавно",
                                    color = BfPalette.TextSecondary,
                                    fontSize = 12.5.sp
                                )
                            }
                            BfCircularCheckmark(checked = isSelected)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onConfirmSelection(draftIds.toList()) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(50.dp)
                    .testTag("bf_allowed_users_confirm"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BfSettingBlueOn)
            ) {
                Text(
                    text = "Выбрать пользователей",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun BfContactCircleAvatar(name: String) {
    val bgColor = remember(name) {
        val palette = listOf(
            Color(0xFF4CAF50),
            Color(0xFF3E8EEB),
            Color(0xFF8B5CF6),
            Color(0xFFF59E0B),
            Color(0xFFEC4899),
            Color(0xFF06B6D4)
        )
        palette[kotlin.math.abs(name.hashCode()) % palette.size]
    }
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.firstOrNull()?.uppercase() ?: "U",
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
