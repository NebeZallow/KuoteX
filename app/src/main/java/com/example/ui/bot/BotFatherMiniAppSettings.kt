package com.example.ui.bot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.Contact
import com.example.ui.botapi.BotAdminRightsCatalog
import com.example.ui.botapi.BotExtendedConfig
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import kotlinx.coroutines.delay

@Composable
fun BfBotSettingsScreen(
    bot: CustomBot,
    contacts: List<Contact>,
    ownerUsername: String? = null,
    onOpenInlineSettings: () -> Unit
) {
    val botsVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val ext = remember(bot.id, botsVersion, bot.extendedConfigJson) { bot.readExtendedConfig() }
    val primaryUsername = remember(bot.id, botsVersion, bot.extendedConfigJson) { bot.getPrimaryUsername() }
    val groupRights = remember(bot.id, botsVersion, bot.extendedConfigJson) { bot.normalizedGroupAdminRights() }
    val channelRights = remember(bot.id, botsVersion, bot.extendedConfigJson) { bot.normalizedChannelAdminRights() }
    val inlineEnabled = remember(bot.id, botsVersion) { bot.isInlineEnabled }
    val allowGroupsEnabled = remember(bot.id, botsVersion) { bot.allowGroups }
    val groupPrivacyEnabled = remember(bot.id, botsVersion) { bot.privacyModeEnabled }

    var expandGroupRights by remember { mutableStateOf(false) }
    var expandChannelRights by remember { mutableStateOf(false) }
    var showInlineCallbacksMenu by remember { mutableStateOf(false) }
    var showAllowedUsersSheet by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var errorBannerText by remember { mutableStateOf<String?>(null) }
    var privacyUrl by remember(bot.id, botsVersion, bot.privacyPolicyUrl) { mutableStateOf(bot.privacyPolicyUrl.orEmpty()) }

    LaunchedEffect(errorBannerText) {
        if (errorBannerText != null) {
            delay(3600)
            errorBannerText = null
        }
    }

    fun saveExt(update: (BotExtendedConfig) -> BotExtendedConfig) {
        BotRegistry.updateCustomBot(bot.id) { target ->
            target.writeExtendedConfig(update(target.readExtendedConfig()))
        }
    }

    val callbackLabel = when (ext.inlineStyleCallbacks) {
        "INACCESSIBLE" -> "If message inaccessible"
        "ALWAYS" -> "Always"
        else -> "Off"
    }

    val allowedUsersSummary = remember(ext.allowedUserIds) {
        if (ext.allowedUserIds.isEmpty()) "You" else "You, +${ext.allowedUserIds.size}"
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Mode Settings Section
            item {
                Text(
                    text = "Mode Settings",
                    color = BfPalette.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // Inline Mode + Inline Reply Menu
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable(onClick = onOpenInlineSettings)
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("bf_settings_inline_mode_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Inline Mode",
                                color = BfPalette.TextPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (inlineEnabled) "On" else "Off",
                                color = BfPalette.TextSecondary,
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Настройки Inline Mode",
                                tint = BfPalette.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        BfDivider()
                        BfSettingsSwitchRow(
                            title = "Inline-меню ответов",
                            subtitle = if (ext.inlineReplyMenuEnabled) {
                                "Кнопок: ${ext.inlineReplyMenuButtons.size} • Нажмите на Inline Mode для настройки"
                            } else {
                                "Добавлять inline-кнопки под ответами бота"
                            },
                            checked = ext.inlineReplyMenuEnabled,
                            onCheckedChange = { enabled ->
                                saveExt { it.copy(inlineReplyMenuEnabled = enabled) }
                            },
                            testTag = "bf_settings_inline_reply_menu_switch"
                        )
                    }
                    BfSettingsCaptionText(
                        text = "Allows the bot to be invoked in chats by typing @$primaryUsername at the start of a message.",
                        onReadMoreClick = {
                            infoDialog = "Inline Mode & Menu" to "Inline Mode позволяет вызывать бота в любом чате через @$primaryUsername. Включённое «Inline-меню ответов» автоматически прикрепляет настроенные inline-кнопки под ответами бота."
                        },
                        testTag = "bf_settings_inline_read_more"
                    )
                }
            }

            // Bot Management Mode
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfCard {
                        BfSettingsSwitchRow(
                            title = "Bot Management Mode",
                            checked = ext.botManagementMode,
                            onCheckedChange = { v -> saveExt { it.copy(botManagementMode = v) } },
                            testTag = "bf_settings_bot_management_switch"
                        )
                    }
                    BfSettingsCaptionText(
                        text = "Allows the bot to create and manage other bots on behalf of users.",
                        readMoreLabel = null
                    )
                }
            }

            // Guest Chat Mode
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfCard {
                        BfSettingsSwitchRow(
                            title = "Guest Chat Mode",
                            checked = ext.guestChatMode,
                            onCheckedChange = { enabled ->
                                if (enabled && !bot.hasActivePremiumUsername()) {
                                    errorBannerText = "Guest Mode requires an active, unbanned Fragment username assigned to this bot."
                                    saveExt { it.copy(guestChatMode = false) }
                                } else {
                                    saveExt { it.copy(guestChatMode = enabled) }
                                }
                            },
                            testTag = "bf_settings_guest_chat_switch"
                        )
                    }
                    BfSettingsCaptionText(
                        text = "Users will be able to send your bot a message by mentioning without inviting to the chat.",
                        onReadMoreClick = {
                            infoDialog = "Guest Chat Mode" to "Пользователи смогут обращаться к боту в группе по @username без добавления бота в участники. Требует активный коллекционный/Fragment username, привязанный к боту."
                        },
                        testTag = "bf_settings_guest_read_more"
                    )
                }
            }

            // Guard Mode
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfCard {
                        BfSettingsSwitchRow(
                            title = "Guard Mode",
                            checked = ext.guardMode,
                            onCheckedChange = { v -> saveExt { it.copy(guardMode = v) } },
                            testTag = "bf_settings_guard_switch"
                        )
                    }
                    BfSettingsCaptionText(
                        text = "Allows the bot to gate group joins through a custom mini app and approve, reject, or queue each request.",
                        onReadMoreClick = {
                            infoDialog = "Guard Mode" to "Позволяет боту проверять заявки на вступление в группы через собственный Mini App: одобрять, отклонять или ставить в очередь."
                        },
                        testTag = "bf_settings_guard_read_more"
                    )
                }
            }

            // Secretary Mode
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfCard {
                        BfSettingsSwitchRow(
                            title = "Secretary Mode",
                            checked = ext.secretaryMode,
                            onCheckedChange = { v -> saveExt { it.copy(secretaryMode = v) } },
                            testTag = "bf_settings_secretary_switch"
                        )
                    }
                    BfSettingsCaptionText(
                        text = "Allows the bot to access entire chats and read or send messages on behalf of the user who enabled it in Settings.",
                        onReadMoreClick = {
                            infoDialog = "Secretary Mode" to "Разрешает боту работать в режиме бизнес-ассистента: читать контекст чата и отвечать от имени пользователя, подключившего бота."
                        },
                        testTag = "bf_settings_secretary_read_more"
                    )
                }
            }

            // Bot to Bot Communication Mode
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfCard {
                        BfSettingsSwitchRow(
                            title = "Bot to Bot Communication Mode",
                            checked = ext.botToBotMode,
                            onCheckedChange = { v -> saveExt { it.copy(botToBotMode = v) } },
                            testTag = "bf_settings_bot_to_bot_switch"
                        )
                    }
                    BfSettingsCaptionText(
                        text = "Allow this bot to communicate with other bots in groups and via business accounts.",
                        warningPrefix = "Bots can easily trigger infinite loops. You must prevent this by implementing filtering or rate limits.",
                        onReadMoreClick = {
                            infoDialog = "Bot to Bot Communication" to "Разрешает вашему боту реагировать на сообщения других ботов в группах. Обязательно ограничивайте частоту ответов, чтобы не вызвать бесконечный цикл сообщений."
                        },
                        testTag = "bf_settings_bot2bot_read_more"
                    )
                }
            }

            // Inline-style callbacks dropdown
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BfCard {
                        Box {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable { showInlineCallbacksMenu = true }
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                                    .testTag("bf_settings_inline_callbacks_dropdown"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Inline-style callbacks",
                                    color = BfPalette.TextPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = callbackLabel,
                                    color = BfPalette.TextSecondary,
                                    fontSize = 15.sp
                                )
                            }
                            DropdownMenu(
                                expanded = showInlineCallbacksMenu,
                                onDismissRequest = { showInlineCallbacksMenu = false },
                                modifier = Modifier.background(Color(0xFF232E3C))
                            ) {
                                listOf(
                                    "OFF" to "Off",
                                    "INACCESSIBLE" to "If message inaccessible",
                                    "ALWAYS" to "Always"
                                ).forEach { (key, label) ->
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(label, color = BfPalette.TextPrimary, fontSize = 15.sp)
                                                if (ext.inlineStyleCallbacks == key) {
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
                                            saveExt { it.copy(inlineStyleCallbacks = key) }
                                            showInlineCallbacksMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    BfSettingsCaptionText(
                        text = "When enabled, your bot receives an inline_message_id instead of chat_id and message_id for callback queries on its messages, allowing it to edit messages even when they are no longer available for the bot.",
                        readMoreLabel = null
                    )
                }
            }

            // Threads Settings
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Threads Settings",
                        color = BfPalette.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    BfCard {
                        BfSettingsSwitchRow(
                            title = "Threaded Mode",
                            checked = ext.threadedMode,
                            onCheckedChange = { v -> saveExt { it.copy(threadedMode = v) } },
                            testTag = "bf_settings_threaded_switch"
                        )
                        if (ext.threadedMode) {
                            BfDivider()
                            BfSettingsSwitchRow(
                                title = "Disallow users to create new threads",
                                checked = ext.disallowUserThreads,
                                onCheckedChange = { v -> saveExt { it.copy(disallowUserThreads = v) } },
                                testTag = "bf_settings_disallow_threads_switch"
                            )
                            BfDivider()
                            BfSettingsSwitchRow(
                                title = "Sidebar Mode",
                                checked = ext.sidebarMode,
                                onCheckedChange = { v -> saveExt { it.copy(sidebarMode = v) } },
                                testTag = "bf_settings_sidebar_mode_switch"
                            )
                        }
                    }
                    BfSettingsCaptionText(
                        text = "Allows bots to natively support threaded conversations with users and stream live responses as they're generated, subject to an additional fee for Telegram Star purchases.",
                        onReadMoreClick = {
                            infoDialog = "Threads Settings" to "Включает отдельные ветки диалогов внутри личного чата с ботом и потоковый вывод ответов. Можно запретить пользователям создавать новые ветки вручную и включить боковую панель веток."
                        },
                        testTag = "bf_settings_threads_read_more"
                    )
                }
            }

            // Groups and Channels
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Groups and Channels",
                        color = BfPalette.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    BfCard {
                        BfSettingsSwitchRow(
                            title = "Allow Groups",
                            subtitle = "Enable bots in groups for tasks like posting announcements or celebrating birthdays.",
                            checked = allowGroupsEnabled,
                            onCheckedChange = { enabled ->
                                BotRegistry.updateCustomBot(bot.id) { it.allowGroups = enabled }
                            },
                            testTag = "bf_settings_allow_groups_switch"
                        )
                        BfDivider()
                        BfSettingsSwitchRow(
                            title = "Group Privacy",
                            subtitle = "Receive only messages that mention or reply to your bot, or contain /commands.",
                            checked = groupPrivacyEnabled,
                            onCheckedChange = { enabled ->
                                BotRegistry.updateCustomBot(bot.id) { it.privacyModeEnabled = enabled }
                            },
                            testTag = "bf_settings_group_privacy_switch"
                        )
                        BfDivider()
                        BfAdminRightsAccordionCardSection(
                            title = "Group Admin Rights",
                            allRights = BotAdminRightsCatalog.GROUP_ADMIN_RIGHTS_13,
                            selectedRights = groupRights,
                            expanded = expandGroupRights,
                            onToggleExpand = { expandGroupRights = !expandGroupRights },
                            onMasterToggle = { enabled ->
                                saveExt { cur ->
                                    if (enabled) {
                                        val restored = cur.cachedGroupAdminRights.ifEmpty { BotAdminRightsCatalog.GROUP_ADMIN_RIGHTS_13 }
                                        cur.copy(groupAdminRights = restored)
                                    } else {
                                        cur.copy(
                                            cachedGroupAdminRights = BotAdminRightsCatalog.normalizeGroupRights(cur.groupAdminRights),
                                            groupAdminRights = emptyList()
                                        )
                                    }
                                }
                            },
                            onToggleRight = { right ->
                                saveExt { cur ->
                                    val normalized = BotAdminRightsCatalog.normalizeGroupRights(cur.groupAdminRights)
                                    val next = if (right in normalized) normalized - right else (normalized + right).distinct()
                                    cur.copy(groupAdminRights = next)
                                }
                            },
                            testTagPrefix = "bf_group_rights"
                        )
                        BfDivider()
                        BfAdminRightsAccordionCardSection(
                            title = "Channel Admin Rights",
                            allRights = BotAdminRightsCatalog.CHANNEL_ADMIN_RIGHTS_13,
                            selectedRights = channelRights,
                            expanded = expandChannelRights,
                            onToggleExpand = { expandChannelRights = !expandChannelRights },
                            onMasterToggle = { enabled ->
                                saveExt { cur ->
                                    if (enabled) {
                                        val restored = cur.cachedChannelAdminRights.ifEmpty { BotAdminRightsCatalog.CHANNEL_ADMIN_RIGHTS_13 }
                                        cur.copy(channelAdminRights = restored)
                                    } else {
                                        cur.copy(
                                            cachedChannelAdminRights = BotAdminRightsCatalog.normalizeChannelRights(cur.channelAdminRights),
                                            channelAdminRights = emptyList()
                                        )
                                    }
                                }
                            },
                            onToggleRight = { right ->
                                saveExt { cur ->
                                    val normalized = BotAdminRightsCatalog.normalizeChannelRights(cur.channelAdminRights)
                                    val next = if (right in normalized) normalized - right else (normalized + right).distinct()
                                    cur.copy(channelAdminRights = next)
                                }
                            },
                            testTagPrefix = "bf_channel_rights"
                        )
                    }
                    BfSettingsCaptionText(
                        text = "You can choose which rights the bot will request by default when added as a group/channel admin.\n\nIf the bot doesn't support managing groups or channels, disable the group or channel switches.",
                        onReadMoreClick = {
                            infoDialog = "Group & Channel Admin Rights" to "Выбранные права администратора автоматически запрашиваются и применяются при добавлении или назначении бота администратором в группе или канале."
                        },
                        testTag = "bf_settings_rights_read_more"
                    )
                }
            }

            // Privacy Policy
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Privacy Policy",
                        color = BfPalette.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    BfCard {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (privacyUrl.isEmpty()) {
                                Text(
                                    text = "Enter URL",
                                    color = BfPalette.TextSecondary.copy(alpha = 0.72f),
                                    fontSize = 15.5.sp
                                )
                            }
                            BasicTextField(
                                value = privacyUrl,
                                onValueChange = { next ->
                                    privacyUrl = next
                                    val trimmed = next.trim()
                                    if (trimmed.isEmpty()) {
                                        BotRegistry.updateCustomBot(bot.id) { it.privacyPolicyUrl = null }
                                    } else {
                                        BotFatherProtocol.validateHttpsUrl(trimmed)?.let { valid ->
                                            BotRegistry.updateCustomBot(bot.id) { it.privacyPolicyUrl = valid }
                                        }
                                    }
                                },
                                singleLine = true,
                                textStyle = TextStyle(color = BfPalette.TextPrimary, fontSize = 15.5.sp),
                                cursorBrush = SolidColor(BfSettingLinkBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bf_settings_privacy_url_input")
                            )
                        }
                    }
                    if (privacyUrl.isNotBlank() && BotFatherProtocol.validateHttpsUrl(privacyUrl) == null) {
                        Text(
                            text = "Укажите корректный HTTPS URL (например, https://example.com/privacy).",
                            color = BfSettingCoralOff,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                    val privacyAnnotated = remember {
                        buildAnnotatedString {
                            append("Enter a link to your bot's Privacy Policy. If no link is entered, the ")
                            withLink(
                                LinkAnnotation.Clickable(
                                    tag = "standard_privacy",
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = BfSettingLinkBlue,
                                            fontWeight = FontWeight.Medium
                                        )
                                    ),
                                    linkInteractionListener = {
                                        infoDialog = "Standard Privacy Policy" to "Если своя ссылка не задана, для бота и его Mini App применяется стандартная политика конфиденциальности: пользовательские данные не передаются третьим лицам и используются только для работы команд бота."
                                    }
                                )
                            ) {
                                append("Standard Privacy Policy for Bots and Mini Apps")
                            }
                            append(" will be used.")
                        }
                    }
                    Text(
                        text = privacyAnnotated,
                        color = BfPalette.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .testTag("bf_settings_standard_privacy_link")
                    )
                }
            }

            // Access
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Access",
                        color = BfPalette.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                    BfCard {
                        BfSettingsSwitchRow(
                            title = "Restrict bot usage",
                            checked = ext.restrictBotUsage,
                            onCheckedChange = { enabled ->
                                saveExt { it.copy(restrictBotUsage = enabled) }
                            },
                            testTag = "bf_settings_restrict_usage_switch"
                        )
                        if (ext.restrictBotUsage) {
                            BfDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable { showAllowedUsersSheet = true }
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                                    .testTag("bf_settings_allowed_users_row"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Allowed users",
                                    color = BfPalette.TextPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = allowedUsersSummary,
                                    color = BfPalette.TextSecondary,
                                    fontSize = 14.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Выбрать пользователей",
                                    tint = BfPalette.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom coral error pill matching screenshot 5
        AnimatedVisibility(
            visible = errorBannerText != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Surface(
                onClick = { errorBannerText = null },
                shape = RoundedCornerShape(16.dp),
                color = BfSettingCoralOff,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bf_settings_error_banner")
            ) {
                Text(
                    text = errorBannerText.orEmpty(),
                    color = Color(0xFF141A23),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                )
            }
        }
    }

    if (showAllowedUsersSheet) {
        BfAllowedUsersBottomSheet(
            contacts = contacts,
            initialSelectedIds = ext.allowedUserIds,
            ownerDisplayName = ownerUsername?.takeIf { it.isNotBlank() } ?: bot.ownerUsername ?: "You",
            onDismiss = { showAllowedUsersSheet = false },
            onConfirmSelection = { selected ->
                saveExt { it.copy(allowedUserIds = selected.distinct()) }
                showAllowedUsersSheet = false
            }
        )
    }

    infoDialog?.let { (title, body) ->
        BfSettingsInfoDialog(
            title = title,
            body = body,
            onDismiss = { infoDialog = null }
        )
    }
}
