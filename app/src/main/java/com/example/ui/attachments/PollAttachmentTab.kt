package com.example.ui.attachments

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.channel.PollData
import com.example.ui.channel.PollInlineAttachment
import com.example.ui.channel.PollOption
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

private val PollBgDark = Color(0xFF141519)
private val PollCardDark = Color(0xFF1E1F25)
private val PollAccent = Color(0xFF9E7BFF)

private enum class PollAttachTarget {
    DESCRIPTION,
    EXPLANATION,
    OPTION
}

data class CountryChoice(val code: String, val flag: String, val nameRu: String)

private val AllCountryChoices = listOf(
    CountryChoice("AU", "🇦🇺", "Австралия"),
    CountryChoice("AT", "🇦🇹", "Австрия"),
    CountryChoice("AZ", "🇦🇿", "Азербайджан"),
    CountryChoice("AL", "🇦🇱", "Албания"),
    CountryChoice("DZ", "🇩🇿", "Алжир"),
    CountryChoice("VI", "🇻🇮", "Виргинские о-ва (США)"),
    CountryChoice("AS", "🇦🇸", "Американское Самоа"),
    CountryChoice("AI", "🇦🇮", "Ангилья"),
    CountryChoice("AR", "🇦🇷", "Аргентина"),
    CountryChoice("AM", "🇦🇲", "Армения"),
    CountryChoice("BY", "🇧🇾", "Беларусь"),
    CountryChoice("BR", "🇧🇷", "Бразилия"),
    CountryChoice("GB", "🇬🇧", "Великобритания"),
    CountryChoice("DE", "🇩🇪", "Германия"),
    CountryChoice("GE", "🇬🇪", "Грузия"),
    CountryChoice("IL", "🇮🇱", "Израиль"),
    CountryChoice("IN", "🇮🇳", "Индия"),
    CountryChoice("ES", "🇪🇸", "Испания"),
    CountryChoice("IT", "🇮🇹", "Италия"),
    CountryChoice("KZ", "🇰🇿", "Казахстан"),
    CountryChoice("CA", "🇨🇦", "Канада"),
    CountryChoice("CN", "🇨🇳", "Китай"),
    CountryChoice("KG", "🇰🇬", "Кыргызстан"),
    CountryChoice("AE", "🇦🇪", "ОАЭ"),
    CountryChoice("PL", "🇵🇱", "Польша"),
    CountryChoice("RU", "🇷🇺", "Россия"),
    CountryChoice("US", "🇺🇸", "США"),
    CountryChoice("TR", "🇹🇷", "Турция"),
    CountryChoice("UZ", "🇺🇿", "Узбекистан"),
    CountryChoice("UA", "🇺🇦", "Украина"),
    CountryChoice("FR", "🇫🇷", "Франция"),
    CountryChoice("JP", "🇯🇵", "Япония")
)

