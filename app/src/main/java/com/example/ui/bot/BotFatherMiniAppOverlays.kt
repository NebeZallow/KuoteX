package com.example.ui.bot

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.botapi.CustomBot

private const val BF_TERMS_PREFS = "botfather_miniapp_prefs"
private const val KEY_TERMS_ACCEPTED_AT = "terms_accepted_at"

@Composable
fun BotFatherMiniAppDockBar(
    title: String = "BotFather",
    subtitle: String? = null,
    includeNavigationBarsPadding: Boolean = false,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val navMod = if (includeNavigationBarsPadding) Modifier.navigationBarsPadding() else Modifier
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(navMod)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onExpand)
                .testTag("bf_miniapp_dock_bar"),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF1E2632),
            border = BorderStroke(0.75.dp, BfPalette.Border),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("bf_miniapp_dock_close")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Закрыть $title",
                        tint = BfPalette.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = title,
                        color = BfPalette.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            color = BfPalette.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onExpand,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("bf_miniapp_dock_expand")
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowUp,
                        contentDescription = "Развернуть $title",
                        tint = BfPalette.TextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun BfLearnMoreDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BfPalette.Card,
        title = { Text("Платформа ботов KuoteX", color = BfPalette.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = "BotFather позволяет создавать ботов, настраивать команды, inline-режим и геолокацию, HTML5-игры, OpenID Login Widget, serverless-функции и собственные внутренние Mini Apps прямо внутри мессенджера.",
                color = BfPalette.TextSecondary,
                fontSize = 14.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Понятно", color = BfPalette.BlueLight)
            }
        }
    )
}

private data class BfTermsSection(
    val title: String,
    val body: String
)

