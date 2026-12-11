package com.example.ui.bot

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import com.example.ui.botapi.ServerlessWaitlistManager

@Composable
fun BfBotDashboardScreen(
    bot: CustomBot,
    onNavigate: (BfRoute) -> Unit,
    onOpenBotChat: (String) -> Unit,
    onDeleteBotConfirmed: (CustomBot) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showToken by remember(bot.id) { mutableStateOf(false) }
    var showRevokeDialog by remember { mutableStateOf(false) }
    var deleteStep by remember { mutableIntStateOf(0) }
    val botsVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val ext = remember(bot.id, botsVersion, bot.extendedConfigJson) { bot.readExtendedConfig() }
    val inlineEnabled = remember(bot.id, botsVersion) { bot.isInlineEnabled }
    val gamesCount = remember(bot.id, botsVersion) { bot.games.size }
    val serverlessState by ServerlessWaitlistManager.state.collectAsStateWithLifecycle()
    val serverlessEntry = remember(bot.id, serverlessState) { serverlessState.entryFor(bot.id) }
    val isServerlessWaitlist = ext.serverlessConfig.waitlistRegistered || serverlessEntry != null
    val boundMiniAppTitle = serverlessEntry?.miniAppTitle?.takeIf { it.isNotBlank() }
        ?: ext.serverlessConfig.boundMiniAppTitle

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BfBotAvatarBadge(bot = bot, size = 56.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bot.name,
                        color = BfPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "@${bot.id}",
                        color = BfPalette.BlueLight,
                        fontSize = 13.sp
                    )
                }
                OutlinedButton(
                    onClick = { onOpenBotChat(bot.id) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BfPalette.Blue.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Чат", color = BfPalette.BlueLight, fontSize = 13.sp)
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("API Token")
                BfCard {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val rawToken = bot.oauthToken.orEmpty()
                        val display = when {
                            rawToken.isBlank() -> "Не выпущен"
                            showToken -> rawToken
                            else -> rawToken.take(10) + "••••••••••••••••••••"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = display,
                                color = BfPalette.TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(
                                    imageVector = if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = "Показать токен",
                                    tint = BfPalette.TextSecondary
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (rawToken.isNotBlank()) {
                                        clipboard.setText(AnnotatedString(rawToken))
                                        Toast.makeText(context, "Токен скопирован", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy", fontSize = 14.sp)
                            }
                            OutlinedButton(
                                onClick = { showRevokeDialog = true },
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BfPalette.Orange.copy(alpha = 0.5f))
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = BfPalette.Orange, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Revoke", color = BfPalette.Orange, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Settings")
                BfCard {
                    BfNavigationRow(Icons.Filled.Edit, BfPalette.BlueLight, "Edit Info", onClick = { onNavigate(BfRoute.EditInfo(bot.id)) })
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.Terminal,
                        BfPalette.Green,
                        "Commands",
                        trailingText = "${bot.countConfiguredCommands()}",
                        onClick = { onNavigate(BfRoute.Commands(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.Apps,
                        BfPalette.Blue,
                        "Mini Apps",
                        subtitle = "Внутренние Mini Apps, Menu Button и Launch Screen",
                        trailingText = "${bot.webApps.size}",
                        onClick = { onNavigate(BfRoute.MiniApps(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(Icons.Filled.Settings, BfPalette.TextSecondary, "Bot Settings", onClick = { onNavigate(BfRoute.BotSettings(bot.id)) })
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.Key,
                        BfPalette.Orange,
                        "Login Widget",
                        subtitle = "Redirect URIs, Mini App, Native Login",
                        trailingText = ext.oidcConfig.signingAlgorithm.ifBlank { "RS256" },
                        onClick = { onNavigate(BfRoute.LoginWidget(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.Cloud,
                        BfPalette.Purple,
                        "Serverless",
                        subtitle = when {
                            ext.serverlessEnabled && boundMiniAppTitle.isNotBlank() ->
                                "Активен • $boundMiniAppTitle"
                            isServerlessWaitlist && boundMiniAppTitle.isNotBlank() ->
                                "Заявка • $boundMiniAppTitle"
                            else -> "Облачные JS-функции для Mini Apps"
                        },
                        badgeText = "BETA",
                        trailingText = when {
                            ext.serverlessEnabled -> "On"
                            isServerlessWaitlist -> "Waitlist"
                            else -> "Off"
                        },
                        onClick = { onNavigate(BfRoute.Serverless(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.SportsEsports,
                        Color(0xFFA78BFA),
                        "Games",
                        subtitle = if (inlineEnabled) "HTML5-игры • Inline Mode On" else "Включите Inline Mode для игр",
                        trailingText = "$gamesCount",
                        onClick = { onNavigate(BfRoute.Games(bot.id)) }
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Monetization")
                BfCard {
                    BfNavigationRow(Icons.Filled.CreditCard, BfPalette.Green, "Payments", onClick = { onNavigate(BfRoute.Payments(bot.id)) })
                    BfDivider()
                    BfNavigationRow(
                        Icons.Filled.Star,
                        BfPalette.Orange,
                        "Telegram Stars",
                        trailingText = "${ext.starsBalance} ★",
                        onClick = { onNavigate(BfRoute.Stars(bot.id)) }
                    )
                }
                Text(
                    text = "Telegram Stars are designed for digital content and in-app items. If you want to sell physical goods, use Payments instead.",
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Actions")
                BfCard {
                    BfNavigationRow(
                        icon = Icons.Filled.SwapHoriz,
                        iconTint = BfPalette.BlueLight,
                        title = "Transfer Ownership",
                        onClick = { onNavigate(BfRoute.TransferOwnership(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Filled.Delete,
                        iconTint = BfPalette.Red,
                        title = "Delete Bot",
                        titleColor = BfPalette.Red,
                        onClick = { deleteStep = 1 }
                    )
                }
            }
        }
    }

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeDialog = false },
            containerColor = BfPalette.Card,
            title = { Text("Revoke Token?", color = BfPalette.TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Старый HTTP API токен перестанет работать сразу после перевыпуска.", color = BfPalette.TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    val numId = if (bot.numericId > 0) bot.numericId else BotFatherProtocol.generateBotId()
                    val nextToken = BotFatherProtocol.generateTelegramToken(numId)
                    BotRegistry.updateCustomBot(bot.id) {
                        it.numericId = numId
                        it.oauthToken = nextToken
                    }
                    showRevokeDialog = false
                    Toast.makeText(context, "Токен перевыпущен", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Revoke", color = BfPalette.Orange, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeDialog = false }) { Text("Cancel", color = BfPalette.TextSecondary) }
            }
        )
    }

    if (deleteStep == 1) {
        AlertDialog(
            onDismissRequest = { deleteStep = 0 },
            containerColor = BfPalette.Card,
            title = { Text("Delete @${bot.id}?", color = BfPalette.TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Удаление бота сотрёт его токен, Mini Apps и настройки. Это действие нельзя отменить.", color = BfPalette.TextSecondary) },
            confirmButton = {
                TextButton(onClick = { deleteStep = 2 }) {
                    Text("Delete", color = BfPalette.Red, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteStep = 0 }) { Text("Cancel", color = BfPalette.TextSecondary) }
            }
        )
    } else if (deleteStep == 2) {
        AlertDialog(
            onDismissRequest = { deleteStep = 0 },
            containerColor = BfPalette.Card,
            title = { Text("Final Confirmation", color = BfPalette.Red, fontWeight = FontWeight.Bold) },
            text = { Text("Вы абсолютно уверены, что хотите навсегда удалить ${bot.name} (@${bot.id})?", color = BfPalette.TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    deleteStep = 0
                    onDeleteBotConfirmed(bot)
                }) {
                    Text("Yes, Delete Bot", color = BfPalette.Red, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteStep = 0 }) { Text("Cancel", color = BfPalette.TextSecondary) }
            }
        )
    }
}
