package com.example.ui.auth

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.UserAccount
import com.example.ui.components.KuoteXGeometricK
import com.example.ui.components.rememberLuxuryWallpaperBitmap
import com.example.ui.theme.AuthBackdropBase
import com.example.ui.theme.AuthChampagneAccent
import com.example.ui.theme.AuthChampagneMuted
import com.example.ui.theme.AuthFieldContainer
import com.example.ui.theme.AuthGlassBorder
import com.example.ui.theme.AuthGlassElevated
import com.example.ui.theme.AuthGlassSurface
import com.example.ui.theme.AuthOnChampagne
import com.example.ui.theme.AuthTextPrimary
import com.example.ui.theme.AuthTextSecondary
import com.example.utils.CountryInfo
import com.example.utils.CountryPhoneHelper

enum class AuthInputMethod {
    PHONE,
    EMAIL
}

@Composable
fun LuxuryAuthBackdrop(modifier: Modifier = Modifier) {
    val wallpaperBitmap = rememberLuxuryWallpaperBitmap()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AuthBackdropBase)
    ) {
        if (wallpaperBitmap != null) {
            Image(
                bitmap = wallpaperBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            AuthBackdropBase.copy(alpha = 0.36f),
                            AuthBackdropBase.copy(alpha = 0.52f),
                            AuthBackdropBase.copy(alpha = 0.86f)
                        )
                    )
                )
        )
    }
}

@Composable
fun AuthMinimalBrandMark(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(56.dp),
        shape = RoundedCornerShape(18.dp),
        color = AuthGlassElevated,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    AuthChampagneMuted.copy(alpha = 0.50f),
                    AuthGlassBorder
                )
            )
        ),
        shadowElevation = 10.dp
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            KuoteXGeometricK(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(11.dp),
                fillColor = AuthChampagneAccent,
                accentHighlightColor = AuthChampagneMuted,
                shadowColor = Color.Transparent
            )
        }
    }
}

