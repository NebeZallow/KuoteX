package com.example.ui.botapi

import android.util.Log
import com.example.api.BotApiClient
import com.example.botapi.BotApiMoshi
import com.example.botapi.InlineKeyboardButton
import com.example.botapi.InlineKeyboardMarkup
import com.example.data.MessengerRepository
import com.example.data.MiniAppMenuButtonConfig
import com.example.ui.Chat
import com.example.ui.Message
import com.example.utils.MessageSanitizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID

class BotFather : Bot {
    override val id: String = "botfather"
    override val name: String = "BotFather"
    override val description: String = "BotFather is the one bot to rule them all."
    override val category: String = "Utility"
    override val longDescription: String =
        "BotFather is the one bot to rule them all. Use it to create new bot accounts, Mini Apps, and HTML5 games, and manage your existing bots."

    override val commands: List<BotCommand> = listOf(
        BotCommand("/newbot", "create a new bot"),
        BotCommand("/mybots", "edit your bots"),
        BotCommand("/setname", "change a bot's name"),
        BotCommand("/setdescription", "change bot description"),
        BotCommand("/setabouttext", "change bot about info"),
        BotCommand("/setuserpic", "change bot profile photo"),
        BotCommand("/setcommands", "change the list of commands"),
        BotCommand("/setprivacypolicy", "set privacy policy URL"),
        BotCommand("/deletebot", "delete a bot"),
        BotCommand("/token", "get authorization token"),
        BotCommand("/revoke", "revoke bot access token"),
        BotCommand("/setinline", "toggle inline mode"),
        BotCommand("/setinlinegeo", "toggle inline location requests"),
        BotCommand("/setinlinefeedback", "change inline feedback settings"),
        BotCommand("/setjoingroups", "can your bot be added to groups?"),
        BotCommand("/setprivacy", "toggle privacy mode in groups"),
        BotCommand("/setdomain", "link a domain to a bot"),
        BotCommand("/setmenubutton", "configure bot menu button"),
        BotCommand("/myapps", "edit your web apps"),
        BotCommand("/newapp", "create a new web app"),
        BotCommand("/listapps", "get a list of your web apps"),
        BotCommand("/editapp", "edit a web app"),
        BotCommand("/deleteapp", "delete an existing web app"),
        BotCommand("/mygames", "edit your games"),
        BotCommand("/newgame", "create a new game"),
        BotCommand("/listgames", "get a list of your games"),
        BotCommand("/editgame", "edit a game"),
        BotCommand("/deletegame", "delete an existing game"),
        BotCommand("/empty", "clear current field value"),
        BotCommand("/cancel", "cancel the current operation"),
        BotCommand("/help", "show all BotFather commands")
    )

    private val states = mutableMapOf<String, BotFatherState>()
    private val pendingBotNames = mutableMapOf<String, String>()
    private val pendingAppDrafts = mutableMapOf<String, AppDraft>()
    private val pendingGameDrafts = mutableMapOf<String, GameDraft>()

    private data class AppDraft(
        var url: String = "",
        var title: String = "",
        var description: String = "",
        var photoUrl: String? = null
    )

    private data class GameDraft(
        var title: String = "",
        var description: String = "",
        var photoUrl: String? = null
    )

    sealed class BotFatherState {
        object Idle : BotFatherState()
        object WaitingForBotName : BotFatherState()
        object WaitingForBotUsername : BotFatherState()
        data class WaitingForBotSelection(val command: String) : BotFatherState()
        data class ManagingBot(val botId: String) : BotFatherState()
        data class EditingBot(val botId: String) : BotFatherState()
        data class WaitingForEditName(val botId: String) : BotFatherState()
        data class WaitingForEditAbout(val botId: String) : BotFatherState()
        data class WaitingForEditDescription(val botId: String) : BotFatherState()
        data class WaitingForEditCommands(val botId: String) : BotFatherState()
        data class WaitingForEditBotpic(val botId: String) : BotFatherState()
        data class WaitingForEditDescriptionPicture(val botId: String) : BotFatherState()
        data class WaitingForEditPrivacyPolicy(val botId: String) : BotFatherState()
        data class BotSettings(val botId: String) : BotFatherState()
        data class InlineSettings(val botId: String) : BotFatherState()
        data class WaitingForInlinePlaceholder(val botId: String) : BotFatherState()
        data class GroupSettings(val botId: String) : BotFatherState()
        data class ApiToken(val botId: String) : BotFatherState()
        data class Payments(val botId: String) : BotFatherState()
        data class WaitingForPaymentProvider(val botId: String, val providerName: String) : BotFatherState()
        data class WaitingForTransferTarget(val botId: String) : BotFatherState()
        data class ConfirmTransferOwnership(val botId: String, val targetUsername: String) : BotFatherState()
        data class ConfirmDeleteBot(val botId: String) : BotFatherState()
        data class WaitingForDomain(val botId: String) : BotFatherState()
        data class WaitingForWebhookUrl(val botId: String) : BotFatherState()
        data class WaitingForMenuButtonUrl(val botId: String) : BotFatherState()
        data class WaitingForMenuButtonText(val botId: String, val url: String) : BotFatherState()
        data class ManagingApps(val botId: String) : BotFatherState()
        data class WaitingForAppUrl(val botId: String) : BotFatherState()
        data class WaitingForAppTitle(val botId: String) : BotFatherState()
        data class WaitingForAppDescription(val botId: String) : BotFatherState()
        data class WaitingForAppPhoto(val botId: String) : BotFatherState()
        data class WaitingForAppShortName(val botId: String) : BotFatherState()
        data class EditingApp(val botId: String, val shortName: String) : BotFatherState()
        data class WaitingForEditAppField(val botId: String, val shortName: String, val field: String) : BotFatherState()
        data class ManagingGames(val botId: String) : BotFatherState()
        data class WaitingForGameTitle(val botId: String) : BotFatherState()
        data class WaitingForGameDescription(val botId: String) : BotFatherState()
        data class WaitingForGamePhoto(val botId: String) : BotFatherState()
        data class WaitingForGameShortName(val botId: String) : BotFatherState()
        data class EditingGame(val botId: String, val shortName: String) : BotFatherState()
        data class WaitingForEditGameField(val botId: String, val shortName: String, val field: String) : BotFatherState()
    }

    override suspend fun onCallbackQuery(
        callbackData: String,
        messageId: String,
        chat: Chat,
        repository: MessengerRepository
    ) {
        handleInput(callbackData, chat, repository, messageId)
    }

    override suspend fun onMessageReceived(
        messageText: String,
        chat: Chat,
        repository: MessengerRepository
    ) {
        handleInput(messageText, chat, repository, null)
    }