private val bfTermsSections = listOf(
    BfTermsSection(
        title = "1. Изолированная среда Mini Apps и initData",
        body = "Внутренние и внешние мини-приложения запускаются в защищённом контейнере KuoteX. Идентификатор пользователя, отображаемое имя и криптографическая подпись initData передаются только для проверки сессии, а пользовательские данные (sendData) — исключительно по вашему явному действию."
    ),
    BfTermsSection(
        title = "2. Inline-режим, геолокация и обратная связь",
        body = "Боты с активным Inline Mode (@bot) могут запрашивать координаты устройства только после отдельного разрешения системы Android. События выбора результата (chosen_inline_result) отправляются с учётом настроенной вероятности и политики кэширования."
    ),
    BfTermsSection(
        title = "3. HTML5-игры и публикация рекордов",
        body = "Игровые мини-приложения работают в полноэкранном режиме без доступа к личной переписке, контактам или файлам. Результаты и таблицы лидеров передаются через изолированный мост Bot API."
    ),
    BfTermsSection(
        title = "4. Login Widget и OpenID Connect",
        body = "Авторизация на внешних сайтах и в сервисах использует однократно выпущенный Client Secret, список доверенных доменов (Redirect URI) и криптографическую подпись OpenID. Номер телефона и личные чаты по умолчанию скрыты."
    ),
    BfTermsSection(
        title = "5. Serverless-функции и правила платформы",
        body = "Запрещается использовать Mini Apps и ботов для спама, мошенничества, фишинга, распространения вредоносного ПО или нарушающего закон контента. Вы можете подать жалобу в любой момент через меню «Пожаловаться»."
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BfTermsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val prefs = remember(context) { context.getSharedPreferences(BF_TERMS_PREFS, Context.MODE_PRIVATE) }
    var acceptedAt by remember { mutableStateOf(prefs.getLong(KEY_TERMS_ACCEPTED_AT, 0L)) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BfPalette.Card,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp)
                .testTag("bf_terms_sheet")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BfPalette.Blue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Article,
                        contentDescription = null,
                        tint = BfPalette.BlueLight,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Условия использования Mini Apps",
                        color = BfPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = "Платформа ботов KuoteX • редакция 2026",
                        color = BfPalette.BlueLight,
                        fontSize = 12.sp
                    )
                }
            }

            if (acceptedAt > 0L) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = BfPalette.Green.copy(alpha = 0.14f),
                    border = BorderStroke(0.75.dp, BfPalette.Green.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = BfPalette.Green,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Условия использования приняты для вашего аккаунта",
                            color = BfPalette.Green,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                bfTermsSections.forEach { section ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BfPalette.InputBg,
                        border = BorderStroke(0.75.dp, BfPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = section.title,
                                color = BfPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = section.body,
                                color = BfPalette.TextSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val fullTerms = bfTermsSections.joinToString("\n\n") { "${it.title}\n${it.body}" }
                        clipboard.setText(AnnotatedString(fullTerms))
                        Toast.makeText(context, "Условия использования скопированы", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BfPalette.Border),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("bf_terms_copy_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        tint = BfPalette.BlueLight,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Копировать",
                        color = BfPalette.BlueLight,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = {
                        val now = System.currentTimeMillis()
                        prefs.edit().putLong(KEY_TERMS_ACCEPTED_AT, now).apply()
                        acceptedAt = now
                        Toast.makeText(context, "Условия использования приняты", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("bf_terms_accept_button")
                ) {
                    Text(
                        text = if (acceptedAt > 0L) "Закрыть" else "Принять",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private val bfReportReasons = listOf(
    "Не нравится",
    "Жестокое обращение с детьми",
    "Насилие",
    "Незаконные товары и услуги",
    "Порнографические материалы",
    "Персональные данные",
    "Мошенничество",
    "Нарушение авторских прав",
    "Спам",
    "Другое",
    "Не нарушает закон, но надо удалить...",
    "Другое: добавить ID обращения"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BfReportSheet(
    targetBot: CustomBot? = null,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, comment: String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedReason by remember { mutableStateOf<String?>(null) }
    var commentText by remember { mutableStateOf("") }
    var ticketIdText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1D2430),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
                .testTag("bf_report_sheet")
        ) {
            if (selectedReason == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 8.dp)
                ) {
                    Text(
                        text = "Пожаловаться",
                        color = BfPalette.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (targetBot != null) {
                            "Что не так с ботом ${targetBot.name} (@${targetBot.id})?"
                        } else {
                            "Что не так с этим ботом?"
                        },
                        color = BfPalette.BlueLight,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                ) {
                    itemsIndexed(bfReportReasons) { index, reason ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable { selectedReason = reason }
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = reason,
                                color = BfPalette.TextPrimary,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(12.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = BfPalette.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (index < bfReportReasons.lastIndex) {
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.08f),
                                thickness = 0.75.dp,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                        }
                    }
                }
            } else {
                val activeReason = selectedReason.orEmpty()
                val needsTicketId = activeReason == "Другое: добавить ID обращения"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = { selectedReason = null },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Назад к причинам",
                                tint = BfPalette.TextPrimary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Пожаловаться",
                                color = BfPalette.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp
                            )
                            Text(
                                text = activeReason,
                                color = BfPalette.BlueLight,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    if (needsTicketId) {
                        BfOutlinedField(
                            value = ticketIdText,
                            onValueChange = { if (it.length <= 64) ticketIdText = it },
                            label = "ID обращения",
                            placeholder = "Например, KX-2026-8419",
                            modifier = Modifier.testTag("bf_report_ticket_input")
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    BfOutlinedField(
                        value = commentText,
                        onValueChange = { if (it.length <= 500) commentText = it },
                        label = "Комментарий (необязательно)",
                        placeholder = "Опишите проблему подробнее...",
                        singleLine = false,
                        minLines = 3,
                        modifier = Modifier.testTag("bf_report_comment_input")
                    )

                    Spacer(Modifier.height(16.dp))

                    Button(
                        onClick = {
                            val combinedComment = buildString {
                                if (needsTicketId && ticketIdText.isNotBlank()) {
                                    append("ID обращения: ${ticketIdText.trim()}")
                                    if (commentText.isNotBlank()) append("\n")
                                }
                                append(commentText.trim())
                            }
                            onSubmit(activeReason, combinedComment)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("bf_report_submit_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BfPalette.Blue)
                    ) {
                        Text(
                            text = "Отправить жалобу",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }
    }
}
