package com.example.ui.bot

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.botapi.BotFatherProtocol
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import com.example.ui.botapi.ServerlessWaitlistManager
import kotlin.math.sin

private enum class BfMetallicButtonStyle { BLUE, RED }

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
    var showTokenInfoDialog by remember { mutableStateOf(false) }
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BfBotAvatarBadge(bot = bot, size = 76.dp)
                Spacer(Modifier.height(14.dp))
                Text(
                    text = bot.name,
                    color = BfPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "@${bot.getPrimaryUsername()}",
                    color = BfPalette.TextSecondary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val handle = "@${bot.getPrimaryUsername()}"
                            clipboard.setText(AnnotatedString(handle))
                            Toast.makeText(context, "$handle скопирован", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BfCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        val rawToken = bot.oauthToken.orEmpty()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF232D3B),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.06f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showToken = !showToken }
                                .testTag("bf_token_spoiler_pill")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.VpnKey,
                                    contentDescription = if (showToken) "Скрыть токен" else "Показать токен",
                                    tint = BfPalette.TextPrimary,
                                    modifier = Modifier
                                        .size(19.dp)
                                        .graphicsLayer { rotationZ = -35f }
                                )
                                Spacer(Modifier.width(12.dp))
                                if (showToken) {
                                    Text(
                                        text = rawToken.ifBlank { "Не выпущен" },
                                        color = BfPalette.TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    BfTokenSpoilerMask(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(20.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            BfMetallicActionButton(
                                text = "Copy",
                                style = BfMetallicButtonStyle.BLUE,
                                onClick = {
                                    if (rawToken.isNotBlank()) {
                                        clipboard.setText(AnnotatedString(rawToken))
                                        Toast.makeText(context, "Токен скопирован", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Токен ещё не выпущен", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("bf_token_copy_button")
                            )
                            BfMetallicActionButton(
                                text = "Revoke",
                                style = BfMetallicButtonStyle.RED,
                                onClick = { showRevokeDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("bf_token_revoke_button")
                            )
                        }
                    }
                }

                val tokenCaption = buildAnnotatedString {
                    append("Access the API using this token. Keep your token secure and store it safely, anyone can use it to control your bot. ")
                    withStyle(SpanStyle(color = BfPalette.BlueLight, fontWeight = FontWeight.Medium)) {
                        append("Read more >")
                    }
                }
                Text(
                    text = tokenCaption,
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showTokenInfoDialog = true }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Settings")
                BfCard {
                    BfNavigationRow(
                        icon = Icons.Outlined.Info,
                        iconTint = BfPalette.TextPrimary,
                        title = "Edit Info",
                        flatIcon = true,
                        onClick = { onNavigate(BfRoute.EditInfo(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        title = "Commands",
                        trailingText = "${bot.countConfiguredCommands()}".takeIf { bot.countConfiguredCommands() > 0 },
                        flatIcon = true,
                        leadingIconContent = { BfCommandsSlashOutlineIcon(BfPalette.TextPrimary) },
                        onClick = { onNavigate(BfRoute.Commands(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Outlined.GridView,
                        iconTint = BfPalette.TextPrimary,
                        title = "Mini Apps",
                        trailingText = "${bot.webApps.size}".takeIf { bot.webApps.isNotEmpty() },
                        flatIcon = true,
                        onClick = { onNavigate(BfRoute.MiniApps(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Outlined.SmartToy,
                        iconTint = BfPalette.TextPrimary,
                        title = "Bot Settings",
                        flatIcon = true,
                        onClick = { onNavigate(BfRoute.BotSettings(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Outlined.VpnKey,
                        iconTint = BfPalette.TextPrimary,
                        title = "Login Widget",
                        trailingText = ext.oidcConfig.signingAlgorithm.ifBlank { "RS256" },
                        flatIcon = true,
                        onClick = { onNavigate(BfRoute.LoginWidget(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Outlined.Cloud,
                        iconTint = BfPalette.TextPrimary,
                        title = "Serverless",
                        badgeText = "NEW",
                        badgeContainerColor = BfPalette.Blue,
                        badgeTextColor = Color.White,
                        trailingText = when {
                            ext.serverlessEnabled -> "On"
                            isServerlessWaitlist && boundMiniAppTitle.isNotBlank() -> boundMiniAppTitle
                            isServerlessWaitlist -> "Waitlist"
                            else -> null
                        },
                        flatIcon = true,
                        onClick = { onNavigate(BfRoute.Serverless(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Outlined.SportsEsports,
                        iconTint = BfPalette.TextPrimary,
                        title = "Games",
                        trailingText = when {
                            gamesCount > 0 -> "$gamesCount"
                            inlineEnabled -> "On"
                            else -> null
                        },
                        flatIcon = true,
                        onClick = { onNavigate(BfRoute.Games(bot.id)) }
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BfSectionHeader("Monetization")
                BfCard {
                    BfNavigationRow(
                        icon = Icons.Outlined.CreditCard,
                        iconTint = BfPalette.TextPrimary,
                        title = "Payments",
                        flatIcon = true,
                        onClick = { onNavigate(BfRoute.Payments(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Outlined.StarOutline,
                        iconTint = BfPalette.TextPrimary,
                        title = "Telegram Stars",
                        trailingText = "${ext.starsBalance} ★",
                        flatIcon = true,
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
                        icon = Icons.AutoMirrored.Outlined.Chat,
                        iconTint = BfPalette.BlueLight,
                        title = "Open Bot Chat",
                        flatIcon = true,
                        onClick = { onOpenBotChat(bot.id) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Outlined.SwapHoriz,
                        iconTint = BfPalette.TextPrimary,
                        title = "Transfer Ownership",
                        flatIcon = true,
                        onClick = { onNavigate(BfRoute.TransferOwnership(bot.id)) }
                    )
                    BfDivider()
                    BfNavigationRow(
                        icon = Icons.Outlined.Delete,
                        iconTint = BfPalette.Red,
                        title = "Delete Bot",
                        titleColor = BfPalette.Red,
                        flatIcon = true,
                        onClick = { deleteStep = 1 }
                    )
                }
            }
        }
    }

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeDialog = false },
            containerColor = Color(0xFF1F2732),
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Revoke API Token",
                    color = BfPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )
            },
            text = {
                Text(
                    text = "Do you want to revoke the API token?",
                    color = BfPalette.TextPrimary.copy(alpha = 0.9f),
                    fontSize = 15.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val numId = if (bot.numericId > 0) bot.numericId else BotFatherProtocol.generateBotId()
                        val nextToken = BotFatherProtocol.generateTelegramToken(numId)
                        BotRegistry.updateCustomBot(bot.id) {
                            it.numericId = numId
                            it.oauthToken = nextToken
                        }
                        showRevokeDialog = false
                        showToken = true
                        Toast.makeText(context, "API токен перевыпущен", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("bf_revoke_confirm_button")
                ) {
                    Text("Revoke", color = BfPalette.Red, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRevokeDialog = false },
                    modifier = Modifier.testTag("bf_revoke_cancel_button")
                ) {
                    Text("Отмена", color = BfPalette.BlueLight, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
            }
        )
    }

    if (showTokenInfoDialog) {
        AlertDialog(
            onDismissRequest = { showTokenInfoDialog = false },
            containerColor = Color(0xFF1F2732),
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Bot API Token",
                    color = BfPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp
                )
            },
            text = {
                Text(
                    text = "Токен используется для авторизации запросов к HTTP Bot API, вебхукам и проверке подписи Mini Apps. Нажмите на поле со звёздочками, чтобы показать или скрыть ключ, или выберите «Revoke» для мгновенного перевыпуска.",
                    color = BfPalette.TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showTokenInfoDialog = false }) {
                    Text("Понятно", color = BfPalette.BlueLight, fontWeight = FontWeight.SemiBold)
                }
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

@Composable
private fun BfMetallicActionButton(
    text: String,
    style: BfMetallicButtonStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = 100),
        label = "metallic_btn_scale"
    )

    val (gradientColors, glowColor, bottomRimColor) = remember(style) {
        when (style) {
            BfMetallicButtonStyle.BLUE -> Triple(
                listOf(
                    Color(0xFF1464BE),
                    Color(0xFF2889EA),
                    Color(0xFF56B7FF),
                    Color(0xFF237EE0),
                    Color(0xFF1256A8)
                ),
                Color(0xFF2B8DF2),
                Color(0xFF0A346B)
            )
            BfMetallicButtonStyle.RED -> Triple(
                listOf(
                    Color(0xFFB3382E),
                    Color(0xFFDF5549),
                    Color(0xFFF37D72),
                    Color(0xFFD0483D),
                    Color(0xFF9C2C24)
                ),
                Color(0xFFE3564B),
                Color(0xFF631711)
            )
        }
    }

    val shape = RoundedCornerShape(12.dp)
    val rimBorder = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.48f),
                Color.White.copy(alpha = 0.14f),
                Color.Black.copy(alpha = 0.32f)
            )
        )
    }

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .drawBehind {
                val radius = 12.dp.toPx()
                // Soft deep drop shadows for volumetric 3D lift
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.34f),
                    topLeft = Offset(0f, 5.dp.toPx()),
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(radius, radius)
                )
                drawRoundRect(
                    color = glowColor.copy(alpha = 0.24f),
                    topLeft = Offset(-1.dp.toPx(), 3.dp.toPx()),
                    size = Size(size.width + 2.dp.toPx(), size.height + 1.5.dp.toPx()),
                    cornerRadius = CornerRadius(radius + 1.dp.toPx(), radius + 1.dp.toPx())
                )
                drawRoundRect(
                    color = bottomRimColor.copy(alpha = 0.85f),
                    topLeft = Offset(0f, 2.5.dp.toPx()),
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(radius, radius)
                )
            }
            .shadow(
                elevation = if (isPressed) 4.dp else 10.dp,
                shape = shape,
                ambientColor = glowColor,
                spotColor = glowColor,
                clip = false
            )
            .clip(shape)
            .background(
                brush = Brush.linearGradient(
                    colors = gradientColors,
                    start = Offset(0f, 0f),
                    end = Offset(480f, 160f)
                )
            )
            .border(width = 0.85.dp, brush = rimBorder, shape = shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White),
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            // Anodized brushed-metal micro-grain texture lines
            val streakCount = 16
            for (i in 0 until streakCount) {
                val y = size.height * ((i + 0.5f) / streakCount)
                val seed = (i * 37 + 13) % 100
                val startX = size.width * ((seed % 28) / 100f)
                val endX = size.width * (1f - ((seed * 3) % 24) / 100f)
                val isHighlight = i % 2 == 0
                drawLine(
                    color = if (isHighlight) Color.White.copy(alpha = 0.085f) else Color.Black.copy(alpha = 0.075f),
                    start = Offset(startX, y),
                    end = Offset(endX, y),
                    strokeWidth = 0.8.dp.toPx()
                )
            }
            // Diagonal brushed metallic specular flare
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    start = Offset(size.width * 0.12f, 0f),
                    end = Offset(size.width * 0.68f, size.height)
                )
            )
            // Crisp top specular crest & bottom recessed metal edge
            drawLine(
                color = Color.White.copy(alpha = 0.42f),
                start = Offset(10.dp.toPx(), 1.dp.toPx()),
                end = Offset(size.width - 10.dp.toPx(), 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = Color.Black.copy(alpha = 0.28f),
                start = Offset(8.dp.toPx(), size.height - 1.dp.toPx()),
                end = Offset(size.width - 8.dp.toPx(), size.height - 1.dp.toPx()),
                strokeWidth = 1.5.dp.toPx()
            )
        }

        Text(
            text = text,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun BfTokenSpoilerMask(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "token_spoiler")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "token_spoiler_phase"
    )
    Canvas(modifier = modifier) {
        val cols = 42
        val rows = 3
        val stepX = size.width / cols
        val stepY = size.height / rows
        for (c in 0 until cols) {
            for (r in 0 until rows) {
                val hash = (c * 73 + r * 139 + 19) % 97
                if (hash % 5 == 0) continue
                val jitterX = ((hash % 9) - 4) * 0.08f * stepX
                val jitterY = (((hash / 3) % 7) - 3) * 0.10f * stepY
                val twinkle = 0.35f + 0.55f * ((sin(phase + hash * 0.4f) + 1f) * 0.5f)
                val radius = (0.85f + (hash % 3) * 0.35f).dp.toPx()
                drawCircle(
                    color = Color.White.copy(alpha = twinkle),
                    radius = radius,
                    center = Offset(
                        x = (c + 0.5f) * stepX + jitterX,
                        y = (r + 0.5f) * stepY + jitterY
                    )
                )
            }
        }
    }
}

@Composable
private fun BfCommandsSlashOutlineIcon(tint: Color) {
    Canvas(modifier = Modifier.size(21.dp)) {
        val stroke = 1.7.dp.toPx()
        val inset = stroke / 2f
        drawRoundRect(
            color = tint,
            topLeft = Offset(inset, inset),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(5.5.dp.toPx(), 5.5.dp.toPx()),
            style = Stroke(width = stroke)
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.58f, size.height * 0.28f),
            end = Offset(size.width * 0.42f, size.height * 0.72f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}