    private suspend fun handleInput(
        messageText: String,
        chat: Chat,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val trimmed = messageText.trim()
        val normalizedLower = trimmed.lowercase()

        // Global /cancel in any state
        if (normalizedLower == "/cancel" || normalizedLower == "bf:cancel") {
            states[chat.id] = BotFatherState.Idle
            pendingBotNames.remove(chat.id)
            pendingAppDrafts.remove(chat.id)
            pendingGameDrafts.remove(chat.id)
            sendInlineReply(
                text = "The current operation has been cancelled.\n\nSend /help to see the list of available commands.",
                rows = listOf(
                    listOf(
                        InlineKeyboardButton("My Bots", callbackData = "bf:mybots"),
                        InlineKeyboardButton("New Bot", callbackData = "bf:newbot")
                    )
                ),
                chatId = chat.id,
                repository = repository,
                messageIdToEdit = messageIdToEdit
            )
            return
        }

        // Global callback router (bf:*)
        if (trimmed.startsWith("bf:")) {
            handleCallbackProtocol(trimmed, chat, repository, messageIdToEdit)
            BotRegistry.saveCustomBots()
            return
        }

        // Global slash commands in Idle or when user switches command cleanly
        val currentState = states[chat.id] ?: BotFatherState.Idle
        if (trimmed.startsWith("/") && normalizedLower != "/empty") {
            val handledAsGlobal = handleSlashCommand(normalizedLower, chat, repository, messageIdToEdit)
            if (handledAsGlobal) {
                BotRegistry.saveCustomBots()
                return
            }
        }

        when (currentState) {
            is BotFatherState.Idle -> {
                val usernameCandidate = trimmed.removePrefix("@").trim()
                val customBot = findCustomBot(usernameCandidate)
                if (customBot != null) {
                    states[chat.id] = BotFatherState.ManagingBot(customBot.id)
                    sendBotManagementMenu(customBot, chat.id, repository, messageIdToEdit)
                } else {
                    sendHelpMenu(chat.id, repository, messageIdToEdit)
                }
            }

            is BotFatherState.WaitingForBotSelection -> {
                val selected = findCustomBot(trimmed)
                if (selected == null) {
                    sendBotSelector(
                        prompt = "Invalid bot. Please choose one of your bots below:",
                        command = currentState.command,
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                } else {
                    dispatchCommandForBot(currentState.command, selected, chat.id, repository, messageIdToEdit)
                }
            }

            is BotFatherState.WaitingForBotName -> {
                val validName = BotFatherProtocol.validateBotName(trimmed)
                if (validName == null) {
                    sendInlineReply(
                        text = "Bot name must be between 1 and 64 characters. Please try again:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                pendingBotNames[chat.id] = validName
                states[chat.id] = BotFatherState.WaitingForBotUsername
                sendInlineReply(
                    text = "Good. Now let's choose a username for your bot. It must end in 'bot'. Like this, for example: TetrisBot or tetris_bot.",
                    rows = emptyList(),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.WaitingForBotUsername -> {
                val (isValid, cleanUsername) = BotFatherProtocol.validateBotUsername(trimmed)
                if (!isValid || cleanUsername == null) {
                    sendInlineReply(
                        text = "Sorry, the username must be 5–32 characters long, contain only Latin letters, digits, or underscores, and end in 'bot'. Try again:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                if (BotRegistry.getBot(cleanUsername) != null) {
                    sendInlineReply(
                        text = "Sorry, this username is already taken. Please try another one:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                val botDisplayName = pendingBotNames.remove(chat.id)?.takeIf { it.isNotBlank() } ?: cleanUsername
                val numericId = BotFatherProtocol.generateBotId()
                val token = BotFatherProtocol.generateTelegramToken(numericId)
                val newBot = CustomBot(
                    id = cleanUsername,
                    name = botDisplayName,
                    description = "",
                    category = "Custom",
                    longDescription = "",
                    oauthToken = token,
                    numericId = numericId,
                    monthlyActiveUsers = 1
                )
                BotRegistry.registerCustomBot(newBot)
                val newChat = Chat(id = newBot.id, title = newBot.name, isBot = true, lastMessage = "")
                repository.insertChat(newChat)
                states[chat.id] = BotFatherState.Idle

                val msg = buildString {
                    appendLine("Done! Congratulations on your new bot. You will find it at https://t.me/$cleanUsername. You can now add a description, about section and profile picture for your bot, see /help for a list of commands.")
                    appendLine()
                    appendLine("Use this token to access the HTTP API:")
                    appendLine(token)
                    appendLine("Keep your token secure and store it safely, it can be used by anyone to control your bot.")
                    appendLine()
                    append("For a description of the Bot API, see this page: https://core.telegram.org/bots/api")
                }
                sendInlineReply(
                    text = msg,
                    rows = listOf(
                        listOf(
                            InlineKeyboardButton("Manage @${newBot.id}", callbackData = "bf:bot:${newBot.id}"),
                            InlineKeyboardButton("Open @${newBot.id}", url = "https://t.me/${newBot.id}")
                        )
                    ),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.ManagingBot -> {
                val bot = findCustomBot(currentState.botId) ?: run {
                    states[chat.id] = BotFatherState.Idle
                    return
                }
                handlePlainTextBotManagement(trimmed, bot, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.ApiToken -> {
                val bot = findCustomBot(currentState.botId) ?: return
                when (trimmed) {
                    "Revoke current token" -> revokeTokenForBot(bot, chat.id, repository, messageIdToEdit)
                    "« Back to Bot" -> {
                        states[chat.id] = BotFatherState.ManagingBot(bot.id)
                        sendBotManagementMenu(bot, chat.id, repository, messageIdToEdit)
                    }
                    else -> sendApiTokenMenu(bot, chat.id, repository, messageIdToEdit)
                }
            }

            is BotFatherState.EditingBot -> {
                val bot = findCustomBot(currentState.botId) ?: return
                when (trimmed) {
                    "Edit Name" -> promptEditName(bot, chat.id, repository, messageIdToEdit)
                    "Edit About" -> promptEditAbout(bot, chat.id, repository, messageIdToEdit)
                    "Edit Description" -> promptEditDescription(bot, chat.id, repository, messageIdToEdit)
                    "Edit Description Picture" -> promptEditDescriptionPicture(bot, chat.id, repository, messageIdToEdit)
                    "Edit Botpic" -> promptEditBotpic(bot, chat.id, repository, messageIdToEdit)
                    "Edit Commands" -> promptEditCommands(bot, chat.id, repository, messageIdToEdit)
                    "Edit Privacy Policy" -> promptEditPrivacyPolicy(bot, chat.id, repository, messageIdToEdit)
                    "« Back to Bot" -> {
                        states[chat.id] = BotFatherState.ManagingBot(bot.id)
                        sendBotManagementMenu(bot, chat.id, repository, messageIdToEdit)
                    }
                    else -> sendEditBotMenu(bot, chat.id, repository, messageIdToEdit)
                }
            }

            is BotFatherState.WaitingForEditName -> {
                val bot = findCustomBot(currentState.botId) ?: return
                val validName = BotFatherProtocol.validateBotName(trimmed)
                if (validName == null) {
                    sendInlineReply(
                        text = "Bot name must be 1–64 characters long. Please try again:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                bot.name = validName
                repository.insertChat(Chat(id = bot.id, title = bot.name, isBot = true, lastMessage = bot.description))
                syncBotProfileBackground(bot)
                states[chat.id] = BotFatherState.EditingBot(bot.id)
                sendBackToBotReply("Success! Name updated to ${bot.name}.", bot.id, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForEditAbout -> {
                val bot = findCustomBot(currentState.botId) ?: return
                bot.about = if (normalizedLower == "/empty") "" else trimmed.take(120)
                syncBotProfileBackground(bot)
                states[chat.id] = BotFatherState.EditingBot(bot.id)
                val msg = if (bot.about.isEmpty()) "Success! About section cleared." else "Success! About section updated."
                sendBackToBotReply(msg, bot.id, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForEditDescription -> {
                val bot = findCustomBot(currentState.botId) ?: return
                bot.description = if (normalizedLower == "/empty") "" else trimmed.take(512)
                syncBotProfileBackground(bot)
                states[chat.id] = BotFatherState.EditingBot(bot.id)
                val msg = if (bot.description.isEmpty()) "Success! Description cleared." else "Success! Description updated."
                sendBackToBotReply(msg, bot.id, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForEditBotpic -> {
                val bot = findCustomBot(currentState.botId) ?: return
                bot.botPicUri = if (normalizedLower == "/empty") null else trimmed
                syncBotProfileBackground(bot)
                states[chat.id] = BotFatherState.EditingBot(bot.id)
                val msg = if (bot.botPicUri == null) "Success! Profile photo removed." else "Success! Profile photo updated."
                sendBackToBotReply(msg, bot.id, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForEditDescriptionPicture -> {
                val bot = findCustomBot(currentState.botId) ?: return
                bot.descriptionPictureUri = if (normalizedLower == "/empty") null else trimmed
                syncBotProfileBackground(bot)
                states[chat.id] = BotFatherState.EditingBot(bot.id)
                val msg = if (bot.descriptionPictureUri == null) "Success! Description picture removed." else "Success! Description picture updated."
                sendBackToBotReply(msg, bot.id, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForEditCommands -> {
                val bot = findCustomBot(currentState.botId) ?: return
                if (normalizedLower == "/empty") {
                    bot.replaceCommandsForLanguage("", emptyList())
                    BotRegistry.saveCustomBots()
                    states[chat.id] = BotFatherState.EditingBot(bot.id)
                    sendBackToBotReply("Success! Command list cleared.", bot.id, chat.id, repository, messageIdToEdit)
                    return
                }
                val parsedCommands = BotFatherProtocol.parseCommandsText(trimmed)
                if (parsedCommands.isEmpty()) {
                    sendInlineReply(
                        text = "Invalid format. Send commands as:\n\ncommand1 - Description\ncommand2 - Another description\n\nOr send /empty to clear commands.",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                val existingByCmd = bot.getCommandsForLanguage("").associateBy {
                    it.command.removePrefix("/").lowercase()
                }
                val nextConfigs = parsedCommands.map { cmd ->
                    val key = cmd.command.removePrefix("/").lowercase()
                    val prev = existingByCmd[key]
                    prev?.copy(command = "/$key", description = cmd.description)
                        ?: BotCommandConfig(command = "/$key", description = cmd.description)
                }
                bot.replaceCommandsForLanguage("", nextConfigs)
                BotRegistry.saveCustomBots()
                states[chat.id] = BotFatherState.EditingBot(bot.id)
                sendBackToBotReply("Success! Command list updated (${parsedCommands.size} commands).", bot.id, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForEditPrivacyPolicy -> {
                val bot = findCustomBot(currentState.botId) ?: return
                if (normalizedLower == "/empty") {
                    bot.privacyPolicyUrl = null
                    states[chat.id] = BotFatherState.EditingBot(bot.id)
                    sendBackToBotReply("Success! Privacy policy URL cleared.", bot.id, chat.id, repository, messageIdToEdit)
                    return
                }
                val validUrl = BotFatherProtocol.validateHttpsUrl(trimmed)
                if (validUrl == null) {
                    sendInlineReply(
                        text = "Please provide a valid HTTPS URL (e.g. https://example.com/privacy), or send /empty to remove it.",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                bot.privacyPolicyUrl = validUrl
                states[chat.id] = BotFatherState.EditingBot(bot.id)
                sendBackToBotReply("Success! Privacy Policy URL updated to $validUrl.", bot.id, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.BotSettings -> {
                val bot = findCustomBot(currentState.botId) ?: return
                when (trimmed) {
                    "Inline Mode" -> {
                        states[chat.id] = BotFatherState.InlineSettings(bot.id)
                        sendInlineSettingsMenu(bot, chat.id, repository, messageIdToEdit)
                    }
                    "Allow Groups?" -> {
                        states[chat.id] = BotFatherState.GroupSettings(bot.id)
                        sendGroupSettingsMenu(bot, chat.id, repository, messageIdToEdit)
                    }
                    "Group Privacy" -> {
                        bot.privacyModeEnabled = !bot.privacyModeEnabled
                        sendBotSettingsMenu(bot, chat.id, repository, messageIdToEdit)
                    }
                    "Business Mode" -> {
                        bot.businessModeEnabled = !bot.businessModeEnabled
                        sendBotSettingsMenu(bot, chat.id, repository, messageIdToEdit)
                    }
                    "Webhook" -> promptWebhookUrl(bot, chat.id, repository, messageIdToEdit)
                    "Domain" -> promptDomain(bot, chat.id, repository, messageIdToEdit)
                    "Menu Button" -> promptMenuButtonUrl(bot, chat.id, repository, messageIdToEdit)
                    "Configure Mini App" -> {
                        states[chat.id] = BotFatherState.ManagingApps(bot.id)
                        sendAppsMenu(bot, chat.id, repository, messageIdToEdit)
                    }
                    "Payments" -> {
                        states[chat.id] = BotFatherState.Payments(bot.id)
                        sendPaymentsMenu(bot, chat.id, repository, messageIdToEdit)
                    }
                    "« Back to Bot" -> {
                        states[chat.id] = BotFatherState.ManagingBot(bot.id)
                        sendBotManagementMenu(bot, chat.id, repository, messageIdToEdit)
                    }
                    else -> sendBotSettingsMenu(bot, chat.id, repository, messageIdToEdit)
                }
            }

            is BotFatherState.InlineSettings -> {
                val bot = findCustomBot(currentState.botId) ?: return
                sendInlineSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForInlinePlaceholder -> {
                val bot = findCustomBot(currentState.botId) ?: return
                bot.inlinePlaceholder = if (normalizedLower == "/empty") null else trimmed.take(64)
                states[chat.id] = BotFatherState.InlineSettings(bot.id)
                sendInlineSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.GroupSettings -> {
                val bot = findCustomBot(currentState.botId) ?: return
                sendGroupSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.Payments -> {
                val bot = findCustomBot(currentState.botId) ?: return
                if (trimmed == "« Back to Bot") {
                    states[chat.id] = BotFatherState.ManagingBot(bot.id)
                    sendBotManagementMenu(bot, chat.id, repository, messageIdToEdit)
                } else if (trimmed in listOf("YooKassa", "Stripe", "DonationAlerts", "Ko-Fi", "Telegram Stars")) {
                    states[chat.id] = BotFatherState.WaitingForPaymentProvider(bot.id, trimmed)
                    sendInlineReply(
                        text = "You selected $trimmed. Please send the provider token or API secret:",
                        rows = listOf(listOf(InlineKeyboardButton("« Back to Payments", callbackData = "bf:payments:${bot.id}"))),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                } else {
                    sendPaymentsMenu(bot, chat.id, repository, messageIdToEdit)
                }
            }

            is BotFatherState.WaitingForPaymentProvider -> {
                val bot = findCustomBot(currentState.botId) ?: return
                bot.paymentProviders[currentState.providerName] = trimmed
                bot.paymentsEnabled = true
                states[chat.id] = BotFatherState.ManagingBot(bot.id)
                sendInlineReply(
                    text = "${currentState.providerName} connected successfully for @${bot.id}.",
                    rows = listOf(listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.WaitingForTransferTarget -> {
                val bot = findCustomBot(currentState.botId) ?: return
                val cleanTarget = trimmed.removePrefix("@").trim()
                if (!cleanTarget.matches(Regex("[A-Za-z0-9_]{3,32}"))) {
                    sendInlineReply(
                        text = "Invalid username. Please send a valid KuoteX/Telegram @username or /cancel:",
                        rows = listOf(listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                states[chat.id] = BotFatherState.ConfirmTransferOwnership(bot.id, "@$cleanTarget")
                sendInlineReply(
                    text = "Are you sure you want to transfer ownership of ${bot.name} (@${bot.id}) to @$cleanTarget?\n\nThis action transfers full bot control.",
                    rows = listOf(
                        listOf(InlineKeyboardButton("Yes, transfer ownership", callbackData = "bf:transfer_confirm:${bot.id}:$cleanTarget")),
                        listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))
                    ),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.ConfirmTransferOwnership -> {
                val bot = findCustomBot(currentState.botId) ?: return
                sendInlineReply(
                    text = "Please confirm or cancel the ownership transfer of @${bot.id} to ${currentState.targetUsername} using the buttons below.",
                    rows = listOf(
                        listOf(InlineKeyboardButton("Yes, transfer ownership", callbackData = "bf:transfer_confirm:${bot.id}:${currentState.targetUsername.removePrefix("@")}")),
                        listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))
                    ),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.ConfirmDeleteBot -> {
                val bot = findCustomBot(currentState.botId) ?: return
                sendDeleteConfirmation(bot, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForDomain -> {
                val bot = findCustomBot(currentState.botId) ?: return
                if (normalizedLower == "/empty") {
                    bot.domain = null
                    states[chat.id] = BotFatherState.BotSettings(bot.id)
                    sendBackToSettingsReply("Domain cleared for @${bot.id}.", bot.id, chat.id, repository, messageIdToEdit)
                    return
                }
                val normalized = BotFatherProtocol.normalizeDomain(trimmed)
                if (normalized == null) {
                    sendInlineReply(
                        text = "Invalid domain name. Send a domain like example.com or https://example.com, or /empty to clear:",
                        rows = listOf(listOf(InlineKeyboardButton("« Back to Settings", callbackData = "bf:settings:${bot.id}"))),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                bot.domain = normalized
                states[chat.id] = BotFatherState.BotSettings(bot.id)
                sendBackToSettingsReply("Success! Domain updated to $normalized.", bot.id, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForWebhookUrl -> {
                val bot = findCustomBot(currentState.botId) ?: return
                if (normalizedLower == "/empty") {
                    bot.webhookUrl = null
                    states[chat.id] = BotFatherState.BotSettings(bot.id)
                    sendBackToSettingsReply("Webhook cleared for @${bot.id}.", bot.id, chat.id, repository, messageIdToEdit)
                    return
                }
                val validUrl = BotFatherProtocol.validateWebAppUrl(trimmed)
                if (validUrl == null) {
                    sendInlineReply(
                        text = "Webhook URL must be a valid HTTP/HTTPS address (e.g. https://api.kuotex.msg/webhook) or send /empty to clear:",
                        rows = listOf(listOf(InlineKeyboardButton("« Back to Settings", callbackData = "bf:settings:${bot.id}"))),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                bot.webhookUrl = validUrl
                states[chat.id] = BotFatherState.BotSettings(bot.id)
                sendBackToSettingsReply("Success! Webhook URL updated to $validUrl.", bot.id, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForMenuButtonUrl -> {
                val bot = findCustomBot(currentState.botId) ?: return
                if (normalizedLower == "/empty") {
                    bot.updateMiniAppMenuButton(MiniAppMenuButtonConfig())
                    BotRegistry.saveCustomBots()
                    states[chat.id] = BotFatherState.BotSettings(bot.id)
                    sendBackToSettingsReply("Menu button reset to default.", bot.id, chat.id, repository, messageIdToEdit)
                    return
                }
                val validUrl = BotFatherProtocol.validateWebAppUrl(trimmed)
                if (validUrl == null) {
                    sendInlineReply(
                        text = "Menu button Web App URL must start with http:// or https:// (e.g. https://app.example.com) or send /empty to reset.",
                        rows = listOf(listOf(InlineKeyboardButton("Reset to default", callbackData = "bf:menu_reset:${bot.id}"))),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                states[chat.id] = BotFatherState.WaitingForMenuButtonText(bot.id, validUrl)
                sendInlineReply(
                    text = "Great! Now send me the title for the Menu Button (1–32 characters, e.g. Open App):",
                    rows = listOf(listOf(InlineKeyboardButton("« Back to Settings", callbackData = "bf:settings:${bot.id}"))),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.WaitingForMenuButtonText -> {
                val bot = findCustomBot(currentState.botId) ?: return
                val label = trimmed.take(32)
                if (label.isBlank()) {
                    sendInlineReply(
                        text = "Button text cannot be empty. Please send a title:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                bot.updateMiniAppMenuButton(MiniAppMenuButtonConfig(true, label, currentState.url))
                states[chat.id] = BotFatherState.BotSettings(bot.id)
                sendBackToSettingsReply(
                    "Menu Button updated!\nTitle: $label\nURL: ${currentState.url}",
                    bot.id,
                    chat.id,
                    repository,
                    messageIdToEdit
                )
            }

            is BotFatherState.ManagingApps -> {
                val bot = findCustomBot(currentState.botId) ?: return
                sendAppsMenu(bot, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForAppUrl -> {
                val bot = findCustomBot(currentState.botId) ?: return
                val validUrl = BotFatherProtocol.validateWebAppUrl(trimmed)
                if (validUrl == null) {
                    sendInlineReply(
                        text = "Web App URL must be a valid HTTP/HTTPS URL (e.g. https://kuotex.io/app). Try again or send /cancel:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                pendingAppDrafts[chat.id] = AppDraft(url = validUrl)
                states[chat.id] = BotFatherState.WaitingForAppTitle(bot.id)
                sendInlineReply(
                    text = "OK. Please enter a title for your Web App (e.g. KuoteX Shop):",
                    rows = emptyList(),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.WaitingForAppTitle -> {
                val bot = findCustomBot(currentState.botId) ?: return
                if (trimmed.isBlank() || trimmed.length > 64) {
                    sendInlineReply(
                        text = "Title must contain between 1 and 64 characters. Try again:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                val draft = pendingAppDrafts.getOrPut(chat.id) { AppDraft() }
                draft.title = trimmed
                states[chat.id] = BotFatherState.WaitingForAppDescription(bot.id)
                sendInlineReply(
                    text = "Now please send me a short description of your Web App:",
                    rows = emptyList(),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.WaitingForAppDescription -> {
                val bot = findCustomBot(currentState.botId) ?: return
                val draft = pendingAppDrafts.getOrPut(chat.id) { AppDraft() }
                draft.description = if (normalizedLower == "/empty") "" else trimmed.take(256)
                states[chat.id] = BotFatherState.WaitingForAppPhoto(bot.id)
                sendInlineReply(
                    text = "Please upload or send a photo URL for the Web App preview, or send /empty to skip:",
                    rows = emptyList(),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.WaitingForAppPhoto -> {
                val bot = findCustomBot(currentState.botId) ?: return
                val draft = pendingAppDrafts.getOrPut(chat.id) { AppDraft() }
                draft.photoUrl = if (normalizedLower == "/empty") null else trimmed
                states[chat.id] = BotFatherState.WaitingForAppShortName(bot.id)
                sendInlineReply(
                    text = "Now please choose a short name for your Web App (3–30 Latin letters, digits, underscores, e.g. shop_app).\nThis will be used in links like https://t.me/${bot.id}/shop_app:",
                    rows = emptyList(),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.WaitingForAppShortName -> {
                val bot = findCustomBot(currentState.botId) ?: return
                if (!BotFatherProtocol.validateShortName(trimmed)) {
                    sendInlineReply(
                        text = "Short name must be 3–30 Latin letters, digits, or underscores. Try again:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                if (bot.webApps.any { it.shortName.equals(trimmed, ignoreCase = true) } ||
                    bot.readMiniAppConfig().directLinks.any { it.slug.equals(trimmed, ignoreCase = true) }
                ) {
                    sendInlineReply(
                        text = "A Web App with short name '$trimmed' already exists. Choose a different short name:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                val draft = pendingAppDrafts.remove(chat.id) ?: AppDraft()
                val app = BotWebApp(
                    shortName = trimmed,
                    title = draft.title.ifBlank { trimmed },
                    description = draft.description,
                    url = draft.url,
                    photoUrl = draft.photoUrl
                )
                bot.webApps.add(app)
                bot.miniAppUrl = app.url
                bot.miniAppTitle = app.title
                bot.miniAppShortName = app.shortName
                states[chat.id] = BotFatherState.ManagingApps(bot.id)
                sendInlineReply(
                    text = "Done! Your Web App '${app.title}' has been created.\nDirect link: https://t.me/${bot.id}/${app.shortName}",
                    rows = listOf(
                        listOf(InlineKeyboardButton("Open ${app.title}", url = app.url)),
                        listOf(InlineKeyboardButton("« Back to Web Apps", callbackData = "bf:apps:${bot.id}"))
                    ),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.EditingApp -> {
                val bot = findCustomBot(currentState.botId) ?: return
                sendEditAppMenu(bot, currentState.shortName, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForEditAppField -> {
                val bot = findCustomBot(currentState.botId) ?: return
                val idx = bot.webApps.indexOfFirst { it.shortName.equals(currentState.shortName, ignoreCase = true) }
                if (idx < 0) {
                    states[chat.id] = BotFatherState.ManagingApps(bot.id)
                    sendAppsMenu(bot, chat.id, repository, messageIdToEdit)
                    return
                }
                val current = bot.webApps[idx]
                val updated = when (currentState.field) {
                    "url" -> {
                        val validUrl = BotFatherProtocol.validateWebAppUrl(trimmed)
                        if (validUrl == null) {
                            sendInlineReply("URL must start with http:// or https://. Try again:", emptyList(), chat.id, repository, messageIdToEdit)
                            return
                        }
                        current.copy(url = validUrl)
                    }
                    "title" -> current.copy(title = trimmed.take(64))
                    "desc" -> current.copy(description = if (normalizedLower == "/empty") "" else trimmed.take(256))
                    "photo" -> current.copy(photoUrl = if (normalizedLower == "/empty") null else trimmed)
                    else -> current
                }
                bot.webApps[idx] = updated
                if (bot.miniAppShortName.equals(updated.shortName, ignoreCase = true)) {
                    bot.updateLegacyPrimaryWebApp(updated)
                }
                states[chat.id] = BotFatherState.EditingApp(bot.id, updated.shortName)
                sendEditAppMenu(bot, updated.shortName, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.ManagingGames -> {
                val bot = findCustomBot(currentState.botId) ?: return
                sendGamesMenu(bot, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForGameTitle -> {
                val bot = findCustomBot(currentState.botId) ?: return
                if (trimmed.isBlank() || trimmed.length > 64) {
                    sendInlineReply("Game title must be 1–64 characters. Try again:", emptyList(), chat.id, repository, messageIdToEdit)
                    return
                }
                pendingGameDrafts[chat.id] = GameDraft(title = trimmed)
                states[chat.id] = BotFatherState.WaitingForGameDescription(bot.id)
                sendInlineReply(
                    text = "Great! Now send a description for the game:",
                    rows = emptyList(),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.WaitingForGameDescription -> {
                val bot = findCustomBot(currentState.botId) ?: return
                val draft = pendingGameDrafts.getOrPut(chat.id) { GameDraft() }
                draft.description = if (normalizedLower == "/empty") "" else trimmed.take(256)
                states[chat.id] = BotFatherState.WaitingForGamePhoto(bot.id)
                sendInlineReply(
                    text = "Now send a cover photo URL for the game, or send /empty to skip:",
                    rows = emptyList(),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.WaitingForGamePhoto -> {
                val bot = findCustomBot(currentState.botId) ?: return
                val draft = pendingGameDrafts.getOrPut(chat.id) { GameDraft() }
                draft.photoUrl = if (normalizedLower == "/empty") null else trimmed
                states[chat.id] = BotFatherState.WaitingForGameShortName(bot.id)
                sendInlineReply(
                    text = "Please choose a short name for your game (3–30 Latin letters, digits, underscores, e.g. space_dash):",
                    rows = emptyList(),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.WaitingForGameShortName -> {
                val bot = findCustomBot(currentState.botId) ?: return
                if (!BotFatherProtocol.validateShortName(trimmed)) {
                    sendInlineReply(
                        text = "Short name must be 3–30 Latin letters, digits, or underscores. Try again:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                if (bot.games.any { it.shortName.equals(trimmed, ignoreCase = true) }) {
                    sendInlineReply(
                        text = "A game with short name '$trimmed' already exists. Choose another:",
                        rows = emptyList(),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                    return
                }
                val draft = pendingGameDrafts.remove(chat.id) ?: GameDraft()
                val game = BotGameItem(
                    shortName = trimmed,
                    title = draft.title.ifBlank { trimmed },
                    description = draft.description,
                    coverMediaUri = draft.photoUrl
                )
                bot.games.add(game)
                states[chat.id] = BotFatherState.ManagingGames(bot.id)
                sendInlineReply(
                    text = "Game '${game.title}' was created. Add its HTTPS URL in the game editor.\nShare link: ${game.shareUrl(bot.id)}",
                    rows = listOf(
                        listOf(InlineKeyboardButton("« Back to Games", callbackData = "bf:games:${bot.id}"))
                    ),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }

            is BotFatherState.EditingGame -> {
                val bot = findCustomBot(currentState.botId) ?: return
                sendEditGameMenu(bot, currentState.shortName, chat.id, repository, messageIdToEdit)
            }

            is BotFatherState.WaitingForEditGameField -> {
                val bot = findCustomBot(currentState.botId) ?: return
                val idx = bot.games.indexOfFirst { it.shortName.equals(currentState.shortName, ignoreCase = true) }
                if (idx < 0) {
                    states[chat.id] = BotFatherState.ManagingGames(bot.id)
                    sendGamesMenu(bot, chat.id, repository, messageIdToEdit)
                    return
                }
                val current = bot.games[idx]
                val updated = when (currentState.field) {
                    "title" -> current.copy(title = trimmed.take(64))
                    "desc" -> current.copy(description = if (normalizedLower == "/empty") "" else trimmed.take(256))
                    "photo" -> current.copy(coverMediaUri = if (normalizedLower == "/empty") null else trimmed)
                    "url" -> {
                        val url = BotFatherProtocol.validateGameUrl(trimmed)
                        if (url == null) {
                            sendInlineReply("Enter a valid HTTPS game URL:", emptyList(), chat.id, repository, messageIdToEdit)
                            return
                        }
                        current.copy(gameUrl = url)
                    }
                    else -> current
                }
                bot.games[idx] = updated
                states[chat.id] = BotFatherState.EditingGame(bot.id, updated.shortName)
                sendEditGameMenu(bot, updated.shortName, chat.id, repository, messageIdToEdit)
            }
        }

        BotRegistry.saveCustomBots()
    }

    private suspend fun handleSlashCommand(
        normalizedLower: String,
        chat: Chat,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ): Boolean {
        val cmd = normalizedLower.substringBefore(" ").substringBefore("@")
        return when (cmd) {
            "/start", "/help" -> {
                states[chat.id] = BotFatherState.Idle
                sendHelpMenu(chat.id, repository, messageIdToEdit)
                true
            }
            "/newbot" -> {
                states[chat.id] = BotFatherState.WaitingForBotName
                sendInlineReply(
                    text = "Alright, a new bot. How are we going to call it? Please choose a name for your bot.",
                    rows = emptyList(),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
                true
            }
            "/mybots" -> {
                states[chat.id] = BotFatherState.Idle
                sendMyBotsMenu(chat.id, repository, messageIdToEdit)
                true
            }
            "/setname", "/setdescription", "/setabouttext", "/setuserpic",
            "/setdescriptionpic", "/setcommands", "/setprivacypolicy", "/deletebot",
            "/token", "/revoke", "/setinline", "/setinlinegeo", "/setinlinefeedback",
            "/setjoingroups", "/setprivacy", "/setdomain", "/setmenubutton",
            "/myapps", "/newapp", "/listapps", "/editapp", "/deleteapp",
            "/mygames", "/newgame", "/listgames", "/editgame", "/deletegame" -> {
                val bots = getCustomBotsList()
                if (bots.isEmpty()) {
                    states[chat.id] = BotFatherState.Idle
                    sendInlineReply(
                        text = "You don't have any bots yet. Create one with /newbot.",
                        rows = listOf(listOf(InlineKeyboardButton("Create a New Bot", callbackData = "bf:newbot"))),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                } else {
                    states[chat.id] = BotFatherState.WaitingForBotSelection(cmd)
                    sendBotSelector(
                        prompt = "Choose a bot for $cmd:",
                        command = cmd,
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                }
                true
            }
            else -> false
        }
    }

    private suspend fun handleCallbackProtocol(
        data: String,
        chat: Chat,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val parts = data.split(":")
        val action = parts.getOrNull(1).orEmpty()

        when (action) {
            "newbot" -> {
                states[chat.id] = BotFatherState.WaitingForBotName
                sendInlineReply(
                    text = "Alright, a new bot. How are we going to call it? Please choose a name for your bot.",
                    rows = emptyList(),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }
            "mybots" -> {
                states[chat.id] = BotFatherState.Idle
                sendMyBotsMenu(chat.id, repository, messageIdToEdit)
            }
            "cmd" -> {
                val cmd = parts.getOrNull(2).orEmpty()
                val botId = parts.getOrNull(3).orEmpty()
                val bot = findCustomBot(botId)
                if (bot == null) {
                    sendMyBotsMenu(chat.id, repository, messageIdToEdit)
                } else {
                    dispatchCommandForBot(cmd, bot, chat.id, repository, messageIdToEdit)
                }
            }
            "bot" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.ManagingBot(bot.id)
                sendBotManagementMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "token" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.ApiToken(bot.id)
                sendApiTokenMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "revoke" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                revokeTokenForBot(bot, chat.id, repository, messageIdToEdit)
            }
            "edit" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.EditingBot(bot.id)
                sendEditBotMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "edit_name" -> findCustomBot(parts.getOrNull(2).orEmpty())?.let {
                promptEditName(it, chat.id, repository, messageIdToEdit)
            }
            "edit_about" -> findCustomBot(parts.getOrNull(2).orEmpty())?.let {
                promptEditAbout(it, chat.id, repository, messageIdToEdit)
            }
            "edit_desc" -> findCustomBot(parts.getOrNull(2).orEmpty())?.let {
                promptEditDescription(it, chat.id, repository, messageIdToEdit)
            }
            "edit_descpic" -> findCustomBot(parts.getOrNull(2).orEmpty())?.let {
                promptEditDescriptionPicture(it, chat.id, repository, messageIdToEdit)
            }
            "edit_pic" -> findCustomBot(parts.getOrNull(2).orEmpty())?.let {
                promptEditBotpic(it, chat.id, repository, messageIdToEdit)
            }
            "edit_cmds" -> findCustomBot(parts.getOrNull(2).orEmpty())?.let {
                promptEditCommands(it, chat.id, repository, messageIdToEdit)
            }
            "edit_privacy_policy" -> findCustomBot(parts.getOrNull(2).orEmpty())?.let {
                promptEditPrivacyPolicy(it, chat.id, repository, messageIdToEdit)
            }
            "settings" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.BotSettings(bot.id)
                sendBotSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "inline" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.InlineSettings(bot.id)
                sendInlineSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "toggle_inline" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                bot.isInlineEnabled = !bot.isInlineEnabled
                states[chat.id] = BotFatherState.InlineSettings(bot.id)
                sendInlineSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "edit_inline_ph" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.WaitingForInlinePlaceholder(bot.id)
                sendInlineReply(
                    text = "Send the new inline query placeholder for @${bot.id} (e.g. 'Search GIFs...'), or /empty to reset:",
                    rows = listOf(listOf(InlineKeyboardButton("« Back to Inline", callbackData = "bf:inline:${bot.id}"))),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }
            "toggle_inline_geo" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                bot.isInlineGeoEnabled = !bot.isInlineGeoEnabled
                states[chat.id] = BotFatherState.InlineSettings(bot.id)
                sendInlineSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "inline_feedback" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                val pct = parts.getOrNull(3)?.toIntOrNull()
                if (pct != null) {
                    bot.inlineFeedbackPercent = pct
                    states[chat.id] = BotFatherState.InlineSettings(bot.id)
                    sendInlineSettingsMenu(bot, chat.id, repository, messageIdToEdit)
                } else {
                    sendInlineFeedbackPicker(bot, chat.id, repository, messageIdToEdit)
                }
            }
            "groups" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.GroupSettings(bot.id)
                sendGroupSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "toggle_groups" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                bot.allowGroups = !bot.allowGroups
                states[chat.id] = BotFatherState.GroupSettings(bot.id)
                sendGroupSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "toggle_privacy" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                bot.privacyModeEnabled = !bot.privacyModeEnabled
                states[chat.id] = BotFatherState.BotSettings(bot.id)
                sendBotSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "toggle_business" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                bot.businessModeEnabled = !bot.businessModeEnabled
                states[chat.id] = BotFatherState.BotSettings(bot.id)
                sendBotSettingsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "set_domain" -> findCustomBot(parts.getOrNull(2).orEmpty())?.let {
                promptDomain(it, chat.id, repository, messageIdToEdit)
            }
            "set_webhook" -> findCustomBot(parts.getOrNull(2).orEmpty())?.let {
                promptWebhookUrl(it, chat.id, repository, messageIdToEdit)
            }
            "set_menu" -> findCustomBot(parts.getOrNull(2).orEmpty())?.let {
                promptMenuButtonUrl(it, chat.id, repository, messageIdToEdit)
            }
            "menu_reset" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                bot.updateMiniAppMenuButton(MiniAppMenuButtonConfig())
                states[chat.id] = BotFatherState.BotSettings(bot.id)
                sendBackToSettingsReply("Menu button reset to default Commands button.", bot.id, chat.id, repository, messageIdToEdit)
            }
            "payments" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.Payments(bot.id)
                sendPaymentsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "pay_provider" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                val provider = parts.getOrNull(3).orEmpty()
                states[chat.id] = BotFatherState.WaitingForPaymentProvider(bot.id, provider)
                sendInlineReply(
                    text = "Send the provider token for $provider (@${bot.id}):",
                    rows = listOf(listOf(InlineKeyboardButton("« Back to Payments", callbackData = "bf:payments:${bot.id}"))),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }
            "transfer" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.WaitingForTransferTarget(bot.id)
                sendInlineReply(
                    text = "Please send the @username of the account that should receive ownership of @${bot.id}:",
                    rows = listOf(listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }
            "transfer_confirm" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                val newOwner = parts.getOrNull(3).orEmpty().removePrefix("@")
                if (newOwner.isNotBlank()) {
                    bot.ownerUsername = "@$newOwner"
                    states[chat.id] = BotFatherState.ManagingBot(bot.id)
                    sendInlineReply(
                        text = "Ownership of ${bot.name} (@${bot.id}) has been transferred to @$newOwner.",
                        rows = listOf(listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))),
                        chatId = chat.id,
                        repository = repository,
                        messageIdToEdit = messageIdToEdit
                    )
                }
            }
            "delete" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.ConfirmDeleteBot(bot.id)
                sendDeleteConfirmation(bot, chat.id, repository, messageIdToEdit)
            }
            "delete_confirm" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                val botTitle = bot.name
                val botId = bot.id
                BotRegistry.unregisterCustomBot(botId)
                repository.deleteChat(botId)
                states[chat.id] = BotFatherState.Idle
                sendInlineReply(
                    text = "Done! The bot $botTitle (@$botId) has been deleted.",
                    rows = listOf(
                        listOf(
                            InlineKeyboardButton("My Bots", callbackData = "bf:mybots"),
                            InlineKeyboardButton("New Bot", callbackData = "bf:newbot")
                        )
                    ),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }
            "apps" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.ManagingApps(bot.id)
                sendAppsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "app_new" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                startNewAppFlow(bot, chat.id, repository, messageIdToEdit)
            }
            "app_edit" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                val shortName = parts.getOrNull(3).orEmpty()
                states[chat.id] = BotFatherState.EditingApp(bot.id, shortName)
                sendEditAppMenu(bot, shortName, chat.id, repository, messageIdToEdit)
            }
            "app_field" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                val shortName = parts.getOrNull(3).orEmpty()
                val field = parts.getOrNull(4).orEmpty()
                states[chat.id] = BotFatherState.WaitingForEditAppField(bot.id, shortName, field)
                sendInlineReply(
                    text = "Send the new $field for Web App '$shortName':",
                    rows = listOf(listOf(InlineKeyboardButton("« Back to App", callbackData = "bf:app_edit:${bot.id}:$shortName"))),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }
            "app_del" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                val shortName = parts.getOrNull(3).orEmpty()
                bot.webApps.removeAll { it.shortName.equals(shortName, ignoreCase = true) }
                if (bot.miniAppShortName.equals(shortName, ignoreCase = true)) {
                    bot.updateLegacyPrimaryWebApp(bot.webApps.firstOrNull())
                }
                states[chat.id] = BotFatherState.ManagingApps(bot.id)
                sendAppsMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "games" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                states[chat.id] = BotFatherState.ManagingGames(bot.id)
                sendGamesMenu(bot, chat.id, repository, messageIdToEdit)
            }
            "game_new" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                startNewGameFlow(bot, chat.id, repository, messageIdToEdit)
            }
            "game_edit" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                val shortName = parts.getOrNull(3).orEmpty()
                states[chat.id] = BotFatherState.EditingGame(bot.id, shortName)
                sendEditGameMenu(bot, shortName, chat.id, repository, messageIdToEdit)
            }
            "game_field" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                val shortName = parts.getOrNull(3).orEmpty()
                val field = parts.getOrNull(4).orEmpty()
                states[chat.id] = BotFatherState.WaitingForEditGameField(bot.id, shortName, field)
                sendInlineReply(
                    text = "Send the new $field for game '$shortName':",
                    rows = listOf(listOf(InlineKeyboardButton("« Back to Game", callbackData = "bf:game_edit:${bot.id}:$shortName"))),
                    chatId = chat.id,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }
            "game_del" -> {
                val bot = findCustomBot(parts.getOrNull(2).orEmpty()) ?: return
                val shortName = parts.getOrNull(3).orEmpty()
                bot.games.removeAll { it.shortName.equals(shortName, ignoreCase = true) }
                states[chat.id] = BotFatherState.ManagingGames(bot.id)
                sendGamesMenu(bot, chat.id, repository, messageIdToEdit)
            }
        }
    }

    private suspend fun dispatchCommandForBot(
        command: String,
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        when (command) {
            "/setname" -> promptEditName(bot, chatId, repository, messageIdToEdit)
            "/setdescription" -> promptEditDescription(bot, chatId, repository, messageIdToEdit)
            "/setabouttext" -> promptEditAbout(bot, chatId, repository, messageIdToEdit)
            "/setuserpic" -> promptEditBotpic(bot, chatId, repository, messageIdToEdit)
            "/setdescriptionpic" -> promptEditDescriptionPicture(bot, chatId, repository, messageIdToEdit)
            "/setcommands" -> promptEditCommands(bot, chatId, repository, messageIdToEdit)
            "/setprivacypolicy" -> promptEditPrivacyPolicy(bot, chatId, repository, messageIdToEdit)
            "/deletebot" -> {
                states[chatId] = BotFatherState.ConfirmDeleteBot(bot.id)
                sendDeleteConfirmation(bot, chatId, repository, messageIdToEdit)
            }
            "/token" -> {
                states[chatId] = BotFatherState.ApiToken(bot.id)
                sendApiTokenMenu(bot, chatId, repository, messageIdToEdit)
            }
            "/revoke" -> revokeTokenForBot(bot, chatId, repository, messageIdToEdit)
            "/setinline" -> {
                states[chatId] = BotFatherState.InlineSettings(bot.id)
                sendInlineSettingsMenu(bot, chatId, repository, messageIdToEdit)
            }
            "/setinlinegeo" -> {
                bot.isInlineGeoEnabled = !bot.isInlineGeoEnabled
                states[chatId] = BotFatherState.InlineSettings(bot.id)
                sendInlineSettingsMenu(bot, chatId, repository, messageIdToEdit)
            }
            "/setinlinefeedback" -> sendInlineFeedbackPicker(bot, chatId, repository, messageIdToEdit)
            "/setjoingroups" -> {
                states[chatId] = BotFatherState.GroupSettings(bot.id)
                sendGroupSettingsMenu(bot, chatId, repository, messageIdToEdit)
            }
            "/setprivacy" -> {
                bot.privacyModeEnabled = !bot.privacyModeEnabled
                states[chatId] = BotFatherState.BotSettings(bot.id)
                sendBotSettingsMenu(bot, chatId, repository, messageIdToEdit)
            }
            "/setdomain" -> promptDomain(bot, chatId, repository, messageIdToEdit)
            "/setmenubutton" -> promptMenuButtonUrl(bot, chatId, repository, messageIdToEdit)
            "/newapp" -> startNewAppFlow(bot, chatId, repository, messageIdToEdit)
            "/myapps", "/listapps", "/editapp", "/deleteapp" -> {
                states[chatId] = BotFatherState.ManagingApps(bot.id)
                sendAppsMenu(bot, chatId, repository, messageIdToEdit)
            }
            "/newgame" -> startNewGameFlow(bot, chatId, repository, messageIdToEdit)
            "/mygames", "/listgames", "/editgame", "/deletegame" -> {
                states[chatId] = BotFatherState.ManagingGames(bot.id)
                sendGamesMenu(bot, chatId, repository, messageIdToEdit)
            }
            else -> {
                states[chatId] = BotFatherState.ManagingBot(bot.id)
                sendBotManagementMenu(bot, chatId, repository, messageIdToEdit)
            }
        }
    }

    private suspend fun handlePlainTextBotManagement(
        input: String,
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        when (input) {
            "API Token" -> {
                states[chatId] = BotFatherState.ApiToken(bot.id)
                sendApiTokenMenu(bot, chatId, repository, messageIdToEdit)
            }
            "Edit Bot" -> {
                states[chatId] = BotFatherState.EditingBot(bot.id)
                sendEditBotMenu(bot, chatId, repository, messageIdToEdit)
            }
            "Bot Settings" -> {
                states[chatId] = BotFatherState.BotSettings(bot.id)
                sendBotSettingsMenu(bot, chatId, repository, messageIdToEdit)
            }
            "Payments" -> {
                states[chatId] = BotFatherState.Payments(bot.id)
                sendPaymentsMenu(bot, chatId, repository, messageIdToEdit)
            }
            "Transfer Ownership" -> {
                states[chatId] = BotFatherState.WaitingForTransferTarget(bot.id)
                sendInlineReply(
                    text = "To transfer ownership, please send the @username of the new owner:",
                    rows = listOf(listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))),
                    chatId = chatId,
                    repository = repository,
                    messageIdToEdit = messageIdToEdit
                )
            }
            "Delete Bot" -> {
                states[chatId] = BotFatherState.ConfirmDeleteBot(bot.id)
                sendDeleteConfirmation(bot, chatId, repository, messageIdToEdit)
            }
            "« Back to Bot List" -> {
                states[chatId] = BotFatherState.Idle
                sendMyBotsMenu(chatId, repository, messageIdToEdit)
            }
            else -> sendBotManagementMenu(bot, chatId, repository, messageIdToEdit)
        }
    }

    private suspend fun sendHelpMenu(
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val text = buildString {
            appendLine("I can help you create and manage KuoteX & Telegram-compatible bots. If you're new to the Bot API, please see https://core.telegram.org/bots/api.")
            appendLine()
            appendLine("You can control me by sending these commands:")
            appendLine()
            appendLine("/newbot - create a new bot")
            appendLine("/mybots - edit your bots")
            appendLine()
            appendLine("Edit Bots")
            appendLine("/setname - change a bot's name")
            appendLine("/setdescription - change bot description")
            appendLine("/setabouttext - change bot about info")
            appendLine("/setuserpic - change bot profile photo")
            appendLine("/setcommands - change the list of commands")
            appendLine("/setprivacypolicy - set privacy policy URL")
            appendLine("/deletebot - delete a bot")
            appendLine()
            appendLine("Bot Settings")
            appendLine("/token - generate authorization token")
            appendLine("/revoke - revoke bot access token")
            appendLine("/setinline - toggle inline mode")
            appendLine("/setinlinegeo - toggle inline location requests")
            appendLine("/setinlinefeedback - change inline feedback settings")
            appendLine("/setjoingroups - can your bot be added to groups?")
            appendLine("/setprivacy - toggle privacy mode in groups")
            appendLine("/setdomain - link a website domain")
            appendLine("/setmenubutton - configure bot menu button")
            appendLine()
            appendLine("Web Apps & Games")
            appendLine("/myapps - edit your web apps")
            appendLine("/newapp - create a new web app")
            appendLine("/listapps - get a list of your web apps")
            appendLine("/mygames - edit your games")
            appendLine("/newgame - create a new game")
            appendLine("/listgames - get a list of your games")
            appendLine()
            append("/cancel - cancel the current operation")
        }
        sendInlineReply(
            text = text,
            rows = listOf(
                listOf(
                    InlineKeyboardButton("New Bot", callbackData = "bf:newbot"),
                    InlineKeyboardButton("My Bots", callbackData = "bf:mybots")
                )
            ),
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private suspend fun sendMyBotsMenu(
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val customBots = getCustomBotsList()
        if (customBots.isEmpty()) {
            sendInlineReply(
                text = "You currently have no bots. Create one with /newbot.",
                rows = listOf(listOf(InlineKeyboardButton("Create a New Bot", callbackData = "bf:newbot"))),
                chatId = chatId,
                repository = repository,
                messageIdToEdit = messageIdToEdit
            )
            return
        }
        val rows = customBots.map { bot ->
            InlineKeyboardButton("@${bot.id}", callbackData = "bf:bot:${bot.id}")
        }.chunked(2) + listOf(listOf(InlineKeyboardButton("+ New Bot", callbackData = "bf:newbot")))
        sendInlineReply(
            text = "Choose a bot from the list below:",
            rows = rows,
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private suspend fun sendBotSelector(
        prompt: String,
        command: String,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val rows = getCustomBotsList().map { bot ->
            InlineKeyboardButton("@${bot.id}", callbackData = "bf:cmd:$command:${bot.id}")
        }.chunked(2) + listOf(listOf(InlineKeyboardButton("Cancel", callbackData = "bf:cancel")))
        sendInlineReply(prompt, rows, chatId, repository, messageIdToEdit)
    }

    private suspend fun sendBotManagementMenu(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val ownerLine = bot.ownerUsername?.let { "\nOwner: $it" }.orEmpty()
        val menu = "Here it is: ${bot.name} (@${bot.id}).$ownerLine\nWhat do you want to do with the bot?"
        val rows = listOf(
            listOf(
                InlineKeyboardButton("API Token", callbackData = "bf:token:${bot.id}"),
                InlineKeyboardButton("Edit Bot", callbackData = "bf:edit:${bot.id}")
            ),
            listOf(
                InlineKeyboardButton("Bot Settings", callbackData = "bf:settings:${bot.id}"),
                InlineKeyboardButton("Payments", callbackData = "bf:payments:${bot.id}")
            ),
            listOf(
                InlineKeyboardButton("Web Apps (${bot.webApps.size})", callbackData = "bf:apps:${bot.id}"),
                InlineKeyboardButton("Games (${bot.games.size})", callbackData = "bf:games:${bot.id}")
            ),
            listOf(
                InlineKeyboardButton("Transfer Ownership", callbackData = "bf:transfer:${bot.id}"),
                InlineKeyboardButton("Delete Bot", callbackData = "bf:delete:${bot.id}")
            ),
            listOf(InlineKeyboardButton("« Back to Bot List", callbackData = "bf:mybots"))
        )
        sendInlineReply(menu, rows, chatId, repository, messageIdToEdit)
    }

    private suspend fun sendEditBotMenu(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val msg = buildString {
            appendLine("Edit @${bot.id} info.")
            appendLine()
            appendLine("Name: ${bot.name}")
            appendLine("About: ${bot.about.ifBlank { "🚫" }}")
            appendLine("Description: ${bot.description.ifBlank { "🚫" }}")
            appendLine("Description picture: ${if (bot.descriptionPictureUri.isNullOrBlank()) "🚫" else "✅"}")
            appendLine("Botpic: ${if (bot.botPicUri.isNullOrBlank()) "🚫" else "✅"}")
            appendLine("Commands: ${if (bot.customCommands.isEmpty()) "🚫 no commands yet" else "✅ (${bot.customCommands.size})"}")
            append("Privacy Policy: ${bot.privacyPolicyUrl ?: "🚫"}")
        }
        val rows = listOf(
            listOf(
                InlineKeyboardButton("Edit Name", callbackData = "bf:edit_name:${bot.id}"),
                InlineKeyboardButton("Edit About", callbackData = "bf:edit_about:${bot.id}")
            ),
            listOf(
                InlineKeyboardButton("Edit Description", callbackData = "bf:edit_desc:${bot.id}"),
                InlineKeyboardButton("Edit Desc Pic", callbackData = "bf:edit_descpic:${bot.id}")
            ),
            listOf(
                InlineKeyboardButton("Edit Botpic", callbackData = "bf:edit_pic:${bot.id}"),
                InlineKeyboardButton("Edit Commands", callbackData = "bf:edit_cmds:${bot.id}")
            ),
            listOf(InlineKeyboardButton("Edit Privacy Policy", callbackData = "bf:edit_privacy_policy:${bot.id}")),
            listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))
        )
        sendInlineReply(msg, rows, chatId, repository, messageIdToEdit)
    }

    private suspend fun sendBotSettingsMenu(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val msg = buildString {
            appendLine("Settings for ${bot.name} (@${bot.id}):")
            appendLine()
            appendLine("• Inline Mode: ${if (bot.isInlineEnabled) "Enabled" else "Disabled"}")
            appendLine("• Allow Groups: ${if (bot.allowGroups) "Enabled" else "Disabled"}")
            appendLine("• Group Privacy: ${if (bot.privacyModeEnabled) "Enabled" else "Disabled"}")
            appendLine("• Business Mode: ${if (bot.businessModeEnabled) "Enabled" else "Disabled"}")
            appendLine("• Domain: ${bot.domain ?: "not set"}")
            appendLine("• Menu Button: ${bot.menuButtonText ?: "Default"} (${bot.menuButtonUrl ?: "Commands"})")
            append("• Webhook: ${bot.webhookUrl ?: "not set"}")
        }
        val rows = listOf(
            listOf(
                InlineKeyboardButton("Inline Mode", callbackData = "bf:inline:${bot.id}"),
                InlineKeyboardButton("Allow Groups?", callbackData = "bf:groups:${bot.id}")
            ),
            listOf(
                InlineKeyboardButton("Privacy: ${if (bot.privacyModeEnabled) "On" else "Off"}", callbackData = "bf:toggle_privacy:${bot.id}"),
                InlineKeyboardButton("Business: ${if (bot.businessModeEnabled) "On" else "Off"}", callbackData = "bf:toggle_business:${bot.id}")
            ),
            listOf(
                InlineKeyboardButton("Domain", callbackData = "bf:set_domain:${bot.id}"),
                InlineKeyboardButton("Menu Button", callbackData = "bf:set_menu:${bot.id}")
            ),
            listOf(
                InlineKeyboardButton("Webhook", callbackData = "bf:set_webhook:${bot.id}"),
                InlineKeyboardButton("Configure Mini App", callbackData = "bf:apps:${bot.id}")
            ),
            listOf(
                InlineKeyboardButton("Payments", callbackData = "bf:payments:${bot.id}"),
                InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}")
            )
        )
        sendInlineReply(msg, rows, chatId, repository, messageIdToEdit)
    }

    private suspend fun sendInlineSettingsMenu(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val status = if (bot.isInlineEnabled) "enabled" else "disabled"
        val msg = buildString {
            appendLine("Inline mode is currently $status for ${bot.name} (@${bot.id}).")
            appendLine("Placeholder: ${bot.inlinePlaceholder ?: "Default"}")
            appendLine("Inline Location (Geo): ${if (bot.isInlineGeoEnabled) "Enabled" else "Disabled"}")
            append("Inline Feedback: ${bot.inlineFeedbackPercent}%")
        }
        val rows = listOf(
            listOf(
                InlineKeyboardButton(
                    if (bot.isInlineEnabled) "Turn inline mode off" else "Turn inline mode on",
                    callbackData = "bf:toggle_inline:${bot.id}"
                ),
                InlineKeyboardButton("Edit inline placeholder", callbackData = "bf:edit_inline_ph:${bot.id}")
            ),
            listOf(
                InlineKeyboardButton(
                    "Geo: ${if (bot.isInlineGeoEnabled) "On" else "Off"}",
                    callbackData = "bf:toggle_inline_geo:${bot.id}"
                ),
                InlineKeyboardButton(
                    "Feedback (${bot.inlineFeedbackPercent}%)",
                    callbackData = "bf:inline_feedback:${bot.id}"
                )
            ),
            listOf(InlineKeyboardButton("« Back to Settings", callbackData = "bf:settings:${bot.id}"))
        )
        sendInlineReply(msg, rows, chatId, repository, messageIdToEdit)
    }

    private suspend fun sendInlineFeedbackPicker(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val rows = listOf(
            listOf(
                InlineKeyboardButton("0% (Disabled)", callbackData = "bf:inline_feedback:${bot.id}:0"),
                InlineKeyboardButton("10%", callbackData = "bf:inline_feedback:${bot.id}:10"),
                InlineKeyboardButton("50%", callbackData = "bf:inline_feedback:${bot.id}:50"),
                InlineKeyboardButton("100%", callbackData = "bf:inline_feedback:${bot.id}:100")
            ),
            listOf(InlineKeyboardButton("« Back to Inline", callbackData = "bf:inline:${bot.id}"))
        )
        sendInlineReply(
            text = "Choose inline feedback probability for @${bot.id} (current: ${bot.inlineFeedbackPercent}%):",
            rows = rows,
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private suspend fun sendGroupSettingsMenu(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val status = if (bot.allowGroups) "can be added to groups" else "cannot be added to groups"
        val rows = listOf(
            listOf(
                InlineKeyboardButton(
                    if (bot.allowGroups) "Turn groups off" else "Turn groups on",
                    callbackData = "bf:toggle_groups:${bot.id}"
                )
            ),
            listOf(InlineKeyboardButton("« Back to Settings", callbackData = "bf:settings:${bot.id}"))
        )
        sendInlineReply(
            text = "${bot.name} (@${bot.id}) currently $status.",
            rows = rows,
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private suspend fun sendApiTokenMenu(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        if (bot.oauthToken.isNullOrBlank()) {
            val numId = if (bot.numericId > 0L) bot.numericId else BotFatherProtocol.generateBotId().also { bot.numericId = it }
            bot.oauthToken = BotFatherProtocol.generateTelegramToken(numId)
        }
        val msg = "Here is the token for bot ${bot.name} @${bot.id}:\n${bot.oauthToken}\n\nKeep your token secure and store it safely, it can be used by anyone to control your bot."
        val rows = listOf(
            listOf(InlineKeyboardButton("Revoke current token", callbackData = "bf:revoke:${bot.id}")),
            listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))
        )
        sendInlineReply(msg, rows, chatId, repository, messageIdToEdit)
    }

    private suspend fun revokeTokenForBot(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val numId = if (bot.numericId > 0L) bot.numericId else BotFatherProtocol.generateBotId().also { bot.numericId = it }
        bot.oauthToken = BotFatherProtocol.generateTelegramToken(numId)
        val rows = listOf(
            listOf(InlineKeyboardButton("Revoke current token", callbackData = "bf:revoke:${bot.id}")),
            listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))
        )
        sendInlineReply(
            text = "Your token was replaced with a new one. You can use this token to access HTTP API:\n${bot.oauthToken}",
            rows = rows,
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private suspend fun sendPaymentsMenu(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val connected = if (bot.paymentProviders.isEmpty()) "None" else bot.paymentProviders.keys.joinToString(", ")
        val rows = listOf(
            listOf(
                InlineKeyboardButton("YooKassa", callbackData = "bf:pay_provider:${bot.id}:YooKassa"),
                InlineKeyboardButton("Stripe", callbackData = "bf:pay_provider:${bot.id}:Stripe")
            ),
            listOf(
                InlineKeyboardButton("DonationAlerts", callbackData = "bf:pay_provider:${bot.id}:DonationAlerts"),
                InlineKeyboardButton("Telegram Stars", callbackData = "bf:pay_provider:${bot.id}:Telegram Stars")
            ),
            listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))
        )
        sendInlineReply(
            text = "Choose a payment provider for @${bot.id}.\nConnected: $connected",
            rows = rows,
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private suspend fun sendAppsMenu(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val listText = if (bot.webApps.isEmpty()) {
            "This bot has no Web Apps yet."
        } else {
            bot.webApps.joinToString("\n") { "• ${it.title} (/${it.shortName}) -> ${it.url}" }
        }
        val appButtons = bot.webApps.flatMap { app ->
            listOf(
                listOf(
                    InlineKeyboardButton("Edit ${app.shortName}", callbackData = "bf:app_edit:${bot.id}:${app.shortName}"),
                    InlineKeyboardButton("Delete ${app.shortName}", callbackData = "bf:app_del:${bot.id}:${app.shortName}")
                )
            )
        }
        val rows = appButtons + listOf(
            listOf(InlineKeyboardButton("+ New Web App", callbackData = "bf:app_new:${bot.id}")),
            listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))
        )
        sendInlineReply("Web Apps for @${bot.id}:\n\n$listText", rows, chatId, repository, messageIdToEdit)
    }

    private suspend fun sendEditAppMenu(
        bot: CustomBot,
        shortName: String,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val app = bot.webApps.find { it.shortName.equals(shortName, ignoreCase = true) }
        if (app == null) {
            states[chatId] = BotFatherState.ManagingApps(bot.id)
            sendAppsMenu(bot, chatId, repository, messageIdToEdit)
            return
        }
        val msg = buildString {
            appendLine("Web App: ${app.title} (${app.shortName})")
            appendLine("Link: https://t.me/${bot.id}/${app.shortName}")
            appendLine("URL: ${app.url}")
            append("Description: ${app.description.ifBlank { "none" }}")
        }
        val rows = listOf(
            listOf(
                InlineKeyboardButton("Edit URL", callbackData = "bf:app_field:${bot.id}:${app.shortName}:url"),
                InlineKeyboardButton("Edit Title", callbackData = "bf:app_field:${bot.id}:${app.shortName}:title")
            ),
            listOf(
                InlineKeyboardButton("Edit Desc", callbackData = "bf:app_field:${bot.id}:${app.shortName}:desc"),
                InlineKeyboardButton("Edit Photo", callbackData = "bf:app_field:${bot.id}:${app.shortName}:photo")
            ),
            listOf(
                InlineKeyboardButton("Delete App", callbackData = "bf:app_del:${bot.id}:${app.shortName}"),
                InlineKeyboardButton("« Back to Web Apps", callbackData = "bf:apps:${bot.id}")
            )
        )
        sendInlineReply(msg, rows, chatId, repository, messageIdToEdit)
    }

    private suspend fun sendGamesMenu(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val listText = if (bot.games.isEmpty()) {
            "This bot has no games yet."
        } else {
            bot.games.joinToString("\n") { "• ${it.title} (${it.shortName}) — ${it.shareUrl(bot.id)}" }
        }
        val gameButtons = bot.games.map { game ->
            listOf(
                InlineKeyboardButton("Edit ${game.shortName}", callbackData = "bf:game_edit:${bot.id}:${game.shortName}"),
                InlineKeyboardButton("Delete ${game.shortName}", callbackData = "bf:game_del:${bot.id}:${game.shortName}")
            )
        }
        val rows = gameButtons + listOf(
            listOf(InlineKeyboardButton("+ New Game", callbackData = "bf:game_new:${bot.id}")),
            listOf(InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:${bot.id}"))
        )
        sendInlineReply("Games for @${bot.id}:\n\n$listText", rows, chatId, repository, messageIdToEdit)
    }

    private suspend fun sendEditGameMenu(
        bot: CustomBot,
        shortName: String,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        val game = bot.games.find { it.shortName.equals(shortName, ignoreCase = true) }
        if (game == null) {
            states[chatId] = BotFatherState.ManagingGames(bot.id)
            sendGamesMenu(bot, chatId, repository, messageIdToEdit)
            return
        }
        val msg = "Game: ${game.title} (${game.shortName})\nDescription: ${game.description.ifBlank { "none" }}\nURL: ${game.gameUrl.ifBlank { "not set" }}"
        val rows = listOf(
            listOf(
                InlineKeyboardButton("Edit Title", callbackData = "bf:game_field:${bot.id}:${game.shortName}:title"),
                InlineKeyboardButton("Edit Desc", callbackData = "bf:game_field:${bot.id}:${game.shortName}:desc")
            ),
            listOf(
                InlineKeyboardButton("Edit Photo", callbackData = "bf:game_field:${bot.id}:${game.shortName}:photo"),
                InlineKeyboardButton("Edit URL", callbackData = "bf:game_field:${bot.id}:${game.shortName}:url")
            ),
            listOf(
                InlineKeyboardButton("Delete Game", callbackData = "bf:game_del:${bot.id}:${game.shortName}")
            ),
            listOf(InlineKeyboardButton("« Back to Games", callbackData = "bf:games:${bot.id}"))
        )
        sendInlineReply(msg, rows, chatId, repository, messageIdToEdit)
    }

    private suspend fun startNewAppFlow(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        pendingAppDrafts.remove(chatId)
        states[chatId] = BotFatherState.WaitingForAppUrl(bot.id)
        sendInlineReply(
            text = "OK. Please enter the URL for the new Web App (must start with https://):",
            rows = listOf(listOf(InlineKeyboardButton("Cancel", callbackData = "bf:cancel"))),
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private suspend fun startNewGameFlow(
        bot: CustomBot,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        pendingGameDrafts.remove(chatId)
        states[chatId] = BotFatherState.WaitingForGameTitle(bot.id)
        sendInlineReply(
            text = "Alright, a new game. Please send me the title for your game:",
            rows = listOf(listOf(InlineKeyboardButton("Cancel", callbackData = "bf:cancel"))),
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private suspend fun promptEditName(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        states[chatId] = BotFatherState.WaitingForEditName(bot.id)
        sendInlineReply("OK. Send me the new name for @${bot.id}.", emptyList(), chatId, repository, messageIdToEdit)
    }

    private suspend fun promptEditAbout(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        states[chatId] = BotFatherState.WaitingForEditAbout(bot.id)
        sendInlineReply("OK. Send me the new 'About' text (up to 120 chars), or /empty to clear.", emptyList(), chatId, repository, messageIdToEdit)
    }

    private suspend fun promptEditDescription(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        states[chatId] = BotFatherState.WaitingForEditDescription(bot.id)
        sendInlineReply("OK. Send me the new description for @${bot.id}, or /empty to clear.", emptyList(), chatId, repository, messageIdToEdit)
    }

    private suspend fun promptEditDescriptionPicture(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        states[chatId] = BotFatherState.WaitingForEditDescriptionPicture(bot.id)
        sendInlineReply("OK. Send me the new description picture URL/URI, or /empty to remove.", emptyList(), chatId, repository, messageIdToEdit)
    }

    private suspend fun promptEditBotpic(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        states[chatId] = BotFatherState.WaitingForEditBotpic(bot.id)
        sendInlineReply("OK. Send me the new profile photo URL/URI for @${bot.id}, or /empty to remove.", emptyList(), chatId, repository, messageIdToEdit)
    }

    private suspend fun promptEditCommands(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        states[chatId] = BotFatherState.WaitingForEditCommands(bot.id)
        sendInlineReply(
            "OK. Send me a list of commands for @${bot.id} in the format:\n\ncommand1 - Description\ncommand2 - Another description\n\nSend /empty to clear.",
            emptyList(),
            chatId,
            repository,
            messageIdToEdit
        )
    }

    private suspend fun promptEditPrivacyPolicy(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        states[chatId] = BotFatherState.WaitingForEditPrivacyPolicy(bot.id)
        sendInlineReply(
            "OK. Send me the HTTPS URL of your bot's Privacy Policy (e.g. https://example.com/privacy), or /empty to clear:",
            emptyList(),
            chatId,
            repository,
            messageIdToEdit
        )
    }

    private suspend fun promptDomain(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        states[chatId] = BotFatherState.WaitingForDomain(bot.id)
        sendInlineReply(
            "Send me the domain name for @${bot.id} (e.g. example.com), or /empty to clear:",
            listOf(listOf(InlineKeyboardButton("« Back to Settings", callbackData = "bf:settings:${bot.id}"))),
            chatId,
            repository,
            messageIdToEdit
        )
    }

    private suspend fun promptWebhookUrl(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        states[chatId] = BotFatherState.WaitingForWebhookUrl(bot.id)
        sendInlineReply(
            "Send me the new HTTPS Webhook URL for @${bot.id}, or /empty to clear:",
            listOf(listOf(InlineKeyboardButton("« Back to Settings", callbackData = "bf:settings:${bot.id}"))),
            chatId,
            repository,
            messageIdToEdit
        )
    }

    private suspend fun promptMenuButtonUrl(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        states[chatId] = BotFatherState.WaitingForMenuButtonUrl(bot.id)
        sendInlineReply(
            "Send me the HTTPS URL for @${bot.id}'s Menu Button, or press Reset to restore default Commands button:",
            listOf(
                listOf(InlineKeyboardButton("Reset to default", callbackData = "bf:menu_reset:${bot.id}")),
                listOf(InlineKeyboardButton("« Back to Settings", callbackData = "bf:settings:${bot.id}"))
            ),
            chatId,
            repository,
            messageIdToEdit
        )
    }

    private suspend fun sendDeleteConfirmation(bot: CustomBot, chatId: String, repository: MessengerRepository, messageIdToEdit: String?) {
        sendInlineReply(
            text = "Are you sure you want to delete ${bot.name} (@${bot.id})?\n\nThis will permanently invalidate its API token and remove the bot.",
            rows = listOf(
                listOf(InlineKeyboardButton("Yes, delete the bot", callbackData = "bf:delete_confirm:${bot.id}")),
                listOf(InlineKeyboardButton("Nope, nevermind", callbackData = "bf:bot:${bot.id}"))
            ),
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private suspend fun sendBackToBotReply(
        text: String,
        botId: String,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        sendInlineReply(
            text = text,
            rows = listOf(
                listOf(
                    InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:$botId"),
                    InlineKeyboardButton("« Back to Bot List", callbackData = "bf:mybots")
                )
            ),
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private suspend fun sendBackToSettingsReply(
        text: String,
        botId: String,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String?
    ) {
        sendInlineReply(
            text = text,
            rows = listOf(
                listOf(
                    InlineKeyboardButton("« Back to Settings", callbackData = "bf:settings:$botId"),
                    InlineKeyboardButton("« Back to Bot", callbackData = "bf:bot:$botId")
                )
            ),
            chatId = chatId,
            repository = repository,
            messageIdToEdit = messageIdToEdit
        )
    }

    private fun getCustomBotsList(): List<CustomBot> {
        return BotRegistry.getCustomBots().filterIsInstance<CustomBot>().sortedBy { it.id.lowercase() }
    }

    private fun findCustomBot(rawIdentifier: String): CustomBot? {
        val cleaned = rawIdentifier.removePrefix("@").trim()
        return BotRegistry.getCustomBots()
            .filterIsInstance<CustomBot>()
            .find { it.id.equals(cleaned, ignoreCase = true) }
    }

    private fun syncBotProfileBackground(bot: CustomBot) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val token = bot.oauthToken ?: return@launch
                BotApiClient.syncBotProfileWithBackoff(
                    token = token,
                    name = bot.name,
                    description = bot.description,
                    about = bot.about,
                    botPicUrl = bot.botPicUri
                )
            } catch (e: Exception) {
                Log.w("BotFather", "Profile background sync skipped: ${e.message}")
            }
        }
    }

    private suspend fun sendInlineReply(
        text: String,
        rows: List<List<InlineKeyboardButton>>,
        chatId: String,
        repository: MessengerRepository,
        messageIdToEdit: String? = null
    ) {
        val sanitizedText = MessageSanitizer.sanitize(text)
        val buttonsJson = if (rows.isNotEmpty()) {
            BotApiMoshi.moshi
                .adapter(InlineKeyboardMarkup::class.java)
                .toJson(InlineKeyboardMarkup(rows))
        } else {
            null
        }

        if (messageIdToEdit != null) {
            val existingMsg = repository.getDecryptedMessageById(messageIdToEdit)
            if (existingMsg != null) {
                repository.updateMessageEncrypted(
                    existingMsg.copy(
                        text = sanitizedText,
                        buttonsData = buttonsJson
                    )
                )
                return
            }
        }

        val replyMsg = Message(
            id = UUID.randomUUID().toString(),
            chatId = chatId,
            senderId = "bot_$id",
            text = sanitizedText,
            buttonsData = buttonsJson,
            timestamp = System.currentTimeMillis()
        )
        repository.insertMessageAndUpdateChat(replyMsg, sanitizedText, name)
    }
}
