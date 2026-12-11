package com.example.ui.bot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.botapi.CustomBot

sealed interface InlineBotComposerState {
    data class BotAutocomplete(
        val prefix: String,
        val bots: List<CustomBot>
    ) : InlineBotComposerState

    data class BotQueryResults(
        val bot: CustomBot,
        val query: String
    ) : InlineBotComposerState
}

data class InlineBotResultCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val messageBody: String,
    val isMiniApp: Boolean = false
)

fun resolveInlineBotComposerState(
    inputText: String,
    inlineBots: List<CustomBot>
): InlineBotComposerState? {
    val trimmed = inputText.trimStart()
    if (!trimmed.startsWith("@") || inlineBots.isEmpty()) return null
    if (trimmed.startsWith("@sounds", ignoreCase = true) &&
        (trimmed.length == 7 || trimmed.getOrNull(7)?.isWhitespace() == true)
    ) {
        return null
    }

    val firstSpace = trimmed.indexOfFirst { it.isWhitespace() }
    if (firstSpace < 0) {
        val mentionPrefix = trimmed.removePrefix("@").lowercase()
        val matching = inlineBots.filter { bot ->
            if (mentionPrefix.isEmpty()) true
            else {
                val usernames = bot.getOrderedUsernames().map { it.username.removePrefix("@").lowercase() } +
                    bot.id.lowercase() + bot.name.lowercase()
                usernames.any { it.startsWith(mentionPrefix) }
            }
        }
        return if (matching.isNotEmpty()) {
            InlineBotComposerState.BotAutocomplete(mentionPrefix, matching)
        } else null
    }

    val handle = trimmed.substring(1, firstSpace).lowercase()
    val matchedBot = inlineBots.firstOrNull { bot ->
        val usernames = bot.getOrderedUsernames().map { it.username.removePrefix("@").lowercase() } +
            bot.id.lowercase()
        handle in usernames
    } ?: return null

    val query = trimmed.substring(firstSpace + 1).trimStart()
    return InlineBotComposerState.BotQueryResults(matchedBot, query)
}

@Composable
fun InlineBotQueryPopup(
    state: InlineBotComposerState,
    onPickBotHandle: (String) -> Unit,
    onSelectResult: (bot: CustomBot, card: InlineBotResultCard) -> Unit,
    hasLocationPermission: Boolean = false,
    onRequestLocationPermission: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF1A1B22).copy(alpha = 0.96f),
        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
        shadowElevation = 12.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .heightIn(max = 280.dp)
            .testTag("inline_bot_query_popup")
    ) {
        when (state) {
            is InlineBotComposerState.BotAutocomplete -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.SmartToy,
                                contentDescription = "Inline-боты",
                                tint = BfSettingLinkBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Inline-боты",
                                color = BfSettingLinkBlue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Выберите бота",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 11.5.sp
                        )
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(state.bots, key = { it.id }) { bot ->
                            val handle = bot.getPrimaryUsername()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable { onPickBotHandle(handle) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                                    .testTag("inline_bot_pick_${bot.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BfBotAvatarBadge(bot = bot, size = 34.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${bot.localizedName()} (@$handle)",
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = bot.inlinePlaceholder?.takeIf { it.isNotBlank() }
                                            ?: bot.localizedDescription().ifBlank { "Нажмите, чтобы ввести inline-запрос" },
                                        color = Color.White.copy(alpha = 0.6f),
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is InlineBotComposerState.BotQueryResults -> {
                val bot = state.bot
                val query = state.query
                val handle = bot.getPrimaryUsername()
                val cards = remember(bot.id, query, bot.extendedConfigJson) {
                    buildInlineResultsForBot(bot, query)
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BfBotAvatarBadge(bot = bot, size = 20.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "@$handle",
                                color = BfSettingLinkBlue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            modifier = Modifier.weight(1f, fill = false).padding(start = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (bot.isInlineGeoEnabled) {
                                Icon(
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = if (hasLocationPermission) "Геолокация активна" else "Требуется геолокация",
                                    tint = if (hasLocationPermission) BfPalette.Green else BfSettingCoralOff,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                text = if (query.isBlank()) {
                                    bot.inlinePlaceholder?.takeIf { it.isNotBlank() } ?: "Введите запрос..."
                                } else {
                                    "Запрос: $query"
                                },
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (bot.isInlineGeoEnabled && !hasLocationPermission && onRequestLocationPermission != null) {
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onRequestLocationPermission() }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("inline_geo_request_btn"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = null,
                                    tint = BfSettingLinkBlue,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Разрешить передачу геолокации боту @$handle",
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontSize = 12.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Разрешить",
                                color = BfSettingLinkBlue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        items(cards, key = { it.id }) { card ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable { onSelectResult(bot, card) }
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                                    .testTag("inline_result_${card.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (card.isMiniApp) Icons.Filled.Apps else Icons.AutoMirrored.Filled.Send,
                                    contentDescription = card.title,
                                    tint = BfSettingLinkBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = card.title,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = card.subtitle,
                                        color = Color.White.copy(alpha = 0.62f),
                                        fontSize = 12.sp,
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
    }
}

private fun buildInlineResultsForBot(bot: CustomBot, query: String): List<InlineBotResultCard> {
    val results = mutableListOf<InlineBotResultCard>()
    val cleanQuery = query.trim()
    val handle = bot.getPrimaryUsername()

    if (cleanQuery.isNotEmpty()) {
        results.add(
            InlineBotResultCard(
                id = "query_direct",
                title = "Отправить: «$cleanQuery»",
                subtitle = "Ответ от ${bot.localizedName()} (@$handle)",
                messageBody = "🤖 ${bot.localizedName()}: $cleanQuery"
            )
        )
    } else {
        results.add(
            InlineBotResultCard(
                id = "bot_card",
                title = bot.localizedName(),
                subtitle = bot.localizedDescription().ifBlank { "Отправить карточку бота в чат" },
                messageBody = buildString {
                    append("🤖 ${bot.localizedName()} (@$handle)")
                    val desc = bot.localizedDescription()
                    if (desc.isNotBlank()) append("\n$desc")
                }
            )
        )
    }

    val matchingCommands = bot.getCommandsForLanguage("").filter {
        cleanQuery.isEmpty() ||
            it.command.contains(cleanQuery, ignoreCase = true) ||
            it.description.contains(cleanQuery, ignoreCase = true)
    }.take(4)

    matchingCommands.forEach { cmd ->
        val body = if (cmd.customReply.isNotBlank()) {
            cmd.customReply
                .replace("{bot}", bot.name)
                .replace("{username}", "@$handle")
                .replace("{args}", cleanQuery)
        } else {
            "/${cmd.command.removePrefix("/")} — ${cmd.description}"
        }
        results.add(
            InlineBotResultCard(
                id = "cmd_${cmd.command.removePrefix("/")}",
                title = "/${cmd.command.removePrefix("/")}",
                subtitle = cmd.description,
                messageBody = body
            )
        )
    }

    val appUrl = bot.primaryMiniAppForProfile() ?: bot.miniAppMenuButtonForChat()?.url
    if (appUrl != null) {
        results.add(
            InlineBotResultCard(
                id = "mini_app",
                title = bot.miniAppTitle?.takeIf { it.isNotBlank() } ?: "Открыть Mini App",
                subtitle = "Запустить приложение бота @$handle",
                messageBody = "🚀 ${bot.localizedName()} — Мини-приложение\n$appUrl",
                isMiniApp = true
            )
        )
    }

    return results
}
