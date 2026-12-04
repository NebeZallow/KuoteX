package com.example.ui.privacy

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.ui.AppViewModel
import com.example.ui.LocalActiveAccount
import com.example.ui.navigation.AppDestinations
import com.example.ui.navigateSafe
import com.example.ui.settingTarget

@Composable
fun PrivacySecurityMainScreen(
    viewModel: AppViewModel,
    navController: NavController
) {
    val context = LocalContext.current
    val activeAccount = LocalActiveAccount.current
    val state by PrivacySettingsManager.state.collectAsStateWithLifecycle()
    val chats by viewModel.chats.collectAsStateWithLifecycle()

    LaunchedEffect(activeAccount?.id) {
        PrivacySettingsManager.init(context, activeAccount?.id)
    }

    val groupInvitePrivacy by viewModel.observeActiveUserGroupInvitePrivacy()
        .collectAsStateWithLifecycle(initialValue = com.example.ui.group.GroupInvitePrivacy.EVERYBODY)
    LaunchedEffect(groupInvitePrivacy) {
        val mapped = when (groupInvitePrivacy) {
            com.example.ui.group.GroupInvitePrivacy.EVERYBODY -> PrivacyAudience.EVERYONE
            com.example.ui.group.GroupInvitePrivacy.MY_CONTACTS -> PrivacyAudience.CONTACTS
            com.example.ui.group.GroupInvitePrivacy.NOBODY -> PrivacyAudience.NOBODY
        }
        PrivacySettingsManager.syncGroupInviteAudience(mapped)
    }

    var showInactiveDialog by remember { mutableStateOf(false) }
    var showClearPaymentDialog by remember { mutableStateOf(false) }
    var showDeleteContactsDialog by remember { mutableStateOf(false) }
    var showDisableSuggestionsDialog by remember { mutableStateOf(false) }
    var showMapPreviewDialog by remember { mutableStateOf(false) }

    val blockedCount = remember(chats) { chats.count { it.isBlocked } }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrivacyColors.ScreenBackground)
    ) {
        PrivacyTopBar(
            title = "Конфиденциальность",
            onBack = { navController.popBackStack() },
            backTestTag = "privacy_main_back_button"
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            PrivacyCard(header = "Безопасность") {
                val isPasscodeEnabled = activeAccount?.encryptedPasscode != null
                PrivacyValueRow(
                    title = "Код-пароль",
                    value = if (isPasscodeEnabled) "Вкл." else "Выкл.",
                    leadingIcon = Icons.Outlined.Lock,
                    testTag = "privacy_security_passcode",
                    onClick = { navController.navigateSafe(AppDestinations.SETTINGS_PASSCODE) }
                )
                PrivacyCardDivider()
                PrivacyValueRow(
                    title = "Облачный пароль",
                    value = if (activeAccount?.is2FAEnabled == true) "Вкл." else "Выкл.",
                    leadingIcon = Icons.Outlined.VpnKey,
                    testTag = "privacy_security_2fa",
                    onClick = { navController.navigateSafe(AppDestinations.SETTINGS_TWO_STEP) }
                )
                PrivacyCardDivider()
                PrivacyValueRow(
                    title = "Устройства",
                    value = "Активные сеансы",
                    leadingIcon = Icons.Outlined.Devices,
                    testTag = "privacy_security_devices",
                    onClick = { navController.navigateSafe(AppDestinations.settingsDevices()) }
                )
                PrivacyCardDivider()
                PrivacyValueRow(
                    title = "Чёрный список",
                    value = if (blockedCount == 0) "Пусто" else "$blockedCount",
                    leadingIcon = Icons.Outlined.Block,
                    testTag = "privacy_security_blocked",
                    onClick = { navController.navigateSafe(AppDestinations.SETTINGS_BLOCKED_USERS) }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            PrivacyCard(header = "Конфиденциальность") {
                PrivacyRuleKey.mainListKeys.forEachIndexed { index, key ->
                    if (index > 0) {
                        PrivacyCardDivider()
                    }
                    val ruleCfg = state.rule(key)
                    val targetModifier = if (key == PrivacyRuleKey.PHONE_NUMBER) {
                        Modifier.settingTarget("security_passcode")
                    } else {
                        Modifier
                    }
                    Box(modifier = targetModifier) {
                        PrivacyValueRow(
                            title = key.title,
                            value = ruleCfg.mainScreenSummary(key),
                            showPremiumStar = key.isPremiumStarred,
                            testTag = "privacy_row_${key.routeKey}",
                            onClick = {
                                navController.navigateSafe(AppDestinations.privacyRule(key.routeKey))
                            }
                        )
                    }
                }
            }

            PrivacyFooterText(
                text = "Вы можете выбрать, кому разрешаете приглашать Вас в группы и каналы."
            )

            Spacer(modifier = Modifier.height(6.dp))

            PrivacyCard(header = "Удалить мой аккаунт") {
                PrivacyValueRow(
                    title = "Если я не захожу",
                    value = state.inactiveAccountPeriod.label,
                    testTag = "privacy_delete_if_away",
                    onClick = { showInactiveDialog = true }
                )
            }

            PrivacyFooterText(
                text = "Если Вы ни разу не заглянете в KuoteX за это время, аккаунт будет удалён вместе со всеми сообщениями и контактами."
            )

            Spacer(modifier = Modifier.height(6.dp))

            PrivacyCard(header = "Боты и сайты") {
                PrivacyValueRow(
                    title = "Удалить данные о платежах и доставке",
                    testTag = "privacy_clear_payments",
                    onClick = { showClearPaymentDialog = true }
                )
                PrivacyCardDivider()
                PrivacyValueRow(
                    title = "Авторизованные сайты",
                    value = if (state.authorizedWebsites.isEmpty()) "Нет" else "${state.authorizedWebsites.size}",
                    testTag = "privacy_authorized_websites",
                    onClick = { navController.navigateSafe(AppDestinations.SETTINGS_PRIVACY_WEBSITES) }
                )
            }

            PrivacyFooterText(
                text = "Сайты, где Вы авторизовались через KuoteX."
            )

            Spacer(modifier = Modifier.height(6.dp))

            PrivacyCard(header = "Контакты") {
                PrivacyValueRow(
                    title = "Удалить импортированные контакты",
                    testTag = "privacy_delete_contacts",
                    onClick = { showDeleteContactsDialog = true }
                )
                PrivacyCardDivider()
                PrivacySwitchRow(
                    title = "Синхронизировать контакты",
                    checked = state.syncContacts,
                    testTag = "privacy_sync_contacts_switch",
                    onCheckedChange = { enabled ->
                        PrivacySettingsManager.setSyncContacts(enabled)
                    }
                )
                PrivacyCardDivider()
                PrivacySwitchRow(
                    title = "Подсказка людей при поиске",
                    checked = state.suggestPeopleInSearch,
                    testTag = "privacy_suggest_people_switch",
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            PrivacySettingsManager.setSuggestPeopleInSearch(true)
                        } else {
                            showDisableSuggestionsDialog = true
                        }
                    }
                )
            }

            PrivacyFooterText(
                text = "Показывать пользователей, которым Вы часто пишете, вверху в разделе поиска."
            )

            Spacer(modifier = Modifier.height(6.dp))

            PrivacyCard(header = "Секретные чаты") {
                PrivacyValueRow(
                    title = "Предпросмотр карт",
                    value = state.mapPreviewProvider.label,
                    testTag = "privacy_map_preview",
                    onClick = { showMapPreviewDialog = true }
                )
                PrivacyCardDivider()
                PrivacySwitchRow(
                    title = "Предпросмотр ссылок",
                    checked = state.secretChatLinkPreview,
                    testTag = "privacy_secret_link_preview_switch",
                    onCheckedChange = { enabled ->
                        PrivacySettingsManager.setSecretChatLinkPreview(enabled)
                    }
                )
            }

            PrivacyFooterText(
                text = "Предпросмотр для ссылок создаётся на серверах KuoteX. Мы не храним данные об отправленных Вами ссылках."
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showInactiveDialog) {
        Dialog(onDismissRequest = { showInactiveDialog = false }) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = PrivacyColors.DialogBackground,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 20.dp)
                ) {
                    Text(
                        text = "Удаление аккаунта при неактивности",
                        color = PrivacyColors.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 24.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    InactiveAccountPeriod.entries.forEach { period ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    PrivacySettingsManager.setInactiveAccountPeriod(period)
                                    showInactiveDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TelegramStyleRadioDot(selected = state.inactiveAccountPeriod == period)
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = period.label,
                                color = PrivacyColors.TextPrimary,
                                fontSize = 16.sp
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { showInactiveDialog = false },
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text(
                                text = "Отмена",
                                color = PrivacyColors.AccentPurple,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearPaymentDialog) {
        var clearShipping by remember { mutableStateOf(true) }
        var clearPayment by remember { mutableStateOf(true) }

        TelegramStyleDialog(
            onDismissRequest = { showClearPaymentDialog = false },
            title = "Очистить платежные данные",
            confirmLabel = "Очистить",
            confirmColor = PrivacyColors.DestructiveRed,
            onConfirm = {
                val msg = PrivacySettingsManager.clearPaymentAndShippingData(clearShipping, clearPayment)
                showClearPaymentDialog = false
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        ) {
            Text(
                text = "Вы точно хотите удалить данные о платежах и доставке?",
                color = PrivacyColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
            Spacer(modifier = Modifier.height(14.dp))
            PaymentCheckRow(
                label = "Информация о доставке",
                checked = clearShipping,
                onCheckedChange = { clearShipping = it }
            )
            PaymentCheckRow(
                label = "Платёжная информация",
                checked = clearPayment,
                onCheckedChange = { clearPayment = it }
            )
        }
    }

    if (showDeleteContactsDialog) {
        TelegramStyleDialog(
            onDismissRequest = { showDeleteContactsDialog = false },
            title = "Удалить контакты",
            confirmLabel = "Удалить",
            confirmColor = PrivacyColors.DestructiveRed,
            onConfirm = {
                showDeleteContactsDialog = false
                Toast.makeText(context, "Импортированные контакты удалены", Toast.LENGTH_SHORT).show()
            }
        ) {
            Text(
                text = buildAnnotatedString {
                    append("В этом случае Ваши контакты будут удалены с серверов KuoteX.\n\nЕсли включена опция ")
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = PrivacyColors.TextPrimary)) {
                        append("Синхронизировать контакты")
                    }
                    append(", контакты синхронизируются заново.")
                },
                color = PrivacyColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
        }
    }

    if (showDisableSuggestionsDialog) {
        TelegramStyleDialog(
            onDismissRequest = { showDisableSuggestionsDialog = false },
            title = "Отключить подсказки",
            confirmLabel = "Отключить",
            confirmColor = PrivacyColors.DestructiveRed,
            onConfirm = {
                PrivacySettingsManager.setSuggestPeopleInSearch(false)
                showDisableSuggestionsDialog = false
            }
        ) {
            Text(
                text = "В этом случае информация о том, каким пользователям Вы часто пишете и какими ботами обычно пользуетесь, будет удалена.",
                color = PrivacyColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
        }
    }

    if (showMapPreviewDialog) {
        Dialog(onDismissRequest = { showMapPreviewDialog = false }) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = PrivacyColors.DialogBackground,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 20.dp)
                ) {
                    Text(
                        text = "Предпросмотр карты",
                        color = PrivacyColors.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    MapPreviewProvider.entries.forEach { provider ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    PrivacySettingsManager.setMapPreviewProvider(provider)
                                    showMapPreviewDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TelegramStyleRadioDot(selected = state.mapPreviewProvider == provider)
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = provider.label,
                                color = PrivacyColors.TextPrimary,
                                fontSize = 16.sp
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { showMapPreviewDialog = false },
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Text(
                                text = "Отмена",
                                color = PrivacyColors.AccentPurple,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = PrivacyColors.AccentPurple,
                checkmarkColor = PrivacyColors.ScreenBackground,
                uncheckedColor = PrivacyColors.RadioUnselected
            )
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            color = PrivacyColors.TextPrimary,
            fontSize = 15.sp
        )
    }
}