@Composable
fun AuthAvatarSelector(
    displayName: String,
    photoUri: String?,
    onPhotoSelected: (String?) -> Unit,
    copy: AuthCopy,
    modifier: Modifier = Modifier
) {
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            onPhotoSelected(uri.toString())
        }
    }

    val initials = remember(displayName) {
        val parts = displayName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        when {
            parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            parts.size == 1 -> parts[0].take(2).uppercase()
            else -> "KX"
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .clickable {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
                .testTag("register_avatar_picker"),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = CircleShape,
                color = AuthGlassElevated,
                border = BorderStroke(
                    width = 1.25.dp,
                    brush = Brush.linearGradient(
                        listOf(AuthChampagneAccent.copy(alpha = 0.7f), AuthGlassBorder)
                    )
                )
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (!photoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = photoUri,
                            contentDescription = copy.avatarChangeHint,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = initials,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = AuthChampagneAccent
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(24.dp),
                shape = CircleShape,
                color = AuthChampagneAccent,
                border = BorderStroke(1.5.dp, AuthBackdropBase)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.AddAPhoto,
                        contentDescription = if (photoUri.isNullOrBlank()) copy.avatarAddHint else copy.avatarChangeHint,
                        tint = AuthOnChampagne,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        Text(
            text = if (photoUri.isNullOrBlank()) copy.avatarAddHint else copy.avatarChangeHint,
            style = MaterialTheme.typography.labelSmall,
            color = AuthChampagneMuted.copy(alpha = 0.85f)
        )
    }
}

@Composable
fun AuthSavedAccountsBar(
    accounts: List<UserAccount>,
    copy: AuthCopy,
    onAccountClick: (UserAccount) -> Unit,
    modifier: Modifier = Modifier
) {
    if (accounts.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = copy.savedAccountsLabel,
            style = MaterialTheme.typography.labelSmall,
            color = AuthTextSecondary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            accounts.distinctBy { it.id }.forEach { account ->
                val initial = account.displayName.firstOrNull()?.uppercaseChar()?.toString()
                    ?: account.username.removePrefix("@").firstOrNull()?.uppercaseChar()?.toString()
                    ?: "U"
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onAccountClick(account) }
                        .testTag("saved_account_chip_${account.id}"),
                    shape = RoundedCornerShape(16.dp),
                    color = AuthGlassSurface,
                    border = BorderStroke(0.75.dp, AuthGlassBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(28.dp),
                            shape = CircleShape,
                            color = AuthChampagneAccent.copy(alpha = 0.16f),
                            border = BorderStroke(0.75.dp, AuthChampagneMuted.copy(alpha = 0.45f))
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (account.profilePicUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = account.profilePicUrl,
                                        contentDescription = account.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = initial,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AuthChampagneAccent
                                    )
                                }
                            }
                        }
                        Column {
                            Text(
                                text = account.displayName.ifBlank { account.username },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = AuthTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = account.phoneNumber.ifBlank { account.username },
                                style = MaterialTheme.typography.labelSmall,
                                color = AuthTextSecondary,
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

@Composable
fun AuthMethodSegmentedSwitch(
    selected: AuthInputMethod,
    onSelect: (AuthInputMethod) -> Unit,
    modifier: Modifier = Modifier,
    phoneLabel: String = "Телефон",
    emailLabel: String = "Почта"
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AuthFieldContainer,
        border = BorderStroke(0.75.dp, AuthGlassBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AuthMethodTab(
                label = phoneLabel,
                icon = Icons.Filled.Phone,
                selected = selected == AuthInputMethod.PHONE,
                onClick = { onSelect(AuthInputMethod.PHONE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("auth_mode_phone")
            )
            AuthMethodTab(
                label = emailLabel,
                icon = Icons.Filled.Email,
                selected = selected == AuthInputMethod.EMAIL,
                onClick = { onSelect(AuthInputMethod.EMAIL) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("auth_mode_email")
            )
        }
    }
}

@Composable
private fun AuthMethodTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) AuthChampagneAccent else Color.Transparent,
        animationSpec = tween(220),
        label = "AuthTabBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) AuthOnChampagne else AuthTextSecondary,
        animationSpec = tween(220),
        label = "AuthTabContent"
    )

    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = bgColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AuthOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    prefixText: String? = null,
    supportingText: String? = null,
    isPassword: Boolean = false,
    isValid: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    isError: Boolean = false,
    singleLine: Boolean = true
) {
    var passwordVisible by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall
            )
        },
        placeholder = placeholder?.let {
            {
                Text(
                    text = it,
                    color = AuthTextSecondary.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        prefix = prefixText?.let {
            {
                Text(
                    text = it,
                    color = AuthChampagneMuted,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        leadingIcon = leadingIcon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = if (isError) MaterialTheme.colorScheme.error else AuthTextSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }
        },
        trailingIcon = when {
            isPassword -> {
                {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (passwordVisible) "Скрыть пароль" else "Показать пароль",
                            tint = AuthTextSecondary
                        )
                    }
                }
            }
            isValid && !isError -> {
                {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF4ADE80),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            else -> null
        },
        supportingText = supportingText?.let {
            {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isError) MaterialTheme.colorScheme.error else AuthTextSecondary
                )
            }
        },
        visualTransformation = if (isPassword && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        singleLine = singleLine,
        isError = isError,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(
            onNext = { onImeAction() },
            onDone = { onImeAction() }
        ),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = AuthTextPrimary,
            unfocusedTextColor = AuthTextPrimary,
            focusedContainerColor = AuthFieldContainer,
            unfocusedContainerColor = AuthFieldContainer,
            focusedBorderColor = AuthChampagneMuted,
            unfocusedBorderColor = AuthGlassBorder,
            focusedLabelColor = AuthChampagneMuted,
            unfocusedLabelColor = AuthTextSecondary,
            cursorColor = AuthChampagneAccent,
            errorBorderColor = MaterialTheme.colorScheme.error,
            errorLabelColor = MaterialTheme.colorScheme.error
        )
    )
}

@Composable
fun AuthPasswordStrengthMeter(
    password: String,
    copy: AuthCopy,
    modifier: Modifier = Modifier
) {
    if (password.isEmpty()) return

    val score = remember(password) {
        var pts = 0
        if (password.length >= 6) pts++
        if (password.length >= 8) pts++
        if (password.any { it.isDigit() } && password.any { it.isLetter() }) pts++
        if (password.any { !it.isLetterOrDigit() } || (password.any { it.isUpperCase() } && password.any { it.isLowerCase() })) pts++
        pts.coerceIn(1, 4)
    }

    val targetProgress = score / 4f
    val progress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(250),
        label = "PasswordStrengthProgress"
    )

    val (label, barColor) = when (score) {
        1 -> copy.passwordWeak to Color(0xFFEF4444)
        2 -> copy.passwordFair to Color(0xFFF59E0B)
        3 -> copy.passwordGood to AuthChampagneMuted
        else -> copy.passwordStrong to Color(0xFF4ADE80)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = barColor,
            trackColor = AuthGlassBorder
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = barColor,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${password.length}/6+",
                style = MaterialTheme.typography.labelSmall,
                color = if (password.length >= 6) Color(0xFF4ADE80) else AuthTextSecondary
            )
        }
    }
}

