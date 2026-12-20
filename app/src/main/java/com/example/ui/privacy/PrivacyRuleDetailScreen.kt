package com.example.ui.privacy

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.example.ui.AppViewModel
import com.example.ui.LocalActiveAccount
import com.example.ui.group.GroupInvitePrivacy
import com.example.ui.navigation.AppDestinations
import com.example.ui.navigateSafe

@Composable
fun PrivacyRuleDetailScreen(
    ruleKey: PrivacyRuleKey,
    viewModel: AppViewModel,
    navController: NavController
) {
    val context = LocalContext.current
    val activeAccount = LocalActiveAccount.current
    val savedState by PrivacySettingsManager.state.collectAsStateWithLifecycle()
    val drafts by PrivacySettingsManager.activeDrafts.collectAsStateWithLifecycle()

    val vip = com.example.ui.vipUser()?.isVipActive() == true
    val savedConfig = savedState.rule(ruleKey)
    val draftConfig = drafts[ruleKey] ?: savedConfig
    val isDirty = draftConfig != savedConfig

    var showUnsavedDialog by remember { mutableStateOf(false) }
    var showPremiumDialog by remember { mutableStateOf(false) }

    fun updateDraft(transform: (PrivacyRuleConfig) -> PrivacyRuleConfig) {
        PrivacySettingsManager.updateDraft(ruleKey, transform(draftConfig))
    }

    val scope = rememberCoroutineScope()
    var syncPrompt by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    fun commitAndExit() {
        if (!vip && ((ruleKey == PrivacyRuleKey.MESSAGES && draftConfig.messageMode == MessagePrivacyMode.PAID_STARS) ||
            (ruleKey == PrivacyRuleKey.VOICE_MESSAGES && draftConfig.audience != PrivacyAudience.EVERYONE))) {
            showPremiumDialog = true
            return
        }
        if (ruleKey == PrivacyRuleKey.LAST_SEEN || ruleKey == PrivacyRuleKey.VOICE_MESSAGES ||
            ruleKey == PrivacyRuleKey.PROFILE_PHOTOS) {
            syncPrompt = true
            return
        }
        PrivacySettingsManager.commitDraft(ruleKey)
        if (ruleKey == PrivacyRuleKey.INVITES) {
            val mapped = when (draftConfig.audience) {
                PrivacyAudience.EVERYONE -> GroupInvitePrivacy.EVERYBODY
                PrivacyAudience.CONTACTS -> GroupInvitePrivacy.MY_CONTACTS
                PrivacyAudience.NOBODY -> GroupInvitePrivacy.NOBODY
            }
            viewModel.updateActiveUserGroupInvitePrivacy(mapped)
        }
        navController.popBackStack()
    }

    if (syncPrompt) {
        val contactIds = if (draftConfig.audience == PrivacyAudience.CONTACTS)
            contacts.filter { it.isRegistered }.map { it.id } else emptyList()
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!syncing) syncPrompt = false },
            title = { androidx.compose.material3.Text(
                if (ruleKey == PrivacyRuleKey.PROFILE_PHOTOS) "Применить к фото профиля и публикациям?" else "Применить в личных чатах?"
            ) },
            text = { androidx.compose.material3.Text(
                "KuoteX сохранит на сервере правило доступа и идентификаторы исключений. Список доступен только вам." +
                    if (draftConfig.audience == PrivacyAudience.CONTACTS)
                        " Будут учтены зарегистрированные контакты (${contactIds.size}) на момент сохранения. При изменении контактов сохраните правило повторно."
                    else ""
            ) },
            confirmButton = {
                androidx.compose.material3.TextButton(enabled = !syncing, onClick = {
                    syncing = true
                    scope.launch {
                        try {
                            val uid = requireNotNull(activeAccount?.id)
                            check(uid == com.example.data.safeCurrentFirebaseUser()?.uid)
                            val voice = ruleKey == PrivacyRuleKey.VOICE_MESSAGES
                            val kind = when (ruleKey) {
                                PrivacyRuleKey.VOICE_MESSAGES -> "voice"
                                PrivacyRuleKey.PROFILE_PHOTOS -> "profile_photos"
                                else -> "presence"
                            }
                            if (ruleKey == PrivacyRuleKey.PROFILE_PHOTOS) {
                                val chats = viewModel.repository.allChats.first()
                                val members = viewModel.repository.getAllGroupMembers().first()
                                val audience = draftConfig.photoAudience(uid, chats, members)
                                com.example.data.RailwayPhotos.update(uid, "privacy", audience.audienceDocument(contactIds))
                            } else {
                                val ref = com.example.data.FirestoreClientProvider.getFirestore()
                                    .document("users/$uid/audiences/$kind")
                                if (voice && !vip) ref.delete().await()
                                else ref.set(draftConfig.audienceDocument(contactIds)).await()
                            }
                            if (uid == com.example.data.safeCurrentFirebaseUser()?.uid) {
                                PrivacySettingsManager.saveRule(ruleKey, draftConfig)
                                PrivacySettingsManager.discardDraft(ruleKey)
                                syncPrompt = false
                                navController.popBackStack()
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) {
                            Toast.makeText(context, "Правило не сохранено. Проверьте подключение и доступ.", Toast.LENGTH_LONG).show()
                        } finally { syncing = false }
                    }
                }) { androidx.compose.material3.Text(if (syncing) "Сохраняем…" else "Применить") }
            },
            dismissButton = { androidx.compose.material3.TextButton(enabled = !syncing, onClick = { syncPrompt = false }) {
                androidx.compose.material3.Text("Отмена")
            } }
        )
    }

    fun discardAndExit() {
        PrivacySettingsManager.discardDraft(ruleKey)
        navController.popBackStack()
    }

    fun handleBack() {
        if (isDirty) {
            showUnsavedDialog = true
        } else {
            PrivacySettingsManager.discardDraft(ruleKey)
            navController.popBackStack()
        }
    }

    BackHandler {
        handleBack()
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrivacyColors.ScreenBackground)
    ) {
        PrivacyTopBar(
            title = ruleKey.title,
            onBack = { handleBack() },
            showSaveButton = isDirty || ruleKey == PrivacyRuleKey.LAST_SEEN ||
                ruleKey == PrivacyRuleKey.VOICE_MESSAGES || ruleKey == PrivacyRuleKey.PROFILE_PHOTOS,
            onSave = { commitAndExit() },
            backTestTag = "privacy_rule_back_${ruleKey.routeKey}",
            saveTestTag = "privacy_rule_save_${ruleKey.routeKey}"
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            if (ruleKey == PrivacyRuleKey.FORWARDS) {
                ForwardPreviewBanner(
                    senderName = activeAccount?.displayName?.ifBlank { "Пользователь KuoteX" } ?: "Пользователь KuoteX",
                    avatarUrl = activeAccount?.profilePicUrl.orEmpty(),
                    showAccountLink = draftConfig.audience != PrivacyAudience.NOBODY
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            if (ruleKey == PrivacyRuleKey.GIFTS) {
                PrivacyCard {
                    PrivacySwitchRow(
                        title = "Значок подарка в чатах",
                        checked = draftConfig.giftsConfig.showGiftIconInChats,
                        testTag = "privacy_gifts_chat_icon_switch",
                        onCheckedChange = { enabled ->
                            updateDraft {
                                it.copy(giftsConfig = it.giftsConfig.copy(showGiftIconInChats = enabled))
                            }
                        }
                    )
                }
                PrivacyFooterText(
                    text = "Отображать значок 🎁 в поле ввода сообщения у обоих участников во всех чатах."
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            PrivacyCard(header = ruleKey.headerQuestion) {
                when (ruleKey) {
                    PrivacyRuleKey.MESSAGES -> {
                        MessagePrivacyMode.entries.forEachIndexed { idx, mode ->
                            if (idx > 0) PrivacyCardDivider()
                            PrivacyRadioRow(
                                title = mode.label,
                                selected = draftConfig.messageMode == mode,
                                isLocked = mode == MessagePrivacyMode.PAID_STARS && !vip,
                                testTag = "privacy_msg_mode_${mode.code}",
                                onClick = {
                                    if (!vip && mode == MessagePrivacyMode.PAID_STARS) showPremiumDialog = true
                                    else updateDraft { it.copy(messageMode = mode) }
                                }
                            )
                        }
                    }
                    PrivacyRuleKey.PEER_TO_PEER -> {
                        val p2pOptions = listOf(
                            PrivacyAudience.EVERYONE to "Все",
                            PrivacyAudience.CONTACTS to "Контакты",
                            PrivacyAudience.NOBODY to "Не использовать"
                        )
                        p2pOptions.forEachIndexed { idx, (audience, label) ->
                            if (idx > 0) PrivacyCardDivider()
                            PrivacyRadioRow(
                                title = label,
                                selected = draftConfig.audience == audience,
                                testTag = "privacy_p2p_${audience.code}",
                                onClick = {
                                    updateDraft { it.copy(audience = audience) }
                                }
                            )
                        }
                    }
                    else -> {
                        PrivacyAudience.entries.forEachIndexed { idx, audience ->
                            if (idx > 0) PrivacyCardDivider()
                            PrivacyRadioRow(
                                title = audience.label,
                                selected = draftConfig.audience == audience,
                                isLocked = ruleKey == PrivacyRuleKey.VOICE_MESSAGES &&
                                    audience != PrivacyAudience.EVERYONE &&
                                    !vip,
                                testTag = "privacy_audience_${audience.code}",
                                onClick = {
                                    if (!vip && ruleKey == PrivacyRuleKey.VOICE_MESSAGES &&
                                        audience != PrivacyAudience.EVERYONE) showPremiumDialog = true
                                    else updateDraft { it.copy(audience = audience) }
                                }
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = ruleKey == PrivacyRuleKey.MESSAGES && draftConfig.messageMode == MessagePrivacyMode.PAID_STARS,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Column {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Предпросмотр тарифа. Цена сохранится на устройстве. Отправка остаётся бесплатной, звёзды не списываются.",
                        modifier = Modifier.padding(16.dp), color = PrivacyColors.TextPrimary)
                    PrivacyCard(header = "Плата за входящее сообщение") {
                        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Стоимость",
                                    color = PrivacyColors.TextPrimary,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = "${draftConfig.messageStarsPrice} ⭐",
                                    color = PrivacyColors.AccentPurple,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Slider(
                                value = draftConfig.messageStarsPrice.toFloat(),
                                onValueChange = { value ->
                                    updateDraft { it.copy(messageStarsPrice = value.toInt().coerceIn(1, 500)) }
                                },
                                valueRange = 1f..500f,
                                colors = SliderDefaults.colors(
                                    thumbColor = PrivacyColors.AccentPurple,
                                    activeTrackColor = PrivacyColors.AccentPurple,
                                    inactiveTrackColor = PrivacyColors.Divider
                                )
                            )
                        }
                    }
                }
            }

            if (ruleKey == PrivacyRuleKey.PHONE_NUMBER && draftConfig.audience == PrivacyAudience.NOBODY) {
                Spacer(modifier = Modifier.height(12.dp))
                PrivacyCard(header = "Кто может найти меня по номеру?") {
                    FindByPhoneMode.entries.forEachIndexed { idx, mode ->
                        if (idx > 0) PrivacyCardDivider()
                        PrivacyRadioRow(
                            title = mode.label,
                            selected = draftConfig.findByPhoneMode == mode,
                            testTag = "privacy_find_by_phone_${mode.code}",
                            onClick = {
                                updateDraft { it.copy(findByPhoneMode = mode) }
                            }
                        )
                    }
                }
            }

            val primaryFooter = when (ruleKey) {
                PrivacyRuleKey.MESSAGES -> when (draftConfig.messageMode) {
                    MessagePrivacyMode.EVERYONE -> ruleKey.footerWhenEveryone
                    MessagePrivacyMode.CONTACTS_AND_PREMIUM -> ruleKey.footerWhenContacts
                    MessagePrivacyMode.PAID_STARS -> ruleKey.footerWhenNobody
                }
                else -> when (draftConfig.audience) {
                    PrivacyAudience.EVERYONE -> ruleKey.footerWhenEveryone
                    PrivacyAudience.CONTACTS -> ruleKey.footerWhenContacts
                    PrivacyAudience.NOBODY -> ruleKey.footerWhenNobody
                }
            }
            if (primaryFooter.isNotBlank()) {
                PrivacyFooterText(text = primaryFooter)
            }

            if (ruleKey == PrivacyRuleKey.PHONE_NUMBER &&
                (draftConfig.audience == PrivacyAudience.CONTACTS ||
                    (draftConfig.audience == PrivacyAudience.NOBODY && draftConfig.findByPhoneMode == FindByPhoneMode.EVERYONE))
            ) {
                val rawPhone = activeAccount?.phoneNumber?.takeIf { it.isNotBlank() } ?: "+79226692682"
                val cleanPhone = rawPhone.replace(" ", "").replace("(", "").replace(")", "").replace("-", "")
                val publicLink = "https://kuotex.app/$cleanPhone"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Публичная ссылка на чат с Вами:",
                        color = PrivacyColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = publicLink,
                        color = PrivacyColors.AccentPurple,
                        fontSize = 13.sp,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("KuoteX Link", publicLink))
                            Toast.makeText(context, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }

            if (ruleKey == PrivacyRuleKey.MESSAGES) {
                Text(
                    text = "Подробнее о KuoteX Premium",
                    color = PrivacyColors.AccentPurple,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .padding(horizontal = 24.dp, vertical = 6.dp)
                        .clickable { showPremiumDialog = true }
                )
            }

            val showAllow = draftConfig.showAlwaysAllowRow(ruleKey)
            val showDisallow = draftConfig.showAlwaysDisallowRow(ruleKey)
            if (showAllow || showDisallow) {
                Spacer(modifier = Modifier.height(6.dp))
                PrivacyCard(header = "Добавить исключения") {
                    if (showAllow) {
                        val allowTitle = if (ruleKey.useShowHideLabels) "Всегда показывать" else "Всегда разрешать"
                        PrivacyValueRow(
                            title = allowTitle,
                            value = draftConfig.alwaysAllow.formatValueLabel(),
                            testTag = "privacy_exceptions_allow",
                            onClick = {
                                PrivacySettingsManager.updateDraft(ruleKey, draftConfig)
                                navController.navigateSafe(
                                    AppDestinations.privacyExceptions(ruleKey.routeKey, ExceptionPickerMode.ALWAYS_ALLOW.routeArg)
                                )
                            }
                        )
                    }
                    if (showAllow && showDisallow) {
                        PrivacyCardDivider()
                    }
                    if (showDisallow) {
                        val disallowTitle = if (ruleKey.useShowHideLabels) "Всегда скрывать" else "Всегда запрещать"
                        PrivacyValueRow(
                            title = disallowTitle,
                            value = draftConfig.alwaysDisallow.formatValueLabel(),
                            testTag = "privacy_exceptions_disallow",
                            onClick = {
                                PrivacySettingsManager.updateDraft(ruleKey, draftConfig)
                                navController.navigateSafe(
                                    AppDestinations.privacyExceptions(ruleKey.routeKey, ExceptionPickerMode.ALWAYS_DISALLOW.routeArg)
                                )
                            }
                        )
                    }
                }
                PrivacyFooterText(text = ruleKey.exceptionsFooter)
            }

            when (ruleKey) {
                PrivacyRuleKey.LAST_SEEN -> {
                    if (draftConfig.audience != PrivacyAudience.EVERYONE) {
                        Spacer(modifier = Modifier.height(6.dp))
                        PrivacyCard {
                            PrivacySwitchRow(
                                title = "Скрывать время прочтения",
                                checked = draftConfig.hideReadTime,
                                testTag = "privacy_hide_read_time_switch",
                                onCheckedChange = { enabled ->
                                    updateDraft { it.copy(hideReadTime = enabled) }
                                }
                            )
                        }
                        PrivacyFooterText(
                            text = "Если включено, пользователи, от которых Вы скрыли время последнего захода, не смогут видеть, во сколько Вы прочли их сообщения. Вы также не будете видеть, во сколько они прочли Ваши (если у Вас нет KuoteX Premium).\n\nЭта настройка не распространяется на сообщения в группах."
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    PrivacyCard {
                        PrivacyValueRow(
                            title = "Оформить KuoteX Premium",
                            titleColor = PrivacyColors.AccentPurple,
                            leadingIcon = Icons.Outlined.Star,
                            leadingIconTint = PrivacyColors.AccentPurple,
                            testTag = "privacy_last_seen_premium",
                            onClick = { showPremiumDialog = true }
                        )
                    }
                    PrivacyFooterText(
                        text = "С KuoteX Premium Вы сможете видеть время последнего захода собеседников и прочтения Ваших сообщений, даже если скрыли своё (при условии что их настройки конфиденциальности это позволяют)."
                    )
                }

                PrivacyRuleKey.PROFILE_PHOTOS -> {
                    if (draftConfig.audience != PrivacyAudience.EVERYONE) {
                        val photoLauncher = rememberLauncherForActivityResult(
                            contract = ActivityResultContracts.PickVisualMedia()
                        ) { uri ->
                            if (uri != null) {
                                updateDraft { it.copy(publicProfilePhotoUri = uri.toString()) }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        PrivacyCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .clickable {
                                        photoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                    .testTag("privacy_add_public_photo")
                                    .padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!draftConfig.publicProfilePhotoUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = draftConfig.publicProfilePhotoUri,
                                        contentDescription = "Публичное фото",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.AddAPhoto,
                                        contentDescription = null,
                                        tint = PrivacyColors.AccentPurple,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = if (draftConfig.publicProfilePhotoUri.isNullOrBlank()) {
                                        "Добавить публичное фото"
                                    } else {
                                        "Изменить публичное фото"
                                    },
                                    color = PrivacyColors.AccentPurple,
                                    fontSize = 16.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!draftConfig.publicProfilePhotoUri.isNullOrBlank()) {
                                    IconButton(
                                        onClick = { updateDraft { it.copy(publicProfilePhotoUri = null) } },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Удалить публичное фото",
                                            tint = PrivacyColors.TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        PrivacyFooterText(
                            text = "Вы можете загрузить публичную фотографию для тех пользователей, от которых скрыли настоящую фотографию в своём профиле."
                        )
                    }
                }

                PrivacyRuleKey.CALLS -> {
                    Spacer(modifier = Modifier.height(6.dp))
                    PrivacyCard(header = "Peer-to-Peer") {
                        val p2pSummary = savedState.rule(PrivacyRuleKey.PEER_TO_PEER)
                            .mainScreenSummary(PrivacyRuleKey.PEER_TO_PEER)
                        PrivacyValueRow(
                            title = "Использовать peer-to-peer",
                            value = p2pSummary,
                            testTag = "privacy_calls_p2p",
                            onClick = {
                                navController.navigateSafe(AppDestinations.privacyRule(PrivacyRuleKey.PEER_TO_PEER.routeKey))
                            }
                        )
                    }
                }

                PrivacyRuleKey.GIFTS -> {
                    Spacer(modifier = Modifier.height(6.dp))
                    val gifts = draftConfig.giftsConfig
                    PrivacyCard(header = "Разрешённые подарки") {
                        PrivacySwitchRow(
                            title = "Редкие",
                            checked = gifts.allowRare,
                            showLockInsideThumb = true,
                            onCheckedChange = { v -> updateDraft { it.copy(giftsConfig = it.giftsConfig.copy(allowRare = v)) } }
                        )
                        PrivacyCardDivider()
                        PrivacySwitchRow(
                            title = "Обычные",
                            checked = gifts.allowCommon,
                            showLockInsideThumb = true,
                            onCheckedChange = { v -> updateDraft { it.copy(giftsConfig = it.giftsConfig.copy(allowCommon = v)) } }
                        )
                        PrivacyCardDivider()
                        PrivacySwitchRow(
                            title = "Уникальные",
                            checked = gifts.allowUnique,
                            showLockInsideThumb = true,
                            onCheckedChange = { v -> updateDraft { it.copy(giftsConfig = it.giftsConfig.copy(allowUnique = v)) } }
                        )
                        PrivacyCardDivider()
                        PrivacySwitchRow(
                            title = "От каналов",
                            checked = gifts.allowFromChannels,
                            showLockInsideThumb = true,
                            onCheckedChange = { v -> updateDraft { it.copy(giftsConfig = it.giftsConfig.copy(allowFromChannels = v)) } }
                        )
                        PrivacyCardDivider()
                        PrivacySwitchRow(
                            title = "KuoteX Premium",
                            checked = gifts.allowPremium,
                            showLockInsideThumb = true,
                            onCheckedChange = { v -> updateDraft { it.copy(giftsConfig = it.giftsConfig.copy(allowPremium = v)) } }
                        )
                    }
                    PrivacyFooterText(
                        text = "Вы можете выбрать категории подарков, которые другие пользователи смогут Вам отправлять."
                    )
                }

                else -> Unit
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    if (showUnsavedDialog) {
        TelegramStyleDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = "Несохранённые изменения",
            dismissLabel = "Сбросить",
            confirmLabel = "Применить",
            onDismissAction = {
                showUnsavedDialog = false
                discardAndExit()
            },
            onConfirm = {
                showUnsavedDialog = false
                commitAndExit()
            }
        ) {
            Text(
                text = "Вы изменили настройки приватности. Применить изменения?",
                color = PrivacyColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
        }
    }

    if (showPremiumDialog) {
        TelegramStyleDialog(
            onDismissRequest = { showPremiumDialog = false },
            title = "KuoteX VIP",
            dismissLabel = "Закрыть",
            confirmLabel = "Тарифы",
            onConfirm = {
                showPremiumDialog = false
                navController.navigateSafe("settings/vip")
            }
        ) {
            Text(
                text = "С VIP можно настроить круг отправителей голосовых и цену входящих сообщений.",
                color = PrivacyColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
        }
    }
}

@Composable
private fun ForwardPreviewBanner(
    senderName: String,
    avatarUrl: String,
    showAccountLink: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF420808),
                        Color(0xFF8B1414),
                        Color(0xFF2B0509)
                    )
                )
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF1F1F23),
                modifier = Modifier.widthIn(max = 260.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = "Переслано от",
                        color = PrivacyColors.AccentPurple,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (avatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = avatarUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(PrivacyColors.AccentPurpleMuted),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = senderName.take(1).uppercase(),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = senderName,
                            color = PrivacyColors.AccentPurple,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "Не теряйся, пиши тут",
                            color = PrivacyColors.TextPrimary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        Text(
                            text = "03:54",
                            color = PrivacyColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF1E1E22).copy(alpha = 0.94f),
                modifier = Modifier.border(
                    width = 0.5.dp,
                    color = Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(18.dp)
                )
            ) {
                Text(
                    text = if (showAccountLink) "Ссылка на Ваш аккаунт" else "Без ссылки на аккаунт",
                    color = PrivacyColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}
