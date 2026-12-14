package com.example.ui.phone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.auth.CountryCodePickerBottomSheet
import com.example.utils.CountryInfo
import com.example.utils.CountryPhoneHelper

@Composable
fun PhoneChangeScreen(
    onBack: () -> Unit,
    viewModel: PhoneChangeViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val back = { if (!viewModel.back()) onBack() }
    BackHandler(onBack = back)

    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colors = MaterialTheme.colorScheme.copy(
        background = if (dark) Color(0xFF212332) else Color.White,
        onBackground = if (dark) Color.White else Color(0xFF192132),
        primary = if (dark) Color(0xFF69B9FF) else Color(0xFF0867B9),
        onSurfaceVariant = if (dark) Color(0xFFB0B6C9) else Color(0xFF596376),
        outline = if (dark) Color(0xFF666D83) else Color(0xFF8993A7),
        error = if (dark) Color(0xFFFFB4AB) else Color(0xFFB3261E)
    )
    MaterialTheme(colorScheme = colors) {
        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = back, modifier = Modifier.align(Alignment.Start).padding(start = 4.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                }
                BoxWithConstraints(
                    Modifier.widthIn(max = 480.dp).fillMaxSize().padding(horizontal = 24.dp)
                ) {
                    // Keep the action above the IME. In very short landscape windows scroll it too.
                    val viewportHeight = maxHeight
                    val pinAction = viewportHeight >= 180.dp && when (state.step) {
                        PhoneStep.NUMBER, PhoneStep.CURRENT_CODE, PhoneStep.NEW_CODE -> true
                        else -> false
                    }
                    // Keep the draft when returning from verification, but never save one-time codes.
                    var countryId by rememberSaveable { mutableStateOf(CountryPhoneHelper.defaultCountry.id) }
                    var digits by rememberSaveable { mutableStateOf("") }
                    key(state.step) {
                        Column(
                            Modifier.fillMaxSize()
                                .then(if (pinAction) Modifier else Modifier.verticalScroll(rememberScrollState()).heightIn(min = viewportHeight))
                                .padding(vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            when (state.step) {
                                PhoneStep.INTRO -> Introduction(state, back, viewModel::continueToNumber)
                                PhoneStep.NUMBER -> NumberEntry(
                                    state = state,
                                    pinAction = pinAction,
                                    country = CountryPhoneHelper.countries.first { it.id == countryId },
                                    digits = digits,
                                    onEdit = { country, number ->
                                        countryId = country.id
                                        digits = number
                                        viewModel.clearError()
                                    },
                                    onSubmit = viewModel::submitNumber
                                )
                                PhoneStep.CURRENT_METHOD, PhoneStep.NEW_METHOD ->
                                    MethodSelection(state, viewModel::send)
                                PhoneStep.CURRENT_CODE, PhoneStep.NEW_CODE ->
                                    CodeEntry(state, viewModel, pinAction)
                                PhoneStep.SUCCESS -> {
                                    Spacer(Modifier.weight(1f))
                                    Icon(
                                        Icons.Default.CheckCircle, null,
                                        Modifier.size(96.dp), tint = colors.primary
                                    )
                                    Spacer(Modifier.height(20.dp))
                                    Heading("Номер подтверждён", "Теперь к Вашему аккаунту привязан номер ${displayPhone(state.newPhone)}.")
                                    ErrorMessage(state.error)
                                    Spacer(Modifier.weight(1f))
                                    PrimaryAction("Готово", busy = state.busy, onClick = back)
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
private fun ColumnScope.Introduction(state: PhoneChangeState, onKeep: () -> Unit, onContinue: () -> Unit) {
    var dialog by rememberSaveable { mutableStateOf(false) }
    val hasPhone = state.currentPhone.isNotBlank()
    val canVerify = hasPhone || state.emailHint.isNotBlank()
    val title = if (hasPhone) "Сменить номер" else "Добавить номер"

    Spacer(Modifier.weight(1f))
    PhoneDuck()
    Spacer(Modifier.height(20.dp))
    Heading(
        title,
        if (hasPhone) "Вы можете сменить номер телефона, привязанный к Вашему аккаунту. " +
            "Все Ваши сообщения, медиафайлы и контакты сохранятся."
        else "Привяжите номер телефона к Вашему аккаунту. Все Ваши сообщения, медиафайлы и контакты сохранятся."
    )
    ErrorMessage(state.error)
    if (!canVerify && !state.busy && state.error == null) {
        ErrorMessage("Нет доступных способов подтверждения. Чтобы добавить номер, нужна подтверждённая электронная почта.")
    }
    Spacer(Modifier.weight(1.2f))
    TextButton(onClick = onKeep, enabled = !state.busy) {
        Text(if (hasPhone) "Оставить ${displayPhone(state.currentPhone)}" else "Вернуться", textAlign = TextAlign.Center)
    }
    Spacer(Modifier.height(8.dp))
    PrimaryAction(title, enabled = canVerify, busy = state.busy) { dialog = true }

    if (dialog) {
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text(if (hasPhone) "Сменить номер?" else "Добавить номер?") },
            text = {
                Text("Кто сможет видеть Ваш новый номер и находить Вас по нему, зависит от настроек в разделе «Конфиденциальность» → «Номер телефона».")
            },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text("Отмена") } },
            confirmButton = {
                TextButton(onClick = { dialog = false; onContinue() }) {
                    Text(if (hasPhone) "Изменить" else "Добавить")
                }
            }
        )
    }
}

@Composable
private fun ColumnScope.EntryFields(pinAction: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val scroll = if (pinAction) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier
    Column(scroll.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, content = content)
}

@Composable
private fun ColumnScope.NumberEntry(
    state: PhoneChangeState,
    pinAction: Boolean,
    country: CountryInfo,
    digits: String,
    onEdit: (CountryInfo, String) -> Unit,
    onSubmit: (String) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    var inputError by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(showPicker) { if (!showPicker) focus.requestFocus() }
    val submit = {
        if (!state.busy && inputError == null) {
            if (digits.isBlank()) inputError = "Введите номер телефона."
            else onSubmit(country.dialCode + digits)
        }
    }

    EntryFields(pinAction) {
        Heading("Новый номер", "На Ваш новый номер поступит звонок или SMS с кодом подтверждения.")
        Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Surface(
                onClick = { showPicker = true },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().testTag("country_code_selector"),
                color = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(country.flagEmoji, fontSize = 21.sp)
                    Text(country.nameRu, Modifier.weight(1f))
                    Text(country.dialCode, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Выбрать страну")
                }
            }
            Text(
                "Страна",
                Modifier.offset(x = 12.dp, y = (-8).dp)
                    .background(MaterialTheme.colorScheme.background).padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = digits,
            onValueChange = { input ->
                inputError = null
                val raw = input.filter { it in '0'..'9' }
                when {
                    input.trimStart().startsWith("+") -> {
                        val (detected, national) = CountryPhoneHelper.detectCountry("+$raw")
                        if (national == raw) {
                            onEdit(country, "")
                            inputError = "Выберите страну и введите номер без кода страны."
                        } else {
                            onEdit(if (country.dialCode == detected.dialCode) country else detected, national)
                        }
                    }
                    country.dialCode == "+7" && raw.length == 11 && raw.first() in "78" ->
                        onEdit(country, raw.drop(1))
                    else -> onEdit(country, raw)
                }
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("phone_number_input"),
            label = { Text("Номер телефона") },
            prefix = { Text(country.dialCode) },
            placeholder = { Text(country.mask) },
            visualTransformation = remember(country.mask) { phoneMask(country.mask) },
            singleLine = true,
            readOnly = state.busy,
            isError = inputError != null || state.error != null,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { submit() })
        )
        ErrorMessage(inputError ?: state.error)
    }
    Spacer(Modifier.height(16.dp))
    FilledIconButton(
        onClick = submit,
        enabled = !state.busy,
        modifier = Modifier.align(Alignment.End).size(56.dp)
    ) {
        if (state.busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        else Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Продолжить")
    }
    if (showPicker) {
        CountryCodePickerBottomSheet(
            selectedCountry = country,
            onSelect = {
                inputError = null
                onEdit(it, digits)
            },
            onDismiss = { showPicker = false }
        )
    }
}

private fun phoneMask(mask: String) = VisualTransformation { text ->
    val formatted = CountryPhoneHelper.formatNationalNumber(text.text, mask)
    val positions = formatted.indices.filter { formatted[it].isDigit() }
    TransformedText(AnnotatedString(formatted), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = positions.getOrNull(offset) ?: formatted.length
        override fun transformedToOriginal(offset: Int) = formatted.take(offset).count { it.isDigit() }
    })
}

private fun displayPhone(phone: String): String {
    val (country, digits) = CountryPhoneHelper.detectCountry(phone)
    if (country.dialCode + digits != phone) return phone
    return country.dialCode + " " + CountryPhoneHelper.formatNationalNumber(digits, country.mask)
}

@Composable
private fun MethodSelection(state: PhoneChangeState, onSelect: (PhoneMethod) -> Unit) {
    val current = state.step == PhoneStep.CURRENT_METHOD
    val phone = if (current) state.currentPhone else state.newPhone
    val methods = buildList {
        if (phone.isNotBlank()) {
            add(PhoneMethod.SMS)
            add(PhoneMethod.CALL)
        }
        if (current && state.emailHint.isNotBlank()) add(PhoneMethod.EMAIL)
    }
    Heading(
        if (current) "Подтвердите аккаунт" else "Подтвердите новый номер",
        when {
            methods.isEmpty() -> "Нет доступных способов подтверждения. Проверьте настройки аккаунта."
            current -> "Подтвердите, что аккаунт принадлежит Вам. Выберите, как получить код."
            else -> "Как получить код на номер ${displayPhone(phone)}?"
        }
    )
    methods.forEach { method ->
        val (icon, title) = when (method) {
            PhoneMethod.SMS -> Icons.Default.Sms to "SMS с кодом"
            PhoneMethod.CALL -> Icons.Default.Call to "Звонок для подтверждения"
            PhoneMethod.EMAIL -> Icons.Default.Email to "Электронная почта"
        }
        Surface(
            onClick = { onSelect(method) },
            modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
            enabled = !state.busy && state.retrySeconds <= 0,
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f),
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            Row(
                Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Medium)
                    Text(
                        if (method == PhoneMethod.EMAIL) state.emailHint else displayPhone(phone),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    if (state.busy) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
    else if (state.retrySeconds > 0) Countdown(state.retrySeconds)
    ErrorMessage(state.error)
}

@Composable
private fun ColumnScope.CodeEntry(state: PhoneChangeState, viewModel: PhoneChangeViewModel, pinAction: Boolean) {
    var code by remember { mutableStateOf("") }
    val current = state.step == PhoneStep.CURRENT_CODE
    val phone = displayPhone(if (current) state.currentPhone else state.newPhone)
    val call = state.method == PhoneMethod.CALL
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val ready = code.length == state.codeLength && code.isNotEmpty()
    val submit = { if (ready && !state.busy) viewModel.confirm(code) }

    EntryFields(pinAction) {
        Heading(
            if (current) "Подтверждение аккаунта" else "Подтверждение нового номера",
            when (state.method) {
                PhoneMethod.EMAIL -> "Введите код из письма, отправленного на ${state.emailHint}."
                PhoneMethod.CALL -> {
                    val digits = if (state.codeLength in 2..4) "цифры" else "цифр"
                    "На $phone поступит звонок. Введите последние ${state.codeLength} $digits номера, с которого Вам позвонят."
                }
                else -> "Введите код из SMS, отправленного на номер $phone."
            }
        )
        OutlinedTextField(
            value = code,
            onValueChange = {
                code = it.filter { char -> char in '0'..'9' }.take(state.codeLength)
                viewModel.clearError()
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("phone_change_code"),
            label = { Text(if (call) "Последние цифры номера" else "Код подтверждения") },
            placeholder = { Text("•".repeat(state.codeLength), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, letterSpacing = 6.sp) },
            textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center, letterSpacing = 6.sp),
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            singleLine = true,
            isError = state.error != null,
            readOnly = state.busy
        )
        ErrorMessage(state.error)
        Spacer(Modifier.height(8.dp))
        if (state.retrySeconds > 0) {
            Countdown(state.retrySeconds)
        } else {
            TextButton(enabled = !state.busy, onClick = {
                code = ""
                viewModel.resend()
            }) {
                Text(if (call) "Позвонить ещё раз" else "Отправить код ещё раз")
            }
        }
        if (!current || state.currentPhone.isNotBlank()) {
            TextButton(enabled = !state.busy, onClick = viewModel::changeMethod) {
                Text("Другой способ подтверждения", textAlign = TextAlign.Center)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    PrimaryAction("Подтвердить", enabled = ready, busy = state.busy, onClick = submit)
}

@Composable
private fun Countdown(seconds: Int) {
    Text(
        "Повторить через ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
        Modifier.padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun Heading(title: String, description: String) {
    Text(
        title,
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(12.dp))
    Text(
        description,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun ErrorMessage(message: String?) {
    if (message.isNullOrBlank()) return
    Text(
        message,
        modifier = Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun PrimaryAction(
    title: String,
    enabled: Boolean = true,
    busy: Boolean = false,
    onClick: () -> Unit
) {
    val blue = Brush.horizontalGradient(listOf(Color(0xFF1478CE), Color(0xFF395EDB)))
    Surface(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f),
        contentColor = if (enabled || busy) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Box(
            Modifier.then(if (enabled || busy) Modifier.background(blue) else Modifier)
                .heightIn(min = 54.dp).padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
            else Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PhoneDuck() {
    Canvas(Modifier.size(176.dp)) {
        scale(size.minDimension / 180f, pivot = Offset.Zero) {
            val yellow = Color(0xFFFFDF57)
            val orange = Color(0xFFFF933E)
            val ink = Color(0xFF432F38)
            val sky = Color(0xFF87D2FF)
            drawOval(Color.Black.copy(alpha = 0.12f), Offset(30f, 158f), Size(126f, 12f))
            drawCircle(sky.copy(alpha = 0.12f), 72f, Offset(87f, 91f))
            for (point in listOf(Offset(22f, 54f), Offset(148f, 36f), Offset(158f, 113f))) {
                rotate(45f, point) {
                    drawRoundRect(sky, point - Offset(5f, 5f), Size(10f, 10f), CornerRadius(2f))
                }
            }
            // Feet, body and the curl on top of the head.
            for (x in listOf(51f, 93f)) drawOval(orange, Offset(x, 148f), Size(34f, 16f))
            drawOval(
                Brush.verticalGradient(listOf(yellow, Color(0xFFFFB632)), 110f, 156f),
                Offset(38f, 75f), Size(98f, 83f)
            )
            drawOval(Color(0xFFFFF2AE), Offset(58f, 107f), Size(58f, 46f))
            drawPath(Path().apply {
                moveTo(75f, 28f)
                quadraticBezierTo(59f, 1f, 89f, 19f)
                quadraticBezierTo(113f, -2f, 99f, 31f)
                close()
            }, yellow)
            drawOval(
                Brush.verticalGradient(listOf(Color(0xFFFFEC77), yellow, Color(0xFFFFC338)), 25f, 105f),
                Offset(32f, 23f), Size(112f, 88f)
            )
            drawOval(Color(0xFFFFF9BC), Offset(58f, 34f), Size(18f, 7f))
            for (x in listOf(74f, 115f)) {
                drawOval(ink, Offset(x - 5f, 57f), Size(10f, 15f))
                drawCircle(Color.White, 1.8f, Offset(x + 1f, 61f))
            }
            for (x in listOf(49f, 119f)) drawOval(Color(0xFFFFA06D), Offset(x, 73f), Size(17f, 8f))
            drawOval(Color(0xFFEC662D), Offset(81f, 79f), Size(27f, 13f))
            drawOval(orange, Offset(77f, 73f), Size(35f, 13f))

            // The back of the phone is visible between the wings.
            rotate(13f, Offset(112f, 116f)) {
                drawRoundRect(Color(0xFF1752AD), Offset(90f, 88f), Size(46f, 64f), CornerRadius(9f))
                drawRoundRect(
                    Brush.verticalGradient(listOf(sky, Color(0xFF3381E2)), 85f, 148f),
                    Offset(91f, 85f), Size(46f, 64f), CornerRadius(9f)
                )
                drawCircle(Color(0xFF254171), 5f, Offset(101f, 95f))
                drawCircle(sky, 2f, Offset(100f, 94f))
                drawCircle(Color.White, 2f, Offset(111f, 95f))
            }
            rotate(-13f, Offset(132f, 125f)) {
                drawOval(yellow, Offset(124f, 109f), Size(20f, 29f))
            }
            rotate(21f, Offset(79f, 122f)) {
                drawOval(Color(0xFFFFB632), Offset(50f, 110f), Size(57f, 30f))
                drawOval(yellow, Offset(50f, 107f), Size(57f, 30f))
            }
        }
    }
}