@Composable
fun PollAttachmentTab(
    chatId: String,
    creatorId: String,
    creatorName: String,
    onBack: () -> Unit,
    onPollCreated: (PollData) -> Unit,
    modifier: Modifier = Modifier,
    sheetState: AttachmentSheetUiState? = null
) {
    val expandProgress = sheetState?.expandProgress ?: 1f
    val topSafeInsetDp = sheetState?.topSafeInsetDp ?: 0.dp
    val bottomOverlayInsetDp = sheetState?.bottomCarouselInsetDp ?: 78.dp
    val partialDragHandlePadding = (14f * (1f - expandProgress)).dp
    var question by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var questionAttachment by remember { mutableStateOf<PollInlineAttachment?>(null) }

    val options = remember { mutableStateListOf("" to null as PollInlineAttachment?, "" to null as PollInlineAttachment?) }
    var isMultipleChoice by remember { mutableStateOf(true) }
    var allowRevote by remember { mutableStateOf(true) }
    var shuffleOptions by remember { mutableStateOf(true) }
    var isQuiz by remember { mutableStateOf(false) }
    var correctOptionIndex by remember { mutableStateOf(0) }
    var explanation by remember { mutableStateOf("") }
    var explanationAttachment by remember { mutableStateOf<PollInlineAttachment?>(null) }

    var subscribersOnly24h by remember { mutableStateOf(false) }
    var geoRestrictionEnabled by remember { mutableStateOf(false) }
    var selectedCountries by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showCountryPicker by remember { mutableStateOf(false) }

    var durationEnabled by remember { mutableStateOf(false) }
    var durationHoursPreset by remember { mutableStateOf<Int?>(24) }
    var customEndTimeMs by remember { mutableStateOf<Long?>(null) }
    var showDurationDropdown by remember { mutableStateOf(false) }
    var showCustomTimeWheel by remember { mutableStateOf(false) }
    var hideResultsUntilClosed by remember { mutableStateOf(false) }

    var activeMiniAttachTarget by remember { mutableStateOf<Pair<PollAttachTarget, Int>?>(null) }

    val validOptionsCount = options.count { it.first.isNotBlank() }
    val canCreate = question.isNotBlank() && validOptionsCount >= 2

    if (showCountryPicker) {
        PollCountryPickerDialog(
            initialSelected = selectedCountries,
            onDismiss = { showCountryPicker = false },
            onSave = { picked ->
                selectedCountries = picked
                showCountryPicker = false
            }
        )
    }

    if (showCustomTimeWheel) {
        PollEndTimeWheelDialog(
            onDismiss = { showCustomTimeWheel = false },
            onConfirm = { timestampMs ->
                durationHoursPreset = null
                customEndTimeMs = timestampMs
                showCustomTimeWheel = false
            }
        )
    }

    activeMiniAttachTarget?.let { (targetType, optIdx) ->
        PollInlineMiniAttachSheet(
            onDismiss = { activeMiniAttachTarget = null },
            onAttachmentSelected = { attached ->
                when (targetType) {
                    PollAttachTarget.DESCRIPTION -> questionAttachment = attached
                    PollAttachTarget.EXPLANATION -> explanationAttachment = attached
                    PollAttachTarget.OPTION -> {
                        if (optIdx in options.indices) {
                            options[optIdx] = options[optIdx].first to attached
                        }
                    }
                }
                activeMiniAttachTarget = null
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PollBgDark)
            .then(sheetState?.contentNestedScrollModifier ?: Modifier)
            .testTag("poll_attachment_tab")
    ) {
        // Floating Sticky Top Header: Back + Новый опрос + Создать
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topSafeInsetDp + partialDragHandlePadding + 6.dp, start = 12.dp, end = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = PollCardDark,
                modifier = Modifier
                    .size(44.dp)
                    .clickable(onClick = onBack)
                    .testTag("poll_back_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White)
                }
            }
            Spacer(Modifier.width(10.dp))
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = PollCardDark,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Новый опрос",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Button(
                        onClick = {
                            val cleanOptions = options.mapIndexedNotNull { idx, (txt, att) ->
                                if (txt.isBlank()) null
                                else PollOption(id = idx, text = txt.trim(), attachment = att)
                            }
                            val resolvedExpiresAt = when {
                                !durationEnabled -> null
                                customEndTimeMs != null -> customEndTimeMs
                                durationHoursPreset != null -> System.currentTimeMillis() + durationHoursPreset!! * 3600_000L
                                else -> null
                            }
                            val newPoll = PollData(
                                id = UUID.randomUUID().toString(),
                                chatId = chatId,
                                creatorId = creatorId,
                                creatorName = creatorName,
                                question = question.trim(),
                                options = cleanOptions,
                                isAnonymous = true,
                                isMultipleChoice = isMultipleChoice && !isQuiz,
                                isQuiz = isQuiz,
                                correctOptionIndex = if (isQuiz) correctOptionIndex.coerceIn(0, (cleanOptions.size - 1).coerceAtLeast(0)) else null,
                                explanation = if (isQuiz && explanation.isNotBlank()) explanation.trim() else null,
                                description = description.trim().takeIf { it.isNotBlank() },
                                questionAttachment = questionAttachment,
                                explanationAttachment = if (isQuiz) explanationAttachment else null,
                                allowRevote = allowRevote,
                                shuffleOptions = shuffleOptions,
                                subscribersOnly24h = subscribersOnly24h,
                                restrictedCountries = if (geoRestrictionEnabled) selectedCountries else emptySet(),
                                expiresAt = resolvedExpiresAt,
                                hideResultsUntilClosed = durationEnabled && hideResultsUntilClosed
                            )
                            onPollCreated(newPoll)
                        },
                        enabled = canCreate,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PollAccent,
                            disabledContainerColor = PollAccent.copy(alpha = 0.28f),
                            contentColor = Color.White,
                            disabledContentColor = Color.White.copy(alpha = 0.55f)
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("poll_create_submit_button")
                    ) {
                        Text("Создать", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomOverlayInsetDp + 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card 1: Question + Optional Description
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = PollCardDark,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Вопрос", color = PollAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        TextField(
                            value = question,
                            onValueChange = { question = it },
                            placeholder = { Text("Текст вопроса", color = Color.White.copy(alpha = 0.42f)) },
                            colors = transparentPollFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("poll_question_input")
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextField(
                                value = description,
                                onValueChange = { description = it },
                                placeholder = { Text("Описание (необязательно)", color = Color.White.copy(alpha = 0.42f)) },
                                colors = transparentPollFieldColors(),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { activeMiniAttachTarget = PollAttachTarget.DESCRIPTION to -1 }
                            ) {
                                Icon(
                                    Icons.Filled.AttachFile,
                                    contentDescription = "Прикрепить к вопросу",
                                    tint = if (questionAttachment != null) PollAccent else Color.White.copy(alpha = 0.5f)
                                )
                            }
                        }
                        questionAttachment?.let { att ->
                            PollInlineAttachmentBadge(att = att, onClear = { questionAttachment = null })
                        }
                    }
                }
            }

            // Card 2: Answer Options (up to 12)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = PollCardDark,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Варианты ответа", color = PollAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))

                        options.forEachIndexed { idx, (optText, optAtt) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isQuiz) {
                                    RadioButton(
                                        selected = correctOptionIndex == idx,
                                        onClick = { correctOptionIndex = idx },
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = Color(0xFF4CAF50),
                                            unselectedColor = Color.White.copy(alpha = 0.5f)
                                        )
                                    )
                                } else {
                                    IconButton(
                                        onClick = {
                                            if (idx > 0) {
                                                val item = options.removeAt(idx)
                                                options.add(idx - 1, item)
                                            }
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.DragHandle,
                                            contentDescription = "Переместить вариант вверх",
                                            tint = Color.White.copy(alpha = 0.4f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                TextField(
                                    value = optText,
                                    onValueChange = { options[idx] = it to optAtt },
                                    placeholder = { Text("Ответ", color = Color.White.copy(alpha = 0.42f)) },
                                    colors = transparentPollFieldColors(),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("poll_option_input_$idx")
                                )
                                IconButton(
                                    onClick = { activeMiniAttachTarget = PollAttachTarget.OPTION to idx },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.AttachFile,
                                        contentDescription = "Прикрепить к варианту",
                                        tint = if (optAtt != null) PollAccent else Color.White.copy(alpha = 0.5f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                if (options.size > 2) {
                                    IconButton(
                                        onClick = { options.removeAt(idx) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Удалить вариант",
                                            tint = Color.White.copy(alpha = 0.45f),
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                            optAtt?.let { att ->
                                PollInlineAttachmentBadge(
                                    att = att,
                                    onClear = { options[idx] = options[idx].first to null }
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        }

                        if (options.size < 12) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { options.add("" to null) }
                                    .padding(vertical = 12.dp)
                                    .testTag("poll_add_option_button"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(PollAccent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Text("Добавить ответ...", color = PollAccent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Можно добавить ещё ${12 - options.size} вариантов ответа.",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }

            // Card 3: Granular Settings
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = PollCardDark,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(vertical = 12.dp)) {
                        Text(
                            "Настройки",
                            color = PollAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )

                        PollSettingToggleRow(
                            icon = Icons.Filled.Checklist,
                            badgeColor = Color(0xFFF5A623),
                            title = "Несколько ответов",
                            subtitle = "Участники могут выбрать более одного варианта ответа",
                            checked = isMultipleChoice && !isQuiz,
                            onCheckedChange = { enabled ->
                                isMultipleChoice = enabled
                                if (enabled) isQuiz = false
                            }
                        )
                        PollSettingToggleRow(
                            icon = Icons.Filled.Sync,
                            badgeColor = Color(0xFF9C5CFF),
                            title = "Изменение ответа",
                            subtitle = "Участники могут изменить выбранный ответ",
                            checked = allowRevote,
                            onCheckedChange = { allowRevote = it }
                        )
                        PollSettingToggleRow(
                            icon = Icons.Filled.Shuffle,
                            badgeColor = Color(0xFFE67E22),
                            title = "Случайный порядок",
                            subtitle = "Ответы отображаются у всех участников в случайном порядке",
                            checked = shuffleOptions,
                            onCheckedChange = { shuffleOptions = it }
                        )
                        PollSettingToggleRow(
                            icon = Icons.Filled.CheckBox,
                            badgeColor = Color(0xFF34C759),
                            title = "Правильный ответ",
                            subtitle = "Отметьте правильный вариант",
                            checked = isQuiz,
                            onCheckedChange = { enabled ->
                                isQuiz = enabled
                                if (enabled) isMultipleChoice = false
                            }
                        )
                        PollSettingToggleRow(
                            icon = Icons.Filled.Group,
                            badgeColor = Color(0xFF3B82F6),
                            title = "Только подписчики",
                            subtitle = "Голосовать могут только подписавшиеся 24+ часа назад",
                            checked = subscribersOnly24h,
                            onCheckedChange = { subscribersOnly24h = it }
                        )
                        PollSettingToggleRow(
                            icon = Icons.Filled.LocationOn,
                            badgeColor = Color(0xFF2CB5E8),
                            title = "Ограничение географии",
                            subtitle = "Голосовать могут только пользователи из выбранных стран",
                            checked = geoRestrictionEnabled,
                            onCheckedChange = { enabled ->
                                geoRestrictionEnabled = enabled
                                if (enabled && selectedCountries.isEmpty()) showCountryPicker = true
                            }
                        )
                        AnimatedVisibility(visible = geoRestrictionEnabled) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showCountryPicker = true }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("poll_select_countries_row"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Выбранные страны", color = Color.White, fontSize = 15.sp)
                                Text(
                                    text = if (selectedCountries.isEmpty()) "Выбрать" else "${selectedCountries.size} выбр.",
                                    color = PollAccent,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        PollSettingToggleRow(
                            icon = Icons.Filled.Timer,
                            badgeColor = Color(0xFFFF4B6E),
                            title = "Ограничение срока",
                            subtitle = "Опрос завершится в заданное время",
                            checked = durationEnabled,
                            onCheckedChange = { durationEnabled = it }
                        )

                        AnimatedVisibility(visible = durationEnabled) {
                            Column {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showDurationDropdown = true }
                                            .padding(horizontal = 16.dp, vertical = 12.dp)
                                            .testTag("poll_duration_picker_row"),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Срок проведения", color = Color.White, fontSize = 15.sp)
                                        val durationLabel = when {
                                            customEndTimeMs != null -> SimpleDateFormat("dd.MM HH:mm", Locale("ru")).format(customEndTimeMs!!)
                                            durationHoursPreset == 1 -> "1 час"
                                            durationHoursPreset == 3 -> "3 часа"
                                            durationHoursPreset == 8 -> "8 часов"
                                            durationHoursPreset == 72 -> "72 часа"
                                            else -> "24 часа"
                                        }
                                        Text(durationLabel, color = PollAccent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    }

                                    DropdownMenu(
                                        expanded = showDurationDropdown,
                                        onDismissRequest = { showDurationDropdown = false },
                                        containerColor = Color(0xFF25262E)
                                    ) {
                                        listOf(
                                            1 to "1 час",
                                            3 to "3 часа",
                                            8 to "8 часов",
                                            24 to "24 часа",
                                            72 to "72 часа"
                                        ).forEach { (hrs, label) ->
                                            DropdownMenuItem(
                                                text = { Text(label, color = Color.White) },
                                                leadingIcon = {
                                                    Icon(Icons.Outlined.Schedule, contentDescription = null, tint = Color.White.copy(alpha = 0.8f))
                                                },
                                                onClick = {
                                                    durationHoursPreset = hrs
                                                    customEndTimeMs = null
                                                    showDurationDropdown = false
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Другой", color = Color.White) },
                                            leadingIcon = {
                                                Icon(Icons.Filled.Tune, contentDescription = null, tint = PollAccent)
                                            },
                                            onClick = {
                                                showDurationDropdown = false
                                                showCustomTimeWheel = true
                                            }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Скрыть результаты", color = Color.White, fontSize = 15.sp)
                                    Switch(
                                        checked = hideResultsUntilClosed,
                                        onCheckedChange = { hideResultsUntilClosed = it },
                                        colors = SwitchDefaults.colors(checkedTrackColor = PollAccent, checkedThumbColor = Color.White)
                                    )
                                }
                                Text(
                                    text = "Если включено, результаты будут скрыты до завершения опроса.",
                                    color = Color.White.copy(alpha = 0.45f),
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Card 4: Quiz Explanation
            if (isQuiz) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = PollCardDark,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Объяснение", color = PollAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextField(
                                    value = explanation,
                                    onValueChange = { explanation = it },
                                    placeholder = { Text("Добавить объяснение", color = Color.White.copy(alpha = 0.42f)) },
                                    colors = transparentPollFieldColors(),
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { activeMiniAttachTarget = PollAttachTarget.EXPLANATION to -1 }) {
                                    Icon(
                                        Icons.Filled.AttachFile,
                                        contentDescription = "Прикрепить к объяснению",
                                        tint = if (explanationAttachment != null) PollAccent else Color.White.copy(alpha = 0.5f)
                                    )
                                }
                            }
                            explanationAttachment?.let { att ->
                                PollInlineAttachmentBadge(att = att, onClear = { explanationAttachment = null })
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Участники увидят этот текст, если выберут неправильный ответ (полезно для образовательных тестов).",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun transparentPollFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    cursorColor = PollAccent
)

@Composable
private fun PollInlineAttachmentBadge(
    att: PollInlineAttachment,
    onClear: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = PollAccent.copy(alpha = 0.14f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = when (att.type) {
                    "music" -> Icons.Filled.MusicNote
                    "location" -> Icons.Filled.LocationOn
                    else -> Icons.Filled.Image
                },
                contentDescription = null,
                tint = PollAccent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = att.title,
                color = Color.White,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClear, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Убрать вложение", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun PollSettingToggleRow(
    icon: ImageVector,
    badgeColor: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(badgeColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Color.White.copy(alpha = 0.48f), fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = PollAccent,
                checkedThumbColor = Color.White,
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                uncheckedThumbColor = Color.White.copy(alpha = 0.7f)
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PollCountryPickerDialog(
    initialSelected: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(initialSelected) }

    val filtered = remember(search) {
        val q = search.trim().lowercase(Locale.getDefault())
        if (q.isBlank()) AllCountryChoices
        else AllCountryChoices.filter { it.nameRu.lowercase(Locale.getDefault()).contains(q) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF191A20),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Text("Выберите страны", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Поиск стран", color = Color.White.copy(alpha = 0.45f)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.55f)) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFF24252C),
                    unfocusedContainerColor = Color(0xFF24252C),
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (selected.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(selected.toList()) { code ->
                        val country = AllCountryChoices.find { it.code == code }
                        if (country != null) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Color(0xFF2A2B33),
                                modifier = Modifier.clickable { selected = selected - code }
                            ) {
                                Text(
                                    text = "${country.flag} ${country.nameRu}",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Глобальный поиск", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                if (selected.isNotEmpty()) {
                    Text(
                        text = "Снять выделение",
                        color = PollAccent,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { selected = emptySet() }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            LazyColumn(modifier = Modifier.weight(1f)) {
                items(filtered, key = { it.code }) { c ->
                    val isChecked = selected.contains(c.code)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = if (isChecked) selected - c.code else selected + c.code
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = {
                                selected = if (isChecked) selected - c.code else selected + c.code
                            },
                            colors = CheckboxDefaults.colors(checkedColor = PollAccent, checkmarkColor = Color.White)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(c.flag, fontSize = 20.sp)
                        Spacer(Modifier.width(12.dp))
                        Text(c.nameRu, color = Color.White, fontSize = 16.sp)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { onSave(selected) },
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PollAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Сохранить", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    if (selected.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = CircleShape, color = Color.White) {
                            Text(
                                text = "${selected.size}",
                                color = PollAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PollEndTimeWheelDialog(
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val days = remember {
        val fmt = SimpleDateFormat("EE, dd MMM", Locale("ru"))
        val cal = Calendar.getInstance()
        (0..14).map { offset ->
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            val label = when (offset) {
                0 -> "Сегодня"
                1 -> "Завтра"
                else -> fmt.format(c.time)
            }
            label to c.timeInMillis
        }
    }
    var selectedDayIdx by remember { mutableStateOf(0) }
    var selectedHour by remember { mutableStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    var selectedMinute by remember { mutableStateOf((Calendar.getInstance().get(Calendar.MINUTE) + 15) % 60) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF191A20),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Окончание опроса",
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Start)
            )
            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .height(42.dp)
                        .border(1.dp, PollAccent.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                )
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyColumn(
                        state = rememberLazyListState(),
                        modifier = Modifier.weight(1.7f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        itemsIndexed(days) { idx, (label, _) ->
                            val isSel = idx == selectedDayIdx
                            Text(
                                text = label,
                                color = if (isSel) Color.White else Color.White.copy(alpha = 0.4f),
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = if (isSel) 16.sp else 14.sp,
                                modifier = Modifier
                                    .clickable { selectedDayIdx = idx }
                                    .padding(vertical = 10.dp)
                            )
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.weight(0.7f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        items(24) { h ->
                            val isSel = h == selectedHour
                            Text(
                                text = String.format(Locale.US, "%02d", h),
                                color = if (isSel) Color.White else Color.White.copy(alpha = 0.4f),
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = if (isSel) 17.sp else 14.sp,
                                modifier = Modifier
                                    .clickable { selectedHour = h }
                                    .padding(vertical = 10.dp)
                            )
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.weight(0.7f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        items(60) { m ->
                            val isSel = m == selectedMinute
                            Text(
                                text = String.format(Locale.US, "%02d", m),
                                color = if (isSel) Color.White else Color.White.copy(alpha = 0.4f),
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                fontSize = if (isSel) 17.sp else 14.sp,
                                modifier = Modifier
                                    .clickable { selectedMinute = m }
                                    .padding(vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = days[selectedDayIdx].second
                        set(Calendar.HOUR_OF_DAY, selectedHour)
                        set(Calendar.MINUTE, selectedMinute)
                        set(Calendar.SECOND, 0)
                    }
                    val ts = cal.timeInMillis.coerceAtLeast(System.currentTimeMillis() + 60_000L)
                    onConfirm(ts)
                },
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PollAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Выбрать", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            Text("Завершится через выбранное время", color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PollInlineMiniAttachSheet(
    onDismiss: () -> Unit,
    onAttachmentSelected: (PollInlineAttachment) -> Unit
) {
    val context = LocalContext.current
    var miniTab by remember { mutableStateOf(0) } // 0 = Галерея, 1 = Музыка, 2 = Геопозиция
    var tracks by remember { mutableStateOf<List<AudioTrackItem>>(emptyList()) }
    var coords by remember { mutableStateOf(58.6035 to 49.6680) }
    var address by remember { mutableStateOf("Текущая геопозиция") }

    LaunchedEffect(miniTab) {
        if (miniTab == 1 && tracks.isEmpty()) {
            val (p, s) = AudioCatalogRepository.loadMusicCatalog(context, "")
            tracks = p + s
        } else if (miniTab == 2) {
            val gps = DeviceLocationRepository.fetchCurrentCoordinates(context)
            if (gps != null) coords = gps
            address = DeviceLocationRepository.reverseGeocode(context, coords.first, coords.second)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF17181E)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 280.dp, max = 380.dp)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (miniTab) {
                    0 -> {
                        val samples = remember {
                            listOf(
                                "https://picsum.photos/seed/poll1/400",
                                "https://picsum.photos/seed/poll2/400",
                                "https://picsum.photos/seed/poll3/400",
                                "https://picsum.photos/seed/poll4/400",
                                "https://picsum.photos/seed/poll5/400",
                                "https://picsum.photos/seed/poll6/400"
                            )
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(samples.chunked(3)) { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEachIndexed { idx, url ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color(0xFF23242D),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(92.dp)
                                                .clickable {
                                                    onAttachmentSelected(
                                                        PollInlineAttachment(
                                                            type = "photo",
                                                            title = "Изображение",
                                                            uri = url
                                                        )
                                                    )
                                                }
                                        ) {
                                            coil.compose.AsyncImage(
                                                model = url,
                                                contentDescription = "Изображение ${idx + 1}",
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(tracks, key = { it.id }) { t ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            onAttachmentSelected(
                                                PollInlineAttachment(
                                                    type = "music",
                                                    title = "${t.title} — ${t.artist}",
                                                    subtitle = t.formattedDuration(),
                                                    uri = t.uri
                                                )
                                            )
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.size(36.dp).clip(CircleShape).background(PollAccent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(t.title, color = Color.White, fontWeight = FontWeight.Medium)
                                        Text("${t.artist} • ${t.formattedDuration()}", color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = PollAccent, modifier = Modifier.size(44.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(address, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = {
                                    onAttachmentSelected(
                                        PollInlineAttachment(
                                            type = "location",
                                            title = address,
                                            subtitle = String.format(Locale.US, "%.4f, %.4f", coords.first, coords.second)
                                        )
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PollAccent),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text("Прикрепить геопозицию", color = Color.White)
                            }
                        }
                    }
                }
            }

            // Bottom 3-tab mini pill matching screenshot
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color(0xFF23242C),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        Triple(0, Icons.Filled.Image, "Галерея"),
                        Triple(1, Icons.Filled.PlayCircle, "Музыка"),
                        Triple(2, Icons.Filled.LocationOn, "Геопозиция")
                    ).forEach { (idx, icon, label) ->
                        val active = miniTab == idx
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = if (active) PollAccent.copy(alpha = 0.22f) else Color.Transparent,
                            modifier = Modifier.clickable { miniTab = idx }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Icon(icon, contentDescription = label, tint = if (active) PollAccent else Color.White.copy(alpha = 0.7f))
                                Text(label, color = if (active) PollAccent else Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
