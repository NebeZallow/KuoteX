package com.example.ui.bot

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.botapi.BotCommandConfig
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import org.json.JSONArray
import org.json.JSONObject

private val BfSwitchCoralOff = Color(0xFFD96459)
private val BfSwitchBlueOn = Color(0xFF3E8EEB)
private val BfSwitchNeutralOff = Color(0xFF2B3646)
private val BfLinkBlue = Color(0xFF4A9EF8)

@Composable
fun BfCommandsScreen(
    bot: CustomBot,
    selectedLanguageCode: String,
    onSelectLanguage: (String) -> Unit,
    onOpenChooseLanguage: () -> Unit,
    onEditCommand: (String?) -> Unit
) {
    val context = LocalContext.current
    val ext = remember(bot.id, bot.extendedConfigJson) { bot.readExtendedConfig() }
    val persistedCommands = remember(
        bot.id,
        bot.commands,
        bot.customCommands,
        bot.extendedConfigJson,
        selectedLanguageCode
    ) {
        bot.getCommandsForLanguage(selectedLanguageCode)
    }

    val localCommands = remember { mutableStateListOf<BotCommandConfig>() }
    LaunchedEffect(persistedCommands) {
        localCommands.clear()
        localCommands.addAll(persistedCommands)
    }

    var isEditMode by remember { mutableStateOf(false) }
    var showLangMenu by remember { mutableStateOf(false) }
    var showGuideDialog by remember { mutableStateOf(false) }
    var showApiManualSheet by remember { mutableStateOf(false) }

    val availableLanguages = remember(ext.commandLanguages, ext.commandConfigs) {
        val map = linkedMapOf<String, String>()
        ext.commandLanguages.forEach { (code, name) ->
            val norm = code.trim().lowercase()
            if (norm.isNotEmpty()) map[norm] = name
        }
        ext.commandConfigs.forEach { cfg ->
            val norm = cfg.languageCode.trim().lowercase()
            if (norm.isNotEmpty() && !map.containsKey(norm)) {
                map[norm] = norm.uppercase()
            }
        }
        map.entries.map { it.key to it.value }
    }

    val activeLanguageLabel = remember(selectedLanguageCode, availableLanguages) {
        if (selectedLanguageCode.isBlank()) {
            "Default"
        } else {
            availableLanguages.firstOrNull {
                it.first.equals(selectedLanguageCode, ignoreCase = true)
            }?.second ?: selectedLanguageCode.uppercase()
        }
    }

    LaunchedEffect(localCommands.size) {
        if (localCommands.isEmpty() && isEditMode) {
            isEditMode = false
        }
    }

    val showListToolbar = localCommands.isNotEmpty() || selectedLanguageCode.isNotBlank() || availableLanguages.isNotEmpty()

    // Drag state for Edit mode
    var draggedIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    var rowHeightPx by remember { mutableFloatStateOf(with(density) { 52.dp.toPx() }) }

    fun persistList(next: List<BotCommandConfig>) {
        BotRegistry.updateCustomBot(bot.id) { target ->
            target.replaceCommandsForLanguage(selectedLanguageCode, next)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Header matching Telegram BotFather Mini App
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BfCommandsHeroIcon()
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Commands",
                    color = BfPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 23.sp
                )
                Spacer(Modifier.height(8.dp))
                val introAnnotated = remember {
                    buildAnnotatedString {
                        append("A command is a simple /keyword that tells the bot what to do. ")
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = "read_more",
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = BfLinkBlue,
                                        fontWeight = FontWeight.Medium
                                    )
                                ),
                                linkInteractionListener = { showGuideDialog = true }
                            )
                        ) {
                            append("Read more >")
                        }
                    }
                }
                Text(
                    text = introAnnotated,
                    color = BfPalette.TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .testTag("bf_commands_read_more")
                )
            }
        }

        // "List" + Language Pill + "Edit"/"Done"
        if (showListToolbar) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "List",
                        color = BfPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Spacer(Modifier.weight(1f))

                    Box {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = BfPalette.HeaderPill,
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { showLangMenu = true }
                                .testTag("bf_commands_lang_selector")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Language,
                                    contentDescription = null,
                                    tint = BfPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = activeLanguageLabel,
                                    color = BfPalette.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(3.dp))
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = BfPalette.TextSecondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showLangMenu,
                            onDismissRequest = { showLangMenu = false },
                            modifier = Modifier.background(Color(0xFF232E3C))
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Add Language",
                                        color = BfLinkBlue,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 15.sp
                                    )
                                },
                                onClick = {
                                    showLangMenu = false
                                    onOpenChooseLanguage()
                                }
                            )
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            text = "Default",
                                            color = BfPalette.TextPrimary,
                                            fontSize = 15.sp
                                        )
                                        if (selectedLanguageCode.isBlank()) {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = BfLinkBlue,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    onSelectLanguage("")
                                    isEditMode = false
                                    showLangMenu = false
                                }
                            )
                            availableLanguages.forEach { (code, name) ->
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = name,
                                                color = BfPalette.TextPrimary,
                                                fontSize = 15.sp,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (selectedLanguageCode.equals(code, ignoreCase = true)) {
                                                Icon(
                                                    Icons.Filled.Check,
                                                    contentDescription = null,
                                                    tint = BfLinkBlue,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    BotRegistry.updateCustomBot(bot.id) { target ->
                                                        target.replaceCommandsForLanguage(code, emptyList())
                                                        val cfg = target.readExtendedConfig()
                                                        val nextLangs = cfg.commandLanguages.toMutableMap().apply {
                                                            remove(code.lowercase())
                                                            remove(code)
                                                        }
                                                        target.writeExtendedConfig(cfg.copy(commandLanguages = nextLangs))
                                                    }
                                                    if (selectedLanguageCode.equals(code, ignoreCase = true)) {
                                                        onSelectLanguage("")
                                                    }
                                                    showLangMenu = false
                                                    Toast.makeText(context, "Язык команд «$name» удалён", Toast.LENGTH_SHORT).show()
                                                },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    Icons.Filled.DeleteOutline,
                                                    contentDescription = "Удалить язык",
                                                    tint = BfPalette.TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        onSelectLanguage(code)
                                        isEditMode = false
                                        showLangMenu = false
                                    }
                                )
                            }
                        }
                    }

                    if (localCommands.isNotEmpty()) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (isEditMode) "Done" else "Edit",
                            color = BfLinkBlue,
                            fontSize = 15.sp,
                            fontWeight = if (isEditMode) FontWeight.SemiBold else FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (isEditMode) {
                                        persistList(localCommands.toList())
                                    }
                                    isEditMode = !isEditMode
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                                .testTag("bf_commands_edit_toggle")
                        )
                    }
                }
            }
        }

        // Commands Card
        item {
            BfCard {
                if (!isEditMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable { onEditCommand(null) }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("bf_add_command_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Add a Command",
                            color = BfLinkBlue,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal
                        )
                    }
                }

                localCommands.forEachIndexed { index, cmd ->
                    if (!isEditMode || index > 0) {
                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.06f),
                            thickness = 0.75.dp,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                    val cleanName = cmd.command.removePrefix("/")
                    val isDragging = isEditMode && draggedIndex == index

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 10f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                            }
                            .background(if (isDragging) Color(0xFF263242) else Color.Transparent)
                            .onSizeChanged { size ->
                                if (size.height > 0) {
                                    rowHeightPx = size.height.toFloat()
                                }
                            }
                            .heightIn(min = 52.dp)
                            .then(
                                if (!isEditMode) {
                                    Modifier.clickable { onEditCommand(cleanName) }
                                } else {
                                    Modifier
                                }
                            )
                            .padding(
                                start = if (isEditMode) 6.dp else 16.dp,
                                end = if (isEditMode) 6.dp else 14.dp,
                                top = 12.dp,
                                bottom = 12.dp
                            )
                            .testTag("bf_command_row_$cleanName"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isEditMode) {
                            Box(
                                modifier = Modifier
                                    .size(width = 44.dp, height = 38.dp)
                                    .pointerInput(localCommands.size, index) {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                draggedIndex = index
                                                dragOffsetY = 0f
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                if (draggedIndex < 0) return@detectVerticalDragGestures
                                                dragOffsetY += dragAmount
                                                val threshold = (rowHeightPx * 0.6f).coerceAtLeast(36f)
                                                if (dragOffsetY > threshold && draggedIndex < localCommands.lastIndex) {
                                                    val moved = localCommands.removeAt(draggedIndex)
                                                    localCommands.add(draggedIndex + 1, moved)
                                                    draggedIndex += 1
                                                    dragOffsetY -= rowHeightPx
                                                } else if (dragOffsetY < -threshold && draggedIndex > 0) {
                                                    val moved = localCommands.removeAt(draggedIndex)
                                                    localCommands.add(draggedIndex - 1, moved)
                                                    draggedIndex -= 1
                                                    dragOffsetY += rowHeightPx
                                                }
                                            },
                                            onDragEnd = {
                                                draggedIndex = -1
                                                dragOffsetY = 0f
                                                persistList(localCommands.toList())
                                            },
                                            onDragCancel = {
                                                draggedIndex = -1
                                                dragOffsetY = 0f
                                            }
                                        )
                                    }
                                    .testTag("bf_command_drag_$cleanName"),
                                contentAlignment = Alignment.Center
                            ) {
                                BfEqualsDragHandle()
                            }
                            Spacer(Modifier.width(4.dp))
                        }

                        Text(
                            text = "/$cleanName",
                            color = BfPalette.TextPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = cmd.description,
                            color = BfPalette.TextSecondary,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        if (isEditMode) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        localCommands.removeAll {
                                            it.command.removePrefix("/").equals(cleanName, ignoreCase = true)
                                        }
                                        persistList(localCommands.toList())
                                        Toast.makeText(context, "Команда /$cleanName удалена", Toast.LENGTH_SHORT).show()
                                    }
                                    .testTag("bf_command_delete_$cleanName"),
                                contentAlignment = Alignment.Center
                            ) {
                                BfRedMinusCircleButton()
                            }
                        } else {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = BfPalette.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bottom API & Manual Config Link
        item {
            val apiAnnotated = remember {
                buildAnnotatedString {
                    append("Explore more functionality with the API. ")
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "api_read_more",
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = BfLinkBlue,
                                    fontWeight = FontWeight.Medium
                                )
                            ),
                            linkInteractionListener = { showApiManualSheet = true }
                        )
                    ) {
                        append("Read More >")
                    }
                }
            }
            Text(
                text = apiAnnotated,
                color = BfPalette.TextSecondary,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("bf_commands_api_read_more")
            )
        }
    }

    if (showGuideDialog) {
        BfCommandsGuideDialog(onDismiss = { showGuideDialog = false })
    }

    if (showApiManualSheet) {
        BfCommandsApiManualSheet(
            bot = bot,
            languageCode = selectedLanguageCode,
            languageLabel = activeLanguageLabel,
            currentCommands = localCommands.toList(),
            onApplyCommands = { updated ->
                localCommands.clear()
                localCommands.addAll(updated)
                persistList(updated)
                showApiManualSheet = false
                Toast.makeText(context, "Список команд обновлён (${updated.size})", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showApiManualSheet = false }
        )
    }
}

