package com.example.ui.bot

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.Chat
import com.example.ui.Contact
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun BotFatherMiniAppSheet(
    ownerUsername: String? = null,
    contacts: List<Contact> = emptyList(),
    initialRoute: BfRoute = BfRoute.Home,
    isMinimized: Boolean = false,
    onMinimizeChange: (Boolean) -> Unit = {},
    onSelectedBotChanged: (CustomBot?) -> Unit = {},
    onDismiss: () -> Unit,
    onEnsureBotChat: (Chat) -> Unit = {},
    onDeleteBotChat: (String) -> Unit = {},
    onOpenBotChat: (String) -> Unit,
    onOpenBotProfile: (String?) -> Unit = {},
    onSubmitReport: (targetBot: CustomBot?, reason: String, comment: String) -> Unit = { _, _, _ -> },
    onLaunchMiniApp: (botId: String, url: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val botsVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val customBots = remember(botsVersion) {
        BotRegistry.getCustomBots().filterIsInstance<CustomBot>().sortedBy { it.id.lowercase() }
    }

    val backStack = remember { mutableStateListOf<BfRoute>(initialRoute) }
    val currentRoute = backStack.lastOrNull() ?: BfRoute.Home
    val mainAppDrafts = rememberSaveableStateHolder()

    var refreshTick by remember { mutableIntStateOf(0) }
    var showLearnMore by remember { mutableStateOf(false) }
    var showTerms by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        entered = true
    }

    val editInfoDrafts = remember { mutableStateMapOf<String, BfEditInfoDraft>() }
    val selectedCommandLangs = remember { mutableStateMapOf<String, String>() }

    fun closeSmoothly() {
        if (isClosing) return
        isClosing = true
        scope.launch {
            delay(220)
            onDismiss()
        }
    }

    fun navigateTo(route: BfRoute) {
        if (route is BfRoute.EditInfo) {
            val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
            if (bot != null) {
                editInfoDrafts[bot.id.lowercase()] = BfEditInfoDraft.fromBot(bot)
            }
        }
        backStack.add(route)
    }

    fun popRoute() {
        if (backStack.size > 1) {
            val removedRoute = backStack.removeAt(backStack.lastIndex)
            if (removedRoute is BfRoute.MainAppEditor) mainAppDrafts.removeState(removedRoute.botId)
        } else {
            closeSmoothly()
        }
    }

    val selectedBotId = when (currentRoute) {
        is BfRoute.BotDashboard -> currentRoute.botId
        is BfRoute.EditInfo -> currentRoute.botId
        is BfRoute.ChooseLanguage -> currentRoute.botId
        is BfRoute.EditUsername -> currentRoute.botId
        is BfRoute.AddPremiumUsername -> currentRoute.botId
        is BfRoute.Commands -> currentRoute.botId
        is BfRoute.ChooseCommandLanguage -> currentRoute.botId
        is BfRoute.EditCommand -> currentRoute.botId
        is BfRoute.MiniApps -> currentRoute.botId
        is BfRoute.MenuButtonEditor -> currentRoute.botId
        is BfRoute.MainAppEditor -> currentRoute.botId
        is BfRoute.DirectLinkEditor -> currentRoute.botId
        is BfRoute.InternalAppBuilder -> currentRoute.botId
        is BfRoute.LaunchScreenEditor -> currentRoute.botId
        is BfRoute.BotSettings -> currentRoute.botId
        is BfRoute.InlineModeSettings -> currentRoute.botId
        is BfRoute.LoginWidget -> currentRoute.botId
        is BfRoute.Serverless -> currentRoute.botId
        is BfRoute.Games -> currentRoute.botId
        is BfRoute.GameEditor -> currentRoute.botId
        is BfRoute.Payments -> currentRoute.botId
        is BfRoute.Stars -> currentRoute.botId
        is BfRoute.TransferOwnership -> currentRoute.botId
        else -> null
    }
    val selectedBot = selectedBotId?.let { id ->
        customBots.find { it.id.equals(id, ignoreCase = true) }
    }
    LaunchedEffect(selectedBot?.id, selectedBot?.name) {
        onSelectedBotChanged(selectedBot)
    }

    val sheetVisible = entered && !isMinimized && !isClosing
    BackHandler(enabled = sheetVisible && !showTerms && !showReport && !showLearnMore) {
        popRoute()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(60f)
    ) {
        AnimatedVisibility(
            visible = sheetVisible,
            enter = fadeIn(animationSpec = tween(220)),
            exit = fadeOut(animationSpec = tween(200))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    }
            )
        }

        AnimatedVisibility(
            visible = sheetVisible,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
            ) { fullHeight -> fullHeight } + fadeIn(animationSpec = tween(180)),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
            ) { fullHeight -> fullHeight } + fadeOut(animationSpec = tween(160))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .imePadding()
                        .testTag("botfather_miniapp_container"),
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    color = BfPalette.Bg
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        BfTopBar(
                            canGoBack = backStack.size > 1,
                            selectedBot = selectedBot,
                            onBack = { popRoute() },
                            onClose = { closeSmoothly() },
                            onMinimize = { onMinimizeChange(true) },
                            onOpenBotProfile = {
                                onMinimizeChange(true)
                                onOpenBotProfile(selectedBot?.id)
                            },
                            onRefresh = {
                                refreshTick++
                                Toast.makeText(context, "Страница обновлена", Toast.LENGTH_SHORT).show()
                            },
                            onCreateShortcut = {
                                val targetBot = selectedBot
                                val shortcutChatId = targetBot?.id ?: "botfather"
                                val shortcutName = targetBot?.name ?: "BotFather"
                                val shortcutHandle = targetBot?.let { "@${it.getPrimaryUsername()}" } ?: "@BotFather"
                                createBotShortcut(
                                    context = context,
                                    chatId = shortcutChatId,
                                    botName = shortcutName,
                                    botUsername = shortcutHandle,
                                    avatarUrl = targetBot?.botPicUri
                                )
                            },
                            onShowTerms = { showTerms = true },
                            onShowReport = { showReport = true }
                        )

                    key(refreshTick) {
                        Crossfade(
                            targetState = currentRoute,
                            modifier = Modifier.weight(1f),
                            label = "bf_route_crossfade"
                        ) { route ->
                            when (route) {
                                is BfRoute.Home -> BfHomeScreen(
                                    customBots = customBots,
                                    onLearnMore = { showLearnMore = true },
                                    onCreateNewBot = { navigateTo(BfRoute.CreateBot) },
                                    onSelectBot = { botId -> navigateTo(BfRoute.BotDashboard(botId)) },
                                    onOpenInternalBuilder = { botId -> navigateTo(BfRoute.InternalAppBuilder(botId)) },
                                    onLaunchMiniApp = { botId, url ->
                                        onDismiss()
                                        onLaunchMiniApp(botId, url)
                                    }
                                )

                                is BfRoute.CreateBot -> BfCreateBotScreen(
                                    ownerUsername = ownerUsername,
                                    onBotCreated = { created ->
                                        onEnsureBotChat(
                                            Chat(
                                                id = created.id,
                                                title = created.name,
                                                isBot = true,
                                                lastMessage = ""
                                            )
                                        )
                                        backStack.clear()
                                        backStack.add(BfRoute.Home)
                                        backStack.add(BfRoute.BotDashboard(created.id))
                                    }
                                )

                                is BfRoute.BotDashboard -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfBotDashboardScreen(
                                            bot = bot,
                                            onNavigate = ::navigateTo,
                                            onOpenBotChat = { targetId ->
                                                onEnsureBotChat(Chat(id = bot.id, title = bot.name, isBot = true, lastMessage = ""))
                                                onDismiss()
                                                onOpenBotChat(targetId)
                                            },
                                            onDeleteBotConfirmed = { deleted ->
                                                BotRegistry.unregisterCustomBot(deleted.id)
                                                onDeleteBotChat(deleted.id)
                                                Toast.makeText(context, "Бот @${deleted.id} удалён", Toast.LENGTH_SHORT).show()
                                                backStack.clear()
                                                backStack.add(BfRoute.Home)
                                            }
                                        )
                                    }
                                }

                                is BfRoute.EditInfo -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        val draftKey = bot.id.lowercase()
                                        val draft = editInfoDrafts[draftKey] ?: BfEditInfoDraft.fromBot(bot).also {
                                            editInfoDrafts[draftKey] = it
                                        }
                                        BfEditInfoScreen(
                                            bot = bot,
                                            draft = draft,
                                            onDraftChange = { editInfoDrafts[draftKey] = it },
                                            onOpenChooseLanguage = { navigateTo(BfRoute.ChooseLanguage(bot.id)) },
                                            onOpenUsername = { navigateTo(BfRoute.EditUsername(bot.id)) },
                                            onUpdated = {
                                                editInfoDrafts.remove(draftKey)
                                                onEnsureBotChat(Chat(id = bot.id, title = bot.name, isBot = true, lastMessage = bot.description))
                                                popRoute()
                                            }
                                        )
                                    }
                                }

                                is BfRoute.ChooseLanguage -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        val draftKey = bot.id.lowercase()
                                        val draft = editInfoDrafts[draftKey] ?: BfEditInfoDraft.fromBot(bot)
                                        BfChooseLanguageScreen(
                                            addedLanguageCodes = draft.localizations.map { it.languageCode }.toSet(),
                                            onLanguageSelected = { code, englishName ->
                                                editInfoDrafts[draftKey] = draft.withAddedOrSelectedLanguage(code, englishName)
                                                popRoute()
                                            }
                                        )
                                    }
                                }

                                is BfRoute.EditUsername -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfUsernameScreen(
                                            bot = bot,
                                            onAddPremiumUsername = { navigateTo(BfRoute.AddPremiumUsername(bot.id)) }
                                        )
                                    }
                                }

                                is BfRoute.AddPremiumUsername -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfAddPremiumUsernameScreen(
                                            bot = bot,
                                            onAdded = { popRoute() }
                                        )
                                    }
                                }

                                is BfRoute.Commands -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        val langKey = bot.id.lowercase()
                                        val activeLang = selectedCommandLangs[langKey] ?: ""
                                        BfCommandsScreen(
                                            bot = bot,
                                            selectedLanguageCode = activeLang,
                                            onSelectLanguage = { code -> selectedCommandLangs[langKey] = code },
                                            onOpenChooseLanguage = { navigateTo(BfRoute.ChooseCommandLanguage(bot.id)) },
                                            onEditCommand = { cmdName ->
                                                navigateTo(
                                                    BfRoute.EditCommand(
                                                        botId = bot.id,
                                                        commandName = cmdName,
                                                        languageCode = activeLang
                                                    )
                                                )
                                            }
                                        )
                                    }
                                }

                                is BfRoute.ChooseCommandLanguage -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        val extCfg = bot.readExtendedConfig()
                                        val existingCodes = (
                                            extCfg.commandLanguages.keys +
                                                extCfg.commandConfigs.mapNotNull { it.languageCode.takeIf { code -> code.isNotBlank() } }
                                            ).map { it.lowercase() }.toSet()
                                        BfChooseLanguageScreen(
                                            addedLanguageCodes = existingCodes,
                                            onLanguageSelected = { code, englishName ->
                                                val norm = code.trim().lowercase()
                                                BotRegistry.updateCustomBot(bot.id) { target ->
                                                    val cfg = target.readExtendedConfig()
                                                    val updatedMap = cfg.commandLanguages.toMutableMap().apply {
                                                        put(norm, englishName)
                                                    }
                                                    target.writeExtendedConfig(cfg.copy(commandLanguages = updatedMap))
                                                }
                                                selectedCommandLangs[bot.id.lowercase()] = norm
                                                popRoute()
                                            }
                                        )
                                    }
                                }

                                is BfRoute.EditCommand -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfEditCommandScreen(
                                            bot = bot,
                                            existingCommandName = route.commandName,
                                            languageCode = route.languageCode,
                                            onDone = { popRoute() }
                                        )
                                    }
                                }

                                is BfRoute.MiniApps -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfMiniAppsScreen(
                                            bot = bot,
                                            onCreateInternalApp = { navigateTo(BfRoute.InternalAppBuilder(bot.id, null)) },
                                            onEditInternalApp = { shortName -> navigateTo(BfRoute.InternalAppBuilder(bot.id, shortName)) },
                                            onOpenMenuButton = { navigateTo(BfRoute.MenuButtonEditor(bot.id)) },
                                            onOpenMainApp = { navigateTo(BfRoute.MainAppEditor(bot.id)) },
                                            onOpenDirectLink = { linkId -> navigateTo(BfRoute.DirectLinkEditor(bot.id, linkId)) },
                                            onLaunchMiniApp = { botId, url ->
                                                onDismiss()
                                                onLaunchMiniApp(botId, url)
                                            }
                                        )
                                    }
                                }

                                is BfRoute.MenuButtonEditor -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfMenuButtonEditorScreen(
                                            bot = bot,
                                            onSaved = { if (backStack.lastOrNull() == route) popRoute() }
                                        )
                                    }
                                }

                                is BfRoute.MainAppEditor -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        mainAppDrafts.SaveableStateProvider(route.botId) {
                                            BfMainAppEditorScreen(
                                                bot = bot,
                                                onOpenLaunchScreen = { navigateTo(BfRoute.LaunchScreenEditor(bot.id)) },
                                                onSaved = { if (backStack.lastOrNull() == route) popRoute() }
                                            )
                                        }
                                    }
                                }

                                is BfRoute.DirectLinkEditor -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfDirectLinkEditorScreen(
                                            bot = bot,
                                            linkId = route.linkId,
                                            onSaved = { if (backStack.lastOrNull() == route) popRoute() }
                                        )
                                    }
                                }

                                is BfRoute.InternalAppBuilder -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfInternalAppBuilderScreen(
                                            bot = bot,
                                            existingShortName = route.shortName,
                                            onSaved = { popRoute() },
                                            onLaunchPreview = { botId, url ->
                                                onDismiss()
                                                onLaunchMiniApp(botId, url)
                                            }
                                        )
                                    }
                                }

                                is BfRoute.LaunchScreenEditor -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfLaunchScreenEditorScreen(
                                            bot = bot,
                                            onSaved = { if (backStack.lastOrNull() == route) popRoute() }
                                        )
                                    }
                                }

                                is BfRoute.BotSettings -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfBotSettingsScreen(
                                            bot = bot,
                                            contacts = contacts,
                                            ownerUsername = ownerUsername,
                                            onOpenInlineSettings = { navigateTo(BfRoute.InlineModeSettings(bot.id)) }
                                        )
                                    }
                                }

                                is BfRoute.InlineModeSettings -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) BfInlineModeSettingsScreen(bot = bot)
                                }

                                is BfRoute.LoginWidget -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfLoginWidgetScreen(
                                            bot = bot,
                                            onLaunchMiniApp = { botId, url ->
                                                onDismiss()
                                                onLaunchMiniApp(botId, url)
                                            }
                                        )
                                    }
                                }

                                is BfRoute.Serverless -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfServerlessScreen(
                                            bot = bot,
                                            onOpenMiniApps = { navigateTo(BfRoute.MiniApps(bot.id)) }
                                        )
                                    }
                                }

                                is BfRoute.Games -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfGamesScreen(
                                            bot = bot,
                                            onOpenGame = { navigateTo(BfRoute.GameEditor(bot.id, it)) },
                                            onOpenInlineSettings = { navigateTo(BfRoute.InlineModeSettings(bot.id)) }
                                        )
                                    }
                                }

                                is BfRoute.GameEditor -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) {
                                        BfGameEditorScreen(bot = bot, shortName = route.shortName, onSaved = { popRoute() })
                                    }
                                }

                                is BfRoute.Payments -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) BfPaymentsScreen(bot = bot)
                                }

                                is BfRoute.Stars -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) BfStarsScreen(bot = bot)
                                }

                                is BfRoute.TransferOwnership -> {
                                    val bot = customBots.find { it.id.equals(route.botId, ignoreCase = true) }
                                    if (bot != null) BfTransferOwnershipScreen(bot = bot, onTransferred = { popRoute() })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }

    if (showLearnMore) {
        BfLearnMoreDialog(onDismiss = { showLearnMore = false })
    }
    if (showTerms) {
        BfTermsDialog(onDismiss = { showTerms = false })
    }
    if (showReport) {
        BfReportSheet(
            targetBot = selectedBot,
            onDismiss = { showReport = false },
            onSubmit = { reason, comment ->
                showReport = false
                onSubmitReport(selectedBot, reason, comment)
                Toast.makeText(context, "Жалоба «$reason» отправлена", Toast.LENGTH_SHORT).show()
            }
        )
    }
}
