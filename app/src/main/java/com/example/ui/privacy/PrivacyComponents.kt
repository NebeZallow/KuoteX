package com.example.ui.privacy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

internal object PrivacyColors {
    val ScreenBackground = Color(0xFF000000)
    val CardBackground = Color(0xFF151517)
    val DialogBackground = Color(0xFF1B1B1D)
    val ElevatedCircle = Color(0xFF1D1D1F)
    val Divider = Color(0xFF242428)
    val AccentPurple = Color(0xFFB57BFF)
    val AccentPurpleMuted = Color(0xFF8C5CE6)
    val StarPurple = Color(0xFF7B6CFF)
    val DestructiveRed = Color(0xFFE55353)
    val GreenCheck = Color(0xFF34C759)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFF8E8E93)
    val RadioUnselected = Color(0xFF5A5A60)
    val SwitchOffTrack = Color(0xFF1B1B1E)
    val SwitchOffBorder = Color(0xFF5D5D63)
}

@Composable
fun PrivacyTopBar(
    title: String,
    onBack: () -> Unit,
    showSaveButton: Boolean = false,
    onSave: () -> Unit = {},
    backTestTag: String = "privacy_back_button",
    saveTestTag: String = "privacy_save_button"
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(PrivacyColors.ElevatedCircle)
                .clickable(onClick = onBack)
                .testTag(backTestTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Назад",
                tint = PrivacyColors.TextPrimary,
                modifier = Modifier.size(21.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = title,
            color = PrivacyColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        AnimatedVisibility(
            visible = showSaveButton,
            enter = fadeIn() + scaleIn(initialScale = 0.88f),
            exit = fadeOut() + scaleOut(targetScale = 0.88f)
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 8.dp)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(PrivacyColors.ElevatedCircle)
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
                    .clickable(onClick = onSave)
                    .padding(horizontal = 18.dp, vertical = 9.dp)
                    .testTag(saveTestTag),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Сохранить",
                    color = PrivacyColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun PrivacyCard(
    header: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = RoundedCornerShape(20.dp),
        color = PrivacyColors.CardBackground,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (!header.isNullOrBlank()) {
                Text(
                    text = header,
                    color = PrivacyColors.AccentPurple,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 8.dp)
                )
            }
            content()
        }
    }
}

@Composable
fun PrivacyCardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 18.dp),
        thickness = 0.7.dp,
        color = PrivacyColors.Divider
    )
}

@Composable
fun PrivacyFooterText(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        color = PrivacyColors.TextSecondary,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp)
    )
}

@Composable
fun PrivacyValueRow(
    title: String,
    value: String? = null,
    valueColor: Color = PrivacyColors.AccentPurple,
    titleColor: Color = PrivacyColors.TextPrimary,
    showPremiumStar: Boolean = false,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = PrivacyColors.TextSecondary,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = leadingIconTint,
                modifier = Modifier.size(21.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = titleColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (showPremiumStar) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = "KuoteX Premium",
                    tint = PrivacyColors.StarPurple,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        if (!value.isNullOrBlank()) {
            Text(
                text = value,
                color = valueColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PrivacySwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    showLockInsideThumb: Boolean = false,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable { onCheckedChange(!checked) }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = PrivacyColors.TextPrimary,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        TelegramStyleSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            showLockInsideThumb = showLockInsideThumb
        )
    }
}

@Composable
fun TelegramStyleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    showLockInsideThumb: Boolean = false
) {
    val trackWidth = 50.dp
    val trackHeight = 28.dp
    val thumbSize = 22.dp
    val trackColor = if (checked) PrivacyColors.AccentPurple else PrivacyColors.SwitchOffTrack
    val borderColor = if (checked) PrivacyColors.AccentPurple else PrivacyColors.SwitchOffBorder

    Box(
        modifier = Modifier
            .size(width = trackWidth, height = trackHeight)
            .clip(RoundedCornerShape(14.dp))
            .background(trackColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .size(thumbSize)
                .clip(CircleShape)
                .background(if (checked) PrivacyColors.ScreenBackground else PrivacyColors.SwitchOffBorder),
            contentAlignment = Alignment.Center
        ) {
            if (showLockInsideThumb) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = if (checked) PrivacyColors.AccentPurple else PrivacyColors.ScreenBackground,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
fun PrivacyRadioRow(
    title: String,
    selected: Boolean,
    isLocked: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = PrivacyColors.TextPrimary,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        if (isLocked && !selected) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .border(1.7.dp, PrivacyColors.RadioUnselected, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Premium",
                    tint = PrivacyColors.TextSecondary,
                    modifier = Modifier.size(12.dp)
                )
            }
        } else {
            TelegramStyleRadioDot(selected = selected)
        }
    }
}

@Composable
fun TelegramStyleRadioDot(selected: Boolean) {
    val ringColor = if (selected) PrivacyColors.AccentPurple else PrivacyColors.RadioUnselected
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .border(2.dp, ringColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(PrivacyColors.AccentPurple)
            )
        }
    }
}

@Composable
fun TelegramStyleDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmLabel: String,
    confirmColor: Color = PrivacyColors.AccentPurple,
    dismissLabel: String? = "Отмена",
    onConfirm: () -> Unit,
    onDismissAction: () -> Unit = onDismissRequest,
    bodyContent: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismissRequest) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = PrivacyColors.DialogBackground,
            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.06f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 20.dp)
            ) {
                Text(
                    text = title,
                    color = PrivacyColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 25.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                bodyContent()
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dismissLabel != null) {
                        TextButton(
                            onClick = onDismissAction,
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text(
                                text = dismissLabel,
                                color = PrivacyColors.AccentPurple,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    TextButton(
                        onClick = onConfirm,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text(
                            text = confirmLabel,
                            color = confirmColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
