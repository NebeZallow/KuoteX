package com.example.ui.botapi

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.botapi.InlineKeyboardMarkup

@Composable
fun InlineKeyboardRenderer(
    markup: InlineKeyboardMarkup,
    onCallbackQuery: (String) -> Unit,
    onOpenUrl: ((String) -> Unit)? = null,
    onSwitchInline: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        markup.inlineKeyboard.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                row.forEach { button ->
                    val webAppUrl = button.webApp?.url?.takeIf { it.isNotBlank() }
                    val hasWebApp = webAppUrl != null
                    val hasUrl = !button.url.isNullOrEmpty()
                    val switchInline = button.switchInlineQueryCurrentChat?.takeIf { it.isNotBlank() }
                    val isMiniAppLink = hasWebApp ||
                        button.url.orEmpty().startsWith("internal://", ignoreCase = true) ||
                        button.url.orEmpty().contains("startapp=", ignoreCase = true)
                    val payloadTag = button.callbackData ?: switchInline ?: webAppUrl ?: button.url ?: button.text
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (switchInline != null) {
                                if (onSwitchInline != null) {
                                    onSwitchInline(switchInline)
                                } else {
                                    onCallbackQuery("switch_inline::$switchInline")
                                }
                            } else if (webAppUrl != null) {
                                if (onOpenUrl != null) {
                                    onOpenUrl(webAppUrl)
                                } else {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webAppUrl)))
                                    }
                                }
                            } else if (hasUrl) {
                                val targetUrl = button.url.orEmpty()
                                if (onOpenUrl != null && (targetUrl.startsWith("internal://", ignoreCase = true) || targetUrl.contains("t.me/", ignoreCase = true))) {
                                    onOpenUrl(targetUrl)
                                } else {
                                    runCatching {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
                                        context.startActivity(intent)
                                    }
                                }
                            } else if (!button.callbackData.isNullOrEmpty()) {
                                onCallbackQuery(button.callbackData)
                            } else {
                                onCallbackQuery(button.text)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .testTag("inline_btn_${payloadTag.take(36)}"),
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF233042).copy(alpha = 0.90f),
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f)),
                        tonalElevation = 1.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = button.text,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (switchInline != null) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Filled.AlternateEmail,
                                    contentDescription = "Вставить inline-запрос",
                                    tint = Color(0xFF8FB8DE),
                                    modifier = Modifier.size(13.dp)
                                )
                            } else if (hasWebApp || hasUrl) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = if (isMiniAppLink) Icons.Filled.Apps else Icons.Filled.OpenInNew,
                                    contentDescription = if (isMiniAppLink) "Открыть Mini App" else "Внешняя ссылка",
                                    tint = Color(0xFF8FB8DE),
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
