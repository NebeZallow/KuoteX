package com.example.ui.bot

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.botapi.BotOidcLinkBinding
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun BfSpoilerSecretBox(
    secret: String,
    revealed: Boolean,
    animateParticles: Boolean = true,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val phase = if (!revealed && animateParticles) {
        val infiniteTransition = rememberInfiniteTransition(label = "oidc_spoiler_anim")
        val animatedPhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "oidc_spoiler_phase"
        )
        animatedPhase
    } else {
        0f
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp)
            .testTag("login_widget_secret_toggle"),
        contentAlignment = Alignment.CenterStart
    ) {
        if (revealed) {
            Text(
                text = secret,
                color = BfPalette.TextPrimary,
                fontSize = 15.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            val particles = remember {
                List(78) { i ->
                    val fx = ((i * 37 + 11) % 97) / 97f
                    val fy = ((i * 53 + 7) % 89) / 89f
                    val radius = if (i % 5 == 0) 1.7f else if (i % 2 == 0) 1.25f else 0.9f
                    val speed = 1f + (i % 4) * 0.45f
                    Triple(fx, fy, radius to speed)
                }
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
            ) {
                particles.forEachIndexed { idx, (fx, fy, sizeSpeed) ->
                    val (radDp, speed) = sizeSpeed
                    val wave = 0.5f + 0.5f * sin(phase * speed + idx * 0.65f)
                    val alpha = 0.25f + 0.65f * wave
                    val driftY = sin(phase + idx) * 1.4.dp.toPx()
                    drawCircle(
                        color = BfPalette.TextPrimary.copy(alpha = alpha),
                        radius = radDp.dp.toPx(),
                        center = Offset(
                            x = (0.015f + fx * 0.96f) * size.width,
                            y = (0.14f + fy * 0.72f) * size.height + driftY
                        )
                    )
                }
            }
        }
    }
}

@Composable
internal fun BfClientSecretActionDialog(
    currentBotToken: String?,
    currentSecret: String,
    onDismiss: () -> Unit,
    onGenerateNewSecret: () -> Unit,
    onRotateBotTokenIntoSecret: () -> Unit,
    onApplyCustomSecret: (String) -> Unit
) {
    var customInput by remember(currentSecret) { mutableStateOf(currentSecret) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Key, contentDescription = null, tint = BfPalette.Red, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Client Secret и токен бота",
                    color = BfPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Вы можете перевыпустить криптографический Client Secret, сменить токен бота прямо в Client Secret или указать свой токен вручную.",
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )

                Button(
                    onClick = onGenerateNewSecret,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .testTag("login_widget_confirm_revoke"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Red)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Revoke & Generate Secret", color = Color.White, fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onRotateBotTokenIntoSecret,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .testTag("login_widget_rotate_bot_token"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BfPalette.Blue.copy(alpha = 0.6f))
                ) {
                    Icon(Icons.Filled.Sync, contentDescription = null, tint = BfPalette.BlueLight, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Сменить токен бота в Secret", color = BfPalette.BlueLight, fontWeight = FontWeight.Medium)
                }

                if (!currentBotToken.isNullOrBlank()) {
                    TextButton(
                        onClick = { onApplyCustomSecret(currentBotToken) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("login_widget_use_current_bot_token")
                    ) {
                        Text(
                            text = "Подставить текущий токен бота",
                            color = BfPalette.Green,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                BfOutlinedField(
                    value = customInput,
                    onValueChange = { customInput = it },
                    label = "Свой токен / Client Secret",
                    placeholder = "123456:AA..."
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = customInput.trim()
                    if (trimmed.isNotEmpty()) {
                        onApplyCustomSecret(trimmed)
                    }
                },
                enabled = customInput.isNotBlank()
            ) {
                Text("Сохранить токен", color = BfPalette.BlueLight, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = BfPalette.TextSecondary)
            }
        }
    )
}

@Composable
internal fun BfMiniAppLinkPickerDialog(
    title: String,
    targets: List<BotOidcLinkBinding>,
    forOrigin: Boolean,
    onDismiss: () -> Unit,
    onSelect: (BotOidcLinkBinding) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = {
            Text(
                text = title,
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (targets.isEmpty()) {
                    Text(
                        text = "У этого бота пока нет настроенных Mini Apps, Menu Button или Direct Links. Добавьте их в разделе Mini Apps, чтобы привязывать ссылки в один клик.",
                        color = BfPalette.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                } else {
                    Text(
                        text = if (forOrigin) {
                            "Выберите Mini App, чтобы извлечь и привязать его origin:"
                        } else {
                            "Выберите Mini App для привязки Redirect URI:"
                        },
                        color = BfPalette.TextSecondary,
                        fontSize = 13.sp
                    )
                    targets.forEach { target ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BfPalette.HeaderPill,
                            border = BorderStroke(0.75.dp, BfPalette.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(target) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(BfPalette.Blue.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (forOrigin) Icons.Filled.Link else Icons.Filled.Apps,
                                        contentDescription = null,
                                        tint = BfPalette.BlueLight,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = target.miniAppTitle,
                                        color = BfPalette.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = target.miniAppUrl,
                                        color = BfPalette.TextSecondary,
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
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", color = BfPalette.BlueLight)
            }
        }
    )
}

@Composable
internal fun BfOidcDocsDialog(
    clientId: String,
    signingAlgorithm: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = {
            Text(
                text = "Telegram Login & OpenID Connect",
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Login Widget поддерживает OAuth 2.0 / OpenID Connect для авторизации пользователей на сайте, в Mini App и нативных приложениях.",
                    color = BfPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BfPalette.InputBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Client ID: $clientId",
                            color = BfPalette.TextPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Algorithm: $signingAlgorithm",
                            color = BfPalette.BlueLight,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Redirect URIs должны точно совпадать с callback URL сайта или привязанного Mini App.",
                            color = BfPalette.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Понятно", color = BfPalette.BlueLight)
            }
        }
    )
}

@Composable
internal fun BfSigningAlgInfoDialog(
    currentAlgorithm: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = {
            Text(
                text = "Алгоритмы подписи ID-токенов",
                color = BfPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("• RS256 (Default) — RSA SHA-256, максимальная совместимость со всеми OIDC-библиотеками.", color = BfPalette.TextSecondary, fontSize = 13.sp)
                Text("• ES256 — ECDSA P-256 SHA-256, компактные токены и быстрая проверка.", color = BfPalette.TextSecondary, fontSize = 13.sp)
                Text("• EdDSA — криптография Ed25519 для современных сервисов.", color = BfPalette.TextSecondary, fontSize = 13.sp)
                Text("• ES256K — ECDSA secp256k1 для Web3 и TON-экосистемы.", color = BfPalette.TextSecondary, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text("Текущий выбор: $currentAlgorithm", color = BfPalette.BlueLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", color = BfPalette.BlueLight)
            }
        }
    )
}
