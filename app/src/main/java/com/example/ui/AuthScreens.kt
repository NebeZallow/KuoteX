package com.example.ui

import android.content.Context
import android.util.Patterns
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.auth.AuthResult
import com.example.auth.FirebaseAuthManager
import com.example.auth.FirebaseUserInfo
import com.example.auth.PhoneVerificationResult
import com.example.ui.auth.AuthAvatarSelector
import com.example.ui.auth.AuthCopy
import com.example.ui.auth.AuthForgotPasswordDialog
import com.example.ui.auth.AuthGlassCard
import com.example.ui.auth.AuthGoogleSecondaryButton
import com.example.ui.auth.AuthInputMethod
import com.example.ui.auth.AuthLocalizations
import com.example.ui.auth.AuthMethodSegmentedSwitch
import com.example.ui.auth.AuthMinimalBrandMark
import com.example.ui.auth.AuthModeTransition
import com.example.ui.auth.AuthOutlinedField
import com.example.ui.auth.AuthPasswordStrengthMeter
import com.example.ui.auth.AuthPhoneNumberRow
import com.example.ui.auth.AuthPrimaryButton
import com.example.ui.auth.AuthSavedAccountsBar
import com.example.ui.auth.AuthSmsOtpInput
import com.example.ui.auth.AuthStatusBanner
import com.example.ui.auth.AuthTermsDialog
import com.example.ui.auth.CountryCodePickerBottomSheet
import com.example.ui.auth.LuxuryAuthBackdrop
import com.example.ui.theme.AuthChampagneAccent
import com.example.ui.theme.AuthChampagneMuted
import com.example.ui.theme.AuthFieldContainer
import com.example.ui.theme.AuthGlassBorder
import com.example.ui.theme.AuthGlassElevated
import com.example.ui.theme.AuthOnChampagne
import com.example.ui.theme.AuthTextPrimary
import com.example.ui.theme.AuthTextSecondary
import com.example.utils.CountryPhoneHelper
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val languages = listOf(
    Triple("en", "English", "🇺🇸"),
    Triple("ru", "Русский", "🇷🇺"),
    Triple("uk", "Українська", "🇺🇦"),
    Triple("es", "Español", "🇪🇸"),
    Triple("de", "Deutsch", "🇩🇪"),
    Triple("fr", "Français", "🇫🇷"),
    Triple("kz", "Қазақша", "🇰🇿")
)

fun getCountryFlagForPhoneNumber(phone: String): String {
    if (phone.startsWith("+79") || phone.startsWith("+78") || phone.startsWith("+73") || phone.startsWith("+74") || phone.startsWith("+75")) return "🇷🇺"
    if (phone.startsWith("+77") || phone.startsWith("+76") || phone.startsWith("+70") || phone.startsWith("+71") || phone.startsWith("+72")) return "🇰🇿"
    if (phone.startsWith("+1")) return "🇺🇸"
    if (phone.startsWith("+380")) return "🇺🇦"
    if (phone.startsWith("+44")) return "🇬🇧"
    if (phone.startsWith("+49")) return "🇩🇪"
    if (phone.startsWith("+33")) return "🇫🇷"
    if (phone.startsWith("+34")) return "🇪🇸"
    return "🌍"
}

private fun isValidEmailFormat(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return false
    return try {
        Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()
    } catch (_: Throwable) {
        trimmed.contains("@") && trimmed.substringAfter("@").contains(".")
    }
}

private fun isValidUsernameFormat(raw: String): Boolean {
    val clean = raw.trim().removePrefix("@")
    return clean.matches(Regex("^[a-zA-Z0-9_]{3,24}$"))
}

private fun normalizePhoneInput(
    input: String,
    currentCountry: com.example.utils.CountryInfo
): Pair<com.example.utils.CountryInfo, String> {
    val trimmed = input.trim()
    return when {
        trimmed.startsWith("+") -> {
            val (detected, rest) = CountryPhoneHelper.detectCountry(trimmed)
            detected to rest.take(15)
        }
        trimmed.length > 10 && (trimmed.startsWith("89") || trimmed.startsWith("79")) -> {
            val (detected, rest) = CountryPhoneHelper.detectCountry(trimmed)
            detected to rest.take(15)
        }
        else -> {
            currentCountry to input.filter { it.isDigit() }.take(15)
        }
    }
}

@Composable
private fun CompactLanguagePill(
    selectedCode: String,
    onLanguageSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedLanguage = languages.find { it.first == selectedCode } ?: languages[1]
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Surface(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable { expanded = true }
                .testTag("language_pill_button"),
            shape = RoundedCornerShape(20.dp),
            color = AuthFieldContainer,
            border = BorderStroke(0.75.dp, AuthGlassBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(text = selectedLanguage.third, style = MaterialTheme.typography.bodySmall)
                Text(
                    text = selectedLanguage.first.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = AuthTextPrimary
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Выбрать язык",
                    tint = AuthTextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = AuthGlassElevated
        ) {
            languages.forEach { lang ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "${lang.third}  ${lang.second}",
                            color = AuthTextPrimary,
                            fontWeight = if (lang.first == selectedLanguage.first) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    onClick = {
                        onLanguageSelected(lang.first)
                        expanded = false
                    },
                    modifier = Modifier.testTag("language_option_${lang.first}")
                )
            }
        }
    }
}

