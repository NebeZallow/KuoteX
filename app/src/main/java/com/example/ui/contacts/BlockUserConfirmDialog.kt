package com.example.ui.contacts

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.utils.CountryInfo
import com.example.utils.CountryPhoneHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val TelegramBannerBlue = Color(0xFF6BA6F8)
internal val TelegramBannerRed = Color(0xFFF06C6C)
internal val TelegramBannerSurface = Color(0xFF1F2A3F)
internal val TelegramBannerBorder = Color(0x18FFFFFF)
internal val TelegramBlockDialogSurface = Color(0xFF21283B)

/**
 * Formats the block confirmation question matching Telegram's warning dialog
 * while referencing KuoteX instead of Telegram.
 */
internal fun buildBlockConfirmationMessage(displayName: String): String {
    val safeName = displayName.trim().ifBlank { "пользователю" }
    return "Запретить $safeName писать Вам сообщения и звонить через KuoteX?"
}

/**
 * Resolves the phone country only when a real international number with '+' prefix is present.
 * Returns null instead of guessing a default country when phone data is absent or invalid.
 */
internal fun resolvePeerPhoneCountry(phoneNumber: String?): CountryInfo? {
    val raw = phoneNumber?.trim().orEmpty()
    if (!raw.startsWith("+")) return null
    val digits = raw.filter(Char::isDigit)
    if (digits.length < 7) return null
    return CountryPhoneHelper.countries
        .filter { country ->
            val codeDigits = country.dialCode.removePrefix("+")
            codeDigits.isNotEmpty() && digits.startsWith(codeDigits)
        }
        .maxByOrNull { it.dialCode.length }
}

/**
 * Formats a registration epoch timestamp in Russian as capitalized "Месяц yyyy" (e.g. "Июль 2023").
 * Returns null when the timestamp is unavailable.
 */
internal fun formatPeerRegistrationMonth(timestampMillis: Long?): String? {
    val ts = timestampMillis?.takeIf { it > 0L } ?: return null
    val localeRu = Locale("ru")
    val formatted = SimpleDateFormat("LLLL yyyy", localeRu).format(Date(ts)).trim()
    if (formatted.isBlank()) return null
    return formatted.replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase(localeRu) else ch.toString()
    }
}

/**
 * Telegram-style dark warning & confirmation dialog shown when blocking a contact/stranger.
 */
@Composable
internal fun BlockUserConfirmDialog(
    displayName: String,
    onDismissRequest: () -> Unit,
    onConfirm: (reportSpam: Boolean, deleteChat: Boolean) -> Unit,
    defaultReportSpam: Boolean = true,
    defaultDeleteChat: Boolean = true
) {
    val safeTitleName = displayName.trim().ifBlank { "пользователя" }
    var reportSpam by rememberSaveable(displayName) { mutableStateOf(defaultReportSpam) }
    var deleteChat by rememberSaveable(displayName) { mutableStateOf(defaultDeleteChat) }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = TelegramBlockDialogSurface,
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f)),
            tonalElevation = 8.dp,
            shadowElevation = 18.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 360.dp)
                .testTag("block_user_confirm_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 14.dp)
            ) {
                Text(
                    text = "Заблокировать $safeTitleName",
                    color = Color.White,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("block_dialog_title")
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = buildBlockConfirmationMessage(displayName),
                    color = Color(0xFFD6DCE8),
                    fontSize = 15.sp,
                    lineHeight = 21.sp
                )

                Spacer(modifier = Modifier.height(18.dp))

                TelegramBlockOptionCheckbox(
                    label = "Сообщить о спаме",
                    checked = reportSpam,
                    onToggle = { reportSpam = !reportSpam },
                    testTag = "block_dialog_report_spam"
                )

                Spacer(modifier = Modifier.height(2.dp))

                TelegramBlockOptionCheckbox(
                    label = "Удалить чат",
                    checked = deleteChat,
                    onToggle = { deleteChat = !deleteChat },
                    testTag = "block_dialog_delete_chat"
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismissRequest,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("block_dialog_cancel")
                    ) {
                        Text(
                            text = "Отмена",
                            color = TelegramBannerBlue,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    TextButton(
                        onClick = { onConfirm(reportSpam, deleteChat) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("block_dialog_confirm")
                    ) {
                        Text(
                            text = "Заблокировать",
                            color = TelegramBannerRed,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelegramBlockOptionCheckbox(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    testTag: String
) {
    val boxFill by animateColorAsState(
        targetValue = if (checked) TelegramBannerBlue else Color.Transparent,
        animationSpec = tween(durationMillis = 150),
        label = "block_checkbox_fill"
    )
    val boxBorder by animateColorAsState(
        targetValue = if (checked) TelegramBannerBlue else Color(0xFF8C96A8),
        animationSpec = tween(durationMillis = 150),
        label = "block_checkbox_border"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = { onToggle() }
            )
            .padding(horizontal = 2.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(boxFill)
                .border(1.75.dp, boxBorder, RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color(0xFF151C2C),
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Text(
            text = label,
            color = Color(0xFFF0F4FA),
            fontSize = 15.sp,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Centered Telegram-style info card shown inside a direct chat with a user who is not in contacts.
 * Only displays metadata fields that are actually present (no fabricated phone country or dates).
 */
@Composable
internal fun PeerNotInContactsCard(
    displayName: String,
    phoneNumber: String?,
    registeredTimestamp: Long?,
    isOfficial: Boolean = false,
    modifier: Modifier = Modifier
) {
    val country = remember(phoneNumber) { resolvePeerPhoneCountry(phoneNumber) }
    val registrationMonth = remember(registeredTimestamp) { formatPeerRegistrationMonth(registeredTimestamp) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.Transparent,
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.09f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .widthIn(min = 240.dp, max = 312.dp)
                .testTag("peer_not_in_contacts_card")
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0E1D34).copy(alpha = 0.90f),
                                Color(0xFF0B111C).copy(alpha = 0.92f)
                            )
                        )
                    )
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = displayName.trim().ifBlank { "Пользователь" },
                    color = Color.White,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = "Не в контактах",
                    color = Color(0xFFB5C0D0),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )

                if (country != null || registrationMonth != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    if (country != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Страна телефона  ",
                                color = Color(0xFFB5C0D0),
                                fontSize = 13.5.sp
                            )
                            Text(
                                text = "${country.flagEmoji} ${country.nameRu}",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (registrationMonth != null) {
                        if (country != null) Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Регистрация  ",
                                color = Color(0xFFB5C0D0),
                                fontSize = 13.5.sp
                            )
                            Text(
                                text = registrationMonth,
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (!isOfficial) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Error,
                            contentDescription = null,
                            tint = Color(0xFFBAC4D4),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Не официальный аккаунт",
                            color = Color(0xFFBAC4D4),
                            fontSize = 13.5.sp
                        )
                    }
                }
            }
        }
    }
}
