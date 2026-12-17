package com.example.ui.privacy

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.example.ui.AppViewModel
import com.example.ui.LocalActiveAccount

private data class ExceptionCandidate(
    val id: String,
    val name: String,
    val subtitle: String?,
    val avatarUrl: String?,
    val isGroup: Boolean,
    val avatarColor: Color
)

private val AvatarPalette = listOf(
    Color(0xFF7B6CFF),
    Color(0xFFE09F3E),
    Color(0xFF3A86FF),
    Color(0xFFEC4899),
    Color(0xFF10B981),
    Color(0xFF8B5CF6)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrivacyExceptionsPickerScreen(
    ruleKey: PrivacyRuleKey,
    mode: ExceptionPickerMode,
    viewModel: AppViewModel,
    navController: NavController
) {
    val activeAccount = LocalActiveAccount.current
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()

    val currentRuleConfig = remember(ruleKey) {
        PrivacySettingsManager.startOrGetDraft(ruleKey)
    }
    val initialSet = remember(ruleKey, mode) {
        when (mode) {
            ExceptionPickerMode.ALWAYS_ALLOW -> currentRuleConfig.alwaysAllow
            ExceptionPickerMode.ALWAYS_DISALLOW -> currentRuleConfig.alwaysDisallow
        }
    }

    var selectedUserIds by remember { mutableStateOf(initialSet.userIds) }
    var selectedCategories by remember { mutableStateOf(initialSet.categories) }
    var searchQuery by remember { mutableStateOf("") }
    var showUnsavedDialog by remember { mutableStateOf(false) }

    val currentSet = remember(selectedUserIds, selectedCategories) {
        PrivacyExceptionSet(userIds = selectedUserIds, categories = selectedCategories)
    }
    val isDirty = currentSet != initialSet

    val allCandidates = remember(chats, contacts, activeAccount?.id) {
        val byId = LinkedHashMap<String, ExceptionCandidate>()
        chats.forEachIndexed { idx, chat ->
            if (chat.id == "saved_messages" || chat.id == activeAccount?.id) return@forEachIndexed
            val subtitle = when {
                chat.isGroup -> "Частная группа"
                chat.isChannel -> "Канал"
                chat.isBot -> "бот"
                else -> null
            }
            byId[chat.id] = ExceptionCandidate(
                id = chat.id,
                name = chat.title.ifBlank { chat.id },
                subtitle = subtitle,
                avatarUrl = null,
                isGroup = chat.isGroup || chat.isChannel,
                avatarColor = AvatarPalette[idx % AvatarPalette.size]
            )
        }
        contacts.forEachIndexed { idx, contact ->
            if (!byId.containsKey(contact.id) && contact.id != activeAccount?.id) {
                byId[contact.id] = ExceptionCandidate(
                    id = contact.id,
                    name = contact.name.ifBlank { contact.phoneNumber ?: contact.id },
                    subtitle = null,
                    avatarUrl = null,
                    isGroup = false,
                    avatarColor = AvatarPalette[(idx + 2) % AvatarPalette.size]
                )
            }
        }
        byId.values.sortedBy { it.name.lowercase() }
    }

    val filteredCandidates = remember(allCandidates, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) allCandidates
        else allCandidates.filter { it.name.lowercase().contains(q) }
    }

    val groupedCandidates = remember(filteredCandidates) {
        filteredCandidates.groupBy { candidate ->
            val first = candidate.name.trim().firstOrNull()?.uppercaseChar() ?: '#'
            if (first.isDigit() || first.isLetter()) first.toString() else "#"
        }
    }

    fun applyAndPop() {
        PrivacySettingsManager.updateDraftExceptions(ruleKey, mode, currentSet)
        navController.popBackStack()
    }

    fun handleBack() {
        if (isDirty) {
            showUnsavedDialog = true
        } else {
            navController.popBackStack()
        }
    }

    BackHandler { handleBack() }

    val availableCategories = remember(ruleKey, mode) {
        if (mode == ExceptionPickerMode.ALWAYS_ALLOW) {
            ruleKey.supportsCategories
        } else {
            ruleKey.supportsCategories.filter { it == PrivacyCategory.ARCHIVED }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PrivacyColors.ScreenBackground)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { handleBack() },
                    modifier = Modifier.testTag("exceptions_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Назад",
                        tint = PrivacyColors.TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = mode.title(ruleKey),
                    color = PrivacyColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            AnimatedVisibility(visible = selectedCategories.isNotEmpty() || selectedUserIds.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    selectedCategories.forEach { category ->
                        SelectedCategoryChip(
                            category = category,
                            onRemove = { selectedCategories = selectedCategories - category }
                        )
                    }
                    selectedUserIds.forEach { uid ->
                        val cand = allCandidates.firstOrNull { it.id == uid }
                        if (cand != null) {
                            SelectedCandidateChip(
                                candidate = cand,
                                onRemove = { selectedUserIds = selectedUserIds - uid }
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF1C1C1F))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = PrivacyColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Поиск пользователей и групп...",
                                color = PrivacyColors.TextSecondary,
                                fontSize = 15.sp
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = PrivacyColors.TextPrimary, fontSize = 15.sp),
                            cursorBrush = SolidColor(PrivacyColors.AccentPurple),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("exceptions_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Очистить поиск",
                            tint = PrivacyColors.TextSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                if (availableCategories.isNotEmpty() && searchQuery.isBlank()) {
                    item(key = "categories_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF141416))
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Категории пользователей",
                                color = PrivacyColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (!currentSet.isEmpty) {
                                Text(
                                    text = "Снять выделение",
                                    color = PrivacyColors.TextSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.clickable {
                                        selectedUserIds = emptySet()
                                        selectedCategories = emptySet()
                                    }
                                )
                            }
                        }
                    }
                    items(availableCategories, key = { "cat_${it.code}" }) { cat ->
                        val isSelected = selectedCategories.contains(cat)
                        CategoryExceptionRow(
                            category = cat,
                            selected = isSelected,
                            onClick = {
                                selectedCategories = if (isSelected) {
                                    selectedCategories - cat
                                } else {
                                    selectedCategories + cat
                                }
                            }
                        )
                    }
                } else if (!currentSet.isEmpty && groupedCandidates.isNotEmpty()) {
                    item(key = "clear_selection_bar") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = "Снять выделение",
                                color = PrivacyColors.TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.clickable {
                                    selectedUserIds = emptySet()
                                    selectedCategories = emptySet()
                                }
                            )
                        }
                    }
                }

                groupedCandidates.forEach { (letter, groupItems) ->
                    item(key = "header_$letter") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF121214))
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = letter,
                                color = PrivacyColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    items(groupItems, key = { it.id }) { candidate ->
                        val isSelected = selectedUserIds.contains(candidate.id)
                        CandidateExceptionRow(
                            candidate = candidate,
                            selected = isSelected,
                            onClick = {
                                selectedUserIds = if (isSelected) {
                                    selectedUserIds - candidate.id
                                } else {
                                    selectedUserIds + candidate.id
                                }
                            }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { applyAndPop() },
            shape = CircleShape,
            containerColor = PrivacyColors.AccentPurple,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(20.dp)
                .size(56.dp)
                .testTag("exceptions_confirm_fab")
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Подтвердить",
                modifier = Modifier.size(26.dp)
            )
        }
    }

    if (showUnsavedDialog) {
        TelegramStyleDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = "Несохранённые изменения",
            dismissLabel = "Сбросить",
            confirmLabel = "Применить",
            onDismissAction = {
                showUnsavedDialog = false
                navController.popBackStack()
            },
            onConfirm = {
                showUnsavedDialog = false
                applyAndPop()
            }
        ) {
            Text(
                text = "Вы изменили настройки приватности. Применить изменения?",
                color = PrivacyColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
        }
    }
}

