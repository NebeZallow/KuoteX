package com.example.ui.bot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AddHome
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.botapi.CustomBot

sealed interface BfRoute {
    data object Home : BfRoute
    data object CreateBot : BfRoute
    data class BotDashboard(val botId: String) : BfRoute
    data class EditInfo(val botId: String) : BfRoute
    data class ChooseLanguage(val botId: String) : BfRoute
    data class EditUsername(val botId: String) : BfRoute
    data class AddPremiumUsername(val botId: String) : BfRoute
    data class Commands(val botId: String) : BfRoute
    data class ChooseCommandLanguage(val botId: String) : BfRoute
    data class EditCommand(val botId: String, val commandName: String? = null, val languageCode: String = "") : BfRoute
    data class MiniApps(val botId: String) : BfRoute
    data class MenuButtonEditor(val botId: String) : BfRoute
    data class MainAppEditor(val botId: String) : BfRoute
    data class DirectLinkEditor(val botId: String, val linkId: String? = null) : BfRoute
    data class InternalAppBuilder(val botId: String, val shortName: String? = null) : BfRoute
    data class LaunchScreenEditor(val botId: String) : BfRoute
    data class BotSettings(val botId: String) : BfRoute
    data class InlineModeSettings(val botId: String) : BfRoute
    data class LoginWidget(val botId: String) : BfRoute
    data class Serverless(val botId: String) : BfRoute
    data class Games(val botId: String) : BfRoute
    data class GameEditor(val botId: String, val shortName: String? = null) : BfRoute
    data class Payments(val botId: String) : BfRoute
    data class Stars(val botId: String) : BfRoute
    data class TransferOwnership(val botId: String) : BfRoute
}

object BfPalette {
    val Bg = Color(0xFF141A23)
    val Card = Color(0xFF1D2633)
    val InputBg = Color(0xFF1A222E)
    val HeaderPill = Color(0xFF212B3A)
    val Border = Color(0x14FFFFFF)
    val TextPrimary = Color(0xFFF3F6FA)
    val TextSecondary = Color(0xFF8C9EB4)
    val Blue = Color(0xFF3E88F7)
    val BlueLight = Color(0xFF5CA8FF)
    val Green = Color(0xFF24B47E)
    val Red = Color(0xFFEF5350)
    val Orange = Color(0xFFF59E0B)
    val Purple = Color(0xFF8B5CF6)
}

@Composable
fun MiniAppSquareOutlineIcon(
    tint: Color = Color.White,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.12f
        drawRoundRect(
            color = tint,
            topLeft = Offset(stroke, stroke),
            size = Size(w - stroke * 2f, h - stroke * 2f),
            cornerRadius = CornerRadius(w * 0.24f, w * 0.24f),
            style = Stroke(width = stroke)
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.26f, h * 0.56f),
            size = Size(w * 0.48f, h * 0.16f),
            cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
        )
    }
}