@Composable
fun TelegramModerationBlockedDialog(
    user: com.example.data.RegisteredUserRole,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF1744).copy(alpha = 0.2f))
                        .border(1.dp, Color(0xFFFF1744), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Block,
                        contentDescription = "Blocked",
                        tint = Color(0xFFFF1744),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "Аккаунт заблокирован",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFF5252)
                    )
                    Text(
                        text = "KuoteX Moderation",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Доступ к аккаунту ${user.displayName} (${user.username}) приостановлен администрацией в соответствии с правилами сообщества.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFFFF1744).copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, Color(0xFFFF1744).copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Причина блокировки:",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFF5252)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = user.blockReason ?: "Нарушение правил сообщества",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (user.blockedBy != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Модератор: ${user.blockedBy}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF1744))
            ) {
                Text("Понятно", color = Color.White)
            }
        }
    )
}

private suspend fun checkAndCompleteAuth(
    context: Context,
    user: FirebaseUserInfo,
    onBlocked: (com.example.data.RegisteredUserRole) -> Unit,
    onSuccess: (String) -> Unit
) {
    val blockInfo = withContext(Dispatchers.IO) {
        com.example.data.FirestoreUserRoleManager.getUserBlockInfo(user.uid)
            ?: user.email?.let { com.example.data.FirestoreUserRoleManager.getUserBlockInfo(it) }
            ?: user.phoneNumber?.let { com.example.data.FirestoreUserRoleManager.getUserBlockInfo(it) }
    }
    if (blockInfo != null && blockInfo.isBlocked) {
        FirebaseAuthManager.signOut(context)
        onBlocked(blockInfo)
    } else {
        onSuccess(user.uid)
    }
}