@Composable
fun BfEditCommandScreen(
    bot: CustomBot,
    existingCommandName: String?,
    languageCode: String = "",
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val existing = remember(bot.id, existingCommandName, languageCode, bot.extendedConfigJson) {
        if (existingCommandName == null) null
        else bot.getCommandsForLanguage(languageCode).firstOrNull {
            it.command.removePrefix("/").equals(existingCommandName, ignoreCase = true)
        }
    }

    var cmdName by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.command?.removePrefix("/") ?: "")
    }
    var cmdDesc by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.description ?: "")
    }
    var scopeDirect by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.scopeDirect ?: true)
    }
    var scopeGroups by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.scopeGroups ?: true)
    }
    var scopeAdmins by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.scopeGroupAdmins ?: true)
    }
    var ephemeral by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.ephemeral ?: false)
    }

    var expandManualConfig by remember(existing) {
        mutableStateOf(
            existing != null && (
                existing.customReply.isNotBlank() ||
                    existing.actionButtonText.isNotBlank() ||
                    existing.manualScopeType.isNotBlank()
                )
        )
    }
    var customReply by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.customReply ?: "")
    }
    var actionBtnText by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.actionButtonText ?: "")
    }
    var actionBtnUrl by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.actionButtonUrl ?: "")
    }
    var manualScopeType by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.manualScopeType ?: "")
    }
    var manualChatId by remember(existingCommandName, languageCode) {
        mutableStateOf(existing?.manualChatId ?: "")
    }
    var showScopeApiDialog by remember { mutableStateOf(false) }

    val cleanCmd = cmdName.trim().removePrefix("/").lowercase().replace(" ", "_")
    val cmdRegexValid = Regex("^[a-z0-9_]{1,32}$").matches(cleanCmd)
    val descTrimmed = cmdDesc.trim()
    val descValid = descTrimmed.length in 3..256
    val isValid = cmdRegexValid && descValid

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section Title + Command / Description grouped card
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (existingCommandName == null) "New command" else "Edit command",
                        color = BfPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    BfCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "/",
                                color = if (cmdName.isEmpty()) BfPalette.TextPrimary else BfPalette.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (cmdName.isEmpty()) {
                                    Text(
                                        text = "command",
                                        color = BfPalette.TextSecondary.copy(alpha = 0.72f),
                                        fontSize = 16.sp
                                    )
                                }
                                BasicTextField(
                                    value = cmdName,
                                    onValueChange = { raw ->
                                        val sanitized = raw.removePrefix("/").lowercase().filter {
                                            it in 'a'..'z' || it in '0'..'9' || it == '_'
                                        }.take(32)
                                        cmdName = sanitized
                                    },
                                    textStyle = TextStyle(
                                        color = BfPalette.TextPrimary,
                                        fontSize = 16.sp
                                    ),
                                    cursorBrush = SolidColor(BfPalette.BlueLight),
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("bf_command_name_input")
                                )
                            }
                        }

                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.06f),
                            thickness = 0.75.dp
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (cmdDesc.isEmpty()) {
                                Text(
                                    text = "Description",
                                    color = BfPalette.TextSecondary.copy(alpha = 0.72f),
                                    fontSize = 16.sp
                                )
                            }
                            BasicTextField(
                                value = cmdDesc,
                                onValueChange = { if (it.length <= 256) cmdDesc = it },
                                textStyle = TextStyle(
                                    color = BfPalette.TextPrimary,
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp
                                ),
                                cursorBrush = SolidColor(BfPalette.BlueLight),
                                singleLine = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bf_command_desc_input")
                            )
                        }
                    }

                    if (cmdName.isNotEmpty() && !cmdRegexValid) {
                        Text(
                            text = "Use 1–32 lowercase English letters, digits or underscores.",
                            color = BfPalette.Red,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    } else if (cmdDesc.isNotEmpty() && !descValid) {
                        Text(
                            text = "Description must be between 3 and 256 characters.",
                            color = BfPalette.Red,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }

            // Scope Section
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Scope",
                        color = BfPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    BfCard {
                        BfCommandToggleRow(
                            title = "Direct Messages",
                            checked = scopeDirect,
                            offTrackColor = BfSwitchNeutralOff,
                            onCheckedChange = { scopeDirect = it },
                            testTag = "bf_scope_direct_switch"
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.75.dp)
                        BfCommandToggleRow(
                            title = "Group Chats",
                            checked = scopeGroups,
                            offTrackColor = BfSwitchNeutralOff,
                            onCheckedChange = { scopeGroups = it },
                            testTag = "bf_scope_groups_switch"
                        )
                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.75.dp)
                        BfCommandToggleRow(
                            title = "Group Administrators",
                            checked = scopeAdmins,
                            offTrackColor = BfSwitchNeutralOff,
                            onCheckedChange = { scopeAdmins = it },
                            testTag = "bf_scope_admins_switch"
                        )
                    }

                    val scopeAnnotated = remember {
                        buildAnnotatedString {
                            append("Choose who sees this command. You can set up more sophisticated logic through API. ")
                            withLink(
                                LinkAnnotation.Clickable(
                                    tag = "scope_read_more",
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = BfLinkBlue,
                                            fontWeight = FontWeight.Medium
                                        )
                                    ),
                                    linkInteractionListener = { showScopeApiDialog = true }
                                )
                            ) {
                                append("Read More >")
                            }
                        }
                    }
                    Text(
                        text = scopeAnnotated,
                        color = BfPalette.TextSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .testTag("bf_scope_read_more")
                    )
                }
            }

            // Ephemeral Command Card with coral-red OFF / blue ON switch matching screenshots
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BfCard {
                        BfCommandToggleRow(
                            title = "Ephemeral Command",
                            checked = ephemeral,
                            offTrackColor = BfSwitchCoralOff,
                            onCheckedChange = { ephemeral = it },
                            testTag = "bf_ephemeral_command_switch"
                        )
                    }

                    Text(
                        text = "When users invoke this command in a group, the command message is hidden from other participants — only the sender and your bot see it.",
                        color = BfPalette.TextSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }

            // Manual Behavior & Custom Reply Configuration
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable { expandManualConfig = !expandManualConfig }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("bf_command_manual_expand"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Custom Response & Manual Setup",
                                    color = BfPalette.TextPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (customReply.isNotBlank() || actionBtnText.isNotBlank()) {
                                        "Настроен ручной ответ и кнопка"
                                    } else {
                                        "Задать ответ бота, кнопку или точный Bot API scope"
                                    },
                                    color = BfPalette.TextSecondary,
                                    fontSize = 12.5.sp
                                )
                            }
                            Icon(
                                imageVector = if (expandManualConfig) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                contentDescription = if (expandManualConfig) "Свернуть" else "Развернуть",
                                tint = BfPalette.TextSecondary
                            )
                        }

                        if (expandManualConfig) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.75.dp)
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                BfOutlinedField(
                                    value = customReply,
                                    onValueChange = { customReply = it },
                                    label = "Custom Bot Reply (optional)",
                                    placeholder = "Привет! Правила чата {chat}. Аргументы: {args}",
                                    singleLine = false,
                                    minLines = 3,
                                    modifier = Modifier.testTag("bf_command_custom_reply_input")
                                )
                                Text(
                                    text = "Переменные: {bot}, {username}, {chat}, {args}",
                                    color = BfPalette.TextSecondary,
                                    fontSize = 12.sp
                                )

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BfOutlinedField(
                                        value = actionBtnText,
                                        onValueChange = { actionBtnText = it },
                                        label = "Button Label",
                                        placeholder = "Открыть меню",
                                        modifier = Modifier.weight(1f)
                                    )
                                    BfOutlinedField(
                                        value = actionBtnUrl,
                                        onValueChange = { actionBtnUrl = it },
                                        label = "URL / Callback",
                                        placeholder = "https://... или internal://...",
                                        modifier = Modifier.weight(1.2f)
                                    )
                                }

                                val scopeOptions = listOf(
                                    "" to "Auto (from switches)",
                                    "default" to "default",
                                    "all_private_chats" to "all_private_chats",
                                    "all_group_chats" to "all_group_chats",
                                    "all_chat_administrators" to "all_chat_administrators",
                                    "chat" to "chat (chat_id)"
                                )
                                var scopeMenuOpen by remember { mutableStateOf(false) }
                                Box {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = BfPalette.InputBg,
                                        border = BorderStroke(1.dp, BfPalette.Border),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clickable { scopeMenuOpen = true }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("API Scope Override", color = BfPalette.TextSecondary, fontSize = 11.sp)
                                                Text(
                                                    text = scopeOptions.firstOrNull { it.first == manualScopeType }?.second ?: "Auto (from switches)",
                                                    color = BfPalette.TextPrimary,
                                                    fontSize = 14.sp
                                                )
                                            }
                                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = BfPalette.TextSecondary)
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = scopeMenuOpen,
                                        onDismissRequest = { scopeMenuOpen = false },
                                        modifier = Modifier.background(Color(0xFF232E3C))
                                    ) {
                                        scopeOptions.forEach { (key, label) ->
                                            DropdownMenuItem(
                                                text = { Text(label, color = BfPalette.TextPrimary) },
                                                onClick = {
                                                    manualScopeType = key
                                                    scopeMenuOpen = false
                                                }
                                            )
                                        }
                                    }
                                }

                                if (manualScopeType == "chat" || manualScopeType == "chat_administrators") {
                                    BfOutlinedField(
                                        value = manualChatId,
                                        onValueChange = { manualChatId = it },
                                        label = "Target chat_id",
                                        placeholder = "@channel_or_chat_id"
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (existingCommandName != null) {
                item {
                    OutlinedButton(
                        onClick = {
                            BotRegistry.updateCustomBot(bot.id) { target ->
                                val current = target.getCommandsForLanguage(languageCode)
                                val nextList = current.filterNot {
                                    it.command.removePrefix("/").equals(existingCommandName, ignoreCase = true)
                                }
                                target.replaceCommandsForLanguage(languageCode, nextList)
                            }
                            Toast.makeText(context, "Команда /$existingCommandName удалена", Toast.LENGTH_SHORT).show()
                            onDone()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("bf_delete_command_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BfPalette.Red.copy(alpha = 0.5f))
                    ) {
                        Text("Delete Command", color = BfPalette.Red, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        // Sticky Bottom "Add" / "Save" button
        Surface(
            color = BfPalette.Bg,
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.06f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Button(
                    onClick = {
                        val formatted = "/$cleanCmd"
                        val newConfig = BotCommandConfig(
                            command = formatted,
                            description = descTrimmed,
                            scopeDirect = scopeDirect,
                            scopeGroups = scopeGroups,
                            scopeGroupAdmins = scopeAdmins,
                            ephemeral = ephemeral,
                            languageCode = languageCode.trim().lowercase(),
                            customReply = customReply.trim(),
                            actionButtonText = actionBtnText.trim(),
                            actionButtonUrl = actionBtnUrl.trim(),
                            manualScopeType = manualScopeType.trim(),
                            manualChatId = manualChatId.trim()
                        )
                        BotRegistry.updateCustomBot(bot.id) { target ->
                            val current = target.getCommandsForLanguage(languageCode)
                            val replacedIndex = current.indexOfFirst { cfg ->
                                val key = cfg.command.removePrefix("/")
                                key.equals(cleanCmd, ignoreCase = true) ||
                                    (existingCommandName != null && key.equals(existingCommandName, ignoreCase = true))
                            }
                            val nextList = current.toMutableList()
                            if (replacedIndex >= 0) {
                                nextList.removeAll { cfg ->
                                    val key = cfg.command.removePrefix("/")
                                    (key.equals(cleanCmd, ignoreCase = true) ||
                                        (existingCommandName != null && key.equals(existingCommandName, ignoreCase = true)))
                                }
                                nextList.add(replacedIndex.coerceAtMost(nextList.size), newConfig)
                            } else {
                                nextList.add(newConfig)
                            }
                            target.replaceCommandsForLanguage(languageCode, nextList)
                        }
                        Toast.makeText(
                            context,
                            if (existingCommandName == null) "Команда $formatted добавлена" else "Команда $formatted сохранена",
                            Toast.LENGTH_SHORT
                        ).show()
                        onDone()
                    },
                    enabled = isValid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("bf_command_submit_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BfPalette.Blue,
                        disabledContainerColor = BfPalette.Blue.copy(alpha = 0.45f),
                        contentColor = Color.White,
                        disabledContentColor = Color.White.copy(alpha = 0.65f)
                    )
                ) {
                    Text(
                        text = if (existingCommandName == null) "Add" else "Save",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                }
            }
        }
    }

    if (showScopeApiDialog) {
        BfScopeApiInfoDialog(
            command = if (cleanCmd.isNotBlank()) "/$cleanCmd" else "/start",
            scopeDirect = scopeDirect,
            scopeGroups = scopeGroups,
            scopeAdmins = scopeAdmins,
            manualScopeType = manualScopeType,
            onDismiss = { showScopeApiDialog = false }
        )
    }
}

@Composable
private fun BfCommandsHeroIcon() {
    Canvas(modifier = Modifier.size(56.dp)) {
        val strokePx = 3.dp.toPx()
        val inset = strokePx / 2f
        val corner = 15.dp.toPx()
        drawRoundRect(
            color = BfLinkBlue,
            topLeft = Offset(inset, inset),
            size = Size(size.width - strokePx, size.height - strokePx),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = strokePx)
        )
        drawLine(
            color = BfLinkBlue,
            start = Offset(size.width * 0.57f, size.height * 0.30f),
            end = Offset(size.width * 0.43f, size.height * 0.70f),
            strokeWidth = 3.2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun BfEqualsDragHandle() {
    Canvas(modifier = Modifier.size(width = 20.dp, height = 14.dp)) {
        val stroke = 2.dp.toPx()
        val y1 = size.height * 0.28f
        val y2 = size.height * 0.72f
        drawLine(
            color = BfPalette.TextSecondary,
            start = Offset(0f, y1),
            end = Offset(size.width, y1),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = BfPalette.TextSecondary,
            start = Offset(0f, y2),
            end = Offset(size.width, y2),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun BfRedMinusCircleButton() {
    Canvas(modifier = Modifier.size(22.dp)) {
        val stroke = 1.8.dp.toPx()
        val red = Color(0xFFE05A5A)
        drawCircle(
            color = red,
            radius = (size.minDimension - stroke) / 2f,
            style = Stroke(width = stroke)
        )
        drawLine(
            color = red,
            start = Offset(size.width * 0.28f, size.height / 2f),
            end = Offset(size.width * 0.72f, size.height / 2f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun BfCommandToggleRow(
    title: String,
    checked: Boolean,
    offTrackColor: Color,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = BfPalette.TextPrimary,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        BfCommandSwitch(
            checked = checked,
            offTrackColor = offTrackColor,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun BfCommandSwitch(
    checked: Boolean,
    offTrackColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) BfSwitchBlueOn else offTrackColor,
        animationSpec = tween(180),
        label = "bf_switch_track"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 3.dp,
        animationSpec = tween(180),
        label = "bf_switch_thumb"
    )

    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(BfPalette.Bg)
        )
    }
}

@Composable
private fun BfCommandsGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = {
            Text(
                text = "Bot Commands Guide",
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "• Имя команды: 1–32 символа (строчные латинские буквы a-z, цифры 0-9 и _).\n" +
                    "• Описание: от 3 до 256 символов.\n" +
                    "• Максимум 100 команд на язык/scope.\n" +
                    "• Вы можете задать отдельные списки команд для разных языков и настроить видимость (DM, группы, админы) или скрытый (Ephemeral) вызов.",
                color = BfPalette.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Понятно", color = BfLinkBlue, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun BfScopeApiInfoDialog(
    command: String,
    scopeDirect: Boolean,
    scopeGroups: Boolean,
    scopeAdmins: Boolean,
    manualScopeType: String,
    onDismiss: () -> Unit
) {
    val activeScope = manualScopeType.ifBlank {
        when {
            scopeDirect && scopeGroups && scopeAdmins -> "default"
            scopeDirect && !scopeGroups && !scopeAdmins -> "all_private_chats"
            !scopeDirect && scopeGroups && !scopeAdmins -> "all_group_chats"
            !scopeDirect && !scopeGroups && scopeAdmins -> "all_chat_administrators"
            else -> "custom_combined"
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = {
            Text(
                text = "Command Scope & API",
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Bot API метод setMyCommands позволяет задавать разные списки команд для личных чатов, групп, администраторов и конкретных chat_id.",
                    color = BfPalette.TextSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BfPalette.InputBg
                ) {
                    Text(
                        text = "{\n  \"command\": \"${command.removePrefix("/")}\",\n  \"scope\": { \"type\": \"$activeScope\" }\n}",
                        color = BfPalette.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", color = BfLinkBlue, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BfCommandsApiManualSheet(
    bot: CustomBot,
    languageCode: String,
    languageLabel: String,
    currentCommands: List<BotCommandConfig>,
    onApplyCommands: (List<BotCommandConfig>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selectedTab by remember { mutableIntStateOf(0) }

    var bulkText by remember(currentCommands) {
        mutableStateOf(
            currentCommands.joinToString("\n") {
                "${it.command.removePrefix("/")} - ${it.description}"
            }
        )
    }

    val generatedJson = remember(currentCommands, languageCode) {
        val arr = JSONArray()
        currentCommands.forEach { cmd ->
            arr.put(
                JSONObject().apply {
                    put("command", cmd.command.removePrefix("/"))
                    put("description", cmd.description)
                }
            )
        }
        JSONObject().apply {
            put("commands", arr)
            if (languageCode.isNotBlank()) put("language_code", languageCode)
            put("scope", JSONObject().apply { put("type", "default") })
        }.toString(2)
    }
    var jsonInput by remember(generatedJson) { mutableStateOf(generatedJson) }

    val parsedBulk = remember(bulkText) {
        BotFatherProtocol.parseCommandsText(bulkText)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BfPalette.Card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Commands API & Manual Setup",
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            Text(
                text = "Бот @${bot.getPrimaryUsername()} • Язык: $languageLabel",
                color = BfPalette.TextSecondary,
                fontSize = 13.sp
            )

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = BfPalette.InputBg,
                contentColor = BfLinkBlue,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        color = BfLinkBlue
                    )
                },
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Bulk (/setcommands)", fontSize = 13.sp) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Bot API JSON", fontSize = 13.sp) }
                )
            }

            if (selectedTab == 0) {
                BfOutlinedField(
                    value = bulkText,
                    onValueChange = { bulkText = it },
                    label = "command - description (по одной на строке)",
                    placeholder = "start - Start bot\nhelp - Show help",
                    singleLine = false,
                    minLines = 6,
                    modifier = Modifier.testTag("bf_commands_bulk_input")
                )
                Text(
                    text = "Распознано корректных команд: ${parsedBulk.size}. Пустое поле очистит список для языка «$languageLabel».",
                    color = BfPalette.TextSecondary,
                    fontSize = 12.5.sp
                )
                Button(
                    onClick = {
                        if (bulkText.isBlank()) {
                            onApplyCommands(emptyList())
                        } else if (parsedBulk.isEmpty()) {
                            Toast.makeText(
                                context,
                                "Формат: command - description (описание 3..256 симв.)",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            val prevByKey = currentCommands.associateBy {
                                it.command.removePrefix("/").lowercase()
                            }
                            val merged = parsedBulk.map { item ->
                                val key = item.command.removePrefix("/").lowercase()
                                val prev = prevByKey[key]
                                prev?.copy(command = "/$key", description = item.description)
                                    ?: BotCommandConfig(
                                        command = "/$key",
                                        description = item.description,
                                        languageCode = languageCode.trim().lowercase()
                                    )
                            }
                            onApplyCommands(merged)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("bf_commands_bulk_apply"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                ) {
                    Text("Apply Manual List", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            } else {
                BfOutlinedField(
                    value = jsonInput,
                    onValueChange = { jsonInput = it },
                    label = "setMyCommands JSON payload",
                    singleLine = false,
                    minLines = 8,
                    modifier = Modifier.testTag("bf_commands_json_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(jsonInput))
                            Toast.makeText(context, "JSON скопирован", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BfPalette.Border)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = BfLinkBlue, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy JSON", color = BfLinkBlue)
                    }
                    Button(
                        onClick = {
                            val imported = parseSetMyCommandsJson(jsonInput, currentCommands, languageCode)
                            if (imported == null) {
                                Toast.makeText(context, "Некорректный JSON setMyCommands", Toast.LENGTH_SHORT).show()
                            } else {
                                onApplyCommands(imported)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bf_commands_json_apply"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                    ) {
                        Text("Import JSON", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

private fun parseSetMyCommandsJson(
    rawJson: String,
    previous: List<BotCommandConfig>,
    languageCode: String
): List<BotCommandConfig>? {
    return runCatching {
        val trimmed = rawJson.trim()
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            JSONObject(trimmed).getJSONArray("commands")
        }
        val prevMap = previous.associateBy { it.command.removePrefix("/").lowercase() }
        val cmdRegex = Regex("^[a-z0-9_]{1,32}$")
        val result = mutableListOf<BotCommandConfig>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val name = obj.optString("command").trim().removePrefix("/").lowercase()
            val desc = obj.optString("description").trim()
            if (cmdRegex.matches(name) && desc.length in 3..256) {
                val prev = prevMap[name]
                result.add(
                    prev?.copy(command = "/$name", description = desc) ?: BotCommandConfig(
                        command = "/$name",
                        description = desc,
                        languageCode = languageCode.trim().lowercase()
                    )
                )
            }
        }
        result.distinctBy { it.command.lowercase() }
    }.getOrNull()
}