@Composable
fun BfTopBar(
    canGoBack: Boolean,
    selectedBot: CustomBot?,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onMinimize: () -> Unit,
    onOpenBotProfile: () -> Unit,
    onRefresh: () -> Unit,
    onCreateShortcut: () -> Unit,
    onShowTerms: () -> Unit,
    onShowReport: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = BfPalette.HeaderPill,
            modifier = Modifier
                .heightIn(min = 38.dp)
                .testTag(if (canGoBack) "bf_miniapp_back" else "bf_miniapp_close")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clickable { if (canGoBack) onBack() else onClose() }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Icon(
                    imageVector = if (canGoBack) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Close,
                    contentDescription = if (canGoBack) "Назад" else "Закрыть",
                    tint = BfPalette.TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (canGoBack) "Назад" else "Закрыть",
                    color = BfPalette.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1
                )
            }
        }

        if (canGoBack && selectedBot != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = BfPalette.HeaderPill.copy(alpha = 0.75f),
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .weight(1f, fill = false)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    BfBotAvatarBadge(bot = selectedBot, size = 20.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = selectedBot.name,
                        color = BfPalette.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        Box {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = BfPalette.HeaderPill
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onMinimize,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("bf_miniapp_minimize")
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Свернуть",
                            tint = BfPalette.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("bf_miniapp_more")
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "Меню",
                            tint = BfPalette.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = Color(0xFF1F2631),
                shape = RoundedCornerShape(14.dp)
            ) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.SmartToy,
                            contentDescription = null,
                            tint = BfPalette.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    text = {
                        Text(
                            text = "Показать бота",
                            color = BfPalette.TextPrimary,
                            fontSize = 15.sp
                        )
                    },
                    modifier = Modifier.testTag("bf_menu_show_bot"),
                    onClick = {
                        menuExpanded = false
                        scope.launch {
                            delay(100)
                            onOpenBotProfile()
                        }
                    }
                )
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = BfPalette.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    text = {
                        Text(
                            text = "Обновить страницу",
                            color = BfPalette.TextPrimary,
                            fontSize = 15.sp
                        )
                    },
                    modifier = Modifier.testTag("bf_menu_refresh"),
                    onClick = {
                        menuExpanded = false
                        onRefresh()
                    }
                )
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.AddHome,
                            contentDescription = null,
                            tint = BfPalette.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    text = {
                        Text(
                            text = "Создать ярлык",
                            color = BfPalette.TextPrimary,
                            fontSize = 15.sp
                        )
                    },
                    modifier = Modifier.testTag("bf_menu_create_shortcut"),
                    onClick = {
                        menuExpanded = false
                        onCreateShortcut()
                    }
                )
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Article,
                            contentDescription = null,
                            tint = BfPalette.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    text = {
                        Text(
                            text = "Условия использования",
                            color = BfPalette.TextPrimary,
                            fontSize = 15.sp
                        )
                    },
                    modifier = Modifier.testTag("bf_menu_terms"),
                    onClick = {
                        menuExpanded = false
                        scope.launch {
                            delay(100)
                            onShowTerms()
                        }
                    }
                )
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = BfPalette.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    text = {
                        Text(
                            text = "Пожаловаться",
                            color = BfPalette.TextPrimary,
                            fontSize = 15.sp
                        )
                    },
                    modifier = Modifier.testTag("bf_menu_report"),
                    onClick = {
                        menuExpanded = false
                        scope.launch {
                            delay(100)
                            onShowReport()
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun BfBotAvatarBadge(bot: CustomBot, size: Dp = 40.dp) {
    val avatarColors = remember(bot.id) {
        val palette = listOf(
            Color(0xFF4CAF50),
            Color(0xFF3E88F7),
            Color(0xFF8B5CF6),
            Color(0xFFF59E0B),
            Color(0xFFEC4899),
            Color(0xFF06B6D4)
        )
        palette[kotlin.math.abs(bot.id.hashCode()) % palette.size]
    }
    if (!bot.botPicUri.isNullOrBlank()) {
        AsyncImage(
            model = bot.botPicUri,
            contentDescription = bot.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(avatarColors),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = bot.name.firstOrNull()?.uppercase() ?: "B",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.44f).sp
            )
        }
    }
}

@Composable
fun BfSectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        color = BfPalette.TextPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp)
    )
}

@Composable
fun BfCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = BfPalette.Card,
        border = BorderStroke(0.75.dp, BfPalette.Border)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun BfDivider() {
    HorizontalDivider(
        color = Color.White.copy(alpha = 0.06f),
        thickness = 0.75.dp,
        modifier = Modifier.padding(horizontal = 14.dp)
    )
}

@Composable
fun BfNavigationRow(
    icon: ImageVector? = null,
    iconTint: Color = BfPalette.BlueLight,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    badgeText: String? = null,
    titleColor: Color = BfPalette.TextPrimary,
    flatIcon: Boolean = false,
    badgeContainerColor: Color = BfPalette.Blue.copy(alpha = 0.22f),
    badgeTextColor: Color = BfPalette.BlueLight,
    leadingIconContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            leadingIconContent != null -> {
                Box(
                    modifier = Modifier.size(if (flatIcon) 26.dp else 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    leadingIconContent()
                }
                Spacer(Modifier.width(if (flatIcon) 14.dp else 12.dp))
            }
            icon != null && flatIcon -> {
                Box(
                    modifier = Modifier.size(26.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
            }
            icon != null -> {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(iconTint.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(12.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = titleColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!badgeText.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeContainerColor
                    ) {
                        Text(
                            text = badgeText,
                            color = badgeTextColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = BfPalette.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                color = BfPalette.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = BfPalette.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun BfToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                color = BfPalette.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = BfPalette.TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = BfPalette.Blue,
                uncheckedThumbColor = Color(0xFFB0BEC5),
                uncheckedTrackColor = Color(0xFF2B3646)
            )
        )
    }
}

@Composable
fun BfOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    prefix: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = BfPalette.TextSecondary, fontSize = 12.sp) },
        placeholder = if (placeholder.isNotBlank()) {
            { Text(placeholder, color = BfPalette.TextSecondary.copy(alpha = 0.65f)) }
        } else null,
        prefix = prefix,
        singleLine = singleLine,
        minLines = minLines,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = BfPalette.TextPrimary,
            unfocusedTextColor = BfPalette.TextPrimary,
            focusedContainerColor = BfPalette.InputBg,
            unfocusedContainerColor = BfPalette.InputBg,
            focusedBorderColor = BfPalette.Blue,
            unfocusedBorderColor = BfPalette.Border,
            cursorColor = BfPalette.BlueLight
        ),
        modifier = modifier.fillMaxWidth()
    )
}