@Composable
private fun CategoryExceptionRow(
    category: PrivacyCategory,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bgColor = when (category) {
        PrivacyCategory.MINI_APPS_AND_BOTS -> Color(0xFF4BA3E3)
        PrivacyCategory.PREMIUM_SUBSCRIBERS -> PrivacyColors.AccentPurple
        PrivacyCategory.ARCHIVED -> Color(0xFF8B5CF6)
    }
    val icon = when (category) {
        PrivacyCategory.MINI_APPS_AND_BOTS -> Icons.Filled.SmartToy
        PrivacyCategory.PREMIUM_SUBSCRIBERS -> Icons.Filled.Star
        PrivacyCategory.ARCHIVED -> Icons.Filled.Inventory2
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(46.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(bgColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            if (selected) {
                SelectedCheckBadge(modifier = Modifier.align(Alignment.BottomEnd))
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = category.title,
                color = PrivacyColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = category.subtitle,
                color = PrivacyColors.TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CandidateExceptionRow(
    candidate: ExceptionCandidate,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(46.dp)) {
            if (!candidate.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = candidate.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(candidate.avatarColor)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(candidate.avatarColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = candidate.name.take(2).uppercase(),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (selected) {
                SelectedCheckBadge(modifier = Modifier.align(Alignment.BottomEnd))
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = candidate.name,
                color = PrivacyColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (candidate.subtitle == null) {
                com.example.ui.MemberPresence(candidate.id, PrivacyColors.TextSecondary, 13.sp)
            } else {
                Text(candidate.subtitle, color = PrivacyColors.TextSecondary, fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SelectedCheckBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(PrivacyColors.GreenCheck)
            .border(1.5.dp, PrivacyColors.ScreenBackground, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = "Выбрано",
            tint = Color.White,
            modifier = Modifier.size(11.dp)
        )
    }
}

@Composable
private fun SelectedCategoryChip(
    category: PrivacyCategory,
    onRemove: () -> Unit
) {
    val bgColor = when (category) {
        PrivacyCategory.MINI_APPS_AND_BOTS -> Color(0xFF4BA3E3)
        PrivacyCategory.PREMIUM_SUBSCRIBERS -> PrivacyColors.AccentPurple
        PrivacyCategory.ARCHIVED -> Color(0xFF8B5CF6)
    }
    val icon = when (category) {
        PrivacyCategory.MINI_APPS_AND_BOTS -> Icons.Filled.SmartToy
        PrivacyCategory.PREMIUM_SUBSCRIBERS -> Icons.Filled.Star
        PrivacyCategory.ARCHIVED -> Icons.Filled.Inventory2
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF212124))
            .clickable(onClick = onRemove)
            .padding(start = 3.dp, end = 12.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = category.shortChipLabel,
            color = PrivacyColors.TextPrimary,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 132.dp)
        )
    }
}

@Composable
private fun SelectedCandidateChip(
    candidate: ExceptionCandidate,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF212124))
            .clickable(onClick = onRemove)
            .padding(start = 3.dp, end = 12.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!candidate.avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = candidate.avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(candidate.avatarColor)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(candidate.avatarColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = candidate.name.take(1).uppercase(),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = candidate.name,
            color = PrivacyColors.TextPrimary,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp)
        )
    }
}
