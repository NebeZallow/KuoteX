package com.example.ui.contacts

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ui.AppViewModel
import com.example.ui.Contact
import com.example.ui.ProfileInitials
import com.example.utils.CountryInfo
import com.example.utils.CountryPhoneHelper

// Accept pasted international numbers, including countries outside the quick picker.
// Never guess a country from the first digits of an incomplete national number.
private fun normalizedPhone(input: String, country: CountryInfo): String {
    val compact = input.filterNot { it in " ()-" }
    return when {
        compact.startsWith('+') -> compact
        country.dialCode == "+7" && compact.length == 11 && compact.first() in "78" -> "+7" + compact.drop(1)
        else -> country.dialCode + compact
    }
}

@Composable
fun NewContactScreen(
    viewModel: AppViewModel,
    onDismiss: () -> Unit,
    onSearch: () -> Unit,
    onContactCreated: (Contact) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    var firstName by rememberSaveable { mutableStateOf("") }
    var lastName by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var countryId by rememberSaveable { mutableStateOf(CountryPhoneHelper.defaultCountry.id) }
    var showCountryPicker by rememberSaveable { mutableStateOf(false) }
    var syncWithDevice by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val country = remember(countryId) {
        CountryPhoneHelper.countries.firstOrNull { it.id == countryId } ?: CountryPhoneHelper.defaultCountry
    }
    val number = normalizedPhone(phone, country)
    val international = phone.trimStart().startsWith('+')
    val detected = if (!international || number.startsWith(country.dialCode)) country else {
        CountryPhoneHelper.countries.filter { number.startsWith(it.dialCode) }.maxByOrNull { it.dialCode.length }
    }
    val fullName = listOf(firstName.trim(), lastName.trim()).filter { it.isNotEmpty() }.joinToString(" ")
    val validPhone = number.matches(Regex("[+][1-9][0-9]{6,14}")) &&
        (!number.startsWith("+7") || number.length == 12) &&
        (!number.startsWith("+1") || number.length == 12)
    val valid = firstName.isNotBlank() && fullName.length <= 128 && validPhone && notes.length <= 128
    val writePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        syncWithDevice = granted
        if (!granted) error = "Без разрешения контакт сохранится только в KuoteX."
    }
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        focusedIndicatorColor = Color.Transparent
    )

    Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss, enabled = !saving) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
                }
                Text(
                    "Новый контакт", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                FilledTonalButton(
                    enabled = valid && !saving,
                    onClick = {
                        saving = true
                        error = null
                        focusManager.clearFocus()
                        viewModel.addContact(
                            firstName = firstName.trim(),
                            lastName = lastName.trim(),
                            phoneNumber = number,
                            notes = notes.trim(),
                            syncWithDevice = syncWithDevice,
                            context = context.applicationContext,
                            onError = { message ->
                                saving = false
                                error = message
                            },
                            onComplete = { created ->
                                onContactCreated(created)
                                onDismiss()
                            }
                        )
                    }
                ) {
                    if (saving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text("Создать")
                }
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.primaryContainer.copy(alpha = 0.5f),
                    enabled = !saving,
                    onClick = onSearch
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Filled.Search, null)
                        Column(Modifier.weight(1f)) {
                            Text("Найти в KuoteX", fontWeight = FontWeight.SemiBold)
                            Text("По имени или @username, без номера", style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Filled.ChevronRight, null)
                    }
                }

                if (error != null) {
                    Text(error.orEmpty(), color = colors.error, style = MaterialTheme.typography.bodyMedium)
                }
                Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceVariant.copy(alpha = 0.35f)) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (fullName.isNotBlank()) ProfileInitials(fullName, Modifier.size(52.dp).clip(CircleShape))
                            else Icon(Icons.Filled.PersonAdd, null, tint = colors.primary, modifier = Modifier.size(40.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Контакт по номеру", style = MaterialTheme.typography.titleMedium)
                                Text("Сохранится на этом устройстве", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        val nameKeyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)
                        TextField(
                            value = firstName,
                            onValueChange = { firstName = it; error = null },
                            label = { Text("Имя (обязательно)") },
                            keyboardOptions = nameKeyboard, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), colors = fieldColors, enabled = !saving
                        )
                        HorizontalDivider(Modifier.padding(start = 16.dp), color = colors.outlineVariant)
                        TextField(
                            value = lastName,
                            onValueChange = { lastName = it; error = null },
                            label = { Text("Фамилия (необязательно)") },
                            keyboardOptions = nameKeyboard, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), colors = fieldColors, enabled = !saving
                        )
                        if (fullName.length > 128) {
                            Text("Имя и фамилия вместе — до 128 символов", Modifier.padding(horizontal = 16.dp),
                                color = colors.error, style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider(Modifier.padding(start = 16.dp), color = colors.outlineVariant)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(enabled = !saving, onClick = {
                                focusManager.clearFocus()
                                showCountryPicker = true
                            }) {
                                Text(detected?.flagEmoji ?: "🌐")
                                if (!international) Text(" ${country.dialCode}")
                                Icon(Icons.Filled.ArrowDropDown, "Выбрать код страны")
                            }
                            TextField(
                                value = phone, onValueChange = { phone = it; error = null },
                                label = { Text("Телефон") },
                                placeholder = { Text(country.mask) },
                                singleLine = true, modifier = Modifier.weight(1f), colors = fieldColors, enabled = !saving,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next)
                            )
                        }
                    }
                }
                if (phone.isNotBlank() && !validPhone) {
                    Text("Проверьте номер и код страны", color = colors.error, style = MaterialTheme.typography.bodySmall)
                }

                Surface(shape = RoundedCornerShape(18.dp), color = colors.surfaceVariant.copy(alpha = 0.35f)) {
                    TextField(
                        value = notes,
                        onValueChange = { notes = it; error = null },
                        label = { Text("Заметка") },
                        trailingIcon = { Text("${128 - notes.length}", Modifier.padding(horizontal = 12.dp)) },
                        isError = notes.length > 128,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth(), colors = fieldColors, enabled = !saving
                    )
                }
                Text("Заметку видите только вы в KuoteX.", Modifier.padding(horizontal = 8.dp),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .toggleable(value = syncWithDevice, enabled = !saving, role = Role.Switch) { requested ->
                            error = null
                            if (requested && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS)
                                != PackageManager.PERMISSION_GRANTED
                            ) {
                                writePermission.launch(Manifest.permission.WRITE_CONTACTS)
                            } else syncWithDevice = requested
                        }.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Сохранить также в контактах телефона", Modifier.weight(1f))
                    Switch(checked = syncWithDevice, onCheckedChange = null, enabled = !saving)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
    if (showCountryPicker) {
        CountryPickerBottomSheet(
            selectedCountry = detected,
            onSelectCountry = { next ->
                if (international) phone = detected?.let { number.removePrefix(it.dialCode) }.orEmpty()
                countryId = next.id
                showCountryPicker = false
                error = null
            },
            onDismiss = { showCountryPicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountryPickerBottomSheet(
    selectedCountry: CountryInfo?,
    onSelectCountry: (CountryInfo) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val filteredCountries = remember(searchQuery) {
        val query = searchQuery.trim()
        CountryPhoneHelper.countries.filter {
            it.nameRu.contains(query, ignoreCase = true) || it.nameEn.contains(query, ignoreCase = true) ||
                it.dialCode.contains(query) || it.id.contains(query, ignoreCase = true)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 16.dp).imePadding()) {
            Text("Выбор страны", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Название страны или код") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Filled.Close, "Очистить") }
                    }
                },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
            )
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                if (filteredCountries.isEmpty()) item { Text("Страна не найдена. Можно ввести номер целиком с +.") }
                items(filteredCountries, key = { it.id }) { country ->
                    ListItem(
                        modifier = Modifier.clickable { onSelectCountry(country) },
                        leadingContent = { Text(country.flagEmoji, style = MaterialTheme.typography.titleLarge) },
                        headlineContent = { Text(country.nameRu, fontWeight = if (country == selectedCountry) FontWeight.Bold else FontWeight.Normal) },
                        supportingContent = { Text(country.nameEn) },
                        trailingContent = { Text(country.dialCode, color = MaterialTheme.colorScheme.primary) }
                    )
                }
            }
        }
    }
}
