package com.example.ui.bot

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.botapi.BotExtendedConfig
import com.example.ui.botapi.BotInlineMenuButton
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import java.util.UUID

private val inlineFeedbackOptions = listOf(
    "0%" to 0,
    "0.1%" to 0,
    "1%" to 1,
    "10%" to 10,
    "100%" to 100
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BfInlineModeSettingsScreen(bot: CustomBot) {
    val context = LocalContext.current
    val botsVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val ext = remember(bot.id, botsVersion, bot.extendedConfigJson) { bot.readExtendedConfig() }
    val primaryUsername = remember(bot.id, botsVersion, bot.extendedConfigJson) { bot.getPrimaryUsername() }
    val inlineEnabled = remember(bot.id, botsVersion) { bot.isInlineEnabled }
    val inlineGeoEnabled = remember(bot.id, botsVersion) { bot.isInlineGeoEnabled }
    var placeholder by remember(bot.id, botsVersion, bot.inlinePlaceholder) { mutableStateOf(bot.inlinePlaceholder.orEmpty()) }
    var showFeedbackMenu by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var editingButton by remember { mutableStateOf<BotInlineMenuButton?>(null) }
    var isCreatingButton by remember { mutableStateOf(false) }

    fun saveExt(update: (BotExtendedConfig) -> BotExtendedConfig) {
        BotRegistry.updateCustomBot(bot.id) { target ->
            target.writeExtendedConfig(update(target.readExtendedConfig()))
        }
    }

    val currentFeedbackLabel = remember(botsVersion, ext.inlineFeedbackProbability, bot.inlineFeedbackPercent) {
        bot.effectiveInlineFeedbackLabel()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isNarrow = maxWidth < 380.dp
        val horizontalPad = if (isNarrow) 12.dp else 16.dp

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = horizontalPad,
                    end = horizontalPad,
                    top = if (isNarrow) 10.dp else 14.dp,
                    bottom = 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (isNarrow) 14.dp else 16.dp)
            ) {
                item(key = "inline_hero") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (isNarrow) 6.dp else 10.dp,
                                vertical = if (isNarrow) 6.dp else 10.dp
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AlternateEmail,
                            contentDescription = "Inline Mode",
                            tint = BfSettingLinkBlue,
                            modifier = Modifier.size(if (isNarrow) 50.dp else 54.dp)
                        )
                        Text(
                            text = "Inline Mode",
                            color = BfPalette.TextPrimary,
                            fontSize = if (isNarrow) 23.sp else 25.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        val heroCaption = remember(primaryUsername) {
                            buildAnnotatedString {
                                append("Allows the bot to be invoked in chats by typing @$primaryUsername at the start of a message. ")
                                withLink(
                                    LinkAnnotation.Clickable(
                                        tag = "inline_read_more",
                                        styles = TextLinkStyles(
                                            style = SpanStyle(
                                                color = BfSettingLinkBlue,
                                                fontWeight = FontWeight.Medium
                                            )
                                        ),
                                        linkInteractionListener = {
                                            infoDialog = "Inline Mode" to "Когда Inline Mode включён, любой пользователь может ввести @$primaryUsername и запрос в строке ввода любого чата и сразу отправить результат или игру бота. При выключении Inline Mode вызов бота через @ скрывается во всех чатах, а настройки сохраняются."
                                        }
                                    )
                                ) {
                                    append("Read more >")
                                }
                            }
                        }
                        Text(
                            text = heroCaption,
                            color = BfPalette.TextSecondary,
                            fontSize = if (isNarrow) 13.5.sp else 14.sp,
                            lineHeight = if (isNarrow) 19.sp else 20.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bf_inline_header_read_more")
                        )
                    }
                }

                item(key = "inline_master_switch") {
                    BfCard {
                        BfSettingsSwitchRow(
                            title = "Inline Mode",
                            checked = inlineEnabled,
                            onCheckedChange = { enabled ->
                                BotRegistry.updateCustomBot(bot.id) { it.isInlineEnabled = enabled }
                            },
                            testTag = "bf_inline_mode_switch"
                        )
                    }
                }

                item(key = "inline_enabled_sections") {
                    AnimatedVisibility(
                        visible = inlineEnabled,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(if (isNarrow) 16.dp else 18.dp)
                        ) {
                            // Placeholder
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Placeholder",
                                    color = BfPalette.TextPrimary,
                                    fontSize = if (isNarrow) 18.sp else 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                BfCard {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .padding(start = 16.dp, end = if (placeholder.isNotEmpty()) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier.weight(1f),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (placeholder.isEmpty()) {
                                                Text(
                                                    text = "Enter placeholder...",
                                                    color = BfPalette.TextSecondary.copy(alpha = 0.72f),
                                                    fontSize = 15.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            BasicTextField(
                                                value = placeholder,
                                                onValueChange = { next ->
                                                    val trimmedLen = next.take(64)
                                                    placeholder = trimmedLen
                                                    BotRegistry.updateCustomBot(bot.id) { target ->
                                                        target.inlinePlaceholder = trimmedLen.trim().ifBlank { null }
                                                    }
                                                },
                                                singleLine = true,
                                                textStyle = TextStyle(color = BfPalette.TextPrimary, fontSize = 15.5.sp),
                                                cursorBrush = SolidColor(BfSettingLinkBlue),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("bf_inline_placeholder_input")
                                            )
                                        }
                                        if (placeholder.isNotEmpty()) {
                                            IconButton(
                                                onClick = {
                                                    placeholder = ""
                                                    BotRegistry.updateCustomBot(bot.id) { target ->
                                                        target.inlinePlaceholder = null
                                                    }
                                                },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("bf_inline_placeholder_clear")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = "Очистить placeholder",
                                                    tint = BfPalette.TextSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                BfSettingsCaptionText(
                                    text = "People will see this placeholder whenever they type @$primaryUsername in the message field – in any chat. Tell them what they can get from your bot (e.g., Search GIFs...).",
                                    readMoreLabel = null
                                )
                            }

                            // Inline Location Data
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                BfCard {
                                    BfSettingsSwitchRow(
                                        title = "Inline Location Data",
                                        checked = inlineGeoEnabled,
                                        onCheckedChange = { enabled ->
                                            BotRegistry.updateCustomBot(bot.id) { it.isInlineGeoEnabled = enabled }
                                        },
                                        testTag = "bf_inline_geo_switch"
                                    )
                                }
                                BfSettingsCaptionText(
                                    text = "Your bot will ask the user for permission to access their location and use it when they send inline requests.",
                                    readMoreLabel = null
                                )
                            }

                            // Inline Feedback
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                BfCard {
                                    Box {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .clickable { showFeedbackMenu = true }
                                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                                .testTag("bf_inline_feedback_dropdown"),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Inline Feedback",
                                                color = BfPalette.TextPrimary,
                                                fontSize = 15.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = currentFeedbackLabel,
                                                color = BfPalette.TextSecondary,
                                                fontSize = 15.sp
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showFeedbackMenu,
                                            onDismissRequest = { showFeedbackMenu = false },
                                            modifier = Modifier.background(Color(0xFF232E3C))
                                        ) {
                                            inlineFeedbackOptions.forEach { (label, pctInt) ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(label, color = BfPalette.TextPrimary, fontSize = 15.sp)
                                                            if (currentFeedbackLabel == label) {
                                                                Spacer(Modifier.width(16.dp))
                                                                Icon(
                                                                    imageVector = Icons.Filled.Check,
                                                                    contentDescription = "Выбрано",
                                                                    tint = BfSettingBlueOn,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                            }
                                                        }
                                                    },
                                                    onClick = {
                                                        BotRegistry.updateCustomBot(bot.id) { target ->
                                                            target.inlineFeedbackPercent = pctInt
                                                            val curExt = target.readExtendedConfig()
                                                            target.writeExtendedConfig(curExt.copy(inlineFeedbackProbability = label))
                                                        }
                                                        showFeedbackMenu = false
                                                    },
                                                    modifier = Modifier.testTag("bf_inline_feedback_option_$label")
                                                )
                                            }
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    val feedbackAnnotated = remember {
                                        buildAnnotatedString {
                                            append("With this enabled, you will receive updates on the results chosen by your users. Please note that you may receive more results than actual requests due to caching (see the cache_time parameter in ")
                                            withLink(
                                                LinkAnnotation.Clickable(
                                                    tag = "answer_inline_query",
                                                    styles = TextLinkStyles(
                                                        style = SpanStyle(
                                                            color = BfSettingLinkBlue,
                                                            fontWeight = FontWeight.Medium
                                                        )
                                                    ),
                                                    linkInteractionListener = {
                                                        infoDialog = "answerInlineQuery & cache_time" to
                                                            "Метод answerInlineQuery возвращает список результатов (results) с параметром cache_time (по умолчанию до 300 сек). Пока результаты кэшируются на стороне клиента, пользователи могут выбирать их повторно без нового inline_query — поэтому обновлений chosen_inline_result при высокой вероятности (Inline Feedback) может приходить больше, чем самих запросов."
                                                    }
                                                )
                                            ) {
                                                append("answerInlineQuery")
                                            }
                                            append(").")
                                        }
                                    }
                                    Text(
                                        text = feedbackAnnotated,
                                        color = BfPalette.TextSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        modifier = Modifier.testTag("bf_inline_feedback_answer_link")
                                    )
                                    Text(
                                        text = "To avoid load issues for popular bots, we recommend setting a lower probability.",
                                        color = BfPalette.TextSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                            }

                            // Inline Reply Menu (кнопки под ответами бота)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Inline-меню для ответов бота",
                                    color = BfPalette.TextPrimary,
                                    fontSize = if (isNarrow) 17.sp else 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                BfCard {
                                    BfSettingsSwitchRow(
                                        title = "Включить inline-меню",
                                        subtitle = "Прикреплять кнопки действий под ответами бота",
                                        checked = ext.inlineReplyMenuEnabled,
                                        onCheckedChange = { enabled ->
                                            saveExt { it.copy(inlineReplyMenuEnabled = enabled) }
                                        },
                                        testTag = "bf_inline_reply_menu_switch"
                                    )
                                    if (ext.inlineReplyMenuEnabled) {
                                        BfDivider()
                                        Column(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "Где показывать меню",
                                                color = BfPalette.TextSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                listOf(
                                                    "ALL_REPLIES" to "Все ответы",
                                                    "COMMANDS_ONLY" to "Только команды"
                                                ).forEach { (scopeKey, scopeLabel) ->
                                                    val selected = ext.inlineReplyMenuScope == scopeKey
                                                    FilterChip(
                                                        selected = selected,
                                                        onClick = { saveExt { it.copy(inlineReplyMenuScope = scopeKey) } },
                                                        label = { Text(scopeLabel, fontSize = 12.5.sp) },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = BfSettingBlueOn.copy(alpha = 0.24f),
                                                            selectedLabelColor = BfSettingLinkBlue
                                                        ),
                                                        modifier = Modifier.testTag("bf_inline_menu_scope_${scopeKey.lowercase()}")
                                                    )
                                                }
                                            }
                                        }

                                        BfDivider()
                                        ext.inlineReplyMenuButtons.forEachIndexed { idx, btn ->
                                            if (idx > 0) BfDivider()
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 52.dp)
                                                    .clickable {
                                                        isCreatingButton = false
                                                        editingButton = btn
                                                    }
                                                    .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = btn.text,
                                                        color = BfPalette.TextPrimary,
                                                        fontSize = 14.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "Ряд ${btn.row + 1} • ${actionTypeLabel(btn.actionType)}${if (btn.payload.isNotBlank()) ": ${btn.payload}" else ""}",
                                                        color = BfPalette.TextSecondary,
                                                        fontSize = 12.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        isCreatingButton = false
                                                        editingButton = btn
                                                    },
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .testTag("bf_inline_menu_edit_${btn.id}")
                                                ) {
                                                    Icon(Icons.Filled.Edit, contentDescription = "Редактировать кнопку", tint = BfSettingLinkBlue, modifier = Modifier.size(18.dp))
                                                }
                                                IconButton(
                                                    onClick = {
                                                        saveExt { cur ->
                                                            cur.copy(inlineReplyMenuButtons = cur.inlineReplyMenuButtons.filterNot { it.id == btn.id })
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .testTag("bf_inline_menu_del_${btn.id}")
                                                ) {
                                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Удалить кнопку", tint = BfPalette.Red, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }

                                        BfDivider()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .clickable {
                                                    isCreatingButton = true
                                                    editingButton = BotInlineMenuButton(
                                                        id = UUID.randomUUID().toString(),
                                                        text = "",
                                                        actionType = "CALLBACK",
                                                        payload = "",
                                                        row = ext.inlineReplyMenuButtons.maxOfOrNull { it.row } ?: 0
                                                    )
                                                }
                                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                                .testTag("bf_inline_menu_add_button"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = "Добавить кнопку", tint = BfSettingLinkBlue, modifier = Modifier.size(19.dp))
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = "Добавить кнопку меню",
                                                color = BfSettingLinkBlue,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }

                                        if (ext.inlineReplyMenuButtons.isNotEmpty()) {
                                            BfDivider()
                                            InlineMenuPreviewBlock(buttons = ext.inlineReplyMenuButtons)
                                        }
                                    }
                                }
                                BfSettingsCaptionText(
                                    text = "Кнопки автоматически добавляются под ответами бота. Если включены Inline-style callbacks, нажатия редактируют сообщение на месте.",
                                    readMoreLabel = null
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    infoDialog?.let { (title, body) ->
        BfSettingsInfoDialog(title = title, body = body, onDismiss = { infoDialog = null })
    }

    editingButton?.let { targetBtn ->
        InlineMenuButtonEditorDialog(
            initial = targetBtn,
            isNew = isCreatingButton,
            onDismiss = { editingButton = null },
            onSave = { saved ->
                if (saved.text.isBlank()) {
                    Toast.makeText(context, "Укажите текст кнопки", Toast.LENGTH_SHORT).show()
                    return@InlineMenuButtonEditorDialog
                }
                saveExt { cur ->
                    val updatedList = if (isCreatingButton) {
                        cur.inlineReplyMenuButtons + saved
                    } else {
                        cur.inlineReplyMenuButtons.map { if (it.id == saved.id) saved else it }
                    }
                    cur.copy(inlineReplyMenuButtons = updatedList)
                }
                editingButton = null
            }
        )
    }
}

@Composable
private fun InlineMenuPreviewBlock(buttons: List<BotInlineMenuButton>) {
    val rows = remember(buttons) {
        buttons.filter { it.text.isNotBlank() }
            .groupBy { it.row.coerceIn(0, 4) }
            .toSortedMap()
            .values
            .toList()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Предпросмотр в чате",
            color = BfPalette.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        rows.forEach { rowBtns ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowBtns.forEach { btn ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF253244),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = btn.text,
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineMenuButtonEditorDialog(
    initial: BotInlineMenuButton,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (BotInlineMenuButton) -> Unit
) {
    var text by remember(initial.id) { mutableStateOf(initial.text) }
    var actionType by remember(initial.id) { mutableStateOf(initial.actionType) }
    var payload by remember(initial.id) { mutableStateOf(initial.payload) }
    var rowIdx by remember(initial.id) { mutableIntStateOf(initial.row.coerceIn(0, 3)) }

    val types = listOf(
        "COMMAND" to "Команда",
        "CALLBACK" to "Callback",
        "MINI_APP" to "Mini App",
        "URL" to "URL",
        "SWITCH_INLINE" to "Inline"
    )

    val payloadHint = when (actionType) {
        "COMMAND" -> "/start или /help"
        "URL" -> "https://example.com"
        "MINI_APP" -> "Оставьте пустым для главного Mini App"
        "SWITCH_INLINE" -> "Начальный поисковый запрос"
        else -> "Название или callback_data"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = {
            Text(
                text = if (isNew) "Новая кнопка меню" else "Редактировать кнопку",
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BfOutlinedField(
                    value = text,
                    onValueChange = { text = it },
                    label = "Текст кнопки",
                    placeholder = "Например: 📋 Каталог",
                    modifier = Modifier.testTag("bf_inline_btn_text_input")
                )
                Text("Тип действия", color = BfPalette.TextSecondary, fontSize = 12.5.sp)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    types.forEach { (key, label) ->
                        FilterChip(
                            selected = actionType == key,
                            onClick = { actionType = key },
                            label = { Text(label, fontSize = 11.5.sp) }
                        )
                    }
                }
                BfOutlinedField(
                    value = payload,
                    onValueChange = { payload = it },
                    label = "Параметр / URL",
                    placeholder = payloadHint,
                    modifier = Modifier.testTag("bf_inline_btn_payload_input")
                )
                Text("Ряд в меню", color = BfPalette.TextSecondary, fontSize = 12.5.sp)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    (0..3).forEach { idx ->
                        FilterChip(
                            selected = rowIdx == idx,
                            onClick = { rowIdx = idx },
                            label = { Text("Ряд ${idx + 1}", fontSize = 12.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initial.copy(
                            text = text.trim(),
                            actionType = actionType,
                            payload = payload.trim(),
                            row = rowIdx
                        )
                    )
                },
                modifier = Modifier.testTag("bf_inline_btn_save")
            ) {
                Text("Сохранить", color = BfSettingLinkBlue)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = BfPalette.TextSecondary)
            }
        }
    )
}

private fun actionTypeLabel(actionType: String): String = when (actionType.uppercase()) {
    "COMMAND" -> "Команда"
    "URL" -> "Ссылка"
    "MINI_APP" -> "Mini App"
    "SWITCH_INLINE" -> "Inline-запрос"
    else -> "Callback"
}