@Composable
fun LoginScreen(
    context: Context = LocalContext.current,
    accounts: List<UserAccount>,
    onLoginSuccess: (String) -> Unit,
    viewModel: AppViewModel? = null,
    forceManualLogin: Boolean = false,
    onNavigateToRegister: (() -> Unit)? = null,
    showBackdrop: Boolean = true,
    languageCode: String = "ru",
    onLanguageChange: (String) -> Unit = {}
) {
    var localLang by remember(languageCode) { mutableStateOf(languageCode) }
    val copy = remember(localLang) { AuthLocalizations.forCode(localLang) }

    var authMethod by remember { mutableStateOf(AuthInputMethod.PHONE) }
    var isLoading by remember { mutableStateOf(false) }
    var isAutoChecking by remember { mutableStateOf(!forceManualLogin) }
    var statusMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var blockedUserRecord by remember { mutableStateOf<com.example.data.RegisteredUserRole?>(null) }

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var emailTouched by remember { mutableStateOf(false) }

    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var isSendingReset by remember { mutableStateOf(false) }
    var resetFeedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    var selectedCountry by remember { mutableStateOf(CountryPhoneHelper.defaultCountry) }
    var phoneDigits by remember { mutableStateOf("") }
    var phoneError by remember { mutableStateOf(false) }
    var showCountryPicker by remember { mutableStateOf(false) }
    var verificationId by remember { mutableStateOf<String?>(null) }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var smsCode by remember { mutableStateOf("") }
    var resendSeconds by remember { mutableIntStateOf(0) }
    var resendTrigger by remember { mutableIntStateOf(0) }

    val scope = rememberCoroutineScope()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    LaunchedEffect(verificationId, resendTrigger) {
        if (verificationId != null) {
            resendSeconds = 60
            while (resendSeconds > 0) {
                delay(1000)
                resendSeconds--
            }
        }
    }

    LaunchedEffect(forceManualLogin) {
        if (!forceManualLogin) {
            val alreadySignedIn = FirebaseAuthManager.currentUser.value
            if (alreadySignedIn != null) {
                isAutoChecking = false
                checkAndCompleteAuth(
                    context = context,
                    user = alreadySignedIn,
                    onBlocked = { blockedUserRecord = it },
                    onSuccess = onLoginSuccess
                )
                return@LaunchedEffect
            }
            isAutoChecking = true
            try {
                val result = if (viewModel != null) {
                    viewModel.attemptAutoSignIn(context)
                } else {
                    FirebaseAuthManager.attemptAutoSignIn(context)
                }
                if (result is AuthResult.Success) {
                    checkAndCompleteAuth(
                        context = context,
                        user = result.data,
                        onBlocked = { blockedUserRecord = it },
                        onSuccess = onLoginSuccess
                    )
                }
            } finally {
                isAutoChecking = false
            }
        } else {
            isAutoChecking = false
        }
    }

    if (blockedUserRecord != null) {
        TelegramModerationBlockedDialog(
            user = blockedUserRecord!!,
            onDismiss = { blockedUserRecord = null }
        )
    }

    if (showCountryPicker) {
        CountryCodePickerBottomSheet(
            selectedCountry = selectedCountry,
            onSelect = { selectedCountry = it },
            onDismiss = { showCountryPicker = false },
            title = copy.countryPickerTitle,
            searchLabel = copy.countrySearchLabel
        )
    }

    if (showForgotPasswordDialog) {
        AuthForgotPasswordDialog(
            initialEmail = email,
            copy = copy,
            isSending = isSendingReset,
            feedback = resetFeedback,
            onSendReset = { targetEmail ->
                if (!isValidEmailFormat(targetEmail)) {
                    resetFeedback = copy.invalidEmailError to true
                    return@AuthForgotPasswordDialog
                }
                scope.launch {
                    isSendingReset = true
                    resetFeedback = null
                    val resetRes = if (viewModel != null) {
                        viewModel.sendPasswordReset(targetEmail, context)
                    } else {
                        FirebaseAuthManager.sendPasswordReset(targetEmail, context)
                    }
                    isSendingReset = false
                    resetFeedback = when (resetRes) {
                        is AuthResult.Success -> {
                            email = targetEmail.trim()
                            copy.resetPasswordSuccess(targetEmail.trim()) to false
                        }
                        is AuthResult.Error -> resetRes.message to true
                    }
                }
            },
            onDismiss = {
                showForgotPasswordDialog = false
                resetFeedback = null
            }
        )
    }

    fun submitEmailLogin() {
        if (isLoading) return
        emailTouched = true
        if (!isValidEmailFormat(email)) {
            statusMessage = copy.invalidEmailError to true
            return
        }
        if (password.isBlank()) {
            statusMessage = copy.passwordLengthError to true
            return
        }
        scope.launch {
            isLoading = true
            statusMessage = null
            try {
                val result = if (viewModel != null) {
                    viewModel.signInWithEmail(email, password, context)
                } else {
                    FirebaseAuthManager.signInWithEmail(email, password, context)
                }
                when (result) {
                    is AuthResult.Success -> {
                        checkAndCompleteAuth(context, result.data, { blockedUserRecord = it }, onLoginSuccess)
                    }
                    is AuthResult.Error -> {
                        statusMessage = result.message to true
                    }
                }
            } finally {
                isLoading = false
            }
        }
    }

    fun sendSmsCode(isResend: Boolean = false) {
        if (isLoading) return
        val cleanDigits = phoneDigits.filter { it.isDigit() }
        if (cleanDigits.length < 7) {
            phoneError = true
            statusMessage = copy.invalidPhoneError to true
            return
        }
        phoneError = false
        val fullPhone = "${selectedCountry.dialCode}$cleanDigits"
        scope.launch {
            isLoading = true
            statusMessage = null
            try {
                val result = if (viewModel != null) {
                    viewModel.sendPhoneVerificationCode(
                        context = context,
                        phoneNumberE164 = fullPhone,
                        resendToken = if (isResend) resendToken else null
                    )
                } else {
                    FirebaseAuthManager.sendPhoneVerificationCode(
                        context = context,
                        phoneNumberE164 = fullPhone,
                        resendToken = if (isResend) resendToken else null
                    )
                }
                when (result) {
                    is PhoneVerificationResult.CodeSent -> {
                        verificationId = result.verificationId
                        resendToken = result.resendToken
                        smsCode = ""
                        resendTrigger++
                        if (isResend) {
                            statusMessage = copy.newCodeSentToast(fullPhone) to false
                        }
                    }
                    is PhoneVerificationResult.InstantVerified -> {
                        checkAndCompleteAuth(context, result.user, { blockedUserRecord = it }, onLoginSuccess)
                    }
                    is PhoneVerificationResult.Error -> {
                        statusMessage = result.message to true
                    }
                }
            } finally {
                isLoading = false
            }
        }
    }

    fun submitSmsCode() {
        val currentVerificationId = verificationId ?: return
        if (isLoading || smsCode.length < 6) return
        scope.launch {
            isLoading = true
            statusMessage = null
            try {
                val result = if (viewModel != null) {
                    viewModel.verifyPhoneCode(currentVerificationId, smsCode, displayName = null, context = context)
                } else {
                    FirebaseAuthManager.verifyPhoneCode(currentVerificationId, smsCode, context = context)
                }
                when (result) {
                    is AuthResult.Success -> {
                        checkAndCompleteAuth(context, result.data, { blockedUserRecord = it }, onLoginSuccess)
                    }
                    is AuthResult.Error -> {
                        statusMessage = result.message to true
                    }
                }
            } finally {
                isLoading = false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (showBackdrop) {
            LuxuryAuthBackdrop()
        }

        if (isAutoChecking) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                NeonLoadingSpinner(size = 76.dp, color = AuthChampagneMuted)
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 440.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (forceManualLogin && accounts.isNotEmpty()) {
                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { viewModel?.clearAddingAccount() }
                                .testTag("cancel_add_account_button"),
                            shape = CircleShape,
                            color = AuthFieldContainer,
                            border = BorderStroke(0.75.dp, AuthGlassBorder)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = copy.backToAccountLabel,
                                    tint = AuthTextPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.size(48.dp))
                    }

                    CompactLanguagePill(
                        selectedCode = localLang,
                        onLanguageSelected = {
                            localLang = it
                            onLanguageChange(it)
                        }
                    )
                }

                Spacer(Modifier.height(14.dp))

                Column(
                    modifier = Modifier.widthIn(max = 440.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AuthMinimalBrandMark()
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = if (forceManualLogin) copy.addAccountTitle else copy.welcomeTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = AuthTextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = copy.loginSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AuthTextSecondary,
                        textAlign = TextAlign.Center
                    )
                }

                if (accounts.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    AuthSavedAccountsBar(
                        accounts = accounts,
                        copy = copy,
                        onAccountClick = { selected ->
                            if (forceManualLogin && FirebaseAuthManager.currentUser.value?.uid == selected.id) {
                                viewModel?.clearAddingAccount()
                                onLoginSuccess(selected.id)
                            } else if (selected.phoneNumber.isNotBlank()) {
                                authMethod = AuthInputMethod.PHONE
                                val (detected, digits) = normalizePhoneInput(selected.phoneNumber, selectedCountry)
                                selectedCountry = detected
                                phoneDigits = digits
                                verificationId = null
                                smsCode = ""
                                statusMessage = null
                            } else if (selected.username.isNotBlank()) {
                                authMethod = AuthInputMethod.EMAIL
                                statusMessage = null
                            }
                        },
                        modifier = Modifier.widthIn(max = 440.dp)
                    )
                }

                Spacer(Modifier.height(20.dp))

                AuthGlassCard(modifier = Modifier.widthIn(max = 440.dp)) {
                    AuthMethodSegmentedSwitch(
                        selected = authMethod,
                        onSelect = {
                            focusManager.clearFocus(force = true)
                            authMethod = it
                            statusMessage = null
                            phoneError = false
                        },
                        phoneLabel = copy.phoneTab,
                        emailLabel = copy.emailTab
                    )

                    Spacer(Modifier.height(20.dp))

                    AnimatedVisibility(
                        visible = statusMessage != null,
                        enter = fadeIn(tween(180)) + expandVertically(),
                        exit = fadeOut(tween(140)) + shrinkVertically()
                    ) {
                        statusMessage?.let { (msg, isErr) ->
                            AuthStatusBanner(
                                message = msg,
                                isError = isErr,
                                modifier = Modifier.padding(bottom = 16.dp)
                            )
                        }
                    }

                    AuthModeTransition(targetState = authMethod) { mode ->
                        when (mode) {
                            AuthInputMethod.PHONE -> {
                                AnimatedContent(
                                    targetState = verificationId != null,
                                    transitionSpec = {
                                        fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                                    },
                                    label = "PhoneOtpTransition"
                                ) { awaitingCode ->
                                    if (!awaitingCode) {
                                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                            AuthPhoneNumberRow(
                                                selectedCountry = selectedCountry,
                                                nationalPhoneDigits = phoneDigits,
                                                onPhoneInputChanged = { input ->
                                                    val (country, digits) = normalizePhoneInput(input, selectedCountry)
                                                    selectedCountry = country
                                                    phoneDigits = digits
                                                    phoneError = false
                                                },
                                                onOpenCountryPicker = { showCountryPicker = true },
                                                onSubmit = { sendSmsCode() },
                                                phoneLabel = copy.phoneNumberLabel,
                                                isError = phoneError
                                            )

                                            AuthPrimaryButton(
                                                text = copy.sendCodeButton,
                                                isLoading = isLoading,
                                                onClick = { sendSmsCode() },
                                                modifier = Modifier.testTag("send_sms_code_button")
                                            )
                                        }
                                    } else {
                                        val formattedPhone = "${selectedCountry.dialCode} ${
                                            CountryPhoneHelper.formatNationalNumber(phoneDigits, selectedCountry.mask)
                                        }"
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column {
                                                    Text(
                                                        text = copy.codeSentTo,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = AuthTextSecondary
                                                    )
                                                    Text(
                                                        text = formattedPhone,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = AuthTextPrimary
                                                    )
                                                }
                                                TextButton(
                                                    onClick = {
                                                        verificationId = null
                                                        smsCode = ""
                                                        statusMessage = null
                                                    },
                                                    modifier = Modifier.testTag("change_phone_button")
                                                ) {
                                                    Text(copy.changeLabel, color = AuthChampagneMuted)
                                                }
                                            }

                                            AuthSmsOtpInput(
                                                code = smsCode,
                                                onCodeChanged = { smsCode = it },
                                                onDone = { submitSmsCode() },
                                                autoSubmitOnComplete = true
                                            )

                                            AuthPrimaryButton(
                                                text = copy.verifyAndLoginButton,
                                                isLoading = isLoading,
                                                enabled = smsCode.length == 6,
                                                onClick = { submitSmsCode() },
                                                modifier = Modifier.testTag("verify_sms_code_button")
                                            )

                                            TextButton(
                                                onClick = { if (resendSeconds == 0) sendSmsCode(isResend = true) },
                                                enabled = resendSeconds == 0 && !isLoading,
                                                modifier = Modifier.testTag("resend_sms_button")
                                            ) {
                                                Text(
                                                    text = if (resendSeconds > 0) {
                                                        copy.resendInSeconds(resendSeconds)
                                                    } else {
                                                        copy.resendCodeButton
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (resendSeconds > 0) AuthTextSecondary else AuthChampagneMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            AuthInputMethod.EMAIL -> {
                                val emailValid = isValidEmailFormat(email)
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    AuthOutlinedField(
                                        value = email,
                                        onValueChange = {
                                            email = it
                                            emailTouched = true
                                        },
                                        label = copy.emailLabel,
                                        placeholder = "name@example.com",
                                        leadingIcon = Icons.Filled.Email,
                                        isValid = emailValid,
                                        isError = emailTouched && email.isNotEmpty() && !emailValid,
                                        supportingText = if (emailTouched && email.isNotEmpty() && !emailValid) {
                                            copy.invalidEmailError
                                        } else null,
                                        keyboardType = KeyboardType.Email,
                                        imeAction = ImeAction.Next,
                                        modifier = Modifier.testTag("login_email_input")
                                    )

                                    AuthOutlinedField(
                                        value = password,
                                        onValueChange = { password = it },
                                        label = copy.passwordLabel,
                                        leadingIcon = Icons.Filled.Lock,
                                        isPassword = true,
                                        keyboardType = KeyboardType.Password,
                                        imeAction = ImeAction.Done,
                                        onImeAction = { submitEmailLogin() },
                                        modifier = Modifier.testTag("login_password_input")
                                    )

                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        TextButton(
                                            onClick = {
                                                resetFeedback = null
                                                showForgotPasswordDialog = true
                                            },
                                            modifier = Modifier
                                                .align(Alignment.CenterEnd)
                                                .testTag("forgot_password_button")
                                        ) {
                                            Text(
                                                text = copy.forgotPassword,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = AuthChampagneMuted
                                            )
                                        }
                                    }

                                    AuthPrimaryButton(
                                        text = copy.loginButton,
                                        isLoading = isLoading,
                                        onClick = { submitEmailLogin() },
                                        modifier = Modifier.testTag("email_sign_in_button")
                                    )
                                }
                            }
                        }
                    }

                    AuthGoogleSecondaryButton(
                        isLoading = isLoading,
                        orLabel = copy.orLabel,
                        buttonText = copy.continueWithGoogle,
                        onClick = {
                            if (isLoading) return@AuthGoogleSecondaryButton
                            scope.launch {
                                isLoading = true
                                statusMessage = null
                                try {
                                    val result = if (viewModel != null) {
                                        viewModel.signInWithGoogle(context)
                                    } else {
                                        FirebaseAuthManager.signInWithGoogle(context)
                                    }
                                    when (result) {
                                        is AuthResult.Success -> {
                                            checkAndCompleteAuth(context, result.data, { blockedUserRecord = it }, onLoginSuccess)
                                        }
                                        is AuthResult.Error -> {
                                            if (result.code != "CANCELLED") {
                                                statusMessage = result.message to true
                                            }
                                        }
                                    }
                                } finally {
                                    isLoading = false
                                }
                            }
                        }
                    )

                    if (onNavigateToRegister != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = copy.noAccountPrompt,
                                style = MaterialTheme.typography.bodySmall,
                                color = AuthTextSecondary
                            )
                            TextButton(
                                onClick = {
                                    focusManager.clearFocus(force = true)
                                    onNavigateToRegister()
                                },
                                modifier = Modifier.testTag("go_to_register_button")
                            ) {
                                Text(
                                    text = copy.createLink,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AuthChampagneMuted
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = AuthChampagneMuted.copy(alpha = 0.75f),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = copy.securityFooterLogin,
                        style = MaterialTheme.typography.labelSmall,
                        color = AuthTextSecondary.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}

@Composable
fun RegistrationScreen(
    context: Context = LocalContext.current,
    onRegisterSuccess: (String) -> Unit,
    onNavigateToLogin: () -> Unit,
    viewModel: AppViewModel? = null,
    showBackdrop: Boolean = true,
    languageCode: String = "ru",
    onLanguageChange: (String) -> Unit = {}
) {
    BackHandler { onNavigateToLogin() }

    var localLang by remember(languageCode) { mutableStateOf(languageCode) }
    val copy = remember(localLang) { AuthLocalizations.forCode(localLang) }

    var authMethod by remember { mutableStateOf(AuthInputMethod.PHONE) }
    var isLoading by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var blockedUserRecord by remember { mutableStateOf<com.example.data.RegisteredUserRole?>(null) }

    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var avatarUri by remember { mutableStateOf<String?>(null) }
    var acceptedTerms by remember { mutableStateOf(true) }
    var showTermsDialog by remember { mutableStateOf(false) }

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    var selectedCountry by remember { mutableStateOf(CountryPhoneHelper.defaultCountry) }
    var phoneDigits by remember { mutableStateOf("") }
    var phoneError by remember { mutableStateOf(false) }
    var showCountryPicker by remember { mutableStateOf(false) }
    var verificationId by remember { mutableStateOf<String?>(null) }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var smsCode by remember { mutableStateOf("") }
    var resendSeconds by remember { mutableIntStateOf(0) }
    var resendTrigger by remember { mutableIntStateOf(0) }

    val scope = rememberCoroutineScope()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    val cleanUsername = username.trim().removePrefix("@").lowercase()
    val usernameInvalid = cleanUsername.isNotEmpty() && !isValidUsernameFormat(cleanUsername)

    LaunchedEffect(verificationId, resendTrigger) {
        if (verificationId != null) {
            resendSeconds = 60
            while (resendSeconds > 0) {
                delay(1000)
                resendSeconds--
            }
        }
    }

    if (blockedUserRecord != null) {
        TelegramModerationBlockedDialog(
            user = blockedUserRecord!!,
            onDismiss = { blockedUserRecord = null }
        )
    }

    if (showTermsDialog) {
        AuthTermsDialog(
            copy = copy,
            onDismiss = { showTermsDialog = false }
        )
    }

    if (showCountryPicker) {
        CountryCodePickerBottomSheet(
            selectedCountry = selectedCountry,
            onSelect = { selectedCountry = it },
            onDismiss = { showCountryPicker = false },
            title = copy.countryPickerTitle,
            searchLabel = copy.countrySearchLabel
        )
    }

    fun validateCommonFields(): Boolean {
        if (displayName.trim().isEmpty()) {
            statusMessage = copy.nameRequiredError to true
            return false
        }
        if (usernameInvalid) {
            statusMessage = copy.usernameInvalidError to true
            return false
        }
        if (!acceptedTerms) {
            statusMessage = copy.acceptTermsRequiredError to true
            return false
        }
        return true
    }

    fun submitEmailRegistration() {
        if (isLoading) return
        if (!validateCommonFields()) return
        if (!isValidEmailFormat(email)) {
            statusMessage = copy.invalidEmailError to true
            return
        }
        if (password.length < 6) {
            statusMessage = copy.passwordLengthError to true
            return
        }
        if (password != confirmPassword) {
            statusMessage = copy.passwordMismatchError to true
            return
        }
        scope.launch {
            isLoading = true
            statusMessage = null
            try {
                val preferredHandle = cleanUsername.takeIf { it.isNotEmpty() }
                val result = if (viewModel != null) {
                    viewModel.registerWithEmail(
                        email = email,
                        password = password,
                        displayName = displayName.trim(),
                        context = context,
                        preferredUsername = preferredHandle,
                        preferredPhotoUri = avatarUri
                    )
                } else {
                    FirebaseAuthManager.registerWithEmail(email, password, displayName.trim(), context)
                }
                when (result) {
                    is AuthResult.Success -> {
                        checkAndCompleteAuth(context, result.data, { blockedUserRecord = it }, onRegisterSuccess)
                    }
                    is AuthResult.Error -> {
                        statusMessage = result.message to true
                    }
                }
            } finally {
                isLoading = false
            }
        }
    }

    fun sendPhoneCode(isResend: Boolean = false) {
        if (isLoading) return
        if (!validateCommonFields()) return
        val cleanDigits = phoneDigits.filter { it.isDigit() }
        if (cleanDigits.length < 7) {
            phoneError = true
            statusMessage = copy.invalidPhoneError to true
            return
        }
        phoneError = false
        val fullPhone = "${selectedCountry.dialCode}$cleanDigits"
        val preferredHandle = cleanUsername.takeIf { it.isNotEmpty() }
        scope.launch {
            isLoading = true
            statusMessage = null
            try {
                val result = if (viewModel != null) {
                    viewModel.sendPhoneVerificationCode(
                        context = context,
                        phoneNumberE164 = fullPhone,
                        displayName = displayName.trim(),
                        resendToken = if (isResend) resendToken else null,
                        preferredUsername = preferredHandle,
                        preferredPhotoUri = avatarUri
                    )
                } else {
                    FirebaseAuthManager.sendPhoneVerificationCode(
                        context = context,
                        phoneNumberE164 = fullPhone,
                        displayName = displayName.trim(),
                        resendToken = if (isResend) resendToken else null
                    )
                }
                when (result) {
                    is PhoneVerificationResult.CodeSent -> {
                        verificationId = result.verificationId
                        resendToken = result.resendToken
                        smsCode = ""
                        resendTrigger++
                        if (isResend) {
                            statusMessage = copy.newCodeSentToast(fullPhone) to false
                        }
                    }
                    is PhoneVerificationResult.InstantVerified -> {
                        checkAndCompleteAuth(context, result.user, { blockedUserRecord = it }, onRegisterSuccess)
                    }
                    is PhoneVerificationResult.Error -> {
                        statusMessage = result.message to true
                    }
                }
            } finally {
                isLoading = false
            }
        }
    }

    fun verifyPhoneRegistration() {
        val currentVerificationId = verificationId ?: return
        if (isLoading || smsCode.length < 6) return
        val preferredHandle = cleanUsername.takeIf { it.isNotEmpty() }
        scope.launch {
            isLoading = true
            statusMessage = null
            try {
                val result = if (viewModel != null) {
                    viewModel.verifyPhoneCode(
                        verificationId = currentVerificationId,
                        smsCode = smsCode,
                        displayName = displayName.trim(),
                        context = context,
                        preferredUsername = preferredHandle,
                        preferredPhotoUri = avatarUri
                    )
                } else {
                    FirebaseAuthManager.verifyPhoneCode(currentVerificationId, smsCode, displayName.trim(), context)
                }
                when (result) {
                    is AuthResult.Success -> {
                        checkAndCompleteAuth(context, result.data, { blockedUserRecord = it }, onRegisterSuccess)
                    }
                    is AuthResult.Error -> {
                        statusMessage = result.message to true
                    }
                }
            } finally {
                isLoading = false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (showBackdrop) {
            LuxuryAuthBackdrop()
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            focusManager.clearFocus(force = true)
                            onNavigateToLogin()
                        }
                        .testTag("register_back_button"),
                    shape = CircleShape,
                    color = AuthFieldContainer,
                    border = BorderStroke(0.75.dp, AuthGlassBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = copy.signInLink,
                            tint = AuthTextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                CompactLanguagePill(
                    selectedCode = localLang,
                    onLanguageSelected = {
                        localLang = it
                        onLanguageChange(it)
                    }
                )
            }

            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier.widthIn(max = 440.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AuthAvatarSelector(
                    displayName = displayName,
                    photoUri = avatarUri,
                    onPhotoSelected = { avatarUri = it },
                    copy = copy
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = copy.registerTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AuthTextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = copy.registerSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AuthTextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(18.dp))

            AuthGlassCard(modifier = Modifier.widthIn(max = 440.dp)) {
                AuthMethodSegmentedSwitch(
                    selected = authMethod,
                    onSelect = {
                        focusManager.clearFocus(force = true)
                        authMethod = it
                        statusMessage = null
                        phoneError = false
                    },
                    phoneLabel = copy.phoneTab,
                    emailLabel = copy.emailTab
                )

                Spacer(Modifier.height(18.dp))

                AnimatedVisibility(
                    visible = statusMessage != null,
                    enter = fadeIn(tween(180)) + expandVertically(),
                    exit = fadeOut(tween(140)) + shrinkVertically()
                ) {
                    statusMessage?.let { (msg, isErr) ->
                        AuthStatusBanner(
                            message = msg,
                            isError = isErr,
                            modifier = Modifier.padding(bottom = 14.dp)
                        )
                    }
                }

                AuthModeTransition(targetState = authMethod) { mode ->
                    when (mode) {
                        AuthInputMethod.PHONE -> {
                            AnimatedContent(
                                targetState = verificationId != null,
                                transitionSpec = {
                                    fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                                },
                                label = "RegisterPhoneOtpTransition"
                            ) { awaitingCode ->
                                if (!awaitingCode) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        AuthOutlinedField(
                                            value = displayName,
                                            onValueChange = { displayName = it },
                                            label = copy.displayNameLabel,
                                            placeholder = copy.displayNamePlaceholder,
                                            leadingIcon = Icons.Filled.Person,
                                            isValid = displayName.trim().length >= 2,
                                            imeAction = ImeAction.Next,
                                            modifier = Modifier.testTag("register_name_input")
                                        )

                                        AuthOutlinedField(
                                            value = username,
                                            onValueChange = { raw ->
                                                username = raw.filter { it.isLetterOrDigit() || it == '_' }.take(24)
                                            },
                                            label = copy.usernameLabel,
                                            placeholder = copy.usernamePlaceholder,
                                            prefixText = "@",
                                            leadingIcon = Icons.Filled.AlternateEmail,
                                            isValid = cleanUsername.isNotEmpty() && !usernameInvalid,
                                            isError = usernameInvalid,
                                            supportingText = if (usernameInvalid) {
                                                copy.usernameInvalidError
                                            } else if (cleanUsername.isNotEmpty()) {
                                                "t.me/$cleanUsername"
                                            } else {
                                                copy.usernameHint
                                            },
                                            imeAction = ImeAction.Next,
                                            modifier = Modifier.testTag("register_username_input")
                                        )

                                        AuthPhoneNumberRow(
                                            selectedCountry = selectedCountry,
                                            nationalPhoneDigits = phoneDigits,
                                            onPhoneInputChanged = { input ->
                                                val (country, digits) = normalizePhoneInput(input, selectedCountry)
                                                selectedCountry = country
                                                phoneDigits = digits
                                                phoneError = false
                                            },
                                            onOpenCountryPicker = { showCountryPicker = true },
                                            onSubmit = { sendPhoneCode() },
                                            phoneLabel = copy.phoneNumberLabel,
                                            isError = phoneError
                                        )

                                        TermsConsentRow(
                                            checked = acceptedTerms,
                                            onCheckedChange = { acceptedTerms = it },
                                            copy = copy,
                                            onOpenTerms = { showTermsDialog = true }
                                        )

                                        AuthPrimaryButton(
                                            text = copy.sendSmsCodeButton,
                                            isLoading = isLoading,
                                            onClick = { sendPhoneCode() },
                                            modifier = Modifier.testTag("send_sms_code_button")
                                        )
                                    }
                                } else {
                                    val formattedPhone = "${selectedCountry.dialCode} ${
                                        CountryPhoneHelper.formatNationalNumber(phoneDigits, selectedCountry.mask)
                                    }"
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(
                                                    text = copy.confirmNumberLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = AuthTextSecondary
                                                )
                                                Text(
                                                    text = formattedPhone,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = AuthTextPrimary
                                                )
                                            }
                                            TextButton(
                                                onClick = {
                                                    verificationId = null
                                                    smsCode = ""
                                                    statusMessage = null
                                                },
                                                modifier = Modifier.testTag("change_phone_button")
                                            ) {
                                                Text(copy.changeLabel, color = AuthChampagneMuted)
                                            }
                                        }

                                        AuthSmsOtpInput(
                                            code = smsCode,
                                            onCodeChanged = { smsCode = it },
                                            onDone = { verifyPhoneRegistration() },
                                            autoSubmitOnComplete = true
                                        )

                                        AuthPrimaryButton(
                                            text = copy.finishRegistrationButton,
                                            isLoading = isLoading,
                                            enabled = smsCode.length == 6,
                                            onClick = { verifyPhoneRegistration() },
                                            modifier = Modifier.testTag("verify_sms_code_button")
                                        )

                                        TextButton(
                                            onClick = { if (resendSeconds == 0) sendPhoneCode(isResend = true) },
                                            enabled = resendSeconds == 0 && !isLoading,
                                            modifier = Modifier.testTag("resend_sms_button")
                                        ) {
                                            Text(
                                                text = if (resendSeconds > 0) {
                                                    copy.resendInSeconds(resendSeconds)
                                                } else {
                                                    copy.resendCodeButton
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (resendSeconds > 0) AuthTextSecondary else AuthChampagneMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        AuthInputMethod.EMAIL -> {
                            val emailValid = isValidEmailFormat(email)
                            val passwordsMismatch = confirmPassword.isNotEmpty() && confirmPassword != password
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                AuthOutlinedField(
                                    value = displayName,
                                    onValueChange = { displayName = it },
                                    label = copy.displayNameLabel,
                                    placeholder = copy.displayNamePlaceholder,
                                    leadingIcon = Icons.Filled.Person,
                                    isValid = displayName.trim().length >= 2,
                                    imeAction = ImeAction.Next,
                                    modifier = Modifier.testTag("register_name_input")
                                )

                                AuthOutlinedField(
                                    value = username,
                                    onValueChange = { raw ->
                                        username = raw.filter { it.isLetterOrDigit() || it == '_' }.take(24)
                                    },
                                    label = copy.usernameLabel,
                                    placeholder = copy.usernamePlaceholder,
                                    prefixText = "@",
                                    leadingIcon = Icons.Filled.AlternateEmail,
                                    isValid = cleanUsername.isNotEmpty() && !usernameInvalid,
                                    isError = usernameInvalid,
                                    supportingText = if (usernameInvalid) {
                                        copy.usernameInvalidError
                                    } else if (cleanUsername.isNotEmpty()) {
                                        "t.me/$cleanUsername"
                                    } else {
                                        copy.usernameHint
                                    },
                                    imeAction = ImeAction.Next,
                                    modifier = Modifier.testTag("register_username_input")
                                )

                                AuthOutlinedField(
                                    value = email,
                                    onValueChange = { email = it },
                                    label = copy.emailLabel,
                                    placeholder = "name@example.com",
                                    leadingIcon = Icons.Filled.Email,
                                    isValid = emailValid,
                                    isError = email.isNotEmpty() && !emailValid,
                                    supportingText = if (email.isNotEmpty() && !emailValid) copy.invalidEmailError else null,
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next,
                                    modifier = Modifier.testTag("register_email_input")
                                )

                                AuthOutlinedField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = copy.passwordMinLabel,
                                    leadingIcon = Icons.Filled.Lock,
                                    isPassword = true,
                                    isError = password.isNotEmpty() && password.length < 6,
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Next,
                                    modifier = Modifier.testTag("register_password_input")
                                )

                                AuthPasswordStrengthMeter(
                                    password = password,
                                    copy = copy
                                )

                                AuthOutlinedField(
                                    value = confirmPassword,
                                    onValueChange = { confirmPassword = it },
                                    label = copy.confirmPasswordLabel,
                                    leadingIcon = Icons.Filled.Lock,
                                    isPassword = true,
                                    isValid = confirmPassword.isNotEmpty() && confirmPassword == password && password.length >= 6,
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done,
                                    onImeAction = { submitEmailRegistration() },
                                    isError = passwordsMismatch,
                                    supportingText = if (passwordsMismatch) copy.passwordMismatchError else null,
                                    modifier = Modifier.testTag("register_confirm_password_input")
                                )

                                TermsConsentRow(
                                    checked = acceptedTerms,
                                    onCheckedChange = { acceptedTerms = it },
                                    copy = copy,
                                    onOpenTerms = { showTermsDialog = true }
                                )

                                AuthPrimaryButton(
                                    text = copy.createAccountButton,
                                    isLoading = isLoading,
                                    onClick = { submitEmailRegistration() },
                                    modifier = Modifier.testTag("email_register_button")
                                )
                            }
                        }
                    }
                }

                AuthGoogleSecondaryButton(
                    isLoading = isLoading,
                    orLabel = copy.orLabel,
                    buttonText = copy.continueWithGoogle,
                    onClick = {
                        if (isLoading) return@AuthGoogleSecondaryButton
                        if (usernameInvalid) {
                            statusMessage = copy.usernameInvalidError to true
                            return@AuthGoogleSecondaryButton
                        }
                        scope.launch {
                            isLoading = true
                            statusMessage = null
                            try {
                                val result = if (viewModel != null) {
                                    viewModel.signInWithGoogle(
                                        context,
                                        preferredUsername = cleanUsername.takeIf { it.isNotEmpty() }
                                    )
                                } else {
                                    FirebaseAuthManager.signInWithGoogle(context)
                                }
                                when (result) {
                                    is AuthResult.Success -> {
                                        checkAndCompleteAuth(context, result.data, { blockedUserRecord = it }, onRegisterSuccess)
                                    }
                                    is AuthResult.Error -> {
                                        if (result.code != "CANCELLED") {
                                            statusMessage = result.message to true
                                        }
                                    }
                                }
                            } finally {
                                isLoading = false
                            }
                        }
                    }
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = copy.alreadyHaveAccountPrompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = AuthTextSecondary
                    )
                    TextButton(
                        onClick = {
                            focusManager.clearFocus(force = true)
                            onNavigateToLogin()
                        },
                        modifier = Modifier.testTag("go_to_login_button")
                    ) {
                        Text(
                            text = copy.signInLink,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = AuthChampagneMuted
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = AuthChampagneMuted.copy(alpha = 0.75f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = copy.securityFooterRegister,
                    style = MaterialTheme.typography.labelSmall,
                    color = AuthTextSecondary.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun TermsConsentRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    copy: AuthCopy,
    onOpenTerms: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = AuthChampagneAccent,
                uncheckedColor = AuthTextSecondary,
                checkmarkColor = AuthOnChampagne
            ),
            modifier = Modifier.testTag("register_terms_checkbox")
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable { onOpenTerms() }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = copy.termsPrefix + copy.termsLink,
                style = MaterialTheme.typography.labelSmall.copy(textDecoration = TextDecoration.Underline),
                color = AuthTextSecondary
            )
        }
    }
}

@Composable
fun LuxuryTwoFactorAuthScreen(
    onVerify: (String) -> Unit,
    onCancel: () -> Unit,
    languageCode: String = "ru"
) {
    val copy = remember(languageCode) { AuthLocalizations.forCode(languageCode) }
    var code by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        AuthGlassCard(modifier = Modifier.widthIn(max = 420.dp)) {
            AuthMinimalBrandMark()
            Spacer(Modifier.height(16.dp))
            Text(
                text = copy.twoFactorTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = AuthTextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = copy.twoFactorSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = AuthTextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))

            AuthSmsOtpInput(
                code = code,
                onCodeChanged = { code = it },
                onDone = { if (code.length == 6) onVerify(code) },
                autoSubmitOnComplete = true
            )

            Spacer(Modifier.height(20.dp))

            AuthPrimaryButton(
                text = copy.twoFactorVerifyButton,
                isLoading = false,
                enabled = code.length == 6,
                onClick = { onVerify(code) },
                modifier = Modifier.testTag("two_factor_verify_button")
            )

            Spacer(Modifier.height(8.dp))

            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("two_factor_cancel_button")
            ) {
                Text(
                    text = copy.cancelLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = AuthTextSecondary
                )
            }
        }
    }
}
