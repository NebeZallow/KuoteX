package com.example.ui.bot

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WebAsset
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.CustomBot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.cos
import kotlin.math.sin

object BotCommandDispatchBus {
    private val _pendingCommand = MutableStateFlow<Pair<String, String>?>(null)
    val pendingCommand: StateFlow<Pair<String, String>?> = _pendingCommand.asStateFlow()

    fun dispatch(chatId: String, command: String) {
        _pendingCommand.value = chatId to command
    }

    fun clear() {
        _pendingCommand.value = null
    }
}

@Composable
fun BotFatherAvatar(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f

            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF19376D), Color(0xFF0B1F42), Color(0xFF2374E1)),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )
            drawCircle(
                color = Color(0xFF64B5F6).copy(alpha = 0.25f),
                radius = (w / 2f) * 0.90f,
                style = Stroke(width = w * 0.03f)
            )

            // Stylized top-hat silhouette
            val brimWidth = w * 0.50f
            val brimHeight = h * 0.07f
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(cx - brimWidth / 2f, cy - h * 0.14f),
                size = Size(brimWidth, brimHeight),
                cornerRadius = CornerRadius(brimHeight / 2f, brimHeight / 2f)
            )
            val crownWidth = w * 0.34f
            val crownHeight = h * 0.20f
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(cx - crownWidth / 2f, cy - h * 0.33f),
                size = Size(crownWidth, crownHeight),
                cornerRadius = CornerRadius(w * 0.04f, w * 0.04f)
            )
            // Hat band
            drawRect(
                color = Color(0xFF2AABEE),
                topLeft = Offset(cx - crownWidth / 2f, cy - h * 0.18f),
                size = Size(crownWidth, h * 0.04f)
            )

            // Robot visor head
            val headW = w * 0.44f
            val headH = h * 0.28f
            drawRoundRect(
                color = Color(0xFFEAF6FF),
                topLeft = Offset(cx - headW / 2f, cy - h * 0.04f),
                size = Size(headW, headH),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
            )

            // Glowing eyes
            val eyeRadius = w * 0.045f
            drawCircle(
                color = Color(0xFF1E88E5),
                radius = eyeRadius,
                center = Offset(cx - headW * 0.22f, cy + h * 0.09f)
            )
            drawCircle(
                color = Color(0xFF1E88E5),
                radius = eyeRadius,
                center = Offset(cx + headW * 0.22f, cy + h * 0.09f)
            )

            // Classic moustache curve
            val moustache = Path().apply {
                moveTo(cx, cy + h * 0.22f)
                quadraticTo(cx - w * 0.10f, cy + h * 0.17f, cx - w * 0.18f, cy + h * 0.25f)
                moveTo(cx, cy + h * 0.22f)
                quadraticTo(cx + w * 0.10f, cy + h * 0.17f, cx + w * 0.18f, cy + h * 0.25f)
            }
            drawPath(
                path = moustache,
                color = Color.White,
                style = Stroke(width = w * 0.045f, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun TelegramVerifiedBadge(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp
) {
    Canvas(
        modifier = modifier
            .size(size)
            .testTag("telegram_verified_badge")
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val outerR = w * 0.48f
        val innerR = w * 0.37f
        val points = 16
        val rosette = Path()
        for (i in 0 until points) {
            val angle = (i * 2.0 * Math.PI / points) - Math.PI / 2.0
            val r = if (i % 2 == 0) outerR else innerR
            val x = cx + (r * cos(angle)).toFloat()
            val y = cy + (r * sin(angle)).toFloat()
            if (i == 0) rosette.moveTo(x, y) else rosette.lineTo(x, y)
        }
        rosette.close()

        drawPath(path = rosette, color = Color(0xFF3390EC))

        val checkPath = Path().apply {
            moveTo(cx - w * 0.20f, cy + h * 0.02f)
            lineTo(cx - w * 0.05f, cy + h * 0.16f)
            lineTo(cx + w * 0.22f, cy - h * 0.14f)
        }
        drawPath(
            path = checkPath,
            color = Color.White,
            style = Stroke(
                width = w * 0.12f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
fun BotFormattedMessageText(
    text: String,
    textColor: Color,
    linkColor: Color,
    isMe: Boolean,
    onCommandClick: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tokenHighlightBg = if (isMe) Color.White.copy(alpha = 0.18f) else Color(0xFF1F2C3E)

    val annotated = remember(text, textColor, linkColor, tokenHighlightBg) {
        buildAnnotatedString {
            append(text)
            val pattern = Regex(
                """(\d{6,14}:[A-Za-z0-9_-]{20,})|(https?://[^\s]+)|(\bt\.me/[A-Za-z0-9_/?=&-]+)|(/(?:start|help|newbot|mybots|setname|setdescription|setabouttext|setuserpic|setdescriptionpic|setcommands|setprivacypolicy|deletebot|token|revoke|setinline|setinlinegeo|setinlinefeedback|setjoingroups|setprivacy|setdomain|setmenubutton|myapps|newapp|listapps|editapp|deleteapp|mygames|newgame|listgames|editgame|deletegame|empty|cancel|[a-z0-9_]{1,32}))|(@[A-Za-z][A-Za-z0-9_]{3,31})"""
            )
            pattern.findAll(text).forEach { match ->
                val start = match.range.first
                val end = match.range.last + 1
                val value = match.value
                when {
                    match.groups[1] != null -> {
                        addStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = tokenHighlightBg,
                                color = Color(0xFF81D4FA),
                                fontWeight = FontWeight.Medium
                            ),
                            start,
                            end
                        )
                        addStringAnnotation("TOKEN", value, start, end)
                    }
                    match.groups[2] != null || match.groups[3] != null -> {
                        addStyle(
                            SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline
                            ),
                            start,
                            end
                        )
                        addStringAnnotation("URL", value, start, end)
                    }
                    match.groups[4] != null -> {
                        addStyle(
                            SpanStyle(
                                color = linkColor,
                                fontWeight = FontWeight.Medium
                            ),
                            start,
                            end
                        )
                        addStringAnnotation("CMD", value, start, end)
                    }
                    match.groups[5] != null -> {
                        addStyle(
                            SpanStyle(
                                color = linkColor,
                                fontWeight = FontWeight.Medium
                            ),
                            start,
                            end
                        )
                        addStringAnnotation("MENTION", value, start, end)
                    }
                }
            }
        }
    }

    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    Text(
        text = annotated,
        color = textColor,
        onTextLayout = { layoutResult = it },
        modifier = modifier.pointerInput(annotated) {
            detectTapGestures { offset ->
                val layout = layoutResult ?: return@detectTapGestures
                val pos = layout.getOffsetForPosition(offset)
                val annotation = annotated.getStringAnnotations(pos, pos).firstOrNull()
                if (annotation != null) {
                    when (annotation.tag) {
                        "CMD" -> onCommandClick(annotation.item)
                        "MENTION" -> onLinkClick("https://t.me/${annotation.item.removePrefix("@")}")
                        "URL" -> {
                            val url = if (annotation.item.startsWith("http")) {
                                annotation.item
                            } else {
                                "https://${annotation.item}"
                            }
                            onLinkClick(url)
                        }
                        "TOKEN" -> {
                            clipboard.setText(AnnotatedString(annotation.item))
                            Toast.makeText(context, "API токен скопирован", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotFatherStudioSheet(
    onDismiss: () -> Unit,
    onExecuteCommand: (String) -> Unit,
    onOpenBotChat: (String) -> Unit,
    onOpenMiniApp: (botId: String, url: String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val botsVersion by BotRegistry.botsVersion.collectAsStateWithLifecycle()
    val customBots = remember(botsVersion) {
        BotRegistry.getCustomBots().filterIsInstance<CustomBot>().sortedBy { it.id.lowercase() }
    }
    var selectedBotId by remember(customBots) { mutableStateOf(customBots.firstOrNull()?.id) }
    val selectedBot = customBots.find { it.id == selectedBotId } ?: customBots.firstOrNull()
    var showTokenPlaintext by remember(selectedBot?.id) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF171D28),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        modifier = Modifier.fillMaxHeight(0.88f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotFatherAvatar(size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "BotFather Studio",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Spacer(Modifier.width(5.dp))
                            TelegramVerifiedBadge(size = 16.dp)
                        }
                        Text(
                            text = "Управление ботами, Mini Apps и играми",
                            color = Color(0xFF8DA2BA),
                            fontSize = 12.sp
                        )
                    }
                }
                Button(
                    onClick = {
                        onDismiss()
                        onExecuteCommand("/newbot")
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2AABEE)),
                    modifier = Modifier.testTag("studio_new_bot_btn")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Создать", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(14.dp))

            if (customBots.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF202938),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SmartToy,
                            contentDescription = null,
                            tint = Color(0xFF64B5F6),
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "У вас пока нет созданных ботов",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Нажмите «Создать бота», чтобы запустить мастер /newbot по стандарту Telegram.",
                            color = Color(0xFF8DA2BA),
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = {
                                onDismiss()
                                onExecuteCommand("/newbot")
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2AABEE)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Создать бота (/newbot)")
                        }
                    }
                }
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(customBots, key = { it.id }) { bot ->
                        FilterChip(
                            selected = selectedBot?.id == bot.id,
                            onClick = { selectedBotId = bot.id },
                            label = { Text("@${bot.id}", maxLines = 1) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (selectedBot != null) {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Identity & Token card
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF202938),
                                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = selectedBot.name,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 16.sp
                                            )
                                            Text(
                                                text = "@${selectedBot.id} • ID ${if (selectedBot.numericId > 0) selectedBot.numericId else "—"}",
                                                color = Color(0xFF64B5F6),
                                                fontSize = 12.sp
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                onDismiss()
                                                onOpenBotChat(selectedBot.id)
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text("Чат", fontSize = 12.sp)
                                        }
                                    }

                                    Spacer(Modifier.height(10.dp))
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                    Spacer(Modifier.height(10.dp))

                                    val rawToken = selectedBot.oauthToken.orEmpty()
                                    val displayToken = if (rawToken.isBlank()) {
                                        "Не выпущен"
                                    } else if (showTokenPlaintext) {
                                        rawToken
                                    } else {
                                        rawToken.take(12) + "••••••••••••"
                                    }
                                    Text(
                                        text = "HTTP Bot API Token",
                                        color = Color(0xFF8DA2BA),
                                        fontSize = 11.sp
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = displayToken,
                                            color = Color.White,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = { showTokenPlaintext = !showTokenPlaintext }) {
                                            Icon(
                                                imageVector = if (showTokenPlaintext) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = "Показать токен",
                                                tint = Color(0xFF8DA2BA)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                if (rawToken.isNotBlank()) {
                                                    clipboard.setText(AnnotatedString(rawToken))
                                                    Toast.makeText(context, "Токен скопирован", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = "Копировать", tint = Color(0xFF64B5F6))
                                        }
                                        IconButton(
                                            onClick = {
                                                onDismiss()
                                                onExecuteCommand("bf:revoke:${selectedBot.id}")
                                            }
                                        ) {
                                            Icon(Icons.Filled.Refresh, contentDescription = "Отозвать токен", tint = Color(0xFFFFB74D))
                                        }
                                    }
                                }
                            }
                        }

                        // Toggles card
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF202938),
                                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "Настройки режима Telegram API",
                                        color = Color(0xFF64B5F6),
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    StudioSwitchRow(
                                        title = "Inline Mode (@${selectedBot.id} query)",
                                        checked = selectedBot.isInlineEnabled,
                                        onCheckedChange = { enabled ->
                                            BotRegistry.updateCustomBot(selectedBot.id) { it.isInlineEnabled = enabled }
                                        }
                                    )
                                    StudioSwitchRow(
                                        title = "Добавление в группы",
                                        checked = selectedBot.allowGroups,
                                        onCheckedChange = { enabled ->
                                            BotRegistry.updateCustomBot(selectedBot.id) { it.allowGroups = enabled }
                                        }
                                    )
                                    StudioSwitchRow(
                                        title = "Group Privacy Mode",
                                        checked = selectedBot.privacyModeEnabled,
                                        onCheckedChange = { enabled ->
                                            BotRegistry.updateCustomBot(selectedBot.id) { it.privacyModeEnabled = enabled }
                                        }
                                    )
                                    StudioSwitchRow(
                                        title = "Telegram Business Mode",
                                        checked = selectedBot.businessModeEnabled,
                                        onCheckedChange = { enabled ->
                                            BotRegistry.updateCustomBot(selectedBot.id) { it.businessModeEnabled = enabled }
                                        }
                                    )
                                }
                            }
                        }

                        // Web Apps & Games card
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF202938),
                                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.WebAsset, contentDescription = null, tint = Color(0xFF64B5F6), modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Web Apps (${selectedBot.webApps.size})", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        }
                                        Text(
                                            text = "+ Добавить",
                                            color = Color(0xFF2AABEE),
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            modifier = Modifier.clickable {
                                                onDismiss()
                                                onExecuteCommand("bf:app_new:${selectedBot.id}")
                                            }
                                        )
                                    }
                                    selectedBot.webApps.forEach { app ->
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF171E2A))
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(app.title, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                                Text("t.me/${selectedBot.id}/${app.shortName}", color = Color(0xFF8DA2BA), fontSize = 11.sp)
                                            }
                                            IconButton(onClick = {
                                                onDismiss()
                                                onOpenMiniApp(selectedBot.id, app.url)
                                            }) {
                                                Icon(Icons.Filled.OpenInNew, contentDescription = "Открыть Web App", tint = Color(0xFF64B5F6))
                                            }
                                        }
                                    }

                                    Spacer(Modifier.height(12.dp))
                                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                    Spacer(Modifier.height(10.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.SportsEsports, contentDescription = null, tint = Color(0xFFA78BFA), modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("HTML5 Games (${selectedBot.games.size})", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        }
                                        Text(
                                            text = "+ Добавить",
                                            color = Color(0xFF2AABEE),
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            modifier = Modifier.clickable {
                                                onDismiss()
                                                onExecuteCommand("bf:game_new:${selectedBot.id}")
                                            }
                                        )
                                    }
                                    selectedBot.games.forEach { game ->
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "• ${game.title} (${game.shortName})",
                                            color = Color(0xFFD1D5DB),
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }

                        // Quick BotFather actions
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF202938),
                                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Terminal, contentDescription = null, tint = Color(0xFF64B5F6), modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Быстрые действия BotFather", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    }
                                    val quickActions = listOf(
                                        "Изменить имя" to "bf:edit_name:${selectedBot.id}",
                                        "Изменить команды" to "bf:edit_cmds:${selectedBot.id}",
                                        "Privacy Policy URL" to "bf:edit_privacy_policy:${selectedBot.id}",
                                        "Menu Button" to "bf:set_menu:${selectedBot.id}",
                                        "Привязать домен" to "bf:set_domain:${selectedBot.id}",
                                        "Удалить бота" to "bf:delete:${selectedBot.id}"
                                    )
                                    quickActions.chunked(2).forEach { pair ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            pair.forEach { (label, callback) ->
                                                OutlinedButton(
                                                    onClick = {
                                                        onDismiss()
                                                        onExecuteCommand(callback)
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(10.dp),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                                ) {
                                                    Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