@Composable
fun AuthPhoneNumberRow(
    selectedCountry: CountryInfo,
    nationalPhoneDigits: String,
    onPhoneInputChanged: (String) -> Unit,
    onOpenCountryPicker: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    phoneLabel: String = "Номер телефона",
    isError: Boolean = false
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier
                    .heightIn(min = 56.dp)
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenCountryPicker)
                    .testTag("country_code_selector"),
                shape = RoundedCornerShape(14.dp),
                color = AuthFieldContainer,
                border = BorderStroke(1.dp, AuthGlassBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = selectedCountry.flagEmoji,
                        fontSize = 18.sp
                    )
                    Text(
                        text = selectedCountry.dialCode,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = AuthTextPrimary
                    )
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Выбрать код страны",
                        tint = AuthTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            OutlinedTextField(
                value = nationalPhoneDigits,
                onValueChange = onPhoneInputChanged,
                modifier = Modifier
                    .weight(1f)
                    .testTag("phone_number_input"),
                label = {
                    Text(
                        text = phoneLabel,
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                placeholder = {
                    Text(
                        text = selectedCountry.mask.replace('0', '•'),
                        color = AuthTextSecondary.copy(alpha = 0.55f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                singleLine = true,
                isError = isError,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = AuthTextPrimary,
                    unfocusedTextColor = AuthTextPrimary,
                    focusedContainerColor = AuthFieldContainer,
                    unfocusedContainerColor = AuthFieldContainer,
                    focusedBorderColor = AuthChampagneMuted,
                    unfocusedBorderColor = AuthGlassBorder,
                    focusedLabelColor = AuthChampagneMuted,
                    unfocusedLabelColor = AuthTextSecondary,
                    cursorColor = AuthChampagneAccent,
                    errorBorderColor = MaterialTheme.colorScheme.error,
                    errorLabelColor = MaterialTheme.colorScheme.error
                )
            )
        }

        if (nationalPhoneDigits.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            val formatted = CountryPhoneHelper.formatNationalNumber(nationalPhoneDigits, selectedCountry.mask)
            Text(
                text = "${selectedCountry.nameRu} • ${selectedCountry.dialCode} $formatted",
                style = MaterialTheme.typography.labelSmall,
                color = AuthChampagneMuted.copy(alpha = 0.85f),
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

@Composable
fun AuthSmsOtpInput(
    code: String,
    onCodeChanged: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    autoSubmitOnComplete: Boolean = true
) {
    BasicTextField(
        value = code,
        onValueChange = { raw ->
            val filtered = raw.filter { it.isDigit() }.take(6)
            onCodeChanged(filtered)
            if (autoSubmitOnComplete && filtered.length == 6 && code.length < 6) {
                onDone()
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .testTag("sms_code_input"),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        singleLine = true,
        cursorBrush = SolidColor(AuthChampagneAccent),
        textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
        decorationBox = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(6) { index ->
                    val char = code.getOrNull(index)?.toString().orEmpty()
                    val isFocused = code.length == index || (code.length == 6 && index == 5)
                    val isFilled = char.isNotEmpty()
                    val borderColor by animateColorAsState(
                        targetValue = when {
                            isFocused -> AuthChampagneAccent
                            isFilled -> AuthChampagneMuted.copy(alpha = 0.65f)
                            else -> AuthGlassBorder
                        },
                        animationSpec = tween(160),
                        label = "OtpBoxBorder"
                    )
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = if (isFilled) AuthGlassElevated else AuthFieldContainer,
                        border = BorderStroke(
                            width = if (isFocused) 1.5.dp else 1.dp,
                            color = borderColor
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (isFilled) char else "•",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isFilled) AuthTextPrimary else AuthTextSecondary.copy(alpha = 0.35f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryCodePickerBottomSheet(
    selectedCountry: CountryInfo,
    onSelect: (CountryInfo) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Выбор страны",
    searchLabel: String = "Страна или код (+7, +1...)"
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }

    val filteredCountries = remember(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            CountryPhoneHelper.countries
        } else {
            CountryPhoneHelper.countries.filter { country ->
                country.nameRu.lowercase().contains(q) ||
                    country.nameEn.lowercase().contains(q) ||
                    country.dialCode.contains(q) ||
                    country.id.lowercase().contains(q)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AuthGlassElevated,
        contentColor = AuthTextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = AuthTextPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Закрыть",
                        tint = AuthTextSecondary
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            AuthOutlinedField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = searchLabel,
                leadingIcon = Icons.Filled.Search,
                imeAction = ImeAction.Search,
                modifier = Modifier.testTag("country_search_input")
            )

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(filteredCountries, key = { it.id }) { country ->
                    val isSelected = country.id == selectedCountry.id
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelect(country)
                                onDismiss()
                            }
                            .testTag("country_item_${country.id}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) AuthChampagneAccent.copy(alpha = 0.10f) else Color.Transparent,
                        border = if (isSelected) BorderStroke(0.75.dp, AuthChampagneMuted.copy(alpha = 0.4f)) else null
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = country.flagEmoji,
                                fontSize = 22.sp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = country.nameRu,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = AuthTextPrimary
                                )
                                Text(
                                    text = country.nameEn,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AuthTextSecondary
                                )
                            }
                            Text(
                                text = country.dialCode,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = AuthChampagneMuted
                            )
                            if (isSelected) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Выбрано",
                                    tint = AuthChampagneAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AuthPrimaryButton(
    text: String,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled && !isLoading,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AuthChampagneAccent,
            contentColor = AuthOnChampagne,
            disabledContainerColor = AuthChampagneAccent.copy(alpha = 0.45f),
            disabledContentColor = AuthOnChampagne.copy(alpha = 0.65f)
        )
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = AuthOnChampagne
            )
        } else {
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun AuthGoogleSecondaryButton(
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orLabel: String = "или",
    buttonText: String = "Продолжить с Google"
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = AuthGlassBorder
            )
            Text(
                text = orLabel,
                style = MaterialTheme.typography.labelSmall,
                color = AuthTextSecondary,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                color = AuthGlassBorder
            )
        }

        OutlinedButton(
            onClick = onClick,
            enabled = !isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("google_sign_in_button"),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AuthGlassBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = AuthFieldContainer,
                contentColor = AuthTextPrimary
            )
        ) {
            Surface(
                modifier = Modifier.size(20.dp),
                shape = CircleShape,
                color = Color.White
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "G",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1A73E8)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = buttonText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = AuthTextPrimary
            )
        }
    }
}

@Composable
fun AuthStatusBanner(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.88f)
    } else {
        AuthChampagneAccent.copy(alpha = 0.14f)
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        AuthChampagneAccent
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        border = if (!isError) BorderStroke(0.75.dp, AuthChampagneMuted.copy(alpha = 0.35f)) else null,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isError) Icons.Filled.ErrorOutline else Icons.Filled.Check,
                contentDescription = null,
                tint = if (isError) MaterialTheme.colorScheme.error else AuthChampagneMuted,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
        }
    }
}

@Composable
fun AuthForgotPasswordDialog(
    initialEmail: String,
    copy: AuthCopy,
    isSending: Boolean,
    feedback: Pair<String, Boolean>?,
    onSendReset: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var resetEmail by remember(initialEmail) { mutableStateOf(initialEmail) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AuthGlassElevated,
        titleContentColor = AuthTextPrimary,
        textContentColor = AuthTextSecondary,
        title = {
            Text(
                text = copy.resetPasswordTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = AuthTextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = copy.resetPasswordSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = AuthTextSecondary
                )
                AuthOutlinedField(
                    value = resetEmail,
                    onValueChange = { resetEmail = it },
                    label = copy.emailLabel,
                    placeholder = "name@example.com",
                    leadingIcon = Icons.Filled.Email,
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Done,
                    onImeAction = { onSendReset(resetEmail) },
                    modifier = Modifier.testTag("reset_password_email_input")
                )
                if (feedback != null) {
                    AuthStatusBanner(
                        message = feedback.first,
                        isError = feedback.second
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSendReset(resetEmail) },
                enabled = !isSending && resetEmail.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AuthChampagneAccent,
                    contentColor = AuthOnChampagne
                ),
                modifier = Modifier.testTag("confirm_reset_password_button")
            ) {
                if (isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = AuthOnChampagne
                    )
                } else {
                    Text(copy.resetPasswordSend, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(copy.cancelLabel, color = AuthTextSecondary)
            }
        }
    )
}

@Composable
fun AuthTermsDialog(
    copy: AuthCopy,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AuthGlassElevated,
        titleContentColor = AuthTextPrimary,
        textContentColor = AuthTextSecondary,
        title = {
            Text(
                text = copy.termsTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = AuthTextPrimary
            )
        },
        text = {
            Text(
                text = copy.termsBody,
                style = MaterialTheme.typography.bodySmall,
                color = AuthTextSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AuthChampagneAccent,
                    contentColor = AuthOnChampagne
                )
            ) {
                Text(copy.closeLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
fun AuthGlassCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = AuthGlassSurface,
        border = BorderStroke(0.75.dp, AuthGlassBorder),
        shadowElevation = 20.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            content()
        }
    }
}

@Composable
fun AuthModeTransition(
    targetState: AuthInputMethod,
    content: @Composable (AuthInputMethod) -> Unit
) {
    AnimatedContent(
        targetState = targetState,
        transitionSpec = {
            fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(160))
        },
        label = "AuthModeTransition"
    ) { mode ->
        content(mode)
    }
}
